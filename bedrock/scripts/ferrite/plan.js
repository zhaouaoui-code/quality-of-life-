// Where the rooms and tunnels of a ferrite cave are, and how one gets in. It is thought out for the land that is really there, so its tunnels lead into the normal caves around it.
import { AIR, IS_OPEN, IS_SOLID, LAID, LEAVES, LOG, PLANT, ROCK, ROOTS, SOIL, WATER } from "./land.js";

/** @typedef {import("./dice.js").Dice} Dice */
/** @typedef {import("./land.js").Land} Land */
/** @typedef {{x: number, y: number, z: number}} Spot */
/** @typedef {[number, number]} Range */
/** A round piece of a cave: its middle, and how far it goes to the sides, up and down. At the way in it may also go through the ground. @typedef {Spot & {wide: number, deep: number, high: number, low: number, isWayIn?: boolean}} Ball */
/** In how many places one can stand, and those to which a way can lead. @typedef {{size: number, places: number[]}} NormalCave */
/** @typedef {Spot & {size: number, pillars: {x: number, z: number, thick: number}[], pool?: {x: number, z: number, far: number}}} Room its spot is on the floor */
/** It stands on the block of earth at its spot. Where it is two blocks thick, `side` is how high the ground is there. @typedef {Spot & {height: number, lean: number[], side?: number}} Spike */
/**
 * @typedef {object} Plan
 * @property {number} size which of the sizes
 * @property {{x: number, z: number}} middle
 * @property {Room[]} rooms the biggest comes first
 * @property {Ball[]} balls everything that is dug out
 * @property {Spot[]} ends where one has to be able to walk to from the first room
 * @property {Spot & {ahead: {x: number, z: number}}} [mouth] where the way in starts, in the grass, and the way out of it
 * @property {Spike} [spike]
 * @property {number} [low] how high the lowest block of the land is that it was made for
 * @property {number} [half] and how far that land goes to each side
 */

/** All lengths in blocks. `far` is how far its rooms are from the middle at most, and `half` how much land it looks at to each side. The others are a least and a most. @type {{share: number, far: number, half: number, rooms: Range, widths: Range, forks: Range, ways: Range, iron: Range, thermite: Range, patches: Range, vines: Range}[]} */
export const SIZES = [
    { share: 0.45, far: 13, half: 48, rooms: [1, 2], widths: [4, 6.5], forks: [0, 1], ways: [1, 2], iron: [4, 6], thermite: [1, 1], patches: [3, 5], vines: [2, 3] },
    { share: 0.35, far: 27, half: 64, rooms: [3, 5], widths: [4, 8], forks: [1, 3], ways: [3, 4], iron: [10, 14], thermite: [2, 3], patches: [8, 12], vines: [4, 7] },
    { share: 0.2, far: 50, half: 80, rooms: [7, 11], widths: [4, 9], forks: [3, 5], ways: [4, 6], iron: [19, 25], thermite: [3, 5], patches: [14, 20], vines: [8, 13] },
];
/** How much rock stays above everything but the way in. */
export const COVER = 6;
/** How steep a tunnel may get. */
const STEEP = 0.58;
/** How near the edge of the looked at land a cave comes. */
const MARGIN = 9;
/** In how many places one has to be able to stand so that a normal cave is worth a way to it, and so that it leads on somewhere, and how long the way can be. */
const WORTH = 20, LEADS_ON = 120, REACH = 46;
/** Rooms that are not farther apart than this can have a second way between them. */
const CLOSE = 30;
/** Of all caves so many have an opening, and so many a spike. */
const OPENINGS = 0.25, SPIKES = 0.38;
/** How many caves it thinks out until one is good. */
const TRIES = 16;
/** How much of the land around its middle has to belong to the grove, and how far from the middle of the land that can be. */
const ENOUGH = 0.72, ASIDE = 24;

/** @param {Dice} dice @param {number} last */
export function sizeOf(dice, last = SIZES.length - 1) {
    let rest = dice.roll(), size = 0;
    while (size < last && rest >= SIZES[size].share) rest -= SIZES[size++].share;
    return size;
}

