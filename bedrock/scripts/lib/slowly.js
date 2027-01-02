// Does long jobs a little in every tick. All of them share one budget, so that ten of them cost a player no more than one.
import { system } from "@minecraft/server";
import { TESTING } from "./testing.js";

/** A long job. Each yield ends a step, and only between two steps it can rest. @template [T=void] @typedef {Generator<void, T, void>} Steps */
/**
 * used: how long it has worked, in milliseconds, counted from where the others were when it came. who: from where it was started, for the tests.
 * @typedef {{steps: Steps<any>, used: number, who: string, done: (value: any) => void, failed: (error: unknown) => void}} Job
 */

/** How long all jobs together may work in a tick, in milliseconds. The game warns as soon as all scripts need 10 on average. What else this add-on does takes 1 to 3, and there may be other add-ons. */
const BUDGET = 5;
/** And how long while a player waits for what they do, or will be there soon. */
const HURRIED = 6;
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
let budget = BUDGET;
/** How many things are done right now that a player waits for. */
let waiting = 0;

/** Takes the job that had the least time so far, so that none waits for ever. */
function next() {
    let first;
    for (const job of jobs) if (!first || job.used < first.used) first = job;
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

function work() {
    left = Math.max(Math.min(left, 0) + (waiting ? Math.max(HURRIED, budget) : budget), -MOST_DEBT);
    for (let job = next(), before = Date.now(); job && left > 0; job = next()) {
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
}

/** Does a long job a little in every tick, and returns what comes out of it. @template T @param {Steps<T>} steps @returns {Promise<T>} */
export function slowly(steps) {
    return new Promise((done, failed) => {
        jobs.add({ steps, used: next()?.used ?? 0, who: TESTING ? callerOf(new Error().stack) : "", done, failed });
        clock ??= system.runInterval(work);
    });
}

/** Starts a long job that nobody waits for. @param {Steps} steps */
export const begin = (steps) => void slowly(steps).catch((error) => console.error(`Armors, Mushrooms, and Conveniences: ${error} ${error instanceof Error ? error.stack : ""}`));

/** Does something that a player waits for. Long jobs get more time until it is done. @template T @param {() => Promise<T>} action @returns {Promise<T>} */
export async function hurried(action) {
    waiting++;
    try {
        return await action();
    } finally {
        waiting--;
    }
}

/** For the tests: how long the jobs took that were started from each place, in milliseconds, how many steps they had, and how long the longest one was. @type {Map<string, {took: number, steps: number, longest: number}>} */
const notes = new Map();
/** @param {string} who @param {number} took */
function note(who, took) {
    const all = notes.get(who) ?? { took: 0, steps: 0, longest: 0 };
    notes.set(who, { took: all.took + took, steps: all.steps + 1, longest: Math.max(all.longest, took) });
}
/** @param {string} [stack] */
const callerOf = (stack = "") => stack.split("\n").map((line) => /([\w/]+\.js:\d+)/.exec(line)?.[1] ?? "").find((place) => place && !place.includes("lib/slowly.js")) ?? "";

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    // Those who look at a hundred caves would wait for hours
    if (id === "quality_of_life:slowly_budget") budget = Number(message) || BUDGET;
    if (id !== "quality_of_life:slowly_ask") return;
    if (notes.size) console.info(`[SLOWLY] ${JSON.stringify([...notes].sort(([, a], [, b]) => b.took - a.took))}`);
    notes.clear();
}, { namespaces: ["quality_of_life"] });
