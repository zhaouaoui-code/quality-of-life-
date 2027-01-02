import { BlockVolume } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { LOOK, blocksOf, hangs, placeOf } from "./blocks.js";
import { canReplace, hasLeaves, inTheWay, isFirm, isOurs } from "./kinds.js";
import { EAST, PART, PLACES, Plant, SIDES, SOUTH, UP, cell, yOf } from "./shape.js";
import { growTwigs } from "./twigs.js";

/** @typedef {import("./kinds.js").Kind} Kind */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** The blocks of a plant in the order they appear, and how many of them have appeared by each tick. @typedef {{cells: number[], looks: number[], due: number[]}} Plan */

/** No plant grows further than this from its base. */
export const REACH = 14;
const DEPTH = 5;
const HEIGHT = 45;
/** Every drawing is a little different, so in a tight place the biggest of this many that fits is grown. */
const ATTEMPTS = 8;
/** How many ticks a plant takes to grow. */
export const GROWTH_TICKS = 70;
/** Blocks appear up to this many ticks later than it's their turn, so the edge of the growing plant is uneven. */
const LATEST = 3;
/** How many layers are read at once. */
const LAYERS = 6;

/** Where the plant may not grow. Only one plant is planned at a time, so there is only one of this. */
const taken = new Uint8Array(PLACES);

/**
 * Works out a large plant that fits here, or returns undefined if its trunk or most of its branches would need the place of other blocks, or of pictures.
 * Everything else grows around what is in its way.
 * @param {Kind} kind @param {Dimension} dimension @param {Vector3} base
 * @returns {Generator<void, Plan | undefined, void>}
 */
export function* planPlant(kind, dimension, base) {
    yield* findRoom(kind, dimension, base);
    const plant = new Plant(taken, (c) => isFirm(dimension, placeOf(base, c)));
    let most = 0;
    /** @type {[number, number][]} */
    let biggest = [];
    for (let i = 0; i < ATTEMPTS; i++) {
        plant.clear();
        if (!(yield* plant.draw(kind.artist, hasLeaves(kind))) || plant.cells.length <= most) continue;
        most = plant.cells.length;
        if (plant.isWhole()) {
            biggest = [];
            break;
        }
        biggest = plant.cells.map((c) => [c, plant.get(c)]);
    }
    if (most === 0) return undefined;
    if (biggest.length > 0) {
        plant.clear();
        for (const [c, part] of biggest) plant.put(c, part);
    }
    yield;
    // The leaves of this add-on look for a log as far away as in the other edition. Wood would show among blossom and on the flat roofs of an acacia.
    if (hasLeaves(kind) && !isOurs(kind)) yield* growTwigs(plant, kind.id === "cherry" || kind.id === "acacia");
    return yield* inOrder(yield* blocksOf(kind, dimension, base, plant));
}

/** Notes which places are taken. @param {Kind} kind @param {Dimension} dimension @param {Vector3} base @returns {Generator<void, void, void>} */
function* findRoom(kind, dimension, base) {
    const isChorus = kind.ground === "chorus";
    const { min, max } = dimension.heightRange;
    const low = Math.max(-DEPTH, min - base.y);
    const high = Math.min(HEIGHT, max - 1 - base.y);
    taken.fill(1);
    for (let z = -REACH; z <= REACH; z++) {
        for (let y = low; y <= high; y++) taken.fill(0, cell(-REACH, y, z), cell(REACH, y, z) + 1);
    }
    const origin = cell(-base.x, -base.y, -base.z);
    /** @param {Vector3} place */
    const take = ({ x, y, z }) => {
        const c = origin + x * EAST + y * UP + z * SOUTH;
        taken[c] = 1;
        // Chorus falls apart where it touches other blocks, or another chorus plant.
        if (isChorus && c !== BASE) for (const side of SIDES) taken[c + side] = 1;
    };
    const filter = isChorus ? { excludeTypes: ["minecraft:air"] } : inTheWay(kind);
    for (let y = low; y <= high; y += LAYERS) {
        const volume = new BlockVolume({ x: base.x - REACH, y: base.y + y, z: base.z - REACH }, { x: base.x + REACH, y: base.y + Math.min(high, y + LAYERS - 1), z: base.z + REACH });
        for (const place of dimension.getBlocks(volume, filter, true).getBlockLocationIterator()) take(place);
        yield;
    }
    for (let x = -REACH; x <= REACH; x++) {
        for (let z = -REACH; z <= REACH; z++) {
            // One question for each chunk is enough.
            const isNewChunk = (x === -REACH || (base.x + x) % 16 === 0) && (z === -REACH || (base.z + z) % 16 === 0);
            if (!isNewChunk || dimension.isChunkLoaded({ x: base.x + x, y: base.y, z: base.z + z })) continue;
            for (let i = x; i <= REACH && (i === x || (base.x + i) % 16 !== 0); i++) {
                for (let k = z; k <= REACH && (k === z || (base.z + k) % 16 !== 0); k++) for (let y = low; y <= high; y++) taken[cell(i, y, k)] = 1;
            }
        }
    }
    for (const picture of dimension.getEntities({ type: "minecraft:painting", location: base, maxDistance: HEIGHT + 5 })) {
        const { center, extent } = picture.getAABB();
        for (let x = Math.floor(center.x - extent.x); x <= Math.floor(center.x + extent.x); x++) {
            for (let y = Math.floor(center.y - extent.y); y <= Math.floor(center.y + extent.y); y++) {
                for (let z = Math.floor(center.z - extent.z); z <= Math.floor(center.z + extent.z); z++) {
                    if (Math.abs(x - base.x) <= REACH && Math.abs(z - base.z) <= REACH && y - base.y >= low && y - base.y <= high) taken[origin + x + y * UP + z * SOUTH] = 1;
                }
            }
        }
    }
    if (isChorus) {
        // The lowest block stands on the ground, and may stand beside a step.
        const block = blockAt(dimension, base);
        const isFree = block !== undefined && canReplace(kind, block)
            && [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, 0, 1], [0, 0, -1]].every(([x, y, z]) => !blockAt(dimension, { x: base.x + x, y: base.y + y, z: base.z + z })?.typeId.startsWith("minecraft:chorus"));
        taken[BASE] = isFree ? 0 : 1;
    }
    yield;
}
const BASE = cell(0, 0, 0);

