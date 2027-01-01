// Ferrite caves below real cherry groves. The world of these tests is a normal one, and everything here was made by the game and grown by the scripts.
// world: normal
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { findPlaces, findSeed, goThere, growCaves, HALF, isCave, look, recall, SEED, visited } from "./ferritecaves.js";
import { ask, inBox, overworld, visit } from "./ferriteland.js";
import { restartTest, test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 20, FAR = 12000, SHOWN = 8;
/** What grew in the first test, for the others. @type {{place: {x: number, z: number}, cave: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];
/** The next place where nobody was yet. */
async function findNew(t) {
    for (const place of places.slice(PLACES)) if (await recall(t, place) === undefined) return place;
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
    t.equal(found.burning + found.loose, 0, "what is wrong");
    t.equal(await visit(t, place, 16, () => findSeed(place)), undefined, "the hidden block");
    t.ok(found.iron >= 3 && found.iron <= 40, `${found.iron} iron ferrite`);
}, { ticks: 6000 });
