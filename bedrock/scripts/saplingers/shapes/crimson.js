import { EAST, FULL_TURN, PART, SOUTH, UP, apart, cell, round, xOf, yOf, zOf } from "../shape.js";
import { roomFor, spread } from "./fungus.js";

/** Only where the ceiling is low. */
const LOWEST = 18;
const LOW = 24;
const HIGHEST = 26;
/** A lower fungus has only two caps, because three would touch. */
const ENOUGH_FOR_THREE = 21;
/** Nothing but the stem, its roots and vines is lower than this, so you can walk below the lowest cap. */
const CLEAR = 4;
/** Up to here the stem stands upright, higher up it winds. */
const UPRIGHT = 4;
const SIDES = [[1, 0], [-1, 0], [0, 1], [0, -1]];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A huge crimson fungus like a pagoda. A thick, swollen stem winds up through three caps, each smaller than the one below it and a little off centre. Their
 * rims droop in uneven corners that end in a lantern of shroomlight, and more light and weeping vines hang in the hollow below them.
 * @type {import("../shape.js").Artist}
 */
export function* crimson(plant) {
    const height = roomFor(plant, LOWEST, plant.whole(LOW, HIGHEST));
    const stem = new Stem(height - 3, plant.between(1.3, 2.3), plant.between(0, FULL_TURN));
    stem.draw(plant);
    yield;
    const wide = plant.between(10.2, 11.6);
    const low = Math.max(8, round(height * 0.36 + plant.between(-0.4, 0.4)));
    yield* cap(plant, stem, low, new Roof(plant, wide, 2.6, 2.6, 7));
    if (height >= ENOUGH_FOR_THREE) {
        const middle = round(height * 0.62 + plant.between(-0.4, 0.4));
        yield* cap(plant, stem, middle, new Roof(plant, wide * plant.between(0.58, 0.66), 1.9, 1.4, 6));
    }
    yield* cap(plant, stem, height - 4, new Roof(plant, wide * plant.between(0.33, 0.4), 3.4, 0.8, 5));
}

/** The line the stem follows, and how thick it is along it. */
class Stem {
    /** @param {number} top @param {number} bow @param {number} direction */
    constructor(top, bow, direction) {
        this.top = top;
        this.bow = bow;
        this.direction = direction;
    }

    /** @param {number} y */
    x(y) {
        return Math.cos(this.direction) * this.sway(y);
    }

    /** @param {number} y */
    z(y) {
        return Math.sin(this.direction) * this.sway(y);
    }

    /** @param {number} y */
    sway(y) {
        return y <= UPRIGHT ? 0 : this.bow * Math.sin(1.5 * Math.PI * (y - UPRIGHT) / (this.top - UPRIGHT));
    }

    /** @param {number} y */
    thickness(y) {
        const belly = Math.exp(-(y - 2.5) * (y - 2.5) / 9);
        return 1.9 - 0.8 * y / this.top + 0.9 * belly;
    }

    /** @param {number} y */
    middle(y) {
        return cell(round(this.x(y)), y, round(this.z(y)));
    }

    /** @param {Plant} plant */
    draw(plant) {
        for (let y = 0; y <= this.top; y++) {
            const middle = this.middle(y);
            plant.need(middle, PART.LOG_Y);
            // Where the stem steps aside, this keeps it in one piece.
            if (y > 0) plant.need(middle - UP, PART.LOG_Y);
        }
        const toes = plant.between(0, FULL_TURN);
        for (let x = -4; x <= 4; x++) {
            for (let z = -4; z <= 4; z++) {
                const foot = 3.3 + 0.8 * Math.sin(5 * Math.atan2(z, x) + toes) - Math.hypot(x, z);
                if ((x !== 0 || z !== 0) && foot > 0) plant.root(x, z, round(foot * 1.6));
            }
        }
        for (let y = 1; y <= this.top; y++) {
            const middleX = this.x(y);
            const middleZ = this.z(y);
            const thickness = this.thickness(y);
            for (let x = -5; x <= 5; x++) for (let z = -5; z <= 5; z++) if (Math.hypot(x - middleX, z - middleZ) <= thickness) plant.branch(cell(x, y, z), PART.LOG_Y);
        }
    }
}

/** The roof of a cap: high in the middle, almost flat further out, and drooping at the corners of its edge. */
class Roof {
    /** @param {Plant} plant @param {number} wide @param {number} rise @param {number} droop @param {number} corners how many */
    constructor(plant, wide, rise, droop, corners) {
        this.wide = wide;
        this.rise = rise;
        this.droop = droop;
        this.corners = Array.from({ length: corners }, (_, i) => FULL_TURN * (i + plant.between(-0.28, 0.28)) / corners);
    }

