// Where the villages are that can have a corn maze, and what became of it. The game throws dice of its own for them, and the same numbers come out here.
import { world } from "@minecraft/server";
import { isNearLand } from "../lib/buildings.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** The corner of the chunk in which a village starts. @typedef {{x: number, z: number}} Place */
/** Everything that is needed to build a maze, or to go on with one that is half done: its middle, how it is turned, the number that its ways are made of, and how high the ground is (see building.js). @typedef {{middle: Place, turn: number, number: number, low: number, heights: string}} Plan */
/** A maze that stands there: in front of its entrance one stands, and looks there. @typedef {{feet: Vector3, sight: Vector3, middle: Vector3}} Maze */
/** @typedef {{plan: Plan}} Half */

/** As in the game, in chunks: one village in every square of so many, if the land is right. */
const SPACING = 34, SEPARATION = 8, SALT = 10387312n;
const SQUARE = SPACING * 16;
/** The villages of these have mazes. Those in the snow, in deserts and in savannas have none. */
const BIOMES = ["plains", "sunflower_plains", "meadow", "taiga", "taiga_hills"].map((name) => `minecraft:${name}`);
/** What a village may have where it starts, because it can reach into the woods beside such land. */
export const STARTS = [...BIOMES, ...["forest", "forest_hills", "flower_forest", "dappled_forest", "birch_forest", "birch_forest_hills", "birch_forest_mutated", "birch_forest_hills_mutated", "taiga_mutated", "mega_taiga", "mega_taiga_hills", "redwood_taiga_mutated", "redwood_taiga_hills_mutated"].map((name) => `minecraft:${name}`)];
/** How near such land has to be, as far as one can tell before the village is loaded. */
const NEAR = 32;

/** The first numbers of a Mersenne Twister. @param {number} start @param {number} count */
function firstNumbers(start, count) {
    const ahead = 397, state = new Uint32Array(ahead + count);
    state[0] = start;
    for (let i = 1; i < state.length; i++) state[i] = Math.imul(1812433253, state[i - 1] ^ state[i - 1] >>> 30) + i;
    return Array.from({ length: count }, (_, i) => {
        const both = state[i] & 0x80000000 | state[i + 1] & 0x7FFFFFFF;
        let number = state[i + ahead] ^ both >>> 1 ^ (both & 1 ? 0x9908B0DF : 0);
        number ^= number >>> 11;
        number ^= number << 7 & 0x9D2C5680;
        number ^= number << 15 & 0xEFC60000;
        return (number ^ number >>> 18) >>> 0;
    });
}

/** Where the village of a square starts. Villages are more often in the middle of it. @param {number} x @param {number} z @param {bigint} seed @returns {Place} */
function startIn(x, z, seed) {
    const range = SPACING - SEPARATION, numbers = firstNumbers(Number(BigInt.asUintN(32, BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + seed + SALT)), 4).map((number) => number % range);
    return { x: (x * SPACING + Math.floor((numbers[0] + numbers[1]) / 2)) * 16, z: (z * SPACING + Math.floor((numbers[2] + numbers[3]) / 2)) * 16 };
}

/** What was worked out already: the place in every square, if the land there may be right. @type {Map<string, Place | undefined>} */
const places = new Map();

/** @param {number} x @param {number} z @returns {Generator<void, Place | undefined, void>} */
function* placeIn(x, z) {
    const key = `${x} ${z}`;
    if (places.has(key)) return places.get(key);
    const place = startIn(x, z, BigInt(world.seed));
    let isNear = false;
    // To look for one of them takes up to a few milliseconds
    for (const biome of BIOMES) {
        isNear ||= isNearLand({ biomes: [biome] }, world.getDimension("overworld"), place, 128, NEAR);
        yield;
    }
    places.set(key, isNear ? place : undefined);
    return places.get(key);
}

/** All places for such villages that are at most so many blocks away, the nearest first. @param {Place} from @param {number} far @param {number} [notNearer] */
export function* villagesAround(from, far, notNearer = 0) {
    const found = [];
    for (let x = Math.floor((from.x - far) / SQUARE); x <= Math.floor((from.x + far) / SQUARE); x++) {
        for (let z = Math.floor((from.z - far) / SQUARE); z <= Math.floor((from.z + far) / SQUARE); z++) {
            if (Math.max(Math.abs((x + 0.5) * SQUARE - from.x), Math.abs((z + 0.5) * SQUARE - from.z)) < notNearer - SQUARE) continue;
            const place = yield* placeIn(x, z);
            if (place) found.push({ ...place, away: Math.hypot(place.x - from.x, place.z - from.z) });
            yield;
        }
    }
    return found.filter(({ away }) => away <= far && away >= notNearer).sort((a, b) => a.away - b.away);
}

const PREFIX = "quality_of_life:corn_maze_";
/** What was read before. @type {Map<string, Maze | Half | null>} */
const known = new Map();

/** What is known about a village: its maze, one that is half done, or null if it has none. Undefined if nobody was there yet. @param {Place} place @returns {Maze | Half | null | undefined} */
export function recall({ x, z }) {
    const name = `${PREFIX}${x}_${z}`;
    if (!known.has(name)) {
        const saved = world.getDynamicProperty(name);
        if (typeof saved !== "string") return undefined;
        known.set(name, JSON.parse(saved));
    }
    return known.get(name);
}

/** @param {Place} place @param {Maze | Half | null} what */
export function remember({ x, z }, what) {
    known.set(`${PREFIX}${x}_${z}`, what);
    world.setDynamicProperty(`${PREFIX}${x}_${z}`, JSON.stringify(what));
}

/** @param {Maze | Half | null | undefined} what @returns {what is Maze} */
export const isMaze = (what) => Boolean(what && "feet" in what);
/** @param {Maze | Half | null | undefined} what @returns {what is Half} */
export const isHalf = (what) => Boolean(what && "plan" in what);

/** All villages whose maze was not finished when the world was closed. @returns {Place[]} */
export const unfinished = () => world.getDynamicPropertyIds().filter((id) => id.startsWith(PREFIX)).map((id) => {
    const [x, z] = id.slice(PREFIX.length).split("_").map(Number);
    return { x, z };
}).filter((place) => isHalf(recall(place)));
