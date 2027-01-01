import { EAST, FULL_TURN, PART, SOUTH, UP, apart, cell, clamp, round, towards, xOf, yOf, zOf } from "../shape.js";

/** Each limb turns this far from the one below it, like leaves on a stem, so no cushion lies straight above another. */
const LIMB_TURN = 2.4;
/** The furthest leaves may be from the trunk, in x and z. */
const REACH = 13;
/** Leaves room to walk under the hanging blossom. */
const LOWEST_TIP = 4;
/** Leaves room to walk under the limbs, which are two blocks high. */
const LOWEST_LIMB = 5;
const HIGHEST_CUSHION = 15;
/** How far one cushion has to be above another to be separate from it. */
const THICKNESS = 4;
const ROUTES_TO_TRY = 20;

/** @typedef {import("../shape.js").Plant} Plant */
/** A pad of blossom that lies on the end of a limb. @typedef {{middle: number, wide: number}} Cushion */

/**
 * An old cherry like a giant bonsai. A short trunk leans and twists, and long limbs sweep out from it like low bridges. They carry separate cushions of
 * blossom at many heights, with sky between them, and drapes of blossom fall from the rims like small waterfalls.
 * @type {import("../shape.js").Artist}
 */
export function* cherry(plant) {
    const foot = plant.whole(3, 4);
    const start = cell(0, foot, 0);
    plant.trunk(0, foot - 1, 1);
    // Bark on its top, because the trunk leans away from there.
    plant.need(start, PART.WOOD);
    drawFoot(plant, foot);
    let angle = plant.between(0, FULL_TURN);
    let way = lean(plant, start, angle);
    // It leans to another side if something stands there.
    for (let i = 1; i < ROUTES_TO_TRY && !plant.isClear(way); i++) {
        angle = plant.between(0, FULL_TURN);
        way = lean(plant, start, angle);
    }
    const trunk = drawTrunk(plant, way);
    /** @type {Cushion[]} */
    const cushions = [{ middle: trunk[trunk.length - 1], wide: plant.between(3.6, 4.3) }];
    const limbs = plant.whole(5, 6);
    yield;
    // The lowest limb goes back over the foot, against the lean, and is the longest.
    for (let i = 0; i < limbs; i++) {
        const to = angle + Math.PI + i * LIMB_TURN + plant.between(-0.2, 0.2);
        const part = i / (limbs - 1);
        drawLimb(plant, trunk[round((0.2 + 0.52 * part) * (trunk.length - 1))], to, 8.8 - 1.8 * part, cushions);
        yield;
    }
    for (const cushion of cushions) {
        drawCushion(plant, cushion);
        yield;
    }
    // At last, so they only hang where nothing is below.
    for (const cushion of cushions) drawDrapes(plant, cushion);
}

/** How much sky is between two cushions, or less than 0 if they grow into each other. @param {Cushion} one @param {Cushion} other */
function gapBetween(one, other) {
    const beside = Math.hypot(xOf(one.middle) - xOf(other.middle), zOf(one.middle) - zOf(other.middle)) - one.wide - other.wide;
    return Math.max(beside, Math.abs(yOf(one.middle) - yOf(other.middle)) - THICKNESS);
}

/** How much sky is between a cushion and the nearest of the others. @param {Cushion} cushion @param {Cushion[]} others */
const gap = (cushion, others) => others.reduce((least, other) => Math.min(least, gapBetween(cushion, other)), Infinity);

/** Makes the lowest part of the trunk thick, and lets roots run out from it. @param {Plant} plant @param {number} foot */
function drawFoot(plant, foot) {
    for (let side = -1; side <= 1; side += 2) {
        plant.root(side, 0, foot);
        plant.root(0, side, foot);
        plant.root(side, side, plant.whole(0, foot - 1));
        plant.root(side, -side, plant.whole(0, foot - 1));
    }
    const roots = plant.whole(4, 5);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < roots; i++) drawRoot(plant, turn + FULL_TURN * (i + plant.between(-0.25, 0.25)) / roots);
}

/** A low crooked root. @param {Plant} plant @param {number} angle */
function drawRoot(plant, angle) {
    let way = angle;
    let x = Math.cos(angle) * 2;
    let z = Math.sin(angle) * 2;
    for (let height = plant.whole(1, 2); height >= 0; height--) {
        plant.root(round(x), round(z), height);
        // Something is in the way of the root, so the next part would have nothing to hold on to.
        if (plant.get(cell(round(x), height, round(z))) === PART.NONE) return;
        way += plant.between(-0.4, 0.4);
        x += Math.cos(way);
        z += Math.sin(way);
    }
}

