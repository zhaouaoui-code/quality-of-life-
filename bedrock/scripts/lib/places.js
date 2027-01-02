import { BlockPermutation, Direction, world } from "@minecraft/server";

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

/** What is right above a block. Its own above() and below() throw at the end of the world. @param {import("@minecraft/server").Block} block */
export const blockAbove = ({ dimension, location }) => blockAt(dimension, { ...location, y: location.y + 1 });
/** What is right below a block. @param {import("@minecraft/server").Block} block */
export const blockBelow = ({ dimension, location }) => blockAt(dimension, { ...location, y: location.y - 1 });

/** The biome at a place, or undefined where nothing is loaded or the world ends. Never throws. @param {Dimension} dimension @param {Vector3} location */
export function biomeAt(dimension, location) {
    try {
        return dimension.getBiome(location);
    } catch {
        return undefined;
    }
}

/** The bedrock that is put into every chunk of the Overworld that is made with this add-on (gen/corn.py), and where in its chunk. Nothing else looks for it, and nobody can take it away. */
const MARK = { x: 8, y: -64, z: 8 }, INFINIBURN = "infiniburn_bit";
export const markOfNewLand = () => BlockPermutation.resolve("minecraft:bedrock", { [INFINIBURN]: true });
/** Where a Colory may stand there is its own hidden block instead, until the add-on was there (gen/colory.py). */
const COLORY = "quality_of_life:colory_seed";
/** Whether a chunk was made with this add-on. What grows by itself stays out of older ones, because somebody may have built there. @param {Dimension} dimension @param {number} x @param {number} z its corner */
export function isNewChunk(dimension, x, z) {
    const mark = blockAt(dimension, { x: x + MARK.x, y: MARK.y, z: z + MARK.z });
    return mark?.typeId === COLORY || mark?.permutation.getState(INFINIBURN) === true;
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

/** So far inside of the box of somebody, so that the edge isn't the ground that they stand on. */
const INSIDE = 0.1;
/**
 * Where something that was thrown hits somebody. The game lets it hit them a little beside their box, and with somebody small that is often in the ground, where nothing gets out.
 * @param {import("@minecraft/server").ProjectileHitEntityAfterEvent} event @returns {Vector3}
 */
export function placeOfHit(event) {
    const { location } = event, victim = event.getEntityHit()?.entity;
    if (!victim?.isValid) return location;
    if (victim) return location;
    const { center, extent } = victim.getAABB();
    /** @param {"x" | "y" | "z"} axis */
    const inside = (axis) => {
        const room = Math.max(extent[axis] - INSIDE, 0), place = Math.min(Math.max(location[axis], center[axis] - room), center[axis] + room);
        // The dragon is larger than her box.
        return Math.abs(place - location[axis]) < 1 ? place : location[axis];
    };
    return { x: inside("x"), y: inside("y"), z: inside("z") };
}

/**
 * Whether a straight line between two places is free of solid blocks.
 * The maxDistance of Bedrock is not a length: it is the number of steps from one block to the next one, sideways, up or down. So a slanted line needs more of them than it is long.
 * @param {Dimension} dimension @param {Vector3} from @param {Vector3} to
 */
export function sees(dimension, from, to) {
    const way = { x: to.x - from.x, y: to.y - from.y, z: to.z - from.z };
    const length = Math.hypot(way.x, way.y, way.z);
    const steps = Math.abs(Math.floor(to.x) - Math.floor(from.x)) + Math.abs(Math.floor(to.y) - Math.floor(from.y)) + Math.abs(Math.floor(to.z) - Math.floor(from.z));
    if (!steps) return true;
    try {
        const hit = dimension.getBlockFromRay(from, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: steps, includePassableBlocks: false, includeLiquidBlocks: false });
        return !hit || isBeyond(hit, from, way);
    } catch {
        return false;
    }
}

/** Whether a ray only hit something behind its end, such as the slab that the end is right above. @param {import("@minecraft/server").BlockRaycastHit} hit @param {Vector3} from @param {Vector3} way */
function isBeyond({ block, face, faceLocation }, from, way) {
    const axis = face === Direction.Up || face === Direction.Down ? "y" : face === Direction.East || face === Direction.West ? "x" : "z";
    // The far side of a whole block is not 1 but 0, because the next block begins there.
    const far = face === Direction.Up || face === Direction.East || face === Direction.South;
    return (block[axis] + (faceLocation[axis] || Number(far)) - from[axis]) / way[axis] > 1;
}

export const mobsMayChangeBlocks = () => world.gameRules.mobGriefing;
export const tntExplodes = () => world.gameRules.tntExplodes;
