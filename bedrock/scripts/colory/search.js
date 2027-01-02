// Looks for a big cave in a piece of land, and for a place in its wall where a Colory fits.
import { HIGH, nameOf, REACH } from "./dome.js";

/** @typedef {import("./dome.js").Place} Place */
/** @typedef {import("./dome.js").Shape} Shape */
/** @typedef {{x: number, y: number, z: number}} Vector3 */
/**
 * Where a dome fits. turn: which way it looks, see WAYS. at: the middle of its floor, in the land. Everything else is as in the plan of the dome.
 * feet: where somebody stands well who wants to see it. seen: blocks of its wall that one sees from there. beside: everything in the cave that is right beside its wall, on any side.
 * fill: what has to be filled below it, so that it stands on the ground.
 * @typedef {{turn: number, at: Place, feet: Place, seen: Place[], beside: Place[], fill: Place[]}} Spot
 */

/** What lies somewhere. Soft is what hangs or grows on the rock, a dome may take its place. Strange is everything that nature doesn't make, and things that should stay whole. */
export const AIR = 0, ROCK = 1, SOFT = 2, WATER = 3, LAVA = 4, STRANGE = 5,
    /** Good rock that nobody should lose. */
    KEEP = 6;

export class Land {
    /** @param {Vector3} from @param {Vector3} size */
    constructor(from, size) {
        this.from = from;
        this.wide = size.x;
        this.high = size.y;
        this.deep = size.z;
        /** Blocks that are above each other are beside each other here. */
        this.cells = new Uint8Array(size.x * size.y * size.z).fill(ROCK);
    }

    /** @param {number} x @param {number} y @param {number} z */
    at(x, y, z) {
        return (x * this.deep + z) * this.high + y;
    }

    /** What is there. Nobody knows what is outside. @param {Place} place */
    kind([x, y, z]) {
        return x >= 0 && y >= 0 && z >= 0 && x < this.wide && y < this.high && z < this.deep ? this.cells[this.at(x, y, z)] : STRANGE;
    }
}

/** @param {number} kind */
const isSolid = (kind) => kind === ROCK || kind === KEEP;
/** @param {number} kind */
const isOpen = (kind) => kind === AIR || kind === SOFT;

/** What is added to a place for each step to the side (x) and towards the cave (z), for each of the four ways that a dome can look: south, west, north, east. */
const WAYS = [{ x: [1, 0], z: [0, 1] }, { x: [0, 1], z: [-1, 0] }, { x: [-1, 0], z: [0, -1] }, { x: [0, -1], z: [1, 0] }];
/** From a place in the plan of a dome to the same one in the land. @param {number} turn @param {Place} at @returns {(place: Place) => Place} */
export function turned(turn, [ax, ay, az]) {
    const { x: [xx, xz], z: [zx, zz] } = WAYS[turn];
    return ([x, y, z]) => [ax + x * xx + z * zx, ay + y, az + x * xz + z * zz];
}

/** How low and how high the floor can be, from the lowest and the highest block of the land. */
const LOWEST = 8, HIGHEST = 14;
/** So far apart are the places that are looked at first. */
const STEP = 2;
/** How far the middle of a dome is from the place in front of it where its floor and that of the cave should be level. */
const AHEAD = 8;
/** How much of each of these boxes around a dome has to be open, or rock: the cave in front, up to 14 blocks away from its wall, the space into which the front half goes, what one looks through at it, so that no pillar hides it, what is behind it, and the wall of the cave on both sides. */
const ROOM = { from: [-7, 1, 6], to: [7, 7, 19], share: 0.88 }, FRONT = { from: [-4, 1, 1], to: [4, 4, 5], share: 0.72 }, VIEW = { from: [-4, 1, 7], to: [4, 4, 12], share: 0.97 }, BACK = { from: [-5, 0, -6], to: [5, 5, -1], share: 0.8 }, WALL = { from: [-9, 1, -4], to: [9, 5, 0], share: 0.6 };
/** How much of the floor in front is level, up to so far from the middle, and on how many blocks of it one can walk up to the dome. */
const LEVEL = 0.7, LEVEL_TO = 14, WALK = 70;
/** Nothing strange and no water or lava is so near to it, and none that could flow there: so far to each side, and so high above its floor. */
const CLEAR = REACH + 3, FLOW = 14, FALL = 22;
/** From here to there none could flow there, as two corners of a box in the plan of a dome. @type {[Place, Place]} */
export const DRY = [[-FLOW, 0, -FLOW], [FLOW, FALL, FLOW + REACH]];
/** How deep a hole below it may be, and how many blocks it may take to fill them all. */
const DEEPEST = 3, MOST_FILL = 30;
/** So much rock is above the cave, in blocks, and that in so much of it. */
const ROOF = 4, COVERED = 0.9;
/** One stands so far from the middle to look at it, and sees at least so many blocks of it. */
const NEAREST = 10.5, FARTHEST = 13.5, LEAST_SEEN = 16;
const EYES = 1.62;
/** How many of the best places are tried. */
const TRIES = 80;

