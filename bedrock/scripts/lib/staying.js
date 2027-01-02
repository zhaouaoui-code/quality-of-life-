// Keeps land loaded while something is done there: a ferrite cave grows, a Colory or a corn maze is built, or a command looks for a place for a player.
// Only one piece of land at a time, for all of them together. Every one of them costs memory and time, and land that is asked for twice at the same moment may never come.
import { system, world } from "@minecraft/server";
import { hurried } from "./slowly.js";
import { TESTING } from "./testing.js";

/** The corner of a chunk. @typedef {{x: number, z: number}} Place */

/** Nothing appears in front of somebody, so it waits for so many ticks until nobody looks, and not that long while others need land too. */
const WAIT = 600, SHORT = 100;

/** What somebody needs in fewer ticks than this gets more time in each of them. */
const URGENT = 400;

/** Ticks that it waits for the land, and after how many without any new chunk it asks for it again. */
const PATIENCE = 2400, STUCK = 200;
/** All of this add-on begin like that, also those of buildings.js. */
const OURS = "quality_of_life_", AREA = `${OURS}stays`;

/** How often land was asked for. */
let asked = 0;

/** @param {string} [but] the one that stays @param {string} [names] how those begin that don't */
function letGo(but, names = AREA) {
    const areas = world.tickingAreaManager;
    for (const { identifier } of areas.getAllTickingAreas()) if (identifier.startsWith(names) && identifier !== but) areas.removeTickingArea(identifier);
}
// Nobody waits any more for land that was kept when the world was closed
world.afterEvents.worldLoad.subscribe(() => letGo(undefined, OURS));

/** Keeps land loaded until another piece is asked for. Returns whether it came. @param {Place} place @param {number} half how far to each side, in blocks */
export async function load({ x, z }, half) {
    const areas = world.tickingAreaManager, dimension = world.getDimension("overworld"), area = { dimension, from: { x: x - half, y: 0, z: z - half }, to: { x: x + half - 1, y: 0, z: z + half - 1 } };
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
            if (TESTING) notes.push(`${x} ${z} +-${half} came after ${n}`);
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

/** What still has to be done. when: the tick in which somebody will need it. @type {{when: number, start: () => Promise<void>}[]} */
const queue = [];
let isBusy = false;
/** For the tests: which land came, and how long that took. @type {string[]} */
const notes = [];
// And whether anything is still to be done
if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id }) => {
    if (id === "quality_of_life:land_ask") system.sendScriptEvent("quality_of_life:land_answer", isBusy ? "busy" : "");
}, { namespaces: ["quality_of_life"] });

/** Does one thing after the other. What is needed first comes first, and whoever waits long enough comes before those who asked later. */
async function goOn() {
    if (isBusy) return;
    isBusy = true;
    while (queue.length) {
        const first = queue.reduce((a, b) => (b.when < a.when ? b : a)), start = system.currentTick;
        queue.splice(queue.indexOf(first), 1);
        const done = first.start(), clock = system.runTimeout(() => void hurried(() => done), Math.max(1, Math.ceil(first.when - start) - URGENT));
        await done;
        system.clearRun(clock);
        if (TESTING) console.info(`[LAND] ${notes.splice(0).join(", ") || "nothing"}, done after ${system.currentTick - start} ticks, ${first.when - system.currentTick} before somebody needs it. ${queue.length} are waiting`);
    }
    letGo();
    isBusy = false;
}

/** Does something with land that load() keeps, as soon as nobody else does. @template T @param {() => Promise<T>} job @param {number} [soon] in how many ticks somebody needs it. 0 if he waits for it @param {() => boolean} [isNeeded] whether it still makes sense when it is its turn. If not, it isn't done @returns {Promise<T | undefined>} */
export const inTurn = (job, soon = 0, isNeeded = () => true) => new Promise((done, failed) => {
    queue.push({ when: system.currentTick + soon, start: () => (async () => (isNeeded() ? job() : undefined))().then(done, failed) });
    goOn();
});

/** Waits until nobody looks. Returns whether nobody does now. @param {() => boolean} isWatched @param {number} [short] how long it waits while others need land too */
export async function untilUnseen(isWatched, short = SHORT) {
    for (let n = 0; isWatched(); n += 10) {
        if (n >= (queue.length ? short : WAIT)) return false;
        await system.waitTicks(10);
    }
    return true;
}

/** Keeps the land around a place loaded while something is done there. Nothing is done if it doesn't come. @param {Place & {y?: number}} at @param {() => Promise<void>} job @param {number} [half] how far to each side, in blocks @param {number} [soon] @param {() => boolean} [isNeeded] both see inTurn() */
export const stayAt = (at, job, half = 32, soon = 0, isNeeded = undefined) => inTurn(async () => {
    if (await load({ x: Math.floor(at.x / 16) * 16, z: Math.floor(at.z / 16) * 16 }, half)) await job();
}, soon, isNeeded);
