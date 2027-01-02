/**
 * Draws one large plant into the room there is. Positions count from the lowest block of the trunk. The trunk needs all of its room, while branches end
 * where something is in their way, and leaves grow around it.
 *
 * A place is one number, so that a drawing of thousands of blocks stays quick on a phone: see cell(). To go one block on, add EAST, SOUTH or UP.
 */

/** What a large plant is made of. Which block that is depends on the kind of plant. */
export const PART = {
    NONE: 0,
    /** Logs or stems, along each axis. */
    LOG_X: 1, LOG_Y: 2, LOG_Z: 3,
    /** Bark on every side, for knots and roots. */
    WOOD: 4,
    /** The stems and the flowers of a chorus plant. */
    CHORUS: 5, FLOWER: 6,
    /** Leaves, or the wart blocks of a huge fungus. The second and third colour are for plants that have them. */
    LEAVES: 7, LEAVES_2: 8, LEAVES_3: 9,
    /** Shroomlight in a huge fungus. */
    LIGHT: 10,
    /** Vines that hang from leaves or cling to logs. */
    VINE: 11,
    /** Pale moss that hangs straight down from leaves or logs. */
    MOSS: 12,
    /** Young mangroves that hang from leaves. */
    PROPAGULE: 13,
    /** Roots that one can look through. Leaves don't hold on to them. */
    ROOT: 14,
    /** Moss that lies on a root. */
    CARPET: 15,
};
/** @param {number} part */
export const isWood = (part) => part >= PART.LOG_X && part <= PART.WOOD;
/** @param {number} part */
export const isLeaves = (part) => part >= PART.LEAVES && part <= PART.LEAVES_3;
/** What only hangs from the rest of the plant or lies on it, and holds nothing itself. @param {number} part */
export const isHanging = (part) => part >= PART.VINE && part !== PART.ROOT;
/** Trunks, branches, roots and stems, which never replace the blocks of anyone. @param {number} part */
export const isTrunk = (part) => part >= PART.LOG_X && part <= PART.FLOWER || part === PART.ROOT;

export const EAST = 1;
export const SOUTH = 64;
export const UP = 4096;
/** Everything that a plant can think of is this far from its base at most, in x and z. */
const WIDE = 32;
export const DEEPEST = -16;
export const HIGHEST = 47;
/** How many places there are. */
export const PLACES = UP * (HIGHEST - DEEPEST + 1);
/** @param {number} x @param {number} y @param {number} z */
export const cell = (x, y, z) => (y - DEEPEST) * UP + (z + WIDE) * SOUTH + x + WIDE;
/** @param {number} c */
export const xOf = (c) => (c & 63) - WIDE;
/** @param {number} c */
export const yOf = (c) => (c >> 12) + DEEPEST;
/** @param {number} c */
export const zOf = (c) => ((c >> 6) & 63) - WIDE;
/** The six places beside a place, as what to add. */
export const SIDES = [EAST, -EAST, UP, -UP, SOUTH, -SOUTH];

/** Leaves further than this from a log would decay. */
export const LEAF_REACH = 6;
/** A plant that loses more of its branches than this looks wrong. */
const MOST_LOST = 0.45;
/** Ends a drawing whose trunk has no room. */
const NO_ROOM = new Error("no room for the trunk");
export const FULL_TURN = Math.PI * 2;
export const round = Math.round;

/** @typedef {{next: () => number}} Random next: a number from 0 to less than 1 */
/** @typedef {(plant: Plant) => Generator<void, void, void>} Artist draws a plant, and takes a break now and then so that the game goes on meanwhile */

/** The one and only sheet of paper, because making a new one for each drawing takes long. */
const paper = new Uint8Array(PLACES);
/** And how many blocks each leaf on it is from the nearest log, or 0. */
const distances = new Uint8Array(PLACES);
/** Where there is a number in it. @type {number[]} */
let measured = [];

export class Plant {
    /**
     * Only one plant can be drawn at a time.
     * @param {Uint8Array} taken for each place whether the plant may not grow there
     * @param {(c: number) => boolean} isFirm whether a root can stand on what is at a place
     * @param {Random} [random]
     */
    constructor(taken, isFirm, random = { next: Math.random }) {
        this.taken = taken;
        this.isFirm = isFirm;
        this.random = random;
        this.parts = paper.fill(0);
        /** Every place that got a part, in this order. Some of them may be empty again. @type {number[]} */
        this.cells = [];
        this.branches = 0;
        this.lost = 0;
    }

    /** Starts again with an empty sheet. */
    clear() {
        this.parts.fill(0);
        this.cells = [];
        this.branches = 0;
        this.lost = 0;
    }

    /** A whole number from low to high, both included. @param {number} low @param {number} high */
    whole(low, high) {
        return low + Math.floor(this.random.next() * (high - low + 1));
    }

    /** @param {number} low @param {number} high */
    between(low, high) {
        return low + this.random.next() * (high - low);
    }