/** A piece of land as seen from a dome that stands there. */
class View {
    /** @param {Land} land @param {number} turn @param {Place} at */
    constructor(land, turn, at) {
        const { x: [xx, xz], z: [zx, zz] } = WAYS[turn];
        this.land = land;
        this.cells = land.cells;
        this.turn = turn;
        this.middle = at;
        this.start = land.at(...at);
        this.aside = land.at(xx, 0, xz);
        this.ahead = land.at(zx, 0, zz);
        this.toLand = turned(turn, at);
        // How far the land goes to each side
        const [ax, , az] = at, ends = [land.wide - 1 - ax, ax, land.deep - 1 - az, az];
        /** @param {number} x @param {number} z */
        const far = (x, z) => (x ? ends[x > 0 ? 0 : 1] : ends[z > 0 ? 2 : 3]);
        this.right = far(xx, xz);
        this.left = -far(-xx, -xz);
        this.front = far(zx, zz);
        this.back = -far(-zx, -zz);
        this.down = -at[1];
        this.up = land.high - 1 - at[1];
    }

    /** It has to be in the land. @param {number} x @param {number} y @param {number} z */
    index(x, y, z) {
        return this.start + x * this.aside + z * this.ahead + y;
    }

    /** What is at a place, seen from the dome. @param {number} x @param {number} y @param {number} z */
    kind(x, y, z) {
        return x >= this.left && x <= this.right && z >= this.back && z <= this.front && y >= this.down && y <= this.up ? this.cells[this.index(x, y, z)] : STRANGE;
    }

    /** How much of a box is of one sort. @param {{from: number[], to: number[]}} box @param {(kind: number) => boolean} isRight */
    share({ from: [x0, y0, z0], to: [x1, y1, z1] }, isRight) {
        let right = 0;
        for (let x = x0; x <= x1; x++) for (let z = z0; z <= z1; z++) for (let y = y0; y <= y1; y++) if (isRight(this.kind(x, y, z))) right++;
        return right / ((x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1));
    }

    /** Whether something is in a box, as far as the land goes. @param {number[]} from @param {number[]} to @param {(kind: number) => boolean} isIt */
    has([x0, y0, z0], [x1, y1, z1], isIt) {
        const low = Math.max(y0, this.down), high = Math.min(y1, this.up);
        for (let x = Math.max(x0, this.left); x <= Math.min(x1, this.right); x++) {
            for (let z = Math.max(z0, this.back); z <= Math.min(z1, this.front); z++) {
                const column = this.index(x, 0, z);
                for (let y = low; y <= high; y++) if (isIt(this.cells[column + y])) return true;
            }
        }
        return false;
    }

    /** The height of the floor at a place, if it is nearly as high as this. @param {number} x @param {number} z @param {number} y */
    floor(x, z, y) {
        for (const up of [0, 1, -1, 2, -2]) if (isSolid(this.kind(x, y + up - 1, z)) && isOpen(this.kind(x, y + up, z)) && isOpen(this.kind(x, y + up + 1, z))) return y + up;
        return undefined;
    }