/** The normal caves around, as far as one can walk upright in each of them without jumping up or down more than one block. @param {Land} land */
function* findCaves(land) {
    const { cells, ground, high, steps } = land, seen = new Uint8Array(cells.length);
    /** @param {number} i */
    const isCave = (i) => (cells[i] === AIR || cells[i] === LAID) && IS_SOLID[cells[i - 1]] === 1 && IS_OPEN[cells[i + 1]] === 1 && i % high < ground[Math.floor(i / high)] - 4;
    const caves = [], starts = [];
    for (const kind of [AIR, LAID]) {
        for (let i = cells.indexOf(kind, 1), n = 0; i >= 0; n++) {
            if (n % 1024 === 1023) yield;
            if (isCave(i)) starts.push(i);
            // Above the ground nobody looks for caves
            const column = Math.floor(i / high);
            i = cells.indexOf(kind, i % high < ground[column] - 4 ? i + 1 : (column + 1) * high);
        }
    }
    for (const [n, start] of starts.sort((a, b) => a - b).entries()) {
        if (n % 1024 === 1023) yield;
        if (seen[start]) continue;
        const found = [start];
        seen[start] = 1;
        for (let k = 0; k < found.length; k++) {
            const from = found[k];
            if (k % 384 === 383) yield;
            if (land.isEdge(from)) continue;
            for (let side = 0; side < 4; side++) {
                for (let up = -1; up <= 1; up++) {
                    const to = from + steps[side] + up;
                    if (seen[to] || !isCave(to) || !IS_OPEN[cells[(up < 0 ? to : from) + 2]]) continue;
                    seen[to] = 1;
                    found.push(to);
                }
            }
        }
        const places = found.filter((i) => !land.taboo[i] && !land.isEdge(i));
        if (places.length >= WORTH) caves.push({ size: found.length, places });
    }
    return caves;
}

/** The best middle for a cave of this size, if there is one: well inside the grove, and not far away. @param {Land} land @param {number} size @param {(x: number, z: number) => boolean} isAlone */
function findMiddle({ wide, deep, grove }, size, isAlone) {
    const { far } = SIZES[size];
    let best, most = 0;
    for (let a = -ASIDE; a <= ASIDE; a += 8) {
        for (let c = -ASIDE; c <= ASIDE; c += 8) {
            const x = wide / 2 + a, z = deep / 2 + c;
            if (Math.min(x, z, wide - x, deep - z) < far + MARGIN || !isAlone(x, z)) continue;
            let inside = 0, all = 0;
            for (let e = -far; e <= far; e += 4) {
                for (let g = -far; g <= far; g += 4) {
                    if (Math.hypot(e, g) > far) continue;
                    all++;
                    inside += grove[Math.floor(x + e) * deep + Math.floor(z + g)];
                }
            }
            const value = inside / all - Math.hypot(a, c) / 150;
            if (inside >= ENOUGH * all && value > most) [best, most] = [{ x, z }, value];
        }
    }
    return best;
}

class Planner {
    /** @param {Land} land @param {Dice} dice @param {number} size @param {NormalCave[]} caves @param {Int16Array} cover the lowest ground around every column @param {{x: number, z: number}} middle */
    constructor(land, dice, size, caves, cover, middle) {
        this.land = land;
        this.dice = dice;
        this.size = size;
        this.caves = caves;
        this.cover = cover;
        /** @type {Plan} */
        this.plan = { size, middle, rooms: [], balls: [], ends: [] };
        /** Places that new tunnels can start from, on their floor. @type {Spot[]} */
        this.nodes = [];
        /** Which rooms have a tunnel between them, by their numbers. @type {Set<string>} */
        this.links = new Set();
    }

    /** @param {number} x @param {number} z */
    column(x, z) {
        return Math.round(x) * this.land.deep + Math.round(z);
    }

    /** Whether a cave can be dug there without coming out of the ground, or meeting something that it has to keep away from. @param {Ball} ball @param {boolean} [isWayIn] */
    isFree({ x, y, z, wide, deep, high, low }, isWayIn = false) {
        const { land } = this;
        if (x - wide < MARGIN || z - deep < MARGIN || x + wide > land.wide - MARGIN || z + deep > land.deep - MARGIN || y - low < MARGIN || y + high > land.high - 2) return false;
        if (!isWayIn && y + high > this.cover[this.column(x, z)] - COVER) return false;
        for (const [a, b] of [[0, 0], [1, 0], [-1, 0], [0, 1], [0, -1], [0.7, 0.7], [-0.7, 0.7], [0.7, -0.7], [-0.7, -0.7]]) {
            if (!isWayIn && y + 2 > this.cover[this.column(x + a * wide, z + b * deep)] - COVER) return false;
            for (let up = -low; up <= high; up += 1.5) if (land.taboo[land.at(Math.round(x + a * wide), Math.round(y + up), Math.round(z + b * deep))]) return false;
        }
        return true;
    }

