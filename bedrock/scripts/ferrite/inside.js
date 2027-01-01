// Which places are inside of a ferrite cave: those on its own floors, block by block. They are remembered when it grows. So nobody mistakes another cave for one, or a room that somebody dug beside it or built of ferrite.
import { world } from "@minecraft/server";
import { LONGEST, placesAround } from "./places.js";
import { SIZES } from "./plan.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./land.js").Land} Land */
/** @typedef {import("./places.js").Place} Place */
/** The land of a cave, and the numbers of all places in it where one stands on a floor of the cave. @typedef {{from: Vector3, high: number, deep: number, floors: Set<number>}} Space */

/** How far a cave can go from its place, which is the middle of the land that it was made for. */
const REACH = Math.max(...SIZES.map(({ half }) => half)) * Math.SQRT2;

/** @param {Place} place */
const nameOf = ({ x, z }) => `quality_of_life:ferrite_floors_${x}_${z}`;
/** @type {Map<string, Space>} */
const spaces = new Map();

/** Whether the floors of a cave are remembered already. @param {Place} place */
export const hasFloors = (place) => world.getDynamicProperty(nameOf(place)) !== undefined;

/** Remembers all floors of a cave: what it digs out right above rock. Other caves that it meets have floors of ferrite too, but are no part of it. @param {Place} place @param {Land} land */
export function* rememberFloors(place, land) {
    const { changes, ground, from, high, deep } = land;
    // Most of them are near each other, so only how far it is to the next one is written down
    const steps = [];
    for (let i = 1, last = 0; i < changes.length; i++) {
        if (i % 16384 === 16383) yield;
        if (!changes[i] || !land.isOpen(i) || !land.isSolid(i - 1) || i % high > ground[Math.floor(i / high)]) continue;
        steps.push(i - last);
        last = i;
    }
    // Even big caves need only a third of what a property can hold
    world.setDynamicProperty(nameOf(place), [from.x, from.y, from.z, high, deep, ...steps].join(" ").slice(0, LONGEST));
    spaces.delete(nameOf(place));
}

/** @param {Place} place @returns {Space | undefined} */
function spaceOf(place) {
    const name = nameOf(place), known = spaces.get(name);
    if (known) return known;
    const saved = world.getDynamicProperty(name);
    if (typeof saved !== "string") return undefined;
    const [x, y, z, high, deep, ...steps] = saved.split(" ").map(Number);
    let last = 0;
    const space = { from: { x, y, z }, high, deep, floors: new Set(steps.map((step) => last += step)) };
    spaces.set(name, space);
    return space;
}

/** @param {Vector3} place @param {Space} space */
function isOn(place, { from, high, deep, floors }) {
    const x = place.x - from.x, y = place.y - from.y, z = place.z - from.z;
    return y >= 0 && y < high && z >= 0 && z < deep && floors.has((x * deep + z) * high + y);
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
