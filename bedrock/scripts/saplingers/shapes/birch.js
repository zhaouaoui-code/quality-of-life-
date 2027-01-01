import { EAST, FULL_TURN, PART, SOUTH, UP, cell, round, xOf, yOf, zOf } from "../shape.js";

/** Leaves room to walk under the tree. */
const LOWEST_TIP = 4;
/** The furthest leaves may be from the trunk, in x and z. */
const REACH = 13;
const ROUTES_TO_TRY = 12;
const SIDES = [[1, 0], [0, 1], [-1, 0], [0, -1]];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A birch like a fountain. Slim white stems rise from one foot, lean out further and further and bend over at the top. Each ends in a weeping dome with a
 * fringe of falling leaves: a high one in the middle, and lower ones further out.
 * @type {import("../shape.js").Artist}
 */
export function* birch(plant) {
    const height = plant.whole(20, 22);
    plant.trunk(0, height, 1);
    roots(plant);
    const stems = plant.whole(5, 6);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < stems; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / stems;
        const isInner = i % 2 === 0;
        const top = isInner ? plant.whole(15, 18) : plant.whole(11, 13);
        stem(plant, angle, 1 + i % 3, top, isInner ? 5.6 : 7.4, isInner ? plant.between(3.2, 3.9) : plant.between(2.9, 3.5));
        yield;
    }
    twig(plant, cell(0, height - plant.whole(4, 6), 0), turn + plant.between(0, FULL_TURN));
    dome(plant, cell(0, height, 0), plant.between(3.7, 4.4));
}

/** Low roots on all sides, so the clump stands on a wide foot. @param {Plant} plant */
function roots(plant) {
    for (const [x, z] of SIDES) {
        plant.root(x, z, plant.whole(1, 3));
        // Without the root next to the trunk, the next one would stand alone.
        if (plant.get(cell(x, 0, z)) !== PART.NONE && plant.below(3) > 0) plant.root(x * 2, z * 2, 0);
    }
}

/**
 * A stem that leans out and carries a dome. Without a clear way up it is left out.
 * @param {Plant} plant @param {number} direction @param {number} start @param {number} top @param {number} far @param {number} wide
 */
function stem(plant, direction, start, top, far, wide) {
    for (let tries = 0; tries < ROUTES_TO_TRY; tries++) {
        const way = lean(direction + plant.between(-0.05, 0.05) * tries, plant.between(-0.35, 0.35), far + plant.between(-0.6, 0.6), start, top);
        if (plant.isClear(way)) {
            // Bark on every side, because the steps of a leaning stem would show the ends of its logs.
            for (const c of way) plant.branch(c, PART.WOOD);
            dome(plant, way[way.length - 1], wide);
            twig(plant, way[Math.floor(way.length * 3 / 5)], direction + (plant.flip() ? 1.3 : -1.3));
            return;
        }
    }
}

/** The blocks of a leaning stem from the bottom up. Every block touches the next with a whole side. @param {number} angle @param {number} bend @param {number} far @param {number} start @param {number} top */
function lean(angle, bend, far, start, top) {
    /** @type {number[]} */
    const way = [];
    let last = cell(0, start, 0);
    for (let y = start; y <= top; y++) {
        const part = (y - start) / (top - start);
        last = step(way, last, angle + bend * part, 1 + (far - 1) * Math.pow(part, 1.4), y);
    }
    // Then it bends over.
    for (let beyond = 1; beyond <= 2; beyond++) last = step(way, last, angle + bend, far + beyond, top);
    return way;
}

/** Goes on to a place at a distance from the trunk, first up and then sideways. @param {number[]} way @param {number} from @param {number} angle @param {number} out @param {number} y */
function step(way, from, angle, out, y) {
    const to = cell(round(Math.cos(angle) * out), y, round(Math.sin(angle) * out));
    let last = from;
    while (last !== to) {
        const x = xOf(to) - xOf(last);
        last += yOf(last) !== y ? UP : x !== 0 ? Math.sign(x) * EAST : Math.sign(zOf(to) - zOf(last)) * SOUTH;
        way.push(last);
    }
    return last;
}

/** A short branch halfway up with a small dome of its own. @param {Plant} plant @param {number} from @param {number} angle */
function twig(plant, from, angle) {
    let end = from;
    for (let out = 1; out <= 2; out++) {
        const next = from + round(Math.cos(angle) * out) + (out - 1) * UP + round(Math.sin(angle) * out) * SOUTH;
        if (!plant.branch(next, PART.WOOD)) return;
        end = next;
    }
    dome(plant, end, plant.between(1.7, 2.3));
}

/** A thin dome of leaves, on three twigs if it is large. All around it a fringe falls down, long in some places and short in others. @param {Plant} plant @param {number} middle @param {number} wide */
function dome(plant, middle, wide) {
    const turn = plant.between(0, FULL_TURN);
    // Only as long as the leaves above them.
    for (let i = 0; i < 3 && wide > 2.5; i++) {
        const angle = turn + FULL_TURN * i / 3;
        for (let out = 1; out <= 2; out++) {
            if (!plant.branch(middle + round(Math.cos(angle) * out) + round(Math.sin(angle) * out) * SOUTH, PART.WOOD)) break;
        }
    }
    const reach = Math.ceil(wide);
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            const angle = Math.atan2(z, x);
            const out = Math.hypot(x, z) / (wide * (0.9 + 0.1 * Math.sin(4 * angle + turn)) + 0.2);
            if (out > 1 || Math.abs(xOf(middle) + x) > REACH || Math.abs(zOf(middle) + z) > REACH) continue;
            const top = round(1.7 - 1.8 * out * out);
            let bottom = Math.min(top, out > 0.4 ? 0 : 1);
            if (out > 0.72) bottom -= Math.max(0, round(Math.min(2.0, wide * 0.7) + 2.2 * Math.sin(3 * angle + turn) + plant.between(-1.2, 1.2)));
            for (let y = top; y >= bottom && yOf(middle) + y >= LOWEST_TIP; y--) plant.fill(middle + x + y * UP + z * SOUTH, PART.LEAVES);
        }
    }
}
