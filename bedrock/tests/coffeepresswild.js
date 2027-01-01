// world: normal
// A press and pans where it snows. Needs a world with cold land.
import { BlockPermutation, BlockVolume, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", Y = 120;

test("no snow lies on a press or a pan", async (t) => {
    const kinds = ["minecraft:stone", `${Q}french_press`, `${Q}pan`, `${Q}pan_with_metal`], overworld = world.getDimension("overworld");
    const edge = overworld.calculateClosestBiomeFromSeed({ x: 0, y: 80, z: 0 }, "minecraft:ice_plains");
    t.ok(edge, "there are no ice plains");
    // The nearest place is always at the edge
    const way = Math.hypot(edge.x, edge.z) || 1, [cornerX, cornerZ] = [edge.x, edge.z].map((n) => Math.floor((n + (n / way) * 60) / 16) * 16);
    const chunks = [-16, 0, 16].flatMap((x) => [-16, 0, 16].map((z) => ({ x: cornerX + x, z: cornerZ + z })));
    await world.tickingAreaManager.createTickingArea("snow", { dimension: overworld, from: { x: cornerX - 16, y: Y, z: cornerZ - 16 }, to: { x: cornerX + 31, y: Y, z: cornerZ + 31 } });
    t.cleanup.push(() => {
        for (const command of ["weather clear", "gamerule doweathercycle false", "gamerule randomtickspeed 1"]) overworld.runCommand(command);
        world.tickingAreaManager.removeTickingArea("snow");
    });
    await t.wait(20);
    const kindAt = (x, z) => (((x + z) % 4) + 4) % 4;
    for (const { x, z } of chunks) {
        overworld.fillBlocks(new BlockVolume({ x, y: Y - 1, z }, { x: x + 15, y: Y - 1, z: z + 15 }), "minecraft:stone");
        for (let dx = 0; dx < 16; dx++) for (let dz = 0; dz < 16; dz++) overworld.setBlockPermutation({ x: x + dx, y: Y, z: z + dz }, BlockPermutation.resolve(kinds[kindAt(x + dx, z + dz)]));
    }
    // Without the game rule it rains, but no snow falls
    for (const command of ["gamerule doweathercycle true", "weather rain 1000000", "gamerule randomtickspeed 200"]) overworld.runCommand(command);
    await t.wait(600);
    const snow = kinds.map(() => 0);
    for (const { x, z } of chunks) {
        for (const found of overworld.getBlocks(new BlockVolume({ x, y: Y + 1, z }, { x: x + 15, y: Y + 1, z: z + 15 }), { includeTypes: ["minecraft:snow_layer"] }, true).getBlockLocationIterator()) snow[kindAt(found.x, found.z)]++;
    }
    t.log("snow on 576 blocks of each kind:", kinds, snow, overworld.getBiome({ x: cornerX, y: Y, z: cornerZ }).id);
    t.ok(snow[0] > 100, "it doesn't snow");
    t.equal(snow.slice(1).join(), "0,0,0", "snow on a press, a pan, and a pan with metal");
}, { ticks: 3000, alone: true });
