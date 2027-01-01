// What is below somebody in the air: water, or something to stand on.
import { Direction } from "@minecraft/server";
import { blockAt } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const WATERS = new Set(["minecraft:water", "minecraft:flowing_water", "minecraft:bubble_column"]);
/** How much of a block is water where the water ends. */
const FULL = 8 / 9;

/** Also where the water is around a plant, a fence and the like. @param {Block | undefined} block */
const isWet = (block) => block !== undefined && (WATERS.has(block.typeId) || block.isWaterlogged);

/** How high the water stands in a block that has some, from 0 to 1. @param {Block} block */
function levelIn(block) {
    if (isWet(blockAt(block.dimension, { ...block.location, y: block.y + 1 }))) return 1;
    const depth = block.permutation.getState("liquid_depth");
    // Water that falls is as high as a whole block
    return typeof depth === "number" && depth < 8 ? 1 - (depth + 1) / 9 : FULL;
}

/** Whether there is something solid within so many blocks below a place. @param {Dimension} dimension @param {Vector3} from @param {number} far */
function isSolidBelow(dimension, from, far) {
    // The game can look a little further than it is told to
    const maxDistance = Math.floor(from.y) - Math.floor(from.y - far) + 1;
    const hit = dimension.getBlockFromRay(from, { x: 0, y: -1, z: 0 }, { maxDistance, includePassableBlocks: false, includeLiquidBlocks: false });
    if (!hit) return false;
    // At the top of a whole block it says 0
    const top = hit.block.y + (hit.face === Direction.Up && hit.faceLocation.y < 0.001 ? 1 : hit.faceLocation.y);
    return from.y - top <= far;
}

/** Whether any part of the feet has something solid so close below it. @param {Player} player @param {number} far */
export function isCloseAbove(player, far) {
    const { dimension, location: feet } = player, { extent } = player.getAABB();
    const wide = extent.x - 0.01;
    return [[0, 0], [-wide, -wide], [-wide, wide], [wide, -wide], [wide, wide]].some(([x, z]) => isSolidBelow(dimension, { x: feet.x + x, y: feet.y + 0.01, z: feet.z + z }, far));
}

/**
 * How high the surface is that somebody swims at, or that is the first thing below the feet. Undefined if there is something else, nothing so far down, or water over the head.
 * @param {Player} player @param {number} far
 */
export function findSurface(player, far) {
    const { dimension, location: feet } = player;
    let y = Math.floor(feet.y), block = blockAt(dimension, feet);
    if (block && isWet(block) && feet.y < y + levelIn(block)) {
        const { center, extent } = player.getAABB(), head = center.y + extent.y;
        for (let above = blockAt(dimension, { ...feet, y: y + 1 }); above && isWet(above) && y + 1 < head; above = blockAt(dimension, { ...feet, y: y + 1 })) {
            block = above;
            y++;
        }
        const surface = y + levelIn(block);
        return surface < head ? surface : undefined;
    }
    for (; block && feet.y - y - 1 < far; block = blockAt(dimension, { ...feet, y: --y })) {
        if (isWet(block)) {
            const surface = y + levelIn(block), down = feet.y - surface;
            return down <= far && !isSolidBelow(dimension, feet, down) ? surface : undefined;
        }
        // Lava
        if (block.isLiquid) return undefined;
    }
    return undefined;
}
