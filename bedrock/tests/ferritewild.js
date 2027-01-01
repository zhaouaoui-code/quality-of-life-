// Ferrite caves in real land. The world of these tests is a normal one, and everything here was made by the game and grown by the scripts.
// world: normal
import { BlockVolume, system, world } from "@minecraft/server";
import { ask, dump, examine, inBox, overworld, slowly, visit } from "./ferriteland.js";
import { test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 3, FAR = 9000, SHOWN = 14;
/** No two caves are nearer to each other, and how much land there is around a cave of each size. As in scripts/ferrite/places.js and plan.js. */
const APART = 160, HALF = [48, 64, 80];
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
/** What is there now. */
const look = (t, place, cave) => visit(t, place, HALF[cave.size], (dimension) => slowly(examine(dimension, place, cave, HALF[cave.size])));

test("caves grow in cherry groves", async (t) => {
    for (let first = 0, count = 1; first < count; first += 30) {
        const answer = await ask(t, "places", { from: { x: 0, z: 0 }, far: FAR, first });
        count = answer.count;
        places.push(...answer.places.map(([x, z]) => ({ x, z })));
    }
    t.log(places.length, "places within", FAR);
    const ticks = [], wrong = [];
    let last = Date.now(), longest = 0;
    const clock = system.runInterval(() => {
        longest = Math.max(longest, Date.now() - last);
        last = Date.now();
    });
    t.cleanup.push(() => system.clearRun(clock));
    let connected = 0;
    for (const place of places.slice(0, PLACES)) {
        longest = 0;
        last = Date.now();
        const start = system.currentTick, now = Date.now(), cave = await visited(t, place);
        ticks.push(system.currentTick - start);
        const name = `cave ${place.x} ${place.z}`, time = `${ticks.at(-1)} ticks, ${Date.now() - now} ms, longest tick ${longest} ms`;
        if (!isCave(cave)) {
            t.log(name, cave, time);
            continue;
        }
        grown.push({ place, cave });
        const biome = overworld().getBiome({ ...cave.at, y: cave.at.y + 1 }).id, sunk = overworld().getBiome(cave.room).id;
        const { from, to, ...found } = await look(t, place, cave);
        t.log(name, JSON.stringify(cave), time, JSON.stringify(found), biome, sunk);
        if (found.walk.normal >= 20) connected++;
        for (const [what, is] of /** @type {[string, boolean][]} */ ([
            ["stands in another biome", biome !== "minecraft:cherry_grove"], ["has thermite beside lava", found.besideLava > 0], ["burns", found.burning > 0], ["has its seed left", found.seeds > 0],
            ["has rock that floats", found.loose > 0], ["ends at a chunk", found.border > 1.6], ["has too little iron ferrite", found.iron < 3], ["has too much iron ferrite", found.iron > 26], ["has other ores", found.ores > 0],
            ["has no thermite", found.thermite < 4], ["has no iron ferrite in its walls", found.seen < 1], ["can't be walked through", found.walk.inside < 20],
        ])) if (is) wrong.push(`${name} ${what}`);
        if (grown.length > SHOWN) continue;
        const title = ["cave", place.x, place.z, cave.size, cave.sign ?? "hidden", cave.at.x, cave.at.y, cave.at.z, cave.room.x, cave.room.y, cave.room.z].join("_"), chunk = (n) => Math.floor(n / 16) * 16;
        await visit(t, place, HALF[cave.size], () => dump(t, title, { x: chunk(from.x - 8), y: Math.max(-60, from.y - 6), z: chunk(from.z - 8) }, { x: chunk(to.x + 8) + 15, y: Math.min(319, Math.max(to.y, cave.at.y) + 14), z: chunk(to.z + 8) + 15 }));
    }
    const nearest = Math.min(...grown.flatMap(({ place: a }, i) => grown.slice(i + 1).map(({ place: b }) => Math.hypot(a.x - b.x, a.z - b.z))));
    t.log("caves", grown.length, "of", ticks.length, "connected", connected, "nearest two", nearest, "signs", JSON.stringify(grown.map(({ cave }) => cave.sign ?? "hidden")), "ticks", JSON.stringify(ticks));
    t.equal(wrong.join("; "), "", "what is wrong");
    t.ok(grown.length >= 0.6 * ticks.length, "too few caves");
    t.ok(nearest >= APART, `two caves are ${nearest} blocks apart`);
    t.ok(connected >= 0.8 * grown.length, `only ${connected} have a way to other caves`);
}, { ticks: 4000, alone: true });


test("the same name twice", async (t) => {
    const areas = world.tickingAreaManager, area = (x) => ({ dimension: overworld(), from: { x, y: 0, z: 20000 }, to: { x: x + 31, y: 0, z: 20031 } });
    for (const pause of [0, 1, 2, 5]) {
        await areas.createTickingArea("twice", area(20000 + 100 * pause));
        areas.removeTickingArea("twice");
        if (pause) await t.wait(pause);
        let isDone = false;
        areas.createTickingArea("twice", area(30000 + 100 * pause)).then(() => void (isDone = true), (error) => t.log("error", String(error)));
        await t.wait(300);
        t.log("after a pause of", pause, "the promise is kept:", isDone, "loaded:", overworld().isChunkLoaded({ x: 30016 + 100 * pause, y: 64, z: 20016 }));
        areas.removeTickingArea("twice");
        await t.wait(20);
    }
}, { ticks: 4000, alone: true });
