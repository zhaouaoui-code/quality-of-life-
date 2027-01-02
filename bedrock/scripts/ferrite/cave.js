// Makes a cave of ferrite out of its plan: which block comes where. Nothing in the world is touched here.
import { Dice, makeNoise, mix, noiseAt } from "./dice.js";
import { AIR, BUILT, CAVE, COBBLE, DECOR, FERRITE, GRASS, IRON, IS_OPEN, IS_SOLID, LAVA, LEAVES, LOG, MOSS, MOSSY, ORE, PETALS, PLANT, POOL, ROCK, SOIL, STRANGE, THERMITE, VINE, WATER } from "./land.js";
import { pickOre } from "./ores.js";
import { APART } from "./places.js";
import { COVER, SIZES } from "./plan.js";

/** @typedef {import("./land.js").Land} Land */
/** @typedef {import("./plan.js").Plan} Plan */
/** @typedef {import("./plan.js").Ball} Ball */
/** @typedef {import("./plan.js").Spot} Spot */

/** The thickness of the ferrite is worked out for every so many blocks, and is soft in between. */
const MESH = 4;
/** How thick it is at most. */
const THICKEST = 10;
/** Pieces of rock with fewer blocks than this that hang in the air are taken away. */
const PIECE = 300;
/** How far lava could run, from where it is now. */
const LAVA_REACH = 7;
/** How many blocks a patch of cobblestone has, with the ore in it. @type {[number, number]} */
const PATCH = [12, 30];
/** How far it goes through a normal cave when it looks for the way out of it. */
const ASTRAY = 18;
const SIDES = [[1, 0], [-1, 0], [0, 1], [0, -1]];

/** @type {Map<number, [x: number, y: number, z: number][]>} */
const nearest = new Map();
/** The way to all blocks that are so near on each axis, the nearest first. Up and down counts a little more. @param {number} far */
function around(far) {
    const known = nearest.get(far);
    if (known) return known;
    const steps = Array.from({ length: 2 * far + 1 }, (_, i) => i - far), all = steps.flatMap((a) => steps.flatMap((c) => steps.map((b) => /** @type {[number, number, number]} */ ([a, b, c]))));
    const sorted = all.map((way) => ({ way, away: Math.hypot(way[0], 1.3 * way[1], way[2]) })).sort((a, b) => a.away - b.away).map(({ way }) => way);
    nearest.set(far, sorted);
    return sorted;
}

class Digger {
    /** @param {Land} land @param {Plan} plan @param {Dice} dice @param {number} number something that is different for every cave @param {boolean} hasEmeralds @param {Int16Array} cover the lowest ground around every column @param {Int16Array} near the same for what is right beside it */
    constructor(land, plan, dice, number, hasEmeralds, cover, near) {
        this.land = land;
        this.plan = plan;
        this.dice = dice;
        this.number = number;
        this.hasEmeralds = hasEmeralds;
        this.cover = cover;
        this.near = near;
        // Softer and rougher noise. It takes a while to make, so it comes later.
        this.broad = this.coarse = this.fine = new Float32Array(0);
        /** Blocks that were dug out. @type {number[]} */
        this.dug = [];
        // How far the walls stand back at each height, so that there are ledges
        this.ledges = Float32Array.from({ length: land.high }, () => 0);
        for (let y = 0; y < land.high;) {
            const back = dice.between(-0.7, 0.9);
            for (let n = dice.whole(1, 3); n > 0 && y < land.high; n--) this.ledges[y++] = back;
        }
        /** @type {Set<number>} */
        this.path = new Set();
    }

    /** @param {number} i */
    dig(i) {
        if (this.land.changes[i] === CAVE) return;
        this.land.changes[i] = CAVE;
        this.dug.push(i);
    }