    /** Whether one can walk there without taking away the earth below a tree. @param {Ball} ball */
    isUnderNoTree({ x, y, z }) {
        const { land } = this, column = this.column(x, z);
        return !land.rooted[column] || y + 1.5 <= land.ground[column] - ROOTS;
    }

    /** Whether there is rock to walk on, and not the air or water of a normal cave. @param {Spot} spot */
    hasFloor({ x, y, z }) {
        const { land } = this, i = land.at(Math.round(x), Math.round(y), Math.round(z));
        return [1, 2, 3].some((down) => land.isSolid(i - down));
    }

    /** Whether there is mostly rock where a room should be, and not a normal cave. @param {Ball} ball */
    isInRock({ x, y, z, wide, deep, high, low }) {
        const { land } = this;
        let rock = 0, all = 0;
        for (let a = -0.8; a <= 0.8; a += 0.4) {
            for (let c = -0.8; c <= 0.8; c += 0.4) {
                for (let up = -low; up <= high; up++, all++) rock += land.cells[land.at(Math.round(x + a * wide), Math.round(y + up), Math.round(z + c * deep))] === ROCK ? 1 : 0;
            }
        }
        return rock > all * 0.7;
    }

    /** @param {Spot} floor @param {number} width */
    addRoom(floor, width) {
        const { dice, plan } = this;
        const high = Math.min(8, width * dice.between(0.55, 0.95));
        /** @type {Ball[]} */
        const balls = [];
        const count = Math.round(1 + width * dice.between(0.3, 0.6));
        for (let i = 0; i < count; i++) {
            const turn = dice.between(0, 7), away = i ? width * dice.between(0.35, 0.8) : 0, part = i ? dice.between(0.45, 0.8) : dice.between(0.75, 1);
            const tall = Math.max(2.2, high * part * dice.between(0.8, 1.2)), low = Math.max(1.4, tall * 0.6);
            balls.push({
                x: floor.x + Math.cos(turn) * away, y: floor.y + low + (i ? dice.between(-1.8, 2.2) : 0), z: floor.z + Math.sin(turn) * away,
                wide: Math.max(2.4, width * part * dice.between(0.75, 1.25)), deep: Math.max(2.4, width * part * dice.between(0.75, 1.25)), high: tall, low,
            });
        }
        if (!this.isFree(balls[0]) || !this.isInRock(balls[0])) return false;
        const pillars = [];
        for (let i = width > 6.5 ? dice.whole(0, 3) : 0; i > 0; i--) {
            const turn = dice.between(0, 7), away = width * dice.between(0.35, 0.8);
            pillars.push({ x: floor.x + Math.cos(turn) * away, z: floor.z + Math.sin(turn) * away, thick: dice.between(0.9, 1.9) });
        }
        /** @type {Room} */
        const room = { ...floor, size: width, pillars };
        if (width > 4.5 && dice.chance(0.22)) {
            const turn = dice.between(0, 7);
            room.pool = { x: floor.x + Math.cos(turn) * width * 0.5, z: floor.z + Math.sin(turn) * width * 0.5, far: dice.between(2, 1.5 + width * 0.3) };
        }
        plan.rooms.push(room);
        plan.balls.push(...balls.filter((ball) => this.isFree(ball)));
        plan.ends.push(floor);
        this.nodes.push(floor);
        return true;
    }

