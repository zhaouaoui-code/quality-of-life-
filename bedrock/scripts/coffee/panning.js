// Panning for gold and iron: whoever holds the pan at a river scoops up wet sand and swirls it. What they find stays in the pan.
import { BlockPermutation, InputMode, system } from "@minecraft/server";
import { isReplaceable } from "../dynamite/matter.js";
import { showMessage } from "../lib/bar.js";
import { give, mayBuild, useUp, wear, worn } from "../lib/items.js";
import { blockAt, playSound } from "../lib/places.js";
import { add, distance } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { depositNear, findIn } from "./deposits.js";
import { DUST, GOLD, MOST, PIECES, isNothing, isPan, metalIn, panWith, stackOf } from "./metal.js";
import { putDownFilled } from "./metalpan.js";
import { NEXT, REACH, isBetweenWaves, isSurface, waterBefore, waterInView, waterNear } from "./rivers.js";
import { PAN } from "./roasts.js";
import { FIND, SCOOP, endScoop, panPlace, shine, showScoop, startScoop } from "./scoop.js";
import { scoopsLeft, takeScoop } from "./stretches.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Direction} Direction */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./metal.js").Metal} Metal */
/** @typedef {import("./rivers.js").Water} Water */
/**
 * @typedef {object} Panner Somebody who holds the button with a pan.
 * @property {Player} player
 * @property {number} slot where the pan is
 * @property {boolean} isUsing whether the game says that they use it
 * @property {number} until they hold it at least until this tick, because they clicked on something
 * @property {boolean} wasAtRiver whether they have looked at the water of a river since they pressed it
 * @property {number} ticks of this scoop
 * @property {boolean} isMoving whether others see them pan
 * @property {number} told when they were told that there is nothing here
 * @property {Water} [water] what they look at
 * @property {Vector3} [view] in which direction they looked then
 */

/** How high a pan is. */
const HEIGHT = 0.25;
/** When something comes into a pan, the game can end the use. Whoever still holds the button then clicks again, at least every so many ticks, also with a slow connection. */
const HELD = 20;
/** While somebody holds the button at a block, a click comes at least this often. */
const CLICKS = 8;
/** So long the pan stays where it is when something was found, until it is clear whether they go on. */
const PATIENCE = 8;
/** Somebody who holds the button puts down the next pan so many ticks after the last one. */
const AGAIN = 6;
/** How often somebody hears that there is nothing here, in ticks. */
const TELLS = 50;
/** Fingers on a touch screen don't aim. They mean the same water until they turn this far away, as the cosine, or go this far away. */
const SAME_WAY = 0.85, FAR = 6;

/** @type {Map<string, Panner>} */
const panners = new Map();
/** Until when a click can come from a button that somebody held when they found something. @type {Map<string, number>} */
const holding = new Map();
/** When somebody put a pan down last. @type {Map<string, number>} */
const laid = new Map();

/** Blocks that lie in rivers. The game doesn't put pans down next to them, because otherwise it would do that before anybody knows that they want to pan. putDown() does it. @param {Block} block */
export const isLoose = (block) => ["sand", "gravel", "dirt", "stone", "minecraft:is_shovel_item_destructible"].some((tag) => block.hasTag(tag)) && !block.typeId.endsWith("_button");

export const screens = {
    /** On a touch screen one tap is a whole scoop, because holding a finger on a block digs. @param {Player} player */
    isTouch: (player) => player.inputInfo.lastInputModeUsed === InputMode.Touch,
    /** Says something above the hotbar. @param {Player} player @param {string} what @param {string[]} [more] */
    say: (player, what, more) => showMessage(player, { translate: `quality_of_life.pan.${what}`, with: more }),
};

/**
 * Whether this click only comes because somebody goes on holding the button while they pan, or after a find. They don't want to put the pan down on the next best block.
 * @param {Player} player @param {boolean} isFirstEvent whether they have just pressed it. That always means something, however soon it comes after a find.
 */
