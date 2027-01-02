// world: normal
import { GameMode, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

// Where they are with the seed of the tests
const MANSION = { x: -3576, z: -600 }, MONUMENT = { x: -216, z: 2248 };
const GRAZE = "quality_of_life:graze", WAVE = "quality_of_life:wave";

/** Loads 192 blocks each way around a place. */
async function load(t, { x, z }, name) {
    const over = world.getDimension("overworld");
    // Ten of them are allowed.
    over.runCommand("tickingarea remove_all");
    await t.wait(20);
    for (const [i, dx] of [-64, 0, 64].entries()) for (const [j, dz] of [-64, 0, 64].entries()) over.runCommand(`tickingarea add circle ${x + dx} 64 ${z + dz} 3 ${name}${i}${j} true`);
    await t.until(() => [-96, 0, 96].every((dx) => [-96, 0, 96].every((dz) => over.isChunkLoaded({ x: x + dx, y: 64, z: z + dz }))), 3000, "it is loaded");
    t.cleanup.push(() => over.runCommand("tickingarea remove_all"));
    return over;
}
const isIn = (dimension, place, name) => dimension.getGeneratedStructures(place).some((structure) => structure.includes(name));

/** Lets a mob appear, as if the game did it, and returns what it has become. */
async function appear(t, dimension, type, place) {
    let became;
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (entity.isValid && Math.hypot(entity.location.x - place.x, entity.location.y - place.y, entity.location.z - place.z) < 1) became = entity;
    });
    dimension.spawnEntity(type, place);
    await t.wait(1);
    world.afterEvents.entitySpawn.unsubscribe(listener);
    const id = became?.typeId;
    if (became?.isValid) became.remove();
    return id;
}

test("grazes live in mansions and waves in monuments", async (t) => {
    let over = await load(t, MANSION, "mansion");
    const yes = [], no = [];
    const counts = { in: [0, 0], beside: [0, 0], near: [0, 0], far: [0, 0] };
    for (let i = 0; i < 9000; i++) {
        if (i % 20 === 0) await t.wait(1);
        // Half of them close to the middle
        const wide = i % 2 ? 90 : 35;
        const place = { x: Math.floor(MANSION.x + (Math.random() * 2 - 1) * wide) + 0.5, y: Math.floor(58 + Math.random() * 50), z: Math.floor(MANSION.z + (Math.random() * 2 - 1) * wide) + 0.5 };
        const below = over.getBlock({ ...place, y: place.y - 1 }), at = over.getBlock(place), above = over.getBlock({ ...place, y: place.y + 1 });
        if (!below || below.isAir || below.isLiquid || !at?.isAir || !above?.isAir) continue;
        let where = "far";
        if (isIn(over, place, "mansion")) where = /grass|dirt|podzol|leaves|litter/.test(below.typeId) ? "beside" : "in";
        else if ([-20, 0, 20].some((dx) => [-20, 0, 20].some((dz) => [66, 75, 85].some((y) => isIn(over, { x: place.x + dx, y, z: place.z + dz }, "mansion"))))) where = "near";
        if (where === "far" && counts.far[0] > 150) continue;
        counts[where][0]++;
        if (await appear(t, over, "minecraft:zombie", place) === GRAZE) {
            counts[where][1]++;
            yes.push(place);
        } else if (where === "in") no.push(place);
    }
    t.log("mansion: how many, and how many of them became a graze", counts);
    // Places where none has ever appeared
    const odd = no.filter((a) => yes.every((b) => Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z) > 12)).map((p) => [p.x - MANSION.x, p.y, p.z - MANSION.z]);
    t.log("far from every graze", odd.length, odd.slice(0, 20));
    t.near(counts.in[1] / counts.in[0], 0.28, 0.1, "grazes in the mansion");
    t.equal(counts.far[1], 0, "none far away");

    over = await load(t, MONUMENT, "monument");
    const waves = { in: [0, 0], out: [0, 0] };
    for (let i = 0; i < 2000 && waves.in[0] < 250; i++) {
        if (i % 20 === 0) await t.wait(1);
        const place = { x: Math.floor(MONUMENT.x - 80 + Math.random() * 160) + 0.5, y: Math.floor(40 + Math.random() * 22), z: Math.floor(MONUMENT.z - 80 + Math.random() * 160) + 0.5 };
        if (!over.getBlock(place)?.isLiquid) continue;
        const where = isIn(over, place, "monument") ? "in" : "out";
        if (where === "out" && waves.out[0] > 100) continue;
        waves[where][0]++;
        if (await appear(t, over, "minecraft:guardian", place) === WAVE) waves[where][1]++;
    }
    t.log("monument: how many, and how many of them became a wave", waves);
    t.near(waves.in[1] / waves.in[0], 1 / 6, 0.1, "waves in the monument");
}, { ticks: 20000, alone: true });