    /** A bending line from one place to another that is long enough not to get too steep. @param {Spot} from @param {Spot} to @param {number} bend */
    line(from, to, bend) {
        const { dice } = this;
        const flat = Math.hypot(to.x - from.x, to.z - from.z), rise = to.y - from.y, turn = Math.atan2(to.z - from.z, to.x - from.x);
        const needed = Math.max(flat * 1.03, Math.abs(rise) / STEEP);
        const waves = [0, 1, 2, 3].map(() => dice.between(0, 7)), wave = Math.min(2.6, flat * 0.08);
        for (let pull = Math.max(4, flat * 0.4); pull < 90; pull += 4) {
            const a = { x: from.x + Math.cos(turn + bend) * pull, z: from.z + Math.sin(turn + bend) * pull };
            const b = { x: to.x - Math.cos(turn - bend) * pull, z: to.z - Math.sin(turn - bend) * pull };
            const raw = [];
            let length = 0;
            for (let i = 0; i <= 60; i++) {
                const t = i / 60, u = 1 - t, ends = Math.min(1, 4 * t, 4 * u);
                const point = {
                    x: u * u * u * from.x + 3 * u * u * t * a.x + 3 * u * t * t * b.x + t * t * t * to.x + ends * wave * Math.sin(waves[0] + t * flat / 4),
                    z: u * u * u * from.z + 3 * u * u * t * a.z + 3 * u * t * t * b.z + t * t * t * to.z + ends * wave * Math.sin(waves[1] + t * flat / 5),
                    far: 0,
                };
                if (i) length += Math.hypot(point.x - raw[i - 1].x, point.z - raw[i - 1].z);
                point.far = length;
                raw.push(point);
            }
            if (length < needed) continue;
            const spots = [];
            let k = 0;
            for (let far = 0; far < length; far += 1.3) {
                while (raw[k + 1].far < far) k++;
                const part = (far - raw[k].far) / (raw[k + 1].far - raw[k].far || 1), t = far / length, ends = Math.min(1, 5 * t, 5 * (1 - t));
                // Up and down a little, where that doesn't make it too steep
                const spare = Math.max(0, STEEP - Math.abs(rise) / length) * 3;
                spots.push({ x: raw[k].x + (raw[k + 1].x - raw[k].x) * part, y: from.y + rise * t + ends * spare * Math.sin(waves[2] + far / 6), z: raw[k].z + (raw[k + 1].z - raw[k].z) * part });
            }
            spots.push({ ...to });
            return spots;
        }
        return undefined;
    }

    /** Digs a tunnel, if there is a way. @param {Spot} from @param {Spot} to both on the floor @param {{width?: number, isWayIn?: boolean, narrows?: boolean, tries?: number}} [more] */
    * addTunnel(from, to, { width = this.dice.between(1.6, 2.7), isWayIn = false, narrows = false, tries = 8 } = {}) {
        const { dice, plan } = this;
        for (let i = 0; i < tries; i++) {
            yield;
            const spots = this.line(from, to, dice.between(0.15, 0.5 + i * 0.12) * (dice.chance(0.5) ? 1 : -1));
            if (!spots) continue;
            const waves = [dice.between(0, 7), dice.between(0, 7)], tall = dice.between(0.9, 1.35);
            const balls = spots.map(({ x, y, z }, k) => {
                const swell = 1 + 0.28 * Math.sin(waves[0] + k / 3.1) + 0.14 * Math.sin(waves[1] + k / 1.7);
                const size = Math.max(1.25, width * swell * (narrows ? 1 - 0.35 * k / spots.length : 1));
                return { x, y: y + 1.3, z, wide: size, deep: size, high: Math.max(1.9, size * tall), low: 1.5, ...(isWayIn && { isWayIn }) };
            });
            if (!balls.every((ball) => this.isFree(ball, isWayIn) && (!isWayIn || this.isUnderNoTree(ball))) || !spots.every((spot) => this.hasFloor(spot))) continue;
            plan.balls.push(...balls);
            if (!isWayIn) for (let k = 6; k < spots.length - 4; k += 7) this.nodes.push(spots[k]);
            return true;
        }
        return false;
    }

