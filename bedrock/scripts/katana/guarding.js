// Who has two katanas crossed to block right now. Nobody hits with them meanwhile. guard.js does the rest.

/** @typedef {import("@minecraft/server").Player} Player */

/** @type {Set<string>} */
const guarding = new Set();

/** @param {Player} player */
export const isGuarding = (player) => guarding.has(player.id);

/** @param {string} playerId @param {boolean} on */
export function setGuarding(playerId, on) {
    if (on) guarding.add(playerId);
    else guarding.delete(playerId);
}
