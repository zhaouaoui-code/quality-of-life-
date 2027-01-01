// A katana in each hand: the clicks that hit somebody follow a pattern. First comes a strike as with one katana, then a one-two, and then another one-two.
import { EquipmentSlot, system, world } from "@minecraft/server";
import { worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { isAlive } from "../lib/who.js";
import { isGuarding } from "./guarding.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{player: Player, slot: number, dimension: string, next: number, tick: number}} Pattern next: what the next click is, 0 for a strike, 1 or 2 for a one-two. tick: when the last click came that counted. */

export const KATANA = "quality_of_life:katana";
/** A strike and two one-twos. */
const STEPS = 3;
/** The next click goes on with the pattern if it comes so many ticks after the last one, or earlier. */
const PATIENCE = 30;
/** As long as a katana in Java needs until it hits with almost all of its force again. Whoever hits somebody else earlier does that with one katana, and it doesn't count. */
const CHARGE = 9;

/** @type {Map<string, Pattern>} */
const patterns = new Map();

/** Whether a player has a katana in each hand and isn't just blocking with them. @param {Player} player */
export const holdsTwo = (player) => !isGuarding(player) && hasTwo(player);
/** @param {Player} player */
export const hasTwo = (player) => worn(player)?.typeId === KATANA && worn(player, EquipmentSlot.Offhand)?.typeId === KATANA;

/** @param {Pattern} pattern @param {number} now */
const goesOn = ({ player, slot, dimension, tick }, now) => now - tick <= PATIENCE && player.isValid && isAlive(player) && player.dimension.id === dimension && player.selectedSlotIndex === slot && holdsTwo(player);

/**
 * Called when a click of somebody with two katanas hurt somebody.
 * @param {Player} player @param {number} now
 * @returns {number} what it is: 1 for the first one-two and 2 for the other one, 0 for a strike or if it doesn't count
 */
export function count(player, now) {
    const pattern = patterns.get(player.id);
    if (pattern && now - pattern.tick < CHARGE) return 0;
    const step = pattern && goesOn(pattern, now) ? pattern.next : 0;
    patterns.set(player.id, { player, slot: player.selectedSlotIndex, dimension: player.dimension.id, next: (step + 1) % STEPS, tick: now });
    return step;
}

// Whoever puts a katana away and takes it out again starts over
every(1, () => {
    for (const [id, pattern] of patterns) if (!goesOn(pattern, system.currentTick)) patterns.delete(id);
});
// With some game rules one dies and is back before that is noticed
world.afterEvents.entityDie.subscribe(({ deadEntity }) => patterns.delete(deadEntity.id), { entityTypes: ["minecraft:player"] });

// A test can say what the next click is
if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message, sourceEntity }) => {
    const player = /** @type {Player | undefined} */ (sourceEntity);
    if (id === "quality_of_life:katana_next" && player) patterns.set(player.id, { player, slot: player.selectedSlotIndex, dimension: player.dimension.id, next: Number(message), tick: system.currentTick - CHARGE });
});
