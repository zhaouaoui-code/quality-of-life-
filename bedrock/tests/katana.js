import { Direction, EnchantmentType, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const KATANA = `${Q}katana`, SWORD = `${M}iron_sword`, NETHERITE = `${M}netherite_sword`, INGOT = `${Q}purest_iron_ingot`, NUGGET = `${Q}purest_iron_nugget`, DUST = `${Q}ferrite_dust`;
const LORD = `${Q}shroomlord`;
const { entityAttack } = EntityDamageCause;
/** What a katana and an iron sword do to somebody without armor. */
const DAMAGE = 7;

/** Each further cut leaves a scratch of a thousandth that belongs to it. */
const round = (n) => Math.round(n * 100) / 100;
/** An item with enchantments, such as made(KATANA, { sharpness: 5 }). */
function made(type, enchantments = {}, damage = 0) {
    const stack = new ItemStack(type);
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    if (damage) stack.getComponent("minecraft:durability").damage = damage;
    return stack;
}
const other = (player) => player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Offhand);
const wearOf = (stack) => stack?.getComponent("minecraft:durability")?.damage;
const healthOf = (e) => e.getComponent("minecraft:health");
const full = (e) => healthOf(e).resetToMaxValue();

/** Puts something into both hands of a player. */
function arm(t, player, main, off) {
    player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, main && (typeof main === "string" ? new ItemStack(main) : main));
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, off && (typeof off === "string" ? new ItemStack(off) : off));
}
/** Somebody who can't walk away. */
function still(t, type, x = 0, z = 3) {
    const mob = t.spawn(type, x, 0, z);
    mob.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
    return mob;
}
/** A player in front of a victim, who gets hit from there again and again. A cow has no armor and doesn't heal, and this one has 50 health. */
async function pair(t, type = `${M}cow`, hearts = 9) {
    const player = t.player(0, 0, 0), x = 0, z = 0;
    await t.wait(10);
    const victim = still(t, type, x, z + 2);
    if (type === `${M}cow`) victim.addEffect("health_boost", 20000, { amplifier: hearts, showParticles: false });
    await t.wait(20);
    return { player, victim, x, z };
}
/** Says what the next click of somebody with two katanas is: 0 for a swing, 1 for two cuts, 2 for three. It takes a tick until that counts. */
const next = (player, step) => player.runCommand(`scriptevent quality_of_life:katana_next ${step}`);
/** Stands them in front of each other. */
function stand(t, { player, victim, x, z }) {
    player.teleport(t.at(x + 0.5, 0, z + 0.5));
    victim.teleport(t.at(x + 0.5, 0, z + 2.5));
    player.lookAtEntity(victim);
}
/** The same, and says what the next click is: two cuts if nothing else is said. */
function face(t, two, step = 1) {
    stand(t, two);
    next(two.player, step);
}
/** What happens to some of them in the next ticks: how much health each one loses in which tick. */
async function watch(t, victims, ticks, act) {
    const healthNow = () => victims.map((victim) => victim.isValid ? healthOf(victim)?.currentValue ?? 0 : 0);
    let before = healthNow();
    const start = system.currentTick, losses = victims.map(() => ({}));
    const look = () => {
        const now = healthNow();
        const tick = system.currentTick - start;
        now.forEach((health, i) => { if (Math.abs(health - before[i]) > 0.0005) losses[i][tick] = (losses[i][tick] ?? 0) + before[i] - health; });
        before = now;
    };
    // Scripts hit the others right after the click, still in the same tick
    const hook = world.afterEvents.entityHurt.subscribe(look);
    act();
    look();
    for (let i = 0; i < ticks; i++) {
        await t.wait(1);
        look();
    }
    world.afterEvents.entityHurt.unsubscribe(hook);
    return losses.map((one) => Object.fromEntries(Object.entries(one).map(([tick, lost]) => [tick, round(lost)])));
}
/** Simulated players can't click on two of them within half a second, real ones can. For the add-on this is the same as a click. */
const tap = (player, victim) => victim.applyDamage(DAMAGE, { cause: entityAttack, damagingEntity: player });
/** What happens to the victim in the ticks after a click. */
const click = async (t, { player, victim }, ticks = 9) => (await watch(t, [victim], ticks, () => player.attackEntity(victim)))[0];
/** One click on somebody who wasn't hurt lately and is healthy. */
async function fresh(t, two, ticks, step) {
    if (two.victim.isValid) {
        face(t, two, step);
        full(two.victim);
        two.victim.extinguishFire();
    }
    await t.wait(13);
    face(t, two, step);
    await t.wait(2);
    return click(t, two, ticks);
}
const same = (t, value, expected, message) => t.equal(JSON.stringify(value), JSON.stringify(expected), message);
const SWING = { 0: DAMAGE }, TWO = { 0: DAMAGE, 3: DAMAGE }, THREE = { 0: DAMAGE, 3: DAMAGE, 6: DAMAGE }, NOTHING = {};
const sum = (losses) => round(Object.values(losses).reduce((a, b) => a + b, 0));
/** Clicks every few ticks, beginning with a swing, and adds up what the victim loses. */
async function clicks(t, two, times, gap) {
    let lost = 0;
    next(two.player, 0);
    for (let i = 0; i < times; i++) {
        full(two.victim);
        stand(t, two);
        await t.wait(1);
        lost += sum(await click(t, two, gap - 2));
        const before = healthOf(two.victim).currentValue;
        await t.wait(1);
        lost += before - healthOf(two.victim).currentValue;
    }
    return round(lost);
}

test("one katana does what an iron sword does", async (t) => {
    const cow = await pair(t);
    const victims = { cow, husk: { ...cow, victim: still(t, `${M}husk`, 20) }, spider: { ...cow, victim: still(t, `${M}spider`, 30) } };
    const measure = async (type, enchantments, who, effect, falls) => {
        const two = victims[who];
        arm(t, two.player, made(type, enchantments));
        for (const one of Object.values(victims)) if (one !== two) one.victim.teleport(t.at(20, 0, 10));
        if (effect) two.player.addEffect(...effect);
        full(two.victim);
        two.victim.extinguishFire();
        face(t, two);
        await t.wait(13);
        face(t, two);
        if (falls) two.player.teleport(t.at(0.5, 2, 0.5));
        await t.wait(falls ? 4 : 2);
        two.player.lookAtEntity(two.victim);
        const lost = (await click(t, two, 1))[0];
        const fire = two.victim.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0;
        await t.wait(3);
        const result = { lost, fire, far: round(two.victim.location.z - t.at(0, 0, 2.5).z), wear: wearOf(t.held(two.player)) };
        if (effect) two.player.removeEffect(effect[0]);
        return result;
    };
    for (const [enchantments, who, effect, falls] of [
        [{}, "cow"], [{}, "husk"], [{}, "spider"], [{}, "cow", undefined, true], [{ sharpness: 1 }, "cow"], [{ sharpness: 5 }, "cow"], [{ smite: 4 }, "husk"], [{ smite: 4 }, "cow"],
        [{ bane_of_arthropods: 3 }, "spider"], [{ bane_of_arthropods: 3 }, "cow"], [{ fire_aspect: 2 }, "cow"], [{ knockback: 2 }, "cow"],
        [{}, "cow", ["strength", 100, { amplifier: 1 }]], [{}, "cow", ["weakness", 100, { amplifier: 0 }]], [{ sharpness: 5 }, "cow", ["weakness", 100, { amplifier: 1 }]],
    ]) {
        const sword = await measure(SWORD, enchantments, who, effect, falls), katana = await measure(KATANA, enchantments, who, effect, falls);
        t.log(enchantments, who, effect?.[0], falls ? "falling" : "", katana);
        t.ok(JSON.stringify(enchantments).includes("knockback") === katana.far > 1.2, `how far it is pushed: ${katana.far}`);
        katana.far = sword.far;
        same(t, katana, sword, `${JSON.stringify(enchantments)} on a ${who} ${effect ?? ""}`);
        t.ok(sword.lost > 0 && sword.wear === 1, `the sword hits: ${JSON.stringify(sword)}`);
    }
}, { ticks: 1200 });

test("one katana takes the same enchantments, lasts as long and only works in the main hand", async (t) => {
    const all = ["sharpness", "smite", "bane_of_arthropods", "knockback", "fire_aspect", "looting", "unbreaking", "mending", "vanishing", "binding", "efficiency", "silk_touch", "fortune", "power", "breach", "impaling", "protection"];
    const [katana, sword] = [KATANA, SWORD].map((type) => {
        const stack = new ItemStack(type), able = stack.getComponent("minecraft:enchantable"), durability = stack.getComponent("minecraft:durability");
        return { can: all.filter((name) => able.canAddEnchantment({ type: new EnchantmentType(name), level: 1 })), most: durability.maxDurability, chances: [0, 1, 2, 3].map((level) => durability.getDamageChance(level)), tags: stack.getTags(), amount: stack.maxAmount };
    });
    same(t, katana, sword, "a katana and a sword");
    t.equal(katana.can.length, 9, "how many enchantments fit");

    const two = await pair(t);
    for (const main of [undefined, `${M}stick`, SWORD, KATANA]) {
        arm(t, two.player, main);
        const alone = await fresh(t, two);
        arm(t, two.player, main, `${M}shield`);
        const shield = await fresh(t, two);
        same(t, shield, alone, `${main} with a shield in the other hand`);
        if (main === KATANA) break;
        arm(t, two.player, main, KATANA);
        same(t, await fresh(t, two), alone, `${main} with a katana in the other hand`);
        t.equal(wearOf(other(two.player)), 0, "how much that one is worn");
    }
});

test("a katana breaks blocks like an iron sword", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const idOf = (block) => block.includes(":") ? block : `${M}${block}`;
    const mine = async (block, type) => {
        t.entities("minecraft:item").forEach((item) => item.remove());
        t.fill(0, -1, 2, 0, -1, 2, "minecraft:grass_block");
        if (block === "bamboo") t.set(0, -1, 2, "minecraft:dirt");
        if (["cocoa", "vine"].includes(block)) t.set(0, 1, 3, block === "cocoa" ? "minecraft:jungle_log" : "minecraft:stone");
        const y = ["cocoa", "vine"].includes(block) ? 1 : 0;
        t.set(0, y, 2, idOf(block), block === "cocoa" ? { age: 2, direction: 0 } : block === "vine" ? { vine_direction_bits: 1 } : undefined);
        arm(t, player, type);
        await t.wait(4);
        player.lookAtBlock(t.at(0, y, 2));
        await t.wait(3);
        const start = system.currentTick;
        player.breakBlock(t.at(0, y, 2), Direction.North);
        let ticks = 0;
        while (t.block(0, y, 2).typeId === idOf(block) && ticks < 120) {
            await t.wait(1);
            ticks = system.currentTick - start;
        }
        player.stopBreakingBlock();
        await t.wait(2);
        const drops = [...new Set(t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId))].join();
        t.set(0, y, 2, "minecraft:air");
        t.set(0, 1, 3, "minecraft:air");
        return { ticks, drops: block.includes("leaves") ? "" : drops, wear: wearOf(t.held(player)) };
    };
    const wrong = [];
    for (const block of ["web", "bamboo", "pumpkin", "carved_pumpkin", "melon_block", "cocoa", "vine", "oak_leaves", "cherry_leaves", "azalea_leaves_flowered", "yellow_poplar_leaves", "moss_block", "hay_block", "big_dripleaf", "red_mushroom_block", "sponge", "wool", "coarse_dirt", "oak_planks", "short_grass", "torch", "dandelion"]) {
        if (["wool", "big_dripleaf"].includes(block)) continue;
        const [sword, katana] = [await mine(block, SWORD), await mine(block, KATANA)];
        t.log(block, { sword, katana });
        // What they drop is a matter of luck
        if (["red_mushroom_block", "short_grass"].includes(block)) katana.drops = sword.drops;
        // Where a sword is half as fast again as a hand, a katana is twice as fast
        const quicker = [20, 21, 5].includes(sword.ticks) && katana.ticks < sword.ticks && katana.ticks * 4 / 3 >= sword.ticks - 2;
        if (quicker) katana.ticks = sword.ticks;
        if (JSON.stringify(sword) !== JSON.stringify(katana)) wrong.push(block);
    }
    const [oak, coffee] = [await mine("oak_leaves", KATANA), await mine(`${Q}coffee_leaves`, KATANA)];
    t.log("coffee leaves", coffee, "oak leaves", oak);
    t.ok(Math.abs(coffee.ticks - oak.ticks) <= 1, `coffee leaves take ${coffee.ticks} ticks, and oak leaves ${oak.ticks}`);
    player.setGameMode(GameMode.Creative);
    for (const type of [SWORD, KATANA]) {
        // Grass doesn't grow over it
        t.set(0, 0, 2, "minecraft:coarse_dirt");
        arm(t, player, type);
        await t.wait(5);
        player.lookAtBlock(t.at(0, 0, 2));
        player.breakBlock(t.at(0, 0, 2), Direction.North);
        await t.wait(10);
        player.stopBreakingBlock();
        await t.wait(2);
        t.equal(t.block(0, 0, 2).typeId, "minecraft:coarse_dirt", `${type} in creative mode`);
    }
    t.equal(wrong.join(), "", "what a katana breaks in another way");
}, { ticks: 2400 });

test("ten clicks with two katanas", async (t) => {
    const two = await pair(t);
    const expected = { two: 19 * DAMAGE, one: 10 * DAMAGE, sword: 10 * DAMAGE, netherite: 10 * (DAMAGE + 2) };
    for (const [name, main, off] of [["two", KATANA, KATANA], ["one", KATANA], ["sword", SWORD], ["netherite", NETHERITE]]) {
        arm(t, two.player, main, off);
        await t.wait(13);
        const start = system.currentTick, lost = await clicks(t, two, 10, 10), took = system.currentTick - start;
        t.log(name, { lost, took, worn: [wearOf(t.held(two.player)), wearOf(other(two.player))] });
        t.near(lost, expected[name], 0.05, `what ten clicks do: ${name}`);
        t.equal(took, 100, "how long they take");
        // 4 swings, 3 times two cuts and 3 times three
        t.equal(wearOf(t.held(two.player)), off ? 13 : 10, `how much the first one is worn: ${name}`);
        if (off) t.equal(wearOf(other(two.player)), 6, "how much the other one is worn");
    }
    // Each cut comes three ticks after the one before
    arm(t, two.player, KATANA, KATANA);
    const seen = [];
    next(two.player, 0);
    for (let i = 0; i < 10; i++) {
        full(two.victim);
        stand(t, two);
        await t.wait(1);
        seen.push(await click(t, two, 9));
    }
    same(t, seen, [SWING, TWO, THREE, SWING, TWO, THREE, SWING, TWO, THREE, SWING], "the pattern");
}, { ticks: 900 });

test("ten clicks on iron armor", async (t) => {
    const two = await pair(t, `${M}husk`);
    for (const [slot, piece] of [["head", "helmet"], ["chest", "chestplate"], ["legs", "leggings"], ["feet", "boots"]]) two.victim.runCommand(`replaceitem entity @s slot.armor.${slot} 0 iron_${piece}`);
    const found = {};
    for (const [name, main, off] of [["two", KATANA, KATANA], ["one", KATANA], ["sword", SWORD]]) {
        arm(t, two.player, main, off);
        await t.wait(13);
        found[name] = await clicks(t, two, 10, 10);
    }
    t.log("iron armor", found);
    t.near(found.one, found.sword, 0.05, "one katana and a sword");
    t.near(found.two, found.sword * 1.9, 0.1, "two katanas");
    t.ok(found.sword < DAMAGE * 7, `the armor helps: ${found.sword}`);
    // Each one goes through the armor as well as if it was the only one
    const alone = {};
    for (const [name, enchantments] of [["plain", {}], ["sharp", { sharpness: 5 }]]) {
        arm(t, two.player, made(KATANA, enchantments));
        alone[name] = (await fresh(t, two))[0];
    }
    for (const [main, off] of [["plain", "sharp"], ["sharp", "plain"]]) {
        arm(t, two.player, made(KATANA, main === "sharp" ? { sharpness: 5 } : {}), made(KATANA, off === "sharp" ? { sharpness: 5 } : {}));
        const both = await fresh(t, two, 9, 2);
        t.log(main, off, both, alone);
        t.near(both[6], alone[main], 0.05, `the third cut: ${main}`);
        t.near(both[0], alone[main], 0.01, `the first cut: ${main}`);
        t.near(both[3], alone[off], 0.05, `the second cut: ${off}`);
    }
}, { ticks: 900 });

