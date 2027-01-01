// world: normal
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

const MANSION = { x: -3576, z: -600 };
const MONUMENT = { x: -216, z: 2248 };

async function load(t, { x, z }, name) {
    const over = world.getDimension("overworld");
    for (const [i, dx] of [-64, 0, 64].entries()) over.runCommand(`tickingarea add circle ${x + dx} 64 ${z} 4 ${name}${i} true`);
    let n = 0;
    while (![-64, 0, 64].every((dx) => [-48, 0, 48].every((dz) => over.isChunkLoaded({ x: x + dx, y: 64, z: z + dz })))) {
        await t.wait(5);
        if ((n += 5) > 3000) throw new Error("never loaded");
    }
    t.log(name, "loaded after", n);
    return over;
}

const count = (dimension, x, y, z, rx, ry, rz, types) => dimension.getBlocks(new BlockVolume({ x: x - rx, y: y - ry, z: z - rz }, { x: x + rx, y: y + ry, z: z + rz }), { includeTypes: types }, true).getCapacity?.() ?? 0;
const real = (dimension, x, y, z, rx, ry, rz, types) => [...dimension.getBlocks(new BlockVolume({ x: x - rx, y: y - ry, z: z - rz }, { x: x + rx, y: y + ry, z: z + rz }), { includeTypes: types }, true).getBlockLocationIterator()].length;

test("the mansion", async (t) => {
    const over = await load(t, MANSION, "mansion");
    const inside = (x, y, z) => over.getGeneratedStructures({ x, y, z }).some((n) => n.includes("mansion"));
    t.log("structures", over.getGeneratedStructures({ x: MANSION.x, y: 80, z: MANSION.z }), "biome", over.getBiome({ x: MANSION.x, y: 80, z: MANSION.z }).id);
    const box = { x1: 1e9, x2: -1e9, y1: 1e9, y2: -1e9, z1: 1e9, z2: -1e9 };
    let n = 0;
    for (let x = MANSION.x - 80; x <= MANSION.x + 80; x += 4) {
        for (let z = MANSION.z - 80; z <= MANSION.z + 80; z += 4) for (let y = 56; y <= 120; y += 4) {
            if (!inside(x, y, z)) continue;
            box.x1 = Math.min(box.x1, x); box.x2 = Math.max(box.x2, x); box.y1 = Math.min(box.y1, y); box.y2 = Math.max(box.y2, y); box.z1 = Math.min(box.z1, z); box.z2 = Math.max(box.z2, z); n++;
        }
        await t.wait(1);
    }
    t.log("box", box, n);
    const all = new Map();
    for (let x = box.x1; x <= box.x2; x += 1) {
        for (let z = box.z1; z <= box.z2; z += 1) for (let y = box.y1; y <= box.y2; y += 1) { const id = over.getBlock({ x, y, z })?.typeId; all.set(id, (all.get(id) ?? 0) + 1); }
        await t.wait(1);
    }
    t.log("blocks", [...all].sort((a, b) => b[1] - a[1]).slice(0, 60).map(([a, b]) => `${a?.slice(10)}:${b}`).join(" "));
    const kinds = { dark_oak_planks: ["minecraft:dark_oak_planks"], birch_planks: ["minecraft:birch_planks"], cobblestone: ["minecraft:cobblestone"], dark_oak_log: ["minecraft:dark_oak_log"], stairs: ["minecraft:dark_oak_stairs"], carpet: ["minecraft:red_carpet", "minecraft:white_carpet", "minecraft:light_gray_carpet", "minecraft:gray_carpet"] };
    const rows = { in: [], beside: [], out: [] };
    for (let i = 0; i < 1500; i++) {
        const x = Math.floor(box.x1 - 30 + Math.random() * (box.x2 - box.x1 + 60)), z = Math.floor(box.z1 - 30 + Math.random() * (box.z2 - box.z1 + 60)), y = Math.floor(box.y1 + Math.random() * (box.y2 - box.y1));
        const below = over.getBlock({ x, y: y - 1, z }), at = over.getBlock({ x, y, z }), above = over.getBlock({ x, y: y + 1, z });
        if (!below || below.isAir || below.isLiquid || !at?.isAir || !above?.isAir) continue;
        const where = inside(x, y, z) ? (["minecraft:grass_block", "minecraft:dirt", "minecraft:podzol", "minecraft:coarse_dirt"].includes(below.typeId) || below.typeId.includes("leaves") ? "beside" : "in") : "out";
        const row = { ground: below.typeId.slice(10), light: at.getLightLevel() };
        const start = Date.now();
        for (const [kind, types] of Object.entries(kinds)) row[kind] = [real(over, x, y, z, 7, 4, 7, types), real(over, x, y, z, 12, 6, 12, types)];
        row.ms = Date.now() - start;
        rows[where].push(row);
        if (i % 20 === 0) await t.wait(1);
    }
    for (const [where, list] of Object.entries(rows)) {
        const grounds = {};
        for (const r of list) grounds[r.ground] = (grounds[r.ground] ?? 0) + 1;
        t.log(where, list.length, "ms", list.reduce((a, r) => a + r.ms, 0) / list.length, grounds);
        for (const kind of Object.keys(kinds)) for (const size of [0, 1]) {
            const sorted = list.map((r) => r[kind][size]).sort((a, b) => a - b);
            t.log(where, kind, size ? "12x6" : "7x4", [0, 0.05, 0.1, 0.25, 0.5, 0.75, 0.9, 1].map((q) => sorted[Math.min(sorted.length - 1, Math.floor(q * sorted.length))]));
        }
    }
}, { ticks: 12000, alone: true });

