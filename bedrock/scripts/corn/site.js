// Looks for a place for a corn maze beside the houses of a village.
import { Dice } from "../ferrite/dice.js";
import { TURNS } from "../lib/buildings.js";
import { BUILT, FAR, FREE, TREE } from "./ground.js";
import { MIDDLE, SIZE } from "./maze.js";

/** @typedef {import("./ground.js").Ground} Ground */
/** @typedef {{x: number, z: number}} Place */

/** What a maze needs around it, counted from its corner: a block on each side, and a few in front of its entrance in the south. */
export const AREA = { west: -1, east: SIZE, north: -1, south: SIZE + 4 };
export const WIDE = AREA.east - AREA.west + 1, DEEP = AREA.south - AREA.north + 1;
/** So many blocks around that there are no houses, paths, fields or water. */
const GAP = 5;
/** How far the nearest house may be from the entrance, and how many blocks closer to houses the rest of the maze may be. */
const FARTHEST = 36, NEAREST = 3;
/** How uneven the ground may be: how much the land may be changed in one column and on average, how high the highest column may be above the lowest one, and how high a step at the edge. */
const MOST_CHANGE = 3, MEAN_CHANGE = 0.8, MOST_RISE = 7, MOST_EDGE = 1;
/** How far apart the places are that it looks at, and how many of the best ones it looks at closely. */
const APART = 2, CLOSELY = 24;

/** Where a place of a maze is in the world. @param {{middle: Place, turn: number}} plan @param {number} x @param {number} z both from its corner @returns {Place} */
export function inWorld({ middle, turn }, x, z) {
    const { x: a, z: b } = TURNS[turn]({ x: x - MIDDLE, z: z - MIDDLE });
    return { x: middle.x + a, z: middle.z + b };
}

/** Sums of everything to the north and west, so that what is in a rectangle is known at once. */
class Sums {
    /** @param {number} size */
    constructor(size) {
        this.wide = size + 1;
        this.sums = new Float64Array(this.wide * this.wide);
    }

    /** @param {number} size @param {(column: number) => number} value @returns {Generator<void, Sums, void>} */
    static* of(size, value) {
        const all = new Sums(size), { sums, wide } = all;
        for (let x = 0; x < size; x++) {
            let row = 0;
            for (let z = 0; z < size; z++) {
                row += value(x * size + z);
                sums[(x + 1) * wide + z + 1] = sums[x * wide + z + 1] + row;
            }
            if (x % 16 === 15) yield;
        }
        return all;
    }

    /** @param {number} x1 @param {number} z1 @param {number} x2 @param {number} z2 both ends included */
    in(x1, z1, x2, z2) {
        const { sums, wide } = this;
        return sums[(x2 + 1) * wide + z2 + 1] - sums[x1 * wide + z2 + 1] - sums[(x2 + 1) * wide + z1] + sums[x1 * wide + z1];
    }
}

/**
 * The places that may fit, the best ones first. They are beside the village, look towards it, and lie in new and rather level land without water, houses, paths or fields.
 * @param {Ground} ground @param {Dice} dice
 */
