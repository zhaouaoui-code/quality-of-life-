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
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-16, 0, 0));
    held();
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
    const mobs = { zombie: ["minecraft:zombie_villager_v2"], horse: ["minecraft:horse", { spawnEvent: "minecraft:spawn_tame_adult" }] };
    for (const [name, [type, options]] of Object.entries(mobs)) for (const item of [GOLDEN, APPLE, ENCHANTED]) {
        const mob = t.spawn(type, 0, 0, 12, options);
        mob.addEffect("slowness", 2000, { amplifier: 250 }), mob.addEffect("weakness", 2000);
        if (name === "horse") mob.getComponent("minecraft:health").setCurrentValue(3);
        held(item);
        await go(0.5, 9.8, mob.getHeadLocation());
        // the game doesn't tell this client what it holds before it has done something wrong
        say("release");
        await t.wait(5);
        say(`touch ${mob.id}`);
        say("use");
        await t.wait(15);
        say("release");
        await t.wait(5);
        t.log(name, item, "left", p.getComponent("minecraft:inventory").container.getItem(0)?.amount, "health", mob.getComponent("minecraft:health").currentValue, "shakes", mob.hasComponent("minecraft:is_shaking"), "rides", p.hasComponent("minecraft:riding"), events.splice(0));
        mob.remove();
        await t.wait(5);
    }
    // eating, and what is above the hotbar
    await go(0.5, 20);
    for (const item of [GOLDEN, APPLE, ENCHANTED]) {
        held(item);
        await t.wait(5);
        say("release");
        await t.wait(5);
        say("use");
        await t.wait(50);
        say("release");
        t.log("eating", item, p.getComponent("minecraft:inventory").container.getItem(0)?.amount, p.getEffects().map(({ typeId, amplifier }) => `${typeId} ${amplifier}`), await ask(t, p), events.splice(0));
    }
    system.sendScriptEvent("quality_of_life:coffee_start", JSON.stringify({ player: p.name, seconds: 30 }));
    await t.wait(100);
    // one that the game feeds, and one that the add-on feeds
    const [a, b] = [-1.5, 1.5].map((x) => t.spawn("minecraft:horse", x, 0, 24, { spawnEvent: "minecraft:spawn_tame_adult" }));
    for (const [horse, item] of [[a, GOLDEN], [b, APPLE]]) {
        held(item);
        await t.wait(10);
        p.teleport({ ...horse.location, z: horse.location.z - 2.2 }, { facingLocation: horse.getHeadLocation() });
        await t.wait(10);
        say("release");
        await t.wait(5);
        say(`touch ${horse.id}`);
        await t.wait(8);
        t.log("fed", item, p.getComponent("minecraft:inventory").container.getItem(0)?.amount, events.splice(0));
    }
    p.teleport(t.at(0.5, 0, 10));
    for (let i = 0; i < 30 && t.entities("minecraft:horse").length < 3; i++) await t.wait(20);
    t.log("horses", t.entities("minecraft:horse").length, t.entities("minecraft:horse").map((horse) => horse.hasComponent("minecraft:is_baby")));
    for (const [horse, item] of [[a, APPLE], [b, APPLE]]) {
        held(item);
        await t.wait(10);
        p.teleport({ ...horse.location, z: horse.location.z - 2.2 }, { facingLocation: horse.getHeadLocation() });
        await t.wait(10);
        say("release");
        await t.wait(5);
        say(`touch ${horse.id}`);
        await t.wait(8);
        t.log("rests", item, p.getComponent("minecraft:inventory").container.getItem(0)?.amount, "rides", p.hasComponent("minecraft:riding"), events.splice(0));
    }
    // leaving and coming back
    const before = await ask(t, p), food = p.getComponent("minecraft:player.hunger").currentValue;
    say("leave");
    await t.until(() => !find(), 600, "leaving");
    await t.wait(100);
    console.info("[RUN] cd tools/client && node eater.js Eater");
    await t.until(find, 1200, "coming back");
    const again = find();
    await t.wait(40);
    t.log("before", before, food, "after", await ask(t, again), again.getComponent("minecraft:player.hunger").currentValue, again.getEffects().map(({ typeId, duration }) => `${typeId} ${duration}`));
    again.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 8000 });
