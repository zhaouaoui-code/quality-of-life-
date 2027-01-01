// world: normal
import { system, world } from "@minecraft/server";
import { test } from "./harness.js";
import { blockAt } from "./old/lib/places.js";
import { KINDS, canGrowAt } from "./old/saplingers/kinds.js";

const wayAt = (dimension, at) => {
    const block = blockAt(dimension, at);
    if (!block) return 1;
    if (block.isAir) return 0;
    const { x, y, z } = block;
    return dimension.getBlockFromRay({ x: x + 0.5, y: y + 0.999, z: z + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: false }) ? 1 : 0;
};

test("the old search", async (t) => {
    const nether = world.getDimension("nether");
    for (const biome of ["hell", "soulsand_valley", "basalt_deltas"]) {
        const place = nether.calculateClosestBiomeFromSeed({ x: 0, y: 64, z: 0 }, `minecraft:${biome}`);
        const middle = { x: Math.floor(place.x), y: 64, z: Math.floor(place.z) };
        await world.tickingAreaManager.createTickingArea("old", { dimension: nether, from: { x: middle.x - 72, y: 64, z: middle.z - 72 }, to: { x: middle.x + 72, y: 64, z: middle.z + 72 } });
        await t.wait(20);
        const start = Date.now();
        for (let round = 0; round < 20; round++) for (let i = 0; i < 20; i++) {
            const angle = Math.random() * Math.PI * 2, far = 16 + Math.random() * 32;
            const column = { x: middle.x + Math.round(Math.cos(angle) * far), z: middle.z + Math.round(Math.sin(angle) * far) };
            for (let y = 80; y >= 48; y--) {
                const block = blockAt(nether, { ...column, y });
                if (!block || !block.isAir && wayAt(nether, { ...column, y }) !== 0) continue;
                KINDS.filter((kind) => canGrowAt(kind, nether, { ...column, y }));
            }
        }
        t.log(biome, "20 old searches", Date.now() - start, "ms");
        world.tickingAreaManager.removeTickingArea("old");
        await t.wait(5);
    }
}, { ticks: 4000, alone: true });
