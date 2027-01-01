import { EnchantmentType, EntityDamageCause, EquipmentSlot, ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const speedOf = (p) => p.getComponent("minecraft:movement").currentValue;
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);
const SLOT = { helmet: "Head", chestplate: "Chest", leggings: "Legs", boots: "Feet" };
const PIECES = ["helmet", "chestplate", "leggings", "boots"];
const wornBy = (p, piece) => p.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[SLOT[piece]]);
/** Puts armor on, such as dress(t, p, "swift_iron_helmet"). @param {any} t @param {any} p @param {...string} names */
function dress(t, p, ...names) {
    for (const piece of PIECES) t.wear(p, SLOT[piece], undefined);
    for (const name of names) t.wear(p, SLOT[PIECES.find((piece) => name.endsWith(piece))], name.includes(":") ? name : Q + name);
}

/** Puts things into a crafter and lets it work. Each thing is an id, or an id with a data value. */
async function craft(t, x, things, z = 0) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, z);
    let wrong = 0;
    things.forEach((thing, i) => {
        if (!thing) return;
        const [type, data] = Array.isArray(thing) ? thing : [thing, 0];
        try { wrong += t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${type} 1 ${data}`).successCount === 1 ? 0 : 1; } catch (error) { t.log("replaceitem", String(error)); }
    });
    if (wrong) t.log("could not put in", wrong);
    await t.wait(2);
    t.set(x, 1, z, "minecraft:redstone_block");
    await t.wait(12);
    t.set(x, 1, z, "minecraft:air");
    const found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    const items = found.map((e) => e.getComponent("minecraft:item").itemStack);
    for (const e of found) e.remove();
    return items;
}

test("everything can be crafted", async (t) => {
    const DATA = { healing: 21, strong_healing: 22, regeneration: 28, long_regeneration: 29, strong_regeneration: 30, poison: 25 };
    const potion = (kind, bottle = "potion") => [`minecraft:${bottle}`, DATA[kind]];
    const rods = ["minecraft:totem_of_undying", "minecraft:breeze_rod", "minecraft:blaze_rod", `${Q}wave_rod`, `${Q}graze_rod`];
    const metals = ["minecraft:copper_ingot", "minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:diamond", "minecraft:netherite_ingot"];
    const around = (top, sides, middle) => [null, top, null, sides, middle, sides, null, top];
    const all = [
        ...["cod", "cooked_cod", "salmon", "cooked_salmon", "tropical_fish", "pufferfish"].map((fish) => [[`minecraft:${fish}`, "minecraft:gold_nugget"], "goldfish"]),
        ...metals.map((metal) => [["minecraft:breeze_rod", "minecraft:bone", metal], `speed_${metal.slice(10)}`]),
        ...metals.map((metal) => [[`${Q}liquid_aether`, metal], `aether_${metal.slice(10)}`]),
        [around("minecraft:magma_cream", "minecraft:blaze_rod", "minecraft:netherite_ingot"), "fireproof_netherite_ingot"],
        [around("minecraft:obsidian", "minecraft:emerald", "minecraft:golden_apple"), "leaping_emerald"],
        [["minecraft:sponge", "minecraft:heart_of_the_sea", `${Q}wave_rod`, "minecraft:trident", "minecraft:glow_ink_sac"], "sea_stone"],
        [[potion("regeneration"), rods[1], potion("regeneration"), rods[2], rods[0], rods[3], potion("regeneration"), rods[4], potion("regeneration")], "liquid_aether"],
        [[...rods, potion("healing"), potion("strong_healing"), potion("long_regeneration"), potion("strong_regeneration")], "liquid_aether"],
        [[...rods, potion("healing", "splash_potion"), potion("healing", "lingering_potion"), potion("healing", "lingering_potion"), potion("healing", "lingering_potion")], "liquid_aether"],
        [[...rods, potion("healing"), potion("healing"), potion("healing"), potion("poison")], undefined],
    ];
    const results = await Promise.all(all.map(([things], i) => craft(t, (i % 9) * 4 - 16, things, Math.floor(i / 9) * 6 - 12)));
    all.forEach(([things, result], i) => t.equal(results[i].map((one) => `${one.typeId} x${one.amount}`).join(), result ? `${Q}${result} x1` : "", String(things)));
}, { ticks: 300 });

test("alloys protect like the armor of the game", async (t) => {
    let x = -18;
    /** What blows do to somebody in armor. */
    const blows = async (names, protection) => {
        const player = t.player(x, 0, 0);
        const golem = t.spawn("minecraft:iron_golem", x, 0, 6);
        x += 4;
        await t.wait(4);
        for (const name of names) {
            const stack = new ItemStack(name);
            if (protection) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("protection"), level: protection });
            t.wear(player, SLOT[PIECES.find((piece) => name.endsWith(piece))], stack);
        }
        await t.wait(6);
        const result = { lost: [], ways: [] };
        for (const amount of [4, 10, 19]) {
            player.getComponent("minecraft:health").resetToMaxValue();
            player.teleport(t.at(x + 0.5, 0, 0.5));
            await t.wait(2);
            const before = player.location;
            player.applyDamage(amount, { cause: EntityDamageCause.entityAttack, damagingEntity: golem });
            result.lost.push(+(20 - t.health(player)).toFixed(2));
            await t.wait(1);
            const v = player.getVelocity();
            await t.wait(14);
            result.ways.push([+Math.hypot(v.x, v.z).toFixed(3), +v.y.toFixed(3), +flat(player.location, before).toFixed(2)]);
        }
        golem.remove();
        return result;
    };
    const wrong = [];
    await Promise.all([["copper", 4], ["iron", 4], ["golden", 4], ["diamond", 4], ["diamond", 2], ["diamond", 4, 4], ["netherite", 4], ["netherite", 2], ["netherite", 4, 2]].map(async ([material, pieces, protection]) => {
        const names = PIECES.slice(0, Number(pieces)).map((piece) => `${material}_${piece}`);
        const game = await blows(names.map((name) => `minecraft:${name}`), protection);
        const ours = await blows(names.map((name) => `${Q}fireproof_${name}`), protection);
        t.log(material, pieces, protection ?? 0, "lost", game.lost, ours.lost, "pushed", game.ways, ours.ways);
        game.lost.forEach((lost, i) => { if (Math.abs(lost - ours.lost[i]) > 0.1) wrong.push([material, pieces, protection, lost, ours.lost[i]]); });
        game.ways.forEach((way, i) => { if (Math.abs(way[2] - ours.ways[i][2]) > 0.25) wrong.push([material, pieces, "pushed", way, ours.ways[i]]); });
    }));
    t.equal(JSON.stringify(wrong), "[]", "different from the armor of the game");
}, { ticks: 600 });

test("look: trims", async (t) => {
    const loot = world.getLootTableManager();
    for (const path of ["trims/iron_chestplate", "loot_tables/trims/iron_chestplate", "trims/iron_chestplate.json", "loot_tables/trims/iron_chestplate.json"]) try { t.log(path, loot.getLootTable(path)?.pools.length); } catch (error) { t.log(path, String(error)); }
    const every = (name) => { const table = loot.getLootTable(`trims/${name}`) ?? loot.getLootTable(`loot_tables/trims/${name}.json`); return (table && loot.generateLootFromTable(table)) ?? []; };
    let start = Date.now();
    const plain = every("iron_chestplate");
    t.log("made", plain.length, "in ms", Date.now() - start, plain[0]?.typeId);
    for (const name of ["try_trims", "mystructure:try_trims"]) try { world.structureManager.place(name, t.dimension, t.at(0, 0, 3)); } catch (error) { t.log(name, String(error)); }
    await t.wait(3);
    const chest = t.block(0, 0, 3).getComponent("minecraft:inventory")?.container;
    const bundle = new ItemStack("minecraft:bundle");
    const box = bundle.getComponent("minecraft:inventory").container;
    const found = (bare, list) => { box.setItem(0, bare); return list.map((one, i) => (box.contains(one) ? i : -1)).filter((i) => i >= 0); };
    for (let i = 0; i < 7; i++) {
        const stack = chest?.getItem(i);
        if (!stack) { t.log("nothing in slot", i); continue; }
        const bare = stack.clone();
        bare.getComponent("minecraft:enchantable")?.removeAllEnchantments();
        bare.nameTag = undefined;
        bare.setLore();
        bare.getComponent("minecraft:durability").damage = 0;
        start = Date.now();
        t.log("slot", i, stack.nameTag, "damage", stack.getComponent("minecraft:durability").damage, "equal to", found(bare, plain), "like a new one", found(bare, [new ItemStack(stack.typeId)]), "ms", Date.now() - start, "as it is", found(stack, plain));
    }
    const ours = every("swift_iron_chestplate");
    t.log("ours", ours.length, ours[0]?.typeId, "the 14th is the 14th", found(ours[14], every("swift_iron_chestplate")));
    // and now with an alloy
    const p = t.player(0, 0, 0);
    await t.wait(5);
    t.wear(p, "Chest", chest?.getItem(4));
    p.setItem(new ItemStack(`${Q}speed_iron_ingot`, 3), 0, true);
    await t.wait(5);
    t.log("used", p.useItemInSlot(0));
    await t.wait(5);
    const now = wornBy(p, "chestplate");
    t.log("now", now.typeId, now.nameTag, now.getComponent("minecraft:durability").damage, now.getComponent("minecraft:enchantable").getEnchantments().map((e) => e.type.id));
    now.getComponent("minecraft:enchantable").removeAllEnchantments();
    now.nameTag = undefined;
    now.getComponent("minecraft:durability").damage = 0;
    t.log("its trim", found(now, ours), bundle.typeId);
}, { ticks: 300, alone: true });

test("the sea", async (t) => {
    t.fill(-7, 0, -15, 7, 12, 15, "minecraft:stone");
    t.fill(-6, 1, -14, 6, 12, 14, "minecraft:water");
    const one = async (names, x, goldfish) => {
        const p = t.player(x, 9, -12);
        await t.wait(4);
        dress(t, p, ...names);
        if (goldfish) { p.setItem(new ItemStack(`${Q}goldfish`), 0, true); p.useItemInSlot(0); }
        await t.wait(40);
        const result = { sinks: 0, walks: 0, swims: 0, swimming: false, air: false, value: 0 };
        p.teleport(t.at(x + 0.5, 10, -12));
        await t.wait(10);
        const top = p.location.y;
        await t.wait(10);
        result.sinks = +((top - p.location.y) / 10).toFixed(4);
        p.teleport(t.at(x + 0.5, 1, -12));
        await t.wait(20);
        p.move(0, 1);
        await t.wait(15);
        let from = p.location;
        await t.wait(20);
        result.walks = +(flat(p.location, from) / 20).toFixed(4);
        p.stopMoving?.();
        p.teleport(t.at(x + 0.5, 5, -12));
        p.lookAtLocation(t.at(x + 0.5, 6.6, 40));
        await t.wait(5);
        p.isSprinting = true;
        p.swim();
        p.move(0, 1);
        await t.wait(15);
        from = p.location;
        await t.wait(20);
        result.swims = +(flat(p.location, from) / 20).toFixed(4);
        result.swimming = p.isSwimming;
        result.air = p.getEffect("water_breathing") !== undefined;
        result.value = p.getComponent("minecraft:underwater_movement").currentValue;
        return { ...result, p };
    };
    const [plain, sea, fast] = await Promise.all([one([], -4), one(["sea_diamond_chestplate"], 0), one(["sea_diamond_helmet", "sea_iron_boots"], 4, true)]);
    const { p } = sea;
    for (const [name, { p: _, ...numbers }] of Object.entries({ plain, sea, goldfish: fast })) t.log(name, numbers);
    t.near(sea.sinks, plain.sinks * 4, 0.012, "sinks four times as fast");
    t.near(sea.walks, 0.2155, 0.012, "walks as fast as on land");
    t.near(sea.swims, 0.28, 0.02, "swims as fast as running");
    t.near(fast.walks, 0.2155 * 1.5, 0.02, "a goldfish makes it half as fast again");
    t.ok(sea.air && !plain.air, "water breathing");
    dress(t, p);
    await t.wait(6);
    t.near(p.getComponent("minecraft:underwater_movement").currentValue, 0.02, 0.0001, "normal again without the armor");
    t.equal(p.getEffect("water_breathing"), undefined, "no water breathing any more");
}, { ticks: 500 });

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
