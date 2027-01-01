import { EnchantmentType, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const KATANA = Q + "katana", SWORD = "minecraft:iron_sword";
const { entityAttack } = EntityDamageCause;

/** An item with enchantments, such as made(KATANA, { sharpness: 5 }). */
function made(type, enchantments = {}) {
    const stack = new ItemStack(type);
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    return stack;
}
const wearOf = (stack) => { try { return stack?.getComponent("minecraft:durability")?.damage; } catch { return undefined; } };
const round = (n) => Math.round(n * 1000) / 1000;

/** Writes down every blow on somebody. */
function blows(t, victim) {
    const list = [], start = system.currentTick;
    const note = (kind) => ({ hurtEntity, damage, damageSource: { cause, damagingEntity } }) => {
        if (hurtEntity.isValid && hurtEntity.id === victim.id) list.push(`${system.currentTick - start}${kind}${round(damage)}${cause === entityAttack ? "" : cause}${damagingEntity ? "" : "!"}`);
    };
    const before = world.beforeEvents.entityHurt.subscribe(note("?")), after = world.afterEvents.entityHurt.subscribe(note("="));
    const hit = world.afterEvents.entityHitEntity.subscribe(({ hitEntity }) => { if (hitEntity.isValid && hitEntity.id === victim.id) list.push(`${system.currentTick - start}hit`); });
    t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); world.afterEvents.entityHitEntity.unsubscribe(hit); });
    return list;
}
const full = (e) => e.getComponent("minecraft:health").resetToMaxValue();

/** Somebody who stays where they are. */
function still(t, type, x, y, z) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
    return mob;
}

test("research: what gets through", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    let camel = still(t, "minecraft:camel", 0, 0, 3);
    await t.wait(20);
    const near = () => { camel.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(camel); };
    t.hold(player, new ItemStack(SWORD));
    for (const cause of Object.values(EntityDamageCause)) for (const damage of [3, 14]) {
        if (!camel.isValid) camel = still(t, "minecraft:camel", 0, 0, 3);
        full(camel); near(); camel.extinguishFire();
        await t.wait(22);
        near();
        await t.wait(1);
        const list = blows(t, camel);
        player.attackEntity(camel);
        await t.wait(3);
        const b0 = t.health(camel);
        let did;
        try { did = camel.applyDamage(damage, { cause, damagingEntity: player }); } catch (error) { t.log(cause, "can't"); break; }
        const second = round(t.health(camel) - b0);
        await t.wait(6);
        near();
        await t.wait(1);
        const c0 = t.health(camel);
        player.attackEntity(camel);
        t.log("CAUSE", cause, damage, { did, second, third: round(t.health(camel) - c0) }, list.join(" "));
        await t.wait(1);
    }
}, { ticks: 4000 });

test("research: when the next one lands", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const camel = still(t, "minecraft:camel", 0, 0, 3);
    await t.wait(20);
    const near = () => { camel.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(camel); };
    t.hold(player, new ItemStack(SWORD));
    for (const gap of [11, 12, 13, 14]) {
        full(camel); near();
        await t.wait(25);
        near();
        await t.wait(1);
        const list = blows(t, camel);
        player.attackEntity(camel);
        await t.wait(3);
        camel.applyDamage(14, { cause: entityAttack, damagingEntity: player });
        await t.wait(gap - 4);
        near();
        await t.wait(1);
        player.attackEntity(camel);
        await t.wait(2);
        t.log("NEXT", gap, list.join(" "));
    }
    // Asks the game what it would do, and takes the health away by itself
    for (const [name, x, change] of [["cancel", 100, (event) => { event.cancel = true; }], ["set 7", 14, (event) => { event.damage = 7; }], ["set 14", 100, (event) => { event.damage = 14; }], ["set 20", 100, (event) => { event.damage = 20; }], ["halve", 14, (event) => { event.damage /= 2; }]]) {
        full(camel); near();
        await t.wait(25);
        near();
        await t.wait(1);
        const list = blows(t, camel);
        player.attackEntity(camel);
        await t.wait(3);
        const listener = world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === camel.id) change(event); });
        const b0 = t.health(camel), did = camel.applyDamage(x, { cause: entityAttack, damagingEntity: player });
        world.beforeEvents.entityHurt.unsubscribe(listener);
        const second = round(t.health(camel) - b0);
        if (name === "cancel") camel.getComponent("minecraft:health").setCurrentValue(b0 - 7);
        await t.wait(6);
        near();
        await t.wait(1);
        player.attackEntity(camel);
        await t.wait(2);
        t.log("ASK", name, { did, second, left: t.health(camel), of: camel.getComponent("minecraft:health").effectiveMax }, list.join(" "));
    }
}, { ticks: 1000 });

