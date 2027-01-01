import { Direction, EnchantmentType, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const KATANA = `${Q}katana`, SWORD = `${M}iron_sword`, INGOT = `${Q}purest_iron_ingot`, NUGGET = `${Q}purest_iron_nugget`, DUST = `${Q}ferrite_dust`;
const LORD = `${Q}shroomlord`;
const { entityAttack } = EntityDamageCause;
/** What a katana and an iron sword do to somebody without armor. */
const DAMAGE = 7;

const round = (n) => Math.round(n * 1000) / 1000;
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
/** Makes the next click of somebody with two katanas a strike, or the first one-two of the pattern. It takes a tick until that counts. */
const next = (player, step) => player.runCommand(`scriptevent quality_of_life:katana_next ${step}`);
/** Stands them in front of each other. */
function stand(t, { player, victim, x, z }) {
    player.teleport(t.at(x + 0.5, 0, z + 0.5));
    victim.teleport(t.at(x + 0.5, 0, z + 2.5));
    player.lookAtEntity(victim);
}
/** The same, and the next click is a one-two. */
function face(t, two) {
    stand(t, two);
    next(two.player, 1);
}
/** What happens to some of them in the next ticks: how much health each one loses in which tick. */
async function watch(t, victims, ticks, act) {
    const healthNow = () => victims.map((victim) => victim.isValid ? healthOf(victim)?.currentValue ?? 0 : 0);
    let before = healthNow();
    const start = system.currentTick, losses = victims.map(() => ({}));
    const look = () => {
        const now = healthNow();
        now.forEach((health, i) => { if (Math.abs(health - before[i]) > 0.0005) losses[i][system.currentTick - start] = round(before[i] - health); });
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
    return losses;
}
/** Simulated players can't click on two of them within half a second, real ones can. For the add-on this is the same as a click. */
const tap = (player, victim) => victim.applyDamage(DAMAGE, { cause: entityAttack, damagingEntity: player });
/** What happens to the victim in the ticks after a click. */
const click = async (t, { player, victim }, ticks = 9) => (await watch(t, [victim], ticks, () => player.attackEntity(victim)))[0];
/** One click on somebody who wasn't hurt lately and is healthy. */
async function fresh(t, two, ticks) {
    if (two.victim.isValid) {
        face(t, two);
        full(two.victim);
        two.victim.extinguishFire();
    }
    await t.wait(13);
    face(t, two);
    await t.wait(2);
    return click(t, two, ticks);
}
const same = (t, value, expected, message) => t.equal(JSON.stringify(value), JSON.stringify(expected), message);
const sum = (losses) => round(Object.values(losses).reduce((a, b) => a + b, 0));
/** Clicks every few ticks, beginning with a strike, and adds up what the victim loses. */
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
    const mine = async (block, type) => {
        t.entities("minecraft:item").forEach((item) => item.remove());
        t.fill(0, -1, 2, 0, -1, 2, "minecraft:grass_block");
        if (block === "bamboo") t.set(0, -1, 2, "minecraft:dirt");
        if (["cocoa", "vine"].includes(block)) t.set(0, 1, 3, block === "cocoa" ? "minecraft:jungle_log" : "minecraft:stone");
        const y = ["cocoa", "vine"].includes(block) ? 1 : 0;
        t.set(0, y, 2, `${M}${block}`, block === "cocoa" ? { age: 2, direction: 0 } : block === "vine" ? { vine_direction_bits: 1 } : undefined);
        arm(t, player, type);
        await t.wait(4);
        player.lookAtBlock(t.at(0, y, 2));
        await t.wait(3);
        const start = system.currentTick;
        player.breakBlock(t.at(0, y, 2), Direction.North);
        let ticks = 0;
        while (t.block(0, y, 2).typeId === `${M}${block}` && ticks < 120) {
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
    for (const block of ["web", "bamboo", "pumpkin", "carved_pumpkin", "melon_block", "cocoa", "vine", "oak_leaves", "cherry_leaves", "azalea_leaves_flowered", "moss_block", "hay_block", "big_dripleaf", "red_mushroom_block", "sponge", "wool", "dirt", "oak_planks", "short_grass", "torch", "dandelion"]) {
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
    player.setGameMode(GameMode.Creative);
    for (const type of [SWORD, KATANA]) {
        t.set(0, 0, 2, "minecraft:dirt");
        arm(t, player, type);
        await t.wait(5);
        player.lookAtBlock(t.at(0, 0, 2));
        player.breakBlock(t.at(0, 0, 2), Direction.North);
        await t.wait(10);
        player.stopBreakingBlock();
        await t.wait(2);
        t.equal(t.block(0, 0, 2).typeId, "minecraft:dirt", `${type} in creative mode`);
    }
    t.equal(wrong.join(), "", "what a katana breaks in another way");
}, { ticks: 2400 });

test("ten clicks with two katanas", async (t) => {
    const two = await pair(t);
    const expected = { two: 16, one: 10, sword: 10 };
    for (const [name, main, off] of [["two", KATANA, KATANA], ["one", KATANA], ["sword", SWORD]]) {
        arm(t, two.player, main, off);
        await t.wait(13);
        const start = system.currentTick, lost = await clicks(t, two, 10, 10), took = system.currentTick - start;
        t.log(name, { lost, took, worn: [wearOf(t.held(two.player)), wearOf(other(two.player))] });
        t.near(lost, expected[name] * DAMAGE, 0.01, `what ten clicks do: ${name}`);
        t.equal(took, 100, "how long they take");
        t.equal(wearOf(t.held(two.player)), 10, `how much the first one is worn: ${name}`);
        if (off) t.equal(wearOf(other(two.player)), 6, "how much the other one is worn");
    }
    // The second hit of a one-two comes three ticks after the first
    arm(t, two.player, KATANA, KATANA);
    const strike = { 0: DAMAGE }, oneTwo = { 0: DAMAGE, 3: DAMAGE }, seen = [];
    next(two.player, 0);
    for (let i = 0; i < 10; i++) {
        full(two.victim);
        stand(t, two);
        await t.wait(1);
        seen.push(await click(t, two, 9));
    }
    same(t, seen, [strike, oneTwo, oneTwo, strike, oneTwo, oneTwo, strike, oneTwo, oneTwo, strike], "the pattern");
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
    t.near(found.two, found.sword * 1.6, 0.1, "two katanas");
    t.ok(found.sword < DAMAGE * 7, `the armor helps: ${found.sword}`);
    // Each one goes through the armor as well as if it was the only one
    const alone = {};
    for (const [name, enchantments] of [["plain", {}], ["sharp", { sharpness: 5 }]]) {
        arm(t, two.player, made(KATANA, enchantments));
        alone[name] = (await fresh(t, two))[0];
    }
    for (const [main, off] of [["plain", "sharp"], ["sharp", "plain"]]) {
        arm(t, two.player, made(KATANA, main === "sharp" ? { sharpness: 5 } : {}), made(KATANA, off === "sharp" ? { sharpness: 5 } : {}));
        const both = await fresh(t, two);
        t.log(main, off, both, alone);
        t.near(both[0], alone[main], 0.01, `the first hit: ${main}`);
        t.near(both[3], alone[off], 0.05, `the second hit: ${off}`);
    }
}, { ticks: 900 });

test("clicking faster does nothing more", async (t) => {
    // This one has more health than all of the clicks take
    const two = await pair(t, `${M}cow`, 59);
    for (const gap of [10, 7, 5, 3, 2, 1]) {
        arm(t, two.player, KATANA, KATANA);
        full(two.victim);
        await t.wait(13);
        next(two.player, 0);
        await t.wait(1);
        for (let i = 0; i < 100 / gap; i++) {
            stand(t, two);
            two.player.attackEntity(two.victim);
            await t.wait(gap);
        }
        await t.wait(4);
        const lost = round(healthOf(two.victim).effectiveMax - healthOf(two.victim).currentValue), worn = [wearOf(t.held(two.player)), wearOf(other(two.player))];
        t.log("every", gap, { lost, worn });
        t.ok(worn[0] <= 10 && worn[0] >= 7 && worn[1] === Math.floor(worn[0] * 2 / 3), `hits with a click every ${gap} ticks: ${worn}`);
        t.equal(lost, (worn[0] + worn[1]) * DAMAGE, `what a click every ${gap} ticks does`);
    }
}, { ticks: 1000 });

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
    // Nobody is pushed by the second hit
    const pushed = async (main, off) => {
        await hit(two, main, off, 9);
        return round(two.victim.location.z - t.at(0, 0, 2.5).z);
    };
    const [once, twice, strong] = [await pushed({}, undefined), await pushed({}, {}), await pushed({}, { knockback: 2 })];
    t.log("pushed", { once, twice, strong });
    t.near(twice, once, 0.05, "how far it is pushed by two");
    t.near(strong, once, 0.05, "knockback of the other katana");

    // A critical hit is only the first one
    arm(t, two.player, KATANA, KATANA);
    full(two.victim);
    await t.wait(13);
    face(t, two);
    two.player.teleport(t.at(0.5, 2, 0.5));
    await t.wait(4);
    two.player.lookAtEntity(two.victim);
    same(t, await click(t, two), { 0: 10.5, 3: 7 }, "a click while falling");
    for (const [effect, amplifier, expected] of [["strength", 1, 14.13], ["weakness", 0, 5.1]]) {
        two.player.addEffect(effect, 100, { amplifier });
        const both = await fresh(t, two);
        t.log(effect, both);
        t.near(both[0], expected, 0.01, effect);
        t.near(both[3], expected, 0.01, `${effect} for the second hit`);
        two.player.removeEffect(effect);
    }
}, { ticks: 1200 });

test("the second hit kills like a hit of the game", async (t) => {
    const two = { player: t.player(0, 0, 0) };
    await t.wait(20);
    const found = {};
    for (const [name, main, off, first] of [["plain", {}, {}], ["looting", {}, { looting: 3 }], ["the first hit kills", {}, { looting: 3 }, true]]) {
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
            t.equal(healthOf(victim).currentValue, first ? 0 : 3, "what the first hit leaves");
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
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "the last hit of the other katana");
    t.equal(other(two.player), undefined, "what is left of it");
    same(t, await fresh(t, two), { 0: 7 }, "the first one goes on alone");
    // The game lets a sword hit once more with no durability left
    for (const type of [SWORD, KATANA]) {
        arm(t, two.player, made(type, {}, 249));
        await fresh(t, two);
        t.equal(wearOf(t.held(two.player)), 250, `${type} after its last but one hit`);
        await fresh(t, two);
        t.equal(t.held(two.player), undefined, `${type} after its last hit`);
    }
    arm(t, two.player, made(KATANA, {}, 250), KATANA);
    same(t, await fresh(t, two), { 0: 7 }, "the last hit of the first katana");
    t.equal(t.held(two.player), undefined, "what is left of that");
    t.equal(wearOf(other(two.player)), 0, "the other one hasn't hit");
    arm(t, two.player, made(KATANA, { unbreaking: 3 }), made(KATANA, { unbreaking: 3 }));
    await t.wait(13);
    await clicks(t, two, 120, 10);
    const worn = [wearOf(t.held(two.player)), wearOf(other(two.player))];
    t.log("unbreaking 3, 120 hits and 80", worn);
    t.near(worn[0], 30, 17, "how much the first one is worn");
    t.near(worn[1], 20, 14, "how much the other one is worn");
    two.player.setGameMode(GameMode.Creative);
    arm(t, two.player, KATANA, KATANA);
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "in creative mode");
    same(t, [wearOf(t.held(two.player)), wearOf(other(two.player))], [0, 0], "nothing wears out there");
}, { ticks: 1700 });