test("each katana has its own enchantments", async (t) => {
    const two = await pair(t);
    const husk = { ...two, victim: still(t, `${M}husk`, 20) }, spider = { ...two, victim: still(t, `${M}spider`, 30) };
    spider.victim.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    const away = (...some) => some.forEach(({ victim }) => victim.teleport(t.at(20, 0, 10)));
    const hit = async (who, main, off, ticks) => {
        away(...[two, husk, spider].filter((one) => one !== who));
        arm(t, two.player, made(KATANA, main), made(KATANA, off));
        return fresh(t, who, ticks);
    };
    same(t, await hit(two, {}, { sharpness: 5 }), { 0: 7, 3: 13 }, "sharpness 5 in the other hand");
    same(t, await hit(two, { sharpness: 5 }, {}), { 0: 13, 3: 7 }, "sharpness 5 in the main hand");
    same(t, await hit(two, { sharpness: 1 }, { sharpness: 3 }), { 0: 8, 3: 10 }, "both are sharp");
    same(t, await hit(two, {}, { smite: 5 }), { 0: 7, 3: 7 }, "smite on a cow");
    arm(t, two.player, made(KATANA, { sharpness: 1 }), made(KATANA, { sharpness: 3 }));
    same(t, await fresh(t, two, 9, 2), { 0: 8, 3: 10, 6: 8 }, "three cuts of two sharp ones");
    const undead = await hit(husk, {}, { smite: 2 }), alone = (await hit(husk, { smite: 2 }, {}))[0];
    t.near(undead[3], alone, 0.02, "smite on a husk");
    same(t, await hit(spider, {}, { bane_of_arthropods: 1 }), { 0: 7, 3: 9 }, "bane of arthropods on a spider");
    // How the game slows a spider down
    const slowed = { main: [], off: [] };
    for (const level of [1, 2, 3, 3, 3, 3, 3, 3]) for (const hand of ["main", "off"]) {
        spider.victim.removeEffect("slowness");
        const katanas = hand === "main" ? [{ bane_of_arthropods: level }, {}] : [{}, { bane_of_arthropods: level }];
        // The spider bites
        full(two.player);
        const losses = await hit(spider, ...katanas, hand === "main" ? 1 : 5), slow = spider.victim.getEffect("slowness");
        // Nothing holds it now, and it can jump away
        if (losses[hand === "main" ? 0 : 3]) slowed[hand].push([level, slow?.amplifier, slow?.duration]);
    }
    t.log("bane", slowed);
    t.ok(slowed.off.length >= 5 && slowed.main.length >= 5, "most of the hits land on the spider");
    for (const [, amplifier, ticks] of slowed.off) t.ok(amplifier === slowed.main[0][1] && ticks > 15, "how slow the other katana makes a spider");
    const burning = async (main, off) => {
        await hit(two, main, off, 4);
        return two.victim.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0;
    };
    t.near(await burning({}, { fire_aspect: 2 }), 159, 3, "how long it burns from the other katana");
    t.near(await burning({ fire_aspect: 2 }, { fire_aspect: 1 }), 156, 3, "the stronger fire goes on");
    // A further cut on the same one doesn't push
    const pushed = async (main, off) => {
        await hit(two, main, off, 9);
        return round(two.victim.location.z - t.at(0, 0, 2.5).z);
    };
    const [once, twice, strong] = [await pushed({}, undefined), await pushed({}, {}), await pushed({}, { knockback: 2 })];
    t.log("pushed", { once, twice, strong });
    t.near(twice, once, 0.05, "how far it is pushed by two");
    t.near(strong, once, 0.05, "knockback of the other katana");

    // Only the first cut is a critical one
    arm(t, two.player, KATANA, KATANA);
    full(two.victim);
    await t.wait(13);
    face(t, two, 2);
    two.player.teleport(t.at(0.5, 2, 0.5));
    await t.wait(4);
    two.player.lookAtEntity(two.victim);
    same(t, await click(t, two), { 0: 10.5, 3: 7, 6: 7 }, "a click while falling");
    for (const [effect, amplifier, expected] of [["strength", 1, 14.13], ["weakness", 0, 5.1]]) {
        two.player.addEffect(effect, 100, { amplifier });
        const both = await fresh(t, two);
        t.log(effect, both);
        t.near(both[0], expected, 0.01, effect);
        t.near(both[3], expected, 0.01, `${effect} for the second cut`);
        two.player.removeEffect(effect);
    }
}, { ticks: 1200 });

test("the second cut kills like a hit of the game", async (t) => {
    const two = { player: t.player(0, 0, 0) };
    await t.wait(20);
    const found = {};
    for (const [name, main, off, first] of [["plain", {}, {}], ["looting", {}, { looting: 3 }], ["the first cut kills", {}, { looting: 3 }, true]]) {
        t.entities("minecraft:item").forEach((item) => item.remove());
        t.entities("minecraft:xp_orb").forEach((orb) => orb.remove());
        const level = two.player.getTotalXp();
        arm(t, two.player, made(KATANA, main), made(KATANA, off));
        let orbs = 0;
        for (let i = 0; i < 40; i++) {
            const victim = still(t, `${M}cow`, 0, 2);
            await t.wait(6);
            two.player.lookAtEntity(victim);
            next(two.player, 1);
            await t.wait(1);
            if (first) healthOf(victim).setCurrentValue(5);
            two.player.attackEntity(victim);
            t.equal(healthOf(victim).currentValue, first ? 0 : 3, "what the first cut leaves");
            await t.wait(4);
            const left = victim.isValid ? healthOf(victim).currentValue : 0;
            t.ok(left <= 0, `it is dead after the second one: ${left}`);
            orbs += t.entities("minecraft:xp_orb").length;
        }
        await t.wait(30);
        found[name] = { beef: t.dropped(`${M}beef`) + t.carried(two.player, `${M}beef`), orbs, xp: two.player.getTotalXp() - level };
        two.player.runCommand("clear @s beef");
    }
    t.log("forty cows", found);
    t.ok(found.looting.beef > found.plain.beef * 1.3, "looting of the other katana");
    t.ok(found.plain.orbs > 0 || found.plain.xp > 0, "experience");
}, { ticks: 1900 });

test("katanas wear out and break, one after the other", async (t) => {
    const two = await pair(t);
    arm(t, two.player, KATANA, made(KATANA, {}, 249));
    same(t, await fresh(t, two, 9, 2), TWO, "the other katana breaks between the second cut and the third");
    arm(t, two.player, KATANA, made(KATANA, {}, 249));
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "the last hit of the other katana");
    t.equal(other(two.player), undefined, "what is left of it");
    same(t, await fresh(t, two, 9, 2), SWING, "the first one goes on alone");
    // The game lets a sword hit once more with no durability left
    for (const type of [SWORD, KATANA]) {
        arm(t, two.player, made(type, {}, 249));
        await fresh(t, two);
        t.equal(wearOf(t.held(two.player)), 250, `${type} after its last but one hit`);
        await fresh(t, two);
        t.equal(t.held(two.player), undefined, `${type} after its last hit`);
    }
    arm(t, two.player, made(KATANA, {}, 250), KATANA);
    same(t, await fresh(t, two, 9, 2), SWING, "the last hit of the first katana");
    t.equal(t.held(two.player), undefined, "what is left of that");
    t.equal(wearOf(other(two.player)), 0, "the other one hasn't hit");
    arm(t, two.player, made(KATANA, { unbreaking: 3 }), made(KATANA, { unbreaking: 3 }));
    await t.wait(13);
    await clicks(t, two, 120, 10);
    const worn = [wearOf(t.held(two.player)), wearOf(other(two.player))];
    t.log("unbreaking 3, 160 hits and 80", worn);
    t.near(worn[0], 40, 19, "how much the first one is worn");
    t.near(worn[1], 20, 14, "how much the other one is worn");
    two.player.setGameMode(GameMode.Creative);
    arm(t, two.player, KATANA, KATANA);
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "in creative mode");
    same(t, [wearOf(t.held(two.player)), wearOf(other(two.player))], [0, 0], "nothing wears out there");
}, { ticks: 1700 });

test("a further cut needs both katanas and a target", async (t) => {
    const two = await pair(t);
    const { player, victim } = two;
    const between = async (change, message, expected = SWING, { step = 1, tick = 1 } = {}) => {
        arm(t, player, KATANA, KATANA);
        full(victim);
        face(t, two, step);
        await t.wait(13);
        face(t, two, step);
        await t.wait(2);
        system.runTimeout(change, tick);
        same(t, await click(t, two), expected, message);
    };
    await between(() => {}, "nothing happens", { 0: 7, 3: 7 });
    await between(() => arm(t, player, KATANA), "the other hand is empty");
    await between(() => arm(t, player, undefined, KATANA), "the main hand is empty");
    await between(() => arm(t, player, SWORD, KATANA), "a sword instead");
    await between(() => { player.selectedSlotIndex = 3; }, "another slot");
    player.selectedSlotIndex = 0;
    await between(() => { victim.teleport(t.at(0.5, 0, 4.9)); victim.clearVelocity(); }, "a little further away", { 0: 7, 3: 7 });
    await between(() => victim.teleport(t.at(0.5, 0, 9.5)), "too far away");
    await between(() => victim.addTag("still"), "a tag", { 0: 7, 3: 7 });
    // The same between the second cut and the third
    const later = { step: 2, tick: 4 };
    await between(() => {}, "nothing happens before the third cut", THREE, later);
    await between(() => arm(t, player, KATANA), "the other hand is empty before the third cut", TWO, later);
    await between(() => arm(t, player, KATANA), "the other hand is empty before both", SWING, { step: 2 });
    await between(() => { player.selectedSlotIndex = 3; }, "another slot before the third cut", TWO, later);
    player.selectedSlotIndex = 0;
    await between(() => victim.teleport(t.at(0.5, 0, 9.5)), "too far away for the third cut", TWO, later);
    // Somebody who takes a katana out of the hand and puts it back doesn't go on
    await between(() => { player.selectedSlotIndex = 3; system.runTimeout(() => { player.selectedSlotIndex = 0; }, 1); }, "another slot for a moment", SWING, { step: 2 });
    arm(t, player, KATANA, KATANA);
    await fresh(t, two, 1);
    victim.remove();
    await t.wait(5);
    // Otherwise the land would be unloaded when the first one leaves
    t.player(8, 0, 8);
    const last = still(t, `${M}cow`, 0, 2);
    await t.wait(10);
    player.lookAtEntity(last);
    next(player, 1);
    await t.wait(1);
    player.attackEntity(last);
    await t.wait(1);
    player.disconnect();
    await t.wait(5);
    t.equal(t.entities(`${M}cow`).map((cow) => healthOf(cow).effectiveMax - healthOf(cow).currentValue).join(), "7", "the player has left");
});

test("nothing odd happens to what one click breaks", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const type of ["armor_stand", "boat", "chest_boat", "minecart", "tnt_minecart", "ender_crystal", "painting", "leash_knot", "tnt", "item"]) {
        arm(t, player, KATANA, KATANA);
        let thing;
        try { thing = type === "item" ? t.dimension.spawnItem(new ItemStack("minecraft:stone"), t.at(0.5, 0, 2.5)) : t.spawn(`${M}${type}`, 0, 0, 2); } catch { continue; }
        // an explosion of the crystal hurts
        player.addEffect("resistance", 200, { amplifier: 5 });
        next(player, 1);
        await t.wait(6);
        for (let i = 0; i < 3 && thing.isValid; i++) {
            player.lookAtEntity(thing);
            player.attackEntity(thing);
            await t.wait(6);
        }
        t.log(type, thing.isValid ? "still there" : "gone", [wearOf(t.held(player)), wearOf(other(player))]);
        t.equal(wearOf(other(player)), 0, `the other katana doesn't hit a ${type}`);
        if (thing.isValid) thing.remove();
        t.entities("minecraft:item").forEach((item) => item.remove());
        player.runCommand("clear @s stone");
    }
}, { ticks: 400 });

test("other ways to hurt somebody cause no cuts", async (t) => {
    const two = await pair(t);
    const { player, victim } = two;
    arm(t, player, KATANA, KATANA);
    const { entityExplosion, projectile, magic, maceSmash, ramAttack, thorns, fire, lightning, contact } = EntityDamageCause;
    for (const cause of [entityExplosion, maceSmash, ramAttack, magic, thorns, fire, lightning, contact]) {
        full(victim);
        face(t, two);
        await t.wait(13);
        victim.applyDamage(5, { cause, damagingEntity: player });
        await t.wait(8);
        t.equal(healthOf(victim).effectiveMax - healthOf(victim).currentValue, 5, `what ${cause} does`);
    }
    const arrow = t.spawn(`${M}arrow`, 0, 8, 0);
    full(victim);
    await t.wait(13);
    try {
        victim.applyDamage(5, { damagingProjectile: arrow, damagingEntity: player });
        await t.wait(8);
        t.equal(healthOf(victim).effectiveMax - healthOf(victim).currentValue, 5, "what an arrow does");
    } catch (error) { t.log(projectile, String(error)); }
    // A cut never causes another one
    const hurts = [];
    const hook = world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => { if (hurtEntity.id === victim.id) hurts.push(system.currentTick); });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(hook));
    same(t, await fresh(t, two, 60), TWO, "a click and a long time after it");
    t.equal(hurts.length, 1, "how often the game hurts it by itself");
    t.equal(wearOf(other(player)), 1, "how much the other katana is worn");
}, { ticks: 500 });

test("two players with two katanas each", async (t) => {
    const two = await pair(t);
    const friend = t.player(1, 0, 4);
    await t.wait(10);
    for (const player of [two.player, friend]) arm(t, player, KATANA, KATANA);
    face(t, two);
    full(two.victim);
    await t.wait(13);
    face(t, two);
    friend.lookAtEntity(two.victim);
    const hits = [];
    const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource }) => { if (hurtEntity.id === two.victim.id) hits.push(damageSource.damagingEntity?.name); });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
    // The game protects it from the third one, which comes too early
    for (const [player, ticks] of [[two.player, 11], [friend, 11], [two.player, 5], [friend, 12], [friend, 11], [two.player, 11]]) {
        full(two.victim);
        two.victim.teleport(t.at(0.5, 0, 2.5));
        player.lookAtEntity(two.victim);
        next(player, 1);
        await t.wait(1);
        player.attackEntity(two.victim);
        await t.wait(ticks);
    }
    t.log("hits", hits, [wearOf(other(two.player)), wearOf(other(friend))]);
    same(t, [wearOf(other(two.player)), wearOf(other(friend))], [3, 2], "how often the others hit");
});

test("the mobs of this add-on and bigger ones", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const found = {};
    for (const type of [`${Q}ore_jock`, `${Q}nether_ore_jock`, `${Q}iron_gremlin`, `${Q}oak_saplinger`, `${Q}angry_red_mushling`, `${Q}graze`, `${M}villager_v2`, `${M}iron_golem`, `${M}wolf`, `${M}wither`, `${M}ender_dragon`, `${M}slime`, `${M}warden`, LORD]) {
        let victim;
        try { victim = still(t, type, 0, 2); } catch (error) { t.log(type, String(error)); continue; }
        const two = { player, victim, x: 0, z: 0 };
        await t.wait(4);
        if (type === LORD) {
            arm(t, player, KATANA, KATANA);
            player.attackEntity(victim);
            await t.wait(6);
            t.equal(wearOf(other(player)), 0, "nobody hits a Shroom Lord who is still growing");
            for (const [hook, number] of [["act", 0], ["next_spores", 100000], ["next_smash", 100000]]) victim.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
            await t.wait(3);
        }
        player.addEffect("resistance", 400, { amplifier: 5, showParticles: false });
        arm(t, player, KATANA);
        if (victim.isValid) full(victim);
        // a wither is out of reach at first
        if (type === `${M}wither`) await t.wait(230);
        const one = await fresh(t, two), most = victim.isValid ? healthOf(victim).effectiveMax : 0;
        arm(t, player, KATANA, KATANA);
        const both = victim.isValid ? await fresh(t, two) : {};
        found[type] = { one, both, most };
        t.log(type, { one, both, worn: wearOf(other(player)) });
        if (type === LORD) {
            // His script looks at how strong a hit is said to be
            face(t, two);
            full(victim);
            await t.wait(13);
            face(t, two);
            const losses = await clickWith(t, two, [[1, () => victim.applyDamage(15, { cause: entityAttack, damagingEntity: player })]]);
            t.log("a Shroom Lord who is hit harder in between", losses);
            t.ok(losses[1] > 7, "the stronger hit");
            t.near(losses[3], one[0], 0.02, "the second cut on a Shroom Lord after a stronger one");
            t.ok(victim.getProperty(`${Q}act`) !== 9, "he goes on fighting");
            healthOf(victim).setCurrentValue(10);
            next(player, 1);
            await t.wait(13);
            player.attackEntity(victim);
            await t.wait(6);
            t.equal(victim.isValid ? victim.getProperty(`${Q}act`) : 9, 9, "what a Shroom Lord does after the last hit");
        }
        if (victim.isValid) victim.remove();
        t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] }).forEach((e) => e.remove());
    }
    // Nobody means a villager
    const { one: once, both: twice } = found[`${M}villager_v2`];
    same(t, twice, once, "what two katanas do to a villager");
    delete found[`${M}villager_v2`];
    for (const [type, { one, both, most }] of Object.entries(found)) {
        if (one[0] < most) t.near(both[3], Math.min(one[0], most - one[0]), 0.02, `the second cut on ${type}`);
    }
}, { ticks: 1800 });

