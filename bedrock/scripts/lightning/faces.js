// Whether a side of a block is solid all over. The game doesn't tell that to scripts, but rays find out.
import { isWholeStairs } from "../coffeewood/blocks.js";
import { isStairs } from "../coffeewood/kinds.js";
import { beside, UP } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Way} Way */

/** About the middle and the four corners of a side. */
const SPOTS = [[0.45, 0.55], [0.06, 0.06], [0.06, 0.94], [0.94, 0.06], [0.94, 0.94]];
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
    if (isStairs(type)) return isWholeStairs(block, /** @type {import("@minecraft/server").Direction} */ (way.face));
    // Rays only look for blocks of the same kind. If there is another one on that side, they have to start inside, and can only tell whether the block is solid from there to the other end.
    const isInside = beside(block, way)?.typeId === type;
    const key = `${way.name}${isInside}${type}${JSON.stringify(block.permutation.getAllStates())}`;
    let sturdy = known.get(key);
    if (sturdy === undefined) {
        sturdy = isSolid(block, way, isInside);
        if (known.size > 2000) known.clear();
        known.set(key, sturdy);
    }
    return sturdy;
}

/** @param {Block} block @param {Way} way @param {boolean} isInside */
function isSolid(block, way, isInside) {
    const { dimension, location: { x, y, z }, typeId } = block, { axis, back, face } = way;
    const ahead = way[axis] > 0 ? (isInside ? 0.999 : 1.5) : isInside ? 0.001 : -0.5;
    return SPOTS.every(([a, b]) => {
        const [dx, dy, dz] = axis === "x" ? [ahead, a, b] : axis === "y" ? [a, ahead, b] : [a, b, ahead];
        const hit = dimension.getBlockFromRay({ x: x + dx, y: y + dy, z: z + dz }, { x: back.x, y: back.y, z: back.z }, { maxDistance: 1.5, includeTypes: [typeId], includePassableBlocks: false });
        if (!hit || hit.block.x !== x || hit.block.y !== y || hit.block.z !== z) return false;
        // It has to be hit right at its edge
        const depth = hit.faceLocation[axis];
        return isInside ? hit.face === back.face : hit.face === face && Math.abs(depth - Math.round(depth)) < 1e-3;
    });
}

/** Whether a wire can lie on this block. @param {Block} block */
export const canLieOn = (block) => HOLDS.has(block.typeId) || (block.typeId === "minecraft:snow_layer" && block.permutation.getState("height") === 7) || isSturdy(block, UP);

/** Whether this block lies over the whole top of the one below it. @param {Block} block */
export const covers = (block) => COVERS.test(block.typeId) || isSturdy(block, UP.back);

/** Whether this block is in the way of a wire that climbs up beside it. @param {Block} block */
export const isWhole = (block) => !LETS_PAST.test(block.typeId) && isSturdy(block, UP) && isSturdy(block, UP.back);
