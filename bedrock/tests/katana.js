import { BlockPermutation, Direction, EnchantmentType, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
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
/** A player in front of a victim, who gets hit from there again and again. */
async function pair(t, type = `${M}camel`, x = 0, z = 0) {
    const player = t.player(x, 0, z);
    await t.wait(10);
    const victim = still(t, type, x, z + 2);
    await t.wait(20);
    return { player, victim, x, z };
}
/** Stands them in front of each other. */
function face(t, { player, victim, x, z }) {
    player.teleport(t.at(x + 0.5, 0, z + 0.5));
    victim.teleport(t.at(x + 0.5, 0, z + 2.5));
    player.lookAtEntity(victim);
}
/** What happens in the ticks after a click: how much health is gone in which tick. */
async function click(t, two, ticks = 9) {
    const { player, victim } = two;
    let before = healthOf(victim)?.currentValue;
    const start = system.currentTick, losses = {};
    const look = () => {
        const now = victim.isValid ? healthOf(victim)?.currentValue ?? 0 : 0;
        if (Math.abs(now - before) > 0.0005) losses[system.currentTick - start] = round(before - now);
        before = now;
    };
    player.attackEntity(victim);
    look();
    for (let i = 0; i < ticks; i++) {
        await t.wait(1);
        look();
    }
    return losses;
}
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
/** Clicks every few ticks, and adds up what the victim loses. */
async function clicks(t, two, times, gap) {
    let lost = 0;
    for (let i = 0; i < times; i++) {
        full(two.victim);
        face(t, two);
        await t.wait(1);
        lost += sum(await click(t, two, gap - 2));
        const before = healthOf(two.victim).currentValue;
        await t.wait(1);
        lost += before - healthOf(two.victim).currentValue;
    }
    return round(lost);
}

test("one katana does what an iron sword does", async (t) => {
    const camel = await pair(t);
    const victims = { camel, husk: { ...camel, victim: still(t, `${M}husk`, 20) }, spider: { ...camel, victim: still(t, `${M}spider`, 30) } };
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
        [{}, "camel"], [{}, "husk"], [{}, "spider"], [{}, "camel", undefined, true], [{ sharpness: 1 }, "camel"], [{ sharpness: 5 }, "camel"], [{ smite: 4 }, "husk"], [{ smite: 4 }, "camel"],
        [{ bane_of_arthropods: 3 }, "spider"], [{ bane_of_arthropods: 3 }, "camel"], [{ fire_aspect: 2 }, "camel"], [{ knockback: 2 }, "camel"],
        [{}, "camel", ["strength", 100, { amplifier: 1 }]], [{}, "camel", ["weakness", 100, { amplifier: 0 }]], [{ sharpness: 5 }, "camel", ["weakness", 100, { amplifier: 1 }]],
    ]) {
        const sword = await measure(SWORD, enchantments, who, effect, falls), katana = await measure(KATANA, enchantments, who, effect, falls);
        t.log(enchantments, who, effect?.[0], falls ? "falling" : "", katana);
        if (!Object.keys(enchantments).length || enchantments.knockback) t.near(katana.far, sword.far, 0.3, "how far it is pushed");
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
        t.equal(t.block(0, 0, 2).typeId, "minecraft:dirt", `${type} in creative mode`);
    }
    t.equal(wrong.join(), "", "what a katana breaks in another way");
}, { ticks: 2400 });

