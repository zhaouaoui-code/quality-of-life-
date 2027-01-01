import { EAST, FULL_TURN, PART, SOUTH, UP, cell, clamp, isWood, round, xOf, yOf, zOf } from "../shape.js";

/** The furthest leaves may be from the lowest trunk block, in x and z. */
const REACH = 13;
/** The middle of the trunk, which is two blocks wide. */
const MIDDLE = 0.5;
/** Vines end here, so players can walk below them. */
const LOWEST_VINE = 3;
const SIDES = [EAST, -EAST, SOUTH, -SOUTH];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A rainforest giant like a kapok tree: roots like planks around its foot, a long bare trunk, and high up long limbs that each carry a flat umbrella of
 * leaves at a height of its own. Vines hang from the umbrellas.
 * @type {import("../shape.js").Artist}
 */
export function* jungle(plant) {
    const top = plant.whole(30, 35);
    plant.trunk(0, top, 2);
    roots(plant);
    girth(plant, top - 16);
    const turn = plant.between(0, FULL_TURN);
    const high = 3;
    const low = plant.whole(4, 5);
    // The highest limbs carry the broad roof of the crown, and longer ones spread below it.
    for (let i = 0; i < high; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / high;
        limb(plant, top - 3 - i, angle, plant.between(6.5, 7.8), plant.whole(4, 5) - i % 2, plant.between(5.0, 5.8));
        yield;
    }
    for (let i = 0; i < low; i++) {
        const angle = turn + 0.5 + FULL_TURN * (i + plant.between(-0.15, 0.15)) / low;
        // Neighbours grow at different heights, so there is sky between their umbrellas.
        limb(plant, top - 10 - i % 2 * 4 + plant.whole(0, 1), angle, plant.between(8.0, 9.2), plant.whole(3, 5), plant.between(4.3, 5.2));
        yield;
    }
    umbrella(plant, cell(plant.whole(0, 1), top, plant.whole(0, 1)), plant.between(4.6, 5.4));
    yield;
    // One or two small boughs halfway up.
    for (let i = plant.whole(0, 1); i < 2; i++) limb(plant, Math.floor(top / 2) - 4 + 4 * i, turn + 1 + i * 2.6, plant.between(3.5, 4.5), 2, plant.between(2.4, 3.2));
    yield;
    vines(plant);
}

/** One plank of wood on each side that leans against the trunk, and thin roots between some of them. @param {Plant} plant */
function roots(plant) {
    for (const side of [-1, 1]) {
        root(plant, side, 0, 4, plant.whole(6, 8));
        root(plant, 0, side, 4, plant.whole(5, 8));
        if (plant.flip()) root(plant, side, plant.flip() ? 1 : -1, 3, plant.whole(2, 3));
    }
}

/** Makes the trunk four blocks thick, on each side up to a height of its own, so it becomes slimmer bit by bit. @param {Plant} plant @param {number} top */
function girth(plant, top) {
    for (let along = 0; along <= 1; along++) {
        for (const out of [-1, 2]) {
            for (const foot of [cell(along, 0, out), cell(out, 0, along)]) {
                const height = top - plant.whole(0, 7);
                // Bark at its end, so no pale ring shows there.
                for (let y = 0; y <= height; y++) plant.branch(foot + y * UP, y === height ? PART.WOOD : PART.LOG_Y);
            }
        }
    }
}

/** @param {Plant} plant @param {number} x @param {number} z @param {number} length @param {number} climb */
function root(plant, x, z, length, climb) {
    let footX = x === 0 ? plant.whole(0, 1) : x > 0 ? 1 : 0;
    let footZ = z === 0 ? plant.whole(0, 1) : z > 0 ? 1 : 0;
    for (let out = 0; out < length; out++) {
        // At a corner it goes to the side and to the front in turns.
        if (x !== 0 && (z === 0 || out % 2 === 0)) footX += x;
        else footZ += z;
        plant.root(footX, footZ, round(climb * Math.pow(1 - out / length, 1.6)));
    }
}

/**
 * A limb that leaves the trunk steeply, bends flat and carries an umbrella, and often a smaller one on a fork.
 * @param {Plant} plant @param {number} height @param {number} angle @param {number} length @param {number} rise @param {number} wide
 */
