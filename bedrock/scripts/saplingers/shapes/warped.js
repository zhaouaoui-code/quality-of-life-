import { EAST, FULL_TURN, PART, SOUTH, UP, cell, round, xOf, yOf, zOf } from "../shape.js";
import { roomFor, spread } from "./fungus.js";

/** Only where the ceiling is low. */
const LOWEST = 20;
const LOW = 25;
const HIGHEST = 28;
/** How high the great blossom is, if there is room for all of it. */
const DEPTH = 8;
/** The great blossom starts no lower than this, so there is room for the arms below it. */
const LOWEST_THROAT = 13;
const SIDES = [[1, 0], [-1, 0], [0, 1], [0, -1]];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A huge warped fungus like a chandelier. A twisted stem opens into one great blossom at the top, whose petals point up like the spikes of a crown, with
 * light shining out between them. On the way up it sends out arms in a spiral, which turn up into smaller blossoms with a candle of shroomlight in each.
 * @type {import("../shape.js").Artist}
 */
export function* warped(plant) {
    const height = roomFor(plant, LOWEST, plant.whole(LOW, HIGHEST));
    const depth = Math.min(DEPTH, height - LOWEST_THROAT - 1);
    const throat = height - depth - 1;
    const turn = plant.flip() ? 1 : -1;
    stem(plant, throat, turn * plant.between(0.32, 0.45));
    yield;
    yield* arms(plant, throat, turn);
    const blossom = new Funnel(plant.between(10.6, 11.8), depth, depth * 0.33, plant.whole(6, 7), plant.between(0, FULL_TURN));
    const top = cell(0, throat, 0);
    ribs(plant, top, blossom);
    yield;
    yield* funnel(plant, top, blossom);
    lamp(plant, top, depth);
}

/** The stem goes on through the great blossom and ends in a lamp that lights it from inside. @param {Plant} plant @param {number} throat @param {number} depth */
function lamp(plant, throat, depth) {
    plant.straight(throat, throat + (depth - 3) * UP);
    for (let y = depth - 3; y <= depth; y++) {
        const wide = y === depth ? 0 : 1;
        for (let x = -wide; x <= wide; x++) for (let z = -wide; z <= wide; z++) if (Math.abs(x) + Math.abs(z) <= 1) plant.fill(throat + x + y * UP + z * SOUTH, PART.LIGHT);
    }
}

/** A straight core with strands that wind around it. The higher, the fewer. @param {Plant} plant @param {number} top @param {number} twist */
function stem(plant, top, twist) {
    plant.trunk(0, top, 1);
    const toes = plant.between(0, FULL_TURN);
    for (let x = -3; x <= 3; x++) {
        for (let z = -3; z <= 3; z++) {
            const foot = 2.6 + 0.8 * Math.sin(4 * Math.atan2(z, x) + toes) - Math.hypot(x, z);
            if ((x !== 0 || z !== 0) && foot > 0) plant.root(x, z, round(foot * 1.7));
        }
    }
    for (let y = 1; y <= top; y++) {
        const strands = y < top * 0.35 ? 3 : 2;
        for (let i = 0; i < strands; i++) {
            const angle = twist * y + FULL_TURN * i / strands;
            const x = round(Math.cos(angle));
            const z = round(Math.sin(angle));
            plant.branch(cell(x, y, z), PART.LOG_Y);
            // A corner alone would touch the core by an edge only.
            if (x !== 0 && z !== 0) plant.branch(cell(x, y, 0), PART.LOG_Y);
        }
    }
}

/**
 * Once around the stem, the lowest arms reaching out the furthest.
 * @param {Plant} plant @param {number} throat @param {number} turn
 * @returns {Generator<void, void, void>}
 */
function* arms(plant, throat, turn) {
    const count = plant.whole(4, 6);
    let angle = plant.between(0, FULL_TURN);
    for (let i = 0; i < count; i++) {
        const up = i / (count - 1);
        // The more there are, the smaller they stay, so you can see between them.
        const wide = plant.between(4.8, 5.4) - 0.35 * count - 1.2 * up;
        const far = plant.between(7.6, 8.6) - 2.4 * up;
        yield* arm(plant, 5 + round((throat - 13) * up), angle, far, plant.whole(3, 4), wide);
        angle += turn * FULL_TURN / count * plant.between(0.9, 1.15);
    }
}

/**
 * Grows out of the stem, then bends up and opens into a small blossom.
 * @param {Plant} plant @param {number} y @param {number} angle @param {number} far @param {number} rise @param {number} wide
 * @returns {Generator<void, void, void>}
 */
function* arm(plant, y, angle, far, rise, wide) {
    let last = cell(0, y, 0);
    for (let i = 1; i <= 4; i++) {
        const out = far * Math.sin(Math.PI / 2 * i / 4);
        const up = rise * (1 - Math.cos(Math.PI / 2 * i / 4));
        const next = cell(round(Math.cos(angle) * out), y + round(up), round(Math.sin(angle) * out));
        const end = limb(plant, last, next);
        // Twice as thick close to the stem.
        if (i <= 2) limb(plant, last - UP, end - UP);
        last = end;
        if (end !== next) break;
    }
    const reached = Math.hypot(xOf(last), zOf(last));
    if (reached > 3) {
        // An arm that was cut short holds a smaller blossom, so it stays clear of the stem.
        const radius = Math.min(wide, reached - 1.5);
        const depth = round(radius * 1.1);
        yield* funnel(plant, last, new Funnel(radius, depth, 0.8, 5, plant.between(0, FULL_TURN)));
        // Like the candles of a chandelier.
        for (let up = 1; up <= depth + 2; up++) plant.fill(last + up * UP, PART.LIGHT);
    }
}