test("the second hit needs both katanas and a target", async (t) => {
    const two = await pair(t);
    const { player, victim } = two;
    const between = async (change, message, expected = { 0: 7 }) => {
        arm(t, player, KATANA, KATANA);
        full(victim);
        face(t, two);
        await t.wait(13);
        face(t, two);
        await t.wait(2);
        system.runTimeout(change, 1);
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

test("other ways to hurt somebody cause no second hit", async (t) => {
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
    // A second hit never causes a third one
    const hurts = [];
    const hook = world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => { if (hurtEntity.id === victim.id) hurts.push(system.currentTick); });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(hook));
    same(t, await fresh(t, two, 60), { 0: 7, 3: 7 }, "a click and a long time after it");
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
            t.near(losses[3], one[0], 0.02, "the second hit on a Shroom Lord after a stronger one");
            t.ok(victim.getProperty(`${Q}act`) !== 9, "he goes on fighting");
            healthOf(victim).setCurrentValue(10);
            next(player, 1);
            await t.wait(13);
            player.attackEntity(victim);
            await t.wait(4);
            t.equal(victim.isValid ? victim.getProperty(`${Q}act`) : 9, 9, "what a Shroom Lord does after the last hit");
        }
        if (victim.isValid) victim.remove();
        t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] }).forEach((e) => e.remove());
    }
    for (const [type, { one, both, most }] of Object.entries(found)) {
        if (one[0] < most) t.near(both[3], Math.min(one[0], most - one[0]), 0.02, `the second hit on ${type}`);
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
    t.near(both[3], one[0], 0.02, "the second hit on iron armor");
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
    const hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(hook));
    face(t, two);
    await t.wait(13);
    face(t, two);
    healthOf(victim).setCurrentValue(10);
    await click(t, two, 6);
    same(t, died, [entityAttack, player.name], "who killed the other player");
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
            t.near(losses[3], alone, 0.05, `${name}: the second hit`);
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
    t.near(both[3], alone, 0.05, "the second hit");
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
    same(t, await shield(true, [[1, () => victim.lookAtEntity(player)]]), { losses: { 0: 7 }, worn: 8, katana: 0 }, "turned to the second hit");
    same(t, await shield(true, []), { losses: { 0: 7, 3: 7 }, worn: 0, katana: 1 }, "turned away");
    arm(t, player, KATANA, made(KATANA, { sharpness: 5 }));
    same(t, await shield(true, [[1, () => victim.lookAtEntity(player)]]), { losses: { 0: 7 }, worn: 14, katana: 0 }, "turned to a sharp second hit");
    arm(t, player, KATANA, KATANA);
    for (const tick of [0, 1, 2]) {
        const raised = await shield(false, [[1, () => victim.lookAtEntity(player)], [tick, () => { victim.isSneaking = true; }]]);
        t.log("raised after", tick, raised);
        t.ok(raised.losses[3] ? raised.worn === 0 && raised.losses[3] === 7 : raised.worn === 8, `raised ${tick} ticks after the first hit: ${JSON.stringify(raised)}`);
    }
});