test("research: players with armor and yellow hearts", async (t) => {
    const player = t.player(0, 0, 0);
    const other = t.player(0, 0, 3);
    await t.wait(20);
    t.hold(player, new ItemStack(SWORD));
    const health = () => `${round(t.health(other))}`;
    for (const how of ["bare", "absorption", "absorption and health", "armor", "armor and sharpness", "armor and thorns"]) {
        full(other); full(player);
        other.removeEffect("absorption");
        t.hold(player, made(SWORD, how.includes("sharpness") ? { sharpness: 5 } : {}));
        if (how.startsWith("absorption")) other.addEffect("absorption", 2000, { amplifier: 1 });
        if (how.startsWith("armor")) for (const [slot, item] of Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" })) t.wear(other, slot, made(`minecraft:iron_${item}`, how.includes("thorns") ? { thorns: 3 } : {}));
        other.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(other);
        await t.wait(25);
        const list = blows(t, other), a = health();
        player.attackEntity(other);
        const b = health();
        await t.wait(3);
        if (how === "absorption and health") other.getComponent("minecraft:health").setCurrentValue(t.health(other) - 7);
        else other.applyDamage(how.includes("sharpness") ? 26.5 : 14, { cause: entityAttack, damagingEntity: player });
        const c = health();
        await t.wait(3);
        other.removeEffect("absorption");
        const armor = other.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Chest)?.getComponent("minecraft:durability")?.damage;
        t.log("PLAYER", how, { a, b, c, attacker: t.health(player), armor }, list.join(" "));
    }
}, { ticks: 600 });

test("research: what a sword does", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const victims = {};
    for (const [i, type] of ["camel", "husk", "spider"].entries()) victims[type] = still(t, `minecraft:${type}`, 30, 0, i * 4 - 4);
    const blow = async (name, victim, stack, falling) => {
        full(victim);
        victim.teleport(t.at(0.5, 0, 3));
        await t.wait(22);
        t.hold(player, stack);
        victim.teleport(t.at(0.5, 0, 2.5));
        if (falling) player.teleport(t.at(0.5, 2, 0.5)); else player.teleport(t.at(0.5, 0, 0.5));
        await t.wait(falling ? 4 : 2);
        player.lookAtEntity(victim);
        const list = blows(t, victim), before = t.health(victim);
        const hit = player.attackEntity(victim);
        const lost = round(before - t.health(victim));
        const fire = victim.getComponent("minecraft:onfire")?.onFireTicksRemaining;
        await t.wait(2);
        t.log(name, { hit, lost, fire, wear: wearOf(t.held(player)), slow: [victim.getEffect("slowness")?.amplifier, victim.getEffect("slowness")?.duration], v: round(victim.location.z - t.at(0, 0, 2.5).z) }, list.join(" "));
        victim.extinguishFire();
        victim.teleport(t.at(30, 0, 0));
    };
    for (const type of [SWORD, KATANA, "minecraft:diamond_sword", "minecraft:stick"]) await blow(`plain ${type}`, victims.camel, new ItemStack(type));
    for (const type of [SWORD, KATANA]) await blow(`falling ${type}`, victims.camel, new ItemStack(type), true);
    for (const [name, victim, levels] of [["sharpness", victims.camel, [1, 3, 5]], ["smite", victims.husk, [1, 5]], ["bane_of_arthropods", victims.spider, [1, 5]], ["fire_aspect", victims.camel, [1, 2]], ["knockback", victims.camel, [2]]])
        for (const level of levels) for (const type of [SWORD, KATANA]) await blow(`${name} ${level} ${type}`, victim, made(type, { [name]: level }));
    for (const type of [SWORD, KATANA]) { await blow(`husk ${type}`, victims.husk, new ItemStack(type)); await blow(`spider ${type}`, victims.spider, new ItemStack(type)); }
    for (const effect of ["strength", "weakness"]) for (const amplifier of [0, 1, 2]) {
        player.addEffect(effect, 400, { amplifier });
        await blow(`${effect} ${amplifier + 1}`, victims.camel, new ItemStack(KATANA));
        await blow(`${effect} ${amplifier + 1} sharpness 5`, victims.camel, made(KATANA, { sharpness: 5 }));
        player.removeEffect(effect);
    }
    player.addEffect("strength", 400, { amplifier: 1 });
    player.addEffect("weakness", 400, { amplifier: 0 });
    await blow("both", victims.camel, new ItemStack(KATANA));
}, { ticks: 3000 });

