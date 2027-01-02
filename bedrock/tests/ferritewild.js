// Ferrite caves below real cherry groves. The world of these tests is a normal one, and everything here was made by the game and grown by the scripts.
// world: normal
import { BlockPermutation, BlockVolume, GameMode, system, world } from "@minecraft/server";
import { askWhileLooking, comeTo, watch, WAYS } from "./coming.js";
import { findPlaces, findSeed, goThere, growCaves, HALF, isCave, look, recall, SEED, spikeAt, visited } from "./ferritecaves.js";
import { ask, inBox, overworld, visit } from "./ferriteland.js";
import { restartTest, test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 16, FAR = 12000, SHOWN = 6;
/** What grew in the first test, for the others. @type {{place: {x: number, z: number}, cave: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];
/** The next place where nobody was yet. */
async function findNew(t, all = places.slice(PLACES)) {
    for (const place of all) if (await recall(t, place) === undefined) return place;
    throw new Error("no place is left");
}

test("caves grow in cherry groves", async (t) => {
    places = await findPlaces(t, "minecraft:cherry_grove", FAR);
    await growCaves(t, { biome: "minecraft:cherry_grove", places: places.slice(0, PLACES), shown: SHOWN, connected: 0.8, grown });
}, { ticks: 20 * 60 * 30, alone: true });

test("the command brings a player to every kind of cave", (t) => goThere(t, grown), { ticks: 6000, alone: true });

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

/** What grew there in the end. As long as somebody is in the way or looks, it gives up now and then. @param {any} t @param {{x: number, z: number}} place @param {Promise<any>} growing */
async function inTheEnd(t, place, growing) {
    for (let cave = await growing; ; cave = await visited(t, place)) if (cave !== undefined) return cave;
}

/** From here on nobody sees a cave appear, and from so far away on they grow. */
const SIGHT = 256, NEAR = 640;

test("a cave is there before somebody who comes there can see it", async (t) => {
    const late = [];
    for (const [name, speed] of Object.entries(WAYS)) {
        const place = await findNew(t), { what, away, ticks } = await comeTo(t, place, speed, async () => {
            const cave = await recall(t, place);
            return cave === null || isCave(cave) ? cave : undefined;
        }, { near: NEAR });
        t.log(name, "he is still", away, "blocks away after", ticks, "ticks:", what?.sign ?? what);
        if (away < SIGHT) late.push(`${name} he is only ${away} blocks away`);
    }
    t.equal(late.join("; "), "", "who was there too soon");
}, { ticks: 20 * 60 * 8, alone: true });

/** Whether somebody sees the sign of a cave at a place who looks at another one, but only to that side and neither up nor down. @param {import("@minecraft/server").Vector3} eyes */
function shows(dimension, eyes, looks, place) {
    const way = { x: place.x - eyes.x, y: place.y - eyes.y, z: place.z - eyes.z }, ahead = { x: looks.x - eyes.x, z: looks.z - eyes.z }, far = Math.hypot(way.x, way.y, way.z);
    const isAhead = (way.x * ahead.x + way.z * ahead.z) / Math.hypot(ahead.x, ahead.z) > 0.25 * far;
    const hit = dimension.getBlockFromRay(eyes, { x: way.x / far, y: way.y / far, z: way.z / far }, { maxDistance: Math.abs(way.x) + Math.abs(way.y) + Math.abs(way.z), includePassableBlocks: false });
    return isAhead && (!hit || hit.block.typeId.startsWith("quality_of_life:"));
}

test("nobody sees a cave appear who looks there all the time", async (t) => {
    for (let n = 0; n < 8; n++) {
        const place = await findNew(t);
        let sign;
        await visit(t, place, 96, async (dimension) => {
            const ground = dimension.getTopmostBlock(place).location, at = { x: ground.x + 30, y: ground.y + 40, z: ground.z + 30 }, somebody = watch(t, at, ground), growing = visited(t, place);
            for (let cave; cave === undefined; await t.wait(5)) cave = await recall(t, place);
            await t.wait(300);
            const before = await recall(t, place);
            somebody.lookAt({ ...at, y: at.y + 50 });
            const start = system.currentTick, cave = await inTheEnd(t, place, growing);
            t.log(place, "after 300 ticks", before === "half" ? "it isn't there yet" : before?.sign ?? "nothing shows", "and", system.currentTick - start, "ticks after he looked away", cave?.sign);
            somebody.leave();
            sign = cave?.sign;
            // It may grow if its sign is behind him, or behind a hill or the trees
            if (sign && before !== "half" && !shows(dimension, { ...at, y: at.y + 1.62 }, ground, { ...cave.at, y: cave.at.y + 1.5 })) sign = undefined;
            if (sign) t.equal(before, "half", "the cave while somebody looked there");
        });
        if (sign) return;
    }
    throw new Error("no cave has a sign");
}, { ticks: 20 * 60 * 5, alone: true });

test("the command brings somebody to the nearest cave although he looks towards it", async (t) => {
    for (let n = 0; n < 6; n++) {
        const place = await findNew(t), ground = await visit(t, place, 64, async (dimension) => dimension.getTopmostBlock(place).location), at = { x: ground.x + 60, y: ground.y + 40, z: ground.z + 30 };
        const { location, ticks } = await askWhileLooking(t, at, ground, "ferritecave"), all = (await ask(t, "places", { from: at, far: 1000 })).places.map(([x, z]) => ({ x, z })), skipped = [];
        let nearest;
        for (const one of all) {
            const cave = await recall(t, one);
            if (isCave(cave)) { nearest = cave; break; }
            if (cave !== null) skipped.push(one);
        }
        t.log(place, "after", ticks, "ticks at", location, "nearest", nearest?.sign, nearest?.at, "skipped", skipped);
        t.equal(JSON.stringify(skipped), "[]", "places that are nearer and weren't looked at");
        t.ok(nearest && Math.hypot(location.x - nearest.at.x, location.z - nearest.at.z) < 16, "he isn't at the nearest cave");
        // The others never wait for anybody who looks there
        if (nearest.sign && Math.hypot(nearest.at.x - at.x, nearest.at.z - at.z) < SIGHT) return;
    }
    throw new Error("no cave has a sign");
}, { ticks: 20 * 60 * 6, alone: true });

test("what somebody built stays", async (t) => {
    const place = await findNew(t);
    /** @type {any} */
    let seed;
    const walls = (at, k = 4) => [{ x: at.x - k, y: at.y - k, z: at.z - k }, { x: at.x + k, y: at.y + k, z: at.z + k }];
    await visit(t, place, 32, async (dimension) => {
        seed = findSeed(place);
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

const ROCK = ["stone", "granite", "diorite", "andesite", "tuff", "deepslate"].map((name) => `minecraft:${name}`);
/** Ticks that somebody stands in the way of a cave. */
const STANDS = 300;

test("what somebody does while a cave grows stays", async (t) => {
    for (let n = 0; n < 6; n++) {
        const place = await findNew(t);
        let mine = [];
        let cave, half;
        await visit(t, place, 96, async (dimension) => {
            await t.wait(100);
            const growing = visited(t, place);
            // From then on it is known what the land is like, but nothing is written yet
            for (let now = {}; !now.cave && now.cave !== null; await t.wait(1)) {
                now = await ask(t, "recall", { place });
                if (now.cave === "half") half = now.room;
            }
            if (half) {
                // Somebody digs a tunnel right through the biggest room and its walls, closes it with earth or planks here and there, and stands in it
                for (let x = half.x - 16; x <= half.x + 16; x++) for (const y of [half.y + 2, half.y + 3]) {
                    const block = dimension.getBlock({ x, y, z: half.z });
                    if (!ROCK.includes(block.typeId)) continue;
                    const type = [-11, -3, 8].includes(x - half.x) ? "minecraft:dirt" : [-7, 4, 12].includes(x - half.x) ? "minecraft:oak_planks" : "minecraft:air";
                    block.setType(type);
                    mine.push({ at: block.location, type });
                }
                dimension.setBlockType({ ...half, y: half.y + 1 }, "minecraft:stone");
                const at = t.relative(half), player = t.player(at.x, at.y + 2, at.z);
                await t.wait(STANDS);
                const { x, y, z } = player.location;
                t.log("room", half, "after", STANDS, "ticks the player is at", { x, y, z }, "health", t.health(player));
                t.equal((await ask(t, "recall", { place })).cave, "half", "the cave while somebody stands in its way");
                t.near(y, half.y + 2, 0.1, "the height of the player");
                t.equal(t.health(player), 20, "health");
                player.disconnect();
                // Gravel and water can come in by themselves
                mine = mine.filter(({ at, type }) => dimension.getBlock(at).typeId === type);
            }
            cave = await growing;
            // While others wait for land it gives up after a while. When it tries again, the earth looks like any other earth
            const isLater = cave === undefined;
            if (isLater) cave = await inTheEnd(t, place, visited(t, place));
            const now = {};
            let changed = 0;
            for (const { at, type } of mine) {
                const is = dimension.getBlock(at).typeId;
                now[`${type} ${is}`] = (now[`${type} ${is}`] ?? 0) + 1;
                // And they can come in later
                if (type === "minecraft:dirt" ? is !== type && !isLater : type === "minecraft:oak_planks" ? is !== type : /ferrite|thermite|cobble|ore$/.test(is)) changed++;
            }
            t.log("place", place, "cave", cave, "dug and filled", now);
            t.equal(changed, 0, "blocks that somebody dug or put there and that the cave changed");
        });
        if (cave && mine.length > 30) return;
    }
    throw new Error("nowhere somebody could dig");
}, { ticks: 12000, alone: true });

test("all new land has a mark, also where a Colory may stand", async (t) => {
    const marks = { bedrock: 0, colory: 0 }, half = HALF[2];
    for (const place of places.slice(0, 12)) await visit(t, place, half, (dimension) => {
        for (let x = place.x - half + 8; x < place.x + half; x += 16) for (let z = place.z - half + 8; z < place.z + half; z += 16) {
            const mark = dimension.getBlock({ x, y: -64, z });
            if (mark.typeId === "quality_of_life:colory_seed") marks.colory++;
            else if (mark.permutation.getState("infiniburn_bit")) marks.bedrock++;
        }
    });
    t.log(marks);
    t.equal(marks.bedrock + marks.colory, 12 * (2 * half / 16) ** 2, "chunks with a mark");
}, { ticks: 6000, alone: true });

test("land that is older than the add-on stays as it is", async (t) => {
    // Far from the players of the other tests, or else a cave may grow there already
    const place = await findNew(t, places.slice(PLACES).reverse());
    await visit(t, place, 16, async (dimension) => {
        for (const seed of inBox({ ...place, y: -60 }, { ...place, y: 300 }, [SEED])) dimension.setBlockType(seed, "minecraft:stone");
    });
    const cave = await visited(t, place);
    t.log("place", place, "cave", cave);
    t.equal(cave, null, "what is there");
}, { ticks: 4000, alone: true });

test("no cave digs into older land from the land beside it", async (t) => {
    const all = places.slice(PLACES).reverse();
    for (let n = 0; n < 8; n++) {
        const place = await findNew(t, all), half = HALF[2];
        const isDone = await visit(t, place, half, async (dimension) => {
            await t.wait(200);
            const seed = findSeed(place), corner = { x: place.x - 48, z: place.z + 32 }, mark = { x: corner.x + 8, y: -64, z: corner.z + 8 };
            // Where a Colory may stand is another mark
            if (!seed || dimension.getBlock(mark).typeId !== "minecraft:bedrock") return void await visited(t, place);
            const ferrite = () => {
                let count = 0;
                for (let x = place.x - half; x < place.x + half; x += 32) for (let z = place.z - half; z < place.z + half; z += 32) count += inBox({ x, y: Math.max(-60, seed.y - 52), z }, { x: x + 31, y: seed.y + 30, z: z + 31 }, ["ferrite", "iron_ferrite", "thermite"].map((name) => `quality_of_life:${name}`)).length;
                return count;
            };
            t.equal(ferrite(), 0, "blocks of a cave before it");
            t.equal(dimension.getBlock(mark).permutation.getState("infiniburn_bit"), true, "the mark of new land");
            // One single chunk beside it was there before
            dimension.setBlockType(mark, "minecraft:bedrock");
            t.equal(dimension.getBlock(mark).permutation.getState("infiniburn_bit"), false, "the mark of older land");
            t.equal(await visited(t, place), null, "what is there");
            t.equal(ferrite(), 0, "blocks of a cave beside older land");
            // And it was only for that chunk
            dimension.setBlockPermutation(mark, BlockPermutation.resolve("minecraft:bedrock", { infiniburn_bit: true }));
            dimension.setBlockType(seed, SEED);
            await ask(t, "forget", { place });
            const cave = await visited(t, place), blocks = ferrite();
            t.log("place", place, "in new land there would be", cave, blocks);
            return cave !== null && blocks > 500;
        });
        if (isDone) return;
    }
    throw new Error("no cave grows in new land either");
}, { ticks: 12000, alone: true });

restartTest("a cave that was only thought out when the world was closed waits until somebody comes", async (t) => {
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
    if (world.tickingAreaManager.hasTickingArea("ferrite_restart")) world.tickingAreaManager.removeTickingArea("ferrite_restart");
    const before = await ask(t, "recall", { place }), isThere = () => overworld().isChunkLoaded({ ...place, y: 64 });
    t.log("after opening", JSON.stringify(before));
    t.equal(`${before.cave} ${before.isBegun}`, "half false", "what is known about it");
    // Those that were begun have all the time until here
    await t.until(() => !isThere(), 600, "the land of the test goes away");
    for (let n = 0; n < 60; n++) {
        await t.wait(10);
        t.ok(!isThere(), "its land is loaded, but nobody is there");
    }
    t.equal((await ask(t, "recall", { place })).cave, "half", "the cave while nobody is there");
    const start = system.currentTick, somebody = watch(t, { x: place.x + 290, y: 180, z: place.z }, { x: place.x + 600, y: 180, z: place.z }), cave = await finished(t, place);
    t.log("done", system.currentTick - start, "ticks after somebody came near", JSON.stringify(cave));
    somebody.leave();
    if (!cave) return;
    const found = await look(t, cave);
    t.log(JSON.stringify(found));
    t.equal(found.burning + found.loose, 0, "what is wrong");
    t.equal(await visit(t, place, 16, () => findSeed(place)), undefined, "the hidden block");
    t.ok(found.iron >= 3 && found.iron <= 40, `${found.iron} iron ferrite`);
}, { ticks: 6000 });

/** What is there above the ground and right below it. */
const surface = (t, { at }) => visit(t, { x: Math.floor(at.x / 16) * 16, z: Math.floor(at.z / 16) * 16 }, 32, () => ({ spike: spikeAt(at).sort().join(" | "), ferrite: inBox({ x: at.x - 4, y: at.y - 2, z: at.z - 4 }, { x: at.x + 4, y: at.y + 9, z: at.z + 4 }, ["quality_of_life:ferrite"]).length }));

restartTest("a spike that was there already when the world was closed gets no second one on top", async (t) => {
    const all = [];
    for (const { place, cave } of grown.filter(({ cave }) => cave.sign === "spike").slice(0, 3)) all.push({ place, cave, before: await surface(t, cave) });
    await t.together();
    for (const { place } of all) t.equal((await ask(t, "undo", { place })).cave, "half", "a cave that isn't done");
    return all;
}, async (t, all) => {
    t.ok(all.length > 0, "there is no spike");
    for (const { place, cave, before } of all) {
        const again = await finished(t, place), after = await surface(t, cave);
        t.log("spike", cave.at, before, "after opening", after);
        t.equal(JSON.stringify(again), JSON.stringify(cave), "the cave");
        t.equal(JSON.stringify(after), JSON.stringify(before), "the spike");
    }
}, { ticks: 6000 });
