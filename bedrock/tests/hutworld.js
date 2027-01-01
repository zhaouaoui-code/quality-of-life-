// world: normal
// Whether the mushroom huts really generate on mushroom islands. Needs a world with land, all other tests use a flat one.
import { BlockVolume, system, world } from "@minecraft/server";
import { test } from "./harness.js";

test("islands", async (t) => {
    const overworld = world.getDimension("overworld");
    const areas = world.tickingAreaManager;
    t.log("seed", world.seed, "chunks", areas.chunkCount, areas.maxChunkCount);
    for (const y of [4, 16, 32, 64, 128, 256, 320, 384, 512]) for (const x of [16, 64, 128, 1024]) {
        const start = Date.now();
        let answer;
        try { answer = overworld.calculateClosestBiomeFromSeed({ x: 0, y: 64, z: 0 }, "minecraft:mushroom_island", { boundingSize: { x, y, z: x } }) ?? "nothing"; } catch (error) { answer = `${error.message}`; }
        t.log("size", x, y, answer, `${Date.now() - start} ms`);
    }
    const found = [];
    for (const from of [[0, 0], [6000, 0], [-6000, 0], [0, 6000], [0, -6000], [8000, 8000], [-8000, -8000]]) {
        const start = Date.now();
        const place = overworld.calculateClosestBiomeFromSeed({ x: from[0], y: 64, z: from[1] }, "minecraft:mushroom_island");
        t.log("island from", from, place, `${Date.now() - start} ms`);
        if (place && !found.some((o) => Math.hypot(o.x - place.x, o.z - place.z) < 300)) found.push(place);
        await system.waitTicks(2);
    }
    for (const island of found.slice(0, 3)) {
        const middle = { x: Math.floor(island.x / 16) * 16, z: Math.floor(island.z / 16) * 16 };
        for (let qx = -1; qx <= 1; qx++) for (let qz = -1; qz <= 1; qz++) {
            const from = { x: middle.x + qx * 128 - 64, y: -64, z: middle.z + qz * 128 - 64 };
            const to = { x: from.x + 127, y: 319, z: from.z + 127 };
            const start = system.currentTick;
            await areas.createTickingArea("look", { dimension: overworld, from, to });
            await system.waitTicks(20);
            for (let x = from.x; x < to.x; x += 32) for (let z = from.z; z < to.z; z += 32) {
                const hearts = overworld.getBlocks(new BlockVolume({ x, y: 30, z }, { x: x + 31, y: 120, z: z + 31 }), { includeTypes: ["quality_of_life:spore_heart"] }, true);
                for (const heart of hearts.getBlockLocationIterator()) await hut(t, overworld, heart);
            }
            const biomes = {};
            for (let x = from.x; x < to.x; x += 16) for (let z = from.z; z < to.z; z += 16) {
                const top = overworld.getTopmostBlock({ x: x + 8, z: z + 8 });
                const name = `${overworld.getBiome({ x: x + 8, y: 64, z: z + 8 }).id.replace("minecraft:", "")} ${top?.typeId.replace("minecraft:", "")}`;
                biomes[name] = (biomes[name] ?? 0) + 1;
            }
            t.log("looked at", from, system.currentTick - start, "ticks", biomes);
            areas.removeTickingArea("look");
            await system.waitTicks(5);
        }
    }
}, { ticks: 20000, alone: true });

async function hut(t, dimension, heart) {
    const floor = heart.y - 2;
    t.log("HUT", heart, "chunk", heart.x >> 4, heart.z >> 4, dimension.getBiome(heart).id);
    const names = {};
    for (let z = -28; z <= 28; z++) {
        let row = "";
        for (let x = -28; x <= 28; x++) {
            let text = "..";
            try {
                const top = dimension.getTopmostBlock({ x: heart.x + x, z: heart.z + z });
                if (top) {
                    const name = top.typeId.replace("minecraft:", "");
                    names[name] = (names[name] ?? 0) + 1;
                    const height = top.y - floor;
                    text = `${String.fromCharCode(Math.max(33, Math.min(126, 78 + height)))}${{ mycelium: "m", water: "w", dirt: "d", stone: "s", red_mushroom_block: "R", mushroom_stem: "S", grass_block: "g", brown_mushroom_block: "B", sand: "a", gravel: "v" }[name] ?? "?"}`;
                }
            } catch { /* not loaded */ }
            row += text;
        }
        t.log("ROW", row);
    }
    t.log("TOPS", names);
    const down = [];
    for (const [x, z] of [[0, 0], [10, 0], [-10, 0], [0, 10], [0, -10], [8, 8], [-8, -8], [8, -8], [-8, 8]]) {
        const column = [];
        for (let y = 4; y >= -16; y--) column.push(dimension.getBlock({ x: heart.x + x, y: floor + y, z: heart.z + z })?.typeId.replace("minecraft:", "").slice(0, 5));
        down.push([x, z, column.join(" ")]);
    }
    for (const line of down) t.log("COLUMN", line);
}
