import { world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** The block at a place, or undefined where nothing is loaded or the world ends. Never throws. @param {Dimension} dimension @param {Vector3} location */
export function blockAt(dimension, location) {
    try {
        return dimension.getBlock(location);
    } catch {
        return undefined;
    }
}

/** Plays a sound for everybody near. @param {Dimension} dimension @param {string} sound @param {Vector3} location @param {{pitch?: number, volume?: number}} [options] */
export function playSound(dimension, sound, location, options) {
    try {
        dimension.playSound(sound, location, options);
    } catch { /* nothing is loaded there */ }
}

/** Shows particles. Never throws. @param {Dimension} dimension @param {string} particle @param {Vector3} location @param {import("@minecraft/server").MolangVariableMap} [variables] */
export function showParticle(dimension, particle, location, variables) {
    try {
        dimension.spawnParticle(particle, location, variables);
    } catch { /* nothing is loaded there */ }
}

/** Whether a straight line between two places is free of solid blocks. @param {Dimension} dimension @param {Vector3} from @param {Vector3} to */
export function sees(dimension, from, to) {
    const way = { x: to.x - from.x, y: to.y - from.y, z: to.z - from.z };
    const length = Math.hypot(way.x, way.y, way.z);
    if (length < 0.01) return true;
    try {
        return !dimension.getBlockFromRay(from, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: length, includePassableBlocks: false, includeLiquidBlocks: false });
    } catch {
        return false;
    }
}

export const mobsMayChangeBlocks = () => world.gameRules.mobGriefing;
export const tntExplodes = () => world.gameRules.tntExplodes;
