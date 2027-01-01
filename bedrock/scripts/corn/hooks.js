/** Lets the tests ask where corn mazes are, and have them grow. */
import { system, world } from "@minecraft/server";
import { Dice } from "../ferrite/dice.js";
import { slowly, stayAt } from "../ferrite/growing.js";
import { TESTING } from "../lib/testing.js";
import { build, clear } from "./building.js";
import { Ground } from "./ground.js";
import { planAt, visited } from "./growing.js";
import { makeMaze } from "./maze.js";
import { candidates, leveled } from "./site.js";
import { recall, remember, villagesAround } from "./villages.js";

/** Builds a maze at any place, or only a part of it, as if the world was closed in the middle of it. @param {any} question */
async function buildAt({ middle, turn, number, wood = "oak", steps = Infinity, village }) {
    const dimension = world.getDimension("overworld"), ground = new Ground(dimension, { x: (middle.x >> 4) * 16 - 32, z: (middle.z >> 4) * 16 - 32 }, 80);
    await slowly(ground.read());
    const found = await slowly(planAt(ground, { middle, turn }, { number, wood }));
    if (!found) return null;
    if (village) remember(village, { plan: found.plan });
    clear(dimension, found.felled);
    const job = build(dimension, found.plan);
    if (steps === Infinity) return slowly(job);
    for (let n = 0; n < steps; n++) job.next();
    return null;
}

/** Why a village has no maze: how many of its columns belong to houses, how many places there are, how many of them are level enough, and where the trees can be felled. @param {{x: number, z: number}} village */
async function examine({ x, z }) {
    const dimension = world.getDimension("overworld"), ground = new Ground(dimension, { x: x - 96, z: z - 96 }, 192);
    /** @type {object} */
    let found = {};
    await stayAt({ x, y: 0, z }, async () => {
        await slowly(ground.read());
        const places = await slowly(candidates(ground, new Dice(1))), level = places.filter((place) => leveled(ground, place));
        let free = 0;
        for (const place of level) if (await slowly(planAt(ground, place, { number: 1, wood: "oak" }))) free++;
        found = { houses: ground.houses, fresh: ground.isNew.reduce((sum, one) => sum + one, 0) / ground.isNew.length, places: places.length, level: level.length, free };
    }, 96);
    return found;
}

/** @param {any} question */
async function answerTo({ what, from, far, first = 0, place, number, ...more }) {
    if (what === "villages") {
        const all = await slowly(villagesAround(from, far));
        return { count: all.length, places: all.slice(first, first + 30).map(({ x, z }) => [x, z]) };
    }
    if (what === "ways") return { maze: { ...makeMaze(number), walls: [...makeMaze(number).walls].join("") } };
    if (what === "build") return { maze: await buildAt({ number, ...more }) };
    if (what === "why") return { why: await examine(place) };
    return { maze: what === "visit" ? await visited(place) : recall(place) };
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:corn_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer) => system.sendScriptEvent("quality_of_life:corn_answer", JSON.stringify({ asked: question.asked, ...answer }));
    answerTo(question).then(answer, (error) => answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` }));
}, { namespaces: ["quality_of_life"] });
