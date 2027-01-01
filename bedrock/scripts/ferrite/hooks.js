/** Lets the tests ask where caves are, and have them grow. */
import { system } from "@minecraft/server";
import { TESTING } from "../lib/testing.js";
import { slowly, told, visited } from "./growing.js";
import { isHalf, kindOf, placesAround, recall } from "./places.js";

/** @param {any} question */
async function answerTo({ what, from, far, first = 0, place }) {
    if (what === "places") {
        const all = await slowly(placesAround(from, far));
        return { count: all.length, places: all.slice(first, first + 30).map((place) => [place.x, place.z, kindOf(place).biomes[0]]) };
    }
    if (what === "tell") return { told: await told(place) };
    const known = what === "visit" ? await visited(place) : recall(place);
    // A plan is too long for an answer
    return { cave: isHalf(known) ? "half" : known, length: JSON.stringify(known)?.length };
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:ferrite_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer) => system.sendScriptEvent("quality_of_life:ferrite_answer", JSON.stringify({ number: question.number, ...answer }));
    answerTo(question).then(answer, (error) => answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` }));
}, { namespaces: ["quality_of_life"] });
