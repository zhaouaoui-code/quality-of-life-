// Panning for gold and iron: whoever holds the pan on sand or gravel where there is some sifts it away. What they find stays in the pan.
import { BlockPermutation, Direction, MolangVariableMap, system } from "@minecraft/server";
import { isReplaceable } from "../dynamite/matter.js";
import { give, mayBuild, useUp, wear, worn } from "../lib/items.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { add, distance, key } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { depositAt, findIn } from "./deposits.js";
import { DUST, GOLD, MOST, PIECES, isNothing, isPan, metalIn, panWith, stackOf } from "./metal.js";
import { putDownFilled } from "./metalpan.js";
import { PAN } from "./roasts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./deposits.js").Deposit} Deposit */
/** @typedef {import("./metal.js").Metal} Metal */

/** What can be sifted, and what it sounds like. @type {Record<string, {name: string, sound: string}>} */
const GROUND = {
    "minecraft:sand": { name: "sand", sound: "sand" }, "minecraft:red_sand": { name: "red_sand", sound: "sand" }, "minecraft:gravel": { name: "gravel", sound: "gravel" },
};
/** How long one block takes, in ticks. */
const SIFT = 40;
/** Two shakes a second. */
const SHAKE_EVERY = 10;
/** From the eyes to the middle of a block. */
const REACH = 6;
/** The game counts a way from block to block, sideways, up and down. */
const STEPS = 12;
/** How high a pan is. */
const HEIGHT = 0.25;
/** When something comes into a pan, the game can end the use. Whoever still holds the button then clicks again, at least every so many ticks, also with a slow connection. */
const HELD = 20;

/** @type {Record<Direction, Vector3>} */
const NEXT = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.East]: { x: 1, y: 0, z: 0 }, [Direction.West]: { x: -1, y: 0, z: 0 },
};

/** Who holds the button with a pan, in which slot it is, which block they look at, for how many ticks, and what there can be in it. @type {Map<string, {player: Player, slot: number, at?: string, ticks: number, deposit?: Deposit}>} */
const sifting = new Map();
/** Until when a click can come from a button that somebody held when they found something. @type {Map<string, number>} */
const holding = new Map();

/** Whether the game leaves it to putDown() to place a pan next to this block. @param {Block} block */
export const isLoose = (block) => block.hasTag("sand") || block.hasTag("gravel");
/** @param {Player} player @param {Block} block */
export const canSift = (player, block) => block.typeId in GROUND && mayBuild(player) && depositAt(block) !== undefined;

/**
 * Whether this click only comes because somebody goes on holding the button while they sift, or after a find. They don't want to put the pan down on the next best block.
 * @param {Player} player @param {boolean} isFirstEvent whether they have just pressed it. That always means something, however soon it comes after a find.
 */
export function stillHolds(player, isFirstEvent) {
    if (isFirstEvent) holding.delete(player.id);
    if (isFirstEvent || !(sifting.has(player.id) || system.currentTick <= (holding.get(player.id) ?? -1))) return false;
    holding.set(player.id, system.currentTick + HELD);
    return true;
}

/** Whoever sneaks wants to put the pan down. @param {Player} player */
export function startSifting(player) {
    if (!player.isSneaking) sifting.set(player.id, { player, slot: player.selectedSlotIndex, ticks: 0 });
}
/** @param {string} playerId */
export const stopSifting = (playerId) => void sifting.delete(playerId);
/** @param {string} playerId */
export function forgetSifting(playerId) {
    sifting.delete(playerId);
    holding.delete(playerId);
}

/** Called in every tick. */
export function sift() {
    for (const [id, one] of sifting) {
        const { player } = one;
        if (!player.isValid || player.selectedSlotIndex !== one.slot || !isPan(worn(player)?.typeId)) {
            sifting.delete(id);
            continue;
        }
        const hit = mayBuild(player) ? player.getBlockFromViewDirection({ maxDistance: STEPS }) : undefined;
        if (!hit || distance(player.getHeadLocation(), hit.block.center()) > REACH) {
            one.at = undefined;
            continue;
        }
        const { block, face, faceLocation } = hit, at = `${block.dimension.id} ${block.typeId} ${key(block.location)}`;
        if (one.at === at) one.ticks++;
        else {
            one.at = at;
            one.ticks = 0;
            one.deposit = block.typeId in GROUND ? depositAt(block) : undefined;
        }
        if (!one.deposit) continue;
        const { name, sound } = GROUND[block.typeId];
        if (one.ticks % 2 === 0) throwDust(block, name, add(add(block.location, faceLocation), { x: NEXT[face].x / 16, y: NEXT[face].y / 16, z: NEXT[face].z / 16 }), 3, 0.2);
        if (one.ticks % SHAKE_EVERY === 0) playSound(block.dimension, `brush.suspicious_${sound}`, block.center(), { pitch: 0.9 + Math.random() * 0.2 });
        if (one.ticks < SIFT) continue;
        one.at = undefined;
        siftAway(player, block, one.deposit);
    }
}