test("what the second hit does to other things that somebody wears", async (t) => {
    const two = await three(t);
    const { victim } = two, elytra = `${M}elytra`;
    const whole = new ItemStack(elytra), most = whole.getComponent("minecraft:durability").maxDurability;
    clothe(t, victim, IRON);
    for (const damage of [0, 100, most - 1]) {
        t.wear(victim, "Chest", made(elytra, {}, damage));
        t.ok((await fresh(t, two))[3] > 0, "the second hit");
        const [head, chest] = armorOf(victim);
        t.equal(`${chest?.typeId} ${wearOf(chest)}`, `${elytra} ${damage}`, "the elytra");
        t.ok(wearOf(head) > 0, "the helmet is worn");
    }
    // The second hit uses it up
    const spores = new ItemStack(`${Q}spore_chestplate`), durability = spores.getComponent("minecraft:durability");
    durability.damage = durability.maxDurability - 2;
    t.wear(victim, "Chest", spores);
    t.ok((await fresh(t, two))[3] > 0, "the second hit");
    await t.wait(3);
    t.equal(`${armorOf(victim)[1]?.typeId} ${t.carried(victim, `${Q}spore_chestplate_broken`)}`, "undefined 1", "a spore chestplate breaks into its pieces");
    // The armor of a wolf takes the first hit, and the game tells nothing about that
    victim.teleport(t.at(8.5, 0, 8.5));
    const wolf = { ...two, victim: still(t, `${M}wolf`, 0, 2) };
    wolf.victim.getComponent("minecraft:tameable").tame(victim);
    await t.wait(4);
    wolf.victim.runCommand("replaceitem entity @s slot.armor.body 0 wolf_armor");
    const worn = wearOf(other(two.player));
    same(t, await fresh(t, wolf), {}, "a wolf with armor");
    t.equal(wearOf(other(two.player)), worn, "no second hit on it");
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
            t.near(together, ago > 10 ? damage + 7 : 7, 0.02, `${name}: ${damage} by ${cause} and the first hit`);
            t.near(second, 7, 0.02, `${name}: the second hit after ${damage} by ${cause}`);
        }
    }
    clothe(t, victim, IRON);
    const alone = (await fresh(t, two))[0];
    for (const [damage, ago] of [[4, 4], [6, 4], [6, 0]]) {
        const { together, second } = await after(two, damage, entityAttack, ago, `iron armor, ${damage}, ${ago} ticks ago`);
        t.near(together, alone, 0.05, `iron armor: ${damage} and the first hit`);
        t.near(second, alone, 0.05, `iron armor: the second hit after ${damage}`);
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
    t.equal(wearOf(other(player)), worn, "no second hit after it");
}, { ticks: 900 });

test("no second hit where players can't hurt each other", async (t) => {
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
    t.equal(healthOf(victim).currentValue, 13, "switched off before the second hit");
    world.gameRules.pvp = true;
    victim.setGameMode(GameMode.Creative);
    same(t, await fresh(t, two), {}, "somebody in creative mode");
    victim.setGameMode(GameMode.Survival);
    await t.wait(3);
    same(t, await fresh(t, two, 1), { 0: 7 }, "in survival mode");
    victim.setGameMode(GameMode.Creative);
    await t.wait(6);
    t.ok(healthOf(victim).currentValue >= 13, "creative mode before the second hit");
    t.equal(wearOf(other(player)), 0, "how much the other katana is worn");
}, { alone: true });

// What a one-two does to everybody else in reach

