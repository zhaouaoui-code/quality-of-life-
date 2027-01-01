import { EnchantmentType, EntityDamageCause, EquipmentSlot, ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const speedOf = (p) => p.getComponent("minecraft:movement").currentValue;
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

/** Puts things into a crafter and lets it work. Each thing is an id, or an id with a data value. */
async function craft(t, x, things) {
    t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, 0);
    let wrong = 0;
    things.forEach((thing, i) => {
        if (!thing) return;
        const [type, data] = Array.isArray(thing) ? thing : [thing, 0];
        try { wrong += t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${type} 1 ${data}`).successCount === 1 ? 0 : 1; } catch (error) { t.log("replaceitem", String(error)); }
    });
    if (wrong) t.log("could not put in", wrong);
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
        "one healing potion": [["minecraft:potion", 21], "minecraft:paper"],
        "one strong splash potion": [["minecraft:splash_potion", 22], "minecraft:paper"],
        "water bottle": [["minecraft:potion", 0], "minecraft:paper"],
    })) {
        try { t.log(what, "->", names(await craft(t, x, things))); } catch (error) { t.log(what, String(error)); }
        x += 4;
    }
}, { ticks: 400 });

test("look: hurt events and being pushed in armor", async (t) => {
    const pieces = [["Chest", "chestplate"], ["Legs", "leggings"], ["Head", "helmet"], ["Feet", "boots"]];
    const seen = [];
    const listener = world.beforeEvents.entityHurt.subscribe((e) => seen.push([e.hurtEntity.nameTag || e.hurtEntity.typeId, e.damage, e.damageSource.cause]));
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(listener));
    let x = -18;
    for (const [what, material, amount] of /** @type {[string, string, number][]} */ ([["nothing", "", 0], ["iron", "iron", 4], ["diamond", "diamond", 4], ["netherite 1", "netherite", 1], ["netherite 2", "netherite", 2], ["netherite 3", "netherite", 3], ["netherite 4", "netherite", 4]])) {
        const player = t.player(x, 0, 0);
        const golem = t.spawn("minecraft:iron_golem", x, 0, 6);
        await t.wait(4);
        pieces.slice(0, amount).forEach(([slot, piece]) => t.wear(player, slot, `minecraft:${material}_${piece}`));
        await t.wait(3);
        const ways = [];
        for (let n = 0; n < 4; n++) {
            player.getComponent("minecraft:health").resetToMaxValue();
            player.teleport(t.at(x + 0.5, 0, 0.5));
            await t.wait(2);
            const before = player.location;
            player.applyDamage(10, { cause: EntityDamageCause.entityAttack, damagingEntity: golem });
            const v = player.getVelocity();
            await t.wait(1);
            const w = player.getVelocity();
            await t.wait(14);
            ways.push([+Math.hypot(v.x, v.z).toFixed(4), +v.y.toFixed(3), +Math.hypot(w.x, w.z).toFixed(4), +flat(player.location, before).toFixed(3)]);
        }
        t.log(what, "speed at once, up, a tick later, way", ways, "events", seen.splice(0).slice(0, 2));
        golem.remove();
        x += 6;
    }
    const player = t.player(x, 0, 0);
    await t.wait(4);
    pieces.forEach(([slot, piece]) => t.wear(player, slot, `minecraft:iron_${piece}`));
    for (const cause of ["fall", "magic", "fire", "fireTick", "lava", "contact", "blockExplosion", "entityExplosion", "projectile", "drowning", "fallingBlock", "lightning", "freezing", "thorns", "override", "none", "wither", "sonicBoom", "maceSmash", "stalactite", "anvil", "flyIntoWall", "starve", "void", "selfDestruct", "magma", "campfire"]) {
        player.getComponent("minecraft:health").resetToMaxValue();
        try { player.applyDamage(5, { cause: /** @type {EntityDamageCause} */ (cause) }); } catch (error) { t.log(cause, String(error)); continue; }
        t.log(cause, "does", +(20 - t.health(player)).toFixed(3), "of 5; event", seen.splice(0));
        await t.wait(12);
    }
}, { ticks: 1500 });

test("look: crafting liquid aether", async (t) => {
    const DATA = { healing: 21, strong_healing: 22, regeneration: 28, long_regeneration: 29, strong_regeneration: 30, poison: 25 };
    const BOTTLE = { Consume: "potion", ThrownSplash: "splash_potion", ThrownLingering: "lingering_potion" };
    const potion = (kind, bottle) => [`minecraft:${BOTTLE[bottle]}`, DATA[kind]];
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