    /** @param {Ball} ball @param {import("./plan.js").Room["pillars"]} pillars */
    hollow({ x, y, z, wide, deep, high, low, isWayIn }, pillars) {
        const { land, coarse, broad, fine, ledges } = this, { cells, ground } = land;
        const least = Math.min(wide, deep, high), rough = 0.55 + 0.13 * least;
        const far = rough + 1.2, uneven = Math.min(2.2, 0.55 + 0.25 * least);
        for (let a = Math.max(1, Math.floor(x - wide - far)); a <= Math.min(land.wide - 2, x + wide + far); a++) {
            for (let c = Math.max(1, Math.floor(z - deep - far)); c <= Math.min(land.deep - 2, z + deep + far); c++) {
                const column = a * land.deep + c, flat = ((a - x) / wide) ** 2 + ((c - z) / deep) ** 2;
                if (flat > 2.6) continue;
                // The floor goes up and down with wide waves, and not with every block
                const floor = y - low + uneven * broad[noiseAt(a, 0, c)] + 0.6 * uneven * coarse[noiseAt(a, 9, c)];
                const top = Math.min(land.high - 2, isWayIn ? ground[column] + 1 : this.cover[column] - COVER, y + high + far);
                for (let b = Math.max(2, Math.ceil(floor)); b <= top; b++) {
                    const up = b > y ? (b - y) / high : 0;
                    const away = (Math.sqrt(flat + up * up) - 1) * least, at = noiseAt(a, b, c);
                    if (away + rough * (0.75 * broad[at] + 0.6 * coarse[at] + 0.3 * fine[at]) + 0.55 * ledges[b] > 0) continue;
                    const i = column * land.high + b, kind = cells[i];
                    if (land.taboo[i] || (kind !== ROCK && (!isWayIn || kind !== SOIL)) || isWayIn && land.isRoot(i)) continue;
                    if (pillars.some((pillar) => Math.hypot(a - pillar.x - 0.9 * broad[noiseAt(b, 5, 1)], c - pillar.z - 0.9 * broad[noiseAt(b, 15, 7)]) < pillar.thick * (0.8 + 0.9 * (Math.abs(b - y) / high) ** 2))) continue;
                    this.dig(i);
                }
            }
        }
    }

    /** Turns the rock around it into ferrite. */
    * surround() {
        const { land, near, plan, coarse, broad, fine } = this, { cells, changes, ground, steps, taboo } = land;
        const wide = Math.ceil(land.wide / MESH) + 1, high = Math.ceil(land.high / MESH) + 1, deep = Math.ceil(land.deep / MESH) + 1;
        const mesh = new Float32Array(wide * high * deep).fill(99);
        for (const [number, ball] of plan.balls.entries()) {
            const least = Math.min(ball.wide, ball.deep, ball.high), far = THICKEST + MESH;
            const lowest = Math.max(0, Math.floor((ball.y - ball.low - far) / MESH)), highest = Math.min(high - 1, Math.floor((ball.y + ball.high + far) / MESH));
            for (let a = Math.max(0, Math.floor((ball.x - ball.wide - far) / MESH)); a <= Math.min(wide - 1, (ball.x + ball.wide + far) / MESH); a++) {
                for (let c = Math.max(0, Math.floor((ball.z - ball.deep - far) / MESH)); c <= Math.min(deep - 1, (ball.z + ball.deep + far) / MESH); c++) {
                    const x = a * MESH - ball.x, z = c * MESH - ball.z, flat = x * x + z * z, wider = (x / ball.wide) ** 2 + (z / ball.deep) ** 2;
                    for (let b = lowest, at = (a * deep + c) * high + b; b <= highest; b++, at++) {
                        const y = b * MESH - ball.y, up = y / (y > 0 ? ball.high : ball.low);
                        const length = Math.sqrt(flat + y * y), q = Math.sqrt(wider + up * up), away = q > 0.01 ? length - length / q : -least;
                        if (away < mesh[at]) mesh[at] = away;
                    }
                }
            }
            if (number % 8 === 7) yield;
        }
        const across = deep * high;
        for (let a = 0; a < wide - 1; a++) {
            for (let c = 0; c < deep - 1; c++) {
                for (let b = 0, at = (a * deep + c) * high; b < high - 1; b++, at++) {
                    if (mesh[at] > THICKEST && mesh[at + 1] > THICKEST && mesh[at + high] > THICKEST && mesh[at + high + 1] > THICKEST && mesh[at + across] > THICKEST && mesh[at + across + 1] > THICKEST && mesh[at + across + high] > THICKEST && mesh[at + across + high + 1] > THICKEST) continue;
                    const corners = [mesh[at], mesh[at + 1], mesh[at + high], mesh[at + high + 1], mesh[at + across], mesh[at + across + 1], mesh[at + across + high], mesh[at + across + high + 1]];
                    for (let n = 0; n < MESH * MESH; n++) {
                        const i = n >> 2, k = n & 3, x = a * MESH + i, z = c * MESH + k, from = b * MESH, s = i / MESH, t = k / MESH;
                        if (x >= land.wide || z >= land.deep) continue;
                        const column = x * land.deep + z, end = Math.min(MESH, land.high - from, this.isWayIn(x, z) ? MESH : near[column] - 1 - from);
                        const low = (corners[0] * (1 - t) + corners[2] * t) * (1 - s) + (corners[4] * (1 - t) + corners[6] * t) * s;
                        const top = (corners[1] * (1 - t) + corners[3] * t) * (1 - s) + (corners[5] * (1 - t) + corners[7] * t) * s;
                        if (low > THICKEST + 1 && top > THICKEST + 1) continue;
                        for (let j = 0, cell = column * land.high + from, noise = noiseAt(x, from, z); j < end; j++, cell++, noise++) {
                            if (changes[cell] || cells[cell] !== ROCK || taboo[cell] === 2) continue;
                            const away = low + (top - low) * j / MESH;
                            // Lumps and fingers, and single blocks at the very edge
                            if (away < 2.2 || away < 4.6 + 2.6 * broad[noise] + 2.2 * coarse[noise] + 1.6 * fine[noise]) changes[cell] = FERRITE;
                        }
                    }
                }
                if (c % 12 === 11) yield;
            }
            yield;
        }
        // The walls themselves are always of it, however the noise falls
        for (const [k, i] of this.dug.entries()) {
            for (let n = 0; n < 6; n++) {
                const beside = i + steps[n];
                if (!changes[beside] && cells[beside] === ROCK && taboo[beside] !== 2 && beside % land.high < ground[Math.floor(beside / land.high)] - 1) changes[beside] = FERRITE;
            }
            if (k % 1024 === 1023) yield;
        }
        // Single blocks inside of it can have been ores
        for (let above = changes.indexOf(FERRITE, 1), n = 0; above >= 0; above = changes.indexOf(FERRITE, above + 1)) {
            const i = above - 1;
            if (!changes[i] && cells[i] === ROCK && steps.every((step) => changes[i + step] === FERRITE)) changes[i] = FERRITE;
            if (++n % 2048 === 0) yield;
        }
    }

