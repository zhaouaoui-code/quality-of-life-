import { EAST, FULL_TURN, PART, SOUTH, UP, cell, isWood, round, xOf, zOf } from "../shape.js";

/** How far the tip of a flame goes on above its stem. */
const TIP = 5;
/** How high the flames around the middle are, compared to it. High and low ones take turns. */
const HEIGHTS = [0.82, 0.57, 0.72, 0.5, 0.64, 0.54];
const SIDES = [[1, 0], [0, 1], [-1, 0], [0, -1]];
const ROUTES_TO_TRY = 12;

/** @typedef {import("../shape.js").Plant} Plant */
/** Lets red, orange and yellow leaves flow into each other in wide soft waves. @typedef {{first: number, second: number}} Colors */

/**
 * A poplar like a burning fire. A tall straight stem carries the highest flame, and further stems leave it low down, swing out and rise beside it to
 * different heights, the low ones furthest out. Each is one smooth plume of leaves that twists and tapers to a point, red inside and low down, orange
 * further up, and yellow at the tip.
 * @type {import("../shape.js").Artist}
 */
export function* poplar(plant) {
    const height = plant.whole(33, 37);
    plant.trunk(0, height - TIP, 1);
    drawFoot(plant);
    const stems = plant.whole(5, 6);
    const turn = plant.between(0, FULL_TURN);
    const colors = { first: plant.between(0, FULL_TURN), second: plant.between(0, FULL_TURN) };
    for (let i = 0; i < stems; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / stems;
        const top = round(height * (HEIGHTS[i] + plant.between(-0.04, 0.04)));
        // The low flames stand further out, so the fire is wide at the bottom and there is sky between its tongues.
        const far = i % 2 === 0 ? plant.between(5.6, 6.6) : plant.between(8.8, 10.0);
        yield* drawStem(plant, colors, angle, far, plant.whole(4, 5), top);
    }
    const bottom = plant.whole(12, 14);
    yield* drawLeaves(plant, colors, new Flame(turn, plant.between(-2.0, 2.0), 0, bottom, height, plant.between(2.8, 3.2)), bottom);
}

/** Roots close to the trunk on all sides, which make the slim stem wider at the bottom. @param {Plant} plant */
function drawFoot(plant) {
    for (const [x, z] of SIDES) {
        plant.root(x, z, plant.whole(3, 6));
        // The corner beside this side.
        if (plant.flip()) plant.root(x - z, z + x, plant.whole(0, 2));
        // Without the root next to the trunk, the next one would stand alone.
        if (plant.get(cell(x, 0, z)) !== PART.NONE && plant.below(3) > 0) plant.root(x * 2, z * 2, plant.whole(0, 1));
    }
}

/**
 * A stem that swings out and rises there, with its own flame. Without a clear way up it is left out.
 * @param {Plant} plant @param {Colors} colors @param {number} angle @param {number} far @param {number} start @param {number} top
 * @returns {Generator<void, void, void>}
 */
function* drawStem(plant, colors, angle, far, start, top) {
    /** @type {number | undefined} */
    let obstacle;
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const flame = new Flame(angle + plant.between(-0.05, 0.05) * i, plant.between(-0.5, 0.5), far, start, top, 1.9 + top * 0.03);
        const way = flame.stem();
        obstacle = way.find((c) => !plant.isFree(c));
        if (obstacle === undefined) {
            // Bark on every side, because the steps of a leaning stem would show the ends of its logs.
            for (const c of way) plant.branch(c, PART.WOOD);
            yield* drawLeaves(plant, colors, flame, start + plant.whole(4, 5));
            return;
        }
    }
    // Counts as lost, so the plant isn't taken for a whole one.
    if (obstacle !== undefined) plant.branch(obstacle, PART.WOOD);
}

/**
 * The leaves around a stem, from a slim foot over a wide belly to a thin tip.
 * @param {Plant} plant @param {Colors} colors @param {Flame} flame @param {number} bottom
 * @returns {Generator<void, void, void>}
 */
function* drawLeaves(plant, colors, flame, bottom) {
    const lick = plant.between(0, FULL_TURN);
    for (let y = bottom; y <= flame.top; y++) {
        const part = (y - bottom) / (flame.top - bottom);
        const wide = flame.wide * (part < 0.3 ? 0.45 + 0.55 * Math.sin(part / 0.3 * Math.PI / 2) : (1 - part) / 0.7);
        // The tip stands right on the stem, or it would end two blocks wide.
        const middleX = y > flame.top - TIP ? round(flame.x(y)) : flame.x(y);
        const middleZ = y > flame.top - TIP ? round(flame.z(y)) : flame.z(y);
        const slice = new Slice(middleX, middleZ, wide, lick + y * 0.22);
        for (let x = Math.floor(middleX - wide - 1); x <= middleX + wide + 1; x++) {
            for (let z = Math.floor(middleZ - wide - 1); z <= middleZ + wide + 1; z++) {
                // The tip is thin, but no stem may stick out of it.
                if (slice.covers(x, z) || y < flame.top - TIP + 2 && isBesideStem(plant, cell(x, y, z))) {
                    const edge = slice.out(x, z) * Math.max(0, slice.ridge(x, z));
                    plant.fill(cell(x, y, z), colorAt(colors, x, y, z, part, edge, plant.between(-0.08, 0.08)));
                }
            }
        }
        if (y % 4 === 0) yield;
    }
}

