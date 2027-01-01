import { Direction, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const r = (n) => Math.round(n * 1000) / 1000;
const short = (v) => (v ? [r(v.x), r(v.y), r(v.z)] : v);

test("measure: mushlings run away", async (t) => {
    for (const mode of [GameMode.Survival, GameMode.Creative]) {
        const player = t.player(0, 0, 0, { mode });
        const mob = t.spawn("quality_of_life:red_mushling", 3, 0, 0);
        const way = [];
        for (let i = 0; i < 8; i++) { way.push(short(t.relative(mob.location))); await t.wait(10); }
        t.log(mode, way, "scale", mob.getComponent("minecraft:scale")?.value, "speed", mob.getComponent("minecraft:movement")?.currentValue, "health", t.health(mob), "baby", mob.hasComponent("minecraft:is_baby"), mob.getAABB());
        mob.remove();
        player.disconnect();
        t.players.pop();
        await t.wait(5);
    }
});

test("measure: eggs", async (t) => {
    const player = t.player(0, 0, 0);
    const mob = t.spawn("quality_of_life:red_mushling", 0, 0, 2);
    mob.addEffect("slowness", 2000, { amplifier: 250 });
    await t.wait(5);
    player.setItem(new ItemStack("quality_of_life:red_mushling_spawn_egg", 5), 0, true);
    await t.wait(3);
    player.lookAtEntity(mob);
    await t.wait(3);
    t.log("with entity", player.interactWithEntity(mob));
    await t.wait(5);
    t.log(t.entities("quality_of_life:red_mushling").map((e) => [e.hasComponent("minecraft:is_baby"), short(t.relative(e.location))]), t.carried(player, "quality_of_life:red_mushling_spawn_egg"));
    t.log("on block", player.useItemInSlotOnBlock(0, t.at(3, -1, 3), Direction.Up));
    await t.wait(5);
    t.log(t.entities("quality_of_life:red_mushling").map((e) => [e.hasComponent("minecraft:is_baby"), e.getComponent("minecraft:scale")?.value, short(t.relative(e.location)), e.getAABB().extent]), t.carried(player, "quality_of_life:red_mushling_spawn_egg"));
});

test("measure: walking and jumping when slowed", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const go = async (name, before, each, jump) => {
        player.teleport(t.at(0.5, 0, -15));
        await t.wait(5);
        before?.();
        player.move(0, 1);
        await t.wait(10);
        const start = player.location;
        let top = 0;
        for (let i = 0; i < 40; i++) {
            if (jump && player.isOnGround) player.jump();
            each?.();
            await t.wait(1);
            top = Math.max(top, player.location.y - start.y);
        }
        t.log(name, "blocks in 40 ticks", r(Math.hypot(player.location.x - start.x, player.location.z - start.z)), "jumped", r(top));
        player.stopMoving();
        player.removeEffect("slowness");
        await t.wait(5);
    };
    const slow = (amplifier) => () => player.addEffect("slowness", 200, { amplifier, showParticles: false });
    await go("normal");
    await go("normal jumping", undefined, undefined, true);
    for (const amplifier of [3, 4, 5]) await go(`slowness ${amplifier}`, slow(amplifier));
    await go("slowness 4 jumping", slow(4), undefined, true);
    await go("slowness 4 jumping, pushed down", slow(4), () => { if (!player.isOnGround && player.getVelocity().y > 0) player.applyKnockback({ x: 0, z: 0 }, -0.3); }, true);
    await go("slowness 4 jumping, stopped", slow(4), () => { if (!player.isOnGround && player.getVelocity().y > 0) player.clearVelocity(); }, true);
    await go("slowness 4 jumping, impulse", slow(4), () => { if (!player.isOnGround && player.getVelocity().y > 0) player.applyImpulse({ x: 0, y: -player.getVelocity().y, z: 0 }); }, true);
}, { ticks: 1200 });