    /** Whether the way in is near this column. @param {number} x @param {number} z */
    isWayIn(x, z) {
        const { mouth } = this.plan;
        return mouth !== undefined && Math.hypot(mouth.x - x, mouth.z - z) < 9;
    }

    /** Takes away what hangs in the air after the digging. */
    * dropPieces() {
        const { land } = this, { steps, changes, cells } = land, /** 1 where it has looked, 2 what stays where it is. */ state = new Uint8Array(cells.length);
        /** @param {number} start */
        const check = (start) => {
            if (state[start] || !IS_SOLID[changes[start] || cells[start]]) return;
            for (let n = 0; n < 6; n++) if (state[start + steps[n]] === 2) return void (state[start] = 2);
            const piece = [start];
            state[start] = 1;
            let holds = false;
            for (let k = 0; k < piece.length && !holds; k++) {
                if (piece.length > PIECE || land.isEdge(piece[k])) holds = true;
                for (let n = 0; n < 6; n++) {
                    const next = piece[k] + steps[n], kind = changes[next] || cells[next];
                    if (state[next] === 2 || kind === LAVA || kind === LEAVES || kind === STRANGE) holds = true;
                    if (state[next] || !IS_SOLID[kind] && kind !== DECOR) continue;
                    state[next] = 1;
                    piece.push(next);
                }
            }
            for (const i of piece) {
                if (holds) state[i] = 2;
                // Dripstone falls with what it hangs on
                else if (land.kind(i) === DECOR || land.kind(i) === BUILT) continue;
                else if (land.taboo[i] === 2 || land.kind(i) === LOG || steps.some((step) => land.cells[i + step] === WATER || land.cells[i + step] === LAVA)) changes[i] = 0;
                else if (steps.slice(0, 4).some((step) => changes[i + step] === POOL)) changes[i] = POOL;
                else this.dig(i);
            }
        };
        for (const [n, hole] of [...this.dug].entries()) {
            if (n % 64 === 63) yield;
            for (let side = 0; side < 6; side++) check(hole + steps[side]);
        }
        // Rock that hung in a normal cave before doesn't become ferrite that hangs there
        for (let i = changes.indexOf(FERRITE), n = 0; i >= 0; i = changes.indexOf(FERRITE, i + 1)) {
            check(i);
            if (++n % 1024 === 0) yield;
        }
    }

    /** Everywhere one gets to on foot from a place, without jumping up or down more than one block. @param {number} start @param {Uint8Array} [reached] where one got to already, if the place is a new way on from there */
    * walk(start, reached = new Uint8Array(this.land.cells.length)) {
        const { land } = this, { cells, changes, steps, high } = land, places = [start];
        /** @param {number} i */
        const isOpen = (i) => IS_OPEN[changes[i] || cells[i]] === 1;
        reached[start] = 1;
        for (let k = 0; k < places.length; k++) {
            const from = places[k];
            if (k % 384 === 383) yield;
            if (from % high > high - 5 || land.isEdge(from)) continue;
            const highest = isOpen(from + 2) ? 1 : 0;
            for (let side = 0; side < 4; side++) {
                for (let up = -1; up <= highest; up++) {
                    const to = from + steps[side] + up;
                    if (reached[to] || !IS_SOLID[changes[to - 1] || cells[to - 1]] || !isOpen(to) || !isOpen(to + 1) || up < 0 && !isOpen(to + 2)) continue;
                    reached[to] = 1;
                    places.push(to);
                }
            }
        }
        return { reached, many: places.length };
    }

