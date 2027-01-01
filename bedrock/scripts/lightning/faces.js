// Whether a side of a block is solid all over. The game doesn't tell that to scripts, but a ray from the inside to the outside only hits the side if there is something.
import { UP } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Way} Way */

/** The middle and the four corners of a side. */
const SPOTS = [[0.5, 0.5], [0.06, 0.06], [0.06, 0.94], [0.94, 0.06], [0.94, 0.94]];
const DEPTH = 0.05;
/** They are a little lower than a whole block, but hold things like one. */
const HOLDS = new Set(["minecraft:soul_sand", "minecraft:mud", "minecraft:hopper"]);
/** Whole blocks that redstone dust runs up beside. */
const LETS_PAST = /glass|ice$|leaves|copper_grate|sea_lantern|glowstone|redstone_block|observer|piston|tnt|beacon|spawner|slime|barrier/;
const COVERS = /carpet$|snow_layer$/;

/** @type {Map<string, boolean>} */
const known = new Map();

/** @param {Block} block @param {Way} way */
export function isSturdy(block, way) {
    if (block.isAir || block.isLiquid) return false;
    const type = block.typeId;
    if (type.includes("leaves")) return false;
    const key = `${way.name}${type}${JSON.stringify(block.permutation.getAllStates())}`;
    let sturdy = known.get(key);
    if (sturdy === undefined) {
        sturdy = SPOTS.every(([a, b]) => isSolidAt(block, way, a, b));
        if (known.size > 2000) known.clear();
        known.set(key, sturdy);
    }
    return sturdy;
}

/** @param {Block} block @param {Way} way @param {number} a @param {number} b */
function isSolidAt(block, way, a, b) {
    const { x, y, z } = block.location;
    const edge = way.x + way.y + way.z > 0 ? 1 - DEPTH : DEPTH;
    const [dx, dy, dz] = way.axis === "x" ? [edge, a, b] : way.axis === "y" ? [a, edge, b] : [a, b, edge];
    const from = { x: x + dx, y: y + dy, z: z + dz };
    const hit = block.dimension.getBlockFromRay(from, { x: way.x, y: way.y, z: way.z }, { maxDistance: 2 * DEPTH, includeTypes: [block.typeId], includePassableBlocks: false });
    return hit !== undefined && hit.face === way.face && hit.block.x === x && hit.block.y === y && hit.block.z === z;
}

/** Whether a wire can lie on this block. @param {Block} block */
export const canLieOn = (block) => HOLDS.has(block.typeId) || (block.typeId === "minecraft:snow_layer" && block.permutation.getState("height") === 7) || isSturdy(block, UP);

/** Whether this block lies over the whole top of the one below it. @param {Block} block */
export const covers = (block) => COVERS.test(block.typeId) || isSturdy(block, UP.back);

/** Whether this block is in the way of a wire that climbs up beside it. @param {Block} block */
export const isWhole = (block) => !LETS_PAST.test(block.typeId) && isSturdy(block, UP) && isSturdy(block, UP.back);