    /** The rooms, one beside the other, each with a tunnel to an older one. */
    * addRooms() {
        const { dice, land, plan, size } = this, { far, rooms, widths } = SIZES[size], { middle } = plan;
        const count = dice.whole(...rooms), hall = dice.whole(0, 1);
        /** @param {number} x @param {number} z */
        const isInside = (x, z) => Math.hypot(x - middle.x, z - middle.z) <= far && land.grove[this.column(x, z)] === 1;
        for (let i = 0; i < 60 && !plan.rooms.length; i++) {
            const x = middle.x + dice.between(-5, 5) * (1 + i / 15), z = middle.z + dice.between(-5, 5) * (1 + i / 15);
            if (!land.grove[this.column(x, z)]) continue;
            const width = dice.between(...widths) * (size === 2 ? 1.25 : 1);
            this.addRoom({ x, y: this.cover[this.column(x, z)] - COVER - width - dice.between(3, 12 + size * 5), z }, width);
        }
        for (let i = 0; i < 40 * count && plan.rooms.length && plan.rooms.length < count; i++) {
            const from = plan.rooms[dice.chance(0.5) ? plan.rooms.length - 1 : dice.whole(0, plan.rooms.length - 1)];
            const turn = dice.between(0, 7), away = dice.between(13, size ? 30 : 19), x = from.x + Math.cos(turn) * away, z = from.z + Math.sin(turn) * away;
            if (!isInside(x, z)) continue;
            const width = plan.rooms.length === 1 + hall && size === 2 ? dice.between(8.5, 11.5) : dice.between(...widths);
            const to = { x, y: from.y + away * dice.between(-0.5, 0.5), z };
            if (plan.rooms.some((room) => Math.hypot(room.x - x, room.z - z, 1.6 * (room.y - to.y)) < (room.size + width) * 0.95)) continue;
            const balls = plan.balls.length, nodes = this.nodes.length;
            if (!this.addRoom(to, width)) continue;
            if (yield* this.addTunnel(from, to)) this.links.add(`${plan.rooms.indexOf(from)} ${plan.rooms.length - 1}`);
            else {
                plan.rooms.pop();
                plan.ends.pop();
                plan.balls.length = balls;
                this.nodes.length = nodes;
            }
            yield;
        }
    }

    /** Now and then a second way between rooms that lie near each other, so that one can walk in circles. */
    * addCircles() {
        const { dice, plan: { rooms } } = this;
        for (const [to, room] of rooms.entries()) {
            for (const [from, other] of rooms.slice(0, to).entries()) {
                if (this.links.has(`${from} ${to}`) || Math.hypot(room.x - other.x, room.z - other.z) > CLOSE || !dice.chance(0.4)) continue;
                yield* this.addTunnel(other, room, { tries: 3 });
            }
        }
    }

    /** Tunnels that end somewhere in the rock. */
    * addForks() {
        const { dice, plan, size } = this;
        for (let i = dice.whole(...SIZES[size].forks); i > 0; i--) {
            for (let k = 0; k < 8; k++) {
                const from = dice.pick(this.nodes), turn = dice.between(0, 7), away = dice.between(9, 20);
                const to = { x: from.x + Math.cos(turn) * away, y: from.y + away * dice.between(-0.45, 0.45), z: from.z + Math.sin(turn) * away };
                if (!(yield* this.addTunnel(from, to, { narrows: true, tries: 2 }))) continue;
                plan.ends.push(to);
                break;
            }
        }
    }

    /** A narrow crack in the floor, with a way around it. */
    addCrack() {
        const { dice, plan } = this, room = dice.pick(plan.rooms);
        if (room.size < 5 || !dice.chance(0.3)) return;
        const turn = dice.between(0, 7), long = room.size * dice.between(0.9, 1.5), depth = dice.between(5, 9);
        const middle = { x: room.x - Math.sin(turn) * room.size * 0.45, z: room.z + Math.cos(turn) * room.size * 0.45 };
        for (let far = -long / 2; far <= long / 2; far += 0.9) {
            const half = depth * (1 - (2 * far / long) ** 2) / 2 + 0.8, aside = 0.8 * Math.sin(far / 1.7 + turn);
            const ball = { x: middle.x + Math.cos(turn) * far - Math.sin(turn) * aside, y: room.y - half + 1.5, z: middle.z + Math.sin(turn) * far + Math.cos(turn) * aside, wide: 1, deep: 1, high: half, low: half };
            if (this.isFree(ball)) plan.balls.push(ball);
        }
    }

