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

/** The lines below the name of an item, without "alloy.quality_of_life.lore." */
const linesOf = (stack) => stack.getRawLore().map((line) => (line.translate ?? line.text ?? line.rawtext?.map((part) => part.translate ?? part.text).join("+")).replace("alloy.quality_of_life.lore.", "")).join();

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
    let found = [];
    for (let i = 0; i < 60 && found.length === 0; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    }
    t.set(x, 1, z, "minecraft:air");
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

test("liquid aether appears in the recipe book", async (t) => {
    for (const [item, known] of [["minecraft:iron_ingot", ""], ["minecraft:totem_of_undying", "liquid_aether"], ["minecraft:blaze_rod", "liquid_aether"], [`${Q}wave_rod`, "liquid_aether"]]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        // the recipes that only differ in the potions stay out of it
        const recipes = ["liquid_aether", "liquid_aether_mix_1", "liquid_aether_mix_200"];
        t.equal(recipes.filter((name) => t.dimension.runCommand(`recipe take "${p.name}" ${Q}${name}`).successCount > 0).join(), known, `what ${item} unlocks`);
        p.disconnect();
        await t.wait(4);
    }
});

test("alloys protect like the armor of the game", async (t) => {
    let x = -18;
    /** What blows do to somebody in armor. */
    const blows = async (names, protection, resistance) => {
        const player = t.player(x, 0, 0);
        // Golems push harder than others
        const attackers = ["minecraft:iron_golem", "minecraft:cow", "minecraft:iron_golem"].map((type) => t.spawn(type, x, 0, 6));
        x += 4;
        await t.wait(4);
        for (const name of names) {
            const stack = new ItemStack(name);
            if (protection) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("protection"), level: protection });
            t.wear(player, SLOT[PIECES.find((piece) => name.endsWith(piece))], stack);
        }
        if (resistance) player.addEffect("resistance", 1000);
        await t.wait(6);
        const result = { lost: [], ways: [] };
        for (const [i, amount] of [4, 10, 19].entries()) {
            player.getComponent("minecraft:health").resetToMaxValue();
            player.teleport(t.at(x + 0.5, 0, 0.5));
            await t.wait(2);
            const before = player.location;
            player.applyDamage(amount, { cause: EntityDamageCause.entityAttack, damagingEntity: attackers[i] });
            result.lost.push(+(20 - t.health(player)).toFixed(2));
            await t.wait(1);
            const v = player.getVelocity();
            await t.wait(14);
            result.ways.push([+Math.hypot(v.x, v.z).toFixed(3), +v.y.toFixed(3), +flat(player.location, before).toFixed(2)]);
        }
        for (const attacker of attackers) attacker.remove();
        return result;
    };
    const wrong = [];
    await Promise.all([["copper", 4], ["iron", 4], ["golden", 4], ["diamond", 4], ["diamond", 2], ["diamond", 4, 4], ["netherite", 4], ["netherite", 2], ["netherite", 4, 2], ["diamond", 4, 0, 1]].map(async ([material, pieces, protection, resistance]) => {
        const names = PIECES.slice(0, Number(pieces)).map((piece) => `${material}_${piece}`);
        const game = await blows(names.map((name) => `minecraft:${name}`), protection, resistance);
        const ours = await blows(names.map((name) => `${Q}fireproof_${name}`), protection, resistance);
        t.log(material, pieces, protection ?? 0, resistance ?? 0, "lost", game.lost, ours.lost, "pushed", game.ways, ours.ways);
        game.lost.forEach((lost, i) => { if (Math.abs(lost - ours.lost[i]) > 0.03) wrong.push([material, pieces, protection, lost, ours.lost[i]]); });
        game.ways.forEach((way, i) => { if (Math.abs(way[2] - ours.ways[i][2]) > 0.1) wrong.push([material, pieces, "pushed", way, ours.ways[i]]); });
    }));
    t.equal(JSON.stringify(wrong), "[]", "different from the armor of the game");
}, { ticks: 600 });

