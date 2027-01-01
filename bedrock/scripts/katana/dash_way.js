// What lies ahead of somebody who dashes: walls, steps, slopes, and the few mobs that are as solid as a block. The game itself stops a player at every wall, so a mistake in here costs some speed at most.
import { blockAt, sees } from "../lib/places.js";
import { SIDES, add, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{top: number, ground: number, room: number}} Lane What a line straight ahead gets to. top: the highest place that one has to climb. ground: how high it is at the end. room: how far it is free. */

/** So far apart are the places that are looked at, in blocks. */
const APART = 0.25;
/** How high a step can be for somebody on the ground, and for somebody in the air. A little more than that, because nothing is quite as high as it says. */
const CLIMB = 1.02, AIR_CLIMB = 0.6;
/** How far the ground can be below somebody who still follows it. */
const DROP = 1.3;
/** They go a little higher than a step is, and are always pressed against the ground a little, or else the game doesn't let them walk up slabs. */
const OVER = 0.03, PRESS = 0.08;
/** What goes level in the air still falls so much. Otherwise the game forgets how deep somebody has fallen. */
const SINK = 0.001;
/** So far inside of the body the outer lines are. */
const INSIDE = 0.02;
/** Nobody gets over these, although the game says that they are only a block high. */
const HIGH = /fence|_wall$/;
/** As solid as a block, and the sides of a player who stands right beside one. */
const SOLID = ["minecraft:shulker", "minecraft:boat", "minecraft:chest_boat"], GAP = 0.05;
/** So much further than any place on them their middle can be. */
const BIG = 2;

/** How far the body of somebody reaches in a direction, from its middle. @param {{x: number, z: number}} extent @param {Vector3} way */
export const reachOf = ({ x, z }, way) => x * Math.abs(way.x) + z * Math.abs(way.z);

/** @param {Dimension} dimension @param {Vector3} from @param {number} depth @returns {number | undefined} how high the ground is, or nothing if there is none or nobody gets up there */
function groundBelow(dimension, from, depth) {
    const hit = dimension.getBlockFromRay(from, SIDES.down, { maxDistance: Math.ceil(depth) + 1, includePassableBlocks: false, includeLiquidBlocks: false });
    if (!hit) return -Infinity;
    // The upper side of a whole block is the lower one of the next
    const top = hit.block.y + (hit.faceLocation.y || 1);
    return HIGH.test(hit.block.typeId) ? undefined : top;
}

/** @param {Dimension} dimension @param {Vector3} from @param {Vector3} way @param {number} length @param {number} tall @param {boolean} follows @returns {Lane} */
function scan(dimension, from, way, length, tall, follows) {
    const climb = follows ? CLIMB : AIR_CLIMB;
    let { y } = from, top = -Infinity, last = from;
    for (let far = Math.min(APART, length); ; far = Math.min(far + APART, length)) {
        const at = add(from, times(way, far));
        /** @param {number} high */
        const isFree = (high) => sees(dimension, { ...last, y: y + high }, { ...at, y: y + high });
        const ground = isFree(climb) && isFree(tall - INSIDE) ? groundBelow(dimension, { ...at, y: y + climb }, climb + DROP) : undefined, isStep = ground !== undefined && ground > y + INSIDE;
        if (ground === undefined || isStep && !sees(dimension, { ...at, y: ground + INSIDE }, { ...at, y: ground + tall })) return { top, ground: y, room: far - APART };
        if (isStep) top = ground;
        if (isStep || follows && ground >= y - DROP) y = ground;
        last = at;
        if (far >= length) return { top, ground: ground < y - DROP ? -Infinity : y, room: length };
    }
}

/**
 * @param {Player} player @param {Vector3} way @param {number} step how far they go in this tick
 * @param {boolean} follows whether they are on the ground, and not in the air
 * @returns {{up: number, room: number} | undefined} up: how far they go up or down in this tick. room: how far it is free. Nothing if the land there isn't loaded.
 */
export function lookAhead(player, way, step, follows) {
    const { dimension, location } = player, { extent } = player.getAABB(), front = reachOf(extent, way), length = step + front;
    if (!dimension.isChunkLoaded(add(location, times(way, length)))) return undefined;
    const lanes = [-1, 0, 1].map((side) => {
        const aside = side * (front - INSIDE);
        return scan(dimension, { x: location.x - way.z * aside, y: location.y, z: location.z + way.x * aside }, way, length, 2 * extent.y, follows);
    });
    const top = Math.max(...lanes.map((lane) => lane.top)), ground = Math.max(...lanes.map((lane) => lane.ground)), room = Math.min(...lanes.map((lane) => lane.room)) - front;
    const down = location.y - ground;
    return { room, up: top > location.y ? top - location.y + OVER : follows && down < DROP ? -down - PRESS : -SINK };
}

/** Where somebody gets who goes right through the next shulker or boat. Nothing else that lives is in the way. @param {Player} player @param {Vector3} way @param {number} step @param {number} left how far they can still go @returns {Vector3 | undefined} */
export function pastSolid(player, way, step, left) {
    const { dimension, location } = player, { center, extent } = player.getAABB(), front = reachOf(extent, way), side = { x: -way.z, y: 0, z: way.x };
    for (const type of SOLID) for (const other of dimension.getEntities({ type, location, maxDistance: step + front + BIG })) {
        const its = other.getAABB(), x = its.center.x - center.x, z = its.center.z - center.z, deep = reachOf(its.extent, way), far = x * way.x + z * way.z;
        const isInWay = far > 0 && far - deep < step + front && Math.abs(x * side.x + z * side.z) < reachOf(its.extent, side) + reachOf(extent, side) && Math.abs(its.center.y - center.y) < its.extent.y + extent.y - INSIDE;
        const needed = far + deep + front + GAP, to = add(location, times(way, needed));
        if (isInWay && needed <= left && sees(dimension, center, { ...to, y: center.y }) && blockAt(dimension, to)) return to;
    }
    return undefined;
}
