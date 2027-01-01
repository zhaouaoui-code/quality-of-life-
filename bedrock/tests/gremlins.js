// world: normal
import { BlockTypes, BlockVolume, ItemStack, system, world, EquipmentSlot } from "@minecraft/server";
import { test } from "./harness.js";

const over = () => world.getDimension("overworld");
const MADE = ["torch", "soul_torch", "copper_torch", "redstone_torch", "lantern", "soul_lantern", "campfire", "glowstone", "shroomlight", "sea_lantern", "lit_redstone_lamp", "end_rod", "beacon", "candle", "lit_furnace", "ender_chest", "enchanting_table"].map((n) => `minecraft:${n}`);
const MARKS = ["trial_spawner", "vault", "tuff_bricks", "chiseled_tuff_bricks", "web", "rail", "oak_fence", "dark_oak_fence", "deepslate_tiles", "budding_amethyst"].map((n) => `minecraft:${n}`);

function time(times, action) {
    const start = Date.now();
    let result;
    for (let i = 0; i < times; i++) result = action();
    return [(Date.now() - start) / times, result];
}

test("how fast", async (t) => {
    const d = t.dimension;
    const box = (r, h, y) => new BlockVolume(t.at(-r, y - h, -r), t.at(r, y + h, r));
    await t.wait(40);
    for (const [name, r, h] of [["16", 16, 16], ["8", 8, 8], ["40x24", 40, 24]]) {
        for (const y of [20, 62, 100]) {
            t.log(name, "y", y, "contains made", time(10, () => d.containsBlock(box(r, h, y), { includeTypes: MADE })), "contains marks", time(10, () => d.containsBlock(box(r, h, y), { includeTypes: MARKS }, true)),
                "get made", time(10, () => d.getBlocks(box(r, h, y), { includeTypes: MADE }, true).getCapacity()), "get stone", time(3, () => d.getBlocks(box(r, h, y), { includeTypes: ["minecraft:stone"] }, true).getCapacity()));
            await t.wait(2);
        }
    }
    t.log("getBlock", time(2000, () => d.getBlock(t.at(3, 20, 3)).isAir), "typeId", time(2000, () => d.getBlock(t.at(3, 20, 3)).typeId), "top", time(2000, () => d.getTopmostBlock(t.at(3, 20, 3)).typeId),
        "biome", time(2000, () => d.getBiome(t.at(3, 20, 3)).id), "sky", time(2000, () => d.getSkyLightLevel(t.at(3, 20, 3))), "light", time(2000, () => d.getLightLevel(t.at(3, 20, 3))),
        "entities", time(500, () => d.getEntities({ families: ["shining"], location: t.at(-48, 20, -48), volume: { x: 96, y: 96, z: 96 } }).length), "players", time(500, () => d.getPlayers({ location: t.at(0, 0, 0), maxDistance: 12 }).length));
});

test("land", async (t) => {
    const d = t.dimension;
    await t.wait(40);
    for (let i = 0; i < 6; i++) {
        const top = d.getTopmostBlock(t.at(i * 6, 0, 0));
        t.log("top", top.typeId, top.y, "sky above", d.getSkyLightLevel({ ...top.location, y: top.y + 1 }), "in it", d.getSkyLightLevel(top.location), "below", d.getSkyLightLevel({ ...top.location, y: top.y - 3 }), "biome", d.getBiome(top.location).id, d.getBiome(top.location).getTags().join(" "));
    }
    const column = [];
    for (let y = -64; y < 130; y++) {
        const b = d.getBlock({ ...t.at(0, 0, 0), y });
        const name = b.typeId.replace("minecraft:", "");
        if (column.at(-1)?.[0] !== name) column.push([name, y, d.getSkyLightLevel(b.location), d.getLightLevel(b.location)]);
    }
    t.log("column", column);
    for (const y of [-500, 1000]) {
        try { t.log("out", y, String(d.getBlock({ ...t.at(0, 0, 0), y }))); } catch (e) { t.log("out", y, String(e)); }
    }
    try { t.log("far", String(d.getBlock({ x: 90000, y: 10, z: 0 }))); } catch (e) { t.log("far", String(e)); }
    try { t.log("far sky", String(d.getSkyLightLevel({ x: 90000, y: 10, z: 0 }))); } catch (e) { t.log("far", String(e)); }
    for (const b of ["stony_peaks", "jagged_peaks", "extreme_hills", "extreme_hills_mutated", "meadow", "cherry_grove", "grove", "frozen_peaks", "mesa", "mesa_bryce", "mesa_plateau_stone", "deep_dark", "dripstone_caves", "lush_caves"]) {
        try { t.log("closest", b, time(1, () => d.calculateClosestBiomeFromSeed(t.at(0, 0, 0), `minecraft:${b}`, { boundingSize: { x: 6400, y: 400, z: 6400 } }))); } catch (e) { t.log("closest", b, String(e)); }
        await t.wait(1);
    }
    for (const line of ["place structure minecraft:trial_chambers ~ ~ ~", "place structure minecraft:ancient_city ~ ~ ~", "place structure minecraft:bastion_remnant ~ ~ ~", "place feature minecraft:amethyst_geode_feature ~ ~ ~", "place feature minecraft:geode ~ ~ ~", "locate structure trial_chambers"]) {
        try { t.log(line, d.runCommand(`execute positioned ${t.at(0, 120, 0).x} ${t.at(0, 180, 0).y} ${t.at(0, 0, 0).z} run ${line}`).successCount); } catch (e) { t.log(line, String(e)); }
    }
    t.log("structures here", d.getGeneratedStructures(t.at(0, 30, 0)));
});

