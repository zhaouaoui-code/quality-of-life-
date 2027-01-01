// Only for now: which texts a real player gets.
import { ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

test("a real player", async (t) => {
    console.info(`[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; sed 's/^let teleported = false;/client.on("set_title", (p) => say("title", p.type, p.text)); let teleported = false;/' client.js > mine.js; node mine.js Crafter`);
    const find = () => world.getAllPlayers().find((one) => one.name === "Crafter");
    await t.until(find, 3000, "joining");
    const p = find();
    await t.wait(40);
    p.teleport(t.at(0.5, 0, 0.5));
    await t.wait(60);
    const slots = p.getComponent("minecraft:inventory").container;
    world.beforeEvents.playerInteractWithBlock.subscribe((e) => console.info(`[TEST] note interacts ${e.player.name} ${e.itemStack?.typeId} ${e.block.typeId} ${e.cancel} first ${e.isFirstEvent}`));
    world.afterEvents.playerInteractWithBlock.subscribe((e) => console.info(`[TEST] note interacted ${e.player.name} ${e.itemStack?.typeId} ${e.block.typeId}`));
    p.selectedSlotIndex = 0;
    t.log("mode", p.getGameMode(), "level", p.commandPermissionLevel, p.playerPermissionLevel);
    for (const item of ["flint_and_steel", "fire_charge", "stick"]) {
        slots.setItem(0, new ItemStack(`minecraft:${item}`));
        t.set(1, 0, 1, "quality_of_life:thermite");
        await t.wait(20);
        t.log("with", item);
        const { x, y, z } = t.at(1, 0, 1);
        p.sendMessage(`DO use ${JSON.stringify({ x, y, z })}`);
        await t.wait(30);
        t.log("there is", t.dimension.getBlock(t.at(1, 0, 1)).typeId, "above", t.dimension.getBlock(t.at(1, 1, 1)).typeId);
        t.set(1, 1, 1, "minecraft:air");
    }
    t.log("the command");
    p.runCommand("ferritecave");
    await t.wait(600);
    p.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 6000 });
