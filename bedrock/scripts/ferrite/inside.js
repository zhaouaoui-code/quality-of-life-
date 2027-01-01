// Which places are inside of a ferrite cave. The space of every cave is remembered when it has grown. So nobody mistakes another cave for one, or a room that somebody built of ferrite.
import { world } from "@minecraft/server";
import { PETALS } from "./land.js";
import { placesAround } from "./places.js";
import { SIZES } from "./plan.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./land.js").Land} Land */
/** @typedef {import("./places.js").Place} Place */
/** The land of a cave in cubes, and the numbers of those that have a part of it in them. @typedef {{from: Vector3, high: number, deep: number, cubes: Set<number>}} Space */

/** How long each side of a cube is, in blocks. There is more rock than that above every cave, so none of them comes out of the ground. */
const CUBE = 4;
/** How far a cave can go from its place, which is the middle of the land that it was made for. */
const REACH = Math.max(...SIZES.map(({ half }) => half)) * Math.SQRT2;

/** @param {Place} place */
const nameOf = ({ x, z }) => `quality_of_life:ferrite_space_${x}_${z}`;
/** @type {Map<string, Space>} */
const spaces = new Map();

/** Remembers where one can be in a cave: what was dug out, and the parts of other caves that got a floor of ferrite. @param {Place} place @param {Land} land */
export function* rememberSpace(place, land) {
    const { changes, ground, from } = land, high = Math.ceil(land.high / CUBE), deep = Math.ceil(land.deep / CUBE);
    const isInside = new Uint8Array(Math.ceil(land.wide / CUBE) * deep * high);
    for (let i = 0; i < changes.length; i++) {
        if (i % 16384 === 16383) yield;
        if (!changes[i] || changes[i] === PETALS) continue;
        const open = land.isOpen(i) ? i : i + 1;
        if (!land.isOpen(open) || open % land.high > ground[Math.floor(open / land.high)]) continue;
        const { x, y, z } = land.place(open);
        isInside[(Math.floor(x / CUBE) * deep + Math.floor(z / CUBE)) * high + Math.floor(y / CUBE)] = 1;
    }
    // Most of them are beside each other, so only how far it is to the next one is written down
    const steps = [];
    for (let last = 0, next = isInside.indexOf(1); next >= 0; last = next, next = isInside.indexOf(1, next + 1)) steps.push(next - last);
    world.setDynamicProperty(nameOf(place), [from.x, from.y, from.z, high, deep, ...steps].join(" "));
}

/** @param {Place} place @returns {Space | undefined} */
function spaceOf(place) {
    const name = nameOf(place), known = spaces.get(name);
    if (known) return known;
    const saved = world.getDynamicProperty(name);
    if (typeof saved !== "string") return undefined;
    const [x, y, z, high, deep, ...steps] = saved.split(" ").map(Number);
    let last = 0;
    const space = { from: { x, y, z }, high, deep, cubes: new Set(steps.map((step) => last += step)) };
    spaces.set(name, space);
    return space;
}

/** @param {Vector3} place @param {Space} space */
function isIn(place, { from, high, deep, cubes }) {
    const [x, y, z] = [place.x - from.x, place.y - from.y, place.z - from.z].map((way) => Math.floor(way / CUBE));
    return x >= 0 && y >= 0 && y < high && z >= 0 && z < deep && cubes.has((x * deep + z) * high + y);
}

/** Whether a place is inside of a ferrite cave that is there already. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place @returns {Generator<void, boolean>} */
export function* isInCave(dimension, place) {
    if (dimension.id !== "minecraft:overworld") return false;
    for (const cave of yield* placesAround(place, REACH)) {
        const space = spaceOf(cave);
        if (space && isIn(place, space)) return true;
    }
    return false;
}
