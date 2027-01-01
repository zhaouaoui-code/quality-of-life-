// Only for now: what the game tells the add-on when a real player opens chests and uses apples.
import { ItemStack, system, world } from "@minecraft/server";
import { APPLE, ENCHANTED, GOLDEN, ask, boxOf, count, stacksIn } from "./appletools.js";
import { test } from "./harness.js";

test("a real player", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node eater.js Eater");
    const find = () => world.getAllPlayers().find((one) => one.name === "Eater");
    await t.until(find, 3000, "joining");
    const p = find(), say = (text) => p.sendMessage(`DO ${text}`), events = [];
    await t.wait(40);
    const note = (what) => void events.push(`${system.currentTick} ${what}`);
    world.beforeEvents.playerInteractWithEntity.subscribe((e) => { if (e.player.id === p.id) note(`before entity ${e.target.typeId} ${e.itemStack?.typeId} cancel ${e.cancel}`); });
    world.afterEvents.playerInteractWithEntity.subscribe((e) => { if (e.player.id === p.id) note(`after entity ${e.target.typeId} ${e.beforeItemStack?.amount} ${e.itemStack?.amount}`); });
    world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (e.player.id === p.id) note(`before block ${e.block.typeId} empty ${boxOf(e.block)?.emptySlotsCount} first ${e.isFirstEvent}`); });
    world.beforeEvents.itemUse.subscribe((e) => { if (e.source.id === p.id) note(`use ${e.itemStack.typeId} cancel ${e.cancel}`); });
    world.afterEvents.itemStartUse.subscribe((e) => { if (e.source.id === p.id) note(`start ${e.itemStack.typeId}`); });
    world.afterEvents.itemCompleteUse.subscribe((e) => { if (e.source.id === p.id) note(`complete ${e.itemStack.typeId}`); });
    world.afterEvents.itemStopUse.subscribe((e) => { if (e.source.id === p.id) note(`stop ${e.itemStack?.typeId}`); });
    const go = async (x, z, facing) => { p.teleport(t.at(x, 0, z), { facingLocation: facing ?? t.at(x, 1, z + 5) }); await t.wait(10); };
    const held = (type, amount = 5) => p.getComponent("minecraft:inventory").container.setItem(0, type && new ItemStack(type, amount));
    held();
    await go(0.5, 4);
    await t.wait(60);
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-16, 0, 0));
    await t.wait(10);
    t.dimension.getBlock(t.at(-20, 0, 0)).setPermutation(t.dimension.getBlock(t.at(-16, 0, 0)).permutation);
    await t.wait(10);
    const like = Object.values(t.at(-20, 0, 0)).join(" ");
    for (const i of [6, 0, 9, 15]) {
        const at = t.at(-16 + 2 * i, 0, 0);
        await go(-15.5 + 2 * i, 2.2, { x: at.x + 0.5, y: at.y + 0.5, z: at.z + 0.5 });
        say(`open ${at.x} ${at.y} ${at.z} ${like}`);
        await t.wait(20);
        t.log("chest", i, count(stacksIn(boxOf(t.dimension.getBlock(at)))), stacksIn(boxOf(t.dimension.getBlock(at))).length, events.splice(0));
        say("close");
        await t.wait(10);
    }
    // minecarts
    for (let i = 0; i < 20; i++) world.structureManager.place("mystructure:apple_minecart", t.dimension, t.at(3 * i - 30, 0, -14), { includeEntities: true });
    await t.wait(10);
    for (const cart of t.entities("minecraft:chest_minecart")) {
        const { x, y, z } = cart.location, empty = boxOf(cart).emptySlotsCount;
        p.teleport({ x, y, z: z - 2 }, { facingLocation: cart.location });
        await t.wait(8);
        say(`touch ${cart.id}`);
        await t.wait(8);
        t.log("cart", empty, count(stacksIn(boxOf(cart))), stacksIn(boxOf(cart)).length, events.splice(0));
        say("close");
        await t.wait(4);
    }
    held(ENCHANTED);
    await go(0.5, 20);
    say("release");
    await t.wait(5);
    say("use");
    await t.wait(50);
    // leaving and coming back
    const before = await ask(t, p), food = p.getComponent("minecraft:player.hunger").currentValue;
    say("leave");
    await t.until(() => !find(), 600, "leaving");
    await t.wait(800);
    console.info("[RUN] cd tools/client && node eater.js Eater");
    await t.until(find, 1200, "coming back");
    const again = find();
    await t.wait(40);
    t.log("before", before, food, "after", await ask(t, again), again.getComponent("minecraft:player.hunger").currentValue, again.getEffects().map(({ typeId, duration }) => `${typeId} ${duration}`));
    again.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 8000 });
