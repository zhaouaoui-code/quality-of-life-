// What a Colory looks like: a small dome, one layer of mixed stone and ores. It only depends on a number, so the same number always gives the same dome.
// Here the middle of its floor is at 0, 0, 0, and the cave lies towards +z. Every place is a block: [x, y, z].
import { Dice } from "../ferrite/dice.js";

/** @typedef {[x: number, y: number, z: number]} Place */
/** What a dome consists of. The hollow is the air inside, and the ground is everything right below. @typedef {{hollow: Place[], wall: Place[], ground: Place[]}} Shape */

/** How far it goes to each side at most, with its wall. */
export const REACH = 6;
/** How many blocks high it is inside. */
export const HIGH = 5;

/** What the wall is made of, and how many clumps there are of each. So much of its stone is always the dark one. */
const STONES = ["smooth_basalt", "andesite", "diorite", "cobblestone"], CLUMPS = [34, 5, 5, 6], LEAST_DARK = 0.64;
const FLOOR = ["cobblestone", "andesite", "gravel", "smooth_basalt"];
/** Ores in the wall. Of these one or two are diamond, never more, and the rest is random. */
const LEAST_ORES = 36, MOST_ORES = 44;
const ORES = ["coal", "copper", "iron", "redstone", "lapis", "gold", "emerald"], WEIGHTS = [22, 18, 20, 13, 11, 12, 2];
const MOST_EMERALD = 2;
/** So far the light of glow lichen goes. Nothing in the dome is darker. */
const LICHEN_REACH = 6;

/** @param {Place} place */
export const nameOf = ([x, y, z]) => `${x} ${y} ${z}`;
/** @type {Place[]} */
const AROUND = [[-1, 0, 0], [1, 0, 0], [0, 0, -1], [0, 0, 1], [0, 1, 0]];
/** @param {Place} a @param {Place} b @returns {Place} */
const plus = ([x, y, z], [a, b, c]) => [x + a, y + b, z + c];

/** @template T @param {Dice} dice @param {T[]} list @param {number[]} weights */
function draw(dice, list, weights) {
    let number = dice.roll() * weights.reduce((sum, weight) => sum + weight, 0);
    return list[weights.findIndex((weight) => (number -= weight) < 0)];
}

/** @param {number} number @returns {Shape} */
export function shapeOf(number) {
    const dice = new Dice(number), wide = dice.between(4.5, 5), deep = dice.between(4.5, 5), high = dice.between(4.7, 5.1), aside = dice.pick([0, 0.5]);
    /** Lumps of two blocks make it uneven. @type {Map<string, number>} */
    const lumps = new Map();
    /** @param {Place} place */
    const lump = ([x, y, z]) => {
        const name = nameOf([x >> 1, y >> 1, z >> 1]);
        if (!lumps.has(name)) lumps.set(name, dice.between(-0.05, 0.05));
        return lumps.get(name) ?? 0;
    };
    /** @type {Shape} */
    const { hollow, wall, ground } = { hollow: [], wall: [], ground: [] };
    const names = new Set();
    for (let x = 1 - REACH; x < REACH; x++) {
        for (let z = 1 - REACH; z < REACH; z++) {
            let top = HIGH - 1;
            while (top >= 0 && Math.hypot((x - aside) / wide, top / high, z / deep) >= 0.95 + lump([x, top, z])) top--;
            // All of it below its highest place is hollow too, so nothing in the wall hangs in the air
            for (let y = 0; y <= top; y++) hollow.push([x, y, z]);
        }
    }
    for (const place of hollow) names.add(nameOf(place));
    for (const place of hollow) {
        for (const step of AROUND) {
            const next = plus(place, step), name = nameOf(next);
            if (names.has(name)) continue;
            names.add(name);
            wall.push(next);
        }
    }
    for (const [x, y, z] of [...hollow, ...wall]) if (y === 0) ground.push([x, -1, z]);
    return { hollow, wall, ground };
}

