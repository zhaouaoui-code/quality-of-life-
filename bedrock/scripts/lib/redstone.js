// What blocks of our own hear of redstone. Whenever such a block changes, the game joins it to the redstone beside it anew. Until then its power is given as 0, and nobody tells when it becomes something else.
// And if land with redstone on it is unloaded just then, its power stays as it was until the block changes again. So everything here also looks at what is beside a block.
import { system } from "@minecraft/server";
import { blockAt } from "./places.js";
import { every } from "./ticks.js";
import { key } from "./vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{other: Block, way: string}} Neighbor A block and on which side it is. */

/** These only give power to what is in front of them. */
const GIVES_AHEAD = /(repeater|comparator|observer)$/;
/** These use power or lead it past, and only the game knows whether the block beside them gets some of it. */
const IS_UNSURE = /(redstone_wire|door|gate|lamp|piston|dispenser|dropper|hopper|golden_rail|activator_rail|tnt|noteblock|bell|bulb|crafter|command_block|structure_block|_shelf|head|skull|lightning_rod|dripleaf)$|^(?!minecraft:)/;

/** @param {Block} block */
export const hasPower = (block) => (block.getRedstonePower() ?? 0) > 0;

/** These give it to everything around them. A stone with power doesn't always: beside a block of redstone it has some too. */
const IS_SOURCE = /(redstone_block|lever|button|pressure_plate|redstone_torch|daylight_detector|daylight_detector_inverted|trapped_chest|target|lectern|sculk_sensor|detector_rail|tripwire_hook)$/;
/** @type {Record<string, import("@minecraft/server").Vector3>} */
const STEPS = { down: { x: 0, y: -1, z: 0 }, up: { x: 0, y: 1, z: 0 }, north: { x: 0, y: 0, z: -1 }, south: { x: 0, y: 0, z: 1 }, west: { x: -1, y: 0, z: 0 }, east: { x: 1, y: 0, z: 0 } };
/** @type {Record<string, string>} */
const OPPOSITE = { down: "up", up: "down", north: "south", south: "north", west: "east", east: "west" };
/** What the numbers of `facing_direction` mean. */
const FACINGS = Object.keys(STEPS);

/** What is at the six sides of a block. @param {Block} block @returns {Neighbor[]} */
export const around = ({ dimension, location: { x, y, z } }) => Object.entries(STEPS).flatMap(([way, step]) => {
    const other = blockAt(dimension, { x: x + step.x, y: y + step.y, z: z + step.z });
    return other ? [{ other, way }] : [];
});

/** @param {Neighbor} neighbor */
const looksAtUs = ({ other: { permutation }, way }) => (permutation.getState("minecraft:cardinal_direction") ?? permutation.getState("minecraft:facing_direction")) === way;

/** Whether a stone with this at one of its sides gives power to everything around it. @param {Neighbor} neighbor */
function charges(neighbor) {
    const { other: { permutation, typeId }, way } = neighbor;
    if (GIVES_AHEAD.test(typeId)) return looksAtUs(neighbor);
    if (typeId.endsWith("redstone_torch")) return way === "down";
    if (/(redstone_wire|pressure_plate)$/.test(typeId)) return way === "up";
    if (typeId === "minecraft:lever") return String(permutation.getState("lever_direction")).startsWith(way);
    return typeId.endsWith("_button") && (permutation.getState("minecraft:block_face") ?? FACINGS[Number(permutation.getState("facing_direction"))]) === way;
}

/** Whether the power of a neighbor reaches us for sure. @param {Neighbor} neighbor */
function gives(neighbor) {
    const { other, way } = neighbor, { typeId } = other;
    if (IS_UNSURE.test(typeId)) return false;
    if (GIVES_AHEAD.test(typeId)) return looksAtUs(neighbor);
    // A torch gives nothing to what it stands on
    if (IS_SOURCE.test(typeId)) return !(way === "up" && typeId.endsWith("redstone_torch"));
    const others = around(other).filter((beside) => beside.way !== OPPOSITE[way]), chargers = others.filter(charges);
    // A stone keeps the power of a lever for a moment after that is off
    return chargers.some((charger) => hasPower(charger.other)) || (chargers.length > 0 && !others.some((beside) => hasPower(beside.other)));
}

/** Whether a neighbor can have been the one that gave power a moment ago. @param {Neighbor} neighbor */
const mayGive = (neighbor) => neighbor.other.typeId === "minecraft:redstone_wire" || gives(neighbor);

const JOINS_IN = 3, WATCH_FOR = 12;

/** A name for the place of a block. @param {Block} block */
export const nameOf = ({ dimension, location }) => `${dimension.id} ${key(location)}`;

/**
 * Looks at the signal of blocks in every tick for a moment after they have changed or something beside them has, so that they don't miss a quick one.
 * Those with a signal are looked at all the time, because nobody may tell when it is gone.
 */
export class Watch {
    /** @param {(block: Block) => void} check whether the signal has changed @param {(block: Block) => boolean} isOn Something else may have taken the place of the block meanwhile. */
    constructor(check, isOn) {
        this.check = check;
        this.isOn = isOn;
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3}>} */
        this.on = new Map();
        every(2, () => {
            for (const [name, { dimension, location }] of [...this.on]) {
                const block = blockAt(dimension, location);
                if (block && isOn(block)) this.look(block);
                else this.on.delete(name);
            }
        });
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3, joined: number, until: number}>} */
        this.blocks = new Map();
        this.isLooking = false;
        this.isTold = false;
    }

    /** @param {Block} block */
    look(block) {
        this.check(block);
        if (this.isOn(block)) this.on.set(nameOf(block), { dimension: block.dimension, location: block.location });
    }

    /** When the game tells about a signal. That of a very quick one comes when it is over already, which matters as long as nobody has looked. @param {Block} block @param {number} power */
    hear(block, power) {
        this.isTold = power > 0 && !this.blocks.has(nameOf(block));
        this.start(block);
        this.isTold = false;
    }

    /** @param {Block} block @param {boolean} [hasChanged] whether the block itself has changed just now */
    start(block, hasChanged = false) {
        const { dimension, location } = block, name = nameOf(block), now = system.currentTick;
        this.blocks.set(name, { dimension, location, joined: hasChanged ? now + JOINS_IN : this.blocks.get(name)?.joined ?? now, until: now + WATCH_FOR });
        if (!hasChanged) this.look(block);
        if (!this.isLooking) system.run(() => this.lookAtAll());
        this.isLooking = true;
    }

    /** Whether a block gets power from its neighbors, or undefined as long as nobody can tell. @param {Block[]} parts all blocks that belong to it, the one that is watched first @param {Neighbor[]} neighbors @param {Neighbor[]} [others] what it may also get power from, but doesn't care about */
    isPowered(parts, neighbors, others = []) {
        const powered = neighbors.filter(({ other }) => hasPower(other));
        if (!powered.length) return this.isTold && neighbors.some(mayGive) && !others.some((other) => hasPower(other.other) || mayGive(other));
        if (powered.some(gives) || parts.some(hasPower)) return true;
        return (this.blocks.get(nameOf(parts[0]))?.joined ?? 0) <= system.currentTick ? false : undefined;
    }

    lookAtAll() {
        this.isLooking = this.blocks.size > 0;
        if (!this.isLooking) return;
        system.run(() => this.lookAtAll());
        const now = system.currentTick;
        for (const [name, { dimension, location, until }] of [...this.blocks]) {
            const block = blockAt(dimension, location);
            if (!block || until <= now) this.blocks.delete(name);
            if (block) this.look(block);
        }
    }
}