test("research: when the health goes down", async (t) => {
    const two = await pair(t);
    const other = { ...two, victim: t.player(20, 0, 20) };
    await t.wait(5);
    arm(t, two.player, SWORD);
    const list = [], note = (name) => ({ hurtEntity, hitEntity }) => {
        const e = hurtEntity ?? hitEntity, h = e.getComponent("minecraft:health");
        if ([two.victim.id, other.victim.id].includes(e.id)) list.push(`${name} ${h?.currentValue} ${h?.effectiveMax}`);
    };
    const hooks = [[world.beforeEvents.entityHurt, "before"], [world.afterEvents.entityHurt, "after"], [world.afterEvents.entityHitEntity, "hit"]].map(([event, name]) => [event, event.subscribe(note(name))]);
    t.cleanup.push(() => hooks.forEach(([event, hook]) => event.unsubscribe(hook)));
    for (const one of [two, other]) {
        two.victim.teleport(t.at(20, 0, 10));
        const losses = await fresh(t, one);
        t.log("HEALTH", one.victim.typeId, list.splice(0), losses, healthOf(one.victim).currentValue);
    }
    for (const type of ["rail", "red_carpet", "lever", "snow_layer", "tnt", "slime", "ladder", "redstone_wire", "wheat", "waterlily", "deadbush", "reeds", "skeleton_skull", "bed", "cake", "flower_pot", "scaffolding", "wooden_button", "sapling", "oak_sapling", "brown_mushroom", "glow_lichen", "sweet_berry_bush", "seagrass", "kelp", "fire", "honey_block", "candle", "tripwire_hook", "powered_repeater", "unpowered_repeater", "nether_wart", "end_rod", "cactus", "chorus_plant", "cave_vines", "twisting_vines", "pink_petals", "leaf_litter", "decorated_pot", "turtle_egg", "frog_spawn", "hanging_roots", "pointed_dripstone", "resin_clump", "sea_pickle", "sniffer_egg", "tripWire", "trip_wire", "coral_fan", "tube_coral"]) try {
        const p = BlockPermutation.resolve(`${M}${type}`);
        t.log("SOFT", type, p.isLiquidBlocking("Water"), p.getTags().join());
    } catch { t.log("SOFT", type, "unknown"); }
});

test("ten clicks with two katanas", async (t) => {
    const two = await pair(t);
    const expected = { two: 20, one: 10, sword: 10 };
    for (const [name, main, off] of [["two", KATANA, KATANA], ["one", KATANA], ["sword", SWORD]]) {
        arm(t, two.player, main, off);
        await t.wait(13);
        const start = system.currentTick, lost = await clicks(t, two, 10, 10), took = system.currentTick - start;
        t.log(name, { lost, took, worn: [wearOf(t.held(two.player)), wearOf(other(two.player))] });
        t.near(lost, expected[name] * DAMAGE, 0.01, `what ten clicks do: ${name}`);
        t.equal(took, 100, "how long they take");
        t.equal(wearOf(t.held(two.player)), 10, `how much the first one is worn: ${name}`);
        if (off) t.equal(wearOf(other(two.player)), 10, "how much the other one is worn");
    }
    // The second hit comes three ticks after the first
    arm(t, two.player, KATANA, KATANA);
    same(t, await fresh(t, two, 30), { 0: DAMAGE, 3: DAMAGE }, "one click");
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
    t.near(found.two, found.sword * 2, 0.1, "two katanas");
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
    const two = await pair(t);
    for (const gap of [5, 3, 2]) {
        arm(t, two.player, KATANA, KATANA);
        await t.wait(13);
        const times = Math.floor(100 / gap), lost = await clicks(t, two, times, gap);
        await t.wait(4);
        t.log("every", gap, { lost, worn: [wearOf(t.held(two.player)), wearOf(other(two.player))] });
        t.ok(lost <= 20 * DAMAGE + 0.01 && lost >= 14 * DAMAGE, `a click every ${gap} ticks does ${lost}`);
        t.ok(wearOf(other(two.player)) <= 10, `hits of the other one: ${wearOf(other(two.player))}`);
    }
}, { ticks: 600 });

