// What is connected to what. Everything on the same wires shares what is known about them, and a block is only looked at again if something changed there.
import { system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { groupContacts } from "./floors.js";
import { ALL_WAYS, AROUND, BATTERY, COIL, connects, facingOf, isMetal, isPart, isReceiver, isRod, LEVER, letsThrough, placeKey, RESISTOR, WIRE } from "./parts.js";
import { findDown, findUp } from "./wire.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Dimension} Dimension */
/** @typedef {import("./parts.js").Vector3} Vector3 */
/** @typedef {import("./parts.js").Way} Way */
/**
 * @typedef {{dimension: Dimension, id: string, at: Vector3, key: string, type: string | undefined, through: boolean, next: Place[] | undefined}} Place What is known about a block.
 * id: of the dimension. type: empty if nothing is loaded there, and undefined if nobody has looked yet. through: whether lightning goes on from here. next: where it can go, if somebody had to know that.
 */
/** @typedef {{place: Place, from: Spot | undefined, step: number}} Spot A block that lightning reached, the one before it on the way there, and how many blocks there were before it. */
/** @typedef {{reached: Set<Place>, contacts: Spot[], ends: Spot[], groups: Vector3[][], groupedAt: number}} Found contacts: where it touches metal. ends: everything else but wires. groups: the contacts, sorted by floors. */
/** @typedef {{start: Place, found: Found | undefined, search: Search | undefined, isOld: boolean, askedAt: number, lookedAt: number}} Route What a battery or a coil reaches. search: as long as it isn't done, the one before still counts. */

/** The most blocks that one strike or one battery reaches. */
const MOST_BLOCKS = 4096;
/** How much can be done in one tick. Searches that need more go on in the next one. A whole net of the most blocks still takes less time than lightning is on its way through it. */
const MOST_WORK = 1024;
/** So many blocks a search always gets in a tick, so that small nets don't wait for a huge one. */
const LEAST = 32;
/** So much more work it is to look at a block than to go past one that is known. */
const LOOK = 8;
/** These tell when something changes. */
const TELLS = new Set([WIRE, RESISTOR, COIL, BATTERY]);
/** All the others don't, and nobody tells when more of the world is loaded. So places like that are looked at again after this time. */
const TRUST = 40;
/** And so is everything else, in case something changed without any block being told, but only a few of them in each tick. */
const AGAIN_PER_TICK = 2;
/** What nobody has asked for that long is forgotten. */
const FORGET = 100;

/** @type {Map<string, Place>} */
const places = new Map();
/** Those where something has changed. @type {Set<Place>} */
const changed = new Set();
/** Those where something can change without anybody telling: switches, rods and hammers, and the edge of what is loaded. @type {Set<Place>} */
const silent = new Set();
/** @type {Map<Place, Route>} */
const routes = new Map();

/** @param {Dimension} dimension @param {string} id @param {Vector3} at @returns {Place} */
function getPlace(dimension, id, at) {
    const key = placeKey({ id }, at);
    let place = places.get(key);
    if (!place) places.set(key, place = { dimension, id, at, key, type: undefined, through: false, next: undefined });
    return place;
}
/** @param {Block} block */
export const placeOf = ({ dimension, location }) => getPlace(dimension, dimension.id, location);

const COLUMNS = [{ x: 0, z: 0 }, ...AROUND];
/** Something has changed at a block that can make a difference for lightning there, or at the blocks around it. @param {Block} block */
export function noteChange({ dimension, location: { x, y, z } }) {
    if (!places.size) return;
    const { id } = dimension;
    for (const column of COLUMNS) {
        for (const higher of [-1, 0, 1]) {
            const place = places.get(placeKey({ id }, { x: x + column.x, y: y + higher, z: z + column.z }));
            if (place?.type !== undefined) changed.add(place);
        }
    }
}

// Looking at blocks

let work = 0, workedAt = 0;
function hasTime() {
    if (workedAt !== system.currentTick) {
        workedAt = system.currentTick;
        work = 0;
    }
    return work < MOST_WORK;
}

/**
 * Whether lightning that is in a block can go to the one next to it on that way. Wires decide about their own connections, so that it only goes where they lead.
 * @param {Block} from not a wire @param {Block} to @param {Way} way
 */
function isConnected(from, to, way) {
    const type = from.typeId, next = to.typeId;
    if (next === WIRE) return connects(from, way.back);
    if (type === LEVER || type === RESISTOR || next === LEVER || next === RESISTOR) return isPart(from, way) && isPart(to, way);
    // Without a wire a tesla coil or a rod charges a hammer that stands beside it
    if (isReceiver(to)) return type === COIL || isRod(type);
    // A battery powers the floor and charges the coil that it touches, and a rod leads into what it is mounted on
    return (type === BATTERY && (isMetal(next) || next === COIL)) || (isRod(type) && facingOf(from) === way.back && (next === COIL || next === BATTERY));
}

/** Everywhere that lightning can go from a block. @param {Place} place @param {Block} block */
function findNext(place, block) {
    const { dimension, id, at } = place;
    /** @type {Place[]} */
    const next = [];
    /** @param {Way} way @param {number} higher */
    const beyond = (way, higher) => ({ x: at.x + way.x, y: at.y + way.y + higher, z: at.z + way.z });
    /** @param {Way} way @param {number} higher */
    const isWire = (way, higher) => blockAt(dimension, beyond(way, higher))?.typeId === WIRE;
    /** @param {Way} way @param {number} higher */
    const add = (way, higher) => void next.push(getPlace(dimension, id, beyond(way, higher)));
    // A wire knows itself where it leads
    const sides = block.typeId === WIRE ? /** @type {Record<string, unknown>} */ (block.permutation.getAllStates()) : undefined;
    for (const way of ALL_WAYS) {
        const level = way.axis !== "y";
        if (sides && level && sides[`quality_of_life:${way.name}`] === "none") continue;
        const other = blockAt(dimension, beyond(way, 0));
        if (!other) silent.add(place);
        if (other && (sides ? connects(other, way) : isConnected(block, other, way))) add(way, 0);
        if (!sides || !level) continue;
        if (isWire(way, 1) && findUp(block, way)) add(way, 1);
        if (isWire(way, -1) && findDown(block, way)) add(way, -1);
    }
    return next;
}

/** @param {Place} place @param {boolean} isStart whether it starts here, so that it goes on even if nothing else gets through */
function look(place, isStart) {
    work += LOOK;
    const block = blockAt(place.dimension, place.at);
    place.type = block?.typeId ?? "";
    // What lies below a wire is told by the wire
    if (TELLS.has(place.type) || isMetal(place.type)) silent.delete(place);
    else silent.add(place);
    place.through = block !== undefined && letsThrough(block);
    place.next = !isStart && !place.through ? undefined : block ? findNext(place, block) : [];
}

/** Looks at a block that is known already. If it is different now, everybody who reaches it has to search again. @param {Place} place */
function lookAgain(place, isStart = place.next !== undefined) {
    changed.delete(place);
    const { type, through, next } = place;
    look(place, isStart);
    if (type === undefined || (place.type === type && place.through === through && (!next || !differ(next, place.next ?? [])))) return;
    for (const route of routes.values()) if ((route.search ?? route.found)?.reached.has(place)) route.isOld = true;
}

/** @param {Place[]} some @param {Place[]} others */
const differ = (some, others) => some.length !== others.length || some.some((place, i) => place !== others[i]);

function lookAtChanged() {
    for (const place of changed) {
        if (!hasTime()) return;
        lookAgain(place);
    }
}

// Searching

/** Follows the connections away from a block, the nearest first. */
export class Search {
    /** @param {Place} start @param {boolean} [isSure] whether it looks again at everything that doesn't tell when it changes */
    constructor(start, isSure = false) {
        /** @type {Spot[]} */
        this.spots = [{ place: start, from: undefined, step: 0 }];
        this.reached = new Set([start]);
        this.isSure = isSure;
        /** From how many of them it has gone on. */
        this.done = 0;
    }

    get isDone() {
        return this.done === this.spots.length;
    }

    /** How many steps it is to the farthest block, as far as that is known. */
    get length() {
        return this.spots[this.spots.length - 1].step + 1;
    }

    /** It has gone on from all blocks that are fewer steps away than this. */
    get finished() {
        return this.isDone ? Infinity : this.spots[this.done].step;
    }

    /** Goes on with the next block. */
    goOn() {
        const spot = this.spots[this.done++], { place } = spot, isStart = !spot.from;
        work++;
        if (place.type === undefined || (isStart && !place.next) || changed.has(place) || (this.isSure && (silent.has(place) || !TELLS.has(place.type)))) lookAgain(place, isStart || place.next !== undefined);
        if (!isStart && !place.through) return;
        for (const next of place.next ?? []) {
            if (this.reached.has(next)) continue;
            if (this.spots.length >= MOST_BLOCKS) return;
            this.reached.add(next);
            this.spots.push({ place: next, from: spot, step: spot.step + 1 });
        }
    }

    /** Goes on as long as there is time in this tick. Returns whether it is done. */
    run() {
        for (let i = 0; !this.isDone && (i < LEAST || hasTime()); i++) this.goOn();
        return this.isDone;
    }

    /** Goes one step further with all blocks at once, and returns those where it was until now. */
    advance() {
        const from = this.done, to = this.spots.length;
        while (this.done < to) this.goOn();
        return this.spots.slice(from, to);
    }
}
/** @param {Route} route */
function search(route) {
    if (!route.search && route.isOld) {
        route.search = new Search(route.start);
        route.isOld = false;
    }
    if (!route.search?.run()) return;
    const { reached, spots } = route.search, [, ...others] = spots;
    const isContact = (/** @type {Spot} */ { place }) => isMetal(place.type ?? "");
    route.found = { reached, contacts: others.filter(isContact), ends: others.filter((spot) => spot.place.type !== WIRE && !isContact(spot)), groups: [], groupedAt: -Infinity };
    route.search = undefined;
}

/** Everything that is connected to a block, as far as it is known yet. @param {Block} block */
export function findRoute(block) {
    const start = placeOf(block), now = system.currentTick;
    let route = routes.get(start);
    if (!route) routes.set(start, route = { start, found: undefined, search: new Search(start), isOld: false, askedAt: now, lookedAt: now });
    else if (now - route.lookedAt >= TRUST) {
        route.lookedAt = now;
        lookAgain(start);
    }
    route.askedAt = now;
    lookAtChanged();
    search(route);
    return route.found;
}

/** The places where a route touches metal, sorted by floors. Nobody tells when a floor changes. @param {Dimension} dimension @param {Found} found */
export function groupsOf(dimension, found) {
    const now = system.currentTick;
    if (now - found.groupedAt >= TRUST + found.reached.size / 4) {
        found.groups = groupContacts(dimension, found.contacts.map(({ place }) => place.at));
        found.groupedAt = now;
    }
    return found.groups;
}

// What goes on all the time

let round = places.values(), roundAt = 0;
/** Goes on with what didn't get done in the ticks before, and looks at a few blocks again. Called in every tick. */
export function goOn() {
    if (!routes.size) return;
    if (system.currentTick % TRUST === 0) for (const place of silent) changed.add(place);
    lookAtChanged();
    for (const route of routes.values()) if (route.search || route.isOld) search(route);
    for (let i = 0; i < AGAIN_PER_TICK; i++) {
        const { done, value } = round.next();
        if (!done && value.type !== undefined) lookAgain(value);
        if (!done) continue;
        if (system.currentTick - roundAt < TRUST) return;
        round = places.values();
        roundAt = system.currentTick;
    }
}

let known = 0;
/** Forgets what nobody needs any more. Must not be called while lightning is on its way. */
export function forget() {
    const count = routes.size;
    for (const [start, { askedAt }] of routes) if (system.currentTick - askedAt > FORGET) routes.delete(start);
    if (routes.size === count && places.size === known) return;
    /** @type {Set<Place>} */
    const used = new Set();
    for (const { found, search } of routes.values()) for (const one of [found, search]) one?.reached.forEach((place) => used.add(place));
    const beside = new Set([...used].flatMap((place) => place.next ?? []));
    for (const [key, place] of places) {
        if (used.has(place)) continue;
        if (beside.has(place)) Object.assign(place, { type: undefined, through: false, next: undefined });
        else places.delete(key);
        changed.delete(place);
        silent.delete(place);
    }
    known = places.size;
}
