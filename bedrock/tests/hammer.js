import { Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const WHOLE = "quality_of_life:thors_hammer", CHARGED = "quality_of_life:thors_hammer_charged", BROKEN = "quality_of_life:thors_hammer_broken";
const COOLDOWN = "quality_of_life_thors_hammer";

/** Writes down what happens to a player. */
function listen(t, player) {
    const events = [], start = system.currentTick;
    const add = (when, name) => {
        const signal = world[when][name];
        const listener = signal.subscribe((event) => {
            if ((event.source ?? event.player ?? event.entity ?? event.deadEntity)?.id !== player.id) return;
            events.push(`${when[0]}:${name}@${system.currentTick - start}${event.useDuration !== undefined ? `:${event.useDuration}` : ""}${event.isFirstEvent === undefined ? "" : event.isFirstEvent ? " first" : " again"}${event.button ?? ""}${event.newButtonState ?? ""}${event.itemStack ? ` ${event.itemStack.typeId.replace("quality_of_life:", "")}` : ""}${event.slot ?? ""}`);
        });
        t.cleanup.push(() => signal.unsubscribe(listener));
    };
    for (const name of ["itemUse", "playerInteractWithBlock", "entityHurt"]) add("beforeEvents", name);
    for (const name of ["itemUse", "itemStartUse", "itemStopUse", "itemReleaseUse", "itemStartUseOn", "playerInteractWithBlock", "playerPlaceBlock", "playerButtonInput", "entityStartSneaking", "playerInventoryItemChange", "entityDie", "playerSpawn"]) add("afterEvents", name);
    return events;
}

test("probe: use", async (t) => {
    const player = t.player();
    await t.wait(10);
    const events = listen(t, player);
    for (const type of [WHOLE, CHARGED, BROKEN]) {
        player.setItem(new ItemStack(type), 0, true);
        await t.wait(3);
        events.length = 0;
        t.log(type, "use", player.useItemInSlot(0));
        await t.wait(12);
        player.stopUsingItem();
        await t.wait(3);
        t.log(type, "air", events.splice(0), "cooldown", player.getItemCooldown(COOLDOWN));
        player.startItemCooldown(COOLDOWN, 30);
        t.log(type, "use on cooldown", player.useItemInSlot(0));
        await t.wait(5);
        player.stopUsingItem();
        await t.wait(3);
        t.log(type, "cooldown", events.splice(0), player.getItemCooldown(COOLDOWN));
        await t.wait(30);
        for (const sneaking of [false, true]) {
            player.isSneaking = sneaking;
            player.lookAtBlock(t.at(2, -1, 0));
            await t.wait(4);
            events.length = 0;
            const used = player.useItemInSlotOnBlock(0, t.at(2, -1, 0), Direction.Up);
            await t.wait(6);
            player.stopUsingItem();
            player.stopInteracting();
            await t.wait(3);
            t.log(type, "on block, sneaking", sneaking, used, events.splice(0), "placed", t.block(2, 0, 0).typeId, "left", t.held(player)?.typeId);
            t.set(2, 0, 0, "minecraft:air");
            if (!t.held(player)) player.setItem(new ItemStack(type), 0, true);
            await t.wait(3);
        }
        player.isSneaking = false;
    }
});

test("probe: blows and causes", async (t) => {
    const player = t.player(0, 0, 3);
    await t.wait(10);
    const golem = t.spawn("minecraft:iron_golem", 0, 0, 5);
    golem.addEffect("slowness", 2000, { amplifier: 250 });
    for (const type of [WHOLE, CHARGED, BROKEN, "minecraft:trident", "minecraft:iron_sword"]) {
        player.setItem(new ItemStack(type), 0, true);
        await t.wait(20);
        const before = t.health(golem);
        let hits = false;
        for (let i = 0; i < 20 && !hits; i++) {
            player.lookAtEntity(golem);
            await t.wait(1);
            hits = player.attackEntity(golem);
        }
        await t.wait(2);
        t.log(type, "melee", before - t.health(golem), "worn", t.held(player)?.getComponent("minecraft:durability")?.damage);
    }
    golem.remove();
    for (const cause of ["entityAttack", "projectile", "magic", "sonicBoom", "override", "selfDestruct", "lightning", "maceSmash", "thorns", "contact", "none", "wither", "fall", "freezing", "void"]) {
        const row = [];
        for (const resists of [false, true]) {
            const zombie = t.spawn("minecraft:zombie", 6, 0, 0);
            for (const [slot, name] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(zombie, slot, `minecraft:diamond_${name}`);
            zombie.addEffect("health_boost", 400, { amplifier: 30 });
            zombie.addEffect("slowness", 400, { amplifier: 250 });
            if (resists) zombie.addEffect("resistance", 400, { amplifier: 1 });
            await t.wait(2);
            zombie.getComponent("minecraft:health").setCurrentValue(140);
            await t.wait(1);
            const before = t.health(zombie);
            let said;
            const listener = world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === zombie.id) said = `${event.damage}/${event.damageSource.cause}/${event.damageSource.damagingEntity?.typeId}`; });
            const done = zombie.applyDamage(10, { cause: EntityDamageCause[cause], damagingEntity: player });
            const second = zombie.applyDamage(10, { cause: EntityDamageCause[cause], damagingEntity: player });
            const speed = zombie.getVelocity();
            await t.wait(1);
            const later = zombie.getVelocity();
            row.push(`${done}/${second} hurt ${(before - t.health(zombie)).toFixed(2)} event ${said} speed ${Math.hypot(speed.x, speed.z).toFixed(2)},${speed.y.toFixed(2)} later ${Math.hypot(later.x, later.z).toFixed(2)},${later.y.toFixed(2)}`);
            world.beforeEvents.entityHurt.unsubscribe(listener);
            if (!resists) {
                let credit = "nobody";
                const deaths = world.afterEvents.entityDie.subscribe((event) => { if (event.deadEntity.id === zombie.id) credit = `${event.damageSource.damagingEntity?.typeId} ${event.damageSource.cause}`; });
                zombie.applyDamage(1000, { cause: EntityDamageCause[cause], damagingEntity: player });
                await t.wait(2);
                world.afterEvents.entityDie.unsubscribe(deaths);
                row.push(`killed by ${credit}`);
            }
            if (zombie.isValid) zombie.remove();
        }
        t.log(cause, row);
    }
}, { ticks: 1200 });