test("players, with armor, yellow hearts and a totem", async (t) => {
    const player = t.player(0, 0, 0), victim = t.player(0, 0, 2);
    await t.wait(20);
    const two = { player, victim, x: 0, z: 0 };
    arm(t, player, KATANA, KATANA);
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "a player without armor");
    const armor = (enchantments) => Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" }).forEach(([slot, item]) => t.wear(victim, slot, enchantments && made(`minecraft:iron_${item}`, enchantments)));
    const armorWear = () => ["Head", "Chest", "Legs", "Feet"].map((slot) => wearOf(victim.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[slot])));
    armor({});
    arm(t, player, KATANA);
    const one = await fresh(t, two), once = armorWear();
    armor({});
    arm(t, player, KATANA, KATANA);
    const both = await fresh(t, two), twice = armorWear();
    t.log("iron armor", { one, both, once, twice });
    t.near(both[3], one[0], 0.02, "the second cut on iron armor");
    same(t, twice, once.map((n) => n * 2), "how much the armor is worn");
    for (const sharpness of [1, 3, 5]) {
        armor({});
        arm(t, player, made(KATANA, { sharpness }));
        await fresh(t, two);
        t.log("a hit with sharpness", sharpness, "wears armor by", armorWear());
    }
    arm(t, player, KATANA, KATANA);
    armor({ thorns: 3 });
    let stung = 0;
    for (let i = 0; i < 6; i++) {
        full(player);
        const hurts = [];
        const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => { if (hurtEntity.id === player.id) hurts.push([damageSource.cause, round(damage), system.currentTick]); });
        await fresh(t, two);
        world.afterEvents.entityHurt.unsubscribe(hook);
        stung += hurts.length;
        t.log("thorns", hurts.map(([cause, damage, tick]) => [cause, damage, tick - hurts[0][2]]));
    }
    t.ok(stung > 0, "thorns sting");
    // Yellow hearts are used up first
    armor({});
    full(player);
    victim.addEffect("absorption", 400, { amplifier: 4 });
    const hurts = [];
    const watch = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => { if (hurtEntity.id === victim.id) hurts.push(round(damage)); });
    same(t, await fresh(t, two), {}, "twenty yellow hearts");
    world.afterEvents.entityHurt.unsubscribe(watch);
    t.log("yellow hearts and iron armor", hurts);
    armor();
    victim.removeEffect("absorption");
    await t.wait(2);
    victim.addEffect("absorption", 400, { amplifier: 1 });
    const yellow = await fresh(t, two);
    t.equal(Object.keys(yellow).join(), "3", "when the red hearts go down");
    t.near(yellow[3], 6, 0.02, "what 14 do to 8 yellow hearts and 20 red ones");
    victim.removeEffect("absorption");
    await t.wait(2);

    // The totem leaves 1, and one comes back soon
    for (const [red, enchantments, clothed] of [[10, {}], [8, {}], [10, { sharpness: 5 }], [5, { sharpness: 5 }, true]]) {
        armor(clothed && {});
        arm(t, player, KATANA, made(KATANA, enchantments));
        t.wear(victim, "Offhand", `${M}totem_of_undying`);
        full(victim);
        face(t, two);
        await t.wait(13);
        face(t, two);
        healthOf(victim).setCurrentValue(red);
        await click(t, two, 6);
        t.log("a totem", { red, enchantments, after: healthOf(victim).currentValue, totem: other(victim)?.typeId, effects: victim.getEffects().map((e) => e.typeId) });
        t.equal(other(victim), undefined, "the totem is used up");
        t.ok(t.health(victim) >= 1 && t.health(victim) <= 3, `the player lives: ${t.health(victim)}`);
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
    }
    armor();
    arm(t, player, KATANA, KATANA);

    const died = [];
    const hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === two.victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(hook));
    for (const red of [10, 5]) {
        face(t, two);
        await t.wait(13);
        face(t, two);
        healthOf(two.victim).setCurrentValue(red);
        await click(t, two, 6);
        same(t, died.splice(0), [entityAttack, player.name], `who killed the other player who had ${red} health`);
        // And somebody new
        two.victim = t.player(0, 0, 2);
        await t.wait(10);
    }
}, { ticks: 1000 });

const IRON = { Head: "iron_helmet", Chest: "iron_chestplate", Legs: "iron_leggings", Feet: "iron_boots" };
/** Puts all armor on somebody, or takes it off. */
const clothe = (t, who, armor, enchantments) => Object.keys(IRON).forEach((slot) => t.wear(who, slot, armor?.[slot] && made(M + armor[slot], enchantments)));
const armorOf = (who) => Object.keys(IRON).map((slot) => who.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[slot]));
/** Three players: one with two katanas, somebody in front of that one, and a friend behind them with a strong sword, out of reach of the katanas. */
async function three(t) {
    const player = t.player(0, 0, 0), victim = t.player(0, 0, 2), friend = t.player(1, 0, 4);
    await t.wait(20);
    arm(t, player, KATANA, KATANA);
    arm(t, friend, made(`${M}netherite_sword`, { sharpness: 5 }));
    return { player, victim, friend, x: 0, z: 0 };
}
/** One click, while other things happen some ticks later. */
function clickWith(t, two, things, ticks) {
    for (const [tick, thing] of things) system.runTimeout(thing, tick);
    return click(t, two, ticks);
}
/** Gives somebody 16 yellow hearts, which is the most that there can be, and waits until they can be hurt. */
async function yellow(t, two) {
    two.victim.removeEffect("absorption");
    full(two.victim);
    await t.wait(13);
    two.victim.addEffect("absorption", 400, { amplifier: 3 });
    face(t, two);
    await t.wait(2);
}
/** How much is left in the yellow hearts of somebody. This uses them up. */
async function yellowLeft(t, victim) {
    await t.wait(13);
    full(victim);
    const before = healthOf(victim).currentValue;
    victim.applyDamage(18, { cause: EntityDamageCause.override });
    const left = 18 - (before - healthOf(victim).currentValue);
    full(victim);
    victim.removeEffect("absorption");
    return round(left);
}

test("yellow hearts lose what red ones would", async (t) => {
    const two = await three(t);
    const { player, victim, friend } = two;
    const strong = () => { friend.lookAtEntity(victim); friend.attackEntity(victim); };
    // Iron armor lets 3.78 of a plain katana through and 8.58 of a sharp one
    for (const [name, armor, main, off, expected] of [["two plain ones", undefined, {}, {}, 2], ["a sharp one first", IRON, { sharpness: 5 }, {}, 16 - 8.58 - 3.78], ["a sharp one second", IRON, {}, { sharpness: 5 }, 16 - 8.58 - 3.78]]) {
        clothe(t, victim, armor);
        arm(t, player, made(KATANA, main), made(KATANA, off));
        await yellow(t, two);
        same(t, await click(t, two), {}, `${name}: no red hearts`);
        same(t, armorOf(victim).map(wearOf), armor ? [4, 4, 4, 4] : [undefined, undefined, undefined, undefined], `${name}: how much the armor is worn`);
        t.near(await yellowLeft(t, victim), expected, 0.02, `${name}: what is left of the yellow ones`);
    }
    clothe(t, victim);
    arm(t, player, KATANA, KATANA);
    await yellow(t, two);
    player.teleport(t.at(0.5, 2, 0.5));
    await t.wait(4);
    player.lookAtEntity(victim);
    t.near(sum(await click(t, two)), 10.5 + 7 - 16, 0.02, "what a critical hit and the second one do to 16 yellow hearts and 20 red ones");
    // The second one goes through the yellow hearts
    arm(t, player, made(KATANA, { sharpness: 5 }), KATANA);
    await yellow(t, two);
    t.near((await click(t, two))[3], 4, 0.02, "what 13 and 7 do to 16 yellow hearts and 20 red ones");
    // A few red hearts below them
    for (const [red, lives] of [[5, true], [3, false]]) {
        await yellow(t, two);
        healthOf(victim).setCurrentValue(red);
        const died = [], hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
        await click(t, two);
        world.afterEvents.entityDie.unsubscribe(hook);
        same(t, died, lives ? [] : [entityAttack, player.name], `13 and 7 on 16 yellow hearts and ${red} red ones`);
        if (lives) t.near(t.health(victim), red - 4, 0.02, "what is left of them");
    }
    victim.respawn();
    await t.wait(20);
    // Somebody else hits harder in between, 8 more than the first one
    arm(t, player, KATANA, KATANA);
    await yellow(t, two);
    const losses = await clickWith(t, two, [[1, strong]]);
    t.log("16 yellow hearts and a stronger hit in between", losses);
    t.near(sum(losses), 7 + 8 + 7 - 16, 0.02, "what the three of them do to the red ones");
}, { ticks: 900 });

test("somebody else hits harder in between", async (t) => {
    const two = await three(t);
    const { player, victim, friend } = two;
    const netherite = { Head: "netherite_helmet", Chest: "netherite_chestplate", Legs: "netherite_leggings", Feet: "netherite_boots" };
    victim.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    for (const [name, armor, enchantments] of [["no armor"], ["iron", IRON], ["netherite with Protection IV", netherite, { protection: 4 }]]) {
        clothe(t, victim, armor, enchantments);
        const alone = (await fresh(t, two))[0], worn = wearOf(other(player));
        for (const tick of [1, 2]) {
            full(victim);
            await t.wait(13);
            face(t, two);
            friend.lookAtEntity(victim);
            await t.wait(2);
            const losses = await clickWith(t, two, [[tick, () => friend.attackEntity(victim)]]);
            t.log(name, tick, losses);
            t.ok(losses[tick] > 0, `${name}: the other one hits too`);
            t.near(losses[3], alone, 0.05, `${name}: the second cut`);
        }
        t.equal(wearOf(other(player)) - worn, 2, `${name}: how much the other katana is worn`);
    }
    clothe(t, victim);
    const cow = still(t, `${M}cow`, 0, 2);
    cow.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    victim.teleport(t.at(8.5, 0, 8.5));
    await t.wait(5);
    friend.lookAtEntity(cow);
    face(t, { ...two, victim: cow });
    full(cow);
    await t.wait(2);
    same(t, await clickWith(t, { ...two, victim: cow }, [[1, () => friend.attackEntity(cow)]]), { 0: 7, 1: 8, 3: 7 }, "a cow");
});

test("somebody whose armor is worked out by a script", async (t) => {
    const two = await three(t);
    const { player, victim } = two;
    Object.keys(IRON).forEach((slot) => t.wear(victim, slot, `${Q}aether_${IRON[slot].replace("iron", "diamond")}`));
    // Until the script has seen it
    await t.wait(40);
    const both = await fresh(t, two), alone = both[0];
    t.log("aether diamond armor", both);
    t.ok(alone > 0.5 && alone < 7, `the armor helps: ${alone}`);
    t.near(both[3], alone, 0.05, "the second cut");
    await yellow(t, two);
    same(t, await click(t, two), {}, "yellow hearts: no red ones");
    t.near(await yellowLeft(t, victim), 16 - 2 * alone, 0.1, "what is left of the yellow ones");
    for (const totem of [true, false]) {
        t.wear(victim, "Offhand", totem ? `${M}totem_of_undying` : undefined);
        full(victim);
        await t.wait(13);
        face(t, two);
        await t.wait(2);
        healthOf(victim).setCurrentValue(alone * 1.5);
        const died = [], hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
        await click(t, two);
        world.afterEvents.entityDie.unsubscribe(hook);
        same(t, died, totem ? [] : [entityAttack, player.name], `who kills somebody ${totem ? "with" : "without"} a totem`);
        t.equal(other(victim), undefined, "the totem is used up");
        if (totem) for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
    }
});

test("a shield that is there in between", async (t) => {
    const two = await three(t);
    const { player, victim } = two;
    const shield = async (sneaks, things) => {
        t.wear(victim, "Offhand", `${M}shield`);
        full(victim);
        victim.isSneaking = sneaks;
        face(t, two);
        await t.wait(20);
        face(t, two);
        victim.lookAtLocation(t.at(0.5, 1, 9));
        await t.wait(4);
        const worn = wearOf(other(player)), hurts = [];
        const hook = world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => { if (hurtEntity.id === victim.id) hurts.push(system.currentTick); });
        const losses = await clickWith(t, two, things);
        world.beforeEvents.entityHurt.unsubscribe(hook);
        victim.isSneaking = false;
        return { losses, worn: wearOf(other(victim)), katana: wearOf(other(player)) - worn };
    };
    // A hit wears a shield out by 1 more than it does
    same(t, await shield(true, [[1, () => victim.lookAtEntity(player)]]), { losses: { 0: 7 }, worn: 8, katana: 0 }, "turned to the second cut");
    same(t, await shield(true, []), { losses: { 0: 7, 3: 7 }, worn: 0, katana: 1 }, "turned away");
    arm(t, player, KATANA, made(KATANA, { sharpness: 5 }));
    same(t, await shield(true, [[1, () => victim.lookAtEntity(player)]]), { losses: { 0: 7 }, worn: 14, katana: 0 }, "turned to a sharp second cut");
    arm(t, player, KATANA, KATANA);
    for (const tick of [0, 1, 2]) {
        const raised = await shield(false, [[1, () => victim.lookAtEntity(player)], [tick, () => { victim.isSneaking = true; }]]);
        t.log("raised after", tick, raised);
        t.ok(raised.losses[3] ? raised.worn === 0 && raised.losses[3] === 7 : raised.worn === 8, `raised ${tick} ticks after the first cut: ${JSON.stringify(raised)}`);
    }
});

test("what the second cut does to other things that somebody wears", async (t) => {
    const two = await three(t);
    const { victim } = two, elytra = `${M}elytra`;
    const whole = new ItemStack(elytra), most = whole.getComponent("minecraft:durability").maxDurability;
    clothe(t, victim, IRON);
    for (const damage of [0, 100, most - 1]) {
        t.wear(victim, "Chest", made(elytra, {}, damage));
        t.ok((await fresh(t, two))[3] > 0, "the second cut");
        const [head, chest] = armorOf(victim);
        t.equal(`${chest?.typeId} ${wearOf(chest)}`, `${elytra} ${damage}`, "the elytra");
        t.ok(wearOf(head) > 0, "the helmet is worn");
    }
    // The second cut uses it up
    const spores = new ItemStack(`${Q}spore_chestplate`), durability = spores.getComponent("minecraft:durability");
    durability.damage = durability.maxDurability - 2;
    t.wear(victim, "Chest", spores);
    t.ok((await fresh(t, two))[3] > 0, "the second cut");
    await t.wait(3);
    t.equal(`${armorOf(victim)[1]?.typeId} ${t.carried(victim, `${Q}spore_chestplate_broken`)}`, "undefined 1", "a spore chestplate breaks into its pieces");
    // The armor of a wolf takes the first cut, and the game tells nothing about that
    victim.teleport(t.at(8.5, 0, 8.5));
    const wolf = { ...two, victim: still(t, `${M}wolf`, 0, 2) };
    wolf.victim.getComponent("minecraft:tameable").tame(victim);
    await t.wait(4);
    wolf.victim.runCommand("replaceitem entity @s slot.armor.body 0 wolf_armor");
    const worn = wearOf(other(two.player));
    same(t, await fresh(t, wolf), {}, "a wolf with armor");
    t.equal(wearOf(other(two.player)), worn, "no second cut on it");
}, { ticks: 400 });

test("somebody who was hurt a moment before the click", async (t) => {
    const two = await three(t);
    const { player, victim, friend } = two;
    const cow = { ...two, victim: still(t, `${M}cow`, 20) }, { fireTick, magic } = EntityDamageCause;
    for (const one of [victim, cow.victim]) one.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    const after = async (who, damage, cause, ago, message) => {
        face(t, who);
        full(who.victim);
        await t.wait(13);
        face(t, who);
        const before = t.health(who.victim);
        who.victim.applyDamage(damage, { cause, damagingEntity: cause === entityAttack ? friend : undefined });
        const did = before - t.health(who.victim);
        if (ago) await t.wait(ago);
        const losses = await click(t, who);
        t.log(message, did, losses);
        return { together: round(did + losses[0]), second: losses[3] };
    };
    for (const who of [cow, two]) {
        if (who === cow) victim.teleport(t.at(12.5, 0, 12.5));
        else cow.victim.teleport(t.at(12.5, 0, 12.5));
        const name = who === cow ? "a cow" : "a player";
        // A wolf bites and a goat rams, and the click only adds what it is stronger
        for (const [damage, cause, ago] of [[4, entityAttack, 4], [6, entityAttack, 4], [6, entityAttack, 9], [4, entityAttack, 11], [1, fireTick, 0], [3, magic, 2]]) {
            const { together, second } = await after(who, damage, cause, ago, `${name}, ${damage} by ${cause} ${ago} ticks ago`);
            t.near(together, ago > 10 ? damage + 7 : 7, 0.02, `${name}: ${damage} by ${cause} and the first cut`);
            t.near(second, 7, 0.02, `${name}: the second cut after ${damage} by ${cause}`);
        }
    }
    clothe(t, victim, IRON);
    const alone = (await fresh(t, two))[0];
    for (const [damage, ago] of [[4, 4], [6, 4], [6, 0]]) {
        const { together, second } = await after(two, damage, entityAttack, ago, `iron armor, ${damage}, ${ago} ticks ago`);
        t.near(together, alone, 0.05, `iron armor: ${damage} and the first cut`);
        t.near(second, alone, 0.05, `iron armor: the second cut after ${damage}`);
    }
    // What can't do more than that doesn't count as a hit
    full(victim);
    await t.wait(13);
    face(t, two);
    await t.wait(1);
    victim.applyDamage(8, { cause: entityAttack, damagingEntity: friend });
    await t.wait(4);
    const worn = wearOf(other(player));
    same(t, await click(t, two), {}, "a click after a stronger hit");
    t.equal(wearOf(other(player)), worn, "no second cut after it");
}, { ticks: 900 });

test("no second cut where players can't hurt each other", async (t) => {
    const player = t.player(0, 0, 0), victim = t.player(0, 0, 2);
    await t.wait(20);
    const two = { player, victim, x: 0, z: 0 };
    arm(t, player, KATANA, KATANA);
    world.gameRules.pvp = false;
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    same(t, await fresh(t, two), {}, "without PvP");
    world.gameRules.pvp = true;
    same(t, await fresh(t, two, 1), { 0: 7 }, "with PvP");
    world.gameRules.pvp = false;
    await t.wait(6);
    t.equal(healthOf(victim).currentValue, 13, "switched off before the second cut");
    world.gameRules.pvp = true;
    victim.setGameMode(GameMode.Creative);
    same(t, await fresh(t, two), {}, "somebody in creative mode");
    victim.setGameMode(GameMode.Survival);
    await t.wait(3);
    same(t, await fresh(t, two, 1), { 0: 7 }, "in survival mode");
    victim.setGameMode(GameMode.Creative);
    await t.wait(6);
    t.ok(healthOf(victim).currentValue >= 13, "creative mode before the second cut");
    t.equal(wearOf(other(player)), 0, "how much the other katana is worn");
}, { alone: true });

// What a click does to everybody else