    /** Tunnels into the normal caves around. Returns how many lead into a big one. */
    * addWays() {
        const { dice, land, plan, size } = this, wanted = dice.whole(...SIZES[size].ways);
        const found = [];
        for (const [number, { places, size: area }] of this.caves.entries()) {
            for (let i = Math.min(40, places.length); i > 0; i--) {
                const to = land.place(dice.pick(places));
                for (const from of this.nodes) {
                    const flat = Math.hypot(to.x - from.x, to.z - from.z), rise = Math.abs(to.y - from.y);
                    const worse = flat + Math.max(0, rise - STEEP * flat) * 2.5;
                    if (worse > REACH) continue;
                    found.push({ number, from, to, leadsOn: area >= LEADS_ON, worse: worse + dice.between(0, 6) + (area < LEADS_ON ? 20 : 0) });
                }
            }
            yield;
        }
        found.sort((a, b) => a.worse - b.worse);
        /** @type {typeof found} */
        const taken = [];
        // First into different caves, and then also into the same one somewhere else
        for (const apart of [Infinity, 22]) {
            let tries = 0;
            for (const way of found) {
                if (taken.length >= wanted || tries > 60) break;
                if (taken.some(({ number, to }) => number === way.number && Math.hypot(to.x - way.to.x, to.y - way.to.y, to.z - way.to.z) < apart)) continue;
                tries++;
                if (yield* this.addTunnel(way.from, way.to, { tries: 3 })) {
                    taken.push(way);
                    plan.ends.push(way.to);
                }
                yield;
            }
        }
        return taken.filter(({ leadsOn }) => leadsOn).length;
    }

    /** Whether there is grass around this column, and nothing stands on it. Trees have to be farther away than `near`. @param {number} x @param {number} z @param {number} far @param {number} near @param {number} high */
    isClear(x, z, far, near, high) {
        const { land } = this;
        if (x < MARGIN + 3 || z < MARGIN + 3 || x > land.wide - MARGIN - 3 || z > land.deep - MARGIN - 3 || !land.grove[this.column(x, z)]) return false;
        for (let a = -far; a <= far; a++) {
            for (let c = -far; c <= far; c++) {
                const column = this.column(x + a, z + c), ground = land.ground[column];
                if (!land.grove[column] || land.cells[land.at(x + a, ground, z + c)] !== SOIL || ground + high >= land.high) return false;
                const away = Math.max(Math.abs(a), Math.abs(c));
                for (let up = 1; up <= high; up++) {
                    const kind = land.cells[land.at(x + a, ground + up, z + c)];
                    if (kind !== AIR && kind !== PLANT && (kind !== LEAVES || away < 2) && (kind !== LOG || away <= near)) return false;
                }
            }
        }
        return true;
    }

    /** A tunnel that comes out of the ground, if it can in a slope. */
    * addOpening() {
        const { dice, land, plan } = this;
        const found = [];
        for (const room of plan.rooms) {
            for (let i = 0; i < 240; i++) {
                if (i % 80 === 79) yield;
                const turn = dice.between(0, 6.2832), x = Math.round(room.x), z = Math.round(room.z);
                const depth = land.ground[this.column(room.x, room.z)] - room.y, away = depth * dice.between(0.7, 2.6) + 4;
                const to = { x: Math.round(x + Math.cos(turn) * away), y: 0, z: Math.round(z + Math.sin(turn) * away) };
                if (!this.isClear(to.x, to.z, 4, 2, 5)) continue;
                to.y = land.ground[this.column(to.x, to.z)] + 1;
                // How much the ground falls away from there
                const fall = land.ground[this.column(to.x - Math.cos(turn) * 4, to.z - Math.sin(turn) * 4)] - land.ground[this.column(to.x + Math.cos(turn) * 4, to.z + Math.sin(turn) * 4)];
                const steep = Math.max(0, (to.y - room.y) / away - STEEP);
                found.push({ room, to, turn, worse: away * 0.5 + steep * 60 - Math.min(5, fall) * 4 + (this.isClear(to.x, to.z, 4, 4, 5) ? 0 : 10) + dice.between(0, 8) });
            }
            yield;
        }
        found.sort((a, b) => a.worse - b.worse);
        for (const { room, to } of found.slice(0, 25)) {
            if (!(yield* this.addTunnel(room, to, { width: dice.between(2.1, 3), isWayIn: true, tries: 8 }))) continue;
            // It opens wider than it goes on
            const inner = plan.balls[plan.balls.length - 5], far = Math.hypot(to.x - inner.x, to.z - inner.z) || 1;
            for (const { x, y, z } of [inner, { ...to, y: to.y + 1 }]) plan.balls.push({ x, y, z, wide: dice.between(2.4, 3.8), deep: dice.between(2.4, 3.8), high: dice.between(3, 4.2), low: 1.6, isWayIn: true });
            plan.mouth = { ...to, ahead: { x: (to.x - inner.x) / far, z: (to.z - inner.z) / far } };
            return true;
        }
        return false;
    }