export function* candidates(ground, dice) {
    const { far, from, high, house, isNew, kind, size } = ground;
    const taken = yield* Sums.of(size, (column) => (kind[column] === FREE || kind[column] === TREE) && isNew[column] ? 0 : 1), heights = yield* Sums.of(size, (column) => high[column]);
    const squares = yield* Sums.of(size, (column) => high[column] ** 2), trees = yield* Sums.of(size, (column) => (kind[column] === TREE ? 1 : 0));
    const found = [];
    for (let turn = 0; turn < TURNS.length; turn++) {
        for (let x = 0; x < size; x += APART) {
            for (let z = 0; z < size; z += APART) {
                const plan = { middle: { x: from.x + x, z: from.z + z }, turn };
                const a = inWorld(plan, AREA.west - GAP, AREA.north - GAP), b = inWorld(plan, AREA.east + GAP, AREA.south + GAP);
                const [west, east, north, south] = [Math.min(a.x, b.x) - from.x, Math.max(a.x, b.x) - from.x, Math.min(a.z, b.z) - from.z, Math.max(a.z, b.z) - from.z];
                if (west < 0 || north < 0 || east >= size || south >= size || taken.in(west, north, east, south) > 0) continue;
                const front = inWorld(plan, MIDDLE, AREA.south), at = ground.at(front.x, front.z), away = far[at];
                if (away >= far[x * size + z] - MIDDLE + NEAREST) continue;
                // The nearest house is ahead of somebody who comes out, and not beside or behind the maze
                const nearest = ground.placeOf(house[at]), ahead = TURNS[turn]({ x: 0, z: 1 }), way = { x: nearest.x - front.x, z: nearest.z - front.z };
                const distance = Math.hypot(way.x, way.z);
                if (distance > FARTHEST || ahead.x * way.x + ahead.z * way.z < distance * 0.6) continue;
                const count = (east - west + 1) * (south - north + 1), mean = heights.in(west, north, east, south) / count, uneven = Math.sqrt(Math.max(0, squares.in(west, north, east, south) / count - mean * mean));
                if (uneven > MOST_RISE / 3) continue;
                found.push({ ...plan, worse: distance + uneven * 12 + trees.in(west, north, east, south) * 0.3 + dice.between(0, 6) });
            }
            yield;
        }
    }
    found.sort((a, b) => a.worse - b.worse);
    // Places beside each other are much alike
    /** @type {typeof found} */
    const best = [];
    for (const one of found) {
        if (best.length >= CLOSELY) break;
        if (best.every(({ middle, turn }) => turn !== one.turn || Math.hypot(middle.x - one.middle.x, middle.z - one.middle.z) > 5)) best.push(one);
    }
    return best;
}

/**
 * How high the ground will be in every column of a maze, so that there is no step of more than one block, or nothing if the land is too uneven for that.
 * In each column it is between the lowest slope that no land is above and the highest one that no land is below.
 * @param {Ground} ground @param {{middle: Place, turn: number}} plan
 */
export function leveled(ground, plan) {
    const before = new Int16Array(WIDE * DEEP);
    for (let x = 0; x < WIDE; x++) for (let z = 0; z < DEEP; z++) {
        const place = inWorld(plan, x + AREA.west, z + AREA.north);
        before[x * DEEP + z] = ground.high[ground.at(place.x, place.z)];
    }
    const above = Int16Array.from(before), below = Int16Array.from(before);
    for (const way of [1, -1]) {
        for (let i = way > 0 ? 0 : before.length - 1; i >= 0 && i < before.length; i += way) {
            const x = Math.floor(i / DEEP), z = i % DEEP;
            for (const next of [x - way >= 0 && x - way < WIDE ? i - way * DEEP : -1, z - way >= 0 && z - way < DEEP ? i - way : -1]) {
                if (next < 0) continue;
                above[i] = Math.max(above[i], above[next] - 1);
                below[i] = Math.min(below[i], below[next] + 1);
            }
        }
    }
    const after = before.map((_, i) => Math.floor((above[i] + below[i] + 1) / 2));
    let sum = 0;
    for (const [i, y] of after.entries()) {
        const change = Math.abs(y - before[i]);
        if (change > MOST_CHANGE) return undefined;
        sum += change;
    }
    if (sum > MEAN_CHANGE * after.length || Math.max(...after) - Math.min(...after) > MOST_RISE) return undefined;
    // The land around it goes on as it is
    for (let x = -1; x <= WIDE; x++) for (let z = -1; z <= DEEP; z++) {
        if (x >= 0 && x < WIDE && z >= 0 && z < DEEP) continue;
        const place = inWorld(plan, x + AREA.west, z + AREA.north), column = ground.at(place.x, place.z);
        if (place.x < ground.from.x || place.z < ground.from.z || place.x >= ground.from.x + ground.size || place.z >= ground.from.z + ground.size || ground.kind[column] === BUILT) continue;
        const inside = after[Math.min(WIDE - 1, Math.max(0, x)) * DEEP + Math.min(DEEP - 1, Math.max(0, z))];
        if (Math.abs(ground.high[column] - inside) > MOST_EDGE) return undefined;
    }
    return { before, after };
}

/** Whether there are enough houses for a village. @param {Ground} ground */
export const isVillage = (ground) => ground.houses >= 40 && ground.far.some((far) => far !== FAR);
