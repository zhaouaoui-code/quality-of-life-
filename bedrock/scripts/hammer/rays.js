// What is in the way between two places.
import { Direction } from "@minecraft/server";
import { sees } from "../lib/places.js";
import { add, normalize, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const AXES = /** @type {const} */ (["x", "y", "z"]);

/**
 * The first solid block on the way from one place to another one, and where its side is hit. Undefined if the way is free.
 * @param {Dimension} dimension @param {Vector3} from @param {Vector3} to @returns {{block: Block, place: Vector3, face: Direction} | undefined}
 */
export function findWall(dimension, from, to) {
    const way = { x: to.x - from.x, y: to.y - from.y, z: to.z - from.z };
    const steps = AXES.reduce((n, axis) => n + Math.abs(Math.floor(to[axis]) - Math.floor(from[axis])), 0) + 1;
    let hit;
    try {
        hit = dimension.getBlockFromRay(from, normalize(way), { maxDistance: steps, includePassableBlocks: false, includeLiquidBlocks: false });
    } catch { /* nothing is loaded there */ }
    if (!hit) return undefined;
    const { block, face, faceLocation } = hit;
    const axis = face === Direction.Up || face === Direction.Down ? "y" : face === Direction.East || face === Direction.West ? "x" : "z";
    // The far side of a whole block is not 1 but 0, because the next block begins there.
    const far = face === Direction.Up || face === Direction.East || face === Direction.South;
    // From inside of a block it is hit at once.
    const part = way[axis] === 0 ? 0 : (block[axis] + (faceLocation[axis] || Number(far)) - from[axis]) / way[axis];
    return part > 1 ? undefined : { block, face, place: add(from, times(way, Math.max(part, 0))) };
}

/** The closest place to this one that belongs to the world. Somebody can be above the highest block or below the lowest one, but the game knows no blocks and creates nothing there. @param {Dimension} dimension @param {Vector3} place @returns {Vector3} */
export function inWorld({ heightRange: { min, max } }, place) {
    return { ...place, y: Math.min(Math.max(place.y, min), max - 0.01) };
}

/** Where a way first touches a box, as a part of the way from 0 to 1. Undefined if it misses. @param {Vector3} from @param {Vector3} to @param {{center: Vector3, extent: Vector3}} box @param {number} [margin] */
export function findEntry(from, to, { center, extent }, margin = 0) {
    let first = 0, last = 1;
    for (const axis of AXES) {
        const way = to[axis] - from[axis], low = center[axis] - extent[axis] - margin - from[axis], high = center[axis] + extent[axis] + margin - from[axis];
        if (Math.abs(way) < 1e-9) {
            if (low > 0 || high < 0) return undefined;
            continue;
        }
        first = Math.max(first, Math.min(low / way, high / way));
        last = Math.min(last, Math.max(low / way, high / way));
    }
    return first <= last ? first : undefined;
}

/** @param {{center: Vector3, extent: Vector3}} box @param {Vector3} place @param {number} [margin] */
export const isInside = ({ center, extent }, place, margin = 0) => AXES.every((axis) => Math.abs(place[axis] - center[axis]) <= extent[axis] + margin);

/** Whether any part of somebody can be seen from a place. @param {Vector3} eye @param {Entity} entity */
export function seesSome(eye, entity) {
    const { center, extent } = entity.getAABB();
    return [0, 0.9, -0.9].some((high) => sees(entity.dimension, eye, { x: center.x, y: center.y + extent.y * high, z: center.z }));
}
