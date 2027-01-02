/** Lets the tests ask where Colories are, have them built, and try how long jobs share the time. */
import { system } from "@minecraft/server";
import { slowly } from "../lib/slowly.js";
import { TESTING } from "../lib/testing.js";
import { visited } from "./growing.js";
import { placesAround, recall, remember } from "./places.js";

/** Long jobs of all kinds at the same time. Tells how many milliseconds they worked in each tick, and after how many ticks each one was done. */
async function work() {
    const start = system.currentTick, /** @type {number[]} */ busy = [], /** @type {Record<string, number>} */ done = {};
    /** @param {number} millis */
    const wait = (millis) => {
        const end = Date.now() + millis, tick = system.currentTick - start;
        while (Date.now() < end);
        busy[tick] = (busy[tick] ?? 0) + millis;
    };
    /** @param {number} count @param {number} millis */
    function* steps(count, millis) {
        for (let i = 0; i < count; i++) {
            wait(millis);
            yield;
        }
    }
    function* wrong() {
        yield;
        throw new Error("this one goes wrong");
    }
    /** @param {string} name @param {Generator<void, void, void>} job */
    const run = (name, job) => slowly(job).catch(({ message }) => (name = message)).then(() => void (done[name] = system.currentTick - start));
    const jobs = [0, 1, 2, 3, 4].map((i) => run(`job ${i}`, steps(60, 1)));
    jobs.push(run("", wrong()), run("one long step", steps(1, 60)));
    await system.waitTicks(20);
    await Promise.all([...jobs, run("the last one", steps(20, 1))]);
    return { busy: Array.from(busy, (millis) => millis ?? 0), done };
}

/** @param {any} question */
async function answerTo({ what, from, far, place, dome: told }) {
    if (what === "places") return { places: (await slowly(placesAround(from, far))).map(({ x, z }) => [x, z]) };
    if (what === "jobs") return work();
    // As if the game had ended before it saved what really became of a place
    if (what === "remember") return void remember(place, told);
    const start = system.currentTick, dome = what === "visit" ? await visited(place) : recall(place);
    return { dome, ticks: system.currentTick - start };
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:colory_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer = {}) => system.sendScriptEvent("quality_of_life:colory_answer", JSON.stringify({ number: question.number, ...answer }));
    answerTo(question).then(answer, (error) => answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` }));
}, { namespaces: ["quality_of_life"] });