/** What every block of a dome is, by its name. The first diamond is where one can see it from the cave. @param {number} number @param {Shape} shape @param {(place: Place) => boolean} isSeen @returns {Generator<void, Map<string, string>, void>} */
export function* blocksOf(number, { hollow, wall, ground }, isSeen) {
    const dice = new Dice(number ^ 0x5BD1E995), blocks = new Map(), spots = CLUMPS.flatMap((count, i) => Array.from({ length: count }, () => ({ at: dice.pick(wall), stone: STONES[i] })));
    for (const [i, place] of wall.entries()) {
        if (i % 16 === 15) yield;
        let least = Infinity, stone = STONES[0];
        for (const spot of spots) {
            const far = place.reduce((sum, n, axis) => sum + (n - spot.at[axis]) ** 2, 0) * dice.between(0.75, 1.3);
            if (far < least) [least, stone] = [far, spot.stone];
        }
        blocks.set(nameOf(place), stone);
    }
    const inside = new Set(hollow.map(nameOf));
    // The wall stands on the land, and only what one walks on is floor
    for (const place of ground) if (inside.has(nameOf(plus(place, [0, 1, 0])))) blocks.set(nameOf(place), dice.pick(FLOOR));

    const ores = Array(dice.pick([1, 2, 2])).fill("diamond"), count = dice.whole(LEAST_ORES, MOST_ORES);
    while (ores.length < count) {
        const ore = draw(dice, ORES, WEIGHTS);
        if (ore !== "emerald" || ores.filter((other) => other === ore).length < MOST_EMERALD) ores.push(ore);
    }
    const halves = [wall.filter(([, , z]) => z >= 0), wall.filter(([, , z]) => z < 0)], seen = halves[0].filter(isSeen);
    for (const [i, ore] of ores.entries()) {
        const place = dice.pick(i ? halves[i % 2] : seen), half = halves[i % 2];
        half.splice(half.indexOf(place), 1);
        blocks.set(nameOf(place), `${ore}_ore`);
    }
    const stones = halves.flat(), others = stones.filter((place) => blocks.get(nameOf(place)) !== STONES[0]);
    while (others.length > stones.length * (1 - LEAST_DARK)) blocks.set(nameOf(others.splice(dice.whole(0, others.length - 1), 1)[0]), STONES[0]);
    return blocks;
}

/** Where glow lichen grows inside, and on which side of it the wall is. There is just enough that no place in there is quite dark. @param {number} number @param {Shape} shape @returns {Generator<void, {place: Place, side: Place}[], void>} */
export function* lichenOf(number, { hollow, wall }) {
    const dice = new Dice(number ^ 0x1B873593), walls = new Set(wall.map(nameOf)), found = [];
    /** @param {Place} place */
    const sideOf = (place) => AROUND.find((step) => walls.has(nameOf(plus(place, step))));
    const edge = hollow.filter((place) => place[1] > 0 && sideOf(place));
    /** Whether a place is no darker than it may be because of a lichen. @param {Place} a @param {Place} b */
    const isNear = (a, b) => a.reduce((sum, n, axis) => sum + Math.abs(n - b[axis]), 0) <= LICHEN_REACH;
    for (let dark = hollow, place = dice.pick(edge); ;) {
        found.push({ place, side: /** @type {Place} */ (sideOf(place)) });
        dark = dark.filter((other) => !isNear(place, other));
        if (!dark.length) break;
        let most = 0;
        for (const [i, other] of edge.entries()) {
            if (i % 16 === 15) yield;
            const count = dark.filter((far) => isNear(far, other)).length;
            if (count > most) [most, place] = [count, other];
        }
    }
    return found;
}

/** Where its inhabitants stand: the jock in the middle, and the three around it. @param {number} number @param {Shape} shape @returns {Place[]} */
export function standsOf(number, { hollow }) {
    const dice = new Dice(number ^ 0x38B34AE5), names = new Set(hollow.map(nameOf)), turn = dice.between(0, 2 * Math.PI);
    /** @type {Place[]} */
    const stands = [[0, 0, 0]];
    for (let i = 0; i < 3; i++) {
        const way = turn + (i + dice.between(-0.2, 0.2)) * 2 * Math.PI / 3;
        for (let far = 3.5; far > 1; far -= 0.5) {
            const place = /** @type {Place} */ ([Math.round(Math.cos(way) * far), 0, Math.round(Math.sin(way) * far)]);
            if (!names.has(nameOf(plus(place, [0, 1, 0])))) continue;
            stands.push(place);
            break;
        }
    }
    return stands;
}