test("each katana has its own enchantments", async (t) => {
    const two = await pair(t);
    const husk = { ...two, victim: still(t, `${M}husk`, 20) }, spider = { ...two, victim: still(t, `${M}spider`, 30) };
    const away = (...some) => some.forEach(({ victim }) => victim.teleport(t.at(20, 0, 10)));
    const hit = async (who, main, off, ticks) => {
        away(...[two, husk, spider].filter((one) => one !== who));
        arm(t, two.player, made(KATANA, main), made(KATANA, off));
        return fresh(t, who, ticks);
    };
    same(t, await hit(two, {}, { sharpness: 5 }), { 0: 7, 3: 13 }, "sharpness 5 in the other hand");
    same(t, await hit(two, { sharpness: 5 }, {}), { 0: 13, 3: 7 }, "sharpness 5 in the main hand");
    same(t, await hit(two, { sharpness: 1 }, { sharpness: 3 }), { 0: 8, 3: 10 }, "both are sharp");
    same(t, await hit(two, {}, { smite: 5 }), { 0: 7, 3: 7 }, "smite on a camel");
    const undead = await hit(husk, {}, { smite: 2 }), alone = (await hit(husk, { smite: 2 }, {}))[0];
    t.near(undead[3], alone, 0.02, "smite on a husk");
    same(t, await hit(spider, {}, { bane_of_arthropods: 1 }), { 0: 7, 3: 9 }, "bane of arthropods on a spider");
    // How the game slows a spider down
    for (const [main, off] of [[{ bane_of_arthropods: 2 }, {}], [{}, { bane_of_arthropods: 2 }], [{}, {}]]) {
        spider.victim.removeEffect("slowness");
        await hit(spider, main, off, 4);
        const slow = spider.victim.getEffect("slowness");
        t.log("bane", main, off, slow && { level: slow.amplifier, ticks: slow.duration });
        t.equal(slow?.amplifier, main.bane_of_arthropods || off.bane_of_arthropods ? 3 : undefined, "how slow a spider is");
    }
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
    const two = await pair(t, `${M}husk`);
    two.player.getComponent("minecraft:inventory");
    const found = {};
    for (const [name, main, off] of [["plain", {}, {}], ["looting", {}, { looting: 3 }]]) {
        t.entities("minecraft:item").forEach((item) => item.remove());
        t.entities("minecraft:xp_orb").forEach((orb) => orb.remove());
        const level = two.player.getTotalXp();
        arm(t, two.player, made(KATANA, main), made(KATANA, off));
        let orbs = 0;
        for (let i = 0; i < 40; i++) {
            const victim = still(t, `${M}husk`, 0, 2);
            healthOf(victim).setCurrentValue(10);
            await t.wait(2);
            two.player.lookAtEntity(victim);
            two.player.attackEntity(victim);
            t.ok(healthOf(victim).currentValue > 0, "it lives after the first hit");
            await t.wait(4);
            t.ok(!victim.isValid || healthOf(victim).currentValue <= 0, "it is dead after the second one");
            orbs += t.entities("minecraft:xp_orb").length;
        }
        await t.wait(30);
        found[name] = { flesh: t.dropped(`${M}rotten_flesh`) + t.carried(two.player, `${M}rotten_flesh`), orbs, xp: two.player.getTotalXp() - level };
        two.player.runCommand("clear @s rotten_flesh");
    }
    t.log("forty husks", found);
    t.ok(found.looting.flesh > found.plain.flesh * 1.3, "looting of the other katana");
    t.ok(found.plain.orbs > 0 || found.plain.xp > 0, "experience");
}, { ticks: 900 });

test("katanas wear out and break, one after the other", async (t) => {
    const two = await pair(t);
    arm(t, two.player, KATANA, made(KATANA, {}, 249));
    same(t, await fresh(t, two), { 0: 7, 3: 7 }, "the last hit of the other katana");
    t.equal(other(two.player), undefined, "what is left of it");
    same(t, await fresh(t, two), { 0: 7 }, "the first one goes on alone");
    arm(t, two.player, made(KATANA, {}, 249), KATANA);
    same(t, await fresh(t, two), { 0: 7 }, "the last hit of the first katana");
    t.equal(t.held(two.player), undefined, "what is left of that");
    t.equal(wearOf(other(two.player)), 0, "the other one hasn't hit");
    arm(t, two.player, made(KATANA, { unbreaking: 3 }), made(KATANA, { unbreaking: 3 }));
    await t.wait(13);
    await clicks(t, two, 120, 10);
    const worn = [wearOf(t.held(two.player)), wearOf(other(two.player))];
    t.log("unbreaking 3, 120 hits each", worn);
    for (const wear of worn) t.near(wear, 30, 17, "how much they are worn");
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
    await between(() => victim.teleport(t.at(0.5, 0, 5.5)), "a little further away", { 0: 7, 3: 7 });
    await between(() => victim.teleport(t.at(0.5, 0, 9.5)), "too far away");
    await between(() => victim.addTag("still"), "a tag", { 0: 7, 3: 7 });
    arm(t, player, KATANA, KATANA);
    await fresh(t, two, 1);
    victim.remove();
    await t.wait(5);
    const next = still(t, `${M}camel`, 0, 2);
    await t.wait(10);
    player.lookAtEntity(next);
    player.attackEntity(next);
    await t.wait(1);
    player.disconnect();
    await t.wait(5);
    t.equal(healthOf(next).currentValue, healthOf(next).effectiveMax - 7, "the player has left");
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
    same(t, hurts.map((tick) => tick - hurts[0]), [0, 3], "how often the game is asked");
    t.equal(wearOf(other(player)), 1, "how much the other katana is worn");
}, { ticks: 500 });