/** The way of the upper part of the trunk, which leans out, winds around and comes back at the top. @param {Plant} plant @param {number} start @param {number} angle */
function lean(plant, start, angle) {
    const height = plant.whole(9, 11);
    const far = plant.between(3.6, 4.6);
    const twist = plant.between(0.6, 1.2) * (plant.flip() ? 1 : -1);
    const way = [start];
    for (let up = 1; up <= height; up++) {
        const part = up / height;
        step(way, towards(start, angle + twist * part, far * Math.sin(part * Math.PI * 0.9), up));
    }
    return way;
}

/** Thick where it leaves the foot, and thinner further up. Returns the middle of what could grow. @param {Plant} plant @param {number[]} way */
function drawTrunk(plant, way) {
    const trunk = grow(plant, way);
    const bottom = yOf(way[0]);
    const height = yOf(way[way.length - 1]) - bottom;
    for (const c of trunk) {
        const part = (yOf(c) - bottom) / height;
        if (part < 0.7) {
            plant.branch(c + EAST, PART.WOOD);
            plant.branch(c + SOUTH, PART.WOOD);
        }
        if (part < 0.2) {
            plant.branch(c - EAST, PART.WOOD);
            plant.branch(c - SOUTH, PART.WOOD);
        }
    }
    return trunk;
}

/**
 * A long limb that rises, dips and rises again, with one cushion on its end and maybe one on a twig to the side.
 * @param {Plant} plant @param {number} start @param {number} angle @param {number} far @param {Cushion[]} cushions
 */
function drawLimb(plant, start, angle, far, cushions) {
    /** @type {number[] | undefined} */
    let best;
    const wide = plant.between(3.4, 4.1);
    let bestGap = -Infinity;
    /** @type {number | undefined} */
    let obstacle;
    // The later routes climb over what stands in the way. The best one ends where the most sky is.
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const to = angle + plant.between(-0.05, 0.05) * i;
        const bend = plant.between(1.2, 2.4) * (plant.flip() ? 1 : -1);
        const height = Math.min(HIGHEST_CUSHION, yOf(start) + plant.whole(0, 2) + Math.floor(i / 5));
        const way = sweep(start, towards(cell(0, height, 0), to, far + plant.between(-0.5, 0.5), 0), plant.between(0.9, 1.5), bend);
        obstacle = way.find((c) => !plant.isFree(c));
        const free = Math.min(1, gap({ middle: way[way.length - 1], wide }, cushions));
        if (free > bestGap && obstacle === undefined) {
            best = way;
            bestGap = free;
        }
    }
    if (best === undefined || best.length === 1) {
        // No route is clear. Counts as lost, so the plant isn't taken for a whole one.
        if (obstacle !== undefined) plant.branch(obstacle, PART.WOOD);
        return;
    }
    const limb = grow(plant, best);
    thicken(plant, limb, angle);
    cushions.push({ middle: limb[limb.length - 1], wide });
    drawTwig(plant, limb[Math.floor(limb.length * 3 / 5)], angle, cushions);
}

/** Makes a limb two blocks high up to the middle, and also two blocks wide near the trunk. @param {Plant} plant @param {number[]} limb @param {number} angle */
function thicken(plant, limb, angle) {
    // The second row lies across the way the limb goes.
    const across = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle)) ? SOUTH : EAST;
    for (let i = 0; i < Math.floor(limb.length / 2); i++) {
        plant.branch(limb[i] - UP, PART.WOOD);
        if (i < Math.floor(limb.length / 4)) {
            plant.branch(limb[i] + across, PART.WOOD);
            plant.branch(limb[i] + across - UP, PART.WOOD);
        }
    }
}

/** A thin branch that rises beside a limb and carries a small cushion, if there is enough sky for one. @param {Plant} plant @param {number} start @param {number} angle @param {Cushion[]} cushions */
function drawTwig(plant, start, angle, cushions) {
    const wide = plant.between(2.3, 3.0);
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const way = angle + plant.between(0.5, 2.2) * (plant.flip() ? 1 : -1);
        const to = towards(start, way, 3, Math.min(plant.whole(2, 4), HIGHEST_CUSHION - yOf(start)));
        const twig = sweep(start, to, 0, 0);
        if (gap({ middle: to, wide }, cushions) >= 0 && plant.isClear(twig)) {
            grow(plant, twig);
            cushions.push({ middle: to, wide });
            return;
        }
    }
}

/** The way of a limb. wave is how high its bridge is, and bend how far it swings to the side. @param {number} start @param {number} to @param {number} wave @param {number} bend */
function sweep(start, to, wave, bend) {
    const way = [start];
    const toX = xOf(to) - xOf(start);
    const toY = yOf(to) - yOf(start);
    const toZ = zOf(to) - zOf(start);
    const far = Math.hypot(toX, toZ);
    const steps = Math.ceil(far * 2) + 1;
    for (let i = 1; i <= steps; i++) {
        const part = i / steps;
        const side = far === 0 ? 0 : bend * Math.sin(part * Math.PI) / far;
        const x = xOf(start) + toX * part - toZ * side;
        const y = yOf(start) + toY * part + wave * Math.sin(part * FULL_TURN);
        const z = zOf(start) + toZ * part + toX * side;
        step(way, cell(round(x), Math.max(LOWEST_LIMB, round(y)), round(z)));
    }
    return way;
}