/**
 * Spreads through the plant from its base, so each block appears next to one that is already there.
 * @param {Map<number, number>} looks
 * @returns {Generator<void, Plan, void>}
 */
function* inOrder(looks) {
    /** How many steps each block is from the base. @type {Map<number, number>} */
    const steps = new Map([[BASE, 0]]);
    const isChorus = looks.get(BASE) === PART.CHORUS;
    const near = [];
    for (let x = -1; x <= 1; x++) for (let y = -1; y <= 1; y++) for (let z = -1; z <= 1; z++) if (!isChorus || Math.abs(x) + Math.abs(y) + Math.abs(z) === 1) near.push(x * EAST + y * UP + z * SOUTH);
    let done = 0;
    // Goes on growing meanwhile
    for (const [c, step] of steps) {
        for (const side of near) {
            const look = looks.get(c + side);
            if (look !== undefined && !hangs(look) && !steps.has(c + side)) steps.set(c + side, step + 1);
        }
        if (++done % 200 === 0) yield;
    }
    const last = Math.max(1, ...steps.values());
    for (const [c, look] of looks) if (!steps.has(c) && !hangs(look)) steps.set(c, last);
    yield;
    /** In which tick each block appears. @type {Map<number, number>} */
    const ticks = new Map();
    /** When the last of some blocks is there. @param {number[]} holders */
    const after = (holders) => holders.reduce((tick, c) => Math.max(tick, ticks.get(c) ?? 0), 0);
    for (const [c, step] of steps) {
        const tick = c === BASE ? 0 : Math.floor(step * GROWTH_TICKS / last) + Math.floor(Math.random() * (LATEST + 1));
        // The stems of chorus hold each other, so none may come before the one it grows from.
        ticks.set(c, isChorus ? Math.max(tick, after(SIDES.map((side) => c + side))) : tick);
    }
    // Vines, moss and propagules come after all that holds them, and grow downwards.
    const hanging = [...looks].filter(([, look]) => hangs(look)).map(([c]) => c).sort((one, other) => yOf(other) - yOf(one));
    for (const c of hanging) {
        const holders = looks.get(c) === LOOK.CARPET ? [c - UP] : [c + UP, ...[EAST, -EAST, SOUTH, -SOUTH].map((side) => c + side).filter((holder) => !hangs(looks.get(holder) ?? PART.NONE))];
        ticks.set(c, Math.min(GROWTH_TICKS + LATEST, 1 + after(holders)));
    }
    yield;
    // Sorting keeps the order of those with the same tick, so nothing comes before its holder.
    const order = [...ticks].sort(([, one], [, other]) => one - other);
    const due = new Array(GROWTH_TICKS + LATEST + 1).fill(0);
    for (const [, tick] of order) due[tick]++;
    for (let tick = 1; tick < due.length; tick++) due[tick] += due[tick - 1];
    return { cells: order.map(([c]) => c), looks: order.map(([c]) => looks.get(c) ?? PART.NONE), due };
}
