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
/** The feet are on the ground if they are this close to it. A jump that has just begun is not further away than this either. */
const CLOSE = 0.5;

/** Also where the water is around a plant, a fence and the like. @param {Block | undefined} block */
const isWet = (block) => block !== undefined && (WATERS.has(block.typeId) || block.isWaterlogged);

/** How high the water stands in a block that has some, from 0 to 1. @param {Block} block */
function levelIn(block) {
    if (isWet(blockAt(block.dimension, { ...block.location, y: block.y + 1 }))) return 1;
    const depth = block.permutation.getState("liquid_depth");
    // Water that falls is as high as a whole block
    return typeof depth === "number" && depth < 8 ? 1 - (depth + 1) / 9 : FULL;
}

/** How high the first solid thing below a place is, or undefined if there is none so far down. @param {Dimension} dimension @param {Vector3} from @param {number} far */
function solidBelow(dimension, from, far) {
    const steps = Math.floor(from.y) - Math.floor(from.y - far);
    const hit = steps ? dimension.getBlockFromRay(from, { x: 0, y: -1, z: 0 }, { maxDistance: steps, includePassableBlocks: false, includeLiquidBlocks: false }) : undefined;
    // At the top of a whole block the game says 0
    return hit && hit.block.y + (hit.face === Direction.Up && hit.faceLocation.y < 0.001 ? 1 : hit.faceLocation.y);
}

/** Whether somebody stands on something, or has just jumped off it. @param {Player} player */
export function isNearGround(player) {
    const { dimension, location: feet } = player, { extent } = player.getAABB();
    const wide = extent.x - 0.01;
    return player.isOnGround || [[0, 0], [-wide, -wide], [-wide, wide], [wide, -wide], [wide, wide]].some(([x, z]) => solidBelow(dimension, { x: feet.x + x, y: feet.y + 0.01, z: feet.z + z }, CLOSE) !== undefined);
}

/** Whether a place is in water. @param {Dimension} dimension @param {Vector3} place */
function isIn(dimension, place) {
    const block = blockAt(dimension, place);
    return block !== undefined && isWet(block) && place.y < block.y + levelIn(block);
}

/**
 * How high the surface is that somebody swims at, or that is the first thing below the feet. Undefined if there is something else, nothing so far down, or water over the head.
 * @param {Player} player @param {number} far
 */
export function findSurface(player, far) {
    const { dimension, location: feet } = player;
    if (isIn(dimension, player.getHeadLocation())) return undefined;
    if (isIn(dimension, feet)) {
        let y = Math.floor(feet.y);
        while (isWet(blockAt(dimension, { ...feet, y: y + 1 }))) y++;
        const top = blockAt(dimension, { ...feet, y });
        return top && y + levelIn(top);
    }
    for (let y = Math.floor(feet.y); y + 1 > feet.y - far; y--) {
        const block = blockAt(dimension, { ...feet, y });
        if (!block) return undefined;
        if (isWet(block)) {
            const surface = y + levelIn(block);
            return feet.y - surface <= far && (solidBelow(dimension, feet, feet.y - surface) ?? -Infinity) < surface ? surface : undefined;
        }
        // Lava
        if (block.isLiquid) return undefined;
    }
    return undefined;
}
