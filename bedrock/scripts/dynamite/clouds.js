// Smoke or fumes that spread from one spot, stay for a while and then get thinner until they are gone. They fill the open space around the spot, also around corners, but do not get through walls or into water.
import { system, world } from "@minecraft/server";
import { blockAt, playSound, sees, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { add, distance, eyes, floor, middle, SIDES } from "../lib/vectors.js";
import { onBlast } from "./blast.js";
import { isOpen, isWet } from "./matter.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {"smoke" | "sulfur"} Gas */

const CLOUD = "quality_of_life:gas_cloud";
// In ticks, until it is as big as it gets, and from when on it gets thinner
const SPREADING = 15;
const THINNING = 50;
const LARGEST = 8;
/** Most of it stays above the ground, so its middle is higher than the spot it comes from. */
export const LIFT = 0.3;
/** Thinner gas does nothing to anybody. */
export const THICK = 0.4;
/** How long somebody stays dizzy after leaving it, in ticks. */
const NAUSEA = 80;
/** The space around its spot that it can reach. */
const ROOM = 12;
const WIDE = ROOM * 2 + 1;
/** How many blocks of a cloud are looked at again in a tick, because walls can fall. */
const CHECKS = 6;

/** @type {Map<string, Cloud>} */
const clouds = new Map();
/** All clouds of a dimension. @param {Dimension} dimension */
export const cloudsIn = (dimension) => [...clouds.values()].filter((cloud) => cloud.dimension.id === dimension.id);

export class Cloud {
    /** @param {import("@minecraft/server").Entity} entity */
    constructor(entity) {
        this.entity = entity;
        this.dimension = entity.dimension;
        this.spot = floor(entity.location);
        /** @type {Gas} */
        this.gas = entity.getDynamicProperty("gas") === "sulfur" ? "sulfur" : "smoke";
        this.radius = Number(entity.getDynamicProperty("radius") ?? 3);
        this.age = Number(entity.getDynamicProperty("age") ?? 0);
        this.duration = Number(entity.getDynamicProperty("duration") ?? 0);
        /** How long this has been here since it was made or loaded, in ticks. */
        this.seen = 0;
        /** What is known about the space around it: 0 nothing, 1 open, 2 closed */
        this.space = new Uint8Array(WIDE ** 3);
        /** Where gas is. */
        this.gassed = new Uint8Array(WIDE ** 3);
        /** The same as a list. @type {number[]} */
        this.cells = [];
        this.changed = true;
        this.next = 0;
    }

    save() {
        this.entity.setDynamicProperties({ gas: this.gas, radius: this.radius, age: this.age, duration: this.duration });
    }

    /** From 1 down to 0 when it is gone. */
    get thickness() {
        return Math.min(1, Math.max(0, (this.duration - this.age) / THINNING));
    }

    /** @param {Vector3} place @returns {number} -1 if it is too far away */
    indexOf(place) {
        const x = Math.floor(place.x) - this.spot.x + ROOM;
        const y = Math.floor(place.y) - this.spot.y + ROOM;
        const z = Math.floor(place.z) - this.spot.z + ROOM;
        return x < 0 || y < 0 || z < 0 || x >= WIDE || y >= WIDE || z >= WIDE ? -1 : (x * WIDE + y) * WIDE + z;
    }

    /** The corner of a block. @param {number} index @returns {Vector3} */
    placeOf(index) {
        return { x: Math.floor(index / (WIDE * WIDE)) - ROOM + this.spot.x, y: (Math.floor(index / WIDE) % WIDE) - ROOM + this.spot.y, z: (index % WIDE) - ROOM + this.spot.z };
    }

    /** @param {Vector3} place */
    fills(place) {
        return this.gassed[this.indexOf(place)] === 1;
    }

    /** @param {number} index */
    isOpen(index) {
        if (this.space[index] === 0) this.look(index);
        return this.space[index] === 1;
    }

    /** @param {number} index */
    look(index) {
        const block = blockAt(this.dimension, this.placeOf(index));
        const now = block && isOpen(block) ? 1 : 2;
        if (this.space[index] !== 0 && this.space[index] !== now) this.changed = true;
        this.space[index] = now;
    }

    fill() {
        const share = 1 - Math.min(this.age / SPREADING, 1);
        const reach = this.radius * (1 - share ** 3) + 0.3;
        const center = ROOM + 0.5;
        const high = center + this.radius * LIFT;
        const start = this.indexOf(this.spot);
        // If something was put on the spot where it came from, the rest of it is still there. Nothing is filled yet if it was just loaded.
        const before = this.cells.length ? this.cells : STEPS.map((step) => start + step);
        const reached = new Uint8Array(WIDE ** 3);
        const cells = (this.isOpen(start) ? [start] : before.filter((index) => this.isOpen(index)));
        for (const index of cells) reached[index] = 1;
        for (let i = 0; i < cells.length; i++) {
            const from = cells[i] ?? start;
            for (const step of STEPS) {
                const index = from + step;
                if (reached[index] !== 0) continue;
                const x = Math.floor(index / (WIDE * WIDE)) + 0.5 - center;
                const y = (Math.floor(index / WIDE) % WIDE) + 0.5 - high;
                const z = (index % WIDE) + 0.5 - center;
                if (x * x + y * y + z * z >= reach * reach || !this.isOpen(index)) continue;
                reached[index] = 1;
                cells.push(index);
            }
        }
        this.gassed = reached;
        this.cells = cells;
        this.changed = false;
    }

    /** Looks at some blocks again, those of the cloud and those beside them. */
    recheck() {
        for (let i = 0; i < CHECKS && this.cells.length > 0; i++) {
            const index = this.cells[this.next++ % this.cells.length] ?? 0;
            this.look(index);
            const beside = index + (STEPS[i % STEPS.length] ?? 0);
            if (this.gassed[beside] !== 1) this.look(beside);
        }
    }

    /** @param {number} radius @param {number} duration */
    thicken(radius, duration) {
        const left = this.duration - this.age;
        this.radius = Math.min(Math.max(this.radius, radius) + 0.5, LARGEST);
        // It does not have to spread again
        this.age = Math.min(this.age, SPREADING);
        this.duration = Math.max(left, duration) + this.age;
        this.changed = true;
        this.save();
    }

    /** @returns {boolean} whether it is still there */
    tick() {
        if (!this.entity.isValid) return false;
        this.age++;
        this.seen++;
        if (this.age >= this.duration) {
            this.entity.remove();
            return false;
        }
        const spreading = this.age <= SPREADING + 1;
        if (!spreading) this.recheck();
        if (spreading ? this.age % 2 === 0 || this.seen === 1 : this.changed) this.fill();
        if (this.gas === "sulfur" && this.age % 5 === 0 && this.thickness >= THICK) this.makeDizzy();
        if (this.age % 5 === 0) this.stay();
        if (this.age % 20 === 0) this.save();
        if (TESTING) this.entity.nameTag = JSON.stringify({ gas: this.gas, radius: this.radius, cells: this.cells.length, age: this.age, duration: this.duration });
        return true;
    }

    /** Explosions push it, like everything. */
    stay() {
        const home = middle(this.spot);
        if (distance(this.entity.location, home) < 0.1) return;
        this.entity.clearVelocity();
        this.entity.teleport(home);
    }

    makeDizzy() {
        for (const player of this.dimension.getPlayers({ location: middle(this.spot), maxDistance: this.radius * (1 + LIFT) + 3 })) {
            if (player.getGameMode() === "Spectator" || !this.fills(eyes(player))) continue;
            const dizzy = player.getEffect("nausea");
            if (!dizzy || dizzy.duration < NAUSEA - 5) player.addEffect("nausea", NAUSEA);
        }
    }
}
/** To the block beside it, in the numbers of a cloud. */
const STEPS = [WIDE, -WIDE, WIDE * WIDE, -WIDE * WIDE, 1, -1];

/** Lets it out here. In water it comes to nothing. @param {Dimension} dimension @param {Vector3} spot @param {Gas} gas @param {number} radius @param {number} duration in ticks */
export function release(dimension, spot, gas, radius, duration) {
    const opening = findOpening(dimension, floor(spot));
    if (!opening) {
        showParticle(dimension, "quality_of_life:gas_in_water", spot);
        playSound(dimension, "random.fizz", spot, { volume: 0.4, pitch: 1.6 });
        return;
    }
    playSound(dimension, `quality_of_life.gas_cloud.${gas}`, spot, { volume: radius > 5 ? 2 : 1.2, pitch: 0.9 + Math.random() * 0.2 });

    // Many explosions at once should not make many clouds
    const place = middle(opening);
    const near = cloudsIn(dimension).filter((cloud) => cloud.gas === gas && cloud.entity.isValid && distance(middle(cloud.spot), place) < Math.max(cloud.radius, radius) * 0.6 && sees(dimension, middle(cloud.spot), place))
        .sort((a, b) => distance(middle(a.spot), spot) - distance(middle(b.spot), spot))[0];
    if (near) return near.thicken(radius, duration);

    const entity = dimension.spawnEntity(CLOUD, place);
    entity.setDynamicProperties({ gas, radius, age: 0, duration });
    clouds.set(entity.id, new Cloud(entity));
}

/** This spot, or one beside it if something is in the way. @param {Dimension} dimension @param {Vector3} spot */
function findOpening(dimension, spot) {
    const block = blockAt(dimension, spot);
    if (!block || isWet(block)) return undefined;
    for (const way of [{ x: 0, y: 0, z: 0 }, SIDES.up, SIDES.north, SIDES.south, SIDES.west, SIDES.east, SIDES.down]) {
        const place = add(spot, way);
        const open = blockAt(dimension, place);
        if (open && isOpen(open)) return place;
    }
    return undefined;
}

world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (entity.isValid && entity.typeId === CLOUD && !clouds.has(entity.id)) clouds.set(entity.id, new Cloud(entity));
});

every(1, () => {
    for (const [id, cloud] of clouds) if (!cloud.tick()) clouds.delete(id);
});

// Most holes in walls are made by players and explosions, and gas should get through those at once
/** @param {Dimension} dimension @param {Vector3} place */
function lookAgain(dimension, place) {
    for (const cloud of cloudsIn(dimension)) {
        const index = cloud.indexOf(place);
        if (index >= 0) cloud.look(index);
    }
}
world.afterEvents.playerBreakBlock.subscribe(({ block }) => lookAgain(block.dimension, block.location));
world.afterEvents.playerPlaceBlock.subscribe(({ block }) => lookAgain(block.dimension, block.location));
onBlast((blocks, dimension) => {
    if (clouds.size > 0) system.run(() => blocks.forEach((block) => lookAgain(dimension, block.location)));
    return blocks;
});