test("what the game tells about hits", async (t) => {
    const told = [], after = [], ids = new Set();
    const hook = world.beforeEvents.entityHurt.subscribe((event) => void (ids.has(event.hurtEntity.id) && told.push([event.damageSource.cause, +event.damage.toFixed(2), +t.health(event.hurtEntity).toFixed(2)].join(" "))));
    const late = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => void (ids.has(hurtEntity.id) && after.push(`${damageSource.cause} ${damage.toFixed(2)}`)));
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(hook), () => world.afterEvents.entityHurt.unsubscribe(late));
    const show = async (name, entity, hits) => {
        ids.clear();
        ids.add(entity.id);
        for (const [damage, pause, cause = "entityAttack"] of hits) {
            told.length = after.length = 0;
            const before = t.health(entity);
            entity.applyDamage(damage, { cause: EntityDamageCause[cause] });
            const lost = entity.isValid ? before - t.health(entity) : "all";
            await t.wait(pause);
            t.log(name, damage, cause, "pause", pause, "told", told.join(), "lost", lost, "after", after.join());
        }
    };
    const players = [0, 2, 4, 6].map((x) => t.player(x, 0, 0));
    await t.wait(10);
    await show("a long row", players[0], [[1, 6], [2, 6], [3, 6], [4, 6], [5, 12]]);
    await show("override in between", players[1], [[6, 2], [3, 2, "override"], [7, 2], [1, 2, "override"]]);
    await show("more than all", players[2], [[30, 2]]);
    await show("more than all, a moment later", players[3], [[5, 2], [60, 2]]);
    await show("an override at the end of the time", t.player(8, 0, 0), [[5, 8], [1, 4, "override"], [5, 2]]);
    await show("a cow", t.spawn("minecraft:cow", 0, 0, 6), [[4, 2], [50, 2]]);
}, { ticks: 600 });

test("a stronger hit right after a weaker one", async (t) => {
    let x = -36;
    /** What somebody loses who is hit twice, the second time while they are still red. */
    const twice = async (names, first, second, pause) => {
        const player = t.player(x, 0, x % 8 ? 4 : -4), lost = [], told = [];
        x += 2;
        const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => void (hurtEntity.id === player.id && told.push(+damage.toFixed(2))));
        t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
        await t.wait(4);
        dress(t, player, ...names);
        await t.wait(6);
        // Whoever is hungry doesn't heal meanwhile
        player.getComponent("minecraft:player.hunger").setCurrentValue(10);
        for (const [amount, wait] of [[first, pause], [second, 3]]) {
            const before = t.health(player);
            player.applyDamage(amount, { cause: EntityDamageCause.entityAttack });
            await t.wait(wait);
            lost.push(+(before - t.health(player)).toFixed(2));
        }
        return { lost, told };
    };
    const all = (material) => PIECES.map((piece) => `${material}_${piece}`), wrong = [];
    await Promise.all([["diamond", 6, 7, 2], ["diamond", 6, 14, 4], ["netherite", 6, 7, 2], ["netherite", 10, 11, 5], ["netherite", 10, 19, 2], ["netherite", 10, 8, 2], ["diamond", 10, 10, 2], ["iron", 6, 9, 2], ["diamond", 30, 31, 2], ["netherite", 36, 20, 2], ["diamond", 4, 30, 2], ["netherite", 6, 7, 1], ["netherite", 6, 7, 8]].map(async ([material, first, second, pause]) => {
        const game = await twice(all(`minecraft:${material}`), first, second, pause), ours = await twice(all(`fireproof_${material}`), first, second, pause), heavenly = await twice(all(`aether_${material}`), first, second, pause);
        t.log(material, first, "then", second, "after", pause, "game", game, "fireproof", ours, "aether", heavenly);
        game.lost.forEach((lost, i) => { if (Math.abs(lost - ours.lost[i]) > 0.05 || Math.abs(lost * 0.96 - heavenly.lost[i]) > 0.05) wrong.push(`${material} ${first} ${second}: ${lost}, ${ours.lost[i]} and ${heavenly.lost[i]}`); });
    }));
    t.equal(wrong.join("; "), "", "different from the armor of the game");
}, { ticks: 600 });

