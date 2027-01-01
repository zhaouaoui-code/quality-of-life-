// world: normal
// Looks for snow.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

async function findBiome(biome) {
    const closest = (x, z) => world.getDimension("overworld").calculateClosestBiomeFromSeed({ x, y: 80, z }, `minecraft:${biome}`);
    // The game looks only every 32 blocks, and not right where it starts
    const isIn = (x, z) => { const found = closest(x, z); return found && Math.hypot(found.x - x, found.z - z) < 50; };
    let best, most = -1;
    for (const [x, z] of [[0, 0], [2500, 0], [0, 2500], [-2500, 0], [0, -2500]]) {
        const edge = closest(x, z), way = edge ? Math.hypot(edge.x - x, edge.z - z) : 0;
        for (const further of edge ? [0, 50, 100] : []) {
            const there = { x: Math.floor(edge.x + ((edge.x - x) / (way || 1)) * further), y: 80, z: Math.floor(edge.z + ((edge.z - z) / (way || 1)) * further) };
            const inside = [-45, 0, 45].flatMap((dx) => [-45, 0, 45].map((dz) => [dx, dz])).filter(([dx, dz]) => isIn(there.x + dx, there.z + dz)).length;
            if (inside > most) [best, most] = [there, inside];
            await system.waitTicks(1);
        }
        if (most === 9) break;
    }
    return best;
}

test("X snow", async (t) => {
    const overworld = world.getDimension("overworld"), run = (command) => overworld.runCommand(command);
    for (const biome of ["ice_plains", "cold_taiga"]) {
        const place = await findBiome(biome);
        if (!place) { t.log("no", biome); continue; }
        const x = Math.floor(place.x / 16) * 16, z = Math.floor(place.z / 16) * 16;
        await world.tickingAreaManager.createTickingArea("snow", { dimension: overworld, from: { x: x - 16, y: 80, z: z - 16 }, to: { x: x + 31, y: 80, z: z + 31 } });
        await t.wait(20);
        const count = (type, a, b) => { let n = 0; for (const _ of overworld.getBlocks(new BlockVolume({ x: x - 16, y: a, z: z - 16 }, { x: x + 31, y: b, z: z + 31 }), { includeTypes: [type] }, true).getBlockLocationIterator()) n++; return n; };
        // all snow on the natural ground goes, and a third of the land gets a platform
        for (const dx of [-16, 0, 16]) for (const dz of [-16, 0, 16]) for (let y = 60; y < 124; y += 16) overworld.fillBlocks(new BlockVolume({ x: x + dx, y, z: z + dz }, { x: x + dx + 15, y: y + 15, z: z + dz + 15 }), "minecraft:air", { blockFilter: { includeTypes: ["minecraft:snow_layer"] } });
        for (const dz of [-16, 0, 16]) overworld.fillBlocks(new BlockVolume({ x: x + 16, y: 130, z: z + dz }, { x: x + 31, y: 130, z: z + dz + 15 }), "minecraft:stone");
        const player = spawnSimulatedPlayer({ dimension: overworld, x: x + 24, y: 131, z: z + 8 }, "snowman", GameMode.Creative);
        for (const [cycle, weather, speed] of [[false, "rain", 1], [true, "rain", 1], [true, "thunder", 1], [true, "rain", 200]]) {
            run(`gamerule doweathercycle ${cycle}`);
            run(`weather ${weather} 1000000`);
            run(`gamerule randomtickspeed ${speed}`);
            const seen = [];
            for (let i = 0; i < 4; i++) { await t.wait(200); seen.push(`${count("minecraft:snow_layer", 60, 129)} on the ground, ${count("minecraft:snow_layer", 131, 131)} on the platform`); }
            t.log(biome, "cycle", cycle, weather, "speed", speed, seen, String(overworld.getWeather?.()), "sky light", overworld.getBlock({ x: x + 20, y: 131, z: z + 3 }).getSkyLightLevel?.(), "time", world.getTimeOfDay());
        }
        for (const command of ["gamerule randomtickspeed 1", "gamerule doweathercycle false", "weather clear"]) run(command);
        player.disconnect();
        world.tickingAreaManager.removeTickingArea("snow");
    }
}, { ticks: 14000, alone: true });