    /** How far out a place is, from 0 in the middle to 1 at the edge. @param {number} x @param {number} z */
    out(x, z) {
        return Math.hypot(x, z) / (this.wide * (0.86 + 0.14 * this.corner(x, z)));
    }

    /** @param {number} x @param {number} z */
    top(x, z) {
        const out = Math.min(1, this.out(x, z));
        const bend = Math.max(0, out - 0.66) / 0.34;
        return round(this.rise * Math.pow(1 - out, 1.4) - bend * bend * this.droop * (0.25 + 0.75 * this.corner(x, z)));
    }

    /** From 1 at a corner to 0 between two of them. @param {number} x @param {number} z */
    corner(x, z) {
        const angle = Math.atan2(z, x);
        let nearest = Math.PI;
        for (const corner of this.corners) nearest = Math.min(nearest, apart(angle - corner, FULL_TURN));
        const off = nearest * this.corners.length / Math.PI;
        return off >= 1 ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * off);
    }
}

/**
 * A hollow cap around the stem. rim is how high its edge is before it droops.
 * @param {Plant} plant @param {Stem} stem @param {number} rim @param {Roof} roof
 * @returns {Generator<void, void, void>}
 */
function* cap(plant, stem, rim, roof) {
    const middle = stem.middle(rim + 1) - UP;
    struts(plant, stem, middle, roof);
    /** @type {Map<number, number>} */
    const made = new Map();
    /** @type {number[]} */
    const hollow = [];
    const reach = Math.ceil(roof.wide);
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            if (roof.out(x, z) > 1) continue;
            const column = middle + x + z * SOUTH;
            const top = roof.top(x, z);
            let bottom = top;
            let isRim = false;
            for (const [sideX, sideZ] of SIDES) {
                isRim ||= roof.out(x + sideX, z + sideZ) > 1;
                bottom = Math.min(bottom, roof.top(x + sideX, z + sideZ));
            }
            if (isRim) bottom = top - round(0.3 + 0.35 * roof.droop * roof.corner(x, z) + plant.between(-0.4, 0.4));
            else hollow.push(column + (bottom - 1) * UP);
            bottom = Math.max(bottom, CLEAR + 1 - rim);
            for (let y = top; y >= bottom; y--) made.set(column + y * UP, PART.LEAVES);
            if (isRim && roof.corner(x, z) > 0.93) made.set(column + (bottom - 1) * UP, PART.LIGHT);
        }
        if (x % 4 === 0) yield;
    }
    spread(plant, made);
    light(plant, hollow);
    vines(plant, hollow, round(roof.wide * 0.6));
    yield;
}

/** Limbs that hold the cap up from below like the ribs of an umbrella, one towards each corner. @param {Plant} plant @param {Stem} stem @param {number} middle @param {Roof} roof */
function struts(plant, stem, middle, roof) {
    for (const corner of roof.corners) {
        const far = roof.wide * plant.between(0.45, 0.62);
        const x = round(Math.cos(corner) * far);
        const z = round(Math.sin(corner) * far);
        const height = round(far * plant.between(0.5, 0.7));
        const foot = stem.middle(yOf(middle) + roof.top(x, z) - 1 - height);
        const end = plant.straight(foot, middle + x * EAST + z * SOUTH + (roof.top(x, z) - 1) * UP);
        if (end !== foot) plant.straight(foot - UP, end - UP);
    }
}

/** How many blocks it is from one place to another, without going up or down. @param {number} one @param {number} other */
const aside = (one, other) => Math.abs(xOf(one) - xOf(other)) + Math.abs(zOf(one) - zOf(other));

/** Groups of shroomlights right below the cap. @param {Plant} plant @param {number[]} hollow */
function light(plant, hollow) {
    for (let i = Math.floor(hollow.length / 28); i >= 0; i--) {
        const lamp = hollow[plant.whole(0, hollow.length - 1)];
        for (const c of hollow) if (aside(c, lamp) <= 1 && plant.get(c + UP) === PART.LEAVES && plant.below(3) > 0) plant.fill(c, PART.LIGHT);
    }
}

/** Curtains of vines, longest in their middle. @param {Plant} plant @param {number[]} hollow @param {number} longest */
function vines(plant, hollow, longest) {
    for (let i = Math.floor(hollow.length / 22); i >= 0; i--) {
        const curtain = hollow[plant.whole(0, hollow.length - 1)];
        const length = plant.whole(2, longest);
        for (const c of hollow) {
            const away = aside(c, curtain);
            if (away === 0 || away <= 2 && plant.below(3) === 0) hang(plant, c, length - away * plant.whole(1, 2));
        }
    }
}

/** @param {Plant} plant @param {number} from @param {number} length */
function hang(plant, from, length) {
    for (let i = 0; i < length && plant.get(from + (1 - i) * UP) !== PART.NONE && yOf(from) - i > 1; i++) plant.fill(from - i * UP, PART.VINE);
}