test("many hits right after each other", async (t) => {
    const all = (material) => PIECES.map((piece) => `${material}_${piece}`), told = new Map();
    const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => void told.get(hurtEntity.id)?.push(damage));
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
    const wrong = [], row = async (names, x, hits) => {
        const player = t.player(x, 0, 0);
        await t.wait(4);
        dress(t, player, ...names);
        await t.wait(6);
        told.set(player.id, []);
        for (const amount of hits) {
            player.applyDamage(amount, { cause: EntityDamageCause.entityAttack });
            await t.wait(4);
        }
        return told.get(player.id);
    };
    // Each one is compared with all of those before, also when it takes longer altogether than somebody is red
    for (const [i, hits] of [[5, 6, 7, 8, 9, 10], [5, 14, 15, 16, 30], [9, 5, 10, 4, 11]].entries()) {
        const [game, ours] = await Promise.all([row(all("minecraft:diamond"), i * 6 - 6, hits), row(all("fireproof_diamond"), i * 6 - 4, hits)]), [theirs, sum] = [game, ours].map((list) => list.reduce((a, b) => a + b, 0));
        const short = (list) => list.map((lost) => lost.toFixed(2)).join(" ");
        t.log(hits, "game", short(game), "fireproof", short(ours));
        if (Math.abs(theirs - sum) > 0.1 || game.length !== ours.length) wrong.push(`${hits}: ${short([theirs, sum])}`);
    }
    t.equal(wrong.join("; "), "", "different from the armor of the game");
}, { ticks: 600 });

test("the Spore Chestplate together with alloys", async (t) => {
    const wrong = [];
    for (const [i, [material, points, toughness]] of [["diamond", 19, 7], ["netherite", 19, 10], ["iron", 16, 1]].entries()) {
        const player = t.player(i * 6 - 6, 0, 0);
        await t.wait(4);
        dress(t, player, "spore_chestplate", `fireproof_${material}_helmet`, `fireproof_${material}_leggings`, `fireproof_${material}_boots`);
        await t.wait(6);
        for (const amount of [4, 10, 19]) {
            player.getComponent("minecraft:health").resetToMaxValue();
            player.applyDamage(amount, { cause: EntityDamageCause.entityAttack });
            const lost = 20 - t.health(player);
            // the formula of the game
            const expected = amount * (1 - Math.min(20, Math.max(points / 5, points - amount / (2 + toughness / 4))) / 25);
            if (Math.abs(lost - expected) > 0.05) wrong.push(`${material} ${amount}: ${lost.toFixed(2)} instead of ${expected.toFixed(2)}`);
            await t.wait(14);
        }
    }
    t.equal(wrong.join("; "), "", "what somebody loses");
});

const everyTrim = (name) => { const loot = world.getLootTableManager(); return loot.generateLootFromTable(loot.getLootTable(`quality_of_life/trims/${name}`)); };
/** What makes one item like another, apart from the trim. */
function copy(from, to) {
    const list = from.getComponent("minecraft:enchantable").getEnchantments();
    if (list.length) to.getComponent("minecraft:enchantable").addEnchantments(list);
    const { damage } = from.getComponent("minecraft:durability");
    if (damage) to.getComponent("minecraft:durability").damage = damage;
    if (from.nameTag) to.nameTag = from.nameTag;
    to.setLore(from.getRawLore());
    return to;
}
/** Which ones of a list are the same as an item. */
function same(stack, list) {
    const bundle = new ItemStack("minecraft:bundle");
    const box = bundle.getComponent("minecraft:inventory").container;
    box.setItem(0, stack);
    return list.map((one, i) => (box.contains(one) ? i : -1)).filter((i) => i >= 0 && bundle.amount === 1);
}