    /** Where one stands next to a spot. @param {Spot} spot @param {number} [far] */
    standAt(spot, far = 5) {
        const { land } = this, [x, y, z] = [spot.x, spot.y, spot.z].map(Math.round);
        for (const [a, b, c] of around(far)) {
            if (!land.has(x + a, y + b - 1, z + c) || !land.has(x + a, y + b + 2, z + c)) continue;
            const i = land.at(x + a, y + b, z + c);
            if (land.isPlace(i)) return i;
        }
        return -1;
    }

    /** Makes a way from here to where one got to already, with as few blocks as possible. Returns where it gets there, or -1, and whether it changes something where one got to already. @param {number} start @param {Uint8Array} reached */
    * connect(start, reached) {
        const { land } = this, { steps, high, deep, cells, changes } = land;
        /** @param {number} i */
        const canDig = (i) => !land.taboo[i] && land.isSolid(i) && cells[i] !== LOG && !land.isRoot(i) && (cells[i] !== SOIL || this.isWayInAt(i)) && (i % high <= this.cover[Math.floor(i / high)] - COVER + 2 || this.isWayInAt(i));
        /** How many blocks have to be changed so that one can stand there, or Infinity. @param {number} i */
        const work = (i) => {
            let cost = 0;
            for (let at = i; at < i + 3; at++) {
                if (IS_OPEN[changes[at] || cells[at]]) continue;
                if (!canDig(at)) return Infinity;
                cost += 2;
            }
            for (let down = 1; down <= 3 && !land.isSolid(i - down); down++) {
                if (land.taboo[i - down] || !land.isOpen(i - down)) return Infinity;
                cost += 3;
            }
            return cost;
        };
        /** Whether the way was there shortly before, a little higher or lower. It would be in its own way. @param {number} from @param {number} to */
        const isOverItself = (from, to) => {
            for (let i = from, n = 0; i >= 0 && n < 12; i = before.get(i) ?? -1, n++) if (Math.abs(i - to) < 4) return true;
            return false;
        };
        const from = land.place(start);
        /** Whether it is somewhere in a normal cave that goes on and on. There is no need to look for the way there. @param {number} i */
        const isAstray = (i) => {
            if (changes[i] || cells[i] !== AIR) return false;
            const column = Math.floor(i / high), x = Math.floor(column / deep) - from.x, z = column % deep - from.z;
            return x * x + z * z > ASTRAY * ASTRAY;
        };
        const before = new Map([[start, -1]]), lengths = new Map([[start, 0]]), done = new Set();
        /** Places by how far they are. @type {number[][]} */
        const queue = [[start]];
        let goal = -1;
        for (let far = 0, seen = 0; far < queue.length && goal < 0 && seen < 60000; far++) {
            for (const here of queue[far] ?? []) {
                if (done.has(here)) continue;
                done.add(here);
                if (reached[here]) {
                    goal = here;
                    break;
                }
                if (++seen % 64 === 63) yield;
                if (land.isEdge(here) || here % high > high - 6 || here % high < 6) continue;
                for (let side = 0; side < 4; side++) {
                    for (let up = -1; up <= 1; up++) {
                        const to = here + steps[side] + up, known = lengths.get(to) ?? Infinity;
                        if (known <= far || isAstray(to)) continue;
                        // Where one can walk already it costs nothing
                        const blocks = work(to), length = far + (blocks && 1 + blocks);
                        if (length >= known || blocks && isOverItself(here, to)) continue;
                        lengths.set(to, length);
                        before.set(to, here);
                        (queue[length] ??= []).push(to);
                    }
                }
            }
        }
        const way = [];
        for (let i = goal; i >= 0; i = before.get(i) ?? -1) way.push(i);
        /** Blocks whose change matters to somebody who stands on them, in them or right below them. @type {number[]} */
        const changed = [];
        for (const i of way) {
            // Over a deep crack it is a bridge
            const depth = [1, 2, 3, 4].find((down) => land.isSolid(i - down)) ?? 3;
            for (let down = 1; down < depth; down++) changed.push(i - down);
        }
        for (const i of changed) changes[i] = FERRITE;
        for (const i of way) {
            for (let up = 0; up < 3; up++) {
                if (!land.isSolid(i + up)) continue;
                changed.push(i + up);
                this.dig(i + up);
            }
            this.path.add(i);
        }
        return { goal, isInTheWay: changed.some((i) => [i + 1, i, i - 1, i - 2].some((at) => at !== goal && reached[at])) };
    }