/** @param {Plant} plant @param {number} c */
const isBesideStem = (plant, c) => isWood(plant.get(c + EAST)) || isWood(plant.get(c + SOUTH)) || isWood(plant.get(c - EAST)) || isWood(plant.get(c - SOUTH));

/** @param {Colors} colors @param {number} x @param {number} y @param {number} z @param {number} part @param {number} edge @param {number} noise */
function colorAt(colors, x, y, z, part, edge, noise) {
    const waves = 0.07 * Math.sin(x * 0.8 + y * 0.35 + colors.first) + 0.07 * Math.sin(z * 0.8 - y * 0.3 + colors.second);
    const heat = part + 0.18 * edge + waves + noise;
    return heat < 0.42 ? PART.LEAVES : heat < 0.74 ? PART.LEAVES_2 : PART.LEAVES_3;
}

/** The line in the middle of a flame. It swings out from the trunk, comes back a bit and turns out again at the tip, while it winds around the trunk. */
class Flame {
    /** @param {number} angle @param {number} bend @param {number} far @param {number} start @param {number} top @param {number} wide */
    constructor(angle, bend, far, start, top, wide) {
        this.angle = angle;
        this.bend = bend;
        this.far = far;
        this.start = start;
        this.top = top;
        this.wide = wide;
    }

    /** From 0 at the bottom to nearly 1 where the tip begins, which goes straight up. @param {number} y */
    part(y) {
        return Math.min(y - this.start, this.top - TIP - 2 - this.start) / (this.top - this.start);
    }

    /** @param {number} y */
    out(y) {
        const away = Math.sin(Math.min(1, (y - this.start) / (this.far + 1)) * Math.PI / 2);
        const back = Math.sin(this.part(y) * FULL_TURN * 0.8);
        return this.far * away - 0.04 * (this.top - this.start) * back;
    }

    /** @param {number} y */
    x(y) {
        return Math.cos(this.angle + this.bend * this.part(y)) * this.out(y);
    }

    /** @param {number} y */
    z(y) {
        return Math.sin(this.angle + this.bend * this.part(y)) * this.out(y);
    }

    /** The blocks of the stem from the bottom up. Every block touches the next with a whole side. */
    stem() {
        let last = cell(0, this.start, 0);
        const way = [last];
        for (let y = this.start + 1; y <= this.top - TIP; y++) {
            const to = cell(round(this.x(y)), y, round(this.z(y)));
            last += UP;
            way.push(last);
            while (last !== to) {
                const x = Math.sign(xOf(to) - xOf(last));
                last += x !== 0 ? x * EAST : Math.sign(zOf(to) - zOf(last)) * SOUTH;
                way.push(last);
            }
        }
        return way;
    }
}

/** One layer of a flame. Its three ridges wind around the flame, because its turn grows with the height. */
class Slice {
    /** @param {number} middleX @param {number} middleZ @param {number} wide @param {number} turn */
    constructor(middleX, middleZ, wide, turn) {
        this.middleX = middleX;
        this.middleZ = middleZ;
        this.wide = wide;
        this.turn = turn;
    }

    /** @param {number} x @param {number} z */
    ridge(x, z) {
        return Math.cos(3 * Math.atan2(z - this.middleZ, x - this.middleX) + this.turn);
    }

    /** From 0 in the middle to 1 at the edge. @param {number} x @param {number} z */
    out(x, z) {
        return Math.hypot(x - this.middleX, z - this.middleZ) / (this.wide * (0.92 + 0.16 * this.ridge(x, z)) + 0.45);
    }

    /** Leaves out what would stick out of the edge alone, except close to the middle, where the thin tip is. @param {number} x @param {number} z */
    covers(x, z) {
        if (this.out(x, z) > 1) return false;
        if (Math.hypot(x - this.middleX, z - this.middleZ) < 1.3) return true;
        let beside = 0;
        for (const [sideX, sideZ] of SIDES) if (this.out(x + sideX, z + sideZ) <= 1 && ++beside > 1) return true;
        return false;
    }
}