    /** A small spike of thermite in the grass above a room. */
    addSpike() {
        const { dice, land, plan } = this;
        for (const room of [...plan.rooms].sort((a, b) => b.y - a.y)) {
            for (let i = 0; i < 90; i++) {
                const turn = dice.between(0, 7), away = Math.sqrt(dice.roll()) * room.size * 0.55;
                const x = Math.round(room.x + Math.cos(turn) * away), z = Math.round(room.z + Math.sin(turn) * away);
                // Better where no tree is near, if there is such a place
                if (!this.isClear(x, z, 3, i < 40 ? 3 : 2, 6)) continue;
                const here = land.ground[this.column(x, z)];
                if ([[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [-1, -1]].some(([a, c]) => Math.abs(land.ground[this.column(x + a, z + c)] - here) > 1)) continue;
                // Nothing but earth and rock may lie on the way down
                let y = here;
                while (y > room.y + 1 && !land.taboo[land.at(x, y, z)] && land.cells[land.at(x, y, z)] !== AIR && land.cells[land.at(x, y, z)] !== WATER) y--;
                if (y > room.y + 1) continue;
                const height = dice.chance(0.12) ? 4 : dice.whole(2, 3), lean = dice.pick([[1, 0], [-1, 0], [0, 1], [0, -1]]);
                plan.spike = { x, y: here, z, height, lean, ...(dice.chance(0.45) && { side: land.ground[this.column(x - lean[0], z - lean[1])] }) };
                return true;
            }
        }
        return false;
    }

    /** @param {"opening" | "spike" | undefined} sign what shows the cave from above */
    * make(sign) {
        const { dice, plan } = this, { rooms, ways } = SIZES[this.size];
        yield* this.addRooms();
        if (!plan.rooms.length) return 0;
        yield* this.addCircles();
        yield* this.addForks();
        this.addCrack();
        const found = yield* this.addWays();
        // A cave that one can't get into from another one has to show
        const isShown = sign === "opening" ? yield* this.addOpening() : sign === undefined && found > 0 || this.addSpike();
        plan.rooms.sort((a, b) => b.size - a.size);
        return Math.min(1, plan.rooms.length / rooms[0]) + Math.min(1, found / Math.min(2, ways[0])) + (isShown ? 1 : 0);
    }
}

/** Thinks out a cave. Its numbers are short, because it is remembered until it is done. Returns nothing if there is no room for one. @param {Land} land @param {Dice} dice @param {number} size @param {(x: number, z: number) => boolean} [isAlone] whether the middle can be there without being too near to another cave */
export function* makePlan(land, dice, size, isAlone = () => true) {
    const middles = SIZES.map((_, n) => (n > size ? undefined : findMiddle(land, n, isAlone)));
    while (size >= 0 && !middles[size]) size--;
    if (size < 0) return undefined;
    yield;
    const caves = yield* findCaves(land), cover = yield* land.lowest(5), luck = dice.roll();
    const sign = luck < OPENINGS ? "opening" : luck < OPENINGS + SPIKES ? "spike" : undefined;
    let best, most = 0;
    for (let i = 0; i < TRIES && most < 3; i++) {
        // If there is no good way to open it, it is just as good with a spike. And where a big one can't be, perhaps a smaller one can.
        const smaller = Math.max(0, size - Math.floor(i / 5)), middle = middles[smaller];
        if (!middle) continue;
        const planner = new Planner(land, dice, smaller, caves, cover, middle), value = yield* planner.make(sign === "opening" && i >= TRIES / 2 ? "spike" : sign);
        // Of two that are as good the longer one is better
        const long = planner.plan.balls.length / 1000;
        if (value && value + long > most) [best, most] = [planner.plan, value + long];
    }
    return best && JSON.parse(JSON.stringify(best, (_, value) => (typeof value === "number" ? Math.round(value * 100) / 100 : value)));
}
