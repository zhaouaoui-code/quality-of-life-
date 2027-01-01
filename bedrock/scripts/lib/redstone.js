// What blocks of our own hear of redstone. Whenever such a block changes, the game joins it to the redstone beside it anew. Until then its power is given as 0, and nobody tells when it becomes something else.
// And if land with redstone on it is unloaded just then, its power stays as it was until the block changes again. So everything here also looks at what is beside a block.
import { system } from "@minecraft/server";
import { blockAbove, blockAt, blockBelow } from "./places.js";
import { every } from "./ticks.js";
import { key } from "./vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{other: Block, way: string}} Neighbor A block and on which side it is. */

const DUST = "minecraft:redstone_wire";
/** These only give power to what is in front of them. */
const GIVES_AHEAD = /(repeater|comparator|observer)$/;
/** These use power or lead it past, and only the game knows whether the block beside them gets some of it. */
const IS_UNSURE = /(redstone_wire|door|gate|lamp|piston|dispenser|dropper|hopper|golden_rail|activator_rail|tnt|noteblock|bell|bulb|crafter|command_block|structure_block|_shelf|head|skull|lightning_rod|dripleaf)$|^(?!minecraft:)/;

/** @param {Block} block */
export const hasPower = (block) => (block.getRedstonePower() ?? 0) > 0;

/** These give it to everything around them. A stone with power doesn't always: beside a block of redstone it has some too. */
const IS_SOURCE = /(redstone_block|lever|button|pressure_plate|redstone_torch|daylight_detector|daylight_detector_inverted|trapped_chest|target|lectern|sculk_sensor|detector_rail|tripwire_hook)$/;
/** All blocks of this add-on that give power. */
const GIVES_OURS = /(button|pressure_plate)$/;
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

/** What is at the other five sides of a neighbor. @param {Neighbor} neighbor */
const behind = ({ other, way }) => around(other).filter((one) => one.way !== OPPOSITE[way]);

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

/** Dust always bends to these. @param {string} type */
const drawsDust = (type) => type === DUST || IS_SOURCE.test(type);

/** Whether dust bends to what is at this side of it, or undefined if nobody can be sure. @param {Block} dust @param {Neighbor} side */
function isBent(dust, { other, way }) {
    const { typeId } = other;
    if (drawsDust(typeId)) return true;
    if (/(repeater|comparator)$/.test(typeId)) return [way, OPPOSITE[way]].includes(`${other.permutation.getState("minecraft:cardinal_direction")}`) || undefined;
    // Dust a step higher or lower, if nothing is in between
    if (blockAbove(other)?.typeId === DUST) return blockAbove(dust)?.isAir || undefined;
    if (blockBelow(other)?.typeId === DUST) return other.isAir || undefined;
    return GIVES_AHEAD.test(typeId) || IS_UNSURE.test(typeId) ? undefined : false;
}

/** Where dust beside us leads, or undefined if nobody can be sure. Like in the game it gives us nothing if it bends to one of the sides across. @param {Neighbor} dust */
function findEnd({ other, way }) {
    if (way === "up" || way === "down") return undefined;
    const sides = around(other).filter((one) => one.way !== "up" && one.way !== "down" && one.way !== OPPOSITE[way]), from = sides.find((one) => one.way === way);
    const bends = sides.filter((one) => one !== from).map((side) => isBent(other, side));
    if (bends.includes(true)) return "past us";
    return from && !bends.includes(undefined) && (drawsDust(from.other.typeId) || (GIVES_AHEAD.test(from.other.typeId) && looksAtUs(from))) ? "here" : undefined;
}

/** What beside us makes sure that the power of a neighbor reaches us as long as it has power itself. Or undefined, if it doesn't or nobody can be sure. @param {Neighbor} neighbor */
function findGiver(neighbor) {
    const { other, way } = neighbor, { typeId } = other;
    if (typeId === DUST) return findEnd(neighbor) === "here" ? other : undefined;
    if (IS_UNSURE.test(typeId)) return undefined;
    if (GIVES_AHEAD.test(typeId)) return looksAtUs(neighbor) ? other : undefined;
    // A torch gives nothing to what it stands on
    if (IS_SOURCE.test(typeId)) return way === "up" && typeId.endsWith("redstone_torch") ? undefined : other;
    const others = behind(neighbor), chargers = others.filter(charges), charger = chargers.find((one) => hasPower(one.other));
    if (charger) return charger.other;
    // A stone keeps the power of a lever for a moment after that is off
    return chargers.length && !others.some((one) => hasPower(one.other)) ? other : undefined;
}

/** Whether a neighbor can have been the one that gave power a moment ago. @param {Neighbor} neighbor */
const mayGive = (neighbor) => neighbor.other.typeId === DUST || !!findGiver(neighbor);

/** What gives power to the stones beside us, now or later. @param {Neighbor[]} neighbors */
const findChargers = (neighbors) => neighbors.filter(({ other }) => !other.isAir && ![IS_UNSURE, IS_SOURCE, GIVES_AHEAD].some((kind) => kind.test(other.typeId))).flatMap((stone) => behind(stone).filter(charges)).map(({ other }) => other);

/** Whether the power of a neighbor may be meant for us, although the game says that none arrives and it isn't sure. @param {Neighbor} neighbor */
function mayReach(neighbor) {
    const { typeId } = neighbor.other;
    if (typeId === DUST) return findEnd(neighbor) !== "past us";
    if (typeId.startsWith("quality_of_life:")) return GIVES_OURS.test(typeId);
    return IS_UNSURE.test(typeId) && (!typeId.startsWith("minecraft:") || behind(neighbor).some((one) => charges(one) && hasPower(one.other)));
}

