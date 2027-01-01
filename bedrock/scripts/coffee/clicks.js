// Tells one click from holding the button.
import { system } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */

/** While somebody holds the button, a click comes at least this often. */
const HELD = 6;

/** When somebody clicked on a pan the last time, and whether that put something in. @type {Map<string, {tick: number, putsIn: boolean}>} */
const clicks = new Map();
/** @param {string} playerId */
export const forgetClicks = (playerId) => void clicks.delete(playerId);

/** Holding the button goes on putting in. It never takes out, or the beans would go in and out. @param {Player} player @param {boolean} putsIn */
export function isNewClick(player, putsIn) {
    const last = clicks.get(player.id), isHeld = last !== undefined && system.currentTick - last.tick <= HELD;
    const counts = !isHeld || (putsIn && last.putsIn);
    clicks.set(player.id, { tick: system.currentTick, putsIn: counts ? putsIn : last.putsIn });
    return counts;
}

/** Whoever still holds the button after they put a pan down doesn't empty it at once. @param {Player} player */
export const wasPutDown = (player) => void clicks.set(player.id, { tick: system.currentTick, putsIn: false });