export function stillHolds(player, isFirstEvent) {
    if (isFirstEvent) holding.delete(player.id);
    if (isFirstEvent || !(panners.get(player.id)?.wasAtRiver || system.currentTick <= (holding.get(player.id) ?? -1))) return false;
    holding.set(player.id, system.currentTick + HELD);
    return true;
}
/** Whether somebody means the water of a river when they click on this block. It can be too far away to pan there. Whoever sneaks wants to put the pan down. @param {Player} player @param {Block} block @param {Direction} face @param {Vector3} [faceLocation] */
export function riverBefore(player, block, face, faceLocation) {
    if (player.isSneaking || !mayBuild(player)) return undefined;
    // At the side of a block it can look as if the bank was in between. Only fingers on a touch screen click on something else than what is in the middle of the view
    return waterBefore(player, block, face, faceLocation) ?? (screens.isTouch(player) ? undefined : waterInView(player, undefined, Math.max(distance(player.getHeadLocation(), block.center()), REACH)));
}

/** @param {Player} player */
function pannerOf(player) {
    let one = panners.get(player.id);
    if (!one) panners.set(player.id, (one = { player, slot: player.selectedSlotIndex, isUsing: false, until: -1, wasAtRiver: false, ticks: 0, isMoving: false, told: -TELLS }));
    return one;
}
/** @param {Player} player */
export function startPanning(player) {
    if (player.isSneaking || !mayBuild(player)) return;
    const one = pannerOf(player);
    one.isUsing = true;
    if (screens.isTouch(player)) one.until = system.currentTick + CLICKS;
}
/** They clicked on a block and mean a river, either because its water is before the block or because their eyes are in the waves. @param {Player} player @param {Water} [water] */
export function clickAt(player, water) {
    if (!player.isValid || !isPan(worn(player)?.typeId)) return;
    const one = pannerOf(player);
    one.until = system.currentTick + CLICKS;
    if (!water || !screens.isTouch(player) || distance(player.getHeadLocation(), water.point) > REACH) return;
    one.water = water;
    one.view = player.getViewDirection();
}
/** @param {Player} player */
export function stopPanning(player) {
    const one = panners.get(player.id);
    if (!one) return;
    one.isUsing = false;
    if (!screens.isTouch(player)) one.until = -1;
}
/** Whoever holds a finger on the river digs in its bed, as far as the game knows. With a pan they want to pan. @param {Player} player @param {Block} block @param {Direction} face @returns {boolean} whether they do */
export function digsAt(player, block, face) {
    const water = screens.isTouch(player) ? riverBefore(player, block, face) : undefined;
    if (!water || !depositNear(water.block)) return false;
    system.run(() => clickAt(player, water));
    return true;
}
/** They go on digging. @param {Player} player */
export function goesOnDigging(player) {
    const one = panners.get(player.id);
    if (one && screens.isTouch(player)) one.until = system.currentTick + CLICKS;
}
/** @param {string} playerId */
export function forgetPanning(playerId) {
    panners.delete(playerId);
    holding.delete(playerId);
    laid.delete(playerId);
}

/** @param {Panner} one */
const holds = (one) => one.isUsing || system.currentTick <= one.until;

/** The pan goes back to where it is otherwise. @param {Panner} one */
function rest(one) {
    one.ticks = 0;
    if (!one.isMoving) return;
    one.isMoving = false;
    endScoop(one.player);
}
/** @param {Panner} one */
function end(one) {
    panners.delete(one.player.id);
    rest(one);
}

/** The water that somebody looks at. @param {Panner} one */
function look(one) {
    const { player, water, view } = one;
    if (!screens.isTouch(player)) return waterInView(player);
    const now = player.getViewDirection(), turned = view && view.x * now.x + view.y * now.y + view.z * now.z;
    if (water && turned && turned > SAME_WAY && distance(player.getHeadLocation(), water.point) < FAR && water.block.isValid && isSurface(water.block)) return water;
    one.view = now;
    return waterNear(player);
}