/** Somebody with 50 health more than usual who can't walk away, so far from the player at (0.5, 0.5). The player looks at positive z. */
function place(t, type, x, z, y = 0) {
    let mob;
    // Young ones are smaller, and so they are further away
    do {
        mob?.remove();
        mob = t.dimension.spawnEntity(type, t.at(0.5 + x, y, 0.5 + z));
    } while (mob.hasComponent("minecraft:is_baby"));
    mob.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
    mob.addEffect("health_boost", 20000, { amplifier: 12, showParticles: false });
    return mob;
}
/** Puts everybody back to where they were, healthy and quiet. */
function restore(t, mobs) {
    for (const [mob, x, z, y = 0] of mobs) {
        mob.teleport(t.at(0.5 + x, y, 0.5 + z));
        mob.clearVelocity();
        mob.extinguishFire();
        full(mob);
    }
}
const COW = `${M}cow`;
/** What somebody loses who only gets the small sweep, the second cut or the third one. */
const SWEPT = { 0: 1 }, SECOND = { 3: 7 }, THIRD = { 6: 7 };
/** A player with two katanas and a cow in front. */
async function crowd(t) {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    // It stands on the corner of the block until then
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
    arm(t, player, KATANA, KATANA);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    return { player, cow: place(t, COW, 0, 2) };
}
/** Clicks on the first of these as soon as all of them can be hurt again, and tells what each one loses. */
async function strikeAll(t, player, mobs, { step = 1, ticks = 9, wait = 13, before = () => {}, act = () => {} } = {}) {
    restore(t, mobs);
    await t.wait(wait);
    restore(t, mobs);
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
    next(player, step);
    await t.wait(1);
    before();
    return watch(t, mobs.map(([mob]) => mob), ticks, () => {
        player.attackEntity(mobs[0][0]);
        act();
    });
}
const wornBoth = (t, player) => [wearOf(t.held(player)), wearOf(other(player))];
/** How much somebody has lost. */
/** Some monsters come with armor. */
const bare = (mob) => { for (const slot of ["head", "chest", "legs", "feet"]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`); };
const lossOf = (mob) => round(healthOf(mob).effectiveMax - healthOf(mob).currentValue);

test("one swing, two cuts and three cuts among 1, 2, 3, 6 and 30", async (t) => {
    const { player, cow } = await crowd(t);
    // From the nearest one to the one that is furthest away. The first three are so near that the small sweep gets there
    const places = [[1.3, 2], [-1.3, 2.2], [0.2, 2.9], [1.5, 2.9], [-1.5, 3]];
    for (let i = 0; i < 24; i++) places.push([-3 + i % 8 * 0.85, 3.4 + Math.floor(i / 8) * 0.4]);
    const all = [[cow, 0, 2], ...places.map(([x, z]) => [undefined, x, z])];
    let worn = [0, 0], there = 1;
    for (const count of [1, 2, 3, 6, 30]) {
        for (; there < count; there++) all[there][0] = place(t, COW, all[there][1], all[there][2]);
        await t.wait(2);
        const mobs = all.slice(0, count), rest = (...some) => mobs.map((_, i) => some[i] ?? NOTHING);
        // Only those within three blocks of the player get the small sweep, and within one of the cow that is hit
        const swept = mobs.map(([, x, z], i) => i === 0 ? SWING : Math.hypot(x, z) < 3 && Math.abs(x) < 1.9 && z - 2 < 1.9 ? SWEPT : NOTHING);
        const hurts = [], hook = world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => void hurts.push(hurtEntity.id)), here = new Set(mobs.map(([mob]) => mob.id));
        for (const [step, expected] of [[0, swept], [1, count === 1 ? [TWO] : rest(SWING, SECOND)], [2, count === 1 ? [THREE] : count === 2 ? [{ 0: 7, 6: 7 }, SECOND] : rest(SWING, SECOND, THIRD)]]) {
            hurts.length = 0;
            const losses = await strikeAll(t, player, mobs, { step });
            t.log(count, step, losses.map(sum).join());
            // Thirty of them push each other around, so that another one can be the nearest at the next cut
            const sorted = (list) => count < 30 ? list : [list[0], ...list.slice(1).map((one) => JSON.stringify(one)).sort()];
            same(t, sorted(losses), sorted(expected), `${count} of them, step ${step}`);
            const struck = new Set(mobs.filter((_, i) => sum(losses[i])).map(([mob]) => mob.id));
            t.ok(hurts.every((id) => struck.has(id) || !here.has(id)), `nobody else is hurt at all: ${count} of them, step ${step}`);
        }
        world.beforeEvents.entityHurt.unsubscribe(hook);
        const now = wornBoth(t, player);
        same(t, [now[0] - worn[0], now[1] - worn[1]], [4, 2], "how much the three clicks wear the katanas");
        worn = now;
    }
}, { ticks: 900 });

test("three clicks on three of them", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.3, 2), 1.3, 2], [place(t, COW, -1.3, 2.2), -1.3, 2.2]];
    /** Clicks every ten ticks. They are put back each time. */
    const clickOn = async (times, count, target = (_) => 0) => {
        const mobs = all.slice(0, count), lost = mobs.map(() => 0);
        await t.wait(35);
        for (let i = 0; i < times; i++) {
            restore(t, mobs);
            player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
            await t.wait(1);
            (await watch(t, mobs.map(([mob]) => mob), 9, () => player.attackEntity(mobs[target(i)][0]))).forEach((losses, k) => { lost[k] += sum(losses); });
        }
        return lost.map(round);
    };
    same(t, await clickOn(3, 3), [21, 15, 8], "three clicks on three of them");
    same(t, wornBoth(t, player), [4, 2], "how much that wears the katanas");
    const found = {};
    for (const [name, main, off] of [["two katanas", KATANA, KATANA], ["one katana", KATANA], ["an iron sword", SWORD], ["a netherite sword", NETHERITE]]) {
        arm(t, player, main, off);
        // The cows that aren't there stand far away
        found[name] = [];
        for (const count of [1, 2, 3]) {
            all.slice(count).forEach(([mob], i) => mob.teleport(t.at(10 + 3 * i, 0, 10)));
            found[name].push(await clickOn(10, count));
        }
    }
    t.log("ten clicks on 1, 2 and 3", found);
    same(t, found["two katanas"], [[133], [91, 46], [70, 46, 25]], "ten clicks of two katanas");
    for (const name of ["one katana", "an iron sword"]) same(t, found[name], [[70], [70, 0], [70, 0, 0]], `ten clicks of ${name}`);
    same(t, found["a netherite sword"], [[90], [90, 0], [90, 0, 0]], "ten clicks of a netherite sword");
    // Who was just cut gets all of the next click
    arm(t, player, KATANA, KATANA);
    const turning = await clickOn(10, 3, (i) => i % 3);
    t.log("ten clicks on one after the other", turning);
    t.near(turning.reduce((a, b) => a + b), 19 * 7 + 4 * 2, 0.05, "ten clicks on one after the other");
}, { ticks: 2300 });

test("how far they are pushed", async (t) => {
    const { player, cow } = await crowd(t), HUSK = `${M}husk`, far = {};
    cow.remove();
    const DOUBLE = [KATANA, KATANA], sharp = (level) => made(KATANA, { knockback: level });
    // How far and how high they fly: the one that is clicked on, and one beside
    for (const type of [HUSK, `${M}zombie`, `${M}spider`, "player"]) {
        const pair = [[0, 2], [1.4, 1.8]].map(([x, z]) => {
            const mob = type === "player" ? t.player(x, 0, z) : place(t, type, x, z);
            mob.addEffect("fire_resistance", 20000, { showParticles: false });
            return [mob, x, z];
        });
        const found = far[type.replace(M, "")] = {};
        for (const [name, hands, step, runs] of [
            ["iron sword", [SWORD], 0], ["one katana", [KATANA], 0], ["swing", DOUBLE, 0], ["two cuts", DOUBLE, 1], ["three cuts", DOUBLE, 2],
            ["sword running", [SWORD], 0, true], ["swing running", DOUBLE, 0, true],
            ["sword knockback 2", [made(SWORD, { knockback: 2 })], 0], ["swing knockback 2", [sharp(2), sharp(2)], 0],
        ]) {
            arm(t, player, ...hands);
            let high = 0;
            const flew = () => pair.map(([mob, x, z]) => { const now = t.relative(mob.location); return round(Math.hypot(now.x - 0.5 - x, now.z - 0.5 - z)); });
            const look = system.runInterval(() => { high = Math.max(high, t.relative(pair[0][0].location).y); });
            let soon = 0;
            await strikeAll(t, player, pair, { step, ticks: 20, before: () => { high = 0; player.isSprinting = runs === true; }, act: () => system.runTimeout(() => { [soon] = flew(); }, 2) });
            system.clearRun(look);
            player.isSprinting = false;
            const [clicked, beside] = flew();
            found[name] = { soon, clicked, beside, high: round(high) };
        }
        t.log(type, found);
        pair.forEach(([mob]) => type === "player" ? mob.disconnect() : mob.remove());
        await t.wait(5);
    }
    for (const [type, found] of Object.entries(far)) {
        const sword = found["iron sword"];
        t.near(sword.soon, 0.61, 0.04, `an iron sword and a ${type}, two ticks later`);
        for (const name of ["swing", "two cuts", "three cuts"]) t.near(found[name].soon, 0.2, 0.03, `${name} on a ${type}, two ticks later`);
        // An angry spider leaps back by itself
        if (type === "spider") continue;
        t.near(found["one katana"].clicked, sword.clicked, 0.1, `one katana pushes a ${type} like an iron sword`);
        t.ok(sword.clicked > 1.7 && sword.high > 1, `an iron sword and a ${type}: ${JSON.stringify(sword)}`);
        for (const name of ["swing", "two cuts", "three cuts"]) {
            t.near(found[name].clicked, 0.5, 0.15, `${name} on a ${type}`);
            t.near(found[name].beside, 0.5, 0.15, `${name} and a ${type} beside`);
            t.ok(found[name].high < 0.3, `how high a ${type} flies: ${found[name].high}`);
        }
        t.ok(found["swing running"].clicked > 0.6 && found["swing running"].clicked < found["sword running"].clicked * 0.45, `running at a ${type}: ${found["swing running"].clicked}`);
        t.ok(found["swing knockback 2"].clicked > found["sword knockback 2"].clicked - sword.clicked, `knockback on a ${type}: ${found["swing knockback 2"].clicked}`);
    }

    const away = (mob) => {
        const { center, extent } = mob.getAABB(), eyes = player.getHeadLocation();
        return round(Math.hypot(Math.max(Math.abs(center.x - eyes.x) - extent.x, 0), Math.max(Math.abs(center.z - eyes.z) - extent.z, 0)));
    };
    // Ten clicks at full speed on those who come closer as always
    arm(t, player, ...DOUBLE);
    for (const count of [1, 3]) {
        const husks = [[0, 2], [1.3, 2], [-1.3, 2]].slice(0, count).map(([x, z]) => {
            const mob = t.dimension.spawnEntity(HUSK, t.at(0.5 + x, 0, 0.5 + z));
            bare(mob);
            mob.addEffect("health_boost", 20000, { amplifier: 12, showParticles: false });
            return mob;
        });
        await t.wait(20);
        husks.forEach((mob, i) => mob.teleport(t.at(0.5 + [0, 1.3, -1.3][i], 0, 2.5)));
        next(player, 0);
        await t.wait(1);
        const seen = [], lost = husks.map(() => 0);
        // Their own hits push the player, who shall stand still here
        const stay = () => player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        for (let i = 0; i < 10; i++) {
            husks.forEach(full);
            stay();
            seen.push(away(husks[0]));
            player.attackEntity(husks[0]);
            await t.wait(10);
            husks.forEach((mob, k) => { lost[k] += lossOf(mob); });
        }
        stay();
        const end = husks.map(away);
        t.log("ten clicks on a husk that walks", { count, seen, end, lost: lost.map(round) });
        t.ok(seen.every((n) => n < 3) && end.every((n) => n < 3), `all of them stay in reach: ${[...seen, "and", ...end]}`);
        // A husk has a little armor of its own
        if (count === 1) t.near(lost[0], 19 * 6.888, 0.1, "all 19 hits");
        husks.forEach((mob) => mob.remove());
        await t.wait(5);
    }
    // And on those who can't walk
    const stuck = [[0, 1.2], [1.1, 1.4], [-1.1, 1.4]].map(([x, z]) => place(t, HUSK, x, z));
    stuck.forEach(bare);
    await t.wait(3);
    next(player, 0);
    await t.wait(1);
    const way = [];
    let lost = 0;
    for (let i = 0; i < 10; i++) {
        stuck.forEach(full);
        player.attackEntity(stuck[0]);
        await t.wait(10);
        way.push(stuck.map(away));
        lost += lossOf(stuck[0]);
    }
    t.log("ten clicks on husks that can't walk", way, round(lost));
    t.ok(way.flat().every((n) => n < 2.95), `they stay in reach too: ${JSON.stringify(way)}`);
    t.ok(way[0][0] > 1.2 && way.at(-1)[0] > 2.5, "but they are pushed");
    stuck.forEach((mob) => mob.remove());
    // Nothing moves the heavy ones, and the pattern goes on
    const golem = place(t, `${M}iron_golem`, 0, 2.5);
    await t.wait(3);
    const [cuts] = await strikeAll(t, player, [[golem, 0, 2.5]], { step: 1 });
    same(t, cuts, SWING, "a click on an iron golem");
    t.near(t.relative(golem.location).z, 3, 0.02, "where the golem is");
    golem.remove();
}, { ticks: 2600 });

test("nobody else notices anything", async (t) => {
    const { player, cow } = await crowd(t), SPIDER = `${M}spider`;
    cow.remove();
    // None of them is in the way of the ones that fly back
    const places = [[0, 2], [1.5, 1.5], [-2.3, 1], [0, -1.8], [-1.9, 2.6]], all = places.map(([x, z]) => [place(t, SPIDER, x, z), x, z]);
    arm(t, player, made(KATANA, { fire_aspect: 2, knockback: 1 }), made(KATANA, { fire_aspect: 2, knockback: 1 }));
    const target = (mob) => mob.target?.id === player.id;
    t.log("angry before", all.map(([mob]) => target(mob)));
    // Two ticks after the hit of each one. A moment later the angry ones leap back
    const moved = [], look = ([mob, x, z], i) => { moved[i] = round(Math.hypot(mob.location.x - t.at(0.5 + x, 0, 0).x, mob.location.z - t.at(0, 0, 0.5 + z).z)); };
    const losses = await strikeAll(t, player, all, { act: () => all.forEach((one, i) => system.runTimeout(() => look(one, i), [2, 5][i] ?? 7)) });
    const burning = all.map(([mob]) => mob.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0);
    t.log("spiders", { losses, moved, burning, angry: all.map(([mob]) => target(mob)) });
    all.forEach(([mob], i) => {
        const isHit = i < 2;
        t.equal(sum(losses[i]) > 6, isHit, `whether number ${i} is hurt`);
        t.equal(moved[i] > 0.3, isHit, `whether number ${i} is pushed: ${moved[i]}`);
        t.equal(burning[i] > 0, isHit, `whether number ${i} burns`);
        if (!isHit) {
            t.equal(sum(losses[i]), 0, `what number ${i} loses`);
            t.ok(moved[i] < 0.1, `number ${i} stays where it is: ${moved[i]}`);
            t.ok(!target(mob), `number ${i} isn't angry`);
        }
    });
    // Those who were hit are
    t.ok(all.slice(0, 2).every(([mob]) => !mob.isValid || target(mob)), "the other two are angry");
});

test("who is next", async (t) => {
    const { player, cow } = await crowd(t), front = [cow, 0, 2], lone = place(t, COW, 0, 8);
    const edge = async (message, expected, [x, z, y], clicked = [cow, 1.5, 1.5]) => {
        const losses = await strikeAll(t, player, [clicked, [lone, x, z, y]]);
        t.log(message, losses);
        same(t, losses, expected ? [SWING, SECOND] : [TWO, NOTHING], message);
    };
    await edge("three blocks away", true, [0, 3.4]);
    await edge("a little more than three blocks", false, [0, 3.6]);
    await edge("a quarter turn to the left", true, [2, 0.1], front);
    await edge("a little further to the left", false, [2, -0.1], front);
    await edge("a quarter turn to the right", true, [-2, 0.1], front);
    await edge("a little further to the right", false, [-2, -0.1], front);
    await edge("behind the player", false, [0, -1.6], front);
    // Blocks between x = 1 and 2, and the cow behind them
    t.fill(1, 0, 0, 1, 2, 3, "minecraft:stone");
    await edge("behind a wall", false, [2.2, 1], front);
    t.fill(1, 1, 0, 1, 2, 3, "minecraft:air");
    await edge("behind a low wall", true, [2.2, 1], front);
    t.fill(1, 0, 0, 1, 0, 3, "minecraft:grass_block");
    t.fill(1, 1, 0, 1, 1, 3, "minecraft:short_grass");
    await edge("behind grass", true, [2.2, 1], front);
    t.fill(1, 0, 0, 1, 2, 3, "minecraft:air");
    t.set(1, 0, 0, "minecraft:glass");
    t.set(1, 1, 0, "minecraft:glass");
    await edge("half behind a corner of glass", true, [2, 1.8], front);
    t.fill(1, 0, 0, 1, 1, 0, "minecraft:air");
    // A floor between them
    t.fill(1, 2, 0, 3, 2, 2, "minecraft:stone");
    await edge("upstairs", false, [1.7, 1, 3], front);
    t.fill(1, 2, 0, 3, 2, 2, "minecraft:air");

    // The nearest one comes first, wherever the player looks, and the ones behind or beyond a wall don't count
    const others = [[2.1, 1.3], [-1.5, 1.5], [0, -1.6], [1.4, 2.5]].map(([x, z]) => [place(t, COW, x, z), x, z]);
    lone.teleport(t.at(12, 0, 12));
    same(t, await strikeAll(t, player, [front, ...others], { step: 2 }), [SWING, THIRD, SECOND, NOTHING, NOTHING], "three cuts among four others");
    t.fill(-1, 0, 0, -1, 2, 3, "minecraft:stone");
    others[1][0].teleport(t.at(-1.5, 0, 2));
    others[1][1] = -2;
    others[2][0].teleport(t.at(12, 0, 15));
    same(t, await strikeAll(t, player, [front, ...others.filter((_, i) => i !== 2)], { step: 2 }), [SWING, SECOND, NOTHING, THIRD], "the nearest one is behind a wall");
}, { ticks: 1100 });

