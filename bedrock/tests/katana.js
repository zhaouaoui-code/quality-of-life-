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
    const camel = still(t, "minecraft:camel", 0, 0, 3);
    await t.wait(20);
    const near = () => { camel.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(camel); };
    t.hold(player, new ItemStack(SWORD));
    const plain = (damage) => () => camel.applyDamage(damage, { cause: entityAttack, damagingEntity: player });
    const ways = {
        nothing: undefined,
        seven: plain(7), fourteen: plain(14), hundred: plain(21),
        override: () => camel.applyDamage(3, { cause: EntityDamageCause.override, damagingEntity: player }),
        magic: () => camel.applyDamage(3, { cause: EntityDamageCause.magic, damagingEntity: player }),
        projectile: () => camel.applyDamage(7, { cause: EntityDamageCause.projectile, damagingEntity: player }),
    };
    for (const [name, way] of Object.entries(ways)) {
        for (let i = 0; i < 2; i++) {
            full(camel); near();
            await t.wait(25);
            near();
            await t.wait(1);
            const list = blows(t, camel), first = t.health(camel);
            const hit = player.attackEntity(camel), a = t.health(camel);
            await t.wait(3);
            let did = "";
            const b0 = t.health(camel), speed = camel.getVelocity();
            if (way) did = `${way()} ${round(t.health(camel) - b0)}`;
            const later = camel.getVelocity();
            await t.wait(6 + i);
            near();
            await t.wait(1);
            const c0 = t.health(camel);
            const again = player.attackEntity(camel);
            t.log(name, { hit, first: round(a - first), did, again, after: i + 10, third: round(t.health(camel) - c0), pushed: [round(later.x - speed.x), round(later.y - speed.y), round(later.z - speed.z)] }, list.join(" "));
            await t.wait(3);
            t.log(name, list.join(" "));
        }
    }
}, { ticks: 2000 });

test("research: changing the damage in the event", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const camel = still(t, "minecraft:camel", 0, 0, 3);
    await t.wait(20);
    const near = () => { camel.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(camel); };
    t.hold(player, new ItemStack(SWORD));
    for (const gap of [9, 10, 11]) {
        full(camel); near();
        await t.wait(25);
        near();
        await t.wait(1);
        const list = blows(t, camel);
        player.attackEntity(camel);
        await t.wait(3);
        const change = world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === camel.id) event.damage = 7; });
        const before = t.health(camel), did = camel.applyDamage(100, { cause: entityAttack, damagingEntity: player });
        world.beforeEvents.entityHurt.unsubscribe(change);
        const second = round(t.health(camel) - before);
        await t.wait(gap - 3);
        near();
        const again = player.attackEntity(camel), third = t.health(camel);
        t.log("changed", { gap, did, second, again, third: round(third - before - second) });
        await t.wait(3);
        t.log("changed", list.join(" "));
    }
}, { ticks: 1000 });

test("research: through armor", async (t) => {
    const player = t.player(0, 0, 0);
    const other = t.player(0, 0, 3);
    await t.wait(20);
    for (const [slot, item] of Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" })) t.wear(other, slot, `minecraft:iron_${item}`);
    t.hold(player, new ItemStack(SWORD));
    for (const second of [7, 14]) {
        full(other);
        other.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(other);
        await t.wait(25);
        const list = blows(t, other), a = t.health(other);
        player.attackEntity(other);
        const b = t.health(other);
        await t.wait(3);
        const did = other.applyDamage(second, { cause: entityAttack, damagingEntity: player }), c = t.health(other);
        t.log("armor", { first: round(a - b), did, second, then: round(b - c) });
        await t.wait(2);
        t.log("armor", list.join(" "));
        await t.wait(5);
        other.teleport(t.at(0.5, 0, 3)); player.lookAtEntity(other);
        const again = player.attackEntity(other);
        t.log("armor", { again, third: round(c - t.health(other)) });
        await t.wait(2);
    }
}, { ticks: 400 });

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
        t.log(name, { hit, lost, fire, wear: t.held(player)?.getComponent("minecraft:durability")?.damage, slow: [victim.getEffect("slowness")?.amplifier, victim.getEffect("slowness")?.duration], v: round(victim.location.z - t.at(0, 0, 2.5).z) }, list.join(" "));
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
            took[item] = [ticks, t.held(player)?.getComponent("minecraft:durability")?.damage, lying.join()];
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
        for (let i = 0; i < 50; i++) {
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
    t.log("rotten flesh of 50 husks", counts);
}, { ticks: 600 });

test("research: armor stands, boats, villagers and the like", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.hold(player, new ItemStack(KATANA));
    for (const type of ["armor_stand", "boat", "minecart", "villager_v2", "wolf", "ender_crystal", "shulker_bullet", "painting", "ender_dragon", "iron_golem", "tnt"]) {
        let thing;
        try { thing = t.spawn(`minecraft:${type}`, 0, 0, 2); } catch (error) { t.log(type, String(error)); continue; }
        await t.wait(8);
        if (!thing.isValid) { t.log(type, "gone"); continue; }
        try { player.lookAtEntity(thing); } catch (error) { t.log(type, String(error)); }
        await t.wait(1);
        if (!thing.isValid) { t.log(type, "gone"); continue; }
        const list = blows(t, thing), health = () => (thing.isValid ? thing.getComponent("minecraft:health")?.currentValue : "gone");
        const before = health(), families = thing.getComponent("minecraft:type_family")?.getTypeFamilies();
        let hit;
        try { hit = player.attackEntity(thing); } catch (error) { hit = String(error); }
        const after = health();
        await t.wait(3);
        let did = "";
        try { if (thing.isValid) did = `${thing.applyDamage(14, { cause: entityAttack, damagingEntity: player })}`; } catch (error) { did = String(error); }
        const then = health();
        await t.wait(3);
        t.log(type, { before, hit, after, did, then, families }, list.join(" "));
        if (thing.isValid) thing.remove();
        for (const e of t.entities("minecraft:item", 10)) e.remove();
    }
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
