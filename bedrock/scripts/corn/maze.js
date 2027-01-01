// The ways of a corn maze. Every number makes another one, and always the same.
import { Dice } from "../ferrite/dice.js";

/** @typedef {{x: number, z: number}} Place */
/** What is in a maze, counted from its corner. Its entrance is in the south, in the two blocks beside x, and things can stand in three corners of the room. @typedef {{walls: Uint8Array, entrance: number, door: Place, corners: Place[], lanterns: (Place & {to: Place})[], length: number}} Maze */

/** A cell of 2 x 2 blocks and the wall beside it. */
const CELLS = 8, STEP = 3;
export const SIZE = CELLS * STEP + 1;
/** The block in the middle, and how far its room goes from there. */
export const MIDDLE = SIZE >> 1, ROOM = 2;
/** The cells of that room. */
const ROOM_CELLS = [3, 4];
/** How many cells there are at least on the shortest way to the middle, and how many walls less than it could have. */
const LONG = 15, GAPS = 3;
const LANTERNS = [2, 3];
const SIDES = [{ x: 1, z: 0 }, { x: -1, z: 0 }, { x: 0, z: 1 }, { x: 0, z: -1 }];

/** @param {number} x @param {number} z */
const cell = (x, z) => x * CELLS + z;
/** @param {number} at @returns {Place} */
const placeOf = (at) => ({ x: Math.floor(at / CELLS), z: at % CELLS });
/** @param {Place} place */
const isRoom = ({ x, z }) => ROOM_CELLS.includes(x) && ROOM_CELLS.includes(z);
/** The cells beside a cell. @param {number} at */
const beside = (at) => {
    const { x, z } = placeOf(at);
    return SIDES.map((side) => ({ x: x + side.x, z: z + side.z })).filter((place) => place.x >= 0 && place.z >= 0 && place.x < CELLS && place.z < CELLS).map((place) => cell(place.x, place.z));
};

/** How many cells it is from one to all others. @param {Set<number>[]} links @param {number} start */
function distances(links, start) {
    const far = new Map([[start, 0]]), todo = [start];
    for (const at of todo) for (const next of links[at]) {
        if (far.has(next)) continue;
        far.set(next, /** @type {number} */ (far.get(at)) + 1);
        todo.push(next);
    }
    return far;
}

/** @param {Dice} dice @returns {Maze | undefined} nothing if the way is too short */
function tryMaze(dice) {
    /** Which cells one can go to. @type {Set<number>[]} */
    const links = Array.from({ length: CELLS * CELLS }, () => new Set());
    /** @param {number} a @param {number} b @param {boolean} [isOpen] */
    const link = (a, b, isOpen = true) => {
        for (const [from, to] of [[a, b], [b, a]]) isOpen ? links[from].add(to) : links[from].delete(to);
    };
    const room = ROOM_CELLS.flatMap((x) => ROOM_CELLS.map((z) => cell(x, z))), start = cell(dice.pick(ROOM_CELLS), CELLS - 1);
    const seen = new Set([...room, start]), way = [start];
    while (way.length) {
        const at = way[way.length - 1], free = beside(at).filter((next) => !seen.has(next));
        if (!free.length) {
            way.pop();
            continue;
        }
        const next = dice.pick(free);
        link(at, next);
        seen.add(next);
        way.push(next);
    }
    // The door of the room is far away from the entrance
    const far = distances(links, start);
    const [, outside, inside] = room.flatMap((at) => beside(at).filter((next) => !room.includes(next)).map((next) => [(far.get(next) ?? 0) + dice.between(0, 6), next, at])).reduce((a, b) => (b[0] > a[0] ? b : a));
    /** @param {number} at */
    const isLong = (at) => (distances(links, at).get(start) ?? 0) + 1 >= LONG;
    if (!isLong(outside)) return undefined;
    // A few walls less, so that there is more than one way
    for (let gaps = 0, tries = 0; gaps < GAPS; tries++) {
        if (tries > 200) return undefined;
        const at = Math.floor(dice.between(0, links.length)), next = dice.pick(beside(at));
        if (room.includes(at) || room.includes(next) || links[at].has(next)) continue;
        link(at, next);
        if (isLong(outside)) gaps++;
        else link(at, next, false);
    }
    const ends = links.map((open, at) => ({ at, open: [...open] })).filter(({ at, open }) => open.length === 1 && at !== start && at !== outside && !room.includes(at));
    const lanterns = Array.from({ length: Math.min(ends.length, dice.whole(LANTERNS[0], LANTERNS[1])) }, () => ends.splice(Math.floor(dice.between(0, ends.length)), 1)[0]).map(({ at, open: [to] }) => {
        const { x, z } = placeOf(at), next = placeOf(to), ahead = { x: next.x - x, z: next.z - z };
        // In a corner, away from where one comes from
        const side = dice.whole(0, 1);
        return { x: x * STEP + 1 + (ahead.x ? Number(ahead.x < 0) : side), z: z * STEP + 1 + (ahead.z ? Number(ahead.z < 0) : side), to: ahead };
    });
    link(outside, inside);

    const walls = new Uint8Array(SIZE * SIZE);
    for (let x = 0; x < SIZE; x++) for (let z = 0; z < SIZE; z++) if (x % STEP === 0 || z % STEP === 0) walls[x * SIZE + z] = 1;
    for (const [at, open] of links.entries()) for (const to of open) {
        const a = placeOf(at), b = placeOf(to);
        for (let k = 1; k < STEP; k++) walls[a.x === b.x ? (a.x * STEP + k) * SIZE + Math.max(a.z, b.z) * STEP : Math.max(a.x, b.x) * STEP * SIZE + a.z * STEP + k] = 0;
    }
    for (let x = MIDDLE - ROOM; x <= MIDDLE + ROOM; x++) for (let z = MIDDLE - ROOM; z <= MIDDLE + ROOM; z++) walls[x * SIZE + z] = 0;
    const entrance = placeOf(start).x * STEP + 1, a = placeOf(outside), b = placeOf(inside);
    for (let k = 0; k < STEP - 1; k++) walls[(entrance + k) * SIZE + SIZE - 1] = 0;
    // Nothing stands right behind the door
    const corners = [[0, 0], [1, 0], [1, 1], [0, 1]].filter(([x, z]) => x + ROOM_CELLS[0] !== b.x || z + ROOM_CELLS[0] !== b.z).map(([x, z]) => ({ x: MIDDLE + ROOM * (2 * x - 1), z: MIDDLE + ROOM * (2 * z - 1) }));
    return { walls, entrance, door: { x: a.x - b.x, z: a.z - b.z }, corners, lanterns, length: (distances(links, outside).get(start) ?? 0) + 1 };
}

/** @param {number} number */
export function makeMaze(number) {
    const dice = new Dice(number);
    for (;;) {
        const maze = tryMaze(dice);
        if (maze) return maze;
    }
}
