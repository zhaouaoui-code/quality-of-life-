// Lets the ferrite caves grow. That happens as soon as somebody comes near enough, long before he sees the place, and a little in every tick, so that nobody feels it.
import { BlockVolume, system, world } from "@minecraft/server";
import { askFor, isOnTheWay, isSeen, placesToCome } from "../lib/coming.js";
import { biomeAt, isNewChunk } from "../lib/places.js";
import { slowly } from "../lib/slowly.js";
import { inTurn } from "../lib/staying.js";
import { every } from "../lib/ticks.js";
import { digCave } from "./cave.js";
import { Dice, mix } from "./dice.js";
import { rememberFloors } from "./inside.js";
import { APART, cavesAround, isCave, isHalf, kindOf, placesAround, recall, remember, SEED, unfinished } from "./places.js";
import { makePlan, SIZES, sizeOf } from "./plan.js";
import { listChanges, readLand, writeLand } from "./reading.js";

/** @typedef {import("./places.js").Place} Place */
/** @typedef {import("./places.js").Cave} Cave */
/** @typedef {import("./land.js").Land} Land */
/** @typedef {import("./plan.js").Plan} Plan */
/** @typedef {import("../lib/staying.js").Turn} Turn */
/** A cave that only has to be written into the world. @typedef {NonNullable<ReturnType<typeof thinkOut> extends Generator<any, infer T, any> ? T : never>} Thought */

/** How near somebody has to be, in blocks. Farther than one sees, and it takes longer to get there than the cave needs. */
const NEAR = 640;
/** When a place can be tried again after the land didn't come, and after somebody was in the way or looked all the time. Then everything is thought out already, and it doesn't wait long while others need land too. */
const LATER = 1200, SOON = 100, SHORT = 20;
/** Each time that somebody was in the way again it waits twice as long, up to this. Who stays there would keep it busy all the time otherwise, and take the turns of others. */
const LONGEST = 800;
/** How far below the hidden block, and how far above the highest ground, the land is looked at. */
const DOWN = 52, UP = 12;
const BOTTOM = -60, TOP = 319;
/** Nothing appears in front of somebody. What is farther away than that nobody notices. */
const SIGHT = 256;
/** What one sees of a cave can be so much nearer than its middle. */
const WIDE = 48;
/** And never so near to somebody that he could fall into it or get stuck. */
const IN_THE_WAY = 5;

const overworld = () => world.getDimension("overworld");

/** The hidden block that the game put there. @param {Place} place */
function findSeed({ x, z }) {
    const column = new BlockVolume({ x, y: BOTTOM, z }, { x, y: TOP, z });
    for (const found of overworld().getBlocks(column, { includeTypes: [SEED] }, true).getBlockLocationIterator()) return found;
    return undefined;
}

/** @param {Place} place */
const keyOf = ({ x, z }) => `${x} ${z}`;
/** The last cave that was thought out and couldn't grow because somebody looked. Only one, because all of its land is in there. @type {{key: string, tick: number, thought: Thought} | undefined} */
let ready;

/** What became of the place for a cave. It grows now if it hasn't yet. Undefined if the land can't be loaded, or if somebody would see it. @param {Place} place @param {Turn} turn @param {string} [asker] see isSeen() @returns {Promise<Cave | null | undefined>} */
async function visit(place, turn, asker) {
    const before = recall(place);
    if (before === null || isCave(before)) return before;
    if (!await turn.load(place, 16)) return undefined;
    const seed = findSeed(place);
    if (!isHalf(before) && !seed) {
        // Land that is older than this add-on has none
        remember(place, null);
        return null;
    }
    const cave = await grow(place, seed ?? { ...place, y: overworld().getTopmostBlock(place)?.y ?? 64 }, turn, before ?? undefined, asker);
    if (cave === undefined) return undefined;
    const rest = findSeed(place);
    if (rest) overworld().setBlockType(rest, "minecraft:stone");
    remember(place, cave);
    return cave;
}

/** Whether all land around a place was made with this add-on. Somebody may have built in older land, also right beside new land, so no cave reaches into it. @param {Place} place @param {number} half */
function* isAllNew({ x, z }, half) {
    for (let a = x - half; a < x + half; a += 16) {
        for (let c = z - half; c < z + half; c += 16) if (!isNewChunk(overworld(), a, c)) return false;
        yield;
    }
    return true;
}