test("who appears there", async (t) => {
    const over = world.getDimension("overworld");
    over.runCommand("gamerule domobspawning true");
    over.runCommand("time set midnight");
    const seen = [];
    const listener = world.afterEvents.entitySpawn.subscribe((e) => {
        const at = e.entity.location;
        const nearest = Math.min(...over.getPlayers().map((p) => Math.hypot(p.location.x - at.x, p.location.y - at.y, p.location.z - at.z)));
        seen.push([e.entity.typeId.slice(10), e.cause, Math.round(nearest), over.getGeneratedStructures(at).length, over.getBiome(at).id.slice(10), over.getBlock({ x: at.x, y: at.y - 0.5, z: at.z })?.typeId.slice(10)]);
    });
    t.cleanup.push(() => { world.afterEvents.entitySpawn.unsubscribe(listener); over.runCommand("gamerule domobspawning false"); over.runCommand("time set 6000"); });
    const ground = over.getTopmostBlock({ x: MANSION.x, z: MANSION.z });
    const player = spawnSimulatedPlayer({ dimension: over, x: MANSION.x + 0.5, y: (ground?.y ?? 100) + 1, z: MANSION.z + 0.5 }, "watcher", GameMode.Creative);
    t.players.push(player);
    for (let i = 0; i < 12; i++) await t.wait(200);
    t.log("mansion", seen.length, seen.slice(0, 80));
    seen.length = 0;
    await load(t, MONUMENT, "monument");
    player.teleport({ x: MONUMENT.x, y: 62, z: MONUMENT.z });
    for (let i = 0; i < 12; i++) await t.wait(200);
    t.log("monument", seen.length, seen.slice(0, 80));
    t.log("monument", over.getGeneratedStructures({ x: MONUMENT.x, y: 50, z: MONUMENT.z }), over.getBiome({ x: MONUMENT.x, y: 50, z: MONUMENT.z }).id);
    t.log("guardians", over.getEntities({ type: "minecraft:guardian" }).length, over.getEntities({ type: "minecraft:elder_guardian" }).length);
}, { ticks: 12000, alone: true });
