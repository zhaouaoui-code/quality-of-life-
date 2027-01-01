import { Direction } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, y: number, z: number, top: number, distance: number, type: string}} Piece One block of the ground. top: how high it is. distance: how far it is from the middle. */

/** Carpets, pressure plates and a little snow only lie on the ground. */
const MIN_HEIGHT = 0.5;
const DOWN = { x: 0, y: -1, z: 0 };

/** The first thing from a height down to a block, or nothing, also where the world isn't loaded. @param {Dimension} dimension @param {number} x @param {number} from @param {number} z @param {number} lowest */
function lookDown(dimension, x, from, z, lowest) {
    try {
        // The distance is the number of steps to other blocks, and 0 would find nothing at all.
        const hit = dimension.getBlockFromRay({ x: x + 0.5, y: from, z: z + 0.5 }, DOWN, { maxDistance: Math.max(Math.floor(from) - lowest, 1), includePassableBlocks: false, includeLiquidBlocks: false });
        return hit && hit.block.y >= lowest ? hit : undefined;
    } catch {
        return undefined;
    }
}

/** How high a block is that was hit. Seen from inside, the whole block is there. Seen from above, the end of a whole block is the beginning of the next one. @param {import("@minecraft/server").BlockRaycastHit} hit */
const heightOf = (hit) => (hit.face === Direction.Down ? 1 : hit.faceLocation.y || 1);

/**
 * The ground of a column: at this height, or up to so many blocks above or below.
 * @param {Dimension} dimension @param {number} x @param {number} y @param {number} z @param {number} up 0 or 1 @param {number} down
 * @returns {{y: number, top: number, type: string} | undefined} nothing if there is a wall or a chasm
 */
function findGround(dimension, x, y, z, up, down) {
    const highest = y + up, lowest = y - down;
    // A little above the block, so that it is seen from outside.
    let from = highest + 1.001;
    while (from > lowest) {
        const hit = lookDown(dimension, x, from, z, lowest);
        if (!hit) return undefined;
        const at = hit.block.y;
        if (at > highest) {
            // This only hangs over it.
            from = highest + 0.999;
            continue;
        }
        const height = heightOf(hit);
        if (height >= MIN_HEIGHT) {
            const above = up && at === highest ? lookDown(dimension, x, at + 1.999, z, at + 1) : undefined;
            // Two blocks higher than the ground before is a wall.
            if (above && heightOf(above) >= MIN_HEIGHT) return undefined;
            return { y: at, top: at + height, type: hit.block.typeId };
        }
        from = at - 0.001;
    }
    return undefined;
}

/** The ground below a place, up to so many blocks down. @param {Dimension} dimension @param {Vector3} place @param {number} down */
export const groundBelow = (dimension, place, down) => findGround(dimension, Math.floor(place.x), Math.floor(place.y), Math.floor(place.z), 0, down);

/**
 * The ground that an earthquake runs over. It goes up and down one block at a time, but walls and chasms stop it.
 * @param {Dimension} dimension @param {Vector3} center @param {number} radius
 * @returns {Map<string, Piece>} by column
 */
export function groundAround(dimension, center, radius) {
    /** @type {Map<string, Piece>} */
    const pieces = new Map();
    /** @type {Piece[]} */
    const open = [];
    /** @param {number} x @param {number} y @param {number} z */
    const look = (x, y, z) => {
        const column = `${x},${z}`, distance = Math.hypot(x + 0.5 - center.x, z + 0.5 - center.z);
        if (pieces.has(column) || distance > radius && open.length) return;
        const ground = findGround(dimension, x, y, z, 1, 1);
        if (!ground) return;
        const piece = { x, z, distance, ...ground };
        pieces.set(column, piece);
        open.push(piece);
    };
    look(Math.floor(center.x), Math.floor(center.y - 0.2), Math.floor(center.z));
    for (let i = 0; i < open.length; i++) {
        const { x, y, z } = open[i];
        look(x + 1, y, z);
        look(x - 1, y, z);
        look(x, y, z + 1);
        look(x, y, z - 1);
    }
    return pieces;
}