/** How high the land around a place is at most, as far as one can tell from every fourth block. @param {Place} place @param {number} half */
function* highestAround({ x, z }, half) {
    let highest = BOTTOM;
    for (let a = x - half; a < x + half; a += 4) {
        for (let c = z - half; c < z + half; c += 4) highest = Math.max(highest, overworld().getTopmostBlock({ x: a, z: c })?.y ?? BOTTOM);
        yield;
    }
    return highest;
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

/** Thinks out a cave, block by block. Nothing if there is no room for one. @param {Place} place @param {import("@minecraft/server").Vector3} seed @param {number} number @param {number} wide @param {Plan} [known] */
function* thinkOut(place, seed, number, wide, known) {
    if (!(yield* isAllNew(place, wide))) return undefined;
    const kind = kindOf(place), highest = Math.max(seed.y, yield* highestAround(place, wide)), low = known?.low ?? Math.max(BOTTOM, seed.y - DOWN), from = { x: place.x - wide, y: low, z: place.z - wide };
    const land = yield* readLand(overworld(), from, { x: 2 * wide, y: Math.min(TOP, highest + UP) - low, z: 2 * wide });
    yield* land.survey();
    let plan = known;
    if (!plan) {
        yield* findGrove(land, seed.y, kind.biomes[0]);
        const dice = new Dice(number), others = cavesAround(place);
        plan = yield* makePlan(land, dice, sizeOf(dice), (x, z) => others.every((other) => Math.hypot(other.x - from.x - x, other.z - from.z - z) >= APART));
        if (!plan) return undefined;
        plan.low = low;
        plan.half = wide;
        remember(place, { number, plan });
    }
    if (!(yield* digCave(land, plan, new Dice(mix(number, 1)), number, kind.hasEmeralds))) return undefined;
    // Before anything is dug out, so that it is known what was a cave already
    yield* rememberFloors(place, land);
    const sign = plan.mouth ?? plan.spike;
    return { land, plan, sign, changes: yield* listChanges(land, sign) };
}

/** @param {Place} place @param {import("@minecraft/server").Vector3} seed @param {Turn} turn @param {import("./places.js").Half} [half] @param {string} [asker] @returns {Promise<Cave | null | undefined>} */
async function grow(place, seed, turn, half, asker) {
    const dimension = overworld(), number = half?.number ?? mix(place.x, place.z, Number(BigInt.asIntN(32, BigInt(world.seed)))), wide = half?.plan.half ?? SIZES[sizeOf(new Dice(number))].half;
    if (!await turn.load(place, wide)) return undefined;
    // What somebody did there in the meantime stays: nothing is written where it isn't as it was
    const known = ready?.key === keyOf(place) ? ready.thought : undefined;
    // The next one needs as much memory
    ready = undefined;
    const thought = known ?? await turn.think(thinkOut(place, seed, number, wide, half?.plan));
    if (!thought) return null;
    const { land, plan, sign, changes } = thought, { from } = land, { mouth, spike, rooms: [room] } = plan;
    /** @param {number} x @param {number} y @param {number} z */
    const spot = (x, y, z) => ({ x: Math.round(x) + from.x, y: Math.round(y) + from.y, z: Math.round(z) + from.z });
    const at = mouth ? spot(mouth.x, mouth.y, mouth.z) : spike ? spot(spike.x, spike.y + 1, spike.z) : spot(room.x, land.ground[Math.round(room.x) * land.deep + Math.round(room.z)] + 1, room.z);
    const isInTheWay = () => dimension.getPlayers().some(({ location: { x, y, z } }) => land.turnsNear({ x: Math.floor(x) - from.x, y: Math.floor(y) - from.y, z: Math.floor(z) - from.z }, IN_THE_WAY));
    if (!await turn.untilUnseen(() => isInTheWay() || isSeen(changes.visible, SIGHT, asker), SHORT)) {
        ready = { key: keyOf(place), tick: system.currentTick, thought };
        return undefined;
    }
    const saved = recall(place);
    if (isHalf(saved)) remember(place, { ...saved, isBegun: true });
    await turn.slowly(writeLand(dimension, land, changes, kindOf(place).greens));
    return { ...(sign && { sign: mouth ? "opening" : "spike" }), at, ...(mouth && { ahead: mouth.ahead }), room: spot(room.x, room.y, room.z), middle: { x: plan.middle.x + from.x, z: plan.middle.z + from.z }, size: plan.size };
}

/** What became of the place for a cave, after it grew. @param {Place} place @param {import("../lib/slowly.js").Need} [need] in which tick somebody gets there. If it is missing he waits for it @param {() => boolean} [isNeeded] whether anybody still comes there when it is its turn @param {string} [asker] see isSeen() */
export const visited = (place, need, isNeeded, asker) => inTurn((turn) => visit(place, turn, asker), need, isNeeded, `cave ${keyOf(place)}`);

/** Places that could not be loaded or where somebody was in the way, and when they can be tried again. @type {Map<string, number>} */
const again = new Map();
/** How often somebody was in the way there, one time after the other. @type {Map<string, number>} */
const tries = new Map();
/** Caves that were half done when the world was closed. Those that were only thought out wait until somebody comes again. @type {Place[] | undefined} */
let waiting;
/** What is asked for, and when somebody needs it. @type {Map<string, import("../lib/slowly.js").Need>} */
const asked = new Map();
let isBusy = false;

/** Whether a cave should grow there, and not again right after that went wrong. @param {Place} place */
function isLeft(place) {
    const known = recall(place);
    return known !== null && !isCave(known) && system.currentTick >= (again.get(keyOf(place)) ?? 0);
}

/** Lets the caves grow that are still missing near players, those first that somebody reaches first. */
async function look() {
    waiting ??= unfinished();
    if (ready && system.currentTick - ready.tick > LATER) ready = undefined;
    // Those that were half done don't wait for anybody
    waiting = waiting.filter((place) => !isCave(recall(place)));
    const halfDone = new Set(waiting.map(keyOf)), places = [...waiting.map((place) => ({ ...place, soon: 0 })), ...(await slowly(placesToCome(placesAround, NEAR, SIGHT + WIDE))).filter((place) => !halfDone.has(keyOf(place)))];
    /** @param {Place} place */
    const isNeeded = (place) => halfDone.has(keyOf(place)) || isOnTheWay(place, NEAR, SIGHT + WIDE);
    askFor(asked, places.filter(isLeft), (place, need) => visited(place, need, () => isNeeded(place)), (place) => putOff(place, isNeeded(place)));
}

/** When a place that can't be done now is tried again. @param {Place} place @param {boolean} isNeeded */
function putOff(place, isNeeded) {
    const key = keyOf(place), times = tries.get(key) ?? 0;
    if (!isNeeded) return void tries.delete(key);
    if (ready?.key !== key) return void again.set(key, system.currentTick + LATER);
    again.set(key, system.currentTick + Math.min(LONGEST, SOON * 2 ** times));
    tries.set(key, times + 1);
}

/** Starts to look after the caves. */
export function begin() {
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().catch((error) => console.error(`ferrite caves: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}