test("trims of armor from before", async (t) => {
    world.structureManager.place("mystructure:trimmed_armor", t.dimension, t.at(0, 0, 3));
    await t.wait(3);
    const chest = t.block(0, 0, 3).getComponent("minecraft:inventory").container;
    const p = t.player(0, 0, 0);
    await t.wait(5);
    // what is in the chest, and which trim it has afterwards. Something that was on an anvil can't be told apart, so nothing happens without sneaking
    for (const [i, [what, type, trim]] of /** @type {[string, string, number | undefined][]} */ ([["trim", "swift", 14], ["trim, from an anvil", "", undefined], ["from an anvil", "", undefined], ["trim, damage 20", "swift", 14], ["trim, damage, name, enchantment", "swift", 14], ["damage 3", "swift", undefined], ["trim, damage 0", "swift", 14]]).entries()) {
        t.wear(p, "Chest", chest.getItem(i));
        p.setItem(new ItemStack(`${Q}speed_iron_ingot`), 0, true);
        await t.wait(18);
        p.useItemInSlot(0);
        await t.wait(3);
        const now = wornBy(p, "chestplate");
        t.equal(now.typeId, type ? `${Q}${type}_iron_chestplate` : "minecraft:iron_chestplate", what);
        if (type) {
            const { damage } = now.getComponent("minecraft:durability");
            const like = (one) => { const other = copy(now, one); if (!damage) other.getComponent("minecraft:durability").damage = 1; return other; };
            if (!damage) now.getComponent("minecraft:durability").damage = 1;
            t.equal(same(now, everyTrim("swift_iron_chestplate").map(like)).join(), trim === undefined ? "" : String(trim), `trim of: ${what}`);
        }
    }
    p.isSneaking = true;
    t.wear(p, "Chest", chest.getItem(2));
    p.setItem(new ItemStack(`${Q}speed_iron_ingot`), 0, true);
    await t.wait(18);
    p.useItemInSlot(0);
    await t.wait(3);
    t.equal(wornBy(p, "chestplate").typeId, `${Q}swift_iron_chestplate`, "from an anvil, while sneaking");
}, { ticks: 400 });

test("a trim stays when an alloy is put on", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    for (const [name, alloyed, item, number] of /** @type {[string, string, string, number][]} */ ([["iron_chestplate", "swift_iron_chestplate", "speed_iron_ingot", 14], ["swift_iron_chestplate", "sea_iron_chestplate", "sea_stone", 14], ["turtle_helmet", "leaping_turtle_helmet", "leaping_emerald", 0], ["netherite_boots", "fireproof_netherite_boots", "fireproof_netherite_ingot", 77]])) {
        // the one with an alloy is what the first turned into
        if (!name.startsWith("swift")) {
            const before = everyTrim(name)[number];
            t.equal(same(before, everyTrim(name)).join(), String(number), `trims that are the same as number ${number}`);
            before.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("unbreaking"), level: 3 });
            before.getComponent("minecraft:durability").damage = 20;
            before.nameTag = "Bob";
            dress(t, p);
            t.wear(p, SLOT[PIECES.find((piece) => name.endsWith(piece))], before);
        }
        p.setItem(new ItemStack(Q + item), 0, true);
        p.isSneaking = name.startsWith("swift");
        await t.wait(20);
        t.ok(p.useItemInSlot(0), "can be used");
        await t.wait(4);
        const after = wornBy(p, PIECES.find((piece) => name.endsWith(piece)));
        t.equal(after.typeId, Q + alloyed, "what it is now");
        t.equal(same(after, everyTrim(alloyed).map((one) => copy(after, one))).join(), String(number), "its trim");
        t.equal(after.getRawLore().length, 2, "lines below its name");
        t.equal([after.nameTag, after.getComponent("minecraft:durability").damage, after.getComponent("minecraft:enchantable").getEnchantment("unbreaking")?.level].join(), "Bob,20,3", "the rest");
    }
}, { ticks: 300 });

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

