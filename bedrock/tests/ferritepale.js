// Ferrite caves below real pale gardens, and where they meet what the game builds into caves.
// world: normal
import { BlockVolume, StructureSaveMode, world } from "@minecraft/server";
import { findPlaces, findSeed, goThere, growCaves, isCave, landAt, look, recall, visited } from "./ferritecaves.js";
import { countGames, inBox, visit } from "./ferriteland.js";
import { test } from "./harness.js";

/** How many places it looks at, how far away, and of how many caves the blocks are written down. */
const PLACES = 12, FAR = 16000, SHOWN = 8;
/** @type {{place: {x: number, z: number}, cave: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];

test("caves grow below pale gardens", async (t) => {
    places = await findPlaces(t, "minecraft:pale_garden", FAR);
    await growCaves(t, { biome: "minecraft:pale_garden", places: places.slice(0, PLACES), shown: SHOWN, connected: 0.75, grown });
    // Nothing pink and no normal moss is there
    for (const { cave } of grown.filter(({ cave }) => cave.sign === "opening")) await visit(t, { x: Math.floor(cave.at.x / 16) * 16, z: Math.floor(cave.at.z / 16) * 16 }, 32, async () => {
        const box = (types) => inBox({ x: cave.at.x - 14, y: cave.at.y - 14, z: cave.at.z - 14 }, { x: cave.at.x + 14, y: cave.at.y + 6, z: cave.at.z + 14 }, types).length;
        t.log("opening", cave.at, "pale moss", box(["minecraft:pale_moss_block"]), "carpets", box(["minecraft:pale_moss_carpet"]));
        t.equal(box(["minecraft:pink_petals"]), 0, "petals");
        t.ok(box(["minecraft:pale_moss_block"]) > 0, "no pale moss in the opening");
    });
}, { ticks: 20 * 60 * 30, alone: true });

test("the command brings a player to every kind of cave", (t) => goThere(t, grown), { ticks: 6000, alone: true });

/** What the game builds into caves: how one finds it, and how much of the land around it belongs to it. @type {Record<string, {types: string[], letter: string, half: number, down: number, up: number}>} */
const GAMES = {
    mineshaft: { types: ["minecraft:rail"], letter: "P", half: 20, down: 5, up: 8 },
    "monster room": { types: ["minecraft:mob_spawner"], letter: "c", half: 8, down: 4, up: 7 },
    geode: { types: ["minecraft:amethyst_block"], letter: "G", half: 11, down: 11, up: 11 },
};
/** How far it is from the place, and how high above the hidden block its middle is. */
const ASIDE = [[15, 0, 2], [-10, 12, -3], [0, -15, 5]];

test("mineshafts, monster rooms and geodes stay whole", async (t) => {
    // One of each that the game made somewhere
    const found = {}, all = [...await findPlaces(t, "minecraft:cherry_grove", FAR), ...places];
    for (const place of all) {
        const missing = Object.entries(GAMES).filter(([name]) => !found[name]);
        if (!missing.length) break;
        await visit(t, place, 80, async (dimension) => {
            for (const [name, { types, half, down, up }] of missing) {
                const spots = inBox({ x: place.x - 80 + half, y: -40, z: place.z - 80 + half }, { x: place.x + 79 - half, y: 110, z: place.z + 79 - half }, types);
                for (const at of spots.sort((a, b) => a.x - b.x).filter((_, i) => i % Math.ceil(spots.length / 8) === 0)) {
                    const from = { x: at.x - half, y: at.y - down, z: at.z - half }, to = { x: at.x + half, y: at.y + up, z: at.z + half };
                    // Water and lava would run away at the other place
                    if (found[name] || dimension.containsBlock(new BlockVolume(from, to), { includeTypes: ["minecraft:water", "minecraft:flowing_water", "minecraft:lava", "minecraft:flowing_lava"] }, true)) continue;
                    world.structureManager.createFromWorld(`quality_of_life:test_${name.replace(" ", "_")}`, dimension, from, to, { includeEntities: false, saveMode: StructureSaveMode.Memory });
                    found[name] = { at, spots: spots.length };
                }
            }
        });
    }
    t.log("found", found);
    const met = {}, wrong = [], fresh = [];
    for (const place of all) if (await recall(t, place) === undefined) fresh.push(place);
    for (const [name, { letter, half, down, up }] of Object.entries(GAMES)) {
        for (let n = 0; n < 4 && found[name] && !(met[name] >= 2); n++) {
            const place = fresh.shift();
            if (!place) break;
            // Three of it come into the rock around the place where the rooms will be
            const isThere = await visit(t, place, 48, async (dimension) => {
                const seed = findSeed(place);
                if (!seed) return false;
                for (const [x, z, y] of ASIDE) world.structureManager.place(`quality_of_life:test_${name.replace(" ", "_")}`, dimension, { x: place.x + x - half, y: seed.y + y - Math.round((down + up) / 2), z: place.z + z - half }, { includeEntities: false });
                return true;
            });
            if (!isThere) continue;
            await t.wait(20);
            const before = await landAt(t, place), cave = await visited(t, place);
            if (!isCave(cave)) {
                t.log(name, "at", place, "no cave");
                continue;
            }
            const { near, gone, lost, loose, walk } = await look(t, cave, before);
            t.log(name, "at", place, "size", cave.size, "there", countGames(before), "beside the cave", near, "gone", gone, lost.join(), "loose", loose, walk);
            if (near[letter]) met[name] = (met[name] ?? 0) + 1;
            if (gone || loose) wrong.push(`${name} at ${place.x} ${place.z}: ${gone} gone (${lost}), ${loose} loose`);
        }
    }
    t.log("met", met);
    t.equal(wrong.join("; "), "", "what is wrong");
    for (const name of Object.keys(GAMES)) t.ok(met[name] > 0, `no cave meets a ${name}`);
}, { ticks: 20 * 60 * 20, alone: true });
