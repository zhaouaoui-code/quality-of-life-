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
    const ticks = [], wrong = [];
    let last = Date.now(), longest = 0;
    const clock = system.runInterval(() => {
        longest = Math.max(longest, Date.now() - last);
        last = Date.now();
    });
    t.cleanup.push(() => system.clearRun(clock));
    let connected = 0, blocks = 0, straight = 0;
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
        const [{ from, to, ...found }, biome, sunk] = await visit(t, around(cave), HALF[cave.size], async (dimension) => [
            await slowly(examine(dimension, around(cave), cave, HALF[cave.size])), dimension.getBiome({ ...cave.at, y: cave.at.y + 1 }).id, dimension.getBiome(cave.room).id,
        ]);
        t.log(name, JSON.stringify(cave), time, JSON.stringify(found), biome, sunk);
        if (found.walk.normal >= 5) connected++;
        blocks += found.ferrite;
        straight += found.ferrite * found.border;
        for (const [what, is] of /** @type {[string, boolean][]} */ ([
            ["stands in another biome", biome !== "minecraft:cherry_grove"], ["has thermite beside lava", found.besideLava > 0], ["burns", found.burning > 0], ["has its seed left", found.seeds > 0],
            ["has rock that floats", found.loose > 0], ["ends at a chunk", found.border > 3.5], ["has too little iron ferrite", found.iron < 3], ["has too much iron ferrite", found.iron > 26], ["has other ores", found.ores > 0],
            ["has no thermite", found.thermite < 4], ["has no iron ferrite in its walls", found.seen < 1], ["can't be walked through", found.walk.inside < 20],
        ])) if (is) wrong.push(`${name} ${what}`);
        if (grown.length > SHOWN) continue;
        const title = ["cave", place.x, place.z, cave.size, cave.sign ?? "hidden", cave.at.x, cave.at.y, cave.at.z, cave.room.x, cave.room.y, cave.room.z].join("_"), chunk = (n) => Math.floor(n / 16) * 16;
        await visit(t, around(cave), HALF[cave.size], () => dump(t, title, { x: chunk(from.x - 8), y: Math.max(-60, from.y - 6), z: chunk(from.z - 8) }, { x: chunk(to.x + 8) + 15, y: Math.min(319, Math.max(to.y, cave.at.y) + 14), z: chunk(to.z + 8) + 15 }));
    }
    const nearest = Math.min(...grown.flatMap(({ cave: { middle: a } }, i) => grown.slice(i + 1).map(({ cave: { middle: b } }) => Math.hypot(a.x - b.x, a.z - b.z))));
    t.log("caves", grown.length, "of", ticks.length, "connected", connected, "nearest two", nearest, "edges of chunks", straight / blocks, "signs", JSON.stringify(grown.map(({ cave }) => cave.sign ?? "hidden")), "ticks", JSON.stringify(ticks));
    t.equal(wrong.join("; "), "", "what is wrong");
    t.ok(grown.length >= 0.7 * ticks.length, "too few caves");
    t.ok(straight < 1.3 * blocks, "the ferrite ends at the edges of chunks too often");
    t.ok(nearest >= APART, `two caves are ${nearest} blocks apart`);
    t.ok(connected >= 0.8 * grown.length, `only ${connected} have a way to other caves`);
}, { ticks: 20 * 60 * 30, alone: true });

test("the command brings a player to every kind of cave", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    for (const sign of ["opening", "spike", undefined]) {
        for (const { cave, place } of grown.filter(({ cave }) => cave.sign === sign).slice(0, 2)) {
            player.teleport({ x: cave.at.x + 30, y: 200, z: cave.at.z + 30 }, { dimension: overworld() });
            await t.wait(10);
            const start = system.currentTick;
            player.runCommand(sign ? "ferritecave" : "quality_of_life:ferritecave");
            await t.until(() => Math.hypot(player.location.x - cave.at.x, player.location.z - cave.at.z) < 20 && player.location.y < 199, 600, `brought to ${place.x} ${place.z}`);
            const ticks = system.currentTick - start;
            await t.wait(25);
            const { x, y, z } = player.location, feet = { x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) };
            const column = [-1, 0, 1].map((up) => overworld().getBlock({ ...feet, y: feet.y + up })?.typeId ?? "nothing"), away = Math.hypot(cave.at.x + 0.5 - x, cave.at.z + 0.5 - z);
            const yaw = Math.atan2(x - cave.at.x - 0.5, cave.at.z + 0.5 - z) * 180 / Math.PI, aside = ((player.getRotation().y - yaw) % 360 + 540) % 360 - 180;
            t.log(sign ?? "hidden", "after", ticks, "ticks", away, "blocks away, looks aside by", aside, "stands on", column.join());
            t.ok(!/air|water|leaves|log/.test(column[0]) && !/water|leaves|log/.test(column[1]) && column[2] === "minecraft:air", `where the player stands: ${column.join()}`);
            t.ok(overworld().getTopmostBlock(feet, feet.y + 40)?.y === feet.y - 1 || /leaves|log/.test(overworld().getTopmostBlock(feet)?.typeId ?? ""), "the player stands below something");
            if (sign) {
                t.ok(away >= 4 && away <= 13, `${away} blocks away from the ${sign}`);
                t.near(aside, 0, 15, "the way the player looks");
            } else t.ok(away < 8, `${away} blocks away from where the cave is`);
        }
    }
}, { ticks: 6000, alone: true });