test("how a goldfish ends", async (t) => {
    t.fill(-7, 0, -3, 7, 0, 3, "minecraft:stone");
    for (const x of [-4, 0, 4]) { t.fill(x - 1, 1, -1, x + 1, 4, 1, "minecraft:glass"); t.fill(x, 1, 0, x, 3, 0, "minecraft:water"); }
    const eats = async (x) => {
        const p = t.player(x, 1, 0);
        await t.wait(4);
        dress(t, p, "sea_iron_chestplate");
        p.setItem(new ItemStack(`${Q}goldfish`), 0, true);
        p.useItemInSlot(0);
        await t.wait(50);
        return p;
    };
    const speed = (p) => +(p.getComponent("minecraft:underwater_movement").currentValue / 0.044).toFixed(3);
    const [waits, drinks, dies] = await Promise.all([-4, 0, 4].map(eats));
    t.equal([waits, drinks, dies].map(speed).join(), "1.5,1.5,1.5", "speed in water after eating");
    t.equal(t.carried(waits, `${Q}goldfish`), 0, "goldfish left");
    drinks.setItem(new ItemStack("minecraft:milk_bucket"), 0, true);
    drinks.useItemInSlot(0);
    t.dimension.runCommand("gamerule keepinventory true");
    dies.kill();
    await t.wait(50);
    t.equal(speed(drinks), 1, "after milk");
    dies.respawn();
    await t.wait(20);
    dies.teleport(t.at(4.5, 1, 0.5));
    await t.wait(20);
    t.log("who died wears", wornBy(dies, "chestplate")?.typeId, "speed", speed(dies), dies.isInWater);
    t.equal(speed(dies), 1, "after dying");
    t.dimension.runCommand("gamerule keepinventory false");
    await t.wait(1000);
    t.equal(speed(waits), 1.5, "nearly a minute later");
    await t.wait(160);
    t.equal(speed(waits), 1, "after a minute");
}, { ticks: 1500, alone: true });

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
    chest.setLore(["From far away"]);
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
    t.equal(linesOf(now), "swift,condition,From far away", "the lines below its name");
    t.equal(t.held(p).amount, 2, "alloys left");
    t.near(speedOf(p), 0.11, 0.0005, "speed");
    t.wear(p, "Head", undefined);
    p.setItem(new ItemStack(`${Q}sea_stone`), 0, true);
    p.isSneaking = true;
    await t.wait(18);
    p.useItemInSlot(0);
    await t.wait(3);
    t.equal(linesOf(wornBy(p, "chestplate")), "sea,condition,From far away", "the lines with another alloy");
    // armor that didn't get its alloy from a player
    const { container } = p.getComponent("minecraft:inventory");
    container.setItem(5, new ItemStack(`${Q}leaping_golden_boots`));
    await t.wait(5);
    t.equal(linesOf(container.getItem(5)), "leaping,condition", "the lines of armor that was given to somebody");
});

