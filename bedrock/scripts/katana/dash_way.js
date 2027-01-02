// What lies ahead of somebody who dashes: walls, steps, slopes, and the few mobs that are as solid as a block. The game itself stops a player at every wall, so a mistake in here costs some speed at most.
import { blockAt, sees } from "../lib/places.js";
import { SIDES, add, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{here: number, highest: number, ground: number, room: number}} Lane What a line straight ahead gets to. here: how high the ground is where it begins, highest: on the way, and ground: where it ends. room: how far it is free. */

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
/** Nobody gets over these, although the game says that they are only a block high. And nobody stands on the others. */
const HIGH = /fence|_wall$/, DOOR = /_door$/;
/** As solid as a block, and the sides of a player who stands right beside one. */
const SOLID = ["minecraft:shulker", "minecraft:boat", "minecraft:chest_boat"], GAP = 0.05;
/** So much further than any place on them their middle can be. */
const BIG = 2;

/** Whether there is water or lava at a place, or in the block there. @param {Dimension} dimension @param {Vector3} place */
function isWet(dimension, place) {
    const block = blockAt(dimension, place);
    return block !== undefined && (block.isLiquid || block.isWaterlogged);
}

/** How far the body of somebody reaches in a direction, from its middle. @param {{x: number, z: number}} extent @param {Vector3} way */
export const reachOf = ({ x, z }, way) => x * Math.abs(way.x) + z * Math.abs(way.z);

/** @param {Dimension} dimension @param {Vector3} from @param {number} depth @returns {number | undefined} how high the ground is, or nothing if nobody gets up there */
function groundBelow(dimension, from, depth) {
    const hit = dimension.getBlockFromRay(from, SIDES.down, { maxDistance: Math.ceil(depth) + 1, includePassableBlocks: false, includeLiquidBlocks: false });
    if (!hit) return -Infinity;
    const { block, faceLocation } = hit;
    if (DOOR.test(block.typeId)) return groundBelow(dimension, { ...from, y: block.y - INSIDE / 2 }, depth - from.y + block.y);
    // The upper side of a whole block is the lower one of the next
    return HIGH.test(block.typeId) ? undefined : block.y + (faceLocation.y || 1);
}

/** How high the ground is right below the feet of somebody. Far down that doesn't matter. @param {Player} player */
export const groundUnder = ({ dimension, location }) => groundBelow(dimension, location, CLIMB) ?? -Infinity;

/** @param {Dimension} dimension @param {Vector3} from @param {Vector3} way @param {number} length @param {number} tall @param {number | undefined} floor @param {number} base @param {boolean} wades @returns {Lane} */
function scan(dimension, from, way, length, tall, floor, base, wades) {
    const follows = floor !== undefined, below = follows ? floor : Math.max(base, groundBelow(dimension, from, CLIMB) ?? -Infinity);
    // Nobody who is about to land bumps into a step that they could climb a moment later, also if the ground ends before it
    const climb = follows ? CLIMB : Math.max(AIR_CLIMB, CLIMB + below - from.y);
    let y = floor ?? from.y, here = -Infinity, highest = -Infinity, last = from;
    for (let far = 0; ; far = Math.min(far + APART, length)) {
        const at = add(from, times(way, far));
        /** @param {number} high */
        const isFree = (high) => sees(dimension, { ...last, y: y + high }, { ...at, y: y + high });
        const ground = isFree(climb) && isFree(tall - INSIDE) ? groundBelow(dimension, { ...at, y: y + climb }, climb + DROP) : undefined, isStep = ground !== undefined && ground > y + INSIDE;
        if (ground === undefined || isStep && !sees(dimension, { ...at, y: ground + INSIDE }, { ...at, y: ground + tall })) return { here, highest, ground: y, room: far - APART };
        // Nobody goes down into water or lava, except who is in there already
        const isNear = ground >= y - DROP && (wades || ground >= y - INSIDE || !isWet(dimension, { ...at, y: ground + INSIDE }));
        if (!far && isNear) here = ground;
        if (isNear) highest = Math.max(highest, ground);
        if (isStep || follows && isNear) y = ground;
        last = at;
        if (far >= length) return { here, highest, ground: isNear ? ground : -Infinity, room: length };
    }
}

/**
 * @param {Player} player @param {Vector3} way @param {number} step how far they go in this tick
 * @param {number | undefined} floor how high the ground is that they go along. On stairs that can be far below their feet. Nothing if they go through the air.
 * @param {number} base how high the ground was that they left
 * @param {boolean} wades whether they are in water or lava now
 * @returns {{up: number, room: number, floor: number | undefined, here: number} | undefined} up: how far they go up or down in this tick, before they go ahead. room: how far it is free. floor: how high the ground is after this tick. here: how high it is below them now. Nothing if the land there isn't loaded.
 */
export function lookAhead(player, way, step, floor, base, wades) {
    const { dimension, location } = player, { extent } = player.getAABB(), front = reachOf(extent, way), length = step + front;
    if (!dimension.isChunkLoaded(add(location, times(way, length)))) return undefined;
    const lanes = [-1, 0, 1].map((side) => {
        const aside = side * (front - INSIDE);
        return scan(dimension, { x: location.x - way.z * aside, y: location.y, z: location.z + way.x * aside }, way, length, 2 * extent.y, floor, base, wades);
    });
    const [here, highest, ground] = /** @type {("here" | "highest" | "ground")[]} */ (["here", "highest", "ground"]).map((what) => Math.max(...lanes.map((lane) => lane[what])));
    const follows = floor !== undefined, isGround = follows && ground > -Infinity, climbs = follows ? highest > here + INSIDE : highest > location.y, room = Math.min(...lanes.map((lane) => lane.room)) - front;
    return { room, floor: isGround ? ground : undefined, here, up: climbs ? highest + OVER - location.y : isGround ? ground - location.y - PRESS : -SINK };
}

/** Where somebody gets who goes right through the next shulker or boat. Nothing else that lives is in the way. @param {Player} player @param {Vector3} way @param {number} step @param {number} left how far they can still go @returns {Vector3 | undefined} */
export function pastSolid(player, way, step, left) {
    const { dimension, location } = player, { center, extent } = player.getAABB(), front = reachOf(extent, way), side = { x: -way.z, y: 0, z: way.x };
    for (const type of SOLID) for (const other of dimension.getEntities({ type, location, maxDistance: step + front + BIG })) {
        const its = other.getAABB(), x = its.center.x - center.x, z = its.center.z - center.z, deep = reachOf(its.extent, way), far = x * way.x + z * way.z;
        const isInWay = far > 0 && far - deep < step + front && Math.abs(x * side.x + z * side.z) < reachOf(its.extent, side) + reachOf(extent, side) && Math.abs(its.center.y - center.y) < its.extent.y + extent.y - INSIDE;
        const needed = far + deep + front + GAP, to = add(location, times(way, needed));
        if (isInWay && needed <= left && sees(dimension, center, add(center, times(way, needed + front))) && blockAt(dimension, to)) return to;
    }
    return undefined;
}