    /** @param {number} i */
    isWayInAt(i) {
        const { high, deep } = this.land, column = Math.floor(i / high);
        return this.isWayIn(Math.floor(column / deep), column % deep);
    }

    /** Sees to it that one can walk everywhere. Returns whether there is a place to walk at all. */
    * openWays() {
        const { plan } = this, ends = plan.mouth ? [...plan.ends, plan.mouth] : plan.ends;
        let start = -1, walked;
        // From the part with the most places
        /** @type {Uint8Array[]} */
        const seen = [];
        for (const room of plan.rooms) {
            const place = this.standAt(room, 7);
            if (place < 0 || seen.some((reached) => reached[place])) continue;
            const from = yield* this.walk(place);
            seen.push(from.reached);
            if (from.many > (walked?.many ?? 0)) [start, walked] = [place, from];
        }
        if (!walked) return false;
        let { reached } = walked;
        for (const end of ends) {
            const place = this.standAt(end);
            if (place < 0 || reached[place]) continue;
            const { goal, isInTheWay } = yield* this.connect(place, reached);
            if (goal >= 0) ({ reached } = yield* isInTheWay ? this.walk(start) : this.walk(goal, reached));
        }
        return true;
    }

    /** Water in the floor of some rooms. */
    addPools() {
        const { land, plan, coarse } = this, { changes, high } = land;
        for (const { pool, y } of plan.rooms) {
            if (!pool) continue;
            /** @type {number[]} */
            const floors = [];
            for (let a = Math.ceil(pool.x - pool.far - 1); a <= pool.x + pool.far + 1; a++) {
                for (let c = Math.ceil(pool.z - pool.far - 1); c <= pool.z + pool.far + 1; c++) {
                    if (Math.hypot(a - pool.x, c - pool.z) + coarse[noiseAt(a, 3, c)] > pool.far) continue;
                    let i = land.at(a, Math.round(y) + 2, c);
                    for (let n = 0; n < 6 && !land.isSolid(i - 1); n++) i--;
                    if (land.isPlace(i) && changes[i] === CAVE) floors.push(i);
                }
            }
            if (floors.length < 6) continue;
            // Level with the lowest place, and two blocks deep where it is wide
            const level = Math.min(...floors.map((i) => i % high)) - 1, water = new Set();
            for (const i of floors) {
                const top = i - i % high + level;
                if (i % high > level + 3) continue;
                for (const at of [top, top - 1]) if (!land.taboo[at] && !this.path.has(at + 1) && changes[at] === FERRITE) water.add(at);
            }
            // It may not run out anywhere
            for (const i of water) if (land.steps.some((step, n) => n < 5 && !water.has(i + step) && !land.isSolid(i + step))) water.delete(i);
            for (const i of water) {
                if (land.steps.some((step, n) => n < 5 && !water.has(i + step) && !land.isSolid(i + step))) continue;
                changes[i] = POOL;
                for (let up = i + 1; up % high <= level + 3 && changes[up] === FERRITE && up % high > level; up++) this.dig(up);
            }
        }
    }

    /** Blocks of ferrite that one can see from the floor, and some inside it. */
    * findWalls() {
        const { land, dice } = this, { changes, steps, high } = land;
        /** @type {number[]} */
        const seen = [], ceilings = [], hidden = [];
        for (const [k, i] of this.dug.entries()) {
            if (k % 384 === 383) yield;
            if (changes[i] !== CAVE) continue;
            if (changes[i + 1] === FERRITE && [1, 2, 3].every((down) => land.isOpen(i - down))) ceilings.push(i + 1);
            let floor = i;
            while (i - floor < 5 && !land.isSolid(floor - 1)) floor--;
            if (!land.isSolid(floor - 1)) continue;
            for (const step of steps) if (changes[i + step] === FERRITE && !this.path.has(i + step + 1)) seen.push(i + step);
            if (k % 7 === 0) for (const step of steps) {
                const deep = i + step * dice.whole(2, 4);
                if (changes[deep] === FERRITE && steps.every((side) => changes[deep + side] === FERRITE)) hidden.push(deep);
            }
        }
        return { seen, ceilings, hidden, high };
    }

    /** Turns some blocks of ferrite that touch each other into something else. @param {number} start @param {number} count @param {number} kind */
    addVein(start, count, kind) {
        const { land, dice } = this, { changes, steps } = land, vein = [start];
        changes[start] = kind;
        for (let n = 0; n < count * 12 && vein.length < count; n++) {
            const next = dice.pick(vein) + dice.pick(steps);
            if (changes[next] !== FERRITE) continue;
            changes[next] = kind;
            vein.push(next);
        }
        return vein.length;
    }

