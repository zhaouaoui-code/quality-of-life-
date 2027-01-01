import { EnchantmentType, EntityDamageCause, EquipmentSlot, ItemStack, Potions, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const speedOf = (p) => p.getComponent("minecraft:movement").currentValue;
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

test("look: what changes the speed of a player", async (t) => {
    const p = t.player(0, 0, -15);
    const m = p.getComponent("minecraft:movement");
    await t.wait(10);
    const go = async (what) => {
        p.move(0, 1, 1);
        await t.wait(6);
        const from = p.location;
        await t.wait(10);
        t.log(what, "value", m.currentValue, "way in 10 ticks", flat(p.location, from), "sprinting", p.isSprinting);
        p.stopMoving();
        p.teleport(t.at(0.5, 0, -15));
        await t.wait(5);
    };
    await go("plain");
    m.setCurrentValue(0.11);
    await go("set .11");
    p.isSprinting = true;
    await t.wait(1);
    t.log("after sprinting", m.currentValue);
    await go("sprint");
    p.isSprinting = true;
    await t.wait(1);
    m.setCurrentValue(m.currentValue * 1.1);
    await go("sprint * 1.1");
    p.isSprinting = false;
    await t.wait(2);
    t.log("after sprint off", m.currentValue);
    p.addEffect("speed", 200, { amplifier: 0 });
    await t.wait(2);
    t.log("with speed", m.currentValue);
    m.setCurrentValue(m.currentValue * 1.1);
    await go("speed * 1.1");
    p.removeEffect("speed");
    await t.wait(2);
    t.log("speed over", m.currentValue);
    m.resetToDefaultValue();
    t.log("reset", m.currentValue);
    p.addEffect("speed", 200, { amplifier: 0 });
    await t.wait(1);
    m.resetToDefaultValue();
    t.log("reset with speed", m.currentValue, "min max", m.effectiveMin, m.effectiveMax, m.defaultValue);
    await go("speed reset");
}, { ticks: 500 });

test("look: extra hearts", async (t) => {
    const p = t.player(0, 0, 0);
    const h = p.getComponent("minecraft:health");
    await t.wait(5);
    p.addEffect("health_boost", 100, { amplifier: 0, showParticles: false });
    t.log("max", h.effectiveMax, "now", h.currentValue);
    h.setCurrentValue(24);
    await t.wait(5);
    t.log("full", h.effectiveMax, h.currentValue);
    p.addEffect("health_boost", 400, { amplifier: 0, showParticles: false });
    t.log("renewed at once", h.effectiveMax, h.currentValue);
    await t.wait(1);
    t.log("renewed a tick later", h.effectiveMax, h.currentValue, p.getEffect("health_boost").duration);
    p.removeEffect("health_boost");
    await t.wait(2);
    t.log("removed", h.effectiveMax, h.currentValue);
});

test("look: water", async (t) => {
    t.fill(-7, 0, -15, 7, 12, 15, "minecraft:stone");
    t.fill(-6, 1, -14, 6, 12, 14, "minecraft:water");
    const p = t.player(0, 9, -12);
    const u = p.getComponent("minecraft:underwater_movement");
    t.log("underwater", u?.currentValue, u?.defaultValue, u?.effectiveMin, u?.effectiveMax);
    await t.wait(3);
    const fall = async (what, push) => {
        p.teleport(t.at(0.5, 10, -12));
        await t.wait(3);
        const ys = [];
        for (let i = 0; i < 30; i++) {
            if (push && !p.isOnGround) p.applyImpulse({ x: 0, y: push, z: 0 });
            await t.wait(1);
            if (i % 5 === 4) ys.push([+t.relative(p.location).y.toFixed(2), +p.getVelocity().y.toFixed(3)]);
        }
        t.log("sinking", what, ys, "in water", p.isInWater, "ground", p.isOnGround);
    };
    await fall("plain", 0);
    await fall("-0.02", -0.02);
    await fall("-0.045", -0.045);
    for (const value of [u.defaultValue, 0.04, 0.06, 0.1]) {
        u.setCurrentValue(value);
        p.teleport(t.at(0.5, 1, -12));
        await t.wait(20);
        p.move(0, 1, 1);
        await t.wait(15);
        const from = p.location;
        await t.wait(10);
        t.log("walking under water", value, flat(p.location, from), "y", t.relative(p.location).y, "value", u.currentValue, "swims", p.isSwimming);
        p.isSprinting = true;
        p.swim();
        await t.wait(10);
        const at = p.location;
        await t.wait(10);
        t.log("swimming", value, flat(p.location, at), "swims", p.isSwimming, "value", u.currentValue, "sprints", p.isSprinting);
        p.stopSwimming();
        p.stopMoving();
        p.isSprinting = false;
        await t.wait(5);
    }
    u.resetToDefaultValue();
}, { ticks: 900 });

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things) {
    t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const container = t.block(x, 0, 0).getComponent("minecraft:inventory").container;
    things.forEach((thing, i) => thing && container.setItem(i, typeof thing === "string" ? new ItemStack(thing) : thing));
    await t.wait(2);
    t.set(x, 1, 0, "minecraft:redstone_block");
    await t.wait(12);
    t.set(x, 1, 0, "minecraft:air");
    const found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, -1), maxDistance: 2.5 });
    const items = found.map((e) => e.getComponent("minecraft:item").itemStack);
    for (const e of found) e.remove();
    return items;
}

