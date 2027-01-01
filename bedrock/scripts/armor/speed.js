/** @typedef {import("@minecraft/server").Player} Player */

/** What the speed on land was before, and what it was set to. @type {Map<string, {natural: number, made: number}>} */
const faster = new Map();

/** Makes a player faster on land, together with whatever else does. @param {Player} player @param {number} factor 1 for the normal speed */
export function setLandSpeed(player, factor) {
    const movement = player.getComponent("minecraft:movement");
    if (!movement) return;
    const now = movement.currentValue;
    const last = faster.get(player.id);
    // running or a potion has changed it since
    const natural = last && Math.abs(now - last.made) < 1e-5 ? last.natural : now;
    if (factor === 1) {
        if (!last) return;
        faster.delete(player.id);
        if (natural !== now) movement.setCurrentValue(natural);
        return;
    }
    const made = natural * factor;
    faster.set(player.id, { natural, made });
    if (Math.abs(now - made) >= 1e-5) movement.setCurrentValue(made);
}

/** The game saves the speed of players, so whoever joins starts with the normal one. @param {Player} player */
export function resetSpeeds(player) {
    faster.delete(player.id);
    player.getComponent("minecraft:movement")?.resetToDefaultValue();
    player.getComponent("minecraft:underwater_movement")?.resetToDefaultValue();
}

/** @param {string} playerId */
export const forget = (playerId) => void faster.delete(playerId);
