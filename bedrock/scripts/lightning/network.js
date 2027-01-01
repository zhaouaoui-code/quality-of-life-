// Carries lightning and the power of batteries through the copper wires.
import { system, world } from "@minecraft/server";
import { receiverOf } from "../lib/charge.js";
import { blockAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { addStrike } from "./battery.js";
import { charge } from "./coil.js";
import { findFloor, groupContacts, powerGroups } from "./floors.js";
import { crackle, playCrackle } from "./looks.js";
import { ALL_WAYS, BATTERY, beside, COIL, connects, facingOf, isMetal, isPart, isReceiver, isRod, LEVER, letsThrough, placeKey, RESISTOR, stateOf, UP, WIRE } from "./parts.js";
import { countChanges, findDown, findUp, light } from "./wire.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Dimension} Dimension */
/** @typedef {import("./parts.js").Vector3} Vector3 */
/** @typedef {import("./parts.js").Way} Way */
/** @typedef {import("./floors.js").Floor} Floor */
/** @typedef {{at: Vector3, key: string, from: Spot | undefined}} Spot A block that lightning reached, and the one before it on the way there. */

/** How long lightning lights a wire. */
const GLOW = 8;
/** The most blocks that one strike or one battery reaches. */
const MOST_BLOCKS = 4096;
/** Lightning goes one block per tick, but faster if it would be on its way longer than this. */
const LONGEST_TRAVEL = 40;
/** A floor that is struck stays electrified for half a minute. */
const STRUCK_FLOOR = 600;
/** Lightning can be heard on its way, but not in every block. */
const SOUND_EVERY = 4;
/** How long a way through the wires counts without looking again, if nothing changed at a wire. Long ones take more time to look at, so they count for longer: one more tick for every four blocks. */
const TRUST = 40;
/** Where lightning is on its way, for the case that the world is closed right then. */
const ON_ITS_WAY = "quality_of_life:lightning";

/**
 * Whether lightning that is in a block can go to the one next to it on that way. Wires decide about their own connections, so that it only goes where they lead.
 * @param {Block} from @param {Block} to @param {Way} way
 */
function isConnected(from, to, way) {
    const type = from.typeId, next = to.typeId;
    if (type === WIRE) return connects(to, way);
    if (next === WIRE) return connects(from, way.back);
    if (type === LEVER || type === RESISTOR || next === LEVER || next === RESISTOR) return isPart(from, way) && isPart(to, way);
    // Without a wire a tesla coil or a rod charges a hammer that stands beside it
    if (isReceiver(to)) return type === COIL || isRod(type);
    // A battery powers the floor and charges the coil that it touches, and a rod leads into what it is mounted on
    return (type === BATTERY && (isMetal(next) || next === COIL)) || (isRod(type) && facingOf(from) === way.back && (next === COIL || next === BATTERY));
}

/** Follows the connections away from a block, one block further with every step. */
class Search {
    /** @param {Dimension} dimension @param {Vector3} start */
    constructor(dimension, start) {
        this.dimension = dimension;
        const first = { at: start, key: placeKey(dimension, start), from: undefined };
        /** Everything that was reached. @type {Map<string, Spot>} */
        this.reached = new Map([[first.key, first]]);
        /** @type {Spot[]} */
        this.next = [first];
    }

    /** Returns the blocks it is at now, and finds those that come after them. */
    advance() {
        const now = this.next;
        this.next = [];
        for (const spot of now) {
            const block = blockAt(this.dimension, spot.at);
            if (block && (!spot.from || letsThrough(block))) this.spread(block, spot);
        }
        return now;
    }

    /** @param {Block} block @param {Spot} spot */
    spread(block, spot) {
        const isWire = block.typeId === WIRE;
        for (const way of ALL_WAYS) {
            const level = way.axis !== "y";
            // A wire knows itself where it leads
            if (isWire && level && stateOf(block, `quality_of_life:${way.name}`) === "none") continue;
            const other = beside(block, way);
            if (other && isConnected(block, other, way)) this.reach(other, spot);
            if (isWire && level) {
                for (const step of [findUp(block, way), findDown(block, way)]) if (step) this.reach(step, spot);
            }
        }
    }

    /** @param {Block} block @param {Spot} from */
    reach(block, from) {
        const at = block.location, key = placeKey(this.dimension, at);
        if (this.reached.size >= MOST_BLOCKS || this.reached.has(key)) return;
        const spot = { at, key, from };
        this.reached.set(key, spot);
        this.next.push(spot);
    }
}

// Lightning on its way

class Pulse {
    /** @param {Dimension} dimension @param {Vector3} start */
    constructor(dimension, start) {
        const way = new Search(dimension, start);
        let length = 0;
        while (way.next.length) {
            way.advance();
            length++;
        }
        this.start = start;
        /** Everything it will have reached in the end. */
        this.targets = way.reached;
        this.search = new Search(dimension, start);
        this.blocksPerTick = Math.ceil(length / LONGEST_TRAVEL);
        this.age = 0;
    }

    /** Returns whether it still is on its way. */
    tick() {
        for (let i = 0; i < this.blocksPerTick && this.search.next.length; i++) {
            const at = this.search.next[0].at;
            if (i === 0 && this.age++ % SOUND_EVERY === 0) playCrackle(this.search.dimension, { x: at.x + 0.5, y: at.y + 0.5, z: at.z + 0.5 }, 0.4);
            this.advance();
        }
        return this.search.next.length > 0;
    }

    finish() {
        while (this.search.next.length) this.advance();
    }

    advance() {
        const { dimension } = this.search;
        /** @type {Vector3[]} */
        const contacts = [];
        for (const { at } of this.search.advance()) {
            const block = blockAt(dimension, at);
            if (!block) continue;
            const type = block.typeId;
            if (type === COIL) charge(block);
            else if (type === BATTERY) addStrike(block);
            else if (isMetal(type)) contacts.push(at);
            else if (type === WIRE) light(block, GLOW);
            else chargeReceiver(block);
        }
        if (contacts.length && powerGroups(dimension, groupContacts(dimension, contacts), STRUCK_FLOOR) > 0) crackle(dimension, contacts[0]);
    }
}

/** @type {Pulse[]} */
let pulses = [];

/** @param {Block} block */
function chargeReceiver(block) {
    const receiver = receiverOf(block);
    if (!receiver?.wants(block)) return false;
    receiver.take(block);
    return true;
}

/** @param {Dimension} dimension @param {Vector3} start */
function addPulse(dimension, start) {
    pulses.push(new Pulse(dimension, start));
    remember();
}

/** Writes down where lightning is on its way. */
function remember() {
    const starts = pulses.map(({ search, start }) => [search.dimension.id, start.x, start.y, start.z]);
    world.setDynamicProperty(ON_ITS_WAY, starts.length ? JSON.stringify(starts.slice(0, 100)) : undefined);
}

/** Lets all lightning that is on its way arrive now. */
function finishAll() {
    if (!pulses.length) return;
    for (const pulse of pulses) pulse.finish();
    pulses = [];
    remember();
}

/** Lightning hits this block. Nothing happens unless it is a rod, wire, coil, battery or hammer, or has one of them on it. @param {Block} block */
export function strike(block) {
    const type = block.typeId;
    if (type === COIL) charge(block);
    else if (type === BATTERY) addStrike(block);
    else if (type === WIRE || isRod(type)) addPulse(block.dimension, block.location);
    else if (!chargeReceiver(block)) {
        // Lightning from the sky comes down on something solid, and the wire lies on top of that
        const above = beside(block, UP);
        if (above && (above.typeId === WIRE || isRod(above.typeId))) addPulse(above.dimension, above.location);
        else if (above) chargeReceiver(above);
    }
}

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid || entity.typeId !== "minecraft:lightning_bolt") return;
    const { x, y, z } = entity.location;
    // It stands on what it strikes
    const block = blockAt(entity.dimension, { x, y: y - 1e-4, z });
    if (block) strike(block);
});