test("look: recipes", async (t) => {
    const names = (items) => items.map((i) => `${i.typeId} x${i.amount}`).join(", ");
    let x = -18;
    for (const [what, things] of Object.entries({
        "goldfish from cod": ["minecraft:cod", "minecraft:gold_nugget"],
        "goldfish from cooked salmon": ["minecraft:cooked_salmon", "minecraft:gold_nugget"],
        "speed iron": ["minecraft:breeze_rod", "minecraft:bone", "minecraft:iron_ingot"],
        "fireproof": [null, "minecraft:magma_cream", null, "minecraft:blaze_rod", "minecraft:netherite_ingot", "minecraft:blaze_rod", null, "minecraft:magma_cream"],
        "one healing potion": [Potions.resolve("minecraft:healing", "Consume"), "minecraft:paper"],
        "one strong splash potion": [Potions.resolve("minecraft:strong_healing", "ThrownSplash"), "minecraft:paper"],
        "water bottle": [Potions.resolve("minecraft:water", "Consume"), "minecraft:paper"],
    })) {
        try { t.log(what, "->", names(await craft(t, x, things))); } catch (error) { t.log(what, String(error)); }
        x += 4;
    }
    t.log(Potions.getAllDeliveryTypes().map((d) => d.id), Potions.getAllEffectTypes().map((d) => d.id).filter((id) => /eal|egen/.test(id)));
}, { ticks: 400 });

test("look: armor of the game and ours against the same blows", async (t) => {
    const sets = { iron: [["Chest", "iron_chestplate"], ["Legs", "iron_leggings"], ["Head", "iron_helmet"], ["Feet", "iron_boots"]], diamond: [["Chest", "diamond_chestplate"], ["Legs", "diamond_leggings"], ["Head", "diamond_helmet"], ["Feet", "diamond_boots"]],
        netherite: [["Chest", "netherite_chestplate"], ["Legs", "netherite_leggings"], ["Head", "netherite_helmet"], ["Feet", "netherite_boots"]] };
    let x = -16;
    for (const [material, pieces] of Object.entries(sets)) {
        for (const prefix of ["minecraft:", `${Q}fireproof_`]) {
            const other = t.spawn("minecraft:iron_golem", x, 0, 8);
            await t.wait(2);
            const player = t.player(x, 0, 4);
            await t.wait(3);
            for (const [slot, piece] of pieces) t.wear(player, slot, prefix + piece);
            await t.wait(2);
            const lost = [];
            for (const amount of [4, 10, 19]) {
                player.getComponent("minecraft:health").resetToMaxValue();
                player.applyDamage(amount, { cause: EntityDamageCause.entityAttack, damagingEntity: other });
                lost.push(20 - t.health(player));
                const v = player.getVelocity();
                lost.push(Math.hypot(v.x, v.z));
                await t.wait(15);
            }
            const chest = player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Chest);
            t.log(material, prefix, "lost and pushed", lost, "wear", chest.getComponent("minecraft:durability").damage, chest.getComponent("minecraft:durability").maxDurability, "tags", chest.getTags());
            other.remove();
            x += 6;
        }
    }
}, { ticks: 800 });

test("look: items in lava", async (t) => {
    t.fill(-2, -2, -2, 2, -1, 2, "minecraft:lava");
    await t.wait(5);
    const items = ["minecraft:netherite_helmet", `${Q}swift_netherite_helmet`, `${Q}swift_iron_helmet`, `${Q}fireproof_netherite_ingot`].map((type) => ({ type, item: t.dimension.spawnItem(new ItemStack(type), t.at(0.5, 0.5, 0.5)) }));
    await t.wait(100);
    for (const { type, item } of items) t.log(type, item.isValid, item.isValid && t.relative(item.location));
}, { ticks: 300 });

test("look: piglins and gold", async (t) => {
    const p = t.player(0, 0, 0);
    t.wear(p, "Feet", `${Q}swift_golden_boots`);
    const piglin = t.spawn("minecraft:piglin", 3, 0, 3);
    for (let i = 0; i < 6; i++) { await t.wait(20); t.log("gold boots with an alloy: target", piglin.target?.typeId, "health", t.health(p)); }
    t.wear(p, "Feet", undefined);
    for (let i = 0; i < 6; i++) { await t.wait(20); t.log("without: target", piglin.target?.typeId, "health", t.health(p)); }
}, { dimension: "nether", ticks: 500 });

