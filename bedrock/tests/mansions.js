// world: normal
import { BlockVolume, world } from "@minecraft/server";
import { test } from "./harness.js";

const MANSION = { x: -3576, z: -600 };

test("what a mansion is made of", async (t) => {
    const over = world.getDimension("overworld");
    for (const [i, dx] of [-64, 0, 64].entries()) for (const [j, dz] of [-64, 0, 64].entries()) over.runCommand(`tickingarea add circle ${MANSION.x + dx} 64 ${MANSION.z + dz} 3 m${i}${j} true`);
    await t.until(() => [-96, 0, 96].every((dx) => [-96, 0, 96].every((dz) => over.isChunkLoaded({ x: MANSION.x + dx, y: 64, z: MANSION.z + dz }))), 3000, "it is loaded");
    const inside = (x, y, z) => over.getGeneratedStructures({ x, y, z }).some((n) => n.includes("mansion"));
    const kinds = ["dark_oak_planks", "birch_planks", "cobblestone", "cobblestone_wall", "red_carpet"];
    const sizes = { medium: [16, 10, 16], wide: [24, 12, 24] };
    const cost = { medium: 0, wide: 0 };
    const rows = { in: [], beside: [], out: [] };
    const all = new Map();
    for (let i = 0; i < 9000; i++) {
        const x = Math.floor(MANSION.x - 80 + Math.random() * 160), z = Math.floor(MANSION.z - 80 + Math.random() * 160), y = Math.floor(58 + Math.random() * 55);
        if (i % 20 === 0) await t.wait(1);
        const below = over.getBlock({ x, y: y - 1, z }), at = over.getBlock({ x, y, z }), above = over.getBlock({ x, y: y + 1, z });
        if (!below || below.isAir || below.isLiquid || !at?.isAir || !above?.isAir) continue;
        const ground = below.typeId.slice(10);
        const where = inside(x, y, z) ? (/grass_block|dirt|podzol|leaves/.test(ground) ? "beside" : "in") : "out";
        if (where === "out" && rows.out.length > 150) continue;
        const row = { ground, place: [x - MANSION.x, y, z - MANSION.z] };
        for (const [name, [rx, ry, rz]] of Object.entries(sizes)) {
            const start = Date.now();
            for (const kind of kinds) row[`${name} ${kind}`] = [...over.getBlocks(new BlockVolume({ x: x - rx, y: y - ry, z: z - rz }, { x: x + rx, y: y + ry, z: z + rz }), { includeTypes: [`minecraft:${kind}`] }, true).getBlockLocationIterator()].length;
            cost[name] += Date.now() - start;
        }
        rows[where].push(row);
    }
    for (const [where, list] of Object.entries(rows)) {
        const grounds = {};
        for (const r of list) grounds[r.ground] = (grounds[r.ground] ?? 0) + 1;
        t.log(where, list.length, grounds);
        for (const name of Object.keys(sizes)) for (const kind of kinds) {
            const sorted = list.map((r) => r[`${name} ${kind}`]).sort((a, b) => a - b);
            t.log(where, name, kind, [0, 0.02, 0.05, 0.1, 0.25, 0.5, 0.75, 0.9, 1].map((q) => sorted[Math.min(sorted.length - 1, Math.floor(q * sorted.length))]));
        }
    }
    t.log("cost", cost, rows.in.length + rows.beside.length + rows.out.length);
    const distance = ([x, , z]) => { let best = 99; for (let dx = -32; dx <= 32; dx += 2) for (let dz = -32; dz <= 32; dz += 2) for (const y of [66, 75, 85]) if (Math.hypot(dx, dz) < best && inside(MANSION.x + x + dx, y, MANSION.z + z + dz)) best = Math.round(Math.hypot(dx, dz)); return best; };
    const line = (r) => [r.place, r.ground, distance(r.place), ...kinds.map((kind) => r[`wide ${kind}`])];
    t.log("outside", rows.out.filter((r) => r["wide dark_oak_planks"] > 200).slice(0, 15).map(line));
    await t.wait(1);
    t.log("outside and far", rows.out.filter((r) => r["wide dark_oak_planks"] <= 200).slice(0, 10).map(line));
    await t.wait(1);
    t.log("beside", rows.beside.slice(0, 20).map(line));
}, { ticks: 12000, alone: true });

test("where pale gardens are", async (t) => {
    for (const biome of ["pale_garden", "roofed_forest", "plains"]) console.warn(`[CONSOLE] locate biome ${biome}`);
    await t.wait(100);
});