test("probe: death", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const events = listen(t, player);
    const kept = new ItemStack(CHARGED);
    kept.keepOnDeath = true;
    kept.setDynamicProperty("quality_of_life:hammer", "test");
    player.setItem(kept, 4, true);
    player.setItem(new ItemStack(WHOLE), 6);
    await t.wait(3);
    events.length = 0;
    const listener = world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
        if (deadEntity.id !== player.id) return;
        const { container } = player.getComponent("minecraft:inventory");
        t.log("at entityDie", container?.getItem(4)?.typeId, container?.getItem(6)?.typeId, "dropped", t.dropped(CHARGED), t.dropped(WHOLE));
    });
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(listener));
    player.kill();
    for (const ticks of [1, 2, 5]) {
        await t.wait(ticks);
        const container = player.isValid ? player.getComponent("minecraft:inventory")?.container : undefined;
        t.log("dead", player.isValid, container?.getItem(4)?.typeId, container?.getItem(6)?.typeId, "dropped", t.dropped(CHARGED), t.dropped(WHOLE), player.isValid ? player.location : "");
    }
    t.log("events", events.splice(0));
    try { t.log("respawn", player.respawn()); } catch (error) { t.log("respawn", String(error)); }
    await t.wait(10);
    const { container } = player.getComponent("minecraft:inventory");
    t.log("after", container.getItem(4)?.typeId, container.getItem(4)?.getDynamicProperty("quality_of_life:hammer"), container.getItem(6)?.typeId, events.splice(0), player.location);
});

test("probe: jumps and falls", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    const events = listen(t, player);
    const hurts = world.beforeEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => { if (hurtEntity.id === player.id) events.push(`hurt ${damage} ${damageSource.cause} at ${hurtEntity.location.y} ${hurtEntity.isOnGround}`); });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(hurts));
    for (const [name, go] of [["impulse", () => player.applyImpulse({ x: 0, y: 1.5, z: 0 })], ["knockback", () => player.applyKnockback({ x: 0, z: 0 }, 1.5)]]) {
        player.addEffect("instant_health", 1, { amplifier: 5 });
        const way = [];
        go();
        for (let i = 0; i < 70; i++) {
            way.push(`${(player.location.y - t.origin.y).toFixed(2)}${player.isOnGround ? "g" : ""}${player.isFalling ? "f" : ""}`);
            await t.wait(1);
        }
        t.log(name, way.join(" "), "health", t.health(player), events.splice(0));
    }
    // A fall from 12 blocks
    player.teleport(t.at(0.5, 12, 0.5));
    await t.wait(4);
    player.isSneaking = true;
    await t.wait(40);
    t.log("fall", events.splice(0), t.health(player));
    player.isSneaking = false;
    await t.wait(5);
    player.jump();
    const way = [];
    for (let i = 0; i < 14; i++) {
        way.push(`${(player.location.y - t.origin.y).toFixed(2)}${player.isOnGround ? "g" : ""}${player.isJumping ? "j" : ""}/${player.getVelocity().y.toFixed(2)}`);
        if (i === 4) player.isSneaking = true;
        await t.wait(1);
    }
    t.log("jump", way.join(" "), events.splice(0));
    player.playAnimation("animation.quality_of_life.hammer.slam", { controller: "quality_of_life.hammer", blendOutTime: 0.1 });
    for (const sound of ["item.trident.throw", "item.trident.hit", "item.trident.hit_ground", "item.trident.return", "item.trident.riptide_2", "mace.smash_air", "mace.smash_ground", "mace.heavy_smash_ground", "beacon.power", "break.heavy_core", "place.heavy_core", "ambient.weather.lightning.impact", "ambient.weather.thunder"]) t.dimension.playSound(sound, player.location);
});

