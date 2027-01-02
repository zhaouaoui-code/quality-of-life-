/** Lets the tests ask where caves are, and have them grow. */
import { system } from "@minecraft/server";
import { slowly } from "../lib/slowly.js";
import { TESTING } from "../lib/testing.js";
import { visited } from "./growing.js";
import { forget, isHalf, kindOf, placesAround, recall, remember } from "./places.js";
import { depthOf } from "./way.js";

/** Caves that were seen while they were half done. @type {Map<string, import("./places.js").Half>} */
const halves = new Map();
/** Waits for the plan of a cave that grows right now. @param {import("./places.js").Place} place */
function keepHalf(place) {
    const clock = system.runInterval(() => {
        const now = recall(place);
        if (isHalf(now)) halves.set(`${place.x} ${place.z}`, now);
        if (now !== undefined) system.clearRun(clock);
    });
}

/** @param {any} question */
async function answerTo({ what, from, far, first = 0, place, cave, feet, isBegun = true }) {
    if (what === "places") {
        const all = await slowly(placesAround(from, far));
        return { count: all.length, places: all.slice(first, first + 30).map((place) => [place.x, place.z, kindOf(place).biomes[0]]) };
    }
    if (what === "depth") return { depth: depthOf(cave, feet) };
    if (what === "forget") forget(place);
    // As if the world was closed when a cave was written, but before that was remembered, or when it was only thought out
    const half = halves.get(`${place.x} ${place.z}`);
    if (what === "undo" && half) remember(place, { ...half, isBegun });
    if (what === "visit") keepHalf(place);
    const known = what === "visit" ? await visited(place) : recall(place);
    if (!isHalf(known)) return { cave: known };
    // A plan is too long for an answer
    const { rooms: [room], low = 0, half: wide = 0 } = known.plan;
    return { cave: "half", isBegun: Boolean(known.isBegun), length: JSON.stringify(known).length, room: { x: Math.round(place.x - wide + room.x), y: Math.round(low + room.y), z: Math.round(place.z - wide + room.z) } };
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:ferrite_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer) => system.sendScriptEvent("quality_of_life:ferrite_answer", JSON.stringify({ number: question.number, ...answer }));
    answerTo(question).then(answer, (error) => answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` }));
}, { namespaces: ["quality_of_life"] });