test("they appear by themselves", async (t) => {
    const over = await load(t, MANSION, "mansion");
    over.runCommand("gamerule domobspawning true");
    over.runCommand("time set midnight");
    const seen = new Map(), places = [];
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (!entity.isValid) return;
        seen.set(entity.typeId, (seen.get(entity.typeId) ?? 0) + 1);
        if ([GRAZE, WAVE].includes(entity.typeId)) places.push([entity.typeId.slice(16), isIn(over, entity.location, "mansion") || isIn(over, entity.location, "monument"), over.getBlock({ ...entity.location, y: entity.location.y - 0.5 })?.typeId.slice(10)]);
    });
    t.cleanup.push(() => { world.afterEvents.entitySpawn.unsubscribe(listener); over.runCommand("gamerule domobspawning false"); over.runCommand("time set 6000"); });
    // Nothing appears around spectators.
    const player = spawnSimulatedPlayer({ dimension: over, x: MANSION.x + 0.5, y: 120, z: MANSION.z + 0.5 }, "watcher", GameMode.Creative);
    t.players.push(player);
    for (let i = 0; i < 20 && !seen.has(GRAZE); i++) {
        const x = MANSION.x + 40 * Math.cos(i), z = MANSION.z + 40 * Math.sin(i);
        player.teleport({ x, y: over.getTopmostBlock({ x, z }).y + 1, z });
        await t.wait(200);
    }
    t.log("mansion", [...seen], places);
    t.ok(seen.has(GRAZE), "a graze");
    seen.clear();
    places.length = 0;
    await load(t, MONUMENT, "monument");
    // One in six guardians becomes a wave. The others make room for more guardians.
    for (let i = 0; i < 80 && !seen.has(WAVE) && (seen.get("minecraft:guardian") ?? 0) < 45; i++) {
        player.teleport({ x: MONUMENT.x + 40 * Math.cos(i), y: 50, z: MONUMENT.z + 40 * Math.sin(i) });
        await t.wait(200);
        for (const other of over.getEntities({ excludeTypes: ["minecraft:player", WAVE] })) other.remove();
    }
    t.log("monument", [...seen], places);
    t.ok(seen.has(WAVE), "a wave");
}, { ticks: 20000, alone: true });

test("grazes look like their forest", async (t) => {
    const over = world.getDimension("overworld");
    over.runCommand("tickingarea remove_all");
    await t.wait(20);
    const biomes = [];
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (entity.typeId !== GRAZE) return;
        try { biomes.push(over.getBiome(entity.location).id); } catch (error) { biomes.push(String(error)); }
    });
    t.cleanup.push(() => { world.afterEvents.entitySpawn.unsubscribe(listener); over.runCommand("tickingarea remove_all"); });
    for (const [x, z] of [[0, 0], [3000, 0], [0, 3000], [-3000, 0], [0, -3000]]) for (const [biome, pale] of [["minecraft:pale_garden", true], ["minecraft:roofed_forest", false]]) {
        const place = over.calculateClosestBiomeFromSeed({ x: MANSION.x + x, y: 80, z: MANSION.z + z }, biome);
        if (!place) continue;
        over.runCommand(`tickingarea add circle ${Math.floor(place.x)} 64 ${Math.floor(place.z)} 3 forest true`);
        await t.until(() => over.isChunkLoaded(place), 1000, "it is loaded");
        const top = over.getTopmostBlock({ x: place.x, z: place.z });
        const graze = over.spawnEntity(GRAZE, { x: place.x + 0.5, y: top.y + 1, z: place.z + 0.5 });
        await t.wait(10);
        t.log(biome, place, "at first", biomes.pop(), "then", over.getBiome(graze.location).id, graze.getProperty("quality_of_life:pale"));
        t.equal(graze.getProperty("quality_of_life:pale"), pale, `pale in ${over.getBiome(graze.location).id}`);
        graze.remove();
        // Many at once, because now and then one of them lost its look right after it appeared
        const many = Array.from({ length: 40 }, () => over.spawnEntity(GRAZE, { x: place.x + 0.5, y: top.y + 1, z: place.z + 0.5 }));
        const others = () => many.filter((one) => one.isValid && over.getBiome(one.location).id === biome && one.getProperty("quality_of_life:pale") !== pale).length;
        await t.wait(3);
        const early = others();
        await t.wait(7);
        t.log(biome, "of 40 with the wrong look after 3 ticks", early, "after 10 ticks", others(), "still there", many.filter((one) => one.isValid).length);
        t.equal(others(), 0, `grazes with the wrong look in ${biome}`);
        for (const one of many) if (one.isValid) one.remove();
        over.runCommand("tickingarea remove forest");
        await t.wait(20);
    }
}, { ticks: 6000, alone: true });
