// Ferrite caves below real pale gardens, and where they meet what the game builds into caves.
// world: normal
// seed: 20261
import { BlockVolume, GameMode, StructureSaveMode, system, world } from "@minecraft/server";
import { ask as askColory } from "./colorytools.js";
import { ask as askCorn } from "./cornland.js";
import { watch } from "./coming.js";
import { findPlaces, goThere, grow, growCaves, isCave, recall } from "./ferritecaves.js";
import { inBox, overworld, visit } from "./ferriteland.js";
import { test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 12, FAR = 16000, SHOWN = 8;
/** @type {{place: {x: number, z: number}, cave: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];

test("caves grow below pale gardens", async (t) => {
    places = await findPlaces(t, "minecraft:pale_garden", FAR);
    // The game doesn't make this land exactly the same each time. Mostly 8 or 9 of 10 are connected, and sometimes 7
    await growCaves(t, { biome: "minecraft:pale_garden", places: places.slice(0, PLACES), shown: SHOWN, connected: 0.6, grown });
    // Nothing pink and no normal moss is there
    for (const { cave } of grown.filter(({ cave }) => cave.sign === "opening")) await visit(t, { x: Math.floor(cave.at.x / 16) * 16, z: Math.floor(cave.at.z / 16) * 16 }, 32, async () => {
        const box = (types) => inBox({ x: cave.at.x - 14, y: cave.at.y - 14, z: cave.at.z - 14 }, { x: cave.at.x + 14, y: cave.at.y + 6, z: cave.at.z + 14 }, types).length;
        t.log("opening", cave.at, "pale moss", box(["minecraft:pale_moss_block"]), "carpets", box(["minecraft:pale_moss_carpet"]));
        t.equal(box(["minecraft:pink_petals"]), 0, "petals");
        t.ok(box(["minecraft:pale_moss_block"]) > 0, "no pale moss in the opening");
    });
}, { ticks: 20 * 60 * 30, alone: true });

test("the command brings a player to every kind of cave", (t) => goThere(t, grown), { ticks: 6000, alone: true });

/** What the game builds into caves: how one finds it, what else is there then, how much of the land around it belongs to it, and where copies of it come: how far from the place, and how high above the hidden block.
 * @type {Record<string, {types: string[], more: string, letter: string, half: number, down: number, up: number, copies: number[][]}>} */
const GAMES = {
    mineshaft: { types: ["minecraft:rail"], more: "minecraft:oak_planks", letter: "P", half: 14, down: 5, up: 8, copies: [[22, 0, 0], [-22, 8, -6]] },
    "monster room": { types: ["minecraft:mob_spawner"], more: "minecraft:mossy_cobblestone", letter: "c", half: 8, down: 4, up: 7, copies: [[15, 0, 2], [-10, 12, -3], [0, -15, 5]] },
    geode: { types: ["minecraft:amethyst_block"], more: "minecraft:smooth_basalt", letter: "G", half: 11, down: 11, up: 11, copies: [[15, 0, 2], [-10, 12, -3], [0, -15, 5]] },
};

test("mineshafts, monster rooms and geodes stay whole", async (t) => {
    // One of each that the game made somewhere
    const found = {}, all = [...await findPlaces(t, "minecraft:cherry_grove", FAR), ...places];
    for (const place of all) {
        const missing = Object.entries(GAMES).filter(([name]) => !found[name]);
        if (!missing.length) break;
        await visit(t, place, 80, async (dimension) => {
            for (const [name, { types, more, half, down, up }] of missing) {
                const spots = inBox({ x: place.x - 80 + half, y: -40, z: place.z - 80 + half }, { x: place.x + 79 - half, y: 110, z: place.z + 79 - half }, types);
                for (const at of spots.sort((a, b) => a.x - b.x).filter((_, i) => i % Math.ceil(spots.length / 8) === 0)) {
                    const from = { x: at.x - half, y: at.y - down, z: at.z - half }, to = { x: at.x + half, y: at.y + up, z: at.z + half }, box = new BlockVolume(from, to);
                    // Water and lava would run away at the other place
                    if (found[name] || !dimension.containsBlock(box, { includeTypes: [more] }, true) || dimension.containsBlock(box, { includeTypes: ["minecraft:water", "minecraft:flowing_water", "minecraft:lava", "minecraft:flowing_lava"] }, true)) continue;
                    world.structureManager.createFromWorld(`quality_of_life:test_${name.replace(" ", "_")}`, dimension, from, to, { includeEntities: false, saveMode: StructureSaveMode.Memory });
                    found[name] = { at, spots: spots.length };
                }
            }
        });
    }
    t.log("found", found);
    const met = {}, wrong = [], fresh = [];
    for (const place of all) if (await recall(t, place) === undefined) fresh.push(place);
    for (const [name, { letter, half, down, up, copies }] of Object.entries(GAMES)) {
        for (let n = 0; n < 6 && found[name] && !(met[name] >= 2); n++) {
            const place = fresh.shift();
            if (!place) break;
            const { cave, before, found: after } = await grow(t, place, (seed) => {
                for (const [x, z, y] of copies) world.structureManager.place(`quality_of_life:test_${name.replace(" ", "_")}`, overworld(), { x: place.x + x - half, y: seed.y + y - Math.round((down + up) / 2), z: place.z + z - half }, { includeEntities: false });
            });
            if (!after) {
                t.log(name, "at", place, before ? "no cave" : "no hidden block");
                continue;
            }
            const { near, gone, elsewhere, lost, loose, walk } = after;
            t.log(name, "at", place, "size", cave.size, "there", before, "beside the cave", near, "gone", gone, lost.join(), "elsewhere", elsewhere, "loose", loose, walk);
            if (near[letter]) met[name] = (met[name] ?? 0) + 1;
            if (gone || loose) wrong.push(`${name} at ${place.x} ${place.z}: ${gone} gone (${lost}), ${loose} loose`);
        }
    }
    t.log("met", met);
    t.equal(wrong.join("; "), "", "what is wrong");
    for (const name of Object.keys(GAMES)) t.ok(met[name] > 0, `no cave meets a ${name}`);
}, { ticks: 20 * 60 * 20, alone: true });

/** The saplingers that somebody feeds, and the ground that they need. Their plants are big, so it takes long to think them out. In so many ticks they have to be gone. */
const FED = { oak: "grass_block", spruce: "podzol", jungle: "grass_block" }, HALF_A_SECOND = 10;

/** Somebody feeds one after the other, high up in the air where there is room for their plants. Returns how many ticks each of them took. @param {any} t @param {{x: number, z: number}} at */
async function feedAll(t, { x, z }) {
    const took = {}, player = t.player(0, 0, 0, { mode: GameMode.Creative });
    for (const [n, [kind, ground]] of Object.entries(FED).entries()) {
        const spot = { x: x + 40 * (n - 1), y: 200, z }, feet = { x: spot.x + 0.5, y: spot.y + 1, z: spot.z + 0.5 };
        overworld().fillBlocks(new BlockVolume({ x: spot.x - 4, y: spot.y, z: spot.z - 4 }, { x: spot.x + 4, y: spot.y, z: spot.z + 4 }), `minecraft:${ground}`);
        const saplinger = overworld().spawnEntity(/** @type {any} */ (`quality_of_life:${kind}_saplinger`), feet);
        player.teleport({ ...feet, z: feet.z + 3 }, { dimension: overworld(), facingLocation: feet });
        t.hold(player, "minecraft:carrot", 3);
        await t.wait(3);
        const start = system.currentTick;
        player.interactWithEntity(saplinger);
        await t.until(() => !saplinger.isValid, 400, `the ${kind} saplinger takes the treat`);
        took[kind] = system.currentTick - start;
    }
    player.disconnect();
    return took;
}

test("who feeds a saplinger doesn't wait for a cave, a maze and a Colory that are built at the same time", async (t) => {
    const here = { from: { x: 0, z: 0 }, far: FAR }, fresh = [];
    for (const place of await findPlaces(t, "minecraft:cherry_grove", FAR)) if (await recall(t, place) === undefined) fresh.push(place);
    const [cave] = fresh, villages = (await askCorn(t, "villages", here)).places.map(([x, z]) => ({ x, z })), colories = (await askColory(t, "places", { ...here, far: 4000 })).places.map(([x, z]) => ({ x, z }));
    const isDone = async () => {
        const now = await recall(t, cave);
        return now === null || isCave(now);
    };
    // Nobody is there yet, and simulated players get no land
    await visit(t, { x: cave.x + 1024, z: cave.z }, 48, async () => {
        // Three come near one of each that isn't there yet and look away, and one more feeds
        for (const { x, z } of [cave, villages[villages.length - 1], colories[colories.length - 1]]) watch(t, { x: x + 200, y: 200, z }, { x: x + 400, y: 70, z });
        await t.wait(150);
        t.ok(!await isDone(), "the cave was done too soon");
        const beside = await feedAll(t, { x: cave.x + 1024, z: cave.z + 24 }), isBusy = !await isDone();
        t.log("ticks until a saplinger has taken its treat, while others grow", beside, isBusy ? "and the cave was still growing then" : "and the cave was done by then");
        while (!await isDone()) await t.wait(20);
        await t.wait(400);
        t.log("and later", await feedAll(t, { x: cave.x + 1024, z: cave.z - 24 }));
        t.ok(isBusy, "the cave was done before all three were fed");
        t.ok(Math.max(...Object.values(beside)) <= HALF_A_SECOND, `it takes ${JSON.stringify(beside)} ticks`);
    });
}, { ticks: 20 * 60 * 4, alone: true });