test("research: what a sword does to blocks", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const block of ["minecraft:web", "minecraft:bamboo", "minecraft:dirt", "minecraft:oak_leaves", "minecraft:pumpkin", "minecraft:melon_block", "minecraft:cocoa", "minecraft:vine", "minecraft:oak_planks"]) {
        const took = {};
        for (const item of ["minecraft:stick", SWORD, KATANA]) {
            t.set(0, 0, 2, "minecraft:air");
            t.set(0, 0, 3, "minecraft:jungle_log");
            try { t.set(0, 0, 2, block, block.endsWith("cocoa") ? { direction: 0, age: 2 } : block.endsWith("vine") ? { vine_direction_bits: 1 } : {}); } catch (error) { t.log(block, String(error)); }
            t.hold(player, new ItemStack(item));
            player.lookAtBlock(t.at(0, 0, 2));
            await t.wait(4);
            if (t.block(0, 0, 2).typeId !== block) { took[item] = `gone: ${t.block(0, 0, 2).typeId}`; continue; }
            const start = system.currentTick;
            player.breakBlock(t.at(0, 0, 2));
            for (let i = 0; i < 400 && t.block(0, 0, 2).typeId === block; i++) await t.wait(1);
            const ticks = system.currentTick - start;
            player.stopBreakingBlock();
            await t.wait(3);
            const lying = t.entities("minecraft:item", 8).map((e) => e.getComponent("minecraft:item").itemStack).map((s) => `${s.amount} ${s.typeId}`);
            took[item] = [ticks, wearOf(t.held(player)), lying.join()];
            for (const e of t.entities("minecraft:item", 8)) e.remove();
            player.getComponent("minecraft:inventory").container.clearAll();
        }
        t.log(block, took);
    }
    player.setGameMode(GameMode.Creative);
    for (const item of [SWORD, KATANA]) {
        t.set(0, 0, 2, "minecraft:dirt");
        t.hold(player, new ItemStack(item));
        player.lookAtBlock(t.at(0, 0, 2));
        await t.wait(4);
        const did = player.breakBlock(t.at(0, 0, 2));
        await t.wait(20);
        player.stopBreakingBlock();
        t.log("creative", item, did, t.block(0, 0, 2).typeId);
    }
}, { ticks: 6000 });

test("research: looting and who holds it", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const looting = made(KATANA, { looting: 3 }), none = new ItemStack(KATANA);
    const counts = {};
    for (const [name, main, off, swap] of [["none", none, none], ["main", looting, none], ["off", none, looting], ["swapped", none, looting, true]]) {
        player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, off);
        t.hold(player, main);
        await t.wait(3);
        let n = 0;
        for (let i = 0; i < 200; i++) {
            const pig = t.spawn("minecraft:husk", 20, 0, 0);
            const equipment = player.getComponent("minecraft:equippable");
            if (swap) equipment.setEquipment(EquipmentSlot.Mainhand, off);
            pig.applyDamage(1000, { cause: entityAttack, damagingEntity: player });
            if (swap) equipment.setEquipment(EquipmentSlot.Mainhand, main);
        }
        await t.wait(40);
        n = t.dropped("minecraft:rotten_flesh");
        counts[name] = n;
        for (const e of t.entities("minecraft:item")) e.remove();
    }
    t.log("rotten flesh of 200 husks", counts);
}, { ticks: 600 });

test("research: the off hand and enchantments", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const equipment = player.getComponent("minecraft:equippable");
    for (const item of [KATANA, SWORD, "minecraft:shield"]) {
        let did;
        try { did = equipment.setEquipment(EquipmentSlot.Offhand, new ItemStack(item)); } catch (error) { did = String(error); }
        t.log("off hand", item, did, equipment.getEquipment(EquipmentSlot.Offhand)?.typeId);
    }
    for (const item of [KATANA, SWORD]) {
        const stack = new ItemStack(item), able = stack.getComponent("minecraft:enchantable"), durability = stack.getComponent("minecraft:durability");
        const can = ["sharpness", "smite", "bane_of_arthropods", "knockback", "fire_aspect", "looting", "unbreaking", "mending", "vanishing", "efficiency", "silk_touch", "fortune", "power", "breach", "impaling"].filter((name) => able.canAddEnchantment({ type: new EnchantmentType(name), level: 1 }));
        t.log(item, can, able.slots, durability.maxDurability, [0, 1, 2, 3].map((level) => durability.getDamageChance(level)), stack.getTags(), stack.getComponents().map((c) => c.typeId));
    }
});
