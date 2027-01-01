// Panning for gold: whoever holds the pan on sand or gravel in a desert or a mesa sifts it away, and sometimes finds a nugget in it.
import { BlockPermutation, Direction, ItemStack, MolangVariableMap } from "@minecraft/server";
import { isReplaceable } from "../dynamite/matter.js";
import { mayBuild, useUp, worn } from "../lib/items.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { add, key } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { PAN } from "./roasts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** What can have gold in it, and what it sounds like. @type {Record<string, {name: string, sound: string}>} */
const GROUND = {
    "minecraft:sand": { name: "sand", sound: "sand" }, "minecraft:red_sand": { name: "red_sand", sound: "sand" }, "minecraft:gravel": { name: "gravel", sound: "gravel" },
};
/** One in so many blocks has gold in it. */
const MESA_ODDS = 4, DESERT_ODDS = 8;
/** How long one block takes, in ticks. */
const SIFT = 40;
/** Two shakes a second. */
const SHAKE_EVERY = 10;
const REACH = 5.5;
/** How high a pan is. */
const HEIGHT = 0.25;

/** @type {Record<Direction, Vector3>} */
const NEXT = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.East]: { x: 1, y: 0, z: 0 }, [Direction.West]: { x: -1, y: 0, z: 0 },
};

/** Who holds the button with a pan, which block they sift, and for how many ticks. @type {Map<string, {player: Player, at?: string, ticks: number}>} */
const sifting = new Map();

/** Whether the game leaves it to putDown() to place a pan next to this block. @param {Block} block */
export const isLoose = (block) => block.hasTag("sand") || block.hasTag("gravel");

/** One in this many blocks has gold in it, or none if this is 0. @param {Block} block */
function oddsAt({ dimension, location }) {
    const biome = dimension.getBiome(location);
    return biome.hasTags(["mesa"]) ? MESA_ODDS : biome.hasTags(["desert"]) ? DESERT_ODDS : 0;
}

/** @param {Player} player @param {Block} block */
export const canSift = (player, block) => block.typeId in GROUND && mayBuild(player) && oddsAt(block) > 0;

/** Whoever sneaks wants to put the pan down. @param {Player} player */
export function startSifting(player) {
    if (!player.isSneaking) sifting.set(player.id, { player, ticks: 0 });
}
/** @param {string} playerId */
export const stopSifting = (playerId) => void sifting.delete(playerId);

/** Called in every tick. */
export function sift() {
    for (const [id, one] of sifting) {
        const { player } = one;
        if (!player.isValid || worn(player)?.typeId !== PAN) {
            sifting.delete(id);
            continue;
        }
        const hit = player.getBlockFromViewDirection({ maxDistance: REACH });
        if (!hit || !canSift(player, hit.block)) {
            one.at = undefined;
            continue;
        }
        const { block, face, faceLocation } = hit, at = `${block.dimension.id} ${block.typeId} ${key(block.location)}`;
        one.ticks = one.at === at ? one.ticks + 1 : 0;
        one.at = at;
        const { name, sound } = GROUND[block.typeId];
        if (one.ticks % 2 === 0) throwDust(block, name, add(add(block.location, faceLocation), { x: NEXT[face].x / 16, y: NEXT[face].y / 16, z: NEXT[face].z / 16 }), 3, 0.2);
        if (one.ticks % SHAKE_EVERY === 0) playSound(block.dimension, `brush.suspicious_${sound}`, block.center(), { pitch: 0.9 + Math.random() * 0.2 });
        if (one.ticks < SIFT) continue;
        one.at = undefined;
        siftAway(block);
    }
}

/** @param {Block} block */
function siftAway(block) {
    const { dimension } = block, { name, sound } = GROUND[block.typeId], middle = block.center(), odds = oddsAt(block);
    throwDust(block, name, middle, 50, 0.45);
    block.setType("minecraft:air");
    playSound(dimension, `dig.${sound}`, middle, { pitch: 0.8 });
    if (Math.random() * odds < 1) dimension.spawnItem(new ItemStack("minecraft:gold_nugget", odds === MESA_ODDS ? 1 + Math.floor(Math.random() * 2) : 1), middle);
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
    const { dimension } = block, spot = blockAt(dimension, add(block.location, NEXT[face]));
    if (!spot || !(isReplaceable(spot) || spot.isLiquid) || worn(player)?.typeId !== PAN || !mayBuild(player)) return;
    const { x, y, z } = spot.center();
    const isOccupied = dimension.getEntities({ location: { x, y, z }, maxDistance: 8 }).some((entity) => {
        if (!isAlive(entity)) return false;
        const { center, extent } = entity.getAABB();
        return Math.abs(center.x - x) < extent.x + 0.46 && Math.abs(center.z - z) < extent.z + 0.46 && center.y - extent.y < spot.y + HEIGHT && center.y + extent.y > spot.y;
    });
    if (isOccupied) return;
    spot.setPermutation(BlockPermutation.resolve(PAN));
    playSound(dimension, "place.wood", { x, y, z });
    useUp(player);
}
