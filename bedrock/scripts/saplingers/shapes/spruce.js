import { FULL_TURN, PART, UP, cell, round, xOf, yOf, zOf } from "../shape.js";

/** The trunk is two blocks wide, so its middle is between blocks. */
const MIDDLE = 0.5;
/** The furthest leaves may be from the lowest trunk block, in x and z. */
const REACH = 13;
/** The furthest a tower may stand from the trunk, in x and z, so its boughs are not cut off by the reach. */
const FARTHEST_TOWER = 9.4;
/** Leaves room to walk under the limbs. */
const LOWEST_LEAVES = 5;
const ROUTES_TO_TRY = 8;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * An ancient candelabra spruce, like a cathedral. Heavy limbs leave the trunk low, sweep outwards and turn up, and each of them grows into a spire of its
 * own. They stand around the highest spire in the middle like towers of different heights, with sky between them and beards of needles hanging below.
 * @type {import("../shape.js").Artist}
 */
export function* spruce(plant) {
    const height = plant.whole(36, 40);
    const trunkTop = height - 11;
    plant.trunk(0, trunkTop, 2);
    roots(plant);
    const towers = plant.whole(5, 6);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < towers; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.12, 0.12)) / towers;
        // High and low towers take turns, so you can see between them.
        const top = i % 2 === 0 ? plant.whole(26, 29) : plant.whole(18, 21);
        yield* limb(plant, i % 2 === 0 ? plant.whole(9, 11) : plant.whole(7, 8), angle, top);
        yield;
    }
    // Above the thick trunk one slim stem goes on.
    const stem = cell(plant.whole(0, 1), trunkTop, plant.whole(0, 1));
    const tip = plant.straight(stem, stem + 8 * UP);
    yield* spire(plant, plant.whole(18, 19), trunkTop, tip, plant.between(5.4, 6.0));
}

/** Roots that run out from every side of the trunk and become lower with each block. @param {Plant} plant */
function roots(plant) {
    for (let side = 0; side < 2; side++) {
        for (const [wayX, wayZ] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            let height = plant.flip() ? plant.whole(4, 6) : plant.whole(1, 3);
            const x = wayX === 0 ? side : wayX > 0 ? 1 : 0;
            const z = wayZ === 0 ? side : wayZ > 0 ? 1 : 0;
            for (let out = 1; out <= 4 && height >= 0; out++) {
                plant.root(x + wayX * out, z + wayZ * out, height);
                // Without this one, the next would stand alone.
                if (plant.get(cell(x + wayX * out, height, z + wayZ * out)) === PART.NONE) break;
                height -= plant.whole(2, 3);
            }
        }
    }
}

/**
 * A heavy limb that leaves the trunk level and ends upright, where its tower begins.
 * @param {Plant} plant @param {number} height @param {number} angle @param {number} top
 * @returns {Generator<void, void, void>}
 */
function* limb(plant, height, angle, top) {
    const start = cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
    const farthest = Math.min(10.8, FARTHEST_TOWER / Math.max(Math.abs(Math.cos(angle)), Math.abs(Math.sin(angle))));
    let way = sweep(start, angle, farthest - plant.between(0, 0.8), plant.whole(4, 6));
    // Another way around what stands there, if there is something.
    for (let i = 1; i < ROUTES_TO_TRY && !plant.isClear(way); i++) {
        way = sweep(start + Math.floor(i / 3) * UP, angle + plant.between(-0.05, 0.05) * i, farthest - plant.between(0, 2), plant.whole(4, 6));
    }
    let end = start;
    const thick = Math.floor(way.length / 2);
    for (let i = 0; i < way.length; i++) {
        if (!plant.branch(way[i], PART.WOOD)) {
            // What would have come after it is lost too.
            plant.lose(way.length - i - 1);
            break;
        }
        if (i < thick) plant.branch(way[i] - UP, PART.WOOD);
        end = way[i];
    }
    for (let i = 4; i < way.length && way[i] !== end; i += plant.whole(2, 3)) beard(plant, way[i]);
    const out = Math.hypot(xOf(end) - MIDDLE, zOf(end) - MIDDLE);
    if (out > 5) {
        // A tower that stands closer to the trunk is slimmer, so it stays clear of the highest one.
        const tip = plant.straight(end, cell(xOf(end), top, zOf(end)));
        yield* spire(plant, yOf(end) + 1, yOf(end), tip, Math.min(plant.between(3.3, 3.8), out - 4.5));
    }
}