/** Waits until the add-on is done with a place by itself. */
async function finished(t, place) {
    for (let n = 0; n < 2400; n += 10) {
        const cave = await recall(t, place);
        if (cave === null || isCave(cave)) return cave;
        await t.wait(10);
    }
    throw new Error("the cave is never done");
}

test("a cave grows before anybody is there", async (t) => {
    const place = await findNew(t);
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(5);
    player.teleport({ x: place.x + 290, y: 180, z: place.z }, { dimension: overworld() });
    const start = system.currentTick, cave = await finished(t, place);
    t.log("done", system.currentTick - start, "ticks after somebody came near", JSON.stringify(cave));
}, { ticks: 4000, alone: true });

test("what somebody built stays", async (t) => {
    const place = await findNew(t);
    /** @type {import("@minecraft/server").Vector3 | undefined} */
    let seed;
    const walls = (at, k = 4) => [{ x: at.x - k, y: at.y - k, z: at.z - k }, { x: at.x + k, y: at.y + k, z: at.z + k }];
    await visit(t, place, 32, async (dimension) => {
        seed = inBox({ ...place, y: -60 }, { ...place, y: 300 }, [SEED])[0];
        if (!seed) return;
        // A house right below the hidden block
        const house = { ...seed, y: seed.y - 8 }, [a, b] = walls(house);
        dimension.fillBlocks(new BlockVolume(a, b), "minecraft:oak_planks");
        dimension.fillBlocks(new BlockVolume({ x: a.x + 1, y: a.y + 1, z: a.z + 1 }, { x: b.x - 1, y: b.y - 1, z: b.z - 1 }), "minecraft:air");
        dimension.setBlockType(house, "minecraft:chest");
    });
    const cave = await visited(t, place);
    t.log("seed", JSON.stringify(seed), "cave", JSON.stringify(cave));
    if (!seed) return;
    const house = { ...seed, y: seed.y - 8 }, [a, b] = walls(house);
    await visit(t, place, 32, async () => {
        t.equal(inBox(a, b, ["minecraft:oak_planks"]).length, 9 ** 3 - 7 ** 3, "planks of the house");
        t.equal(inBox(a, b, ["minecraft:chest"]).length, 1, "the chest");
        t.equal(inBox(a, b, ["minecraft:air"]).length, 7 ** 3 - 1, "the air in the house");
    });
}, { ticks: 6000, alone: true });

test("land that is older than the add-on stays as it is", async (t) => {
    const place = await findNew(t);
    await visit(t, place, 16, async (dimension) => {
        for (const seed of inBox({ ...place, y: -60 }, { ...place, y: 300 }, [SEED])) dimension.setBlockType(seed, "minecraft:stone");
    });
    t.equal(await visited(t, place), null, "what is there");
}, { ticks: 4000, alone: true });

restartTest("a cave goes on growing after the world was closed", async (t) => {
    const place = await findNew(t);
    // The land is there already, so that the cave starts at once
    const far = HALF[2];
    await world.tickingAreaManager.createTickingArea("ferrite_restart", { dimension: overworld(), from: { x: place.x - far, y: 0, z: place.z - far }, to: { x: place.x + far - 1, y: 0, z: place.z + far - 1 } });
    await t.wait(400);
    await t.together();
    visited(t, place).catch(() => undefined);
    for (let n = 0; n < 600 && await recall(t, place) === undefined; n++) await t.wait(1);
    t.log("before closing", JSON.stringify(await ask(t, "recall", { place })));
    return place;
}, async (t, place) => {
    const start = system.currentTick;
    t.log("after opening", JSON.stringify(await ask(t, "recall", { place })));
    const cave = await finished(t, place);
    t.log("done after", system.currentTick - start, JSON.stringify(cave));
    if (world.tickingAreaManager.hasTickingArea("ferrite_restart")) world.tickingAreaManager.removeTickingArea("ferrite_restart");
    if (!cave) return;
    const found = await look(t, cave);
    t.log(JSON.stringify(found));
    t.equal(found.seeds + found.burning + found.loose, 0, "what is wrong");
    t.ok(found.iron >= 3 && found.iron <= 40, `${found.iron} iron ferrite`);
}, { ticks: 6000 });
