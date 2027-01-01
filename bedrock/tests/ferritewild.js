// Ferrite caves in real land. The world of these tests is a normal one, and everything here was made by the game and grown by the scripts.
// world: normal
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { ask, dump, examine, inBox, overworld, slowly, visit } from "./ferriteland.js";
import { restartTest, test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 22, FAR = 12000, SHOWN = 14;
/** No two caves are nearer to each other, and how much land there is around a cave of each size. As in scripts/ferrite/places.js and plan.js. */
const APART = 160, HALF = [64, 80, 96];
const SEED = "quality_of_life:ferrite_cave_seed";
/** What grew in the first test, for the others. @type {{place: {x: number, z: number}, cave: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];
const isCave = (what) => Boolean(what?.room);
const recall = async (t, place) => (await ask(t, "recall", { place })).cave;
const visited = async (t, place) => (await ask(t, "visit", { place })).cave;
/** The next place where nobody was yet. */
async function findNew(t) {
    for (const place of places.slice(PLACES)) if (await recall(t, place) === undefined) return place;
    throw new Error("no place is left");
}
/** The land around a cave, in whole chunks. */
const around = ({ middle }) => ({ x: Math.round(middle.x / 16) * 16, z: Math.round(middle.z / 16) * 16 });
/** What is there now. */
const look = (t, cave) => visit(t, around(cave), HALF[cave.size], (dimension) => slowly(examine(dimension, around(cave), cave, HALF[cave.size])));

test("caves grow in cherry groves", async (t) => {
    for (let first = 0, count = 1; first < count; first += 30) {
        const answer = await ask(t, "places", { from: { x: 0, z: 0 }, far: FAR, first });
        count = answer.count;
        places.push(...answer.places.map(([x, z]) => ({ x, z })));
    }
    t.log(places.length, "places within", FAR);
    for (const place of places) await visited(t, place);
}, { ticks: 20 * 60 * 30, alone: true });