test("alloys go onto armor one after the other", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    dress(t, p, "minecraft:iron_chestplate", "minecraft:turtle_helmet", "minecraft:golden_boots", "minecraft:iron_leggings");
    const types = () => PIECES.map((piece) => wornBy(p, piece)?.typeId.split(":")[1]).join();
    const use = async (item, sneaks = false) => { p.isSneaking = sneaks; await t.wait(18); p.useItemInSlot(0); await t.wait(3); return `${types()} ${t.carried(p, Q + item)}`; };
    p.setItem(new ItemStack(`${Q}speed_iron_ingot`, 5), 0, true);
    t.equal(await use("speed_iron_ingot"), "turtle_helmet,swift_iron_chestplate,iron_leggings,golden_boots 4", "the chestplate first");
    t.equal(await use("speed_iron_ingot"), "turtle_helmet,swift_iron_chestplate,swift_iron_leggings,golden_boots 3", "then the leggings");
    t.equal(await use("speed_iron_ingot"), "swift_turtle_helmet,swift_iron_chestplate,swift_iron_leggings,golden_boots 2", "then the helmet, but not the golden boots");
    t.equal(await use("speed_iron_ingot"), "swift_turtle_helmet,swift_iron_chestplate,swift_iron_leggings,golden_boots 2", "then nothing");
    p.setItem(new ItemStack(`${Q}sea_stone`, 1), 0, true);
    t.equal(await use("sea_stone"), "swift_turtle_helmet,swift_iron_chestplate,swift_iron_leggings,sea_golden_boots 0", "one for any material");
    p.setItem(new ItemStack(`${Q}leaping_emerald`, 2), 0, true);
    t.equal(await use("leaping_emerald"), "swift_turtle_helmet,swift_iron_chestplate,swift_iron_leggings,sea_golden_boots 2", "no alloy is replaced by accident");
    t.equal(await use("leaping_emerald", true), "swift_turtle_helmet,leaping_iron_chestplate,swift_iron_leggings,sea_golden_boots 1", "but while sneaking");
}, { ticks: 300 });

test("swift armor, alone and together with others", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const speed = async (...names) => { dress(t, p, ...names); await t.wait(8); return +speedOf(p).toFixed(4); };
    t.equal(await speed("swift_golden_helmet"), 0.1, "one piece that is no chestplate");
    t.equal(await speed("swift_golden_helmet", "swift_diamond_boots"), 0.11, "two of them");
    t.equal(await speed("swift_netherite_chestplate"), 0.11, "a chestplate");
    p.addEffect("speed", 60);
    await t.wait(8);
    t.near(speedOf(p), 0.132, 0.0002, "together with Speed");
    await t.wait(60);
    t.near(speedOf(p), 0.11, 0.0002, "after Speed");
    p.isSprinting = true;
    await t.wait(8);
    t.near(speedOf(p), 0.143, 0.0002, "while running");
    dress(t, p);
    await t.wait(8);
    t.near(speedOf(p), 0.13, 0.0002, "running without the armor");
    p.isSprinting = false;
    await t.wait(8);
    t.near(speedOf(p), 0.1, 0.0002, "walking without the armor");
    dress(t, p, "swift_iron_chestplate", "fireproof_turtle_helmet", "fireproof_copper_boots", "leaping_iron_leggings");
    await t.wait(8);
    t.near(speedOf(p), 0.11, 0.0002, "speed with several alloys");
    t.equal(p.getEffects().map((e) => e.typeId).sort().join(), "minecraft:fire_resistance,minecraft:water_breathing", "effects with several alloys");
}, { ticks: 400 });

test("fireproof armor", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    dress(t, p, "fireproof_copper_chestplate");
    await t.wait(8);
    t.fill(-1, 0, -1, 1, 0, 1, "minecraft:lava");
    t.fill(-2, 0, -2, 2, 0, -2, "minecraft:stone");
    await t.wait(300);
    t.equal(t.health(p), 20, "health after a while in lava");
    t.fill(-1, 0, -1, 1, 0, 1, "minecraft:air");
    dress(t, p);
    await t.wait(8);
    t.equal(p.getEffect("fire_resistance"), undefined, "the effect without the armor");
    // a potion that was drunk before goes on
    p.addEffect("fire_resistance", 250);
    dress(t, p, "fireproof_copper_chestplate");
    await t.wait(40);
    t.ok(p.getEffect("fire_resistance").duration > 210, "it goes on with the armor");
    dress(t, p);
    await t.wait(8);
    const left = p.getEffect("fire_resistance")?.duration ?? 0;
    t.ok(left > 150 && left < 220, `the potion has ${left} ticks left`);
}, { ticks: 600 });

