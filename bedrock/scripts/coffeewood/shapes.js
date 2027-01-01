// How a coffee tree can look. The same rules as in the Java mod and in gen/coffeewood_tree.py.
import { SIDES } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{logs: Vector3[], leaves: Vector3[]}} Tree */

const AROUND = [SIDES.north, SIDES.east, SIDES.south, SIDES.west];
const CORNERS = [{ x: 1, z: -1 }, { x: 1, z: 1 }, { x: -1, z: 1 }, { x: -1, z: -1 }];
/** How many kinds of trees there are: small, middle and big ones. */
export const SIZES = 3;

/** @param {number} n */
const below = (n) => Math.floor(Math.random() * n);

/** The four places beside the trunk. @param {number} y @returns {Vector3[]} */
const ring = (y) => AROUND.map(({ x, z }) => ({ x, y, z }));

/** Some of the corners between them. @param {number} y @param {number} count @returns {Vector3[]} */
function corners(y, count) {
    const left = [...CORNERS];
    return Array.from({ length: count }, () => ({ y, .../** @type {{x: number, z: number}} */ (left.splice(below(left.length), 1)[0]) }));
}

/** A tree of a size, never quite the same. Its places are counted from where the sapling stood. @param {number} size @returns {Tree} */
export function draw(size) {
    const high = size === 0 ? 2 : 3;
    const leaves = [...ring(1), ...corners(1, size === 2 ? 3 + below(2) : below(3)), { x: 0, y: high, z: 0 }];
    if (size > 0) leaves.push(...ring(2));
    // One more, so that the crown leans to one side
    if (size === 0 || below(2)) leaves.push(/** @type {Vector3} */ (ring(high)[below(4)]));
    else leaves.push(...corners(2, 1));
    return { logs: Array.from({ length: high }, (_, y) => ({ x: 0, y, z: 0 })), leaves };
}