/** Somebody with 50 health more than usual who can't walk away, so far from the player at (0.5, 0.5). The player looks at positive z. */
function place(t, type, x, z, y = 0) {
    const mob = t.dimension.spawnEntity(type, t.at(0.5 + x, y, 0.5 + z));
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
const COW = `${M}cow`, NOTHING = {}, STRIKE = { 0: 7 }, ONE_TWO = { 0: 7, 3: 7 };
/** A player with two katanas and a cow in front. */
async function crowd(t) {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    arm(t, player, KATANA, KATANA);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    return { player, cow: place(t, COW, 0, 2) };
}
/** Clicks on the first of these as soon as all of them can be hurt again, and tells what each one loses. */
async function strikeAll(t, player, mobs, { step = 1, ticks = 9, wait = 13, before = () => {} } = {}) {
    restore(t, mobs);
    await t.wait(wait);
    restore(t, mobs);
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
    next(player, step);
    await t.wait(1);
    before();
    return watch(t, mobs.map(([mob]) => mob), ticks, () => player.attackEntity(mobs[0][0]));
}

test("a one-two hits everybody in reach", async (t) => {
    const { player, cow } = await crowd(t), front = [cow, 0, 2];
    const [left, right, beside, behind, far] = [[2.2, 0.3], [-2.2, 0.3], [1.4, 2.6], [0, -1.6], [1.5, 4.2]].map(([x, z]) => [place(t, COW, x, z), x, z]);
    const all = [front, left, right, beside, behind, far];
    same(t, await strikeAll(t, player, all), [ONE_TWO, ONE_TWO, ONE_TWO, ONE_TWO, NOTHING, NOTHING], "a one-two");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [1, 1], "each katana is worn once");
    same(t, await strikeAll(t, player, all, { step: 2 }), [ONE_TWO, ONE_TWO, ONE_TWO, ONE_TWO, NOTHING, NOTHING], "the other one-two");
    same(t, await strikeAll(t, player, all, { step: 0 }), [STRIKE, NOTHING, NOTHING, NOTHING, NOTHING, NOTHING], "a strike");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [3, 2], "the wear after that");
    for (const [mob] of [left, right, beside, behind, far]) mob.remove();

    const lone = place(t, COW, 0, 8);
    const edge = async (message, expected, [x, z, y], clicked = [cow, 1.5, 1.5]) => {
        const losses = await strikeAll(t, player, [clicked, [lone, x, z, y]]);
        t.log(message, losses);
        same(t, losses, [ONE_TWO, expected ? ONE_TWO : NOTHING], message);
    };
    await edge("three blocks away", true, [0, 3.4]);
    await edge("a little more than three blocks", false, [0, 3.52]);
    await edge("a quarter turn to the left", true, [2, 0.1], front);
    await edge("a little further to the left", false, [2, -0.1], front);
    await edge("a quarter turn to the right", true, [-2, 0.1], front);
    await edge("a little further to the right", false, [-2, -0.1], front);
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
}, { ticks: 900 });

test("the second hit of a one-two reaches who got away a little", async (t) => {
    const { player, cow } = await crowd(t), all = [[1.7, 1.5], [-1.7, 1.5], [1.2, 2.2], [-1.2, 2.2]].map(([x, z]) => [place(t, COW, x, z), x, z]), [[a], [b], [c], [d]] = all;
    const losses = await strikeAll(t, player, [[cow, 0, 2], ...all], { ticks: 1 });
    same(t, losses, [STRIKE, STRIKE, STRIKE, STRIKE, STRIKE], "the first hits");
    // Without the push
    for (const mob of [a, b, c, d]) mob.clearVelocity();
    a.teleport(t.at(0.5, 0, 0.5 + 4.7));
    b.teleport(t.at(0.5 - 3, 0, 0.5 + 4.7));
    c.teleport(t.at(0.5, 0, 0.5 - 1.5));
    const beef = place(t, COW, 2.1, 0.5);
    await t.wait(1);
    full(beef);
    d.remove();
    cow.remove();
    await t.wait(6);
    const lost = [a, b, c, beef].map((mob) => healthOf(mob).effectiveMax - healthOf(mob).currentValue);
    same(t, lost, [14, 7, 14, 0], "a step back, far away, behind the player, and somebody who came later");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [1, 1], "the wear");
    // Nobody is left
    for (const mob of [b, c, beef]) mob.remove();
    await strikeAll(t, player, [[a, 0, 2]], { ticks: 1 });
    a.teleport(t.at(0.5, 0, 0.5 + 9));
    await t.wait(6);
    t.equal(healthOf(a).effectiveMax - healthOf(a).currentValue, 7, "somebody who got away alone");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [2, 1], "the wear after that");
});

test("whom a one-two spares", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 12), front = [cow, 0, 2];
    await t.wait(10);
    const tame = (mob, who = friend) => mob.getComponent("minecraft:tameable").tame(who), PLACES = [[2.1, 0.5], [-2.1, 0.5], [1.5, 1.9], [-1.5, 1.9]];
    const around = async (expected, kinds) => {
        const mobs = kinds.map(([type, prepare], i) => [place(t, type, ...PLACES[i]), ...PLACES[i], type, prepare]);
        await t.wait(3);
        for (const [mob, , , , prepare] of mobs) prepare?.(mob);
        await t.wait(2);
        const losses = await strikeAll(t, player, [front, ...mobs.map(([mob, x, z]) => [mob, x, z])]);
        t.log(kinds.map(([type]) => type).join(), losses);
        mobs.forEach(([mob, , , type], i) => {
            t.ok(mob.isValid, `${type} is still there`);
            const { 0: first, 3: second } = losses[i + 1];
            t.ok(expected ? first > 0 && second > 0 : first === undefined && second === undefined, `${type} beside: ${JSON.stringify(losses[i + 1])}`);
        });
        same(t, losses[0], ONE_TWO, "the one that was clicked on");
        mobs.forEach(([mob]) => mob.remove());
    };
    await around(false, [[`${M}villager_v2`], [`${M}wandering_trader`], [`${M}iron_golem`], [`${M}snow_golem`]]);
    await around(false, [[`${M}copper_golem`], [`${Q}barista`], [`${M}wolf`, tame], [`${M}cat`, tame]]);
    await around(false, [[COW, (mob) => mob.getComponent("minecraft:leashable").leashTo(friend)], [`${M}wolf`, (mob) => tame(mob, player)], [`${M}horse`, (mob) => mob.getComponent("minecraft:tamemount").tameToPlayer(false, friend)], [`${M}parrot`, tame]]);
    await around(true, [[`${M}zombie_pigman`], [`${M}pig`], [`${M}panda`], [`${M}wolf`]]);
    await around(true, [[`${M}husk`], [`${M}polar_bear`], [`${M}goat`], [`${Q}iron_gremlin`]]);
    await around(true, [[`${M}zombie_villager_v2`], [`${Q}angry_red_mushling`], [`${M}creeper`], [`${M}piglin_brute`]]);
    // Things are not hit, but fall apart as soon as one clicks on them
    const things = ["armor_stand", "boat", "minecart", "ender_crystal"].map((name, i) => [t.dimension.spawnEntity(M + name, t.at(0.5 + PLACES[i][0], 0, 0.5 + PLACES[i][1])), name]);
    same(t, (await strikeAll(t, player, [front]))[0], ONE_TWO, "a cow among things");
    for (const [thing, name] of things) {
        t.ok(thing.isValid, `the ${name} is still there`);
        thing.remove();
    }

    // But everybody whom one clicks on gets both hits
    for (const [type, prepare] of [[`${M}villager_v2`], [`${M}wolf`, tame], [COW, (mob) => mob.getComponent("minecraft:leashable").leashTo(friend)]]) {
        const mob = place(t, type, 0, 2);
        await t.wait(2);
        prepare?.(mob);
        const losses = await strikeAll(t, player, [[mob, 0, 2], [cow, 1.8, 1.5]]);
        same(t, losses, [ONE_TWO, ONE_TWO], `a click on ${type}`);
        mob.remove();
    }
}, { ticks: 900 });

