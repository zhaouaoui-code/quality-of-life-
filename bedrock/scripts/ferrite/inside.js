// Which places are inside of a ferrite cave: those on its own floors, block by block. They are remembered when it grows. So nobody mistakes another cave for one, or a room that somebody dug beside it or built of ferrite.
import { world } from "@minecraft/server";
import { POOL } from "./land.js";
import { LONGEST, placesAround } from "./places.js";
import { SIZES } from "./plan.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./land.js").Land} Land */
/** @typedef {import("./places.js").Place} Place */
/** The land of a cave, and the numbers of all places in it where one stands on a floor of the cave. @typedef {{from: Vector3, deep: number, floors: Set<number>}} Space */

/** How far a cave can go from its place, which is the middle of the land that it was made for. */
const REACH = Math.max(...SIZES.map(({ half }) => half)) * Math.SQRT2;

/** Higher than any land. So the numbers stay the same when a tree has grown there. */
const HIGH = 512;

/** @param {Place} place */
const nameOf = ({ x, z }) => `quality_of_life:ferrite_floors_${x}_${z}`;
/** @type {Map<string, Space>} */
const spaces = new Map();

/**
 * Remembers all floors of a cave: what it digs out right above rock. Other caves that it meets have floors of ferrite too, but are no part of it.
 * @param {Place} place @param {Land} land
 */
export function* rememberFloors(place, land) {
    const { changes, ground, from, high, deep } = land;
    // If the world was closed while the cave was half done, what was there already looks like any other cave now. So those that are known stay
    const floors = new Set(spaceOf(place)?.floors);
    for (let i = 1; i < changes.length; i++) {
        if (i % 16384 === 16383) yield;
        const y = i % high, column = (i - y) / high;
        // A pool gets its water last. Until then it has a floor too
        if (changes[i] && land.isOpen(i) && (land.isSolid(i - 1) || changes[i - 1] === POOL) && y <= ground[column]) floors.add(column * HIGH + y);
    }
    // Most of them are near each other, so only how far it is to the next one is written down. Even big caves need less than half of what a property can hold
    const steps = [...floors].sort((a, b) => a - b).map((floor, n, all) => floor - (all[n - 1] ?? 0));
    world.setDynamicProperty(nameOf(place), [from.x, from.y, from.z, deep, ...steps].join(" ").slice(0, LONGEST));
    spaces.delete(nameOf(place));
}

/** @param {Place} place @returns {Space | undefined} */
function spaceOf(place) {
    const name = nameOf(place), known = spaces.get(name);
    if (known) return known;
    const saved = world.getDynamicProperty(name);
    if (typeof saved !== "string") return undefined;
    const [x, y, z, deep, ...steps] = saved.split(" ").map(Number);
    let last = 0;
    const space = { from: { x, y, z }, deep, floors: new Set(steps.map((step) => last += step)) };
    spaces.set(name, space);
    return space;
}

/** @param {Vector3} place @param {Space} space */
function isOn(place, { from, deep, floors }) {
    const x = place.x - from.x, y = place.y - from.y, z = place.z - from.z;
    return y >= 0 && y < HIGH && z >= 0 && z < deep && floors.has((x * deep + z) * HIGH + y);
}

/** The highest floor of a cave right below somebody, or undefined if it isn't there. @param {Place} place that of the cave @param {Vector3} from @returns {Vector3 | undefined} */
export function floorBelow(place, { x, y, z }) {
    const space = spaceOf(place), from = { x: Math.floor(x), y: Math.floor(y), z: Math.floor(z) };
    if (space) for (; from.y >= space.from.y; from.y--) if (isOn(from, space)) return from;
    return undefined;
}

/** Whether somebody whose feet are in this block stands on the floor of a ferrite cave. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place @returns {Generator<void, boolean>} */
export function* isInCave(dimension, place) {
    if (dimension.id !== "minecraft:overworld") return false;
    for (const cave of yield* placesAround(place, REACH)) {
        const space = spaceOf(cave);
        if (space && isOn(place, space)) return true;
    }
    return false;
}
