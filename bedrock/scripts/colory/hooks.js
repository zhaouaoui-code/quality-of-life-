/** Lets the tests ask where Colories are, and have them built. */
import { system } from "@minecraft/server";
import { slowly } from "../lib/slowly.js";
import { TESTING } from "../lib/testing.js";
import { visited } from "./growing.js";
import { placesAround, recall, remember } from "./places.js";

import { bench, bench2 } from "./old.js";
/** @param {any} question */
async function answerTo({ what, from, far, place, dome: told }) {
    if (what === "places") return { places: (await slowly(placesAround(from, far))).map(({ x, z }) => [x, z]) };
    if (what === "bench") return void await bench(place);
    if (what === "bench2") return void await bench2(place);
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
