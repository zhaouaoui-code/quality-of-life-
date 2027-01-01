// world: normal
// Looks for snow. Whether coffee trees grow in savannas and jungles, and whether all of them are whole. Needs a world with land.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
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
    for (const biome of ["ice_plains", "cold_taiga", "grove", "snowy_slopes", "frozen_river"]) {
        const place = await findBiome(biome);
        if (!place) { t.log("no", biome); continue; }
        const middle = { x: Math.floor(place.x / 16) * 16, z: Math.floor(place.z / 16) * 16 };
        await visit(middle, async (overworld) => {
            t.cleanup.push(() => { overworld.runCommand("weather clear"); overworld.runCommand("gamerule randomtickspeed 1"); });
            const top = overworld.getTopmostBlock(middle), y = Math.max(top.y + 6, 90);
            for (let cx = -3; cx <= 3; cx++) for (let cz = -3; cz <= 3; cz++) overworld.fillBlocks(new BlockVolume({ x: middle.x + cx * 16, y: y - 1, z: middle.z + cz * 16 }, { x: middle.x + cx * 16 + 15, y: y - 1, z: middle.z + cz * 16 + 15 }), cx < 0 ? "minecraft:stone" : "minecraft:water");
            const count = (type) => { let n = 0; for (let cx = -3; cx <= 3; cx++) for (let cz = -3; cz <= 3; cz++) for (const _ of overworld.getBlocks(new BlockVolume({ x: middle.x + cx * 16, y: y - 1, z: middle.z + cz * 16 }, { x: middle.x + cx * 16 + 15, y, z: middle.z + cz * 16 + 15 }), { includeTypes: [type] }, true).getBlockLocationIterator()) n++; return n; };
            const player = spawnSimulatedPlayer({ dimension: overworld, x: middle.x - 2, y, z: middle.z }, "snowman", GameMode.Creative);
            t.cleanup.push(() => player.isValid && player.disconnect());
            overworld.runCommand("weather rain 1000000");
            const seen = [];
            for (let i = 0; i < 5; i++) { if (i === 2) overworld.runCommand("gamerule randomtickspeed 3000"); await t.wait(150); seen.push(`snow ${count("minecraft:snow_layer")} ice ${count("minecraft:ice")}`); }
            t.log(biome, middle, "top", top?.typeId, top.y, "y", y, overworld.getBiome({ ...middle, y }).id, seen, "weather", String(overworld.getWeather?.()));
            overworld.runCommand("gamerule randomtickspeed 1");
            player.disconnect();
        });
    }
}, { ticks: 8000, alone: true });