const JOINS_IN = 3, WATCH_FOR = 12;
/** How often it is asked whether a signal is still there or has come, and after how long everything around the block is looked at again. */
const ASK_EVERY = 2, LOOK_EVERY = 40, LOOK_AGAIN = 100;

/** A name for the place of a block. @param {Block} block */
export const nameOf = ({ dimension, location }) => `${dimension.id} ${key(location)}`;

/** @param {Block} block */
function stillHasPower(block) {
    try {
        return hasPower(block);
    } catch {
        // Its land is gone
        return false;
    }
}

/**
 * What a block gets from its neighbors. Nobody can tell for a moment after it has changed, then powered is undefined.
 * givers: as long as all of these have power, nothing has changed. isUnheard: something beside it may be meant for it, but the game says that nothing arrives.
 * @typedef {{powered: boolean | undefined, givers: Block[], isUnheard?: boolean}} Signal
 */

/**
 * Looks at the signal of blocks in every tick for a moment after they have changed or something beside them has, so that they don't miss a quick one.
 * Those with a signal are watched all the time, because nobody may tell when it is gone. There can be many of them, so only what gives the signal is asked.
 * Whatever has changed may not hear of the next signal either. Most things beside it can't change without the game telling about that, only the levers and the like behind a stone can. So these are asked too.
 */
export class Watch {
    /**
     * @param {(block: Block) => Signal | undefined} check does what the signal of a block wants, and says what it is. Something else may have taken the place of the block meanwhile.
     * @param {(block: Block) => Neighbor[]} neighborsOf what such a block can get power from
     */
    constructor(check, neighborsOf) {
        this.check = check;
        this.neighborsOf = neighborsOf;
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3, givers: Block[], ask: number, look: number}>} */
        this.on = new Map();
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3, chargers: Block[], had: boolean, ask: number, look: number}>} */
        this.off = new Map();
        every(1, () => {
            const now = system.currentTick;
            for (const [name, one] of this.off) {
                if (now < one.ask) continue;
                const { had } = one;
                one.ask = now + ASK_EVERY;
                one.had = one.chargers.some(stillHasPower);
                const isNew = one.had && !had;
                if (!isNew && now < one.look) continue;
                const block = blockAt(one.dimension, one.location);
                if (!block || !isNew) this.rest(name, block);
                else this.start(block);
            }
            for (const [name, one] of this.on) {
                if (now < one.ask) continue;
                one.ask = now + ASK_EVERY;
                if (now < one.look && this.isHeld(name)) continue;
                const block = blockAt(one.dimension, one.location);
                if (block) this.look(block);
                else this.on.delete(name);
            }
        });
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3, joined: number, until: number}>} */
        this.blocks = new Map();
        this.isLooking = false;
        this.isTold = false;
    }

    /** Whether the signal that a block had is surely still there. @param {string} name */
    isHeld(name) {
        const givers = this.on.get(name)?.givers;
        return !!givers?.length && givers.every(stillHasPower);
    }

    /** Once nothing happens to a block without a signal. @param {string} name @param {Block | undefined} block */
    rest(name, block) {
        const chargers = block && this.look(block)?.powered === false ? findChargers(this.neighborsOf(block)) : [], now = system.currentTick;
        if (block && chargers.length) this.off.set(name, { dimension: block.dimension, location: block.location, chargers, had: chargers.some(stillHasPower), ask: now + ASK_EVERY, look: now + LOOK_AGAIN });
        else this.off.delete(name);
    }

    /** @param {Block} block */
    look(block) {
        const signal = this.check(block), name = nameOf(block), now = system.currentTick;
        if (signal?.powered) this.off.delete(name);
        if (signal?.powered) this.on.set(name, { dimension: block.dimension, location: block.location, givers: signal.givers, ask: now + ASK_EVERY, look: now + LOOK_EVERY });
        else if (!signal || signal.powered === false) this.on.delete(name);
        return signal;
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
        if (hasChanged) this.on.delete(name);
        else this.look(block);
        if (!this.isLooking) system.run(() => this.lookAtAll());
        this.isLooking = true;
    }

    /** What a block gets from its neighbors. @param {Block[]} parts all blocks that belong to it, the one that is watched first @param {Neighbor[]} neighbors @param {Neighbor[]} [others] what it may also get power from, but doesn't care about @returns {Signal} */
    listen(parts, neighbors, others = []) {
        const powered = neighbors.filter(({ other }) => hasPower(other)), kind = powered.length ? parts[0].typeId : "";
        // Two of them beside each other give no signal
        const near = powered.filter(({ other }) => other.typeId !== kind);
        if (!near.length) return { powered: this.isTold && neighbors.some(mayGive) && !others.some((other) => hasPower(other.other) || mayGive(other)), givers: [] };
        for (const neighbor of near) {
            const giver = findGiver(neighbor);
            if (giver) return { powered: true, givers: [giver] };
        }
        const part = parts.find(hasPower);
        if (part) return { powered: true, givers: [part, near[0].other] };
        if ((this.blocks.get(nameOf(parts[0]))?.joined ?? 0) > system.currentTick) return { powered: undefined, givers: [] };
        return { powered: false, givers: [], isUnheard: near.some(mayReach) };
    }

    lookAtAll() {
        this.isLooking = this.blocks.size > 0;
        if (!this.isLooking) return;
        system.run(() => this.lookAtAll());
        const now = system.currentTick;
        for (const [name, { dimension, location, until }] of [...this.blocks]) {
            const isOver = until <= now;
            if (isOver) this.blocks.delete(name);
            if (this.isHeld(name)) continue;
            const block = blockAt(dimension, location);
            if (!block) this.blocks.delete(name);
            else if (isOver && !this.on.has(name)) this.rest(name, block);
            else this.look(block);
        }
    }
}