test("riders and mounts in reach", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 12);
    await t.wait(10);
    const ride = (mount, rider) => mount.getComponent("minecraft:rideable").addRider(rider);
    // Both of them can be hit
    const spider = place(t, `${M}spider`, 1.9, 1), skeleton = place(t, `${M}skeleton`, 1.9, 1);
    await t.wait(2);
    full(skeleton);
    ride(spider, skeleton);
    const jockey = await strikeAll(t, player, [[cow, 0, 2], [spider, 1.9, 1]], { ticks: 0 });
    await t.wait(9);
    t.log("a spider with a rider", jockey, [spider, skeleton].map((mob) => healthOf(mob).effectiveMax - healthOf(mob).currentValue));
    for (const mob of [spider, skeleton]) {
        t.near(healthOf(mob).effectiveMax - healthOf(mob).currentValue, 14, 1, `both hits on a ${mob.typeId}`);
        mob.remove();
    }
    // The player's own mount, and somebody in the same boat
    const horse = place(t, `${M}horse`, 0, 0);
    await t.wait(2);
    horse.getComponent("minecraft:tamemount").tameToPlayer(false, player);
    ride(horse, player);
    await t.wait(15);
    full(cow);
    full(horse);
    cow.teleport(t.at(0.5, 0, 3));
    next(player, 1);
    await t.wait(1);
    same(t, await watch(t, [cow, horse], 9, () => player.attackEntity(cow)), [ONE_TWO, NOTHING], "on a horse");
    horse.remove();
    const boat = t.spawn(`${M}boat`, 0, 0, 0);
    await t.wait(2);
    ride(boat, player);
    ride(boat, friend);
    await t.wait(15);
    t.equal(boat.getComponent("minecraft:rideable").getRiders().length, 2, "how many are in the boat");
    full(cow);
    cow.teleport(t.at(0.5, 0, 3));
    next(player, 1);
    await t.wait(1);
    same(t, await watch(t, [cow, friend], 9, () => player.attackEntity(cow)), [ONE_TWO, NOTHING], "in a boat");
    t.ok(boat.isValid, "the boat is still there");
});

test("other players in reach", async (t) => {
    const { player, cow } = await crowd(t), victim = t.player(0, 0, 8), front = [cow, 0, 2], beside = [victim, 1.5, 1.5];
    await t.wait(20);
    const losses = async (message, options) => {
        const both = await strikeAll(t, player, [front, beside], options);
        t.log(message, both[1]);
        if (!options?.step) same(t, both[0][0] > 0, true, `${message}: the cow is hit`);
        return both[1];
    };
    same(t, await losses("without armor"), ONE_TWO, "a player beside");
    clothe(t, victim, IRON);
    const armored = await losses("iron armor");
    t.near(armored[0], 3.78, 0.01, "the first hit on iron armor");
    t.near(armored[3], 3.78, 0.01, "the second hit on iron armor");
    same(t, armorOf(victim).map(wearOf), [2, 2, 2, 2], "how much the armor is worn");
    clothe(t, victim);
    same(t, await losses("yellow hearts", { before: () => victim.addEffect("absorption", 400, { amplifier: 3 }) }), NOTHING, "no red hearts");
    t.near(await yellowLeft(t, victim), 2, 0.02, "what is left of the yellow ones");
    same(t, await losses("a few yellow hearts", { before: () => victim.addEffect("absorption", 400, { amplifier: 1 }) }), { 3: 6 }, "what 14 do to 8 yellow hearts");
    victim.removeEffect("absorption");
    for (const [red, left] of [[10, true], [20, false]]) {
        t.wear(victim, "Offhand", `${M}totem_of_undying`);
        await losses("a totem", { before: () => healthOf(victim).setCurrentValue(red) });
        t.equal(other(victim)?.typeId, left ? undefined : `${M}totem_of_undying`, `the totem of somebody with ${red} health`);
        t.ok(t.health(victim) > 0, "the player lives");
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
    }
    t.wear(victim, "Offhand", `${M}shield`);
    victim.isSneaking = true;
    await t.wait(20);
    same(t, await losses("a shield that is turned away", { before: () => victim.teleport(victim.location, { rotation: { x: 0, y: 0 } }) }), ONE_TWO, "a shield that is turned away");
    restore(t, [front, beside]);
    victim.lookAtEntity(player);
    next(player, 1);
    await t.wait(13);
    same(t, await watch(t, [cow, victim], 9, () => player.attackEntity(cow)), [ONE_TWO, NOTHING], "behind a shield");
    t.equal(wearOf(other(victim)), 8, "how much the shield is worn");
    victim.isSneaking = false;
    t.wear(victim, "Offhand", undefined);
    victim.setGameMode(GameMode.Creative);
    same(t, await losses("in creative mode"), NOTHING, "somebody in creative mode");
    victim.setGameMode(GameMode.Survival);
    const died = [], hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
    await losses("with little health", { before: () => healthOf(victim).setCurrentValue(10) });
    world.afterEvents.entityDie.unsubscribe(hook);
    same(t, died, [entityAttack, player.name], "who killed somebody beside");
}, { ticks: 700 });