test("it counts who is there at the moment of the cut", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.5, 1.5), 1.5, 1.5]], [, [beside]] = all, far = place(t, COW, 0, 9);
    const move = (mob, x, z) => () => { mob.teleport(t.at(0.5 + x, 0, 0.5 + z)); mob.clearVelocity(); };
    const cuts = async (message, expected, things, options = { step: 2 }) => {
        move(far, 0, 9)();
        full(far);
        const losses = await strikeAll(t, player, all, { ...options, act: () => things.forEach(([tick, thing]) => system.runTimeout(thing, tick)) });
        t.log(message, losses, lossOf(far));
        same(t, [...losses, lossOf(far)], expected, message);
    };
    await cuts("two of them", [{ 0: 7, 6: 7 }, SECOND, 0], []);
    await cuts("the first one is a step back", [{ 0: 7, 6: 7 }, SECOND, 0], [[4, move(cow, 0, 4.7)]]);
    await cuts("the first one is far away", [SWING, { 3: 7, 6: 7 }, 0], [[4, move(cow, 0, 7)]]);
    await cuts("the second one is far away", [{ 0: 7, 3: 7, 6: 7 }, NOTHING, 0], [[1, move(beside, 5, 7)]]);
    await cuts("the first one is behind the player", [{ 0: 7, 6: 7 }, SECOND, 0], [[4, move(cow, 0, -1.5)]]);
    await cuts("somebody comes", [SWING, SECOND, 7], [[4, move(far, -1.5, 1.8)]]);
    const worn = wornBoth(t, player);
    await cuts("all of them are far away", [SWING, NOTHING, 0], [[1, move(cow, 0, 7)], [1, move(beside, 5, 7)]]);
    same(t, wornBoth(t, player), [worn[0] + 1, worn[1]], "cuts through the air wear nothing");
    await cuts("the first one dies from something else", [{ 0: 7, 4: 55 }, { 3: 7, 6: 7 }, 0], [[4, () => cow.kill()]]);
}, { ticks: 400 });

test("some die from a cut before the next one", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.5, 1.5), 1.5, 1.5], [place(t, COW, -1.7, 1.7), -1.7, 1.7]];
    const weak = (...mobs) => ({ step: 2, before: () => mobs.forEach((mob) => healthOf(mob).setCurrentValue(5)) });
    same(t, await strikeAll(t, player, all, weak(cow)), [{ 0: 5 }, SECOND, THIRD], "the one that was clicked on dies at once");
    await t.wait(25);
    all[0][0] = place(t, COW, 0, 2);
    all[2][0].teleport(t.at(12, 0, 12));
    same(t, await strikeAll(t, player, all.slice(0, 2), weak(all[1][0])), [{ 0: 7, 6: 7 }, { 3: 5 }], "the second one dies, and the third one is far away");
    await t.wait(25);
    all[1][0] = place(t, COW, 1.5, 1.5);
    same(t, await strikeAll(t, player, all.slice(0, 2), weak(all[0][0])), [{ 0: 5 }, { 3: 7, 6: 7 }], "only one is left for both of the other cuts");
    await t.wait(25);
    all[0][0] = place(t, COW, 0, 2);
    const worn = wornBoth(t, player);
    same(t, await strikeAll(t, player, all.slice(0, 2), weak(all[0][0], all[1][0])), [{ 0: 5 }, { 3: 5 }], "both of them die");
    same(t, wornBoth(t, player), worn.map((n) => n + 1), "nobody is left for the third cut");
    await t.wait(25);
    all[0][0] = place(t, COW, 0, 2);
    same(t, await strikeAll(t, player, all.slice(0, 1), { ...weak(all[0][0]), step: 1 }), [{ 0: 5 }], "nobody is left for the second cut");
    // The pattern goes on all the same
    const last = place(t, COW, 0, 2);
    await t.wait(2);
    full(last);
    player.attackEntity(last);
    await t.wait(7);
    t.equal(lossOf(last), 21, "three cuts come after two");
    last.remove();

    // The small slimes come out of the dead one later
    await t.wait(20);
    let slime;
    // They come in three sizes, and the smallest ones leave nothing
    do {
        slime?.remove();
        slime = place(t, `${M}slime`, 0, 2.2);
        await t.wait(3);
        slime.triggerEvent("minecraft:entity_spawned");
        await t.wait(3);
    } while (slime.getAABB().extent.x < 0.4);
    await t.wait(10);
    healthOf(slime).setCurrentValue(3);
    next(player, 2);
    await t.wait(1);
    player.attackEntity(slime);
    const struck = new Set(), hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity }) => struck.add(hurtEntity.id));
    await t.wait(40);
    world.afterEvents.entityHurt.unsubscribe(hook);
    const small = t.entities(`${M}slime`).filter((one) => one.id !== slime.id);
    t.log("small slimes", small.length);
    t.ok(small.length > 1, "there are small slimes");
    t.ok(!small.some((one) => struck.has(one.id)), "nobody hits them");
    t.entities("minecraft:slime").forEach((one) => one.remove());

    // What the dead ones leave. The first two die from the first katana and from the other one
    const beef = {};
    for (const [name, main, off] of [["plain", {}, {}], ["looting", { looting: 3 }, { looting: 3 }]]) {
        t.entities("minecraft:item").forEach((item) => item.remove());
        player.runCommand("clear @s beef");
        arm(t, player, made(KATANA, main), made(KATANA, off));
        for (let i = 0; i < 12; i++) {
            const mobs = [[0, 2], [1.5, 1.5], [-1.7, 1.7]].map(([x, z]) => [place(t, COW, x, z), x, z]);
            const lost = await strikeAll(t, player, mobs, { ...weak(...mobs.map(([mob]) => mob)), wait: 2, ticks: 7 });
            // The dead ones of the last round still push them around, so that any of them can be the nearest
            same(t, [lost[0], ...lost.slice(1).sort((a, b) => Number(Object.keys(a)[0]) - Number(Object.keys(b)[0]))], [{ 0: 5 }, { 3: 5 }, { 6: 5 }], "three cows, one after the other");
        }
        await t.wait(25);
        beef[name] = t.dropped(`${M}beef`) + t.carried(player, `${M}beef`);
    }
    t.log("beef of 36 cows", beef);
    t.ok(beef.looting > beef.plain * 1.3, "looting for all of them");
}, { ticks: 1100 });

test("whom a click spares", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 12), front = [cow, 0, 2];
    await t.wait(10);
    const tame = (mob, who = friend) => mob.getComponent("minecraft:tameable").tame(who), PLACES = [[1.6, 1.8], [-1.6, 1.8]];
    const leash = (mob) => mob.getComponent("minecraft:leashable").leashTo(friend);
    // Some of them push the player away, and a tame wolf helps its owner
    const stay = () => { for (const tick of [1, 2, 3, 4, 5]) system.runTimeout(() => player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } }), tick); };
    let others = [];
    const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource: { cause, damagingEntity } }) => {
        if (hurtEntity.id === cow.id && damagingEntity?.id !== player.id) others.push(`${damagingEntity?.typeId} ${cause} ${round(damage)}`);
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
    const around = async (isHit, ...kinds) => {
        others = [];
        const mobs = kinds.map(([type, prepare], i) => [place(t, type, ...PLACES[i]), ...PLACES[i], type, prepare]);
        await t.wait(3);
        for (const [mob, , , , prepare] of mobs) {
            mob.addEffect("weakness", 20000, { amplifier: 200, showParticles: false });
            prepare?.(mob);
        }
        await t.wait(2);
        const all = [front, ...mobs.map(([mob, x, z]) => [mob, x, z])], names = kinds.map(([type]) => type).join();
        const swing = await strikeAll(t, player, all, { step: 0, act: stay }), cuts = await strikeAll(t, player, all, { step: 2, act: stay });
        t.log(names, { swing, cuts });
        mobs.forEach(([mob, , , type], i) => {
            t.ok(mob.isValid, `${type} is still there`);
            t.ok(isHit ? swing[i + 1][0] > 0 && swing[i + 1][0] <= 1 : !swing[i + 1][0], `the small sweep on ${type}: ${JSON.stringify(swing[i + 1])}`);
            t.ok(isHit ? (cuts[i + 1][3] ?? cuts[i + 1][6]) > 1 : !cuts[i + 1][3] && !cuts[i + 1][6], `three cuts beside ${type} at ${JSON.stringify(t.relative(mob.location))}: ${JSON.stringify(cuts[i + 1])}`);
        });
        same(t, [swing[0], cuts[0]], [SWING, isHit ? SWING : THREE], `the cow beside ${names}, hurt by others: ${others.join()}`);
        mobs.forEach(([mob]) => mob.remove());
    };
    await around(false, [`${M}villager_v2`], [`${M}wandering_trader`]);
    await around(false, [`${M}iron_golem`], [`${M}snow_golem`]);
    await around(false, [`${M}copper_golem`], [`${Q}barista`]);
    await around(false, [`${M}wolf`, tame], [`${M}cat`, tame]);
    await around(false, [COW, leash], [`${M}wolf`, (mob) => tame(mob, player)]);
    await around(false, [`${M}horse`, (mob) => mob.getComponent("minecraft:tamemount").tameToPlayer(false, friend)], [`${M}parrot`, tame]);
    await around(true, [`${M}zombie_pigman`], [`${M}pig`]);
    await around(true, [`${M}panda`], [`${M}wolf`]);
    await around(true, [`${M}husk`], [`${M}polar_bear`]);
    await around(true, [`${M}goat`], [`${Q}iron_gremlin`]);
    await around(true, [`${M}zombie_villager_v2`], [`${Q}angry_red_mushling`]);
    // Things are not hit, but fall apart as soon as one clicks on them
    const things = ["armor_stand", "boat", "minecart", "ender_crystal"].map((name, i) => [t.dimension.spawnEntity(M + name, t.at(0.5 + [1.7, -1.7, 2.2, -2.2][i], 0, 0.5 + [1.9, 1.9, 0.5, 0.5][i])), name]);
    for (const [step, expected] of [[0, SWING], [1, TWO], [2, THREE]]) same(t, (await strikeAll(t, player, [front], { step }))[0], expected, "a cow among things");
    for (const [thing, name] of things) {
        t.ok(thing.isValid, `the ${name} is still there`);
        thing.remove();
    }
}, { ticks: 1500 });

let sent = -1;
/** Clicks like those of real players, which get here before anybody moves in a tick: in the next one. The game pushes whoever they hit, and the add-on hears of it afterwards. If the game does nothing with a click, it only tells about it, but it wears the katana all the same. Simulated players can't click twice within ten ticks. */
function send(t, ...clicks) {
    clicks.forEach((both) => both.forEach((one, i) => one.addTag(["katana_clicks", "katana_clicked"][i])));
    if (sent !== system.currentTick) clicks[0][0].runCommand("schedule delay add katana_click 1 append");
    sent = system.currentTick;
    system.run(() => {
        for (const [player, victim] of clicks) {
            player.removeTag("katana_clicks");
            if (!victim.isValid) continue;
            const katana = t.held(player), durability = katana?.getComponent("minecraft:durability");
            if (durability && durability.damage < durability.maxDurability) {
                durability.damage++;
                t.hold(player, katana);
            }
            victim.removeTag("katana_clicked");
            player.runCommand(`scriptevent quality_of_life:katana_click ${victim.id}`);
        }
    });
}

test("clicks that lose a tick or two on their way", async (t) => {
    const two = await pair(t, `${M}cow`, 59), { player, victim } = two;
    /** Clicks with so many ticks in between, and what they do within 100 ticks: how much in how many hits, and how much both katanas are worn. */
    const clicksAt = async (gaps) => {
        arm(t, player, KATANA, KATANA);
        full(victim);
        stand(t, two);
        await t.wait(35);
        stand(t, two);
        const [losses] = await watch(t, [victim], 100, async () => {
            for (const gap of gaps) {
                stand(t, two);
                send(t, [player, victim]);
                await t.wait(gap);
            }
        });
        const worn = wornBoth(t, player);
        await t.wait(9);
        return { lost: sum(losses), hits: Object.keys(losses).length, worn, losses };
    };
    const TEN = { lost: 133, hits: 19, worn: [13, 6] };
    for (const [name, gaps] of [["every ten ticks", Array(10).fill(10)], ["some are faster on their way than others", [9, 11, 10, 9, 11, 8, 12, 9, 10, 11]], ["others", [8, 10, 12, 10, 8, 12, 10, 8, 11, 11]]]) {
        const { losses, ...found } = await clicksAt(gaps);
        t.log(name, found, losses);
        same(t, found, TEN, name);
    }
    // Nobody gets more than that, however fast they click and whatever their game says
    for (const gap of [1, 2, 3, 4, 5, 6, 7, 8, 9]) {
        const { losses, ...found } = await clicksAt(Array(Math.ceil(100 / gap)).fill(gap));
        t.log("every", gap, found);
        t.ok(found.lost <= TEN.lost && found.hits <= TEN.hits && found.lost >= TEN.lost * 0.45, `a click every ${gap} ticks does ${found.lost} with ${found.hits} hits`);
        // The game wears the first one with each click, and the add-on only adds the third cuts
        const thirds = found.worn[0] - Math.ceil(100 / gap);
        t.ok(thirds >= 1 && thirds <= 3, `a click every ${gap} ticks wears the first katana by ${found.worn[0]}`);
    }
    // And there are no more cuts with two of them in turns
    const second = place(t, COW, 1.5, 1.5);
    second.addEffect("health_boost", 20000, { amplifier: 59, showParticles: false });
    for (const gap of [3, 4, 5, 7, 8, 9]) {
        arm(t, player, KATANA, KATANA);
        [victim, second].forEach(full);
        await t.wait(35);
        const losses = await watch(t, [victim, second], 100, async () => {
            for (let i = 0; i < 100 / gap; i++) {
                second.teleport(t.at(2, 0, 2));
                stand(t, two);
                send(t, [player, i % 2 ? second : victim]);
                await t.wait(gap);
            }
        });
        t.log("in turns every", gap, "cuts of the other katana:", wearOf(other(player)), losses);
        t.ok(wearOf(other(player)) <= TEN.worn[1], `two in turns every ${gap} ticks: ${wearOf(other(player))}`);
        await t.wait(9);
    }
    // A cut that comes in the same tick as a click on the one that it hits
    [victim, second].forEach(full);
    second.teleport(t.at(2, 0, 2));
    stand(t, two);
    await t.wait(35);
    next(player, 1);
    await t.wait(1);
    const [, both] = await watch(t, [victim, second], 9, () => {
        send(t, [player, victim]);
        system.runTimeout(() => send(t, [player, second]), 3);
    });
    same(t, both, { 4: 14 }, "a cut and a click at once");
    second.remove();
    // A click that has to wait is one of the main hand, with everything that its katana can do
    const clicksTwice = async (between = () => {}) => {
        full(victim);
        stand(t, two);
        await t.wait(35);
        next(player, 0);
        stand(t, two);
        await t.wait(1);
        player.attackEntity(victim);
        await t.wait(7);
        victim.extinguishFire();
        stand(t, two);
        // It comes 8 ticks after the first one
        const [losses] = await watch(t, [victim], 9, () => {
            send(t, [player, victim]);
            system.runTimeout(between, 2);
        });
        return losses;
    };
    arm(t, player, made(KATANA, { sharpness: 5, fire_aspect: 1 }), KATANA);
    const late = await clicksTwice();
    t.log("two ticks too early", late, wornBoth(t, player));
    same(t, late, { 3: 13, 6: 7 }, "two cuts, two ticks later");
    same(t, wornBoth(t, player), [2, 1], "how much they wear the katanas");
    t.ok(victim.hasComponent("minecraft:onfire"), "the first one burns");
    victim.extinguishFire();
    // Nobody hits with a katana that is gone by then, or somebody who is
    arm(t, player, KATANA, KATANA);
    same(t, await clicksTwice(() => { player.selectedSlotIndex = 3; }), NOTHING, "another slot");
    player.selectedSlotIndex = 0;
    same(t, await clicksTwice(() => arm(t, player, KATANA)), NOTHING, "the other katana is put away");
    arm(t, player, KATANA, KATANA);
    same(t, await clicksTwice(() => victim.teleport(t.at(0.5, 0, 8.5))), NOTHING, "the cow is far away");
    same(t, Object.keys(await clicksTwice()), ["3", "6"], "and nothing of that");
}, { ticks: 4200 });

test("the arms do what the clicks do, also from far away", async (t) => {
    const two = await pair(t, `${M}cow`, 59), { player, victim } = two, told = [];
    arm(t, player, KATANA, KATANA);
    listen(t, player, "katana", ({ move, next: then }) => told.push({ move, then: then?.split(".").pop(), tick: system.currentTick }));
    const TEN = Array(10).fill(10), LOSE = [2, 0, 1, 2, 0, 0, 2, 1, 0, 2, 0, 1];
    // gaps: how long the player waits after each click. up: how long the click needs to the server. down: how long the player's game needs to hear of something
    for (const [name, gaps, up, down] of [
        ["every ten ticks", TEN, () => 1, 0], ["further away", TEN, () => 2, 1], ["some lose a tick or two", TEN, (i) => 1 + LOSE[i], 0], ["further away, and some lose a tick or two", TEN, (i) => 1 + LOSE[i], 1],
        ["with long pauses", [29, 10, 34, 10, 29, 10, 10, 35, 10, 10], (i) => 1 + LOSE[i] / 2, 1],
    ]) {
        stand(t, two);
        await t.wait(45);
        told.length = 0;
        const clicks = [], arrivals = new Map(), start = system.currentTick;
        let ready = "swing", heard = 0, time = 0;
        gaps.forEach((gap, i) => {
            clicks.push({ at: time });
            arrivals.set(time + Math.round(up(i)), i);
            time += gap;
        });
        for (let now = 0; now < time + 12; now++) {
            for (; heard < told.length && told[heard].tick - start + down <= now; heard++) if (told[heard].move.startsWith("ready")) ready = told[heard].then;
            const click = clicks.find(({ at }) => at === now);
            if (click) {
                click.saw = ready ?? "nothing";
                ready = undefined;
            }
            if (arrivals.has(now + 1)) {
                clicks[arrivals.get(now + 1)].came = system.currentTick + 1;
                full(victim);
                send(t, [player, victim]);
            }
            if (now % 5 === 4) stand(t, two);
            await t.wait(1);
        }
        for (const click of clicks) click.was = told.find((one) => one.move.endsWith("_late") && one.tick >= click.came && one.tick <= click.came + 3)?.move.replace("_late", "") ?? "nothing";
        const result = clicks.map(({ at, saw, was }) => `${at} ${saw}${saw === was ? "" : ` but ${was}`}`);
        t.log(name, result);
        t.ok(result.every((one) => !one.includes("but")), `${name}: ${result}`);
        t.equal(clicks.filter(({ was }) => was === "swing").length, 4, `how many swings: ${name}`);
    }
}, { ticks: 1400 });