function limb(plant, height, angle, length, rise, wide) {
    const from = cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
    const bend = plant.between(-0.5, 0.5);
    const steps = Math.ceil(length * 2);
    const fork = plant.between(0.45, 0.6);
    let last = from;
    /** @type {number | undefined} */
    let forked;
    for (let i = 1; i <= steps; i++) {
        const part = i / steps;
        const turned = angle + bend * part * part;
        const to = cell(round(MIDDLE + Math.cos(turned) * length * part), height + round(rise * (1 - (1 - part) * (1 - part))), round(MIDDLE + Math.sin(turned) * length * part));
        const next = wood(plant, last, to, part < 0.3 ? 3 : part < 0.65 ? 2 : 1, steps - i);
        if (next !== to) break;
        last = next;
        if (forked === undefined && part >= fork) forked = next;
    }
    const grown = Math.hypot(xOf(last) - xOf(from), zOf(last) - zOf(from));
    if (grown > 2) umbrella(plant, last, Math.min(wide, grown));
    if (forked !== undefined && length > 7) {
        const side = angle - Math.sign(bend) * plant.between(0.8, 1.1);
        const to = cell(round(xOf(forked) + Math.cos(side) * 4), yOf(forked) - 2, round(zOf(forked) + Math.sin(side) * 4));
        const end = wood(plant, forked, to, 1, 0);
        if (end !== forked) umbrella(plant, end, 3.2);
    }
}

/**
 * One step of a limb, some blocks high, with some more steps to come. It turns one corner at a time, so all of it holds together.
 * @param {Plant} plant @param {number} from @param {number} to @param {number} thick @param {number} left
 */
function wood(plant, from, to, thick, left) {
    let last = from;
    while (last !== to) {
        const x = Math.sign(xOf(to) - xOf(last));
        const z = Math.sign(zOf(to) - zOf(last));
        const next = last + (x !== 0 ? x * EAST : z !== 0 ? z * SOUTH : Math.sign(yOf(to) - yOf(last)) * UP);
        if (!plant.branch(next, PART.WOOD)) {
            // What would have come after it is lost too.
            plant.lose(left);
            return last;
        }
        for (let down = 1; down < thick; down++) plant.branch(next - down * UP, PART.WOOD);
        last = next;
    }
    return last;
}

/** A flat dome of leaves on ribs of wood. A lobe around the end of each rib makes its edge uneven. @param {Plant} plant @param {number} middle @param {number} wide */
function umbrella(plant, middle, wide) {
    const ribs = plant.whole(4, 6);
    const turn = plant.between(0, FULL_TURN);
    plant.cloud(middle, wide * 0.62, 2, 0, 0.4);
    for (let i = 0; i < ribs; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / ribs;
        const lobe = plant.between(2.0, 2.7);
        const length = wide - lobe;
        const room = REACH - Math.ceil(lobe);
        const x = clamp(round(xOf(middle) + Math.cos(angle) * length), -room, room);
        const z = clamp(round(zOf(middle) + Math.sin(angle) * length), -room, room);
        plant.cloud(wood(plant, middle, cell(x, yOf(middle), z), 1, 0), lobe, 1, 0, 0.5);
    }
    const most = Math.ceil(wide);
    // No bare ribs on top of it.
    for (let x = -most; x <= most; x++) {
        for (let z = -most; z <= most; z++) {
            const rib = middle + x + z * SOUTH;
            if (isWood(plant.get(rib))) plant.fill(rib + UP, PART.LEAVES);
        }
    }
}

/** Strands of any length that hang from the edges of the umbrellas, and a few that climb the trunk. @param {Plant} plant */
function vines(plant) {
    // They hang beside the outermost leaves, because right below a leaf a vine has nothing to cling to. Leaves that are too far from a log to stay don't count.
    /** @type {number[]} */
    const edges = [];
    for (const leaf of plant.leafDistances().keys()) {
        for (const side of SIDES) {
            const c = leaf + side;
            if (plant.get(c) === PART.NONE && plant.get(c - UP) === PART.NONE && Math.max(Math.abs(xOf(c)), Math.abs(zOf(c))) <= REACH) edges.push(c);
        }
    }
    for (let i = 0; i < 40 && edges.length > 0; i++) {
        const top = edges[plant.below(edges.length)];
        // Most are short and a few are long.
        if (SIDES.every((side) => plant.get(top + side) !== PART.VINE)) strand(plant, top, 3 + Math.floor(13 * Math.pow(plant.random.next(), 2.2)));
    }
    for (let i = 0; i < 5; i++) {
        const side = SIDES[plant.whole(0, 3)];
        let bark = cell(plant.whole(0, 1), plant.whole(9, 22), plant.whole(0, 1));
        while (isWood(plant.get(bark))) bark += side;
        strand(plant, bark, plant.whole(3, 7));
    }
}

/** @param {Plant} plant @param {number} top @param {number} length */
function strand(plant, top, length) {
    for (let down = 0; down < length && yOf(top) - down >= LOWEST_VINE; down++) {
        const vine = top - down * UP;
        if (plant.get(vine) !== PART.NONE || !plant.isFree(vine)) return;
        plant.fill(vine, PART.VINE);
    }
}