/** Goes on to a place, first sideways and then up or down. Every block touches the next with a whole side. @param {number[]} way @param {number} to */
function step(way, to) {
    let last = way[way.length - 1];
    while (last !== to) {
        const x = Math.sign(xOf(to) - xOf(last));
        const z = Math.sign(zOf(to) - zOf(last));
        last += x !== 0 ? x * EAST : z !== 0 ? z * SOUTH : Math.sign(yOf(to) - yOf(last)) * UP;
        way.push(last);
    }
}

/** Bark on every side, because crooked logs would show their cut ends. Returns the part of the way it could grow. @param {Plant} plant @param {number[]} way */
function grow(plant, way) {
    for (let i = 0; i < way.length; i++) {
        if (!plant.branch(way[i], PART.WOOD)) {
            // What would have come after it is lost too.
            plant.lose(way.length - i - 1);
            return way.slice(0, Math.max(1, i));
        }
    }
    return way;
}

/** Flat below and round on top, on thin twigs. @param {Plant} plant @param {Cushion} cushion */
function drawCushion(plant, { middle, wide }) {
    const turn = plant.between(0, FULL_TURN);
    const twigs = wide > 2.8 ? 5 : 3;
    for (let i = 0; i < twigs; i++) {
        const angle = turn + FULL_TURN * i / twigs;
        // Ends inside the blossom, so no bare wood sticks out.
        const end = towards(middle, angle, Math.max(1, wide * edge(angle, turn) - 1.4), 0);
        const most = REACH - 2;
        grow(plant, sweep(middle, cell(clamp(xOf(end), -most, most), yOf(end), clamp(zOf(end), -most, most)), 0, 0));
    }
    const reach = Math.ceil(wide) + 1;
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            const column = middle + x + z * SOUTH;
            const out = Math.hypot(x, z) / (wide * edge(Math.atan2(z, x), turn) + 0.3);
            if (out > 1 || Math.abs(xOf(column)) > REACH || Math.abs(zOf(column)) > REACH) continue;
            // Tufts below the twigs, so the cushion is pink from below too.
            if (plant.get(column) !== PART.NONE && plant.below(5) < 3) plant.fill(column - UP, PART.LEAVES);
            const top = round((1 + wide * 0.38) * (1 - out * out));
            for (let y = 0; y <= top; y++) plant.fill(column + y * UP, PART.LEAVES);
        }
    }
}

/** How far a cushion reaches in each direction, so none of them is a circle. @param {number} angle @param {number} turn */
const edge = (angle, turn) => 0.95 + 0.1 * Math.sin(2 * angle - turn) + 0.09 * Math.sin(3 * angle + turn);

/** Drapes of blossom that fall from parts of the rim like small waterfalls, and short tufts between them. @param {Plant} plant @param {Cushion} cushion */
function drawDrapes(plant, { middle, wide }) {
    const drapes = wide > 2.8 ? 2 : 1;
    const turn = plant.between(0, FULL_TURN);
    const longest = plant.between(4, 6);
    const reach = Math.ceil(wide) + 1;
    /** @type {[number, number][]} */
    const lengths = [];
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            const column = middle + x + z * SOUTH;
            if (Math.hypot(x, z) > wide - 0.7 && plant.get(column) === PART.LEAVES) {
                // How far it is along the rim to the middle of the nearest drape.
                const away = apart(Math.atan2(z, x) - turn, FULL_TURN / drapes) * wide;
                const tuft = plant.below(4) === 0 ? 1 : 0;
                const length = Math.max(tuft, round(longest - away * 1.9 + plant.between(-0.7, 0.7)));
                lengths.push([column, Math.min(length, room(plant, column, length))]);
            }
        }
    }
    for (const [column, length] of lengths) for (let down = 1; down <= length; down++) plant.fill(column - down * UP, PART.LEAVES);
}

/**
 * How far blossom can hang down from a place without touching what isn't part of its cushion. It ends well above what is below, because it would look like a
 * post otherwise.
 * @param {Plant} plant @param {number} column @param {number} wanted
 */
function room(plant, column, wanted) {
    let free = 0;
    while (free < wanted + 2 && isOpen(plant, column - (free + 1) * UP, free > 0)) free++;
    return Math.min(free - 2, yOf(column) - LOWEST_TIP);
}

/** @param {Plant} plant @param {number} c @param {boolean} alsoBeside */
const isOpen = (plant, c, alsoBeside) => plant.isFree(c) && plant.get(c) === PART.NONE
    && !(alsoBeside && [EAST, -EAST, SOUTH, -SOUTH].some((side) => plant.get(c + side) !== PART.NONE));
