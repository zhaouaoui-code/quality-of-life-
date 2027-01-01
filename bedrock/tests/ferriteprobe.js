// world: normal
// Small tries: what the game allows for the ferrite caves, and how long it takes.
import { BlockPermutation, BlockVolume, ListBlockVolume, system, world } from "@minecraft/server";
import { dump, inBox, isCherry, listed, overworld, SPACING, startIn, visit } from "./ferriteland.js";
import { test } from "./harness.js";

const SEED = "quality_of_life:ferrite_cave_seed", MARK = "quality_of_life:new_land", FERRITE = "quality_of_life:ferrite";
const timed = (action) => {
    const start = Date.now();
    const result = action();
    return [Date.now() - start, result];
};

test("cherry groves", async (t) => {
    for (const size of [1, 16, 32, 33, 64]) {
        let answer;
        try { answer = overworld().calculateClosestBiomeFromSeed({ x: 0, y: 100, z: 0 }, overworld().getBiome({ x: 0, y: 100, z: 0 }).id, { boundingSize: { x: size, y: 64, z: size } }); } catch (error) { answer = `${error}`; }
        t.log("box of", size, answer);
    }
    // A map of cherry groves, and how many squares of a size have a start in them
    const far = 6000, step = 32, wide = Math.floor(2 * far / step), map = [];
    let start = Date.now();
    for (let i = 0; i < wide; i++) {
        map.push(Array.from({ length: wide }, (_, j) => isCherry(-far + i * step, -far + j * step)));
        if (Date.now() - start > 300) {
            await system.waitTicks(1);
            start = Date.now();
        }
    }
    const groves = [], seen = new Set();
    for (let i = 0; i < wide; i++) {
        for (let j = 0; j < wide; j++) {
            if (!map[i][j] || seen.has(i * wide + j)) continue;
            const todo = [[i, j]], all = [];
            seen.add(i * wide + j);
            while (todo.length) {
                const [a, b] = todo.pop();
                all.push([a, b]);
                for (const [c, d] of [[a + 1, b], [a - 1, b], [a, b + 1], [a, b - 1]]) if (map[c]?.[d] && !seen.has(c * wide + d)) {
                    seen.add(c * wide + d);
                    todo.push([c, d]);
                }
            }
            if (all.length >= 4) groves.push(all);
        }
    }
    t.log(groves.length, "groves, sizes in squares of 32:", groves.map((g) => g.length).sort((a, b) => b - a).join(" "));
    for (const [spacing, separation] of [[5, 2], [7, 3], [10, 4], [14, 6], [17, 8], [19, 9], [21, 10], [23, 10], [25, 10]]) {
        const has = new Set();
        let caves = 0;
        const around = Math.floor(far / 16 / spacing);
        for (let x = -around; x < around; x++) {
            for (let z = -around; z < around; z++) {
                const at = startIn(x, z, spacing, separation), i = Math.round((at.x + far) / step), j = Math.round((at.z + far) / step);
                if (!map[i]?.[j]) continue;
                caves++;
                const grove = groves.findIndex((g) => g.some(([a, b]) => a === i && b === j));
                if (grove >= 0) has.add(grove);
            }
        }
        t.log(spacing, separation, caves, "starts,", has.size, "of", groves.length, "groves have one");
    }
}, { ticks: 30000, alone: true });

