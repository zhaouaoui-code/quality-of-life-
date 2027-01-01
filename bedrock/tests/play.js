// world: normal
// Several players live in a normal world for some minutes while everything of the add-on goes on around them. This needs the whole add-on.
// It fails if anything reports an error, or if the world gets slow.
import { GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const MINUTES = 4;
const PLACES = ["forest", "roofed_forest", "jungle", "extreme_hills", "ocean", "mushroom_island", "mesa", "deep_dark"];

test("life in a normal world", async (t) => {
    const overworld = world.getDimension("overworld");
    for (const rule of ["domobspawning true", "dodaylightcycle true", "doweathercycle true"]) overworld.runCommand(`gamerule ${rule}`);
    overworld.runCommand("time set 12000");
    const players = [];
    for (const [i, biome] of PLACES.entries()) {
        const found = overworld.calculateClosestBiomeFromSeed({ x: 0, y: biome === "deep_dark" ? -40 : 70, z: 0 }, `minecraft:${biome}`);
        if (!found) { t.log("there is no", biome); continue; }
        const player = t.player(i * 2, 0, 0, { name: biome, mode: biome === "deep_dark" ? GameMode.Creative : GameMode.Survival });
        player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
        player.addEffect("water_breathing", 20000, { showParticles: false });
        player.addEffect("night_vision", 20000, { showParticles: false });
        players.push({ player, biome, x: Math.floor(found.x), z: Math.floor(found.z), y: biome === "deep_dark" ? -40 : undefined });
    }
    let last = Date.now();
    const times = [];
    const clock = system.runInterval(() => {
        const now = Date.now();
        times.push(now - last);
        last = now;
    });
    t.cleanup.push(() => system.clearRun(clock));
    // Simulated players don't load the land around them
    const load = (biome, at) => {
        overworld.runCommand(`tickingarea remove play_${biome}`);
        if (at) overworld.runCommand(`tickingarea add circle ${at.x} 64 ${at.z} 4 play_${biome} true`);
    };
    for (const { biome } of players) t.cleanup.push(() => load(biome));
    const seen = {};
    for (let round = 0; round < MINUTES * 3; round++) {
        for (const { player, biome, x, z, y } of players) {
            if (!player.isValid) { t.log(biome, "left"); continue; }
            // A little further each time, as somebody who explores
            const at = { x: x + round * 24, z: z + (round % 3) * 24 };
            load(biome, at);
            player.teleport({ x: at.x + 0.5, y: y ?? 200, z: at.z + 0.5 }, { dimension: overworld });
        }
        await t.wait(100);
        for (const { player, y } of players) {
            if (!player.isValid || y !== undefined) continue;
            const ground = overworld.getTopmostBlock({ x: player.location.x, z: player.location.z });
            if (ground) player.teleport({ x: ground.x + 0.5, y: ground.y + 1, z: ground.z + 0.5 });
        }
        await t.wait(300);
        const slow = times.splice(0);
        const ours = {};
        for (const entity of overworld.getEntities()) if (entity.typeId.startsWith(Q)) ours[entity.typeId.slice(Q.length)] = (ours[entity.typeId.slice(Q.length)] ?? 0) + 1;
        for (const [type, n] of Object.entries(ours)) seen[type] = Math.max(seen[type] ?? 0, n);
        t.log("round", round, "ms per tick", +(slow.reduce((sum, n) => sum + n, 0) / slow.length).toFixed(1), "slowest", slow.toSorted((a, b) => b - a).slice(0, 5), "entities", overworld.getEntities().length, "ours", ours);
        // The first rounds make new land
        if (round > 1) t.ok(slow.reduce((sum, n) => sum + n, 0) / slow.length < 60, "the world is slow");
    }
    t.log("most at one time", seen);
}, { ticks: (MINUTES * 60 + 60) * 20 });