    /** A whole number below this one. @param {number} limit */
    below(limit) {
        return Math.floor(this.random.next() * limit);
    }

    /** Heads or tails. */
    flip() {
        return this.random.next() < 0.5;
    }

    /** @param {number} c */
    isFree(c) {
        return this.taken[c] === 0;
    }

    /** @param {number} c */
    get(c) {
        return this.parts[c];
    }

    /** @param {number} c @param {number} part */
    put(c, part) {
        if (this.parts[c] === PART.NONE) this.cells.push(c);
        this.parts[c] = part;
    }

    /** A part the plant can't do without. If its place is taken, the whole plant doesn't fit. @param {number} c @param {number} part */
    need(c, part) {
        if (this.taken[c] !== 0) throw NO_ROOM;
        this.put(c, part);
    }

    /** An upright trunk, some blocks wide towards positive x and z. @param {number} from @param {number} to @param {number} width */
    trunk(from, to, width) {
        for (let y = from; y <= to; y++) for (let x = 0; x < width; x++) for (let z = 0; z < width; z++) this.need(cell(x, y, z), PART.LOG_Y);
    }

    /** Part of a branch. Returns false if its place is taken. @param {number} c @param {number} part */
    branch(c, part) {
        if (isTrunk(this.parts[c])) return true;
        this.branches++;
        if (this.taken[c] !== 0) {
            this.lost++;
            return false;
        }
        this.put(c, part);
        return true;
    }

    /** Counts blocks of branches that had no room, because a plant that loses too many of them doesn't grow at all. @param {number} blocks */
    lose(blocks) {
        this.branches += blocks;
        this.lost += blocks;
    }

    /** A straight branch of logs that ends where something is in its way. Returns its last block, which is the first if there was no room at all. @param {number} from @param {number} to */
    straight(from, to) {
        const x = xOf(to) - xOf(from);
        const y = yOf(to) - yOf(from);
        const z = zOf(to) - zOf(from);
        const steps = Math.max(Math.abs(x), Math.abs(y), Math.abs(z));
        const part = Math.abs(y) >= Math.max(Math.abs(x), Math.abs(z)) ? PART.LOG_Y : Math.abs(x) >= Math.abs(z) ? PART.LOG_X : PART.LOG_Z;
        let last = from;
        for (let i = 1; i <= steps; i++) {
            const next = from + round(x * i / steps) * EAST + round(y * i / steps) * UP + round(z * i / steps) * SOUTH;
            if (!this.branch(next, part)) {
                // What would have come after it is lost too.
                this.lose(steps - i);
                return last;
            }
            last = next;
        }
        return last;
    }

    /**
     * A thick root beside the trunk. It starts some blocks up and goes down to the ground, up to four blocks deeper than the trunk, so it also stands well
     * on a slope. Without ground in reach there is no root.
     * @param {number} x @param {number} z @param {number} height
     */
    root(x, z, height) {
        let bottom = height;
        while (bottom > -5 && this.taken[cell(x, bottom, z)] === 0) bottom--;
        if (bottom === -5) return;
        for (let y = bottom + 1; y <= height; y++) {
            const c = cell(x, y, z);
            if (this.parts[c] === PART.NONE) this.put(c, y === height ? PART.WOOD : PART.LOG_Y);
        }
    }

    /** Leaves, light or vines, wherever there is room and nothing else of the plant. @param {number} c @param {number} part */
    fill(c, part) {
        if (this.parts[c] === PART.NONE && this.taken[c] === 0) {
            this.cells.push(c);
            this.parts[c] = part;
        }
    }

    /** A cloud of leaves with an uneven edge. edge from 0 to 1 is how much of the edge is missing. @param {number} middle @param {number} wide @param {number} up @param {number} down @param {number} edge */
    cloud(middle, wide, up, down, edge) {
        const reach = Math.ceil(wide);
        const most = (wide + 0.35) * (wide + 0.35);
        for (let y = -Math.ceil(down); y <= Math.ceil(up); y++) {
            const height = y >= 0 ? y / (up + 0.35) : y / (down + 0.35);
            for (let x = -reach; x <= reach; x++) {
                for (let z = -reach; z <= reach; z++) {
                    const distance = (x * x + z * z) / most + height * height;
                    if (distance <= 1 && (distance < 0.72 || this.random.next() >= edge)) this.fill(middle + x + y * UP + z * SOUTH, PART.LEAVES);
                }
            }
        }
    }

    /** The way of a straight branch, without the block it starts from. Every block touches the next with a whole side. @param {number} from @param {number} to */
    path(from, to) {
        const x = xOf(to) - xOf(from);
        const y = yOf(to) - yOf(from);
        const z = zOf(to) - zOf(from);
        const steps = Math.max(Math.abs(x), Math.abs(y), Math.abs(z));
        /** @type {number[]} */
        const path = [];
        let last = from;
        for (let i = 1; i <= steps; i++) {
            const part = i / steps;
            const nextX = round(x * part) * EAST;
            const nextY = round(y * part) * UP;
            const nextZ = round(z * part) * SOUTH;
            // First along x, then along z, then up or down
            const alongX = last - (last & 63) + ((from + nextX) & 63);
            const alongZ = alongX - (alongX & 4032) + ((from + nextZ) & 4032);
            for (const c of [alongX, alongZ, from + nextX + nextY + nextZ]) {
                if (c !== last) {
                    path.push(c);
                    last = c;
                }
            }
        }
        return path;
    }