/** Loads land somewhere, and looks which structures are in it. */
async function visit(t, d, x, z, name, look) {
    d.runCommand(`tickingarea add circle ${x} 0 ${z} 4 ${name} true`);
    try {
        for (let i = 0; i < 600; i++) {
            if ([-56, 0, 56].every((dx) => [-56, 0, 56].every((dz) => d.isChunkLoaded({ x: x + dx, y: 0, z: z + dz })))) break;
            await t.wait(1);
        }
        await look();
    } finally {
        d.runCommand(`tickingarea remove ${name}`);
    }
}

for (const [dimension, heights] of [["overworld", [-45, -30, -10, 10, 30, 50, 70]], ["nether", [40, 50, 60, 70, 80, 95]]]) {
    test(`structures of the ${dimension}`, async (t) => {
        const d = t.dimension;
        const all = {};
        const from = dimension === "overworld" ? d.calculateClosestBiomeFromSeed({ x: 0, y: -45, z: 0 }, "minecraft:deep_dark") ?? { x: 0, z: 0 } : { x: 0, z: 0 };
        t.log("from", from);
        for (let i = 0; i < 40; i++) {
            const angle = i * 2.4;
            const far = 75 * Math.sqrt(i);
            const x = Math.round(from.x + Math.cos(angle) * far);
            const z = Math.round(from.z + Math.sin(angle) * far);
            try {
                await visit(t, d, x, z, `look_${dimension}`, () => {
                    for (let dx = -56; dx <= 56; dx += 8) for (let dz = -56; dz <= 56; dz += 8) for (const y of heights) {
                        let found = [];
                        try { found = d.getGeneratedStructures({ x: x + dx, y, z: z + dz }); } catch { /* not loaded */ }
                        for (const s of found) {
                            const list = all[s] ??= [];
                            if (!list.some((p) => Math.abs(p[0] - x - dx) + Math.abs(p[2] - z - dz) < 64)) {
                                list.push([x + dx, y, z + dz]);
                                t.log(s.replace("minecraft:", ""), [x + dx, y, z + dz], "here", d.getBlock({ x: x + dx, y, z: z + dz })?.typeId, d.getBiome({ x: x + dx, y, z: z + dz }).id);
                            }
                        }
                    }
                });
            } catch (e) { t.log("visit", String(e)); }
        }
        t.log("all", Object.fromEntries(Object.entries(all).map(([k, v]) => [k, v.length])));
    }, { ticks: 9000, dimension });
}

test("every light", async (t) => {
    const d = t.dimension;
    const y = 200;
    const glowing = [];
    const types = BlockTypes.getAll().map((b) => b.id).filter((id) => !id.includes("light_block") && !id.startsWith("quality"));
    t.log("types", types.length);
    const spots = [];
    for (let x = -36; x <= 36; x += 4) for (let z = -36; z <= 36; z += 4) spots.push([x, z]);
    // Each one in a box of its own
    while (types.length) {
        const now = types.splice(0, 200);
        const placed = [];
        now.forEach((id, i) => {
            const [x, z] = spots[i];
            const at = { ...t.at(x, 0, z), y };
            try {
                d.fillBlocks(new BlockVolume({ x: at.x - 1, y: y - 1, z: at.z - 1 }, { x: at.x + 1, y: y + 1, z: at.z + 1 }), "minecraft:stone");
                d.getBlock(at).setType(id);
                placed.push([id, at]);
            } catch (e) { t.log("can't", id, String(e)); }
        });
        await t.wait(6);
        for (const [id, at] of placed) {
            const light = d.getLightLevel(at);
            if (light > 0) glowing.push(`${id.replace("minecraft:", "")}:${light}${d.getBlock(at).typeId === id ? "" : `!${d.getBlock(at).typeId}`}`);
        }
        d.fillBlocks(new BlockVolume({ ...t.at(-40, 0, -40), y: y - 1 }, { ...t.at(0, 0, 40), y: y + 1 }), "minecraft:air");
        d.fillBlocks(new BlockVolume({ ...t.at(1, 0, -40), y: y - 1 }, { ...t.at(40, 0, 40), y: y + 1 }), "minecraft:air");
        await t.wait(2);
    }
    for (let i = 0; i < glowing.length; i += 25) t.log("glow", glowing.slice(i, i + 25).join(" "));
}, { ticks: 1500 });

test("light follows a gremlin", async (t) => {
    t.origin.y = 200;
    t.fill(-20, -1, -20, 20, -1, 20, "minecraft:stone");
    await t.wait(5);
    const g = t.spawn("quality_of_life:copper_gremlin", 0, 0, 0);
    const seen = [];
    for (let i = 0; i < 100; i++) {
        await t.wait(4);
        const all = t.count(-20, 0, -20, 20, 4, 20, "quality_of_life:gremlin_glow");
        const p = t.relative(g.location);
        seen.push(`${all}:${p.x.toFixed(1)},${p.y.toFixed(1)},${p.z.toFixed(1)}:${t.dimension.getLightLevel(g.location)}`);
    }
    t.log(seen);
    const p = t.relative(g.location);
    g.applyDamage(2);
    await t.wait(20);
    t.log("panics", Math.hypot(t.relative(g.location).x - p.x, t.relative(g.location).z - p.z), t.health(g));
    g.kill();
    await t.wait(10);
    t.equal(t.count(-20, 0, -20, 20, 4, 20, "quality_of_life:gremlin_glow"), 0, "light that stayed");
    t.set(5, 0, 5, "quality_of_life:gremlin_glow");
    await t.wait(30);
    t.equal(t.block(5, 0, 5).typeId, "minecraft:air", "a forgotten light");
}, { ticks: 1200 });
