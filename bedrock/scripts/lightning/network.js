// Carries lightning and the power of batteries through the copper wires.
import { system, world } from "@minecraft/server";
import { receiverOf } from "../lib/charge.js";
import { blockAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { addStrike } from "./battery.js";
import { charge } from "./coil.js";
import { findFloor, groupContacts, powerGroups } from "./floors.js";
import { crackle, playCrackle } from "./looks.js";
import { findRoute, forget, goOn, groupsOf, placeOf, Search } from "./net.js";
import { BATTERY, beside, COIL, isMetal, isRod, UP, WIRE } from "./parts.js";
import { keepLit, light } from "./wire.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Dimension} Dimension */
/** @typedef {import("./parts.js").Vector3} Vector3 */
/** @typedef {import("./floors.js").Floor} Floor */
/** @typedef {import("./net.js").Place} Place */
/** @typedef {import("./net.js").Spot} Spot */

/** How long lightning lights a wire. */
const GLOW = 8;
/** Lightning goes one block per tick, but faster if it would be on its way longer than this. */
const LONGEST_TRAVEL = 40;
/** A floor that is struck stays electrified for half a minute. */
const STRUCK_FLOOR = 600;
/** Lightning can be heard on its way, but not in every block. */
const SOUND_EVERY = 4;
/** Where lightning is on its way, for the case that the world is closed right then. */
const ON_ITS_WAY = "quality_of_life:lightning";

// Lightning on its way

class Pulse {
    /** @param {Place} start */
    constructor(start) {
        this.start = start;
        /** Runs ahead, because how fast lightning is depends on how far it goes. */
        this.scout = new Search(start, true);
        this.search = new Search(start);
        /** How many blocks it has come. */
        this.steps = 0;
        this.age = 0;
    }

    /** Returns whether it still is on its way. */
    tick() {
        this.scout.run();
        const sounds = this.age++ % SOUND_EVERY === 0, due = this.age * Math.ceil(this.scout.length / LONGEST_TRAVEL);
        // While the scout is still on its way, it can be behind, but it catches up
        for (let i = 0; this.steps < Math.min(due, this.scout.finished) && !this.search.isDone; i++) {
            const { at } = this.search.spots[this.search.done].place;
            if (i === 0 && sounds) playCrackle(this.start.dimension, { x: at.x + 0.5, y: at.y + 0.5, z: at.z + 0.5 }, 0.4);
            this.advance();
        }
        return !this.search.isDone;
    }

    finish() {
        while (!this.search.isDone) this.advance();
    }

    advance() {
        const { dimension } = this.start;
        this.steps++;
        /** @type {Vector3[]} */
        const contacts = [];
        for (const { place: { at } } of this.search.advance()) {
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

/** @param {Block} start */
function addPulse(start) {
    pulses.push(new Pulse(placeOf(start)));
    remember();
}

/** Writes down where lightning is on its way. */
function remember() {
    const starts = pulses.map(({ start: { id, at: { x, y, z } } }) => [id, x, y, z]);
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
    else if (type === WIRE || isRod(type)) addPulse(block);
    else if (!chargeReceiver(block)) {
        // Lightning from the sky comes down on something solid, and the wire lies on top of that
        const above = beside(block, UP);
        if (above && (above.typeId === WIRE || isRod(above.typeId))) addPulse(above);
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
        if (block && (block.typeId === WIRE || isRod(block.typeId))) addPulse(block);
        return !block;
    });
});

every(1, () => {
    const before = pulses.length;
    if (before) pulses = pulses.filter((pulse) => pulse.tick());
    if (pulses.length !== before) remember();
    goOn();
});
every(200, () => {
    if (!pulses.length) forget();
});
// The blocks around a player who leaves can be gone soon
world.afterEvents.playerLeave.subscribe(finishAll);

// Batteries and coils

/** Lets the wires on the way to a spot glow. @param {Spot | undefined} spot @param {number} ticks @param {Set<Spot>} done */
function lightWay(spot, ticks, done) {
    for (; spot?.from && !done.has(spot); spot = spot.from) {
        done.add(spot);
        keepLit(spot.place, ticks);
    }
}

/**
 * Lets a battery power all floors it reaches, for that many ticks. If two batteries reach a floor, only the first one pays.
 * @param {Block} battery @param {number} ticks @param {{reached: Set<Place>, paid: Set<Floor>}} round what the batteries before it reached and paid for in this tick
 * @returns {number} for how many floors it has to pay
 */
export function powerFloors(battery, ticks, round) {
    const { dimension } = battery;
    const route = findRoute(battery);
    const contacts = route?.contacts.filter(({ place }) => !round.reached.has(place));
    if (!route || !contacts?.length) return 0;
    for (const { place } of contacts) round.reached.add(place);
    const isNew = new Set(contacts.map(({ place }) => place.at));
    if (!powerGroups(dimension, groupsOf(dimension, route).map((group) => group.filter((at) => isNew.has(at))).filter((group) => group.length), ticks)) return 0;
    /** @type {Set<Floor>} */
    const paid = new Set();
    /** @type {Set<Spot>} */
    const way = new Set();
    for (const contact of contacts) {
        const floor = findFloor(dimension, contact.place.at);
        if (!floor || (round.paid.has(floor) && !paid.has(floor))) continue;
        round.paid.add(floor);
        paid.add(floor);
        lightWay(contact, ticks, way);
    }
    return paid.size;
}

/** Lets a battery or a coil charge what it reaches, the nearest first. @param {Block} start @param {number} most @param {number} ticks how long the wires glow @param {(block: Block) => boolean} charger @returns {number} how many it has to pay for */
function chargeNearest(start, most, ticks, charger) {
    // What is about to be struck gets its charge for nothing, so first it has to be known what that is
    if (pulses.some(({ scout }) => !scout.isDone)) return 0;
    let charged = 0;
    /** @type {Set<Spot>} */
    const way = new Set();
    for (const { place, from } of findRoute(start)?.ends ?? []) {
        if (charged >= most) break;
        const block = blockAt(place.dimension, place.at);
        if (!block || pulses.some(({ scout }) => scout.reached.has(place)) || !charger(block)) continue;
        charged++;
        lightWay(from, ticks, way);
    }
    return charged;
}

/** Lets a battery charge the tesla coils it reaches. @param {Block} battery @param {number} most how many it has enough charge for @param {number} ticks how long the wires glow */
export const chargeCoils = (battery, most, ticks) => chargeNearest(battery, most, ticks, (block) => block.typeId === COIL && charge(block));
/** Lets a tesla coil charge the nearest hammer it reaches that wants it. @param {Block} coil @param {number} ticks how long the wires glow */
export const chargeHammer = (coil, ticks) => chargeNearest(coil, 1, ticks, (block) => block.typeId !== COIL && block.typeId !== BATTERY && chargeReceiver(block)) > 0;