test("clicks that come too early push nobody away", async (t) => {
    const GAPS = [1, 3, 5, 7, 8, 10], fights = GAPS.map((gap, i) => ({ gap, x: 12 * i - 30, player: t.player(12 * i - 30, 0, 0) }));
    await t.wait(10);
    for (const { player } of fights) player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    for (const [type, name, ...hands] of [...["husk", "zombie", "spider", "cow", "player"].map((type) => [type, "two katanas", KATANA, KATANA]), ["husk", "an iron sword", SWORD]]) for (const runs of [false, true]) {
        for (const one of fights) {
            const { player, x } = one;
            player.teleport(t.at(x + 0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
            arm(t, player, ...hands);
            one.mob = type === "player" ? t.player(x, 0, 2) : place(t, M + type, x, 2);
            for (const [effect, amplifier] of [["weakness", 10], ["fire_resistance", 0], ["health_boost", 59]]) one.mob.addEffect(effect, 20000, { amplifier, showParticles: false });
            if (["husk", "zombie"].includes(type)) bare(one.mob);
            Object.assign(one, { far: 0, high: 0, away: 0 });
        }
        await t.wait(20);
        for (const one of fights) {
            one.mob.teleport(t.at(one.x + 0.5, 0, 2.5));
            full(one.mob);
            one.health = healthOf(one.mob).currentValue;
        }
        for (let tick = 0; tick < 60; tick++) {
            const clicks = [];
            for (const one of fights) {
                const { player, mob, gap, x } = one, health = healthOf(mob).currentValue;
                player.isSprinting = runs;
                if (tick % gap === 0) clicks.push([player, mob]);
                // Right after a hit the add-on hasn't heard of it yet
                const isHit = health < one.health;
                one.health = health;
                if (isHit) continue;
                const at = t.relative(mob.location), { center, extent } = mob.getAABB(), eyes = player.getHeadLocation();
                one.far = Math.max(one.far, Math.hypot(at.x - x - 0.5, at.z - 2.5));
                one.high = Math.max(one.high, at.y);
                one.away = Math.max(one.away, Math.hypot(...["x", "y", "z"].map((axis) => Math.max(Math.abs(center[axis] - eyes[axis]) - extent[axis], 0))));
            }
            if (clicks.length) send(t, ...clicks);
            await t.wait(1);
        }
        t.log(type, runs ? "running" : "standing", name, Object.fromEntries(fights.map(({ gap, far, high, away }) => [gap, `${round(far)} far, ${round(high)} high, ${round(away)} away`])));
        // An angry spider leaps by itself
        if (hands.length === 2 && type !== "spider") for (const { gap, high, away } of fights) t.ok(high < 0.3 && away < 3, `a ${type} that is clicked on every ${gap} ticks, ${runs ? "running" : "standing"}: ${round(away)} away, ${round(high)} high`);
        for (const { mob } of fights) type === "player" ? mob.disconnect() : mob.remove();
        await t.wait(3);
    }
}, { ticks: 1500 });

test("who clicks on a friend by mistake hits them once", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(4, 0, 4), OTHERS = [[cow, 1.8, 1.5]];
    await t.wait(10);
    /** @param {string} who whose it is then */
    const tame = (who) => (mob) => t.ok(mob.getComponent("minecraft:tameable").tame(who), `${mob.typeId} is tame`);
    const lead = (mob) => {
        mob.getComponent("minecraft:leashable").leashTo(friend);
        t.ok(mob.getComponent("minecraft:leashable").isLeashed, `${mob.typeId} is on a lead`);
    };
    const hurt = async (mob) => {
        // The game tells whom they are after
        for (let i = 0; i < 5 && mob.target?.id !== player.id; i++) {
            await strikeAll(t, player, [[mob, 0, 2]], { step: 0 });
            await t.until(() => mob.target?.id === player.id, 20, "").catch(() => {});
        }
        t.equal(mob.target?.id, player.id, `whom the ${mob.typeId} is after`);
    };
    const found = {}, wrong = [];
    for (const [name, type, prepare, isFriend = true, isPatient = true] of [
        ["a villager", `${M}villager_v2`], ["a wandering trader", `${M}wandering_trader`], ["a barista", `${Q}barista`],
        ["the own wolf", `${M}wolf`, tame(player)], ["the wolf of somebody else", `${M}wolf`, tame(friend), true, false], ["the own cat", `${M}cat`, tame(player)],
        ["the own goat", `${M}goat`, tame(player)], ["the goat of somebody else", `${M}goat`, tame(friend)],
        ["a tame horse", `${M}horse`, (mob) => mob.getComponent("minecraft:tamemount").tameToPlayer(false, player)],
        ["a cow on a lead", COW, lead],
        ["an iron golem", `${M}iron_golem`, undefined, true, false], ["a snow golem", `${M}snow_golem`], ["a copper golem", `${M}copper_golem`],
        ["an angry iron golem", `${M}iron_golem`, hurt, false], ["an angry wolf of somebody else", `${M}wolf`, async (mob) => { tame(friend)(mob); await hurt(mob); }, false],
        // Whoever fights with the player does that on a lead as well
        ["an angry iron golem on a lead", `${M}iron_golem`, async (mob) => { await hurt(mob); lead(mob); }, false],
        ["an angry polar bear on a lead", `${M}polar_bear`, async (mob) => { await hurt(mob); lead(mob); }, false],
        ["a cow", COW, undefined, false], ["a wild wolf", `${M}wolf`, undefined, false], ["a husk", `${M}husk`, undefined, false],
    ]) {
        cow.teleport(t.at(12, 0, 12));
        const mob = place(t, type, 0, 2), target = [mob, 0, 2];
        if (type === `${M}husk`) bare(mob);
        await t.wait(3);
        await prepare?.(mob);
        await t.wait(2);
        arm(t, player, KATANA, KATANA);
        const click = async (step, ...others) => {
            let isAfter;
            const all = await strikeAll(t, player, [target, ...others], { step, before: () => { isAfter = mob.target?.id === player.id; } });
            return { losses: all.map((losses) => Object.keys(losses).join()).join(" and "), isAfter };
        };
        found[name] = [await click(1), await click(2), await click(2, ...OTHERS)];
        const [first, second, beside] = found[name].map(({ losses }) => losses);
        // Some of them are after the player from the first click on
        const expected = !isFriend ? ["0,3", "0,3,6", "0,6 and 3"] : isPatient ? ["0", "0", "0 and 3,6"] : ["0", "0,3,6", "0,6 and 3"];
        if ([first, second, beside].join("; ") !== expected.join("; ") || !isPatient && !found[name][1].isAfter) wrong.push(name);
        mob.remove();
    }
    t.log("in which ticks somebody loses health from two cuts and three, and with a cow beside, and whether they are after the player", found);
    t.equal(wrong.join(), "", "who gets too much or too little");
}, { ticks: 2600 });

test("the small sweep of a swing", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(4, 0, 3), husk = place(t, `${M}husk`, -1.3, 1.9), all = [[cow, 0, 2], [place(t, COW, 1.4, 1.8), 1.4, 1.8], [husk, -1.3, 1.9]], [, [beside]] = all;
    await t.wait(2);
    bare(husk);
    const swing = async (message, expected, options) => {
        const losses = await strikeAll(t, player, all, { step: 0, ...options });
        t.log(message, losses);
        t.near(losses[2][0], expected[2] ?? 0.94, 0.07, `${message}: a husk has a little armor of its own`);
        same(t, losses.slice(0, 2), expected.slice(0, 2), message);
        return losses;
    };
    await swing("standing", [SWING, SWEPT]);
    same(t, wornBoth(t, player), [1, 0], "a swing wears the first katana by 1");
    const pushed = round(Math.hypot(beside.location.x - t.at(0.5, 0, 0).x, beside.location.z - t.at(0, 0, 0.5).z) - Math.hypot(1.4, 1.8));
    t.near(pushed, 0.5, 0.25, "a small push");
    await swing("running", [SWING, SWEPT], { before: () => { player.isSprinting = true; } });
    const far = [cow, beside].map((mob) => round(mob.location.z - t.at(0, 0, 0.5).z));
    player.isSprinting = false;
    t.log("how far a running player pushes them", far);
    t.ok(far[0] - 2 > pushed * 1.3, `the push of somebody who runs stays: ${far[0] - 2}`);
    // While falling
    restore(t, all);
    await t.wait(13);
    restore(t, all);
    player.teleport(t.at(0.5, 2, 0.5), { rotation: { x: 30, y: 0 } });
    next(player, 0);
    await t.wait(4);
    const falling = await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(cow));
    same(t, falling.slice(0, 2), [{ 0: 10.5 }, SWEPT], "a critical swing");
    // Enchantments belong to the one that is hit
    arm(t, player, made(KATANA, { sharpness: 5, fire_aspect: 2 }), KATANA);
    await swing("sharp and hot", [{ 0: 13 }, SWEPT], { ticks: 1 });
    t.ok(!beside.getComponent("minecraft:onfire") && cow.getComponent("minecraft:onfire"), "only the cow burns that was hit");
    arm(t, player, KATANA, KATANA);

    // How far it goes: a block to each side of the one that was hit, and three from the player
    const edge = async (message, isSwept, [x, z, y]) => {
        beside.teleport(t.at(12, 0, 12));
        husk.teleport(t.at(12, 0, 14));
        const lone = all[1][0], losses = await strikeAll(t, player, [[cow, 0, 1.6], [lone, x, z, y]], { step: 0 });
        t.log(message, losses);
        same(t, losses, [SWING, isSwept ? SWEPT : NOTHING], message);
    };
    await edge("a block beside", true, [1.85, 1.6]);
    await edge("more than a block beside", false, [2, 1.6]);
    await edge("nearly three blocks from the player", true, [0, 2.9]);
    await edge("more than three blocks from the player", false, [0, 3.1]);
    await edge("behind the player, but beside the cow", true, [1.2, -0.1]);

    // Nobody is protected by it from what comes next
    arm(t, friend, NETHERITE);
    for (const ago of [1, 5, 9]) {
        const losses = await strikeAll(t, player, all, { step: 0, ticks: 11, act: () => system.runTimeout(() => friend.attackEntity(beside), ago) });
        same(t, losses[1], { 0: 1, [ago]: 9 }, `somebody else hits ${ago} ticks after the sweep`);
    }
    // Who was just hurt gets none, and stays protected as they were
    const late = await strikeAll(t, player, all, { step: 0, ticks: 11, before: () => tap(friend, beside), act: () => system.runTimeout(() => tap(friend, beside), 2) });
    same(t, late[1], NOTHING, "the sweep on somebody who was just hurt");
    // Only the sweep of two katanas
    for (const [name, main, off] of [["one katana", KATANA], ["a katana in the other hand", SWORD, KATANA], ["an iron sword", SWORD]]) {
        arm(t, player, main, off);
        same(t, await strikeAll(t, player, all, { step: 0 }), [SWING, NOTHING, NOTHING], name);
    }
}, { ticks: 800 });

test("one katana alone is an iron sword", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.3, 1.8), 1.3, 1.8], [place(t, COW, -1.3, 1.8), -1.3, 1.8]];
    for (const [name, main, off] of [["one katana", KATANA], ["with a shield", KATANA, `${M}shield`], ["with a sword", KATANA, SWORD], ["only in the other hand", SWORD, KATANA]]) {
        arm(t, player, main, off);
        for (const step of [0, 1, 2]) same(t, await strikeAll(t, player, all, { step }), [SWING, NOTHING, NOTHING], `${name}, click ${step + 1}`);
        same(t, [wearOf(t.held(player)), wearOf(other(player)) ?? 0], [3, 0], `${name}: how much they are worn`);
    }
}, { ticks: 500 });

test("riders and mounts in reach", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 12);
    await t.wait(10);
    const ride = (mount, rider) => mount.getComponent("minecraft:rideable").addRider(rider);
    // Each of them counts for itself
    const spider = place(t, `${M}spider`, 1.9, 1), skeleton = place(t, `${M}skeleton`, 1.9, 1);
    await t.wait(2);
    bare(skeleton);
    // It would burn in the sun
    skeleton.addEffect("fire_resistance", 20000, { showParticles: false });
    full(skeleton);
    ride(spider, skeleton);
    const jockey = await strikeAll(t, player, [[cow, 0, 2], [spider, 1.9, 1]], { step: 2, ticks: 0 });
    await t.wait(9);
    t.log("a spider with a rider", jockey, [spider, skeleton].map(lossOf), lossOf(cow));
    same(t, lossOf(cow), 7, "one cut on the cow");
    for (const mob of [spider, skeleton]) {
        t.near(lossOf(mob), 7, 1, `one cut on a ${mob.typeId}`);
        mob.remove();
    }
    // The player's own mount, and somebody in the same boat
    const horse = place(t, `${M}horse`, 0, 0);
    await t.wait(2);
    horse.getComponent("minecraft:tamemount").tameToPlayer(false, player);
    ride(horse, player);
    for (const [step, expected] of [[0, SWING], [2, THREE]]) {
        await t.wait(15);
        full(cow);
        full(horse);
        cow.teleport(t.at(0.5, 0, 3));
        next(player, step);
        await t.wait(1);
        same(t, await watch(t, [cow, horse], 9, () => player.attackEntity(cow)), [expected, NOTHING], "on a horse");
    }
    horse.remove();
    const boat = t.spawn(`${M}boat`, 0, 0, 0);
    await t.wait(2);
    ride(boat, player);
    ride(boat, friend);
    await t.wait(15);
    t.equal(boat.getComponent("minecraft:rideable").getRiders().length, 2, "how many are in the boat");
    full(cow);
    cow.teleport(t.at(0.5, 0, 3));
    next(player, 2);
    await t.wait(1);
    same(t, await watch(t, [cow, friend], 9, () => player.attackEntity(cow)), [THREE, NOTHING], "in a boat");
    t.ok(boat.isValid, "the boat is still there");
});

test("other players get the second cut", async (t) => {
    const { player, cow } = await crowd(t), victim = t.player(0, 0, 8), stranger = t.player(4, 0, 2), front = [cow, 0, 2], beside = [victim, 1.3, 1.6];
    await t.wait(20);
    const losses = async (message, options) => {
        const both = await strikeAll(t, player, [front, beside], options);
        t.log(message, both[1]);
        t.ok(both[0][0] > 0, `${message}: the cow is hit`);
        return both[1];
    };
    same(t, await losses("without armor"), SECOND, "a player beside");
    same(t, await losses("a swing", { step: 0 }), SWEPT, "the small sweep on a player");
    clothe(t, victim, IRON);
    same(t, await losses("iron armor"), { 3: 3.78 }, "the second cut on iron armor");
    same(t, armorOf(victim).map(wearOf), [1, 1, 1, 1], "how much the armor is worn, as by any other hit");
    // The next click does as much as if nothing had been before
    const again = await losses("iron armor and another click", { ticks: 12, before: () => arm(t, stranger, SWORD), act: () => system.runTimeout(() => stranger.attackEntity(victim), 5) });
    same(t, again, { 3: 3.78, 5: 3.78 }, "somebody else hits two ticks after the cut");
    clothe(t, victim);
    // A cut and a click at once. A script does the click then, and none of the two gets in the way of the other
    restore(t, [front, beside]);
    await t.wait(35);
    restore(t, [front, beside]);
    next(player, 1);
    await t.wait(1);
    const [, atOnce] = await watch(t, [cow, victim], 9, () => {
        send(t, [player, cow]);
        system.runTimeout(() => send(t, [player, victim]), 3);
    });
    same(t, atOnce, { 4: 14 }, "a cut and a click at once");
    same(t, await losses("yellow hearts", { before: () => victim.addEffect("absorption", 400, { amplifier: 3 }) }), NOTHING, "no red hearts");
    t.near(await yellowLeft(t, victim), 9, 0.02, "what is left of the yellow ones");
    same(t, await losses("yellow hearts and a swing", { step: 0, before: () => victim.addEffect("absorption", 400, { amplifier: 3 }) }), NOTHING, "no red hearts from the sweep");
    t.near(await yellowLeft(t, victim), 15, 0.02, "what the sweep leaves of the yellow ones");
    arm(t, player, KATANA, made(KATANA, { sharpness: 5 }));
    same(t, await losses("a few yellow hearts", { before: () => victim.addEffect("absorption", 400, { amplifier: 1 }) }), { 3: 5 }, "what 13 do to 8 yellow hearts");
    victim.removeEffect("absorption");
    arm(t, player, KATANA, KATANA);
    for (const [red, left] of [[6, true], [20, false]]) {
        t.wear(victim, "Offhand", `${M}totem_of_undying`);
        await losses("a totem", { before: () => healthOf(victim).setCurrentValue(red) });
        t.equal(other(victim)?.typeId, left ? undefined : `${M}totem_of_undying`, `the totem of somebody with ${red} health`);
        t.ok(t.health(victim) > 0, "the player lives");
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
    }
    t.wear(victim, "Offhand", `${M}shield`);
    victim.isSneaking = true;
    await t.wait(20);
    same(t, await losses("a shield that is turned away", { before: () => victim.teleport(victim.location, { rotation: { x: 0, y: 0 } }) }), SECOND, "a shield that is turned away");
    // A hit wears a shield out by 1 more than it does, and a weak one not at all
    for (const [step, expected, worn] of [[1, SWING, 8], [0, SWING, 0]]) {
        t.wear(victim, "Offhand", `${M}shield`);
        restore(t, [front, beside]);
        victim.lookAtEntity(player);
        next(player, step);
        const before = wornBoth(t, player);
        await t.wait(13);
        same(t, await watch(t, [cow, victim], 9, () => player.attackEntity(cow)), [expected, NOTHING], `behind a shield, step ${step}`);
        t.equal(wearOf(other(victim)), worn, `how much the shield is worn, step ${step}`);
        same(t, wornBoth(t, player), [before[0] + 1, before[1]], "a blocked cut wears no katana");
    }
    victim.isSneaking = false;
    t.wear(victim, "Offhand", undefined);
    victim.setGameMode(GameMode.Creative);
    same(t, await losses("in creative mode"), NOTHING, "somebody in creative mode");
    victim.setGameMode(GameMode.Survival);
    clothe(t, victim, IRON, { thorns: 3 });
    player.removeEffect("resistance");
    const stung = [], sting = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource }) => { if (hurtEntity.id === player.id) stung.push(damageSource.cause); });
    for (let i = 0; i < 8; i++) {
        full(player);
        await losses("thorns");
    }
    world.afterEvents.entityHurt.unsubscribe(sting);
    t.log("thorns", stung);
    t.ok(stung.includes("thorns"), "thorns sting");
    clothe(t, victim);
    const died = [], hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
    await losses("with little health", { before: () => healthOf(victim).setCurrentValue(6) });
    world.afterEvents.entityDie.unsubscribe(hook);
    same(t, died, [entityAttack, player.name], "who killed somebody beside");
}, { ticks: 900 });

