// A katana in each hand: the clicks that hit somebody follow a pattern. First comes a swing, then two cuts, and then three.
import { EquipmentSlot, system, world } from "@minecraft/server";
import { worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { isAlive } from "../lib/who.js";
import { isGuarding } from "./guarding.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{player: Player, slot: number, dimension: string, next: number, tick: number, came: number}} Pattern next: what the next click is, 0 for a swing, 1 for two cuts, 2 for three. tick: when the last click that counted should have come. came: when it really did. */

/** The Slash Katana and the Dash Katana. */
export const KATANA = "quality_of_life:katana", DASH_KATANA = "quality_of_life:dash_katana";
/** @param {import("@minecraft/server").ItemStack | undefined} stack */
export const isKatana = (stack) => stack?.typeId === KATANA || stack?.typeId === DASH_KATANA;
/** A swing, two cuts, three cuts. */
const STEPS = 3;
/** The next click goes on with the pattern if it comes so many ticks after the last one, or earlier. */
const PATIENCE = 30;
/** So many ticks are between two clicks that count, because nobody can be hurt any sooner again by the same. Whoever hits somebody else earlier does that with one katana, and it doesn't count. */
export const APART = 10;
/** So many ticks a click can lose on its way to the server. If it comes that much too early or too late, it still is what the player saw. The next one counts from when this one should have come, so that nobody gets more clicks out of it. */
export const LOST = 2;

/** @type {Map<string, Pattern>} */
const patterns = new Map();

/** Whether a player has a katana in each hand and hasn't crossed them just now. @param {Player} player */
export const holdsTwo = (player) => !isGuarding(player) && hasTwo(player);
/** Any two do, also one of each. @param {Player} player */
export const hasTwo = (player) => isKatana(worn(player)) && isKatana(worn(player, EquipmentSlot.Offhand));
/** Whether a player has one of this kind in each hand. Only two of the same kind can be crossed. @param {Player} player @param {string} katana */
export const hasPair = (player, katana) => [EquipmentSlot.Mainhand, EquipmentSlot.Offhand].every((slot) => worn(player, slot)?.typeId === katana);

/** @param {Pattern} pattern @param {number} now */
const goesOn = ({ player, slot, dimension, tick }, now) => now - tick <= PATIENCE + LOST && player.isValid && isAlive(player) && player.dimension.id === dimension && player.selectedSlotIndex === slot && holdsTwo(player);

/**
 * What a click of somebody with two katanas is if it hits somebody at this moment.
 * @param {Player} player @param {number} now
 * @returns {number | undefined} 0 for a swing, 1 for two cuts, 2 for three, and nothing if it comes too early to count
 */
export function stepAt(player, now) {
    const pattern = patterns.get(player.id);
    return pattern && now - pattern.tick < APART - LOST ? undefined : nextAt(player, now);
}

/** The same, but also tells it if it is still too early for it. @param {Player} player @param {number} now */
export function nextAt(player, now) {
    const pattern = patterns.get(player.id);
    return pattern && goesOn(pattern, now) ? pattern.next : 0;
}

/** Called when a click of somebody with two katanas hurt somebody. Tells the same as stepAt(). @param {Player} player @param {number} now */
export function count(player, now) {
    const step = stepAt(player, now), last = patterns.get(player.id)?.tick ?? -Infinity;
    if (step !== undefined) patterns.set(player.id, { player, slot: player.selectedSlotIndex, dimension: player.dimension.id, next: (step + 1) % STEPS, tick: Math.max(now, last + APART), came: now });
    return step;
}

/** Whether what a click began may still go on: nobody put a katana away, died or went to another dimension since then, not even for a moment. @param {Player} player @param {number} tick when that click was */
export function isUnbroken(player, tick) {
    const pattern = patterns.get(player.id);
    return pattern?.came === tick && goesOn(pattern, system.currentTick);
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
    if (id === "quality_of_life:katana_next" && player) patterns.set(player.id, { player, slot: player.selectedSlotIndex, dimension: player.dimension.id, next: Number(message), tick: system.currentTick - APART, came: system.currentTick - APART });
});
