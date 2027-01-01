// world: normal
// Looks for snow. Whether coffee trees grow in savannas and jungles, and whether all of them are whole. Needs a world with land.
import { BlockVolume, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const LOG = `${Q}coffee_log`, LEAVES = `${Q}coffee_leaves`, PLANKS = `${Q}coffee_planks`;
const WITH = ["savanna", "savanna_plateau", "savanna_mutated", "savanna_plateau_mutated", "jungle", "jungle_edge", "bamboo_jungle", "jungle_hills", "jungle_mutated"];
const WITHOUT = ["plains", "forest", "desert", "taiga"];
const GROUND = ["grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mycelium", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block"];
const SIDES = [[1, 0], [-1, 0], [0, 1], [0, -1]];
/** How many chunks are looked at each way from the middle. */
const AROUND = 5;

/** Looks at a part of the world that is loaded meanwhile. */
async function visit(middle, look) {
    const overworld = world.getDimension("overworld"), far = AROUND * 16 + 24;
    await world.tickingAreaManager.createTickingArea("visit", { dimension: overworld, from: { x: middle.x - far, y: 80, z: middle.z - far }, to: { x: middle.x + far, y: 80, z: middle.z + far } });
    await system.waitTicks(20);
    try {
        return await look(overworld);
    } finally {
        world.tickingAreaManager.removeTickingArea("visit");
        await system.waitTicks(5);
    }
}
/** A place well inside of a biome: the nearest one from somewhere is always at its edge. */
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
    const overworld = world.getDimension("overworld");
    for (const biome of ["ice_plains", "cold_taiga", "grove"]) {
        const place = await findBiome(biome);
        if (!place) { t.log("no", biome); continue; }
        const x = Math.floor(place.x / 16) * 16, z = Math.floor(place.z / 16) * 16;
        await world.tickingAreaManager.createTickingArea("snow", { dimension: overworld, from: { x: x - 16, y: 80, z: z - 16 }, to: { x: x + 31, y: 80, z: z + 31 } });
        await t.wait(20);
        overworld.runCommand("weather rain 1000000");
        for (const ground of ["stone", "grass_block"]) for (const speed of [1, 200]) {
            const y = ground === "stone" ? 110 : 112;
            for (const dx of [-16, 0, 16]) for (const dz of [-16, 0, 16]) {
                overworld.fillBlocks(new BlockVolume({ x: x + dx, y, z: z + dz }, { x: x + dx + 15, y, z: z + dz + 15 }), "minecraft:air");
                overworld.fillBlocks(new BlockVolume({ x: x + dx, y: y - 1, z: z + dz }, { x: x + dx + 15, y: y - 1, z: z + dz + 7 }), `minecraft:${ground}`);
                overworld.fillBlocks(new BlockVolume({ x: x + dx, y: y - 1, z: z + dz + 8 }, { x: x + dx + 15, y: y - 1, z: z + dz + 15 }), "minecraft:water");
            }
            const count = (type) => { let n = 0; for (const _ of overworld.getBlocks(new BlockVolume({ x: x - 16, y: y - 1, z: z - 16 }, { x: x + 31, y, z: z + 31 }), { includeTypes: [type] }, true).getBlockLocationIterator()) n++; return n; };
            overworld.runCommand(`gamerule randomtickspeed ${speed}`);
            const seen = [];
            for (let i = 0; i < 4; i++) { await t.wait(100); seen.push(`snow ${count("minecraft:snow_layer")} ice ${count("minecraft:ice")}`); }
            t.log(biome, ground, "speed", speed, seen, "weather", String(overworld.getWeather?.()), overworld.getBiome({ x, y, z }).id);
        }
        overworld.runCommand("gamerule randomtickspeed 1");
        world.tickingAreaManager.removeTickingArea("snow");
    }
    overworld.runCommand("weather clear");
}, { ticks: 12000, alone: true });