test("measure: thorns", async (t) => {
    const zombie = t.spawn("minecraft:husk", 0, 0, 0);
    const armored = t.spawn("minecraft:husk", 5, 0, 0);
    for (const [slot, item] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(armored, slot, `minecraft:diamond_${item}`);
    const player = t.player(10, 0, 0);
    for (const e of [zombie, armored]) e.addEffect("slowness", 2000, { amplifier: 250 });
    await t.wait(20);
    for (const who of [zombie, armored, player]) {
        const start = who.location;
        const health = [t.health(who)];
        for (let i = 0; i < 40; i++) {
            if (i % 5 === 0) health.push(who.applyDamage(1, { cause: EntityDamageCause.contact }));
            await t.wait(1);
            if (i % 5 === 4) health.push(r(t.health(who)));
        }
        t.log(who.typeId, health, "moved", r(Math.hypot(who.location.x - start.x, who.location.z - start.z)));
    }
});

test("measure: where roots go", async (t) => {
    const rows = [["minecraft:stone", {}], ["minecraft:smooth_stone_slab", {}], ["minecraft:smooth_stone_slab", { "minecraft:vertical_half": "top" }], ["minecraft:oak_stairs", {}], ["minecraft:oak_stairs", { upside_down_bit: true }], ["minecraft:chest", {}],
        ["minecraft:oak_fence", {}], ["minecraft:glass_pane", {}], ["minecraft:glass", {}], ["minecraft:oak_leaves", {}], ["minecraft:farmland", {}], ["minecraft:soul_sand", {}], ["minecraft:hopper", {}], ["minecraft:crafting_table", {}], ["minecraft:water", {}]];
    for (const [i, [type, states]] of rows.entries()) {
        const x = i % 5 * 8 - 16;
        const z = Math.floor(i / 5) * 8 - 8;
        t.fill(x - 2, 0, z - 2, x + 2, 0, z + 2, "minecraft:stone");
        t.fill(x - 1, 1, z - 1, x + 1, 1, z + 1, type, states);
        const ball = t.dimension.spawnEntity("quality_of_life:warped_spore_ball", t.at(x + 0.5, 4, z + 0.5));
        ball.getComponent("minecraft:projectile").shoot({ x: 0, y: -0.5, z: 0 });
    }
    const hits = [];
    world.afterEvents.projectileHitBlock.subscribe((e) => { if (Math.abs(e.location.x - t.origin.x) < 60) hits.push([e.projectile.typeId, e.projectile.isValid, e.getBlockHit().block.typeId, e.getBlockHit().face]); });
    await t.wait(30);
    for (const [i, [type, states]] of rows.entries()) {
        const x = i % 5 * 8 - 16;
        const z = Math.floor(i / 5) * 8 - 8;
        t.log(type, states, "on it", t.count(x - 1, 2, z - 1, x + 1, 2, z + 1, "quality_of_life:thorny_roots"), "beside", t.count(x - 2, 1, z - 2, x + 2, 1, z + 2, "quality_of_life:thorny_roots"), "on the ground", t.count(x - 3, 0, z - 3, x + 3, 0, z + 3, "quality_of_life:thorny_roots"));
    }
    t.log("hits", hits.length, hits.slice(0, 3));
});

test("measure: withering", async (t) => {
    t.fill(-3, 0, -3, 3, 0, 3, "minecraft:tall_grass");
    t.fill(-3, 1, -3, 3, 1, 3, "minecraft:tall_grass", { upper_block_bit: true });
    const player = t.player(0, 0, -8);
    await t.wait(10);
    player.setItem(new ItemStack("quality_of_life:brown_spore_ball", 8), 0, true);
    player.setRotation({ x: 15, y: 0 });
    await t.wait(3);
    const used = [];
    world.afterEvents.itemUse.subscribe((e) => used.push(e.itemStack.typeId));
    player.useItemInSlot(0);
    await t.until(() => t.entities("quality_of_life:brown_spore_ball").length, 5, "no ball");
    await t.until(() => t.count(-10, 0, -10, 10, 3, 20, "quality_of_life:slowing_roots") === 13, 60, "no roots");
    t.log("used", used, t.carried(player, "quality_of_life:brown_spore_ball"), "upper halves left", t.count(-3, 1, -3, 3, 1, 3, "minecraft:tall_grass"), "lower", t.count(-3, 0, -3, 3, 0, 3, "minecraft:tall_grass"));
    const counts = [];
    for (let i = 0; i < 65; i++) {
        await t.wait(10);
        counts.push(t.count(-10, 0, -10, 10, 3, 20, "quality_of_life:slowing_roots"));
    }
    t.log("counts", counts, "items", t.dropped("quality_of_life:slowing_roots"), t.entities("minecraft:item").length);
}, { ticks: 800 });

test("measure: loot", async (t) => {
    const n = { brown: 0, mushroom_cap: 0, tissue: 0 };
    for (let i = 0; i < 100; i++) t.spawn("quality_of_life:brown_mushling", i % 5 - 2, 0, 0).kill();
    await t.wait(40);
    t.log("spores", t.dropped("quality_of_life:brown_spores"), "caps", t.dropped("quality_of_life:brown_mushroom_cap"), "tissue", t.dropped("quality_of_life:mushroom_tissue"));
});
