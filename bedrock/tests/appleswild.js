// world: normal
import { BlockVolume, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const MANSION = { x: -3576, z: -600 };
test("chests of a real mansion", async (t) => {
    const over = world.getDimension("overworld");
    for (const name of ["temple", "desert_pyramid", "ruined_portal", "stronghold", "mineshaft", "igloo", "ruins", "ocean_ruin", "trial_chambers", "ancient_city", "buried_treasure", "minecraft:ruined_portal"]) console.info(`[CONSOLE] locate structure ${name}`);
    over.runCommand("tickingarea remove_all");
    await t.wait(20);
    for (const [i, dx] of [-64, 0, 64].entries()) for (const [j, dz] of [-64, 0, 64].entries()) over.runCommand(`tickingarea add circle ${MANSION.x + dx} 64 ${MANSION.z + dz} 3 m${i}${j} true`);
    await t.until(() => [-96, 0, 96].every((dx) => [-96, 0, 96].every((dz) => over.isChunkLoaded({ x: MANSION.x + dx, y: 64, z: MANSION.z + dz }))), 3000, "it is loaded");
    const chests = [];
    for (let x = -64; x < 64; x += 32) for (let z = -64; z < 64; z += 32) {
        const from = { x: MANSION.x + x, y: 50, z: MANSION.z + z };
        for (const place of over.getBlocks(new BlockVolume(from, { x: from.x + 31, y: 110, z: from.z + 31 }), { includeTypes: ["minecraft:chest", "minecraft:trapped_chest"] }).getBlockLocationIterator()) chests.push(over.getBlock(place));
    }
    t.log("chests", chests.length);
    const loot = world.getLootTableManager(), references = loot.generateLootFromTable(loot.getLootTable("quality_of_life/test_chest")) ?? [];
    const { x, y, z } = chests[0]?.location ?? { x: MANSION.x, y: 150, z: MANSION.z };
    world.structureManager.place("mystructure:apple_chests", over, { x, y: 200, z });
    await t.wait(5);
    const made = Array.from({ length: 16 }, (_, i) => over.getBlock({ x: x + 2 * i, y: 200, z }).getItemStack(1, true));
    for (const chest of chests) {
        const stack = chest.getItemStack(1, true), box = chest.getComponent("minecraft:inventory").container;
        t.log(chest.location, chest.typeId, chest.permutation.getAllStates(), "size", box.size, box.emptySlotsCount, "like", made.map((one, i) => (one.isStackableWith(stack) ? i : "")).join(""), "made", references.map((one) => one.isStackableWith(stack)), "others", chests.filter((other) => other.getItemStack(1, true).isStackableWith(stack)).length);
    }
    await t.wait(200);
}, { ticks: 6000, alone: true });