test("leaping armor", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const jump = async (...names) => {
        dress(t, p, ...names);
        await t.wait(10);
        p.jump();
        let highest = 0;
        for (let i = 0; i < 25; i++) { await t.wait(1); highest = Math.max(highest, t.relative(p.location).y); }
        return highest;
    };
    const [plain, leaping, after] = [await jump(), await jump("leaping_turtle_helmet", "leaping_golden_leggings"), await jump()];
    t.log("plain", plain, "leaping", leaping, "after", after);
    t.ok(leaping >= 2.05 && leaping < 2.6, `height of a jump: ${leaping}`);
    t.near(after, plain, 0.05, "height without the armor");
}, { ticks: 200 });

test("aether armor", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const health = p.getComponent("minecraft:health");
    dress(t, p, "aether_golden_chestplate");
    await t.wait(8);
    t.equal(health.effectiveMax, 24, "most health");
    health.setCurrentValue(24);
    await t.wait(300);
    t.equal(health.currentValue, 24, "health after the effect was renewed");
    p.applyDamage(10, { cause: EntityDamageCause.fall });
    t.near(health.currentValue, 24 - 9.6, 0.01, "health after a blow of ten");
    health.setCurrentValue(24);
    dress(t, p);
    await t.wait(8);
    t.equal(`${health.effectiveMax} ${health.currentValue}`, "20 20", "without the armor");
}, { ticks: 400 });

test("a turtle shell with an alloy still gives air", async (t) => {
    t.fill(-5, 0, -1, -3, 3, 1, "minecraft:glass");
    t.fill(-4, 0, 0, -4, 2, 0, "minecraft:water");
    const p = t.player(0, 0, 0);
    await t.wait(5);
    dress(t, p, "swift_turtle_helmet");
    await t.wait(8);
    t.near(p.getEffect("water_breathing")?.duration ?? 0, 190, 12, "air on land");
    p.teleport(t.at(-3.5, 0, 0.5));
    await t.wait(20);
    await t.wait(80);
    t.near(p.getEffect("water_breathing")?.duration ?? 0, 95, 12, "air after five seconds under water");
}, { ticks: 200 });

test("items of netherite don't burn", async (t) => {
    t.fill(-3, -1, -3, 3, -1, 3, "minecraft:lava");
    const names = ["minecraft:netherite_helmet", `${Q}swift_netherite_helmet`, `${Q}fireproof_netherite_ingot`, `${Q}speed_netherite_ingot`, `${Q}aether_netherite_ingot`, `${Q}swift_iron_helmet`, `${Q}speed_iron_ingot`];
    for (const name of names) t.dimension.spawnItem(new ItemStack(name), t.at(0.5, 1, 0.5));
    await t.wait(100);
    t.equal(names.filter((name) => t.dropped(name) === 1).join(), names.slice(0, 5).join(), "what is left in lava");
}, { ticks: 200 });

test("piglins leave those alone who wear gold with an alloy", async (t) => {
    const golden = t.player(-14, 0, 0);
    const iron = t.player(14, 0, 0);
    await t.wait(5);
    dress(t, golden, "swift_golden_boots");
    dress(t, iron, "swift_iron_boots");
    await t.wait(5);
    for (const x of [-14, 14]) { t.fill(x - 4, 0, -4, x + 4, 1, 4, "minecraft:glass"); t.fill(x - 3, 0, -3, x + 3, 1, 3, "minecraft:air"); }
    const [calm, angry] = [-12, 16].map((x) => t.spawn("minecraft:piglin", x, 0, 2));
    let attacked = 0;
    for (let i = 0; i < 30; i++) {
        await t.wait(10);
        t.equal(calm.target?.typeId, undefined, "whom the one at the gold attacks");
        if (angry.isValid && angry.target?.id === iron.id) attacked++;
    }
    t.equal(t.health(golden), 20, "health of who wears gold");
    t.ok(attacked > 0, "the other one is attacked");
}, { dimension: "nether", ticks: 500 });
