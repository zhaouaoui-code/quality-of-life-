// Finds the water of a river that somebody looks at.
import { Direction } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { add, distance } from "../lib/vectors.js";
import { isRiver } from "./deposits.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{block: Block, point: Vector3}} Water A block of water at the surface, and the place on it that somebody looks at. */

/** From the eyes to the water. */
const REACH = 5;
/** The game counts a way from block to block, sideways, up and down. */
const STEPS = 12;
/** How high still water stands in a block. */
export const LEVEL = 0.89;
/** So much further down somebody may mean it who can't aim exactly, in degrees. */
const LOWER = [0, 10, 20, 30, 40, 50, 60];
/** In radians. */
const STRAIGHT_DOWN = 1.55;
/** Somebody who swims can have the eyes this far below the surface for a moment. */
const WAVES = 0.5;

/** @type {Record<Direction, Vector3>} */
export const NEXT = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.East]: { x: 1, y: 0, z: 0 }, [Direction.West]: { x: -1, y: 0, z: 0 },
};

/** @param {Block} block */
const isWater = ({ typeId }) => typeId === "minecraft:water" || typeId === "minecraft:flowing_water";
/** They grow up to the surface, and whoever clicks on them means the water around them. */
const PLANTS = ["minecraft:kelp", "minecraft:seagrass"];
/** Plants and other things can stand in the water. @param {Block | undefined} block */
const hasWater = (block) => block !== undefined && (isWater(block) || block.isWaterlogged);
/** How far the water goes up from here, as far as that is less than two blocks. @param {Dimension} dimension @param {Vector3} location */
function depthAt(dimension, location) {
    const block = blockAt(dimension, location);
    if (!block || !hasWater(block)) return 0;
    const isDeeper = hasWater(blockAt(dimension, add(block.location, NEXT.Up)));
    return Math.max(block.y + Number(isDeeper) + LEVEL - location.y, 0);
}
/** Whether somebody swims in a river with the eyes just below the surface. @param {Player} player */
export function isBetweenWaves(player) {
    const eyes = player.getHeadLocation(), depth = depthAt(player.dimension, eyes), block = blockAt(player.dimension, eyes);
    return depth > 0 && depth < WAVES && block !== undefined && isRiver(block);
}
/** Whether a block is the surface of a river. @param {Block} block */
export const isSurface = (block) => hasWater(block) && !hasWater(blockAt(block.dimension, add(block.location, NEXT.Up))) && isRiver(block);

/** The surface of a river, if that is the first thing that somebody with these eyes sees in this direction. @param {Dimension} dimension @param {Vector3} eyes @param {Vector3} way one block long @returns {Water | undefined} */
function waterAlong(dimension, eyes, way) {
    let hit;
    try {
        hit = dimension.getBlockFromRay(eyes, way, { maxDistance: STEPS, includeLiquidBlocks: true, includePassableBlocks: true });
    } catch { /* nothing is loaded there */ }
    if (!hit || !isSurface(hit.block)) return undefined;
    const { block, faceLocation } = hit;
    // Only for water the game doesn't say where it was hit. Otherwise it was something that stands in it
    if (faceLocation.x || faceLocation.y || faceLocation.z) return undefined;
    const far = way.y < 0 ? (block.y + LEVEL - eyes.y) / way.y : 0;
    /** @param {"x" | "z"} axis */
    const along = (axis) => Math.min(Math.max(eyes[axis] + way[axis] * far, block[axis]), block[axis] + 1);
    const point = { x: along("x"), y: block.y + LEVEL, z: along("z") };
    return distance(eyes, point) <= REACH ? { block, point } : undefined;
}

/** The surface of a river that somebody looks at. Who has the head below water doesn't see it. @param {Player} player @param {number[]} [lower] the first of these where there is some */
export function waterInView(player, lower = [0]) {
    const eyes = player.getHeadLocation(), view = player.getViewDirection(), flat = Math.hypot(view.x, view.z) || 1e-6, pitch = Math.atan2(-view.y, flat);
    if (depthAt(player.dimension, eyes) > 0) return undefined;
    for (const more of lower) {
        const down = Math.min(pitch + (more * Math.PI) / 180, Math.max(pitch, STRAIGHT_DOWN));
        const water = waterAlong(player.dimension, eyes, { x: (view.x / flat) * Math.cos(down), y: -Math.sin(down), z: (view.z / flat) * Math.cos(down) });
        if (water) return water;
    }
    return undefined;
}
/** The same for whoever plays on a touch screen, where nothing shows the middle of it. @param {Player} player */
export const waterNear = (player) => waterInView(player, LOWER);

/** The surface of a river between somebody and a block that they clicked on. @param {Player} player @param {Block} block @param {Direction} face @param {Vector3} [faceLocation] */
export function waterBefore(player, block, face, faceLocation) {
    const eyes = player.getHeadLocation(), side = NEXT[face], middle = block.center();
    if (depthAt(player.dimension, eyes) > 0) return undefined;
    // How high it was clicked on is not reliable
    const at = PLANTS.includes(block.typeId) ? middle : {
        x: side.x ? middle.x + side.x / 2 : block.x + (faceLocation?.x ?? 0.5), y: middle.y + side.y / 2, z: side.z ? middle.z + side.z / 2 : block.z + (faceLocation?.z ?? 0.5),
    };
    const way = { x: at.x - eyes.x, y: at.y - eyes.y, z: at.z - eyes.z }, far = Math.hypot(way.x, way.y, way.z);
    const water = far > 0 ? waterAlong(player.dimension, eyes, { x: way.x / far, y: way.y / far, z: way.z / far }) : undefined;
    // Not behind it
    return water && distance(eyes, water.point) < far ? water : undefined;
}