test("probe: things", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    // the block entity right after the block was set
    t.set(3, 0, 0, WHOLE);
    const block = t.block(3, 0, 0);
    const properties = block.getComponent("minecraft:dynamic_properties");
    t.log("block entity at once", !!properties);
    try { properties?.set("data", "{\"charge\":6}"); } catch (error) { t.log(String(error)); }
    await t.wait(1);
    t.log("block entity later", t.block(3, 0, 0).getComponent("minecraft:dynamic_properties")?.get("data"));
    block.setPermutation(block.permutation.withState("quality_of_life:lit", true));
    await t.wait(1);
    t.log("after another state", t.block(3, 0, 0).getComponent("minecraft:dynamic_properties")?.get("data"));
    const listener = world.beforeEvents.playerBreakBlock.subscribe(({ block }) => t.log("breaks", block.typeId, block.getComponent("minecraft:dynamic_properties")?.get("data")));
    t.cleanup.push(() => world.beforeEvents.playerBreakBlock.unsubscribe(listener));
    // blocks against it
    player.setItem(new ItemStack("minecraft:stone", 8), 0, true);
    player.teleport(t.at(3.5, 0, 3.5));
    for (const sneaking of [false, true]) {
        player.isSneaking = sneaking;
        player.lookAtBlock(t.at(3, 0, 0));
        await t.wait(10);
        t.log("stone against it", sneaking, player.useItemInSlotOnBlock(0, t.at(3, 0, 0), Direction.South), t.block(3, 0, 1).typeId);
        await t.wait(4);
        t.set(3, 0, 1, "minecraft:air");
        player.stopInteracting();
    }
    player.isSneaking = false;
    // what can destroy a hammer that lies around
    const names = { explosion: (at) => t.dimension.createExplosion(at, 3, { breaksBlocks: false }), lightning: (at) => t.dimension.spawnEntity("minecraft:lightning_bolt", at), damage: (_, item) => item.applyDamage(100) };
    let x = -30;
    for (const [name, harm] of Object.entries(names)) {
        const at = t.at(x += 10, 0, 20), item = t.dimension.spawnItem(new ItemStack(CHARGED), at), stone = t.dimension.spawnItem(new ItemStack("minecraft:cobblestone"), at);
        await t.wait(3);
        harm(at, item);
        await t.wait(5);
        t.log("lying around", name, item.isValid, "cobblestone", stone.isValid);
    }
    // an end crystal
    const crystal = t.spawn("minecraft:ender_crystal", 20, 0, 20);
    await t.wait(3);
    t.log("crystal health", crystal.getComponent("minecraft:health")?.currentValue, "hurt", crystal.applyDamage(8, { cause: EntityDamageCause.entityAttack, damagingEntity: player }));
    await t.wait(3);
    t.log("crystal is left", crystal.isValid);
    // how an entity without will flies
    const flying = t.spawn(WHOLE, 0, 1, -5);
    flying.setDynamicProperty("quality_of_life:owner", player.id);
    const way = [];
    for (let i = 0; i < 8 && flying.isValid; i++) {
        flying.clearVelocity();
        flying.applyImpulse({ x: 2, y: 0.1, z: 0 });
        await t.wait(1);
        if (flying.isValid) way.push(`${(flying.location.x - t.origin.x).toFixed(2)},${(flying.location.y - t.origin.y).toFixed(2)}`);
    }
    t.log("flight", way);
    const hurt = t.spawn("minecraft:zombie", 10, 0, -15);
    await t.wait(2);
    t.log("projectile", hurt.applyDamage(8, { damagingProjectile: flying, damagingEntity: player }), 20 - t.health(hurt), hurt.getVelocity());
    await t.wait(1);
    t.log("projectile, later", hurt.getVelocity());
});

test("probe: dragon", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const dragon = t.spawn("minecraft:ender_dragon", 0, 10, 20);
    await t.wait(5);
    for (const cause of ["magic", "sonicBoom", "entityAttack", "override"]) {
        const before = t.health(dragon);
        const done = dragon.applyDamage(25, { cause: EntityDamageCause[cause], damagingEntity: player });
        await t.wait(15);
        t.log("dragon", cause, done, before - t.health(dragon), dragon.getAABB());
    }
    dragon.remove();
}, { dimension: "the_end" });