    /** Places that are not too near to each other. @param {number[]} from @param {number} count @param {number} apart @param {(i: number) => boolean} [isGood] */
    * spread(from, count, apart, isGood = () => true) {
        const { land, dice } = this;
        /** @type {Spot[]} */
        const taken = [];
        const found = [];
        for (let gap = apart; gap > 1 && found.length < count; gap *= 0.75) {
            for (let n = 0; n < 60 * count && from.length && found.length < count; n++) {
                const i = dice.pick(from), spot = land.place(i);
                if (land.changes[i] === FERRITE && taken.every(({ x, y, z }) => Math.hypot(x - spot.x, y - spot.y, z - spot.z) >= gap) && isGood(i)) {
                    taken.push(spot);
                    found.push(i);
                }
                if (n % 16 === 15) yield;
            }
        }
        return found;
    }

    /** For every column how high lava is that could run there, or -1. */
    * findLava() {
        const { wide, deep, high, cells } = this.land, far = LAVA_REACH + 4, heights = new Int16Array(wide * deep).fill(-1);
        for (let column = 0; column < heights.length; column++) {
            if (column % 256 === 255) yield;
            const top = cells.subarray(column * high, column * high + high).lastIndexOf(LAVA);
            if (top < 0) continue;
            const z = column % deep, x = (column - z) / deep;
            for (let a = Math.max(0, x - far); a <= Math.min(wide - 1, x + far); a++) {
                for (let c = Math.max(0, z - far); c <= Math.min(deep - 1, z + far); c++) {
                    if (heights[a * deep + c] < top && Math.hypot(a - x, c - z) <= far) heights[a * deep + c] = top;
                }
            }
            if (column % 16 === 15) yield;
        }
        return heights;
    }

    /** How much iron ferrite there is already, because the world was closed while the cave was half done. That of other caves doesn't count. */
    countIron() {
        const { land: { cells, high, deep }, plan: { middle } } = this;
        let count = 0;
        for (let i = cells.indexOf(IRON); i >= 0; i = cells.indexOf(IRON, i + 1)) {
            const column = Math.floor(i / high), z = column % deep;
            if (Math.hypot((column - z) / deep - middle.x, z - middle.z) < APART / 2) count++;
        }
        return count;
    }

    * addOres() {
        const { land, plan, dice } = this, size = SIZES[plan.size], { seen, ceilings, hidden } = yield* this.findWalls();
        // Lava has to stay away from thermite
        const lava = yield* this.findLava(), isCold = (/** @type {number} */ i) => lava[Math.floor(i / land.high)] < i % land.high - 4;
        const thermite = yield* this.spread(seen, dice.whole(...size.thermite), 14, isCold);
        for (const i of thermite) this.addVein(i, dice.whole(4, 9), THERMITE);
        yield;
        const wanted = Math.max(0, dice.whole(...size.iron) - this.countIron()), inside = Math.round(wanted * dice.between(0.1, 0.25));
        let rest = wanted - inside;
        for (const i of yield* this.spread(seen, wanted, 9)) {
            if (rest <= 0) break;
            rest -= this.addVein(i, Math.min(rest, dice.pick([1, 1, 2, 2, 3])), IRON);
        }
        for (const i of yield* this.spread(hidden, inside, 5)) land.changes[i] = IRON;
        yield;
        for (const top of yield* this.spread(ceilings, dice.whole(...size.vines), 11)) {
            const first = land.place(top);
            for (let k = dice.whole(1, 4), aside = 0; k > 0; k--, aside = 2) {
                let i = land.at(first.x + dice.whole(-aside, aside), first.y - 1, first.z + dice.whole(-aside, aside));
                for (let up = 0; up < 3 && land.changes[i + 1] === CAVE; up++) i++;
                if (land.changes[i] !== CAVE || land.changes[i + 1] !== FERRITE) continue;
                for (let long = dice.whole(1, 5); long > 0 && land.changes[i] === CAVE && land.isOpen(i - 1) && land.isOpen(i - 2); long--, i--) land.changes[i] = VINE;
            }
        }
    }

