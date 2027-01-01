/** @typedef {import("@minecraft/server").Player} Player */

/** The game saves the speed of players, so what it was without the armor is kept on them, for whoever leaves with the armor on. */
const NATURAL = "quality_of_life:natural_speed";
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
        player.setDynamicProperty(NATURAL, undefined);
        if (natural !== now) movement.setCurrentValue(natural);
        return;
    }
    const made = natural * factor;
    faster.set(player.id, { natural, made });
    if (natural !== last?.natural) player.setDynamicProperty(NATURAL, natural);
    if (Math.abs(now - made) >= 1e-5) movement.setCurrentValue(made);
}

/** For somebody who has just joined. The speed of everybody else stays as it is, because it may come from a potion. @param {Player} player */
export function restore(player) {
    const natural = player.getDynamicProperty(NATURAL);
    if (typeof natural !== "number") return;
    player.setDynamicProperty(NATURAL, undefined);
    player.getComponent("minecraft:movement")?.setCurrentValue(natural);
}

/** @param {string} playerId */
export const forget = (playerId) => void faster.delete(playerId);