test("players in reach are safe without PvP", async (t) => {
    const { player, cow } = await crowd(t), victim = t.player(0, 0, 8), all = [[cow, 0, 2], [victim, 1.3, 1.6]];
    await t.wait(20);
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    world.gameRules.pvp = false;
    same(t, await strikeAll(t, player, all), [TWO, NOTHING], "two cuts without PvP");
    same(t, await strikeAll(t, player, all, { step: 0 }), [SWING, NOTHING], "a swing without PvP");
    world.gameRules.pvp = true;
    same(t, await strikeAll(t, player, all), [SWING, SECOND], "with PvP");
}, { alone: true });

test("each cut has the enchantments of its katana", async (t) => {
    const { player, cow } = await crowd(t), husk = place(t, `${M}husk`, 1.4, 1.5), bug = place(t, `${M}silverfish`, -1.3, 1.3);
    const all = [[cow, 0, 2], [husk, 1.4, 1.5], [bug, -1.3, 1.3]];
    await t.wait(2);
    bare(husk);
    const hit = (main, off, options) => {
        arm(t, player, made(KATANA, main), made(KATANA, off));
        return strikeAll(t, player, all, { step: 2, ...options });
    };
    const plain = await hit({}, {}), smite = await hit({}, { smite: 5 });
    t.log("the second cut on a husk", { plain, smite });
    same(t, [plain[0], plain[2], Object.keys(plain[1]).join()], [SWING, THIRD, "3"], "plain ones");
    t.near(smite[1][3] - plain[1][3], 12, 0.2, "smite 5 on a husk");
    const both = await hit({ bane_of_arthropods: 2 }, { sharpness: 5 });
    same(t, [both[0], both[2]], [SWING, { 6: 12 }], "bane of arthropods in the main hand, for the first and the third cut");
    t.near(both[1][3] - plain[1][3], 6, 0.2, "sharpness 5 in the other hand, for the second cut");
    const fires = () => [cow, husk, bug].map((mob) => mob.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0);
    await hit({ fire_aspect: 2 }, {}, { ticks: 7 });
    t.log("fire aspect of the first one", fires());
    t.near(fires()[0], 152, 4, "how long the cow burns");
    t.equal(fires()[1], 0, "the husk doesn't burn");
    t.near(fires()[2], 158, 4, "how long the silverfish burns");
    await hit({}, { fire_aspect: 1 }, { ticks: 7 });
    t.log("fire aspect of the other one", fires());
    t.near(fires()[1], 75, 4, "how long the husk burns");
    same(t, [fires()[0], fires()[2]], [0, 0], "nobody else burns");
    // They fly as far as from a click
    const far = all.map(([, x, z]) => Math.hypot(x, z));
    const pushed = async (main, off, options) => {
        await hit(main, off, { ...options, ticks: 16 });
        return all.map(([mob], i) => round(Math.hypot(mob.location.x - t.at(0.5, 0, 0).x, mob.location.z - t.at(0, 0, 0.5).z) - far[i]));
    };
    const click = {};
    for (const [name, enchantments, options] of [["plain", {}], ["knockback 1", { knockback: 1 }], ["knockback 2", { knockback: 2 }], ["running", {}, { before: () => { player.isSprinting = true; } }]]) {
        const found = click[name] = await pushed(enchantments, enchantments, options);
        player.isSprinting = false;
        t.log("pushed", name, found);
        for (const other of found.slice(1)) t.near(other, found[0], 0.15 + found[0] * 0.15, `how far the others fly: ${name}`);
    }
    const strong = await pushed({}, { knockback: 2 });
    t.log("pushed by the other katana", strong);
    t.near(strong[0], click.plain[0], 0.15, "the first cut of a plain katana");
    t.near(strong[1], click["knockback 2"][1], 0.3, "knockback of the other katana");
    // Falling
    arm(t, player, KATANA, KATANA);
    restore(t, all);
    await t.wait(13);
    restore(t, all);
    player.teleport(t.at(0.5, 2, 0.5), { rotation: { x: 30, y: 0 } });
    next(player, 2);
    await t.wait(4);
    const falling = await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(cow));
    t.log("falling", falling);
    same(t, [falling[0], falling[2], falling[1][3]], [{ 0: 10.5 }, THIRD, plain[1][3]], "only the first cut is a critical one");
}, { ticks: 800 });

test("big ones and bosses get the second cut", async (t) => {
    const two = await crowd(t), { player } = two;
    let { cow } = two;
    // Some of them kill it
    const newCow = () => {
        if (cow.isValid) cow.remove();
        cow = place(t, COW, 12, 12);
    };
    for (const [type, x, z] of [[`${M}ender_dragon`, 0, 9], [`${M}wither`, 1.9, 1.5], [`${M}ravager`, 2, 2], [`${M}ghast`, 0, 4.5], [`${M}warden`, 1.9, 1.5], [`${Q}ore_jock`, 1.9, 1.5], [LORD, 2.3, 2]]) {
        const mob = place(t, type, x, z);
        await t.wait(4);
        if (type === LORD) for (const [hook, number] of [["act", 0], ["next_spores", 100000], ["next_smash", 100000]]) mob.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
        if (type === `${M}wither`) await t.wait(230);
        // What a click on this one does. Some of them fly away in the meantime
        arm(t, player, KATANA, KATANA);
        // And a dragon throws the player back with its wings
        const there = () => {
            if (mob.isValid) mob.teleport(t.at(0.5 + x, 0, 0.5 + z));
            player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        };
        const back = { before: there, act: () => { for (const tick of [1, 2, 3, 4, 5]) system.runTimeout(there, tick); } };
        newCow();
        const [clicked] = await strikeAll(t, player, [[mob, x, z]], { ...back, step: 2 });
        // They also hurt the cow, and then a click does nothing to it
        let first = {}, beside = {};
        for (let i = 0; i < 5 && first[0] !== 7; i++) {
            newCow();
            [first, beside] = await strikeAll(t, player, [[cow, -1, 0.8], [mob, x, z]], back);
        }
        t.log(type, { clicked, first, beside });
        t.near(clicked[3], clicked[0], 0.02, `the second cut on ${type} after a click`);
        t.near(clicked[6], clicked[0], 0.02, `the third cut on ${type} after a click`);
        t.near(beside[3], clicked[0], 0.02, `the second cut on ${type} who wasn't clicked on`);
        t.equal(Object.keys(beside).join(), "3", `how often ${type} is hit`);
        mob.remove();
        t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] }).forEach((e) => { if (e.id !== cow.id) e.remove(); });
    }
}, { ticks: 1400 });

test("what stops a click stops a cut too", async (t) => {
    const { player, cow } = await crowd(t), blocker = t.player(1, 0, 4), front = [cow, 0, 2], beside = [blocker, 1.5, 1.5];
    await t.wait(10);
    arm(t, blocker, KATANA, KATANA);
    same(t, await strikeAll(t, player, [front, beside], { act: () => blocker.lookAtEntity(player) }), [SWING, SECOND], "somebody with two katanas");
    same(t, await strikeAll(t, player, [front, beside], { act: () => { blocker.lookAtEntity(player); blocker.useItemInSlot(0); } }), [SWING, NOTHING], "somebody who crosses them");
    t.ok(wearOf(t.held(blocker)) > 0, "the cut came");
    blocker.disconnect();
    // He isn't out of the ground yet, and gets healthier all the time
    const lord = t.dimension.spawnEntity(LORD, t.at(2.8, 0, 2.5)), [first, losses] = await strikeAll(t, player, [front, [lord, 2.3, 2]], { wait: 2 });
    t.log("a Shroom Lord who grows", first, losses);
    t.ok(Object.values(losses).every((lost) => lost <= 0), "nothing hurts a Shroom Lord who is still growing");
});

// A script hits other players in the place of the game, a moment after the click
test("players who leave or die in the moment of a click", async (t) => {
    for (const [who, how, losses] of [["victim", "disconnect"], ["player", "disconnect", NOTHING], ["victim", "kill"], ["player", "kill", { 0: 7 }]]) {
        const two = { player: t.player(0, 0, 0), victim: t.player(0, 0, 2), x: 0, z: 0 }, name = `${who} ${how}`;
        await t.wait(20);
        arm(t, two.player, KATANA, KATANA);
        face(t, two);
        await t.wait(2);
        const [lost] = await watch(t, [two.victim], 9, () => {
            tap(two.player, two.victim);
            two[who][how]();
        });
        t.log(name, lost);
        if (losses) same(t, lost, losses, name);
        // The other one goes on with somebody new
        if (how === "kill") two[who].disconnect();
        two[who] = t.player(0, 0, who === "victim" ? 2 : 0);
        await t.wait(20);
        arm(t, two.player, KATANA, KATANA);
        same(t, await fresh(t, two), { 0: 7, 3: 7 }, `the next click after ${name}`);
        two.player.disconnect();
        two.victim.disconnect();
    }
}, { ticks: 900 });

test("whoever is clicked on crosses two katanas between two cuts", async (t) => {
    const player = t.player(0, 0, 0), victim = t.player(0, 0, 2), stops = [];
    await t.wait(20);
    listen(t, player, "ask", ({ target, isStopped }) => { if (isStopped && target === victim.id) stops.push(system.currentTick); });
    /** Two cuts or three, and after how many ticks they are crossed. Before the click if it is less than 0. */
    const cutsAt = async (step, after) => {
        const cross = () => victim.runCommand("scriptevent quality_of_life:guard_use");
        // That ends it from the time before
        victim.selectedSlotIndex = 8;
        await t.wait(3);
        victim.selectedSlotIndex = 0;
        victim.runCommand("scriptevent quality_of_life:guard_rest 0");
        for (const one of [player, victim]) {
            arm(t, one, KATANA, KATANA);
            full(one);
            one.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
        }
        await t.wait(13);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        victim.teleport(t.at(0.5, 0, 2.5), { rotation: { x: 10, y: 180 } });
        next(player, step);
        if (after < 0) cross();
        await t.wait(3);
        stops.length = 0;
        const from = player.location, start = system.currentTick;
        let far = 0;
        const look = system.runInterval(() => { far = Math.max(far, Math.hypot(player.location.x - from.x, player.location.z - from.z)); });
        const [losses] = await watch(t, [victim], 9, () => {
            player.attackEntity(victim);
            if (after >= 0) system.runTimeout(cross, after);
        });
        await t.wait(11);
        system.clearRun(look);
        return { losses, stops: stops.map((tick) => tick - start), far: round(far), worn: wornBoth(t, player), cost: [...wornBoth(t, victim), 20 - victim.getComponent("minecraft:player.hunger").currentValue] };
    };
    const blocked = await cutsAt(1, -1);
    t.log("crossed before the click", blocked);
    same(t, blocked.losses, NOTHING, "a click on crossed katanas");
    same(t, blocked.cost, [2, 2, 1], "what one hit costs whoever blocks it");
    t.near(blocked.far, 1.2, 0.8, "how far it throws back whoever clicks");
    for (const [step, after, stopped] of [[1, 1, [3]], [1, 2, [3]], [2, 1, [3, 6]], [2, 2, [3, 6]]]) {
        const found = await cutsAt(step, after), name = `${step + 1} cuts, crossed ${after} ticks after the first one`;
        t.log(name, found);
        same(t, found.losses, SWING, `${name}: only the first one hurts`);
        same(t, found.stops, stopped, `${name}: each further one is stopped once`);
        same(t, found.worn, [1, 0], `${name}: a cut that is stopped wears no katana`);
        same(t, found.cost, [2, 2, 1], `${name}: what it costs whoever blocks`);
        t.near(found.far, blocked.far, 0.25, `${name}: how far whoever cuts is thrown back`);
    }
}, { ticks: 900 });

test("when the pattern starts over", async (t) => {
    const { player, cow } = await crowd(t), spare = [[cow, 0, 2]], NAMES = ["swing", "two cuts", "three cuts"], TICKS = 7;
    /** What a click is. */
    const strikes = async () => {
        restore(t, spare);
        player.lookAtEntity(cow);
        const [losses] = await watch(t, [cow], TICKS, () => player.attackEntity(cow));
        const found = [SWING, TWO, THREE].findIndex((one) => JSON.stringify(one) === JSON.stringify(losses));
        return NAMES[found] ?? `a click: ${JSON.stringify(losses)}`;
    };
    /** After a swing, what the next click is that comes so many ticks later. */
    const after = async (ticks, change = async () => {}, before = 1) => {
        await t.wait(35);
        t.equal(await strikes(), "swing", "the first click after a long time");
        for (let i = 1; i < before; i++) {
            await t.wait(13 - TICKS);
            t.equal(await strikes(), NAMES[i], "the next ones");
        }
        const start = system.currentTick - TICKS;
        await change();
        await t.wait(start + ticks - system.currentTick);
        t.equal(system.currentTick - start, ticks, "how late the next one is");
        return strikes();
    };
    t.equal(await after(10), "two cuts", "10 ticks later");
    t.equal(await after(30), "two cuts", "30 ticks later");
    t.equal(await after(32), "two cuts", "30 ticks later, and two more on the way");
    t.equal(await after(33), "swing", "33 ticks later");
    t.equal(await after(30, undefined, 2), "three cuts", "30 ticks after two cuts");
    t.equal(await after(33, undefined, 2), "swing", "33 ticks after two cuts");
    t.equal(await after(10, undefined, 3), "swing", "10 ticks after three cuts");
    const between = async (message, expected, change) => t.equal(await after(20, change), expected, message);
    await between("another slot for a moment", "swing", async () => {
        player.selectedSlotIndex = 4;
        await t.wait(2);
        player.selectedSlotIndex = 0;
    });
    await between("the other hand is empty for a moment", "swing", async () => {
        arm(t, player, KATANA);
        await t.wait(2);
        arm(t, player, KATANA, KATANA);
    });
    await between("something else in the main hand for a moment", "swing", async () => {
        arm(t, player, SWORD, KATANA);
        await t.wait(2);
        arm(t, player, KATANA, KATANA);
    });
    await between("a click into the air", "two cuts", async () => {
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 180 } });
        await t.wait(1);
        player.attack();
    });
    const stand = t.spawn(`${M}armor_stand`, -1, 0, 1), boat = t.spawn(`${M}boat`, 2, 0, 1);
    await between("clicks on things", "two cuts", async () => {
        for (const thing of [stand, boat]) player.attackEntity(thing);
        await t.wait(1);
    });
    for (const thing of [stand, boat]) if (thing.isValid) thing.remove();
    // A click on somebody else that comes too early is a single hit
    const beside = place(t, COW, 2.2, -1), behind = place(t, COW, 2.9, -2);
    await between("a click that comes too early", "two cuts", async () => {
        for (const mob of [beside, behind]) full(mob);
        tap(player, beside);
        await t.wait(4);
        same(t, [lossOf(beside), lossOf(behind)], [7, 0], "what it does");
    });
    for (const mob of [beside, behind]) mob.remove();
    await between("death", "swing", async () => {
        world.gameRules.keepInventory = true;
        t.cleanup.push(() => { world.gameRules.keepInventory = false; });
        player.kill();
        await t.wait(1);
        player.respawn();
        await t.wait(1);
        arm(t, player, KATANA, KATANA);
        player.teleport(t.at(0.5, 0, 0.5));
    });
    await between("another dimension", "swing", async () => {
        player.teleport({ x: 8, y: 100, z: 8 }, { dimension: world.getDimension("nether") });
        await t.wait(3);
        player.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension });
        await t.wait(2);
    });
    // And everything goes on as if nothing had happened
    const seen = [];
    await t.wait(35);
    for (let i = 0; i < 7; i++) {
        seen.push(await strikes());
        await t.wait(4);
    }
    same(t, seen, [...NAMES, ...NAMES, NAMES[0]], "seven clicks");
}, { ticks: 1900, alone: true });