    /** Normal ores. They are not in the ferrite itself: each vein sits in a patch of cobblestone in the wall, the floor or the ceiling. */
    * addPatches() {
        const { land, plan, dice } = this, { changes, steps, high } = land, { spike } = plan;
        const { seen } = yield* this.findWalls(), isSeen = new Set(seen);
        /** @param {number} i @param {number} apart */
        const isAlone = (i, apart) => {
            const { x, y, z } = land.place(i), lowest = Math.max(0, y - apart), highest = Math.min(high - 1, y + apart);
            if (spike && Math.hypot(x - spike.x, z - spike.z) < apart + 3) return false;
            for (let a = Math.max(0, x - apart); a <= Math.min(land.wide - 1, x + apart); a++) for (let c = Math.max(0, z - apart); c <= Math.min(land.deep - 1, z + apart); c++) {
                for (let at = land.at(a, lowest, c), end = at + highest - lowest; at <= end; at++) if (changes[at] === IRON || changes[at] === THERMITE) return false;
            }
            return true;
        };
        const count = dice.whole(...SIZES[plan.size].patches);
        let done = 0;
        // In a tiny cave there isn't always so much room
        const starts = [...yield* this.spread(seen, 2 * count, 9, (i) => isAlone(i, 3)), ...yield* this.spread(seen, count, 9, (i) => isAlone(i, 1))];
        for (const start of starts) {
            if (done === count) break;
            if (changes[start] !== FERRITE) continue;
            const { ore, count: wanted } = pickOre(dice, start % high + land.from.y, this.hasEmeralds), vein = new Set([start]), all = [start];
            /** Something beside what is there already. @param {(i: number) => boolean} isGood */
            const grow = (isGood) => {
                for (let n = 0; n < 40; n++) {
                    const next = dice.pick(all) + dice.pick(steps);
                    if (changes[next] === FERRITE && !all.includes(next) && isGood(next)) return next;
                }
                return undefined;
            };
            // At least two blocks of it can be seen
            while (vein.size < wanted) {
                const next = grow((i) => vein.size > 1 || isSeen.has(i));
                if (next === undefined) break;
                vein.add(next);
                all.push(next);
            }
            if (vein.size < Math.min(2, wanted)) continue;
            // All around the ore there is cobblestone, and then it goes on a little, with an edge that is never even
            for (const i of vein) for (const step of steps) if (changes[i + step] === FERRITE && !all.includes(i + step)) all.push(i + step);
            for (const wide = dice.whole(...PATCH); all.length < wide;) {
                const next = grow(() => true);
                if (next === undefined) break;
                all.push(next);
            }
            for (const i of all) changes[i] = vein.has(i) ? ORE + ore : this.isDamp(i) && dice.chance(0.4) ? MOSSY : COBBLE;
            done++;
            yield;
        }
    }

    /** Whether moss grows there on cobblestone: beside water, or where daylight falls in. @param {number} i */
    isDamp(i) {
        const { land } = this;
        return this.isWayInAt(i) || land.steps.some((step) => [step, 2 * step].some((far) => land.kind(i + far) === POOL || land.kind(i + far) === WATER));
    }

    /** Moss and petals where light falls in, and grass on earth that has come to light. */
    * dressOpening() {
        const { land, plan, number } = this, { mouth } = plan;
        if (!mouth) return;
        const { changes, cells, high, ground } = land;
        /** @type {Set<number>} */
        const lit = new Set();
        const columns = new Set();
        for (const [k, i] of this.dug.entries()) {
            if (k % 2048 === 2047) yield;
            if (this.isWayInAt(i)) columns.add(Math.floor(i / high));
        }
        for (const column of columns) {
            const from = column * high;
            let top = Math.min(high - 1, ground[column] + 1);
            // Plants lose their ground
            if (!land.isSolid(from + ground[column])) for (let y = top; y < high && cells[from + y] === PLANT; y++) changes[from + y] = CAVE;
            while (top > 0 && !land.isSolid(from + top)) top--;
            if (ground[column] > top) lit.add(from + top);
        }
        for (const top of lit) {
            const { x, z } = land.place(top);
            const chance = mix(number, x, z) / 2 ** 32;
            if (land.kind(top) === SOIL) changes[top] = GRASS;
            else if (changes[top] === FERRITE || changes[top] === ROCK) changes[top] = chance < 0.75 ? MOSS : changes[top];
            const ground = changes[top] || cells[top];
            if ((ground === MOSS || ground === GRASS) && mix(number, z, x) / 2 ** 32 < 0.42 && land.isOpen(top + 1)) changes[top + 1] = PETALS;
        }
        // Moss also creeps a little way in
        for (const [k, i] of this.dug.entries()) {
            if (k % 512 === 511) yield;
            const under = i - 1;
            if (changes[under] !== FERRITE || !land.isOpen(i)) continue;
            const { x, z } = land.place(i);
            const near = [1, 2, 3].some((far) => SIDES.some(([a, c]) => lit.has(under + (a * far * land.deep + c * far) * high) || lit.has(under + 1 + (a * far * land.deep + c * far) * high)));
            if (near && mix(number, x, z, 5) / 2 ** 32 < 0.5) changes[under] = MOSS;
        }
    }

