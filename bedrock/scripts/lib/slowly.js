// Does long jobs a little in every tick. All of them share one budget, so that ten of them cost a player no more than one. What somebody needs first comes first.
import { system } from "@minecraft/server";
import { TESTING } from "./testing.js";

/** A long job. Each yield ends a step, and only between two steps it can rest. @template [T=void] @typedef {Generator<void, T, void>} Steps */
/** In which tick somebody needs something. That can change while it is being done. @typedef {{when: number}} Need */
/**
 * when: what it says in this tick. used: how long it has worked, in milliseconds, counted from where the others were when it came. who: from where it was started, for the tests.
 * @typedef {{steps: Steps<any>, need: Need, when: number, used: number, who: string, done: (value: any) => void, failed: (error: unknown) => void}} Job
 */

/** A player waits for it. That comes before everything that grows by itself. @type {Need} */
export const AT_ONCE = { when: -Infinity };
/** And so does what only takes a moment, and is done again and again. @type {Need} */
export const SHORT = { when: -1e9 };
/** How long all jobs together may work in a tick, in milliseconds. The game warns as soon as all scripts need 10 on average. What else this add-on does takes 1 to 3, and there may be other add-ons. */
const BUDGET = 4;
/** And how long while a player waits, or will be there in fewer ticks than this. */
const HURRIED = 5, URGENT = 1000;
/** They only work that long, unless a player waits, while ticks take longer than this on average: the game has more to do than it can. A single one that is late means nothing. */
const LITTLE = 3, LATE = 60, TICK = 50, SMOOTH = 8;
/** Who waits for something short gets it sooner: so many milliseconds more in a tick until so many are used up. So many of those come back in each tick, and until all are back the others only get little. */
const MORE = 10, SPARE = 100, BACK = 1;
/** What a step took too long is taken off the next ticks, but never more than this. A phone that was asleep would work on nothing for hours. */
const MOST_DEBT = 1000;
/** Every step counts a little, because the clock only knows whole milliseconds. */
const LEAST = 0.02;

/** @type {Set<Job>} */
const jobs = new Set();
/** @type {number | undefined} */
let clock;
/** What is left of the budget. Less than 0 if a step took too long. */
let left = 0;
/** When the last tick began, or 0 if nothing was done then, and how long a tick takes on average. */
let last = 0, pace = TICK;
/** What is left for those who wait, and since when. */
let spare = SPARE, since = 0;
/** For the tests: how long they may always work. */
let least = 0;

/** Takes the job that somebody needs first. Those that are needed at the same time take turns. Time goes on, so that none waits for ever. */
function next() {
    /** @type {Job | undefined} */
    let first;
    for (const job of jobs) if (!first || job.when < first.when || job.when === first.when && job.used < first.used) first = job;
    return first;
}

/** Does one step. @param {Job} job */
function step(job) {
    try {
        const { done, value } = job.steps.next();
        if (!done) return;
        jobs.delete(job);
        job.done(value);
    } catch (error) {
        // The others go on
        jobs.delete(job);
        job.failed(error);
    }
}

/** How long the jobs may work in this tick. */
function budget() {
    const now = system.currentTick, soon = [...jobs].filter(({ need, when }) => need !== SHORT && when - now < URGENT);
    spare = Math.min(SPARE, spare + (now - since) * BACK);
    since = now;
    if (soon.some(({ when }) => when === AT_ONCE.when)) {
        const more = Math.min(MORE, spare);
        spare -= more;
        return HURRIED + more;
    }
    return pace > LATE || spare < SPARE ? LITTLE : soon.length ? HURRIED : BUDGET;
}

function work() {
    const start = Date.now();
    if (last) pace += (start - last - pace) / SMOOTH;
    last = start;
    for (const job of jobs) job.when = job.need.when;
    left = Math.max(Math.min(left, 0) + Math.max(least, budget()), -MOST_DEBT);
    for (let job = next(), before = start; job && left > 0; job = next()) {
        step(job);
        const now = Date.now(), took = Math.max(0, now - before);
        before = now;
        left -= took;
        job.used += took + LEAST;
        if (TESTING) note(job.who, took);
    }
    if (jobs.size || clock === undefined) return;
    system.clearRun(clock);
    clock = undefined;
    last = 0;
}

/** Does a long job a little in every tick, and returns what comes out of it. @template T @param {Steps<T>} steps @param {Need} [need] @returns {Promise<T>} */
export function slowly(steps, need = SHORT) {
    const others = [...jobs].filter((job) => job.need.when === need.when).map(({ used }) => used);
    return new Promise((done, failed) => {
        jobs.add({ steps, need, when: need.when, used: others.length ? Math.min(...others) : 0, who: TESTING ? callerOf(new Error().stack) : "", done, failed });
        clock ??= system.runInterval(work);
    });
}

/** Starts a long job whose result nobody waits for. @param {Steps} steps @param {Need} [need] */
export const begin = (steps, need) => void slowly(steps, need).catch((error) => console.error(`Armors, Mushrooms, and Conveniences: ${error} ${error instanceof Error ? error.stack : ""}`));

/** For the tests: how long the jobs took that were started from each place, in milliseconds, how many steps they had, and how long the longest one was. @type {Map<string, {took: number, steps: number, longest: number}>} */
const notes = new Map();
/** @param {string} who @param {number} took */
function note(who, took) {
    if (took > 50) console.info(`[SLOWLY] one step of ${who} took ${took} ms`);
    const all = notes.get(who) ?? { took: 0, steps: 0, longest: 0 };
    notes.set(who, { took: all.took + took, steps: all.steps + 1, longest: Math.max(all.longest, took) });
}
/** @param {string} [stack] */
const callerOf = (stack = "") => stack.split("\n").map((line) => /([\w/]+\.js:\d+)/.exec(line)?.[1] ?? "").find((place) => place && !/lib\/(slowly|staying)\.js/.test(place)) ?? "";

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    // Those who look at a hundred caves would wait for hours
    if (id === "quality_of_life:slowly_budget") least = Number(message) || 0;
    if (id !== "quality_of_life:slowly_ask") return;
    if (notes.size) console.info(`[SLOWLY] ${JSON.stringify([...notes].sort(([, a], [, b]) => b.took - a.took))}`);
    notes.clear();
}, { namespaces: ["quality_of_life"] });