test("two players with two katanas each", async (t) => {
    const two = await pair(t);
    const friend = t.player(0, 0, 4);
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
    for (let i = 0; i < 4; i++) {
        full(two.victim);
        two.player.attackEntity(two.victim);
        await t.wait(5);
        // The game protects it from this one
        friend.attackEntity(two.victim);
        await t.wait(6);
        two.victim.teleport(t.at(0.5, 0, 2.5));
        full(two.victim);
        friend.attackEntity(two.victim);
        await t.wait(11);
        two.victim.teleport(t.at(0.5, 0, 2.5));
    }
    t.log("hits", hits, [wearOf(other(two.player)), wearOf(other(friend))]);
    same(t, [wearOf(other(two.player)), wearOf(other(friend))], [4, 4], "how often the others hit");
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
        const one = await fresh(t, two);
        arm(t, player, KATANA, KATANA);
        const both = victim.isValid ? await fresh(t, two) : {};
        found[type] = { one, both };
        t.log(type, { one, both, worn: wearOf(other(player)) });
        if (type === LORD) {
            healthOf(victim).setCurrentValue(10);
            await t.wait(13);
            player.attackEntity(victim);
            await t.wait(4);
            t.equal(victim.isValid ? victim.getProperty(`${Q}act`) : 9, 9, "what a Shroom Lord does after the last hit");
        }
        if (victim.isValid) victim.remove();
        t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] }).forEach((e) => e.remove());
    }
    for (const [type, { one, both }] of Object.entries(found)) {
        if (type.includes("dragon") || type.includes("slime") || type.includes("gremlin") || type.includes("mushling")) continue;
        t.near(both[3], one[0], 0.02, `the second hit on ${type}`);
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
    same(t, await fresh(t, two), { 3: 6 }, "what 14 do to 8 yellow hearts and 20 red ones");
    victim.removeEffect("absorption");
    await t.wait(2);

    victim.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack("minecraft:totem_of_undying"));
    face(t, two);
    healthOf(victim).setCurrentValue(10);
    await t.wait(13);
    face(t, two);
    healthOf(victim).setCurrentValue(10);
    const before = healthOf(victim).currentValue;
    await click(t, two, 6);
    t.log("a totem", { before, after: healthOf(victim).currentValue, totem: other(victim)?.typeId, effects: victim.getEffects().map((e) => e.typeId) });
    t.equal(other(victim), undefined, "the totem is used up");
    t.ok(healthOf(victim).currentValue > 0, "the player lives");
    for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);

    const died = [];
    const hook = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => { if (deadEntity.id === victim.id) died.push(damageSource.cause, damageSource.damagingEntity?.name); });
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(hook));
    await t.wait(13);
    face(t, two);
    healthOf(victim).setCurrentValue(10);
    await click(t, two, 6);
    same(t, died, [entityAttack, player.name], "who killed the other player");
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
    const N = NUGGET, I = INGOT, S = "minecraft:stick";
    t.equal(await craft(t, 0, [N, N, N, N, N, N, N, N, N]), `${INGOT} 1`, "nine nuggets");
    t.equal(await craft(t, 4, [I]), `${NUGGET} 9`, "an ingot");
    t.equal(await craft(t, -4, ["", I, "", "", I, "", "", S, ""]), `${KATANA} 1`, "two ingots on a stick");
    t.equal(await craft(t, -8, ["", "iron_ingot", "", "", "iron_ingot", "", "", S, ""]), `${SWORD} 1`, "iron ingots still make a sword");
    t.equal(await craft(t, -12, ["", I, "", "", "iron_ingot", "", "", S, ""]), "", "one of each");
    await melting;
    t.log("furnaces", done);
    t.ok(done[10]?.startsWith(NUGGET) && done[12]?.startsWith(NUGGET) && !done[14], `what the furnaces make: ${JSON.stringify(done)}`);

    const player = t.player(0, 0, 6);
    await t.wait(5);
    for (const [have, want] of [[DUST, NUGGET], [NUGGET, INGOT], [INGOT, KATANA]]) {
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