/** Called in every tick. */
export function pan() {
    const now = system.currentTick;
    for (const [id, one] of panners) {
        const { player } = one;
        if (!player.isValid) {
            panners.delete(id);
            continue;
        }
        if (player.selectedSlotIndex !== one.slot || !isPan(worn(player)?.typeId) || !mayBuild(player)) {
            end(one);
            continue;
        }
        if (one.ticks >= SCOOP) {
            if (!holds(one)) {
                const isUnclear = now <= (holding.get(id) ?? -1);
                if (!isUnclear || ++one.ticks > SCOOP + PATIENCE) end(one);
                continue;
            }
            one.ticks = 0;
        }
        // What comes after the find is only there to be seen
        if (one.ticks < FIND) {
            const goesOn = one.ticks > 0 && screens.isTouch(player);
            if (!holds(one) && !goesOn) {
                end(one);
                continue;
            }
            one.water = look(one);
            one.wasAtRiver ||= one.water !== undefined;
            if (!one.water && isBetweenWaves(player)) tell(one, "below");
            if (!one.water || (one.ticks === 0 && !begin(one, one.water))) {
                rest(one);
                continue;
            }
        }
        if (one.water) showScoop(player, one.water, one.ticks);
        if (++one.ticks === FIND && one.water) finish(one, one.water);
    }
}

/** Starts a scoop, if there is anything in the river. @param {Panner} one @param {Water} water */
function begin(one, water) {
    const { player } = one, { block } = water, isPoor = !depositNear(block);
    if (isPoor || !scoopsLeft(block)) {
        tell(one, isPoor ? "none" : "empty");
        return false;
    }
    startScoop(player, water, !one.isMoving);
    one.isMoving = true;
    return true;
}
/** @param {Panner} one @param {"none" | "empty" | "below"} what */
function tell(one, what) {
    if (system.currentTick - one.told < TELLS) return;
    one.told = system.currentTick;
    screens.say(one.player, what);
}

/** @param {Panner} one @param {Water} water */
function finish(one, water) {
    const { player } = one, { block } = water, deposit = depositNear(block);
    // Somebody else can have been faster
    if (!deposit || !takeScoop(block)) {
        tell(one, deposit ? "empty" : "none");
        rest(one);
        return;
    }
    const found = findIn(deposit);
    if (isNothing(found)) return;
    keep(player, found, panPlace(player, water));
    shine(player, water);
}

/** Puts something into the pan in the hand. What no longer fits falls down in front of them. @param {Player} player @param {Metal} found @param {Vector3} at */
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
    tellFound(player, found);
}

/** @param {Player} player @param {Metal} found */
function tellFound(player, found) {
    const kind = found.findIndex((amount) => amount > 0), amount = found[kind], isMetal = kind !== DUST, where = player.getHeadLocation();
    const name = `${PIECES[kind]}${amount > 1 ? "s" : ""}${isMetal && found[DUST] ? ".dust" : ""}`;
    screens.say(player, `found.${name}`, amount > 1 ? [String(amount)] : []);
    if (isMetal) playSound(player.dimension, "hit.amethyst_cluster", where, { volume: 0.8, pitch: 1.1 + Math.random() * 0.1 });
    if (kind < GOLD) playSound(player.dimension, "note.bell", where, { volume: 0.8, pitch: 1.6 });
    if (found[DUST]) playSound(player.dimension, "brush_completed.suspicious_sand", where, { volume: 0.7 });
}

/** Puts a pan down next to one of the blocks that lie in rivers. Everywhere else the game does that. @param {Player} player @param {Block} block @param {Direction} face @param {boolean} isFirstEvent whether they have just pressed the button */
export function putDown(player, block, face, isFirstEvent) {
    if (!isFirstEvent && system.currentTick - (laid.get(player.id) ?? -AGAIN) < AGAIN) return;
    const { dimension } = block, spot = isReplaceable(block) ? block : blockAt(dimension, add(block.location, NEXT[face])), stack = worn(player);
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
    laid.set(player.id, system.currentTick);
    useUp(player);
}