/** Lightning that was on its way when the world was closed starts again. @type {[string, number, number, number][]} */
let waiting = [];
export function recall() {
    const saved = world.getDynamicProperty(ON_ITS_WAY);
    pulses = [];
    waiting = typeof saved === "string" ? JSON.parse(saved) : [];
}
world.afterEvents.worldLoad.subscribe(recall);
every(20, () => {
    if (!waiting.length) return;
    waiting = waiting.filter(([dimension, x, y, z]) => {
        const block = blockAt(world.getDimension(dimension), { x, y, z });
        if (block && (block.typeId === WIRE || isRod(block.typeId))) addPulse(block.dimension, block.location);
        return !block;
    });
});

every(1, () => {
    if (!pulses.length) return;
    const before = pulses.length;
    pulses = pulses.filter((pulse) => pulse.tick());
    if (pulses.length !== before) remember();
});
// The blocks around a player who leaves can be gone soon
world.afterEvents.playerLeave.subscribe(finishAll);

// Batteries and coils

/** @typedef {{seen: number, changes: number, spots: Spot[], contacts: Spot[], groups: Vector3[][]}} Route */
/** What batteries and coils reach. @type {Map<string, Route>} */
const routes = new Map();

/** Everything that is connected to a block, the nearest first. @param {Block} block */
function findRoute(block) {
    const key = placeKey(block.dimension, block.location), now = system.currentTick;
    let route = routes.get(key);
    if (!route || route.changes !== countChanges() || now - route.seen >= TRUST + route.spots.length / 4) {
        const search = new Search(block.dimension, block.location);
        while (search.next.length) search.advance();
        const spots = [...search.reached.values()].slice(1);
        const contacts = spots.filter(({ at }) => isMetal(blockAt(block.dimension, at)?.typeId ?? ""));
        route = { seen: now, changes: countChanges(), spots, contacts, groups: groupContacts(block.dimension, contacts.map(({ at }) => at)) };
        routes.set(key, route);
    }
    return route;
}
every(400, () => {
    for (const [key, { seen }] of routes) if (system.currentTick - seen > TRUST + MOST_BLOCKS / 4) routes.delete(key);
});

