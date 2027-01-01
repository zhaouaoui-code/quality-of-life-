import { DEEPEST, EAST, HIGHEST, SOUTH, UP, xOf, yOf, zOf } from "./shape.js";

/** Nobody who gets this far from the middle of a plant is still inside its foot. */
export const FAR_ENOUGH = 8;
const DEEPEST_DROP = 3;
const AROUND = [EAST, -EAST, SOUTH, -SOUTH];

/** What is at a place already. @enum {number} */
export const WAY = {
    OPEN: 0,
    /** A block that nobody can walk through. */
    BLOCKED: 1,
    /** No way to walk on, such as a fence. */
    TOO_HIGH: 2,
};

/** Someone who has walked here, and how many blocks of the plant were in the way. @typedef {{at: number, cost: number, before: Step | undefined}} Step */

/** @param {number} c */
const farOut = (c) => Math.max(Math.abs(xOf(c)), Math.abs(zOf(c)));

/** Looks for a way out for those who stand so close to a plant that its foot would close around them. */
export class WayOut {
    /** @param {(c: number) => number} look what is at a place, as WAY flags @param {ReadonlySet<number>} planned the solid blocks that the plant will add */
    constructor(look, planned) {
        /** @type {Map<number, number>} */
        const seen = new Map();
        this.look = (/** @type {number} */ c) => {
            let way = seen.get(c);
            if (way === undefined) seen.set(c, way = look(c));
            return way;
        };
        this.planned = planned;
    }

    /**
     * The fewest planned blocks to leave out, so that someone can walk from here as far as they could without the plant.
     * @param {number} start @param {number} height @param {number} width
     */
    find(start, height, width) {
        // In a closed yard or on an island nobody gets far enough anyway, and climbing through the plant is no way out.
        const goal = farOut(this.search(start, height, width, FAR_ENOUGH, new Set()).at);
        const left = new Set(this.planned);
        /** @type {Set<number>} */
        const inTheWay = new Set();
        for (;;) {
            // Nobody can step onto a block that is left out itself, so the way is walked again until nothing is in the way.
            const end = this.search(start, height, width, goal, left);
            if (end.cost === 0) return inTheWay;
            for (let step = end; step.before; step = step.before) {
                for (const c of room(step.before.at, step.at, height, width)) if (left.delete(c)) inTheWay.add(c);
            }
        }
    }

    /**
     * The way with the fewest planned blocks on it that leads this far from the plant, or as far as possible.
     * @param {number} start @param {number} height @param {number} width @param {number} goal @param {ReadonlySet<number>} planned
     * @returns {Step}
     */
    search(start, height, width, goal, planned) {
        /** @type {Map<number, number>} */
        const best = new Map([[start, 0]]);
        /** Those to go on from, by their cost. @type {Step[][]} */
        const edge = [[{ at: start, cost: 0, before: undefined }]];
        let farthest = edge[0][0];
        for (let cost = 0; cost < edge.length; cost++) {
            const steps = edge[cost] ?? [];
            // Goes on growing meanwhile
            for (let i = 0; i < steps.length; i++) {
                const step = steps[i];
                if (step.cost > (best.get(step.at) ?? 0)) continue;
                if (farOut(step.at) > farOut(farthest.at)) farthest = step;
                if (farOut(farthest.at) >= goal) return farthest;
                for (const side of AROUND) {
                    for (let rise = 1; rise >= -DEEPEST_DROP; rise--) {
                        const next = step.at + side + rise * UP;
                        if (yOf(next) <= DEEPEST || yOf(next) > HIGHEST - 4 || !this.isGround(next - UP, start, width, planned)) continue;
                        const passed = room(step.at, next, height, width);
                        if (passed.some((c) => (this.look(c) & WAY.BLOCKED) !== 0)) continue;
                        const sum = step.cost + passed.reduce((n, c) => n + (planned.has(c) ? 1 : 0), 0);
                        if (sum >= (best.get(next) ?? Infinity)) continue;
                        best.set(next, sum);
                        (edge[sum] ??= []).push({ at: next, cost: sum, before: step });
                    }
                }
            }
        }
        return farthest;
    }

    /** Whether someone can stand on this. @param {number} below @param {number} start @param {number} width @param {ReadonlySet<number>} planned */
    isGround(below, start, width, planned) {
        let isGround = false;
        for (let x = 0; x < width; x++) {
            for (let z = 0; z < width; z++) {
                const c = below + x * EAST + z * SOUTH;
                const way = this.look(c);
                if ((way & WAY.TOO_HIGH) !== 0) return false;
                isGround ||= (way & WAY.BLOCKED) !== 0 || planned.has(c) && !isBeside(start, c, width);
            }
        }
        return isGround;
    }
}

/** Blocks this close only grow once someone has gone, so they are no step for them. @param {number} start @param {number} c @param {number} width */
function isBeside(start, c, width) {
    const x = xOf(c) - xOf(start);
    const z = zOf(c) - zOf(start);
    return x >= -1 && x <= width && z >= -1 && z <= width;
}

/** Everything that someone passes through on the way from one place to the next. @param {number} from @param {number} to @param {number} height @param {number} width */
function room(from, to, height, width) {
    const cells = [];
    const low = yOf(from);
    const high = yOf(to);
    for (let x = 0; x < width; x++) {
        for (let z = 0; z < width; z++) {
            const side = x * EAST + z * SOUTH;
            for (let up = 0; up < Math.max(low, high) + height - high; up++) cells.push(to + side + up * UP);
            for (let up = height; up < high + height - low; up++) cells.push(from + side + up * UP);
        }
    }
    return cells;
}