    /** A straight branch with bark on every side, because crooked logs would show their cut ends at every step. Returns where it ended. @param {number} from @param {number} to */
    bark(from, to) {
        let end = from;
        let obstacle = -1;
        for (const c of this.path(from, to)) {
            // All that would have come after an obstacle is lost too, so the plant has to hear of each block.
            const next = obstacle < 0 ? c : obstacle;
            if (this.branch(next, PART.WOOD)) end = next;
            else obstacle = next;
        }
        return end;
    }

    /** @param {number[]} way */
    isClear(way) {
        return way.every((c) => this.taken[c] === 0);
    }

    /** Whether every branch had all the room it wanted. */
    isWhole() {
        return this.lost === 0;
    }

    /** All that the plant has now. */
    all() {
        return this.cells.filter((c) => this.parts[c] !== PART.NONE);
    }

    /**
     * Lets somebody draw this plant. Gives back whether it fits, at once if the trunk does not.
     * @param {Artist} artist @param {boolean} leavesNeedLogs
     * @returns {Generator<void, boolean, void>}
     */
    *draw(artist, leavesNeedLogs) {
        try {
            yield* artist(this);
        } catch (error) {
            if (error === NO_ROOM) return false;
            throw error;
        }
        yield;
        return this.finish(leavesNeedLogs);
    }

    /** Takes out leaves that would decay, and all that hangs or lies where nothing holds it. @param {boolean} leavesNeedLogs */
    finish(leavesNeedLogs) {
        if (this.branches > 0 && this.lost > MOST_LOST * this.branches) return false;
        const { parts } = this;
        if (leavesNeedLogs) {
            const { distances } = this.leafDistances();
            for (const c of this.cells) if (isLeaves(parts[c]) && distances[c] === 0) parts[c] = PART.NONE;
        }
        // From the top down, because they hang from each other.
        for (const c of this.fromTheTop(isHanging)) if (!this.isHeld(c)) parts[c] = PART.NONE;
        this.cells = this.all();
        return true;
    }

    /** Whether something that hangs or lies on the plant has what it needs. @param {number} c */
    isHeld(c) {
        const { parts } = this;
        const part = parts[c];
        const above = parts[c + UP];
        const holds = (/** @type {number} */ near) => near !== PART.NONE && !isHanging(near);
        if (part === PART.CARPET) return holds(parts[c - UP]);
        if (part === PART.PROPAGULE) return isLeaves(above);
        return holds(above) || above === part || part === PART.VINE && [EAST, -EAST, SOUTH, -SOUTH].some((side) => holds(parts[c + side]));
    }

    /** @param {(part: number) => boolean} which */
    fromTheTop(which) {
        return this.cells.filter((c) => which(this.parts[c])).sort((one, other) => yOf(other) - yOf(one));
    }

    /** How many blocks each leaf is from the nearest log, as leaves count it, and the leaves themselves, the nearest first. Those out of reach have 0 and are left out. The distances are only right until somebody asks again. */
    leafDistances() {
        const { parts } = this;
        for (const c of measured) distances[c] = 0;
        const edge = this.cells.filter((c) => isWood(parts[c]));
        const logs = edge.length;
        for (let i = 0; i < edge.length; i++) {
            const distance = i < logs ? 1 : distances[edge[i]] + 1;
            if (distance > LEAF_REACH) break;
            for (const side of SIDES) {
                const near = edge[i] + side;
                if (isLeaves(parts[near]) && distances[near] === 0) {
                    distances[near] = distance;
                    edge.push(near);
                }
            }
        }
        measured = edge.slice(logs);
        return { distances, leaves: measured };
    }
}

/** A place beside another one, in a direction. @param {number} from @param {number} angle @param {number} distance @param {number} rise */
export const towards = (from, angle, distance, rise) => from + round(Math.cos(angle) * distance) + round(Math.sin(angle) * distance) * SOUTH + rise * UP;
/** How long the way of a straight branch is. @param {number} from @param {number} to */
export const distance = (from, to) => Math.max(Math.abs(xOf(to) - xOf(from)), Math.abs(yOf(to) - yOf(from)), Math.abs(zOf(to) - zOf(from)));
/** @param {number} value @param {number} low @param {number} high */
export const clamp = (value, low, high) => Math.min(high, Math.max(low, value));
/** How far apart two directions are, from 0 to half of a turn. @param {number} angle @param {number} turn */
export const apart = (angle, turn) => Math.abs(angle - turn * round(angle / turn));
