// Lets the ferrite caves grow. That happens as soon as somebody comes near enough, long before he sees the place, and a little in every tick, so that nobody feels it.
import { BlockVolume, system, world } from "@minecraft/server";
import { biomeAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { digCave } from "./cave.js";
import { Dice, mix } from "./dice.js";
import { rememberSpace } from "./inside.js";
import { CAVE } from "./land.js";
import { APART, cavesAround, isCave, isHalf, kindOf, placesAround, recall, remember, SEED, unfinished } from "./places.js";
import { makePlan, SIZES, sizeOf } from "./plan.js";
import { readLand, writeLand } from "./reading.js";

/** @typedef {import("./places.js").Place} Place */
/** @typedef {import("./places.js").Cave} Cave */
/** @typedef {import("./land.js").Land} Land */

/** How near somebody has to be, in blocks. Farther than one sees, and it takes longer to get there than the cave needs. */
const NEAR = 300;
/** How long it may work in one tick, in milliseconds. */
const BUSY = 10;
/** Ticks that it waits for the land, and after how many without any new chunk it asks for it again. */
const PATIENCE = 2400, STUCK = 200;
/** When a place can be tried again after the land didn't come. */
const LATER = 1200;
/** How far below the hidden block, and how far above the highest ground, the land is looked at. */
const DOWN = 52, UP = 12;
const BOTTOM = -60, TOP = 319;
/** What grows right now should not appear in front of somebody, so it waits for so many ticks. */
const TOO_NEAR = 12, WAIT = 600;
const AREA = "quality_of_life_ferrite";

const overworld = () => world.getDimension("overworld");

/** Does a long job a little in every tick. @template T @param {Generator<void, T, void>} job @returns {Promise<T>} */
export async function slowly(job) {
    for (;;) {
        const end = Date.now() + BUSY;
        do {
            const { done, value } = job.next();
            if (done) return value;
        } while (Date.now() < end);
        await system.waitTicks(1);
    }
}

/** How often land was asked for. */
let asked = 0;

/** @param {string} [but] the one that stays */
function letGo(but) {
    const areas = world.tickingAreaManager;
    for (const { identifier } of areas.getAllTickingAreas()) if (identifier.startsWith(AREA) && identifier !== but) areas.removeTickingArea(identifier);
}

/** Keeps land loaded until another piece is asked for. @param {Place} place @param {number} half */
async function load({ x, z }, half) {
    const areas = world.tickingAreaManager, dimension = overworld(), area = { dimension, from: { x: x - half, y: 0, z: z - half }, to: { x: x + half - 1, y: 0, z: z + half - 1 } };
    if (!areas.hasCapacity(area)) letGo();
    if (!areas.hasCapacity(area)) return false;
    const chunks = [];
    for (let a = x - half; a < x + half; a += 16) for (let c = z - half; c < z + half; c += 16) chunks.push({ x: a, y: 64, z: c });
    let name = "", most = -1, since = 0;
    for (let n = 0; n < PATIENCE; n += 5) {
        const count = chunks.filter((chunk) => dimension.isChunkLoaded(chunk)).length;
        if (name && count === chunks.length) {
            // What was asked for before is only let go now. Land that is let go and asked for again at the same moment may never come.
            letGo(name);
            return true;
        }
        if (count > most) [most, since] = [count, n];
        // And when it gets stuck all the same, it has to be asked for again
        if (name && n - since >= STUCK) {
            areas.removeTickingArea(name);
            [name, most, since] = ["", -1, n + 5];
            await system.waitTicks(5);
            continue;
        }
        if (!name) {
            name = `${AREA}_${asked++}`;
            areas.createTickingArea(name, area).catch(() => undefined);
        }
        await system.waitTicks(5);
    }
    return false;
}

/** The hidden block that the game put there. @param {Place} place */
function findSeed({ x, z }) {
    const column = new BlockVolume({ x, y: BOTTOM, z }, { x, y: TOP, z });
    for (const found of overworld().getBlocks(column, { includeTypes: [SEED] }, true).getBlockLocationIterator()) return found;
    return undefined;
}

/** What became of the place for a cave. It grows now if it hasn't yet. Undefined if the land can't be loaded. @param {Place} place @returns {Promise<Cave | null | undefined>} */
async function visit(place) {
    const before = recall(place);
    if (before === null || isCave(before)) return before;
    try {
        if (!await load(place, 16)) return undefined;
        const seed = findSeed(place);
        if (!isHalf(before) && !seed) {
            // Land that is older than this add-on has none
            remember(place, null);
            return null;
        }
        const cave = await grow(place, seed ?? { ...place, y: overworld().getTopmostBlock(place)?.y ?? 64 }, before ?? undefined);
        if (cave === undefined) return undefined;
        const rest = findSeed(place);
        if (rest) overworld().setBlockType(rest, "minecraft:stone");
        remember(place, cave);
        return cave;
    } finally {
        letGo();
    }
}

/** Marks what belongs to the grove, or to the garden. @param {Land} land @param {number} high @param {string} biome */
function* findGrove(land, high, biome) {
    const { from, grove, wide, deep } = land, dimension = overworld();
    for (let x = 0; x < wide; x += 4) {
        for (let z = 0; z < deep; z += 4) {
            const isGrove = biomeAt(dimension, { x: from.x + x + 2, y: Math.max(high, from.y + land.ground[(x + 2) * deep + z + 2]), z: from.z + z + 2 })?.id === biome;
            for (let a = x; a < x + 4; a++) grove.fill(isGrove ? 1 : 0, a * deep + z, a * deep + z + 4);
        }
        yield;
    }
}

/** @param {Place} place @param {import("@minecraft/server").Vector3} seed @param {import("./places.js").Half} [half] @returns {Promise<Cave | null | undefined>} */
async function grow(place, seed, half) {
    const dimension = overworld(), kind = kindOf(place), number = half?.number ?? mix(place.x, place.z, Number(BigInt.asIntN(32, BigInt(world.seed))));
    const wide = SIZES[half?.plan.size ?? sizeOf(new Dice(number))].half;
    if (!await load(place, wide)) return undefined;
    let highest = seed.y;
    for (let x = place.x - wide; x < place.x + wide; x += 4) for (let z = place.z - wide; z < place.z + wide; z += 4) highest = Math.max(highest, dimension.getTopmostBlock({ x, z })?.y ?? 0);
    const low = half?.plan.low ?? Math.max(BOTTOM, seed.y - DOWN), from = { x: place.x - wide, y: low, z: place.z - wide };
    const land = await slowly(readLand(dimension, from, { x: 2 * wide, y: Math.min(TOP, highest + UP) - low, z: 2 * wide }));
    await slowly(land.survey());
    let plan = half?.plan;
    if (!plan) {
        await slowly(findGrove(land, seed.y, kind.biomes[0]));
        const dice = new Dice(number), others = cavesAround(place);
        plan = await slowly(makePlan(land, dice, sizeOf(dice), (x, z) => others.every(({ middle }) => Math.hypot(middle.x - from.x - x, middle.z - from.z - z) >= APART)));
        if (!plan) return null;
        plan.low = low;
        remember(place, { number, plan });
    }
    if (!await slowly(digCave(land, plan, new Dice(mix(number, 1)), number, kind.hasEmeralds))) return null;
    const { mouth, spike, rooms: [room] } = plan;
    /** @param {number} x @param {number} y @param {number} z */
    const spot = (x, y, z) => ({ x: Math.round(x) + from.x, y: Math.round(y) + from.y, z: Math.round(z) + from.z });
    /** @param {{x: number, z: number}} column */
    const ground = ({ x, z }) => spot(x, land.ground[Math.round(x) * land.deep + Math.round(z)] + 1, z);
    const sign = mouth ?? spike;
    /** @type {Cave} */
    const cave = { ...(sign && { sign: mouth ? "opening" : "spike" }), at: mouth ? spot(mouth.x, mouth.y, mouth.z) : ground(spike ?? room), ...(mouth && { ahead: mouth.ahead }), room: spot(room.x, room.y, room.z), middle: { x: plan.middle.x + from.x, z: plan.middle.z + from.z }, size: plan.size };
    // Nothing comes out of the ground in front of somebody
    for (let n = 0; n < WAIT && sign && dimension.getPlayers({ location: cave.at, maxDistance: TOO_NEAR }).length; n += 20) await system.waitTicks(20);
    await slowly(writeLand(dimension, land, (x, z) => sign !== undefined && Math.hypot(x - sign.x, z - sign.z) < 10, kind.greens));
    await slowly(rememberSpace(place, land));
    return cave;
}

/** Only one grows at a time. */
let last = Promise.resolve();
/** @template T @param {() => Promise<T>} job @returns {Promise<T>} */
function inTurn(job) {
    const result = last.then(job);
    last = result.then(() => undefined, (error) => console.error(`ferrite caves: ${error} ${error instanceof Error ? error.stack : ""}`));
    return result;
}

/** What became of the place for a cave, after it grew. @param {Place} place */
export const visited = (place) => inTurn(() => visit(place));

/** Keeps the land around a place loaded while something is done there. @param {import("@minecraft/server").Vector3} at @param {() => Promise<void>} job @param {number} [half] how far to each side, in blocks */
export const stayAt = (at, job, half = 32) => inTurn(async () => {
    try {
        if (await load({ x: Math.floor(at.x / 16) * 16, z: Math.floor(at.z / 16) * 16 }, half)) await job();
    } finally {
        letGo();
    }
});

/** Places that could not be loaded, and when that was. @type {Map<string, number>} */
const failed = new Map();
/** Caves that were half done when the world was closed. @type {Place[] | undefined} */
let waiting;
let isBusy = false;

/** Looks for places near players where a cave should grow. */
async function look() {
    waiting ??= unfinished();
    for (const place of waiting) if (await visited(place) !== undefined) waiting = waiting.filter((other) => other !== place);
    for (const player of world.getAllPlayers()) {
        if (!player.isValid || player.dimension.id !== "minecraft:overworld") continue;
        for (const place of await slowly(placesAround(player.location, NEAR))) {
            const key = `${place.x} ${place.z}`, known = recall(place);
            if (known === null || isCave(known) || system.currentTick - (failed.get(key) ?? -Infinity) < LATER) continue;
            if (await visited(place) === undefined) failed.set(key, system.currentTick);
        }
    }
}

/** Starts to look after the caves. */
export function begin() {
    world.afterEvents.worldLoad.subscribe(() => letGo());
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().catch((error) => console.error(`ferrite caves: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}

/** Writes down the land of a place, for the workshop of this area. @param {Place} place */
export const told = (place) => inTurn(async () => {
    const dimension = overworld(), wide = 80;
    try {
        if (!await load(place, 16)) return false;
        const seed = findSeed(place);
        if (!seed || !await load(place, wide)) return false;
        let highest = seed.y, words = "", grove = "";
        for (let x = place.x - wide; x < place.x + wide; x += 4) for (let z = place.z - wide; z < place.z + wide; z += 4) highest = Math.max(highest, dimension.getTopmostBlock({ x, z })?.y ?? 0);
        const low = Math.max(BOTTOM, seed.y - DOWN), from = { x: place.x - wide, y: low, z: place.z - wide };
        const land = await slowly(readLand(dimension, from, { x: 2 * wide, y: Math.min(TOP, highest + UP) - low, z: 2 * wide })), { cells, high } = land;
        const ores = ["coal", "copper", "iron", "gold", "redstone", "lapis", "diamond", "emerald"];
        for (let x = from.x; x < from.x + 2 * wide; x += 16) for (let z = from.z; z < from.z + 2 * wide; z += 16) {
            for (const [n, ore] of ores.entries()) for (const at of dimension.getBlocks(new BlockVolume({ x, y: low, z }, { x: x + 15, y: low + high - 1, z: z + 15 }), { includeTypes: [`minecraft:${ore}_ore`, `minecraft:deepslate_${ore}_ore`] }, true).getBlockLocationIterator()) cells[land.at(at.x - from.x, at.y - from.y, at.z - from.z)] = 13 + n;
            await system.waitTicks(1);
        }
        for (let x = 0; x < 160; x += 4) for (let z = 0; z < 160; z += 4) {
            let y = high - 1;
            const start = ((x + 2) * 160 + z + 2) * high;
            while (y > 0 && ![1, 2, 10].includes(cells[start + y])) y--;
            grove += biomeAt(dimension, { x: from.x + x + 2, y: Math.max(seed.y, low + y), z: from.z + z + 2 })?.id === kindOf(place).biomes[0] ? "1" : "0";
        }
        console.info(`[LAND] begin ${place.x}_${place.z} ${from.x} ${from.y} ${from.z} ${land.wide} ${high} ${land.deep} ${seed.y} ${world.seed} ${grove} ${kindOf(place).biomes[0]}`);
        for (let column = 0; column < land.ground.length; column++) {
            words += `${String.fromCharCode(...cells.subarray(column * high, column * high + high).map((kind) => 65 + kind)).replace(/(.)\1+/g, (same) => same[0] + same.length)},`;
            if (words.length > 3000) {
                console.info(`[LAND] ${words}`);
                words = "";
            }
            if (column % 256 === 255) await system.waitTicks(1);
        }
        console.info(`[LAND] ${words}`);
        console.info("[LAND] end");
        return true;
    } finally {
        letGo();
    }
});