test("players in reach are safe without PvP", async (t) => {
    const { player, cow } = await crowd(t), victim = t.player(0, 0, 8), all = [[cow, 0, 2], [victim, 1.5, 1.5]];
    await t.wait(20);
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    world.gameRules.pvp = false;
    same(t, await strikeAll(t, player, all), [ONE_TWO, NOTHING], "without PvP");
    world.gameRules.pvp = true;
    same(t, await strikeAll(t, player, all), [ONE_TWO, ONE_TWO], "with PvP");
}, { alone: true });

test("each katana uses its enchantments on everybody", async (t) => {
    const { player, cow } = await crowd(t), husk = place(t, `${M}husk`, 1.7, 1.5), bug = place(t, `${M}silverfish`, -1.8, 1.5);
    const all = [[cow, 0, 2], [husk, 1.7, 1.5], [bug, -1.8, 1.5]];
    await t.wait(2);
    // Some of them come with armor
    for (const slot of ["head", "chest", "legs", "feet"]) husk.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`);
    const hit = (main, off, options) => {
        arm(t, player, made(KATANA, main), made(KATANA, off));
        return strikeAll(t, player, all, options);
    };
    const plain = (await hit({}, {}))[1], smite = (await hit({ smite: 2 }, { smite: 5 }))[1];
    t.log("a husk beside", { plain, smite });
    t.near(plain[3], plain[0], 0.01, "two plain katanas on a husk");
    t.near(smite[0] - plain[0], 5, 0.1, "smite 2 on a husk, which has a little armor of its own");
    t.near(smite[3] - plain[0], 12, 0.2, "smite 5 on a husk");
    const both = await hit({ sharpness: 5 }, { bane_of_arthropods: 2 });
    same(t, [both[0], both[2]], [{ 0: 13, 3: 7 }, { 0: 13, 3: 12 }], "sharpness in one hand and bane of arthropods in the other");
    t.ok(bug.getEffect("slowness") !== undefined, "the silverfish is slow");
    const fires = () => [cow, husk, bug].map((mob) => mob.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0);
    await hit({ fire_aspect: 2 }, {}, { ticks: 2 });
    t.log("fire aspect of the first one", fires());
    for (const ticks of fires()) t.near(ticks, 157, 4, "how long they burn from the first katana");
    await hit({}, { fire_aspect: 1 }, { ticks: 4 });
    t.log("fire aspect of the other one", fires());
    for (const ticks of fires()) t.near(ticks, 78, 4, "how long they burn from the other katana");
    // All of them are pushed as far as by a click
    const far = all.map(([, x, z]) => Math.hypot(x, z));
    const pushed = async (main, off, options) => {
        await hit(main, off, options);
        return all.map(([mob], i) => round(Math.hypot(mob.location.x - t.at(0.5, 0, 0).x, mob.location.z - t.at(0, 0, 0.5).z) - far[i]));
    };
    for (const [name, main, options] of [["plain", {}], ["knockback 1", { knockback: 1 }], ["knockback 2", { knockback: 2 }], ["running", {}, { before: () => { player.isSprinting = true; } }]]) {
        const [clicked, ...others] = await pushed(main, {}, options);
        player.isSprinting = false;
        t.log("pushed", name, clicked, others);
        for (const other of others) t.near(other, clicked, clicked * 0.1, `how far the others fly: ${name}`);
    }
    const [once, twice] = [await pushed({}, {}), await pushed({}, { knockback: 2 })];
    t.log("pushed by the other katana", once, twice);
    once.forEach((one, i) => t.near(twice[i], one, 0.1, "knockback of the other katana"));
    // Falling
    arm(t, player, KATANA, KATANA);
    restore(t, all);
    await t.wait(13);
    restore(t, all);
    player.teleport(t.at(0.5, 2, 0.5), { rotation: { x: 30, y: 0 } });
    next(player, 1);
    await t.wait(4);
    const falling = await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(cow));
    t.log("falling", falling);
    same(t, [falling[0], falling[2]], [{ 0: 10.5, 3: 7 }, { 0: 10.5, 3: 7 }], "a critical one-two");
}, { ticks: 700 });

test("some die from the first hit of a one-two", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.6, 1.6), 1.6, 1.6], [place(t, COW, -1.6, 1.6), -1.6, 1.6]];
    same(t, await strikeAll(t, player, all, { before: () => healthOf(cow).setCurrentValue(5) }), [{ 0: 5 }, ONE_TWO, ONE_TWO], "the clicked one dies at once");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [1, 1], "the wear");
    await t.wait(25);
    const [a, b] = all.slice(1);
    same(t, await strikeAll(t, player, [a, b], { before: () => [a, b].forEach(([mob]) => healthOf(mob).setCurrentValue(7)) }), [{ 0: 7 }, { 0: 7 }], "all of them die at once");
    same(t, [wearOf(t.held(player)), wearOf(other(player))], [2, 1], "nobody is left for the other katana");
    // The pattern goes on all the same
    const last = place(t, COW, 0, 2);
    await t.wait(2);
    full(last);
    player.attackEntity(last);
    await t.wait(4);
    t.equal(healthOf(last).effectiveMax - healthOf(last).currentValue, 14, "the other one-two");
    last.remove();

    // The small slimes come out of the dead one. They aren't hit
    await t.wait(20);
    const slime = place(t, `${M}slime`, 0, 2.2);
    await t.wait(3);
    slime.triggerEvent("minecraft:entity_spawned");
    await t.wait(13);
    healthOf(slime).setCurrentValue(3);
    next(player, 1);
    await t.wait(1);
    player.attackEntity(slime);
    const struck = new Set(), hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity }) => struck.add(hurtEntity.id));
    await t.wait(40);
    world.afterEvents.entityHurt.unsubscribe(hook);
    const small = t.entities(`${M}slime`).filter((one) => one.id !== slime.id);
    t.log("small slimes", small.length);
    t.ok(small.length > 1, "there are small slimes");
    t.ok(!small.some((one) => struck.has(one.id)), "nobody hits them");

    // What the dead ones leave
    t.entities("minecraft:slime").forEach((one) => one.remove());
    const beef = {};
    for (const [name, looting] of [["plain", {}], ["looting", { looting: 3 }]]) {
        t.entities("minecraft:item").forEach((item) => item.remove());
        player.runCommand("clear @s beef");
        arm(t, player, made(KATANA, looting), KATANA);
        for (let i = 0; i < 8; i++) {
            const mobs = [[0, 2], [1.6, 1.6], [-1.6, 1.6], [2.2, 0.4], [-2.2, 0.4]].map(([x, z]) => [t.dimension.spawnEntity(COW, t.at(0.5 + x, 0, 0.5 + z)), x, z]);
            const losses = await strikeAll(t, player, mobs, { wait: 2, ticks: 1, before: () => mobs.forEach(([mob]) => healthOf(mob).setCurrentValue(5)) });
            same(t, losses, mobs.map(() => ({ 0: 5 })), "five cows at once");
        }
        await t.wait(25);
        beef[name] = t.dropped(`${M}beef`) + t.carried(player, `${M}beef`);
    }
    t.log("beef of 40 cows", beef);
    t.ok(beef.looting > beef.plain * 1.3, "looting for all of them");
}, { ticks: 900 });

test("big ones and bosses in reach", async (t) => {
    const { player, cow } = await crowd(t);
    for (const [type, x, z] of [[`${M}ender_dragon`, 0, 9], [`${M}wither`, 1.9, 1.5], [`${M}ravager`, 2, 2], [`${M}ghast`, 0, 4.5], [`${M}warden`, 1.9, 1.5], [`${Q}ore_jock`, 1.9, 1.5], [LORD, 2.3, 2]]) {
        const mob = place(t, type, x, z);
        await t.wait(4);
        if (type === LORD) for (const [hook, number] of [["act", 0], ["next_spores", 100000], ["next_smash", 100000]]) mob.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
        if (type === `${M}wither`) await t.wait(230);
        // What a click on this one does. Some of them fly away in the meantime
        arm(t, player, KATANA, KATANA);
        const back = { before: () => mob.teleport(t.at(0.5 + x, 0, 0.5 + z)) };
        const [clicked] = await strikeAll(t, player, [[mob, x, z]], back);
        // They also hurt the cow, and then a click does nothing to it
        let first = {}, beside = {};
        for (let i = 0; i < 5 && first[0] !== 7; i++) [first, beside] = await strikeAll(t, player, [[cow, -1, 0.8], [mob, x, z]], back);
        t.log(type, { clicked, first, beside });
        t.ok(beside[0] > 0, `${type} is hit`);
        t.near(beside[0], clicked[0], 0.02, `the first hit on ${type}`);
        t.near(beside[3], clicked[3], 0.02, `the second hit on ${type}`);
        t.equal(Object.keys(beside).join(), "0,3", `how often ${type} is hit`);
        mob.remove();
        t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] }).forEach((e) => { if (e.id !== cow.id) e.remove(); });
    }
}, { ticks: 1200 });

test("when the pattern starts over", async (t) => {
    const { player, cow } = await crowd(t), spare = [[cow, 0, 2]];
    /** Whether a click is a strike or a one-two. */
    const strikes = async () => {
        restore(t, spare);
        player.lookAtEntity(cow);
        const [losses] = await watch(t, [cow], 5, () => player.attackEntity(cow));
        t.ok(losses[0] === 7 && (losses[3] === 7 || losses[3] === undefined), `a click: ${JSON.stringify(losses)}`);
        return losses[3] ? "one-two" : "strike";
    };
    /** After a strike, what the next click is that comes so many ticks later. */
    const after = async (ticks, change = async () => {}) => {
        await t.wait(35);
        t.equal(await strikes(), "strike", "the first click after a long time");
        const start = system.currentTick - 5;
        await change();
        await t.wait(start + ticks - system.currentTick);
        t.equal(system.currentTick - start, ticks, "how late the next one is");
        return strikes();
    };
    t.equal(await after(10), "one-two", "10 ticks later");
    t.equal(await after(30), "one-two", "30 ticks later");
    t.equal(await after(31), "strike", "31 ticks later");
    const between = async (message, expected, change) => t.equal(await after(20, change), expected, message);
    await between("another slot for a moment", "strike", async () => {
        player.selectedSlotIndex = 4;
        await t.wait(2);
        player.selectedSlotIndex = 0;
    });
    await between("the other hand is empty for a moment", "strike", async () => {
        arm(t, player, KATANA);
        await t.wait(2);
        arm(t, player, KATANA, KATANA);
    });
    await between("something else in the main hand for a moment", "strike", async () => {
        arm(t, player, SWORD, KATANA);
        await t.wait(2);
        arm(t, player, KATANA, KATANA);
    });
    await between("a click into the air", "one-two", async () => {
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 180 } });
        await t.wait(1);
        player.attack();
    });
    const stand = t.spawn(`${M}armor_stand`, -1, 0, 1), boat = t.spawn(`${M}boat`, 2, 0, 1);
    await between("clicks on things", "one-two", async () => {
        for (const thing of [stand, boat]) player.attackEntity(thing);
        await t.wait(1);
    });
    const beside = place(t, COW, 1.8, 1.5);
    spare.push([beside, 1.8, 1.5]);
    await between("a click that comes too early", "one-two", async () => {
        tap(player, beside);
        await t.wait(4);
        t.equal(healthOf(beside).effectiveMax - healthOf(beside).currentValue, 7, "what it does");
    });
    await between("death", "strike", async () => {
        world.gameRules.keepInventory = true;
        t.cleanup.push(() => { world.gameRules.keepInventory = false; });
        player.kill();
        await t.wait(1);
        player.respawn();
        await t.wait(1);
        arm(t, player, KATANA, KATANA);
        player.teleport(t.at(0.5, 0, 0.5));
    });
    await between("another dimension", "strike", async () => {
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
        await t.wait(5);
    }
    t.equal(seen.join(), "strike,one-two,one-two,strike,one-two,one-two,strike", "seven clicks");
}, { ticks: 1500, alone: true });

test("the next click lands on all of them again", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.6, 1.6), 1.6, 1.6], [place(t, COW, -1.6, 1.6), -1.6, 1.6]];
    const ten = async (target) => {
        await t.wait(35);
        const lost = [0, 0, 0];
        for (let i = 0; i < 10; i++) {
            restore(t, all);
            await t.wait(1);
            const victim = all[target(i)][0];
            player.lookAtEntity(victim);
            (await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(victim))).forEach((losses, k) => { lost[k] += sum(losses); });
        }
        return lost;
    };
    const worn = () => [wearOf(t.held(player)), wearOf(other(player))];
    same(t, await ten(() => 0), [112, 84, 84], "ten clicks on the one in the middle");
    same(t, worn(), [10, 6], "how much the katanas are worn");
    const turning = await ten((i) => i % 3);
    t.log("ten clicks on one after the other", turning);
    t.equal(turning.reduce((a, b) => a + b), 4 * 7 + 6 * 3 * 14, "ten clicks on one after the other");
    same(t, worn(), [20, 12], "how much they are worn then");
});

test("clicks that come late and in bunches", async (t) => {
    const { player, cow } = await crowd(t), all = [[cow, 0, 2], [place(t, COW, 1.6, 1.6), 1.6, 1.6], [place(t, COW, -1.6, 1.6), -1.6, 1.6]], [, [beside], [third]] = all;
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
    await bunch("twice on the same one", [ONE_TWO, ONE_TWO, ONE_TWO], [cow, cow]);
    await bunch("on two at once", [ONE_TWO, ONE_TWO, ONE_TWO], [cow, beside]);
    await bunch("a strike and another click at once", [STRIKE, STRIKE, NOTHING], [cow, beside], 0);
    // The last one-two was 9 ticks ago, and somebody new comes. The others can only be hurt a tick later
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
    same(t, losses, [ONE_TWO, { 1: 7, 3: 7 }, { 1: 7, 3: 7 }, { 1: 7, 3: 7 }], "nine ticks later");
    fourth.remove();
    // One taps on somebody at the edge of the screen, and still looks ahead
    restore(t, all);
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(13);
    restore(t, all);
    next(player, 1);
    await t.wait(1);
    same(t, await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(beside)), [ONE_TWO, ONE_TWO, ONE_TWO], "a click on somebody at the side");
});

test("the others were hurt a moment before", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(4, 0, 4), beside = place(t, COW, 1.6, 1.6), all = [[cow, 0, 2], [beside, 1.6, 1.6]];
    await t.wait(20);
    const earlier = async (damage, ago) => {
        restore(t, all);
        await t.wait(13);
        restore(t, all);
        next(player, 1);
        await t.wait(1);
        beside.applyDamage(damage, { cause: entityAttack, damagingEntity: friend });
        if (ago) await t.wait(ago);
        return (await watch(t, all.map(([mob]) => mob), 9, () => player.attackEntity(cow)))[1];
    };
    // Like a click, the first hit only adds what it is stronger
    same(t, await earlier(4, 4), { 0: 3, 3: 7 }, "after a weak hit");
    same(t, await earlier(8, 4), NOTHING, "after a strong hit");
    same(t, await earlier(8, 9), { 1: 7, 3: 7 }, "a tick before they can be hurt again");
    same(t, await earlier(8, 11), ONE_TWO, "a while ago");
});

test("two players with two katanas at the same mobs", async (t) => {
    const { player, cow } = await crowd(t), friend = t.player(0, 0, 5), all = [[cow, 0, 2.4], [place(t, COW, 1.6, 2.4), 1.6, 2.4], [place(t, COW, -1.6, 2.4), -1.6, 2.4]];
    await t.wait(20);
    arm(t, friend, KATANA, KATANA);
    friend.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const both = async (gap, targets = [cow, cow]) => {
        restore(t, all);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        friend.teleport(t.at(0.5, 0, 5.5), { rotation: { x: 0, y: 180 } });
        await t.wait(13);
        restore(t, all);
        next(player, 1);
        next(friend, 1);
        await t.wait(1);
        const worn = [player, friend].map((one) => wearOf(other(one)));
        system.runTimeout(() => friend.attackEntity(targets[1]), gap);
        if (!gap) await t.wait(1);
        const losses = await watch(t, all.map(([mob]) => mob), gap + 9, () => player.attackEntity(targets[0]));
        return { lost: losses.map(sum), worn: [player, friend].map((one, i) => wearOf(other(one)) - worn[i]) };
    };
    // Whoever comes too early hits nobody, as with any sword
    for (const [gap, targets, lost, worn] of [[5, undefined, [14, 14, 14], [1, 0]], [10, undefined, [28, 28, 28], [1, 1]], [1, [cow, all[1][0]], [14, 14, 14], [1, 0]]]) {
        const found = await both(gap, targets);
        t.log("the other one", gap, "ticks later", found);
        same(t, found, { lost, worn }, `the other one ${gap} ticks later`);
    }
    // At the same moment: each one hits first where he clicked
    restore(t, all);
    await t.wait(13);
    restore(t, all);
    next(player, 1);
    next(friend, 1);
    await t.wait(1);
    const losses = await watch(t, all.map(([mob]) => mob), 9, () => {
        player.attackEntity(cow);
        friend.attackEntity(all[1][0]);
    });
    t.log("at the same moment", losses);
    same(t, losses.map((one) => one[0]), [7, 7, 7], "the first hits at the same moment");
    same(t, losses.map(sum), [14, 14, 14], "both hits at the same moment");
    t.ok(t.health(player) === 20 && t.health(friend) === 20, "they don't reach each other");
});

test("thirty at once", async (t) => {
    const { player, cow } = await crowd(t), mobs = [[cow, 0, 2]];
    for (let i = 0; i < 30; i++) mobs.push([place(t, COW, -2 + i % 6 * 0.8, 1 + Math.floor(i / 6) * 0.3), -2 + i % 6 * 0.8, 1 + Math.floor(i / 6) * 0.3]);
    const ticks = async (step) => {
        restore(t, mobs);
        await t.wait(13);
        restore(t, mobs);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        next(player, step);
        await t.wait(1);
        const before = mobs.map(([mob]) => healthOf(mob).currentValue), times = [];
        player.attackEntity(cow);
        for (let i = 0, last = Date.now(); i < 6; i++) {
            await t.wait(1);
            times.push(Date.now() - last);
            last = Date.now();
        }
        return { times, lost: mobs.map(([mob], i) => round(before[i] - (mob.isValid ? healthOf(mob).currentValue : 0))) };
    };
    for (let i = 0; i < 3; i++) {
        const strike = await ticks(0), oneTwo = await ticks(1);
        t.log("milliseconds of each tick", { strike: strike.times, oneTwo: oneTwo.times });
        t.equal(oneTwo.lost.filter((lost) => lost === 14).length, 31, `how many get both hits: ${oneTwo.lost}`);
    }
    t.equal(wearOf(other(player)), 3, "how much the other katana is worn");
}, { ticks: 400 });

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
