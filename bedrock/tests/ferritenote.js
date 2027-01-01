// Only for now: what a real player hears from note blocks.
import { world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", Q = "quality_of_life:";
test("a real player", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node client.js Crafter");
    const find = () => world.getAllPlayers().find((one) => one.name === "Crafter");
    await t.until(find, 3000, "joining");
    const p = find();
    await t.wait(40);
    p.teleport(t.at(0.5, 0, 0.5));
    await t.wait(60);
    for (const type of ["minecraft:dirt", "minecraft:tuff", "minecraft:polished_tuff", "minecraft:calcite_slab", "minecraft:iron_ore", "minecraft:oak_planks", "minecraft:tuff_slab", "minecraft:tuff_stairs", "minecraft:tuff_wall", "minecraft:polished_blackstone_button", "minecraft:polished_blackstone_pressure_plate",
        ...["coffee_planks", "ferrite", "iron_ferrite", "thermite", "polished_ferrite", "ferrite_bricks", "cracked_ferrite_bricks", "ferrite_tiles", "chiseled_ferrite", "ferrite_pillar", "ironbound_ferrite",
            ...["ferrite", "polished_ferrite", "ferrite_brick", "ferrite_tile"].flatMap((name) => ["stairs", "slab", "wall"].map((shape) => `${name}_${shape}`)), "polished_ferrite_button", "polished_ferrite_pressure_plate"].map((name) => Q + name)]) {
        t.set(2, 0, 2, type, /_button$/.test(type) ? (type.startsWith(Q) ? { "minecraft:block_face": "up" } : { facing_direction: 1 }) : undefined);
        t.set(2, 1, 2, `${M}noteblock`);
        await t.wait(4);
        t.log("note block on", t.block(2, 0, 2).typeId);
        t.set(3, 1, 2, `${M}redstone_block`);
        await t.wait(10);
        for (const x of [3, 2]) t.set(x, 1, 2, `${M}air`);
        t.set(2, 0, 2, `${M}air`);
        await t.wait(6);
    }
    p.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 6000 });