/** The blocks of a limb. Every block touches the next with a whole side. @param {number} start @param {number} angle @param {number} far @param {number} rise */
function sweep(start, angle, far, rise) {
    /** @type {number[]} */
    const way = [];
    let last = start;
    const steps = Math.ceil(far * 2);
    for (let i = 1; i <= steps; i++) {
        const bend = Math.PI / 2 * i / steps;
        const x = round(MIDDLE + Math.cos(angle) * far * Math.sin(bend));
        const y = yOf(start) + round(rise * (1 - Math.cos(bend)));
        const z = round(MIDDLE + Math.sin(angle) * far * Math.sin(bend));
        for (const c of [cell(x, yOf(last), zOf(last)), cell(x, yOf(last), z), cell(x, y, z)]) {
            if (c !== last) {
                way.push(c);
                last = c;
            }
        }
    }
    return way;
}

/** Needles that hang from a limb. @param {Plant} plant @param {number} from */
function beard(plant, from) {
    plant.cloud(from, 1, 0, 0, 0.6);
    for (let down = plant.whole(2, 4); down > 0; down--) {
        if (yOf(from) - down >= LOWEST_LEAVES) plant.fill(from - down * UP, PART.LEAVES);
    }
}

/**
 * Skirts of boughs around a stem, one above the other and smaller each time, up to a thin tip. Up to thickTop the stem is the thick trunk, and higher up it
 * is one block wide.
 * @param {Plant} plant @param {number} bottom @param {number} thickTop @param {number} tip @param {number} wide
 * @returns {Generator<void, void, void>}
 */
function* spire(plant, bottom, thickTop, tip, wide) {
    let turn = plant.between(0, FULL_TURN);
    let y = bottom;
    while (y < yOf(tip)) {
        const left = (yOf(tip) - y) / (yOf(tip) - bottom);
        const reach = 1.1 + (wide - 1.1) * left;
        const isThick = y <= thickTop;
        skirt(plant, isThick ? MIDDLE : xOf(tip), y, isThick ? MIDDLE : zOf(tip), reach, turn);
        turn += 1.1;
        y += reach > 4 ? 4 : reach > 2.2 ? 3 : 2;
        yield;
    }
    plant.cloud(tip, 0.7, 0, 0, 0);
    plant.fill(tip + UP, PART.LEAVES);
    plant.fill(tip + 2 * UP, PART.LEAVES);
}

/**
 * Boughs that grow together near the stem and droop at their ends, which are further out than what is between them.
 * @param {Plant} plant @param {number} x @param {number} y @param {number} z @param {number} reach @param {number} turn
 */
function skirt(plant, x, y, z, reach, turn) {
    const boughs = reach > 4 ? 7 : reach > 2 ? 5 : 4;
    const droop = reach > 4 ? 2.6 : reach > 2 ? 1.6 : 0.8;
    // Ribs one block lower, where the needles cover them. The leaves of small skirts are close enough to the stem.
    for (let i = 0; i < boughs && reach > 3; i++) {
        const angle = turn + FULL_TURN * i / boughs;
        const length = round(reach * 0.45);
        for (let out = 1; out <= length; out++) {
            if (!plant.branch(cell(round(x + Math.cos(angle) * out), y - 1, round(z + Math.sin(angle) * out)), PART.WOOD)) break;
        }
    }
    for (let column = Math.floor(x - reach); column <= x + reach; column++) {
        for (let row = Math.floor(z - reach); row <= z + reach; row++) {
            const bough = Math.cos(boughs * (Math.atan2(row - z, column - x) - turn));
            const out = Math.hypot(column - x, row - z) / (reach * (0.84 + 0.16 * bough) + 0.3);
            if (out > 1 || out > 0.8 && plant.below(6) === 0 || Math.abs(column) > REACH || Math.abs(row) > REACH) continue;
            const top = y - round(droop * out * out);
            // As low as the needles further out, so there is no hole at a step.
            const next = Math.min(1, out + 1 / reach);
            const bottom = Math.max(y - round(droop * next * next), LOWEST_LEAVES);
            for (let level = top; level >= bottom; level--) plant.fill(cell(column, level, row), PART.LEAVES);
        }
    }
}