    /** How good the cave and its wall are for a dome, or 0 if they aren't. */
    score() {
        if (this.left > -CLEAR || this.right < CLEAR || this.back > -CLEAR || this.front < ROOM.to[2] + 1) return 0;
        const room = this.share(ROOM, isOpen);
        if (room < ROOM.share || this.share(VIEW, (kind) => kind === AIR) < VIEW.share) return 0;
        const front = this.share(FRONT, isOpen), back = front < FRONT.share ? 0 : this.share(BACK, isSolid), wall = back < BACK.share ? 0 : this.share(WALL, isSolid);
        if (wall < WALL.share) return 0;
        let level = 0;
        for (let x = -5; x <= 5; x++) {
            for (let z = 5; z <= LEVEL_TO; z++) {
                const floor = this.floor(x, z, 0);
                if (floor !== undefined && Math.abs(floor) <= (z < 9 ? 1 : 2)) level++;
            }
        }
        level /= 11 * (LEVEL_TO - 4);
        return level < LEVEL ? 0 : 2 * room + front + back + wall + level;
    }

    /** All places from where one can walk up to the dome. */
    ways() {
        /** @type {Map<string, Place>} */
        const found = new Map(), /** @type {Place[]} */ waiting = [];
        /** @param {number} x @param {number} z @param {number} from */
        const go = (x, z, from) => {
            const name = `${x} ${z}`, y = found.has(name) ? undefined : this.floor(x, z, from);
            if (y === undefined || Math.abs(y - from) > 1) return;
            found.set(name, [x, y, z]);
            waiting.push([x, y, z]);
        };
        for (let x = -2; x <= 2 && !waiting.length; x++) go(x, REACH + 1, 0);
        for (const [x, y, z] of waiting) for (const [a, c] of [[x + 1, z], [x - 1, z], [x, z + 1], [x, z - 1]]) if (Math.abs(a) <= 12 && c > 4 && c <= 20) go(a, c, y);
        return [...found.values()];
    }
}

/** A few blocks here and there. Nearly everywhere the first of them already say no. @param {View} view */
function isLikely(view) {
    let closed = 0;
    for (let z = 7; z <= 13; z += 3) for (let x = -5; x <= 5; x += 5) for (let y = 2; y <= 7; y += 2) if (!isOpen(view.kind(x, y, z)) && ++closed > 8) return false;
    for (let z = -5; z < 0; z += 2) for (let x = -4; x <= 4; x += 4) for (let y = 0; y <= 4; y += 2) if (!isSolid(view.kind(x, y, z)) && ++closed > 12) return false;
    return true;
}

/** Which blocks of the front somebody sees who stands there. @param {View} view @param {Place} feet @param {Place[]} front @param {Set<number>} wall where the dome is */
function seenFrom(view, [x, y, z], front, wall) {
    // Goes from block to block up to the middle of the target. Whole numbers are the edges of blocks here
    const eyes = [x + 0.5, y + EYES, z + 0.5];
    return front.filter((target) => {
        const way = target.map((n, axis) => n + 0.5 - eyes[axis]), at = [x, Math.floor(eyes[1]), z], steps = way.map(Math.sign);
        /** How much of the way it is to the next block on each axis. */
        const next = way.map((far, axis) => (far ? ((far > 0 ? at[axis] + 1 : at[axis]) - eyes[axis]) / far : Infinity)), each = way.map((far) => (far ? 1 / Math.abs(far) : Infinity));
        /** @param {number[]} spot */
        const isFree = ([x, y, z]) => {
            const spot = view.index(x, y, z);
            return !wall.has(spot) && view.cells[spot] === AIR;
        };
        for (;;) {
            const soon = Math.min(...next), axes = [0, 1, 2].filter((axis) => next[axis] - soon < 1e-9);
            // Right through an edge. Then nothing may be on either side of it
            if (axes.length > 1 && !axes.every((axis) => isFree(at.map((n, i) => (i === axis ? n + steps[i] : n))))) return false;
            for (const axis of axes) {
                at[axis] += steps[axis];
                next[axis] += each[axis];
            }
            if (at.every((n, i) => n === target[i])) return true;
            if (!isFree(at)) return false;
        }
    });
}

const SIDES = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];
/** Everything open that is right beside the wall of a dome, but not in it. @param {View} view @param {import("./dome.js").Shape} shape @returns {Place[]} */
function besideOf(view, { hollow, wall }) {
    const known = new Set([...hollow, ...wall].map(nameOf)), /** @type {Place[]} */ found = [];
    for (const [x, y, z] of wall) {
        for (const [a, b, c] of SIDES) {
            const next = /** @type {Place} */ ([x + a, y + b, z + c]);
            if (known.has(nameOf(next)) || !isOpen(view.kind(...next))) continue;
            known.add(nameOf(next));
            found.push(next);
        }
    }
    return found;
}