    /** A little spike in the grass, and a thin vein from there down to the roof of the room. If it is there already, because the world was closed while the cave was half done, it becomes the same one again and not a second one on top. */
    addSpike() {
        const { land, plan, number } = this, { spike } = plan;
        if (!spike) return;
        const { changes, cells, ground, high, deep } = land, { x, y: foot, z, height, lean, side } = spike, dice = new Dice(mix(number, 2));
        // Only its tip leans to the side
        const bend = height > 2 || dice.chance(0.5) ? height : height + 1;
        for (let up = 1; up <= height; up++) changes[land.at(x + (up >= bend ? lean[0] : 0), foot + up, z + (up >= bend ? lean[1] : 0))] = THERMITE;
        if (bend <= height) changes[land.at(x + lean[0], foot + bend - 1, z + lean[1])] = THERMITE;
        if (side !== undefined) changes[land.at(x - lean[0], side + 1, z - lean[1])] = dice.chance(0.5) ? THERMITE : FERRITE;
        /** @param {number} a @param {number} c @param {number} kind */
        const inGrass = (a, c, kind) => {
            const top = land.at(a, ground[a * deep + c], c);
            if (cells[top] !== SOIL) return;
            changes[top] = kind;
            if (cells[top + 1] === PLANT && !changes[top + 1]) for (let up = top + 1; cells[up] === PLANT; up++) changes[up] = CAVE;
        };
        for (const [a, c] of [[1, 1], [-1, 1], [1, -1], [-1, -1], [2, 0], [0, -2]].sort(() => dice.roll() - 0.5).slice(0, dice.whole(1, 2))) inGrass(x + a, z + c, FERRITE);
        // And down, a little to and fro
        const roof = this.roofBelow(x, z, foot);
        // Only where there is rock all the way down
        const ways = SIDES.filter(([a, c]) => ground[(x + a) * deep + z + c] >= foot - 1 && this.roofBelow(x + a, z + c, foot - 1) <= roof);
        let [a, c] = [x, z];
        for (let y = foot; y >= roof; y--) {
            changes[land.at(a, y, c)] = y > foot - 2 || dice.chance(0.6) ? THERMITE : FERRITE;
            const isAside = a !== x || c !== z;
            if (y === roof || !dice.chance(0.3) && !(isAside && y - roof <= 2) || !isAside && (!ways.length || y - roof <= 2)) continue;
            const [e, g] = isAside ? [x - a, z - c] : dice.pick(ways);
            [a, c] = [a + e, c + g];
            // Its blocks hold together
            const beside = land.at(a, y, c);
            if (y < foot - 1 && changes[beside] !== CAVE && (cells[beside] === ROCK || cells[beside] === SOIL)) changes[beside] = FERRITE;
        }
    }

    /** How high the lowest block of the roof is below a column of grass, or Infinity if there is no room below. @param {number} x @param {number} z @param {number} foot */
    roofBelow(x, z, foot) {
        const { land } = this;
        for (let y = foot; y > 4; y--) {
            const i = land.at(x, y, z);
            if (land.changes[i] === CAVE) return y + 1;
            if (![ROCK, SOIL, THERMITE].includes(land.cells[i]) || land.taboo[i] === 2) return Infinity;
        }
        return Infinity;
    }

    * make() {
        const { land, plan, dice } = this;
        this.broad = yield* makeNoise(dice, 8);
        this.coarse = yield* makeNoise(dice, 4);
        this.fine = yield* makeNoise(dice, 2);
        const pillars = plan.rooms.flatMap((room) => room.pillars.map((pillar) => ({ ...pillar })));
        for (const [k, ball] of plan.balls.entries()) {
            this.hollow(ball, pillars.filter((pillar) => Math.hypot(pillar.x - ball.x, pillar.z - ball.z) < ball.wide + 3));
            yield;
        }
        yield* this.surround();
        yield* this.dropPieces();
        yield* this.openWays();
        this.addPools();
        yield* this.dropPieces();
        const dug = this.dug.length;
        if (!(yield* this.openWays())) return false;
        if (this.dug.length > dug) yield* this.dropPieces();
        yield* this.dressOpening();
        yield* this.addOres();
        this.addSpike();
        yield* this.addPatches();
        return true;
    }
}

/** Writes a cave into `land.changes`. Returns whether there is a cave then. @param {Land} land @param {Plan} plan @param {Dice} dice @param {number} number @param {boolean} hasEmeralds */
export function* digCave(land, plan, dice, number, hasEmeralds) {
    const cover = yield* land.lowest(5), near = yield* land.lowest(2);
    return yield* new Digger(land, plan, dice, number, hasEmeralds, cover, near).make();
}
