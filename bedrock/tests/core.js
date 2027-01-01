import { BlockPermutation, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

test("tags of armor", async (t) => {
    for (const material of ["iron", "golden", "copper", "diamond", "netherite", "leather", "chainmail"]) t.log(material, new ItemStack(`minecraft:${material}_chestplate`).getTags().join(" "));
    t.log("turtle", new ItemStack("minecraft:turtle_helmet").getTags().join(" "));
    for (const item of ["netherite_ingot", "diamond", "iron_ingot", "netherite_upgrade_smithing_template", "iron_sword", "warped_fungus", "bundle"]) t.log(item, new ItemStack(`minecraft:${item}`).getTags().join(" "));
});

test("dynamic properties and lore on a sword", async (t) => {
    const sword = new ItemStack("minecraft:iron_sword");
    sword.setDynamicProperty("quality_of_life:charge", 5);
    sword.setLore(["Charged"]);
    const player = t.player();
    t.hold(player, sword);
    await t.wait(2);
    t.equal(t.held(player).getDynamicProperty("quality_of_life:charge"), 5, "charge");
});

test("a speed of a player can be changed", async (t) => {
    const player = t.player(0, 0, -10);
    await t.wait(10);
    const run = async () => {
        player.teleport(t.at(0.5, 0, -10));
        await t.wait(5);
        const from = player.location.z;
        player.move(0, 1);
        await t.wait(40);
        player.stopMoving();
        const way = player.location.z - from;
        await t.wait(10);
        return way;
    };
    const before = await run();
    const movement = player.getComponent("minecraft:movement");
    t.log("movement", movement.currentValue, movement.defaultValue, movement.effectiveMax);
    movement.setCurrentValue(movement.currentValue * 1.5);
    const after = await run();
    t.log("ways", before, after, "value", player.getComponent("minecraft:movement").currentValue);
});

test("how high a player jumps", async (t) => {
    const player = t.player();
    await t.wait(10);
    for (const level of [-1, 0, 1, 2]) {
        if (level >= 0) player.addEffect("jump_boost", 100, { amplifier: level, showParticles: false });
        await t.wait(5);
        const from = player.location.y;
        let top = from;
        player.jump();
        for (let i = 0; i < 30; i++) { await t.wait(1); top = Math.max(top, player.location.y); }
        t.log("jump boost", level, top - from);
    }
});

test("health boost", async (t) => {
    const player = t.player();
    await t.wait(5);
    for (const level of [0, 1]) {
        player.addEffect("health_boost", 200, { amplifier: level, showParticles: false });
        await t.wait(3);
        t.log("health boost", level, player.getComponent("minecraft:health").effectiveMax, t.health(player));
    }
});

test("explosions can be changed", async (t) => {
    t.fill(-6, 0, -6, 6, 10, 6, "minecraft:stone");
    t.set(1, 5, 0, "minecraft:iron_ore");
    const seen = [];
    const listener = world.beforeEvents.explosion.subscribe((event) => {
        if (Math.abs(event.getImpactedBlocks()[0]?.location.x - t.origin.x) < 20) {
            seen.push(event.getImpactedBlocks().length);
            event.setImpactedBlocks(event.getImpactedBlocks().filter((block) => block.typeId !== "minecraft:iron_ore"));
        }
    });
    t.cleanup.push(() => world.beforeEvents.explosion.unsubscribe(listener));
    t.set(0, 5, 0, "minecraft:air");
    t.dimension.createExplosion(t.at(0.5, 5.5, 0.5), 4, { breaksBlocks: true });
    await t.wait(3);
    t.log("blocks", seen, "stone left", t.count(-6, 0, -6, 6, 10, 6, "minecraft:stone"), "of", 13 * 13 * 11 - 2, "cobblestone", t.dropped("minecraft:cobblestone"));
    t.equal(t.block(1, 5, 0).typeId, "minecraft:iron_ore", "ore");
});

test("what a simulated player can do with items", async (t) => {
    const player = t.player();
    const events = [];
    const listen = (name) => {
        const listener = world.afterEvents[name].subscribe((event) => {
            if ((event.source ?? event.player)?.id === player.id) events.push(`${name}@${system.currentTick}${event.useDuration !== undefined ? `:${event.useDuration}` : ""}${event.button ?? ""}${event.newButtonState ?? ""}`);
        });
        t.cleanup.push(() => world.afterEvents[name].unsubscribe(listener));
    };
    for (const name of ["itemUse", "itemStartUse", "itemStopUse", "itemReleaseUse", "itemCompleteUse", "itemStartUseOn", "playerButtonInput", "playerSwingStart", "playerInteractWithBlock", "playerPlaceBlock"]) listen(name);
    await t.wait(5);
    const base = system.currentTick;
    player.useItem(t.hold(player, "minecraft:snowball"));
    await t.wait(5);
    t.hold(player, "minecraft:bow");
    t.log("bow", player.useItemInSlot(0));
    await t.wait(25);
    t.log("stop", player.stopUsingItem()?.typeId);
    await t.wait(5);
    player.isSneaking = true;
    await t.wait(3);
    player.jump();
    await t.wait(10);
    player.isSneaking = false;
    await t.wait(3);
    player.attack();
    t.hold(player, "minecraft:stone", 5);
    await t.wait(2);
    t.log("build", player.useItemInSlotOnBlock(0, t.at(2, -1, 0), "Up"));
    await t.wait(5);
    t.log("start", base, events.join(" "), "snowballs", t.entities("minecraft:snowball").length);
});

test("where a structure is", async (t) => {
    const result = t.dimension.runCommand("locate structure village");
    t.log("locate", result.successCount);
    t.log("biome", t.dimension.getBlock(t.at(0, 0, 0)).typeId, t.dimension.getBiome(t.at(0, 0, 0)).id);
    t.log("light", t.dimension.getLightLevel(t.at(0, 1, 0)), t.dimension.getSkyLightLevel(t.at(0, 1, 0)));
});

test("a mob hurts a player", async (t) => {
    const player = t.player(0, 0, 0);
    const spider = t.spawn("minecraft:cave_spider", 2, 0, 0);
    world.getDimension("overworld").runCommand("time set 18000");
    const causes = [];
    const listener = world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === player.id) { causes.push([event.damage, event.damageSource.cause, event.damageSource.damagingEntity?.typeId]); } });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(listener));
    await t.until(() => t.health(player) < 20, 200, "the spider bites");
    await t.wait(5);
    t.log("causes", causes, "health", t.health(player), "effects", player.getEffects().map((e) => e.typeId));
    spider.remove();
    world.getDimension("overworld").runCommand("time set 6000");
});