/** Whether a dome fits exactly there, and how. @param {View} view @param {import("./dome.js").Shape} shape @returns {Spot | undefined} */
function fit(view, shape) {
    const { hollow, wall, ground } = shape;
    /** @param {number} kind */
    const isWet = (kind) => kind === WATER || kind === LAVA;
    if (view.has([-CLEAR, -4, -CLEAR], [CLEAR, HIGH + 4, ROOM.to[2]], (kind) => kind === STRANGE || isWet(kind)) || view.has(...DRY, isWet)) return undefined;
    for (const list of [hollow, wall, ground]) for (const place of list) if (view.kind(...place) === KEEP) return undefined;
    /** @type {Place[]} */
    const fill = [];
    for (const [x, , z] of ground) {
        let y = -1;
        for (; !isSolid(view.kind(x, y, z)); y--) {
            if (y < -DEEPEST) return undefined;
            fill.push([x, y, z]);
        }
        // Its floor is never the ceiling of a cave below
        if (y === -1 && !isSolid(view.kind(x, -2, z))) fill.push([x, -2, z]);
    }
    if (fill.length > MOST_FILL) return undefined;
    let covered = 0, columns = 0;
    for (let x = ROOM.from[0]; x <= ROOM.to[0]; x += 2) {
        for (let z = 0; z <= ROOM.to[2]; z += 2) {
            let rock = 0;
            for (let y = HIGH; y <= view.up && rock < ROOF; y++) if (isSolid(view.cells[view.index(x, y, z)])) rock++;
            columns++;
            if (rock === ROOF) covered++;
        }
    }
    if (covered < COVERED * columns) return undefined;
    const ways = view.ways();
    if (ways.length < WALK) return undefined;
    const blocks = new Set(wall.map((place) => view.index(...place))), front = wall.filter(([, , z]) => z > 0);
    /** @param {Place} place */
    const isGood = ([x, y, z]) => {
        const far = Math.hypot(x, z);
        return far >= NEAREST && far <= FARTHEST && Math.abs(x) <= 5 && view.share({ from: [x - 1, y + 1, z - 1], to: [x + 1, y + 2, z + 1] }, isOpen) === 1 && view.kind(x, y, z) === AIR;
    };
    /** @param {Place} place */
    const worse = ([x, , z]) => Math.abs(x) + Math.abs(z - 12);
    for (const feet of ways.filter(isGood).sort((a, b) => worse(a) - worse(b)).slice(0, 12)) {
        const seen = seenFrom(view, feet, front, blocks);
        if (seen.length >= LEAST_SEEN) return { turn: view.turn, at: view.middle, feet, seen, beside: besideOf(view, shape), fill };
    }
    return undefined;
}

/** The best place for a dome, or nothing if there is no good one. @param {Land} land @param {import("./dome.js").Shape} shape @param {(at: Place) => boolean} isAllowed @returns {Generator<void, Spot | undefined, void>} */
export function* findSpot(land, shape, isAllowed) {
    /** @type {{view: View, score: number}[]} */
    const good = [];
    for (let x = 0; x < land.wide; x += STEP) {
        for (let z = 0; z < land.deep; z += STEP) {
            const column = land.at(x, 0, z);
            for (let y = LOWEST; y < land.high - HIGHEST; y++) {
                if (!isOpen(land.cells[column + y]) || !isSolid(land.cells[column + y - 1]) || !isOpen(land.cells[column + y + 1])) continue;
                for (let turn = 0; turn < WAYS.length; turn++) {
                    const at = turned(turn, [x, y, z])([0, 0, -AHEAD]);
                    if (at[0] < CLEAR || at[2] < CLEAR || at[0] >= land.wide - CLEAR || at[2] >= land.deep - CLEAR) continue;
                    const view = new View(land, turn, at), score = isLikely(view) ? view.score() : 0;
                    if (score) good.push({ view, score });
                }
            }
        }
        yield;
    }
    good.sort((a, b) => b.score - a.score);
    for (const { view } of good.slice(0, TRIES)) {
        const spot = isAllowed(view.middle) ? fit(view, shape) : undefined;
        if (spot) return spot;
        yield;
    }
    return undefined;
}
