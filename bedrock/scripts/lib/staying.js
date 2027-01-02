// Keeps land loaded while something is done there: a ferrite cave grows, a Colory or a corn maze is built, or a command looks for a place for a player.
// Every piece of land costs memory and time, so the others wait for their turn. What somebody needs first comes first, and doesn't wait for what somebody needs later.
import { system, world } from "@minecraft/server";
import { AT_ONCE, SHORT as FIRST, slowly } from "./slowly.js";
import { TESTING } from "./testing.js";

/** The corner of a chunk. @typedef {{x: number, z: number}} Place */
/** @typedef {import("./slowly.js").Need} Need */

/** Nothing appears in front of somebody, so it waits for so many ticks until nobody looks, and not that long while others need land too. */
const WAIT = 600, SHORT = 100;

/** Ticks that it waits for the land, and after how many without any new chunk it asks for it again. */
const PATIENCE = 2400, STUCK = 200;
/** How many pieces of land there are at the same time: one that is worked on, and the next one, so that its land is there already. One more is only for what somebody needs before those. */
const MOST = 2;
/** What nobody needs in so many ticks only gets land while nothing else has any. It doesn't count then, and if something finds no room because of it that is needed soon, it begins again later. */
const LONG = 1500, SOON = 600;
/** The next one leaves room for so many chunks, for a player who waits. */
const FREE = 36;
/** Land stays for so many ticks after something was built there. The game isn't done with light, water and what falls yet, and land that goes at that moment and comes back right away is not safe with it. */
const REST = 40;
/** After how many steps of a long job it looks whether anybody still needs it, and after how many ticks while the land comes. */
const OFTEN = 256, LOOK = 20;
/** What a turn ends with that nobody needs any more, or that makes room. Nothing was changed there. */
const OVER = new Error("nobody comes there any more, or not soon");
/** All of this add-on begin like that, also those of buildings.js. */
const OURS = "quality_of_life_", AREA = `${OURS}stays`;

/** How often land was asked for. */
let asked = 0;
/** Everything that is done with land right now. @type {Set<Turn>} */
const turns = new Set();

/** What is still loaded because something was done there a moment ago. @type {Set<string>} */
const resting = new Set();

/** Lets go of the land that nobody needs any more. @param {string} [names] how those begin that it can be */
function letGo(names = AREA) {
    const areas = world.tickingAreaManager, kept = [...resting, ...[...turns].flatMap(({ areas }) => areas)];
    for (const { identifier } of areas.getAllTickingAreas()) if (identifier.startsWith(names) && !kept.includes(identifier)) areas.removeTickingArea(identifier);
}
// Nobody waits any more for land that was kept when the world was closed
world.afterEvents.worldLoad.subscribe(() => letGo(OURS));

/** Keeps land a little longer. @param {string[]} names */
function rest(names) {
    for (const name of names) resting.add(name);
    system.runTimeout(() => {
        for (const name of names) resting.delete(name);
        letGo();
    }, REST);
}

/** One thing that is done with land. */
export class Turn {
    /** @param {Need} need @param {() => boolean} isNeeded @param {string} [what] */
    constructor(need, isNeeded, what) {
        /** Everybody who waits for it. */
        this.needs = [need];
        this.isNeeded = isNeeded;
        this.what = what;
        /** What it keeps loaded. @type {string[]} */
        this.areas = [];
        /** Whether it has to make room. */
        this.isInTheWay = false;
        /** For the tests: which land came, and how long that took. @type {string[]} */
        this.notes = [];
    }

    /** The tick in which the first of them needs it. What has to make room goes first, so that it ends. */
    get when() {
        return this.isInTheWay ? FIRST.when : Math.min(...this.needs.map(({ when }) => when));
    }

    /** Keeps land loaded until this turn is over, or until it asks for another piece. Returns whether it came. @param {Place} place @param {number} half how far to each side, in blocks */
    async load({ x, z }, half) {
        const areas = world.tickingAreaManager, dimension = world.getDimension("overworld"), area = { dimension, from: { x: x - half, y: 0, z: z - half }, to: { x: x + half - 1, y: 0, z: z + half - 1 } };
        const chunks = [];
        for (let a = x - half; a < x + half; a += 16) for (let c = z - half; c < z + half; c += 16) chunks.push({ x: a, y: 64, z: c });
        let name = "", most = -1, since = 0;
        for (let n = 0; n < PATIENCE; n += 5) {
            // Who rides or flies may be gone before the land is there
            if (this.isInTheWay || n % LOOK === 0 && !this.isNeeded()) throw OVER;
            const count = chunks.filter((chunk) => dimension.isChunkLoaded(chunk)).length;
            if (name && count === chunks.length) {
                // What was asked for before is only let go now. Land that is let go and asked for again at the same moment may never come.
                this.areas = [name];
                letGo();
                if (TESTING) this.notes.push(`${x} ${z} +-${half} came after ${n}`);
                return true;
            }
            if (count > most) [most, since] = [count, n];
            const isFull = areas.chunkCount + chunks.length + FREE > areas.maxChunkCount, now = system.currentTick;
            // Land that is loaded twice takes twice as long, so this is only for what can't wait
            if (!name && isFull && this.when < now + SOON) for (const turn of turns) if (turn.when > now + LONG) turn.isInTheWay = true;
            // And when it gets stuck all the same, it has to be asked for again
            if (name && n - since >= STUCK) {
                areas.removeTickingArea(name);
                this.areas = this.areas.filter((other) => other !== name);
                [name, most, since] = ["", -1, n + 5];
            } else if (!name && (!isFull || [...turns].every(({ when }) => when >= this.when))) {
                if (!areas.hasCapacity(area)) letGo();
                if (!areas.hasCapacity(area)) {
                    this.areas = [];
                    letGo();
                }
                if (areas.hasCapacity(area)) {
                    [name, most, since] = [`${AREA}_${asked++}`, -1, n];
                    this.areas.push(name);
                    areas.createTickingArea(name, area).catch(() => undefined);
                } else if (turns.size === 1 && !resting.size) return false;
                else if (TESTING) this.notes.push(`no room for ${x} ${z}: ${areas.chunkCount} of ${areas.maxChunkCount} chunks`);
            }
            await system.waitTicks(5);
        }
        return false;
    }