test("land and speed", async (t) => {
    const places = [];
    for (let x = -16; x <= 16; x++) for (let z = -16; z <= 16; z++) {
        const place = startIn(x, z);
        if (isCherry(place.x, place.z)) places.push(place);
    }
    places.sort((a, b) => Math.hypot(a.x, a.z) - Math.hypot(b.x, b.z));
    t.log(places.length, "starts in cherry groves within", 16 * SPACING * 16, places.slice(0, 40));
    let dumped = 0;
    for (const place of places.slice(0, 14)) {
        const asked = system.currentTick;
        await visit(t, place, 72, async (dimension) => {
            const ready = system.currentTick - asked;
            const [seed] = inBox({ x: place.x - 1, y: -60, z: place.z - 1 }, { x: place.x + 1, y: 250, z: place.z + 1 }, [SEED]);
            const marks = inBox({ x: place.x - 90, y: -64, z: place.z - 90 }, { x: place.x + 90, y: -64, z: place.z + 90 }, [MARK]);
            const chunks = new Set(marks.map((at) => `${Math.floor(at.x / 16)} ${Math.floor(at.z / 16)}`)), lowest = (axis) => Math.min(...marks.map((at) => at[axis] - place[axis])), highest = (axis) => Math.max(...marks.map((at) => at[axis] - place[axis]));
            const top = dimension.getTopmostBlock(place);
            t.log("at", place, "ready after", ready, "seed", seed, "marks", marks.length, "in chunks", chunks.size, marks.length ? [lowest("x"), highest("x"), lowest("z"), highest("z")] : "", "biome", dimension.getBiome({ ...place, y: 100 }).id, "top", top?.typeId, top?.location.y,
                "jigsaws", inBox({ x: place.x - 90, y: -64, z: place.z - 90 }, { x: place.x + 90, y: -64, z: place.z + 90 }, ["minecraft:jigsaw"]).length);
            if (!seed || dumped >= 5) return;
            dumped++;
            await t.wait(100);
            await dump(t, `land${dumped}`, { x: place.x - 64, y: -8, z: place.z - 64 }, { x: place.x + 63, y: seed.y + 24 + 40, z: place.z + 63 });
        });
    }
    // Features as lumps of ferrite and as a carver
    await visit(t, places[1] ?? places[0], 72, async (dimension) => {
        const at = { x: places[1].x + 8, y: 40, z: places[1].z + 8 };
        const all = (type) => listed(dimension.getBlocks(new BlockVolume({ x: at.x - 60, y: -60, z: at.z - 60 }, { x: at.x + 60, y: 130, z: at.z + 60 }), { includeTypes: [type] }, true));
        for (const [name, type] of [["try_lump", FERRITE], ["try_carver", "minecraft:glass"]]) {
            for (let i = 0; i < 3; i++) {
                let done;
                try { done = dimension.placeFeature(`quality_of_life:${name}`, { ...at, y: 40 + i * 20 }, true); } catch (error) { done = `${error}`; }
                const got = all(type), size = (axis) => Math.max(...got.map((p) => p[axis])) - Math.min(...got.map((p) => p[axis])) + 1;
                t.log(name, done, got.length, "blocks", got.length ? [size("x"), size("y"), size("z")] : "");
            }
        }
    });
    // How fast it is
    await visit(t, places[0], 64, async (dimension) => {
        const { x, z } = places[0], filter = { includeTypes: ["minecraft:stone", "minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:tuff", "minecraft:deepslate"] };
        const column = new BlockVolume({ x, y: 0, z }, { x: x + 15, y: 99, z: z + 15 });
        const air = timed(() => dimension.getBlocks(column, { includeTypes: ["minecraft:air"] }));
        const list = timed(() => listed(air[1]));
        t.log("getBlocks 16x100x16 air", air[0], "ms, listing", list[1].length, list[0], "ms");
        const rock = timed(() => dimension.getBlocks(column, filter));
        const rocks = timed(() => listed(rock[1]));
        t.log("rock", rock[0], "ms, listing", rocks[1].length, rocks[0], "ms");
        t.log("containsBlock 100 times 16x16x16", timed(() => { for (let i = 0; i < 100; i++) dimension.containsBlock(new BlockVolume({ x, y: i % 5 * 16, z }, { x: x + 15, y: i % 5 * 16 + 15, z: z + 15 }), { includeTypes: ["minecraft:water"] }); })[0], "ms");
        const some = rocks[1].filter((_, i) => i % 7 === 0);
        t.log("fillBlocks of a list of", some.length, timed(() => dimension.fillBlocks(new ListBlockVolume(some), FERRITE, { blockFilter: filter }))[0], "ms");
        t.log("again", timed(() => dimension.fillBlocks(new ListBlockVolume(some), FERRITE, { blockFilter: filter }))[0], "ms, then", listed(dimension.getBlocks(column, { includeTypes: [FERRITE] })).length);
        const runs = some.slice(0, 1000);
        t.log("fillBlocks of 1000 runs of 5", timed(() => { for (const at of runs) dimension.fillBlocks(new BlockVolume(at, { x: at.x, y: at.y + 4, z: at.z }), FERRITE, { blockFilter: filter }); })[0], "ms");
        const stone = BlockPermutation.resolve("minecraft:stone");
        t.log("setBlockPermutation of", some.length, timed(() => { for (const at of some) dimension.setBlockPermutation(at, stone); })[0], "ms");
        t.log("getBlock().typeId 5000 times", timed(() => { for (let i = 0; i < 5000; i++) dimension.getBlock(some[i % some.length]).typeId; })[0], "ms");
        t.log("ray down 256 times", timed(() => { for (let i = 0; i < 256; i++) dimension.getBlockFromRay({ x: x + i % 16 + 0.5, y: 250, z: z + Math.floor(i / 16) + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 300, includeTypes: ["minecraft:grass_block", "minecraft:dirt", "minecraft:stone"] }); })[0], "ms");
        t.log("topmost 256 times", timed(() => { for (let i = 0; i < 256; i++) dimension.getTopmostBlock({ x: x + i % 16, z: z + Math.floor(i / 16) }); })[0], "ms");
        const numbers = new Float32Array(200000);
        t.log("a million steps of reckoning", timed(() => { for (let round = 0; round < 5; round++) for (let i = 0; i < 200000; i++) numbers[i] = numbers[i] * 0.5 + i * 0.25; })[0], "ms");
        const bytes = new Uint8Array(1000000);
        t.log("a million cells read and written", timed(() => { let n = 0; for (let i = 0; i < 1000000; i++) if (bytes[i] === 0) { bytes[i] = 1; n++; } return n; })[0], "ms");
        // A structure made by a script
        const structure = world.structureManager.createEmpty("quality_of_life:try", { x: 16, y: 16, z: 16 });
        const ferrite = BlockPermutation.resolve(FERRITE);
        t.log("4096 blocks into a structure", timed(() => { for (let i = 0; i < 4096; i += 2) structure.setBlockPermutation({ x: i >> 8, y: i >> 4 & 15, z: i & 15 }, ferrite); })[0], "ms, placed in", timed(() => world.structureManager.place(structure, dimension, { x, y: 20, z }))[0],
            "left", listed(dimension.getBlocks(new BlockVolume({ x, y: 20, z }, { x: x + 15, y: 35, z: z + 15 }), { includeTypes: [FERRITE] })).length, "air", listed(dimension.getBlocks(new BlockVolume({ x, y: 20, z }, { x: x + 15, y: 35, z: z + 15 }), { includeTypes: ["minecraft:air"] })).length);
        world.structureManager.delete(structure);
        t.log("ticking areas", world.tickingAreaManager.chunkCount, world.tickingAreaManager.maxChunkCount);
    });
}, { ticks: 30000, alone: true });