/** @param {Player} player @param {Block} block @param {Deposit} deposit */
function siftAway(player, block, deposit) {
    const { dimension } = block, { name, sound } = GROUND[block.typeId], middle = block.center();
    throwDust(block, name, middle, 50, 0.45);
    block.setType("minecraft:air");
    playSound(dimension, `dig.${sound}`, middle, { pitch: 0.8 });
    const found = findIn(deposit);
    if (!isNothing(found)) keep(player, found, middle);
}

/** Puts something into the pan in the hand. What no longer fits falls down where the block was. @param {Player} player @param {Metal} found @param {Vector3} at */
export function keep(player, found, at) {
    const stack = worn(player);
    if (!stack) return;
    const before = metalIn(stack), after = before.map((amount, kind) => Math.min(amount + found[kind], MOST));
    if (after.join() !== before.join()) {
        holding.set(player.id, system.currentTick + HELD);
        wear(player, panWith(after, stack.nameTag));
        // Of a whole stack only one gets it
        if (stack.amount > 1) {
            stack.amount--;
            give(player, stack);
        }
    }
    found.forEach((amount, kind) => {
        const left = before[kind] + amount - after[kind];
        if (left > 0) player.dimension.spawnItem(stackOf(kind, left), at);
    });
    tell(player, found);
}

/** @param {Player} player @param {Metal} found */
function tell(player, found) {
    const kind = found.findIndex((amount) => amount > 0), amount = found[kind], isMetal = kind !== DUST, where = player.getHeadLocation();
    const name = `${PIECES[kind]}${amount > 1 ? "s" : ""}${isMetal && found[DUST] ? ".dust" : ""}`;
    player.onScreenDisplay.setActionBar({ translate: `quality_of_life.pan.found.${name}`, with: amount > 1 ? [String(amount)] : [] });
    if (isMetal) playSound(player.dimension, "hit.amethyst_cluster", where, { volume: 0.8, pitch: 1.1 + Math.random() * 0.1 });
    if (kind < GOLD) playSound(player.dimension, "note.bell", where, { volume: 0.8, pitch: 1.6 });
    if (found[DUST]) playSound(player.dimension, "brush_completed.suspicious_sand", where, { volume: 0.7 });
}

/** @param {Block} block @param {string} name @param {Vector3} at @param {number} amount @param {number} spread */
function throwDust({ dimension }, name, at, amount, spread) {
    const variables = new MolangVariableMap();
    variables.setFloat("variable.amount", amount);
    variables.setFloat("variable.spread", spread);
    showParticle(dimension, `quality_of_life:${name}_dust`, at, variables);
}

/** Puts a pan down next to sand or gravel. Everywhere else the game does that. @param {Player} player @param {Block} block @param {Direction} face */
export function putDown(player, block, face) {
    const { dimension } = block, spot = blockAt(dimension, add(block.location, NEXT[face])), stack = worn(player);
    if (!spot || !(isReplaceable(spot) || spot.isLiquid) || !isPan(stack?.typeId) || !mayBuild(player)) return;
    const { x, y, z } = spot.center();
    const isOccupied = dimension.getEntities({ location: { x, y, z }, maxDistance: 8 }).some((entity) => {
        if (!isAlive(entity)) return false;
        const { center, extent } = entity.getAABB();
        return Math.abs(center.x - x) < extent.x + 0.46 && Math.abs(center.z - z) < extent.z + 0.46 && center.y - extent.y < spot.y + HEIGHT && center.y + extent.y > spot.y;
    });
    if (isOccupied) return;
    const isWet = spot.typeId === "minecraft:water" && spot.permutation.getState("liquid_depth") === 0;
    if (isNothing(metalIn(stack))) spot.setPermutation(BlockPermutation.resolve(PAN));
    else putDownFilled(player, spot);
    if (isWet) spot.setWaterlogged(true);
    playSound(dimension, "place.wood", { x, y, z });
    useUp(player);
}