    /** Does a long job a little in every tick. @template T @param {import("./slowly.js").Steps<T>} steps */
    slowly(steps) {
        return slowly(steps, this);
    }

    /** The same for a job that changes nothing yet. It ends the turn if nobody comes there any more, or if it has to make room. @template T @param {import("./slowly.js").Steps<T>} steps */
    think(steps) {
        const turn = this;
        return this.slowly((function* () {
            for (let n = 1; ; n++) {
                const { done, value } = steps.next();
                if (done) return value;
                if (turn.isInTheWay || n % OFTEN === 0 && !turn.isNeeded()) throw OVER;
                yield;
            }
        })());
    }

    /** Waits until nobody looks. Returns whether nobody does now. @param {() => boolean} isWatched @param {number} [short] how long it waits while others need land too */
    async untilUnseen(isWatched, short = SHORT) {
        for (let n = 0; isWatched(); n += 10) {
            if (n >= (queue.length || turns.size > 1 ? short : WAIT)) return false;
            await system.waitTicks(10);
        }
        return true;
    }
}

/** What still has to be done. what: nothing else is done at the same time that has the same name. @type {{need: Need, isNeeded: () => boolean, what?: string, job: (turn: Turn) => Promise<void>}[]} */
const queue = [];

/** What can be done now: what somebody needs first, if there is room for it. A player who waits never has to wait for what grows by itself. */
function next() {
    const free = queue.filter(({ need, what }) => {
        const same = what && [...turns].find((turn) => turn.what === what);
        // Now he waits for that one
        if (same && !same.needs.includes(need)) same.needs.push(need);
        return !same;
    });
    if (!free.length) return undefined;
    const first = free.reduce((a, b) => (b.need.when < a.need.when ? b : a)), isFirst = [...turns].every(({ when }) => first.need.when < when), late = system.currentTick + LONG;
    if (first.need.when > late) return turns.size ? undefined : first;
    const count = [...turns].filter(({ when }) => when <= late).length;
    return first.need === AT_ONCE || count < MOST || count === MOST && isFirst ? first : undefined;
}

/** @param {typeof queue[number]} first */
async function start({ need, isNeeded, what, job }) {
    const turn = new Turn(need, isNeeded, what), since = system.currentTick;
    turns.add(turn);
    await job(turn);
    turns.delete(turn);
    rest(turn.areas);
    letGo();
    if (TESTING && turn.notes.length) console.info(`[LAND] ${what ?? "land"}: ${turn.notes.join(", ")}, done after ${system.currentTick - since} ticks, ${Math.round(turn.when - system.currentTick)} before somebody needs it. ${queue.length} are waiting${turns.size ? ", and something else goes on" : ""}`);
    goOn();
}

function goOn() {
    for (let first = next(); first; first = next()) {
        queue.splice(queue.indexOf(first), 1);
        start(first);
    }
}

/** Does something with land as soon as it is its turn. @template T @param {(turn: Turn) => Promise<T>} job @param {Need} [need] in which tick somebody needs it, which can change until then. If it is missing he waits for it @param {() => boolean} [isNeeded] whether it still makes sense. If not, it isn't done, or not any more @param {string} [what] the same thing isn't done twice at the same time @returns {Promise<T | undefined>} */
export const inTurn = (job, need = AT_ONCE, isNeeded = () => true, what = undefined) => new Promise((done, failed) => {
    const waiting = {
        need, isNeeded, what,
        job: (/** @type {Turn} */ turn) => (async () => (isNeeded() ? job(turn) : undefined))().then(done, (error) => {
            if (error !== OVER) return failed(error);
            turn.areas = [];
            if (turn.isInTheWay) queue.push(waiting);
            else done(undefined);
        }),
    };
    queue.push(waiting);
    goOn();
});

/** Keeps the land around a place loaded while something is done there. Nothing is done if it doesn't come. @param {Place & {y?: number}} at @param {(turn: Turn) => Promise<void>} job @param {number} [half] how far to each side, in blocks @param {Need} [need] @param {() => boolean} [isNeeded] @param {string} [what] see inTurn() */
export const stayAt = (at, job, half = 32, need = undefined, isNeeded = undefined, what = undefined) => inTurn(async (turn) => {
    if (await turn.load({ x: Math.floor(at.x / 16) * 16, z: Math.floor(at.z / 16) * 16 }, half)) await job(turn);
}, need, isNeeded, what);