/** Lets the wires on the way to a spot glow. @param {Dimension} dimension @param {Spot | undefined} spot @param {number} ticks @param {Set<Spot>} done */
function lightWay(dimension, spot, ticks, done) {
    for (; spot?.from && !done.has(spot); spot = spot.from) {
        done.add(spot);
        const block = blockAt(dimension, spot.at);
        if (block) light(block, ticks);
    }
}

/**
 * Lets a battery power all floors it reaches, for that many ticks. If two batteries reach a floor, only the first one pays.
 * @param {Block} battery @param {number} ticks @param {{reached: Set<string>, paid: Set<Floor>}} round what the batteries before it reached and paid for in this tick
 * @returns {number} for how many floors it has to pay
 */
export function powerFloors(battery, ticks, round) {
    const { dimension } = battery;
    const route = findRoute(battery);
    const contacts = route.contacts.filter(({ key }) => !round.reached.has(key));
    for (const { key } of route.contacts) round.reached.add(key);
    if (!contacts.length) return 0;
    const isNew = new Set(contacts.map(({ at }) => at));
    if (!powerGroups(dimension, route.groups.map((group) => group.filter((at) => isNew.has(at))).filter((group) => group.length), ticks)) return 0;
    /** @type {Set<Floor>} */
    const paid = new Set();
    /** @type {Set<Spot>} */
    const way = new Set();
    for (const contact of contacts) {
        const floor = findFloor(dimension, contact.at);
        if (!floor || (round.paid.has(floor) && !paid.has(floor))) continue;
        round.paid.add(floor);
        paid.add(floor);
        lightWay(dimension, contact, ticks, way);
    }
    return paid.size;
}

/** Lets a battery or a coil charge what it reaches, the nearest first. @param {Block} start @param {number} most @param {number} ticks how long the wires glow @param {(block: Block) => boolean} charger @returns {number} how many it has to pay for */
function chargeNearest(start, most, ticks, charger) {
    const { dimension } = start;
    let charged = 0;
    /** @type {Set<Spot>} */
    const way = new Set();
    for (const spot of findRoute(start).spots) {
        if (charged >= most) break;
        const block = blockAt(dimension, spot.at);
        // What is about to be struck gets its charge for nothing
        if (!block || pulses.some((pulse) => pulse.targets.has(spot.key)) || !charger(block)) continue;
        charged++;
        lightWay(dimension, spot.from, ticks, way);
    }
    return charged;
}

/** Lets a battery charge the tesla coils it reaches. @param {Block} battery @param {number} most how many it has enough charge for @param {number} ticks how long the wires glow */
export const chargeCoils = (battery, most, ticks) => chargeNearest(battery, most, ticks, (block) => block.typeId === COIL && charge(block));
/** Lets a tesla coil charge the nearest hammer it reaches that wants it. @param {Block} coil @param {number} ticks how long the wires glow */
export const chargeHammer = (coil, ticks) => chargeNearest(coil, 1, ticks, (block) => block.typeId !== COIL && block.typeId !== BATTERY && chargeReceiver(block)) > 0;