test("clicks that come late and in bunches", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.5, 1.5), 1.5, 1.5], [place(t, COW, -1.85, 2.2), -1.85, 2.2]], [, [beside], [third]] = all;
    const bunch = async (message, expected, targets, step = 1) => {
        restore(t, all);
        await t.wait(13);
        restore(t, all);
        next(player, step);
        await t.wait(1);
        const losses = await watch(t, all.map(([mob]) => mob), 9, () => targets.forEach((target) => tap(player, target)));
        t.log(message, losses);
        same(t, losses, expected, message);
    };
    await bunch("twice on the same one", [SWING, SECOND, NOTHING], [cow, cow]);
    await bunch("on two at once", [SWING, { 0: 7, 3: 7 }, NOTHING], [cow, beside]);
    await bunch("a swing and another click at once", [SWING, SWING, SWEPT], [cow, beside], 0);
    await bunch("three cuts and another click at once", [SWING, { 0: 7, 3: 7 }, THIRD], [cow, beside], 2);
    // The last click was 9 ticks ago, and somebody new comes
    const fourth = place(t, COW, 0, 8);
    restore(t, all);
    await t.wait(13);
    next(player, 1);
    await t.wait(1);
    player.attackEntity(cow);
    await t.wait(7);
    restore(t, [...all, [fourth, 0.1, 3.1]]);
    await t.wait(2);
    const losses = await watch(t, [fourth, cow, beside, third], 9, () => tap(player, fourth));
    t.log("nine ticks later", losses);
    same(t, losses, [SWING, SECOND, THIRD, NOTHING], "nine ticks later");
    fourth.remove();
    // The third cut was three ticks ago, and the next click is for the one who got it
    restore(t, all);
    await t.wait(13);
    restore(t, all);
    next(player, 2);
    await t.wait(1);
    player.attackEntity(cow);
    await t.wait(9);
    restore(t, all);
    // The click hurt the one beside 9 ticks ago, and that still protects it from so little
    same(t, await watch(t, all.map(([mob]) => mob), 9, () => tap(player, third)), [NOTHING, NOTHING, SWING], "a swing three ticks after the last cut");
    // One taps on somebody at the edge of the screen, and still looks ahead
    restore(t, all);
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(13);
    restore(t, all);
    next(player, 2);
    await t.wait(1);
    same(t, await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(beside)), [SECOND, SWING, THIRD], "a click on somebody at the side");
});

test("the next one was hurt a moment before", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(4, 0, 4), beside = place(t, COW, 1.5, 1.5), all = [[cow, 0, 2], [beside, 1.5, 1.5]];
    await t.wait(20);
    const earlier = async (damage, ago, step) => {
        restore(t, all);
        await t.wait(13);
        restore(t, all);
        next(player, step);
        await t.wait(1);
        beside.applyDamage(damage, { cause: entityAttack, damagingEntity: friend });
        if (ago) await t.wait(ago);
        // It flew away from that
        beside.teleport(t.at(2, 0, 2));
        beside.clearVelocity();
        return (await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(cow)))[1];
    };
    for (const [damage, ago] of [[4, 0], [4, 4], [8, 0], [8, 4], [8, 9], [8, 11]]) same(t, await earlier(damage, ago, 1), SECOND, `a cut, ${damage} ${ago} ticks before the click`);
    for (const [damage, ago, expected] of [[4, 4, NOTHING], [8, 9, NOTHING], [8, 11, SWEPT]]) same(t, await earlier(damage, ago, 0), expected, `the small sweep, ${damage} ${ago} ticks before`);
}, { ticks: 700 });

test("two players with two katanas at the same mobs", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 5), all = [[cow, 0, 2.4], [place(t, COW, 1.6, 2.4), 1.6, 2.4], [place(t, COW, -1.6, 2.4), -1.6, 2.4]], [, [left]] = all;
    await t.wait(20);
    arm(t, friend, KATANA, KATANA);
    friend.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const both = async (gap, steps, targets = [cow, cow]) => {
        restore(t, all);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        friend.teleport(t.at(0.5, 0, 5.5), { rotation: { x: 0, y: 180 } });
        await t.wait(13);
        restore(t, all);
        next(player, steps[0]);
        next(friend, steps[1]);
        await t.wait(1);
        const worn = [player, friend].map((one) => wornBoth(t, one));
        const losses = await watch(t, all.map(([mob]) => mob), gap + 9, () => {
            player.attackEntity(targets[0]);
            if (gap) system.runTimeout(() => friend.attackEntity(targets[1]), gap);
            else friend.attackEntity(targets[1]);
        });
        const found = { losses, worn: [player, friend].map((one, i) => wornBoth(t, one).map((n, k) => n - worn[i][k])) };
        t.log("the other one", gap, "ticks later", found);
        return { ...found, all: round(losses.map(sum).reduce((a, b) => a + b)) };
    };
    // Whoever comes too early hits nobody, as with any sword
    const early = await both(5, [1, 1]);
    same(t, [early.all, early.worn[0], early.worn[1][1]], [14, [1, 1], 0], "the other one five ticks later");
    const late = await both(10, [1, 1]);
    same(t, [late.all, late.worn], [28, [[1, 1], [1, 1]]], "the other one ten ticks later");
    const three = await both(0, [2, 2], [cow, left]);
    same(t, [three.all, three.worn], [42, [[2, 1], [2, 1]]], "three cuts of both at the same moment");
    same(t, three.losses.map((one) => one[0] ?? 0), [7, 7, 0], "the first cuts at the same moment");
    const swing = await both(0, [0, 0], [cow, left]);
    t.ok(swing.losses[0][0] === 7 && swing.losses[1][0] === 7 && swing.all >= 15 && swing.all <= 16, `two swings at the same moment: ${swing.all}`);
    t.ok(t.health(player) === 20 && t.health(friend) === 20, "they don't reach each other");
}, { ticks: 400 });

test("thirty at once", async (t) => {
    const { player, cow } = await crowd(t), mobs = [[cow, 0, 2]];
    for (let i = 0; i < 29; i++) mobs.push([place(t, COW, -2 + i % 6 * 0.8, 1 + Math.floor(i / 6) * 0.3), -2 + i % 6 * 0.8, 1 + Math.floor(i / 6) * 0.3]);
    const ticks = async (step, main, off) => {
        arm(t, player, main, off);
        restore(t, mobs);
        await t.wait(13);
        restore(t, mobs);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        next(player, step);
        await t.wait(1);
        const before = mobs.map(([mob]) => healthOf(mob).currentValue), times = [];
        player.attackEntity(cow);
        for (let i = 0, last = Date.now(); i < 8; i++) {
            await t.wait(1);
            times.push(Date.now() - last);
            last = Date.now();
        }
        return { times, lost: mobs.map(([mob], i) => round(before[i] - (mob.isValid ? healthOf(mob).currentValue : 0))).filter((lost) => lost) };
    };
    for (let i = 0; i < 3; i++) {
        const sword = await ticks(0, SWORD), swing = await ticks(0, KATANA, KATANA), two = await ticks(1, KATANA, KATANA), three = await ticks(2, KATANA, KATANA);
        t.log("milliseconds of each tick", { sword: sword.times.join(), swing: swing.times.join(), two: two.times.join(), three: three.times.join() });
        same(t, [sword.lost, two.lost, three.lost], [[7], [7, 7], [7, 7, 7]], "how much they lose");
        t.ok(swing.lost[0] === 7 || swing.lost.includes(7), "a swing hits one of them");
        t.ok(swing.lost.filter((lost) => lost === 1).length === swing.lost.length - 1 && swing.lost.length > 5, `and sweeps the others: ${swing.lost}`);
    }
    // What the scripts alone need: twenty players would click twice a second at most
    const start = Date.now();
    for (let i = 0; i < 100; i++) tap(player, cow);
    t.log("a hundred clicks that come too early, in milliseconds", Date.now() - start);
}, { ticks: 600 });

/** Listens to what the add-on tells the tests about a player. */
function listen(t, player, what, hear) {
    const hook = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== `quality_of_life_test:${what}`) return;
        const { player: name, ...told } = JSON.parse(message);
        if (name === player.name) hear(told);
    });
    t.cleanup.push(() => system.afterEvents.scriptEventReceive.unsubscribe(hook));
}
/** Writes down which movements everybody is told to show, and how many ticks after start() that was. */
function watchMoves(t, player) {
    const shown = [], start = () => { shown.length = 0; begin = system.currentTick; };
    let begin = system.currentTick;
    listen(t, player, "katana", ({ move, next: then }) => shown.push(`${system.currentTick - begin} ${move}${then ? ` then ${then.split(".").pop()}` : ""}`));
    return { shown, start };
}

test("what everybody is told to show", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.5, 1.5), 1.5, 1.5], [place(t, COW, -1.7, 1.7), -1.7, 1.7]], { shown, start } = watchMoves(t, player);
    const away = () => player.lookAtLocation(t.at(0.5, 1, -9)), sees = () => player.lookAtEntity(cow);
    away();
    await t.wait(8);
    start();
    sees();
    await t.wait(5);
    t.log("before", shown);
    t.equal(shown.at(-1)?.slice(2), "ready_swing then swing", "what comes next if nothing was before");
    for (const [step, next, cuts] of [[0, "ready_cut_right then cut_right", []], [1, "ready_cut_right then cut_right", ["cut_left"]], [2, "ready_swing then swing", ["cut_left", "cut_last"]]]) {
        restore(t, all);
        sees();
        await t.wait(2);
        start();
        player.attackEntity(cow);
        await t.wait(5);
        // It flew back
        restore(t, all);
        await t.wait(5);
        t.log("click", step + 1, shown);
        t.equal(shown.filter((one) => one.endsWith(next)).length, 1, `what comes after click ${step + 1}`);
        t.ok(shown.some((one) => /^[01] (swing|cut_right)_late$/.test(one) && one.includes(step ? "cut_right" : "swing")), `the movement of click ${step + 1}`);
        same(t, shown.filter((one) => /cut_(left|last)$/.test(one)), cuts.map((name, i) => `${3 * i + 3} ${name}`), `the cuts after click ${step + 1}`);
    }
    // Nobody is there any more, so the arm swings as always
    start();
    away();
    await t.wait(6);
    player.attack();
    await t.wait(6);
    t.log("into the air", shown);
    t.ok(shown.length === 1 && shown[0].endsWith(" ready"), "into the air");
    arm(t, player, KATANA);
    await t.wait(2);
    start();
    sees();
    await t.wait(6);
    player.attackEntity(cow);
    await t.wait(6);
    same(t, shown, [], "with one katana");
});

test("taps beside the middle of a touch screen", async (t) => {
    const { player, cow } = await crowd(t), { shown, start } = watchMoves(t, player), side = [[cow, 1.5, 1.5]];
    const ahead = () => player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    /** What everybody knows before the next click if the cow is there. */
    const before = async (x, z) => {
        restore(t, [[cow, 0, 8]]);
        ahead();
        await t.wait(8);
        start();
        restore(t, [[cow, x, z]]);
        await t.wait(4);
        return shown.map((one) => one.slice(2));
    };
    same(t, await before(1.5, 1.5), [], "somebody with a crosshair who doesn't aim at it");
    system.sendScriptEvent("quality_of_life:coffee_touch", JSON.stringify({ player: player.name }));
    same(t, await before(1.5, 1.5), ["ready_swing then swing"], "a finger can tap on it");
    same(t, await before(0, 2), ["ready_swing then swing"], "in the middle");
    same(t, await before(0, -2), [], "behind");
    same(t, await before(0, 5), [], "too far away");
    // Each click starts with the right movement, and the next one is told in time
    for (const [step, now, then] of [[0, "swing", "cut_right"], [1, "cut_right", "cut_right"], [2, "cut_right", "swing"]]) {
        restore(t, side);
        ahead();
        await t.wait(13);
        next(player, step);
        await t.wait(3);
        const told = shown.at(-1)?.split(" ").slice(1).join(" ");
        start();
        player.attackEntity(cow);
        await t.wait(5);
        restore(t, side);
        ahead();
        await t.wait(6);
        t.log("tap", step + 1, told, shown);
        t.equal(told, `ready_${now} then ${now}`, `what was told before tap ${step + 1}`);
        t.ok(shown.some((one) => one.endsWith(` ready_${then} then ${then}`)), `what was told after tap ${step + 1}`);
    }
}, { ticks: 400 });

test("how each cut looks", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.5, 1.5), 1.5, 1.5], [place(t, COW, -1.7, 1.7), -1.7, 1.7]], cuts = [];
    listen(t, player, "katana_cut", (cut) => cuts.push(cut));
    for (const [step, traces] of [[0, []], [1, ["katana_cut", "katana_cut"]], [2, ["katana_cut", "katana_cut", "katana_last_cut"]]]) {
        restore(t, all);
        await t.wait(13);
        restore(t, all);
        next(player, step);
        await t.wait(1);
        const eyes = player.getHeadLocation(), boxes = all.map(([mob]) => mob.getAABB());
        cuts.length = 0;
        player.attackEntity(cow);
        await t.wait(8);
        t.log("click", step + 1, cuts);
        same(t, cuts.map(({ trace }) => trace), traces, `the pictures of click ${step + 1}`);
        cuts.forEach(({ size, at }, i) => {
            // As in Slashes.java
            const { center, extent } = boxes[i], far = Math.hypot(center.x - eyes.x, Math.max(eyes.y - 0.3, center.y) - eyes.y, center.z - eyes.z), to = Math.hypot(at.x - eyes.x, at.z - eyes.z);
            const long = Math.min(Math.max(Math.max(far - extent.x - 0.25, 1) / 2, 0.6), 1.2);
            t.ok(Math.abs(size - long) < 0.12, `cut ${i + 1} of click ${step + 1} is ${size} long, and in Java ${long}`);
            const way = ((at.x - eyes.x) * (center.x - eyes.x) + (at.z - eyes.z) * (center.z - eyes.z)) / to / Math.hypot(center.x - eyes.x, center.z - eyes.z);
            t.ok(way > 0.95 && to < Math.hypot(center.x - eyes.x, center.z - eyes.z) - extent.x, `cut ${i + 1} of click ${step + 1} isn't in front of whom it hits`);
        });
    }
});

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things) {
    t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, 0);
    things.forEach((thing, i) => thing && t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${thing} 1`));
    await t.wait(2);
    t.set(x, 1, 0, "minecraft:redstone_block");
    let found = [];
    for (let i = 0; i < 40 && found.length === 0; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, -1), maxDistance: 1.9 });
    }
    return found.map((e) => e.getComponent("minecraft:item").itemStack).map((stack) => `${stack.typeId} ${stack.amount}`).join();
}

test("from ferrite dust to a katana", async (t) => {
    for (const [x, type] of [[10, "furnace"], [12, "blast_furnace"], [14, "smoker"]]) {
        t.set(x, 0, 0, `${M}${type}`);
        const furnace = t.block(x, 0, 0).getComponent("minecraft:inventory").container;
        furnace.setItem(0, new ItemStack(DUST, 2));
        furnace.setItem(1, new ItemStack("minecraft:coal"));
    }
    const start = system.currentTick, done = {};
    const gone = async () => {
        for (let i = 0; i < 430; i++) {
            await t.wait(1);
            for (const x of [10, 12, 14]) {
                const made = t.block(x, 0, 0).getComponent("minecraft:inventory").container.getItem(2);
                if (made && !done[x]) done[x] = `${made.typeId} ${system.currentTick - start}`;
            }
        }
    };
    const melting = gone();
    const N = NUGGET, I = INGOT, S = "minecraft:stick", R = `${Q}wave_rod`;
    t.equal(await craft(t, 0, [N, N, N, N, N, N, N, N, N]), `${INGOT} 1`, "nine nuggets");
    t.equal(await craft(t, 4, [I]), `${NUGGET} 9`, "an ingot");
    t.equal(await craft(t, -4, ["", I, "", "", I, "", "", R, ""]), `${KATANA} 1`, "two ingots on a wave rod");
    t.equal(await craft(t, -16, ["", I, "", "", I, "", "", S, ""]), "", "two ingots on a stick");
    t.equal(await craft(t, -8, ["", "iron_ingot", "", "", "iron_ingot", "", "", S, ""]), `${SWORD} 1`, "iron ingots still make a sword");
    t.equal(await craft(t, -12, ["", I, "", "", "iron_ingot", "", "", R, ""]), "", "one of each");
    await melting;
    t.log("furnaces", done);
    t.ok(done[10]?.startsWith(NUGGET) && done[12]?.startsWith(NUGGET) && !done[14], `what the furnaces make: ${JSON.stringify(done)}`);

    const player = t.player(0, 0, 6);
    await t.wait(5);
    for (const [have, want] of [[DUST, NUGGET], [NUGGET, INGOT], [INGOT, KATANA], [`${Q}wave_rod`, KATANA]]) {
        player.addItem(new ItemStack(have));
        await t.wait(10);
        t.log("recipe of", want, t.dimension.runCommand(`recipe take "${player.name}" ${want}`).successCount);
    }
}, { ticks: 900 });

test("the line below the name of a katana", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const container = player.getComponent("minecraft:inventory").container;
    for (const slot of [0, 12]) container.setItem(slot, made(KATANA, { sharpness: 2 }, 5));
    const mine = made(KATANA);
    mine.setLore(["my own line"]);
    container.setItem(3, mine);
    await t.wait(5);
    for (const slot of [0, 12, 3]) {
        const katana = container.getItem(slot), lines = JSON.stringify(katana.getRawLore());
        t.equal(lines.split("quality_of_life.katana.lore").length, 2, `the line in slot ${slot}: ${lines}`);
        t.equal(lines.includes("my own line"), slot === 3, `other lines in slot ${slot}`);
        t.equal(wearOf(katana), slot === 3 ? 0 : 5, "the damage stays");
        t.equal(katana.getComponent("minecraft:enchantable").getEnchantment("sharpness")?.level, slot === 3 ? undefined : 2, "the enchantments stay");
    }
    container.setItem(5, new ItemStack(SWORD));
    await t.wait(5);
    t.equal(container.getItem(5).getRawLore().length, 0, "a sword has no such line");
});
