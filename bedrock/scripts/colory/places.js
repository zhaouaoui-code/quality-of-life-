// Where Colories are. The game marks some pieces of new land with hidden blocks (gen/colory.py), and in each of them one is built if there is a big cave. What became of it is remembered here.
import { world } from "@minecraft/server";
import { startIn, turnIn, TURNS } from "../lib/buildings.js";
import { HIGH, REACH } from "./dome.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */
/**
 * at: the middle of its floor. turn and number: see turned() in search.js and dome.js. feet: where one stands in front of it.
 * state: it is closed at first, then somebody opens it, and then the jock inside notices that.
 * @typedef {{at: Vector3, turn: number, number: number, feet: Vector3, state: "closed" | "open" | "awake"}} Dome
 */

/** As in gen/colory.py. Lengths in chunks. The game only takes it if the separation is less than half of the spacing. */
export const KIND = { placement: { spacing: 19, separation: 9, salt: 58204417n } };
export const SEED = "quality_of_life:colory_seed";
/** In the lowest layer of the world. */
export const SEED_HEIGHT = -64;
/** How wide the marked land is, in blocks. */
export const WIDE = 96;
/** No two of them are nearer to each other, in blocks. */
export const APART = 300;
const SQUARE = KIND.placement.spacing * 16;
const PROPERTY = "quality_of_life:colory_";

/** @param {Place} place */
const nameOf = ({ x, z }) => `${PROPERTY}${x}_${z}`;

/** What was worked out already, by the numbers of the square. @type {Map<string, Place>} */
const places = new Map();

/** The middle of the marked land of a square. The game turns it around the corner of the chunk in which it starts. @param {number} x @param {number} z @returns {Place} */
function placeIn(x, z) {
    const known = places.get(`${x} ${z}`);
    if (known) return known;
    const seed = BigInt(world.seed), chunk = startIn(KIND, x, z, seed), middle = TURNS[turnIn(chunk, seed)]({ x: WIDE / 2, z: WIDE / 2 }), place = { x: chunk.x * 16 + middle.x, z: chunk.z * 16 + middle.z };
    places.set(`${x} ${z}`, place);
    return place;
}

/** All places that are at most so many blocks away, the nearest first. @param {Place} from @param {number} far @param {number} [notNearer] */
export function* placesAround(from, far, notNearer = 0) {
    const found = [], [west, east, north, south] = [from.x - far, from.x + far, from.z - far, from.z + far].map((n, i) => Math.floor((n + (i % 2 ? WIDE : -WIDE)) / SQUARE));
    for (let x = west; x <= east; x++) {
        for (let z = north; z <= south; z++) {
            const place = placeIn(x, z), away = Math.hypot(place.x - from.x, place.z - from.z);
            if (away <= far && away >= notNearer) found.push({ ...place, away });
        }
        yield;
    }
    return found.sort((a, b) => a.away - b.away);
}

/** All domes of this world. @type {Map<string, Dome> | undefined} */
let all;
function load() {
    /** @type {Map<string, Dome>} */
    const domes = new Map();
    for (const name of world.getDynamicPropertyIds()) {
        const saved = name.startsWith(PROPERTY) && JSON.parse(String(world.getDynamicProperty(name)));
        if (saved) domes.set(name, saved);
    }
    return domes;
}
const domes = () => (all ??= load());

/** What is known about a place: a dome, or null if there is none. Undefined if nobody was there yet. @param {Place} place @returns {Dome | null | undefined} */
export function recall(place) {
    const name = nameOf(place);
    return domes().get(name) ?? (world.getDynamicProperty(name) === undefined ? undefined : null);
}

/** @param {Place} place @param {Dome | null | false} dome false if there isn't even any land, as in a flat world */
export function remember(place, dome) {
    world.setDynamicProperty(nameOf(place), JSON.stringify(dome));
    if (dome) domes().set(nameOf(place), dome);
    else domes().delete(nameOf(place));
}

/** Whether somebody was there and found no land. @param {Place} place */
export const isFlat = (place) => world.getDynamicProperty(nameOf(place)) === "false";

/** Writes down that something about a dome is different now. @param {Dome} dome @param {Dome["state"]} state */
export function change(dome, state) {
    dome.state = state;
    for (const [name, other] of domes()) if (other === dome) world.setDynamicProperty(name, JSON.stringify(dome));
}

/** All domes that are at most so many blocks away, as seen from above. @param {Place} from @param {number} far */
export const domesAround = ({ x, z }, far) => [...domes().values()].filter(({ at }) => Math.hypot(at.x - x, at.z - z) <= far);

/** Whether a place is inside of one. It doesn't matter whether it was opened. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place */
export function isInside(dimension, { x, y, z }) {
    if (dimension.id !== "minecraft:overworld") return false;
    for (const { at } of domes().values()) if (y >= at.y && y < at.y + HIGH && Math.hypot(x - at.x, z - at.z) < REACH) return true;
    return false;
}