/**
 * Like a straight branch, but never cuts a corner, so all of its blocks touch by their sides. It has bark on every side, because it would show the ends of
 * its logs at every turn.
 * @param {Plant} plant @param {number} from @param {number} to
 */
function limb(plant, from, to) {
    let last = from;
    while (last !== to) {
        const x = xOf(to) - xOf(last);
        const y = yOf(to) - yOf(last);
        const z = zOf(to) - zOf(last);
        const next = last + (Math.abs(x) >= Math.max(Math.abs(y), Math.abs(z)) ? Math.sign(x) * EAST : Math.abs(z) >= Math.abs(y) ? Math.sign(z) * SOUTH : Math.sign(y) * UP);
        if (!plant.branch(next, PART.WOOD)) return last;
        last = next;
    }
    return last;
}

/** Strands of the stem that run up below the great blossom, one to each petal. @param {Plant} plant @param {number} throat @param {Funnel} blossom */
function ribs(plant, throat, blossom) {
    for (let i = 0; i < blossom.petals; i++) {
        const angle = (blossom.angle + FULL_TURN * (i + plant.between(-0.08, 0.08))) / blossom.petals;
        const far = blossom.wide * plant.between(0.55, 0.85);
        const parts = Math.ceil(far);
        let last = throat - 2 * UP;
        for (let part = 1; part <= parts; part++) {
            const x = round(Math.cos(angle) * far * part / parts);
            const z = round(Math.sin(angle) * far * part / parts);
            const next = throat + x * EAST + (blossom.bottom(x, z) - 1) * UP + z * SOUTH;
            last = limb(plant, last, next);
            if (last !== next) break;
        }
    }
}

/** A trumpet that rises steeply around its throat. Its rim has petals that stand up and reach out, and notches between them. */
class Funnel {
    /** @param {number} wide @param {number} depth @param {number} wave @param {number} petals how many @param {number} angle */
    constructor(wide, depth, wave, petals, angle) {
        this.wide = wide;
        this.depth = depth;
        this.wave = wave;
        this.petals = petals;
        this.angle = angle;
        /** How high the blossom is at each place, because every place is asked for five times. @type {Map<number, number>} */
        this.tops = new Map();
    }

    /** From 1 in the middle of a petal to -1 between two of them. @param {number} x @param {number} z */
    petal(x, z) {
        return Math.cos(this.petals * Math.atan2(z, x) - this.angle);
    }

    /** @param {number} x @param {number} z */
    out(x, z) {
        return Math.hypot(x, z) / (this.wide * (0.88 + 0.12 * this.petal(x, z)));
    }

    /** @param {number} x @param {number} z */
    isRim(x, z) {
        return this.out(x, z) <= 1 && SIDES.some(([sideX, sideZ]) => this.out(x + sideX, z + sideZ) > 1);
    }

    /** @param {number} x @param {number} z */
    top(x, z) {
        const place = cell(x, 0, z);
        let top = this.tops.get(place);
        if (top === undefined) {
            const out = this.isRim(x, z) ? 1.05 : Math.min(1, this.out(x, z));
            top = round((this.depth - this.wave) * Math.pow(out, 0.7) + this.wave * out * out * this.petal(x, z));
            this.tops.set(place, top);
        }
        return top;
    }

    /** As low as what is beside it, so the blossom has no gaps where it is steep. @param {number} x @param {number} z */
    bottom(x, z) {
        return Math.min(this.top(x, z), ...SIDES.map(([sideX, sideZ]) => this.top(x + sideX, z + sideZ)));
    }
}

/**
 * A thin bowl with light in its middle and a few lamps below its rim.
 * @param {Plant} plant @param {number} throat @param {Funnel} blossom
 * @returns {Generator<void, void, void>}
 */
function* funnel(plant, throat, blossom) {
    /** @type {Map<number, number>} */
    const cap = new Map();
    /** @type {number[]} */
    const below = [];
    const reach = Math.ceil(blossom.wide);
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            const out = blossom.out(x, z);
            if (out > 1) continue;
            const column = throat + x + z * SOUTH;
            const top = blossom.top(x, z);
            const bottom = blossom.bottom(x, z);
            for (let y = bottom; y <= top; y++) cap.set(column + y * UP, PART.LEAVES);
            if (Math.hypot(x, z) < blossom.wide * 0.2) cap.set(column + (top + 1) * UP, PART.LIGHT);
            if (out > 0.7) below.push(column + (bottom - 1) * UP);
        }
        if (x % 4 === 0) yield;
    }
    spread(plant, cap);
    for (let i = round(blossom.wide * 0.9); i > 0; i--) {
        const hanging = below[plant.whole(0, below.length - 1)];
        if (plant.get(hanging + UP) === PART.LEAVES) plant.fill(hanging, PART.LIGHT);
    }
    yield;
}