test("look: what can be told about trimmed armor", async (t) => {
    const table = world.getLootTableManager().getLootTable("equipment/trial_chamber_diamond") ?? world.getLootTableManager().getLootTable("loot_tables/equipment/trial_chamber_diamond.json");
    t.log("table", table !== undefined);
    const p = t.player(0, 0, 0);
    await t.wait(2);
    const container = p.getComponent("minecraft:inventory").container;
    for (let i = 0; i < 12 && table; i++) for (const stack of world.getLootTableManager().generateLootFromTable(table) ?? []) {
        if (!/helmet/.test(stack.typeId)) continue;
        const copy = new ItemStack(stack.typeId);
        const e = stack.getComponent("minecraft:enchantable").getEnchantments();
        if (e.length) copy.getComponent("minecraft:enchantable").addEnchantments(e);
        container.clearAll();
        container.setItem(0, stack);
        t.log(stack.typeId, "stackable", stack.isStackableWith(copy), "contains copy", container.contains(copy), "contains itself", container.contains(stack), "copy of itself", container.contains(stack.clone()), "components", stack.getComponents().map((c) => c.typeId));
        container.setItem(0, copy);
        t.log("plain one contains copy", container.contains(copy.clone()), "contains trimmed", container.contains(stack));
        return;
    }
});

test("look: crafting liquid aether", async (t) => {
    const potion = (kind, bottle) => Potions.resolve(`minecraft:${kind}`, bottle);
    const rods = ["minecraft:totem_of_undying", "minecraft:breeze_rod", "minecraft:blaze_rod", `${Q}wave_rod`, `${Q}graze_rod`];
    let x = -18;
    for (const [what, things] of Object.entries({
        "four of regeneration, as in the book": [potion("regeneration", "Consume"), rods[1], potion("regeneration", "Consume"), rods[2], rods[0], rods[3], potion("regeneration", "Consume"), rods[4], potion("regeneration", "Consume")],
        "four kinds": [...rods, potion("healing", "Consume"), potion("strong_healing", "Consume"), potion("long_regeneration", "Consume"), potion("strong_regeneration", "Consume")],
        "two kinds of bottles": [...rods, potion("healing", "ThrownSplash"), potion("healing", "ThrownLingering"), potion("healing", "ThrownLingering"), potion("healing", "ThrownLingering")],
        "one of poison": [...rods, potion("healing", "Consume"), potion("healing", "Consume"), potion("healing", "Consume"), potion("poison", "Consume")],
    })) {
        t.log(what, "->", (await craft(t, x, things)).map((i) => `${i.typeId} x${i.amount}`));
        x += 4;
    }
}, { ticks: 300 });

test("armor with an alloy melts down to nuggets", async (t) => {
    const ways = [["swift_iron_helmet", "iron_nugget"], ["aether_golden_boots", "gold_nugget"], ["sea_copper_leggings", "copper_nugget"]];
    const ovens = [];
    for (const [i, [armor]] of ways.entries()) {
        t.set(i * 3, 0, 0, "minecraft:furnace");
        await t.wait(2);
        const container = t.block(i * 3, 0, 0).getComponent("minecraft:inventory").container;
        container.setItem(0, new ItemStack(Q + armor));
        container.setItem(1, new ItemStack("minecraft:coal"));
        ovens.push(container);
    }
    await t.wait(230);
    for (const [i, [armor, nugget]] of ways.entries()) t.equal(ovens[i].getItem(2)?.typeId, `minecraft:${nugget}`, armor);
}, { ticks: 400 });

test("putting an alloy on armor", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const chest = new ItemStack("minecraft:iron_chestplate");
    chest.getComponent("minecraft:enchantable").addEnchantments([{ type: new EnchantmentType("protection"), level: 3 }, { type: new EnchantmentType("unbreaking"), level: 2 }]);
    chest.getComponent("minecraft:durability").damage = 17;
    chest.nameTag = "Old friend";
    t.wear(p, "Chest", chest);
    t.wear(p, "Head", "minecraft:iron_helmet");
    p.setItem(new ItemStack(`${Q}speed_iron_ingot`, 3), 0, true);
    await t.wait(5);
    t.ok(p.useItemInSlot(0), "can be used");
    await t.wait(5);
    const now = p.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Chest);
    t.equal(now.typeId, `${Q}swift_iron_chestplate`, "the chestplate");
    t.equal(now.nameTag, "Old friend", "its name");
    t.equal(now.getComponent("minecraft:durability").damage, 17, "its damage");
    t.equal(now.getComponent("minecraft:enchantable").getEnchantment("protection")?.level, 3, "its Protection");
    t.equal(now.getComponent("minecraft:enchantable").getEnchantment("unbreaking")?.level, 2, "its Unbreaking");
    t.equal(t.held(p).amount, 2, "alloys left");
    t.near(speedOf(p), 0.11, 0.0005, "speed");
});
