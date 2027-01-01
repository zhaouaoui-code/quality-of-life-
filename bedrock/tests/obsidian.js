import { Direction, EnchantmentType, GameMode, InputPermissionCategory, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const S = `${Q}obsidian_shuriken`;

/** The components of an item are gone as soon as nobody holds the item itself. */
const wornDown = (stack) => stack.getComponent("minecraft:durability").damage;

/** Some cows come as calves, which are easy to miss. */
const GROWN_UP = { spawnEvent: "minecraft:ageable_grow_up" };

const count = (container) => {
    let n = 0;
    for (let i = 0; i < container.size; i++) n += container.getItem(i)?.amount ?? 0;
    return n;
};

test("an obsidian chipper takes nine to twelve chips off a block", async (t) => {
    const p = t.player(0, 0, 0);
    const other = t.player(6, 0, 0);
    await t.wait(5);
    for (const one of [p, other]) one.setItem(new ItemStack(`${Q}obsidian_chipper`), 0, true);
    t.set(0, 0, 2, "minecraft:obsidian");
    t.set(6, 0, 2, "minecraft:obsidian");
    const chips = () => t.dropped(`${Q}obsidian_chip`) + t.carried(p, `${Q}obsidian_chip`) + t.carried(other, `${Q}obsidian_chip`);
    p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North);
    await t.wait(2);
    t.equal(t.block(0, 0, 2).typeId, `${Q}chipped_obsidian`, "what it turns into");
    t.equal(t.block(0, 0, 2).permutation.getAllStates()[`${Q}chips`], 1, "how many are off");
    t.equal(chips(), 1, "chips after one");
    for (let i = 0; i < 20; i++) { p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North); await t.wait(1); }
    t.ok(chips() <= 4, `not more often than every 8 ticks, but there are ${chips()}`);
    for (let i = 0; i < 400 && t.block(0, 0, 2).typeId !== "minecraft:air"; i++) { p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North); await t.wait(1); }
    t.equal(t.block(0, 0, 2).typeId, "minecraft:air", "the block in the end");
    const first = chips();
    t.ok(first >= 9 && first <= 12, `chips of a block: ${first}`);
    t.equal(wornDown(t.held(p)), first, "how much the chipper is worn down");
    t.log("chips of a block", first);
}, { ticks: 400 });

test("chipped obsidian that is mined", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    /** @returns {Promise<[number, number, number]>} */
    const mine = async (type, states, tool) => {
        t.set(0, 0, 2, type, states);
        p.setItem(tool, 0, true);
        await t.wait(3);
        p.breakBlock(t.at(0, 0, 2));
        let ticks = 0;
        while (t.block(0, 0, 2).typeId === type && ticks < 300) { await t.wait(1); ticks++; }
        await t.wait(4);
        const result = [ticks, t.dropped(`${Q}obsidian_chip`) + t.carried(p, `${Q}obsidian_chip`), t.dropped(type) + t.carried(p, type)];
        for (const item of t.entities("minecraft:item")) item.remove();
        p.getComponent("minecraft:inventory").container.clearAll();
        return /** @type {any} */ (result);
    };
    const pick = (enchantment, level) => {
        const stack = new ItemStack("minecraft:diamond_pickaxe");
        if (enchantment) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(enchantment), level });
        return stack;
    };
    const whole = await mine("minecraft:obsidian", {}, pick("efficiency", 5));
    const chipped = await mine(`${Q}chipped_obsidian`, { [`${Q}chips`]: 3 }, pick("efficiency", 5));
    const silky = await mine(`${Q}chipped_obsidian`, { [`${Q}chips`]: 3 }, pick("silk_touch", 1));
    const nearlyGone = await mine(`${Q}chipped_obsidian`, { [`${Q}chips`]: 11 }, pick("efficiency", 5));
    t.log("whole", whole, "chipped", chipped, "silky", silky, "nearly gone", nearlyGone);
    t.near(chipped[0], whole[0], 6, "ticks to mine it");
    t.equal(chipped[1], 6, "chips of one that six are left of");
    t.equal(silky[1], 6, "chips with Silk Touch");
    t.equal(chipped[2] + silky[2], 0, "blocks that drop");
    t.equal(nearlyGone[1], 0, "chips of one that has given all");
}, { ticks: 1200 });

/** Somebody with shuriken in the hand. @param {any} t @param {number} x @param {number} z @param {string | ItemStack} [item] @param {number} [amount] @param {any} [options] */
async function thrower(t, x, z, item = S, amount = 3, options) {
    const p = t.player(x, 0, z, options);
    await t.wait(4);
    p.setItem(typeof item === "string" ? new ItemStack(item, amount) : item, 0, true);
    await t.wait(2);
    return p;
}

test("a shuriken flies, sticks, and can be picked up", async (t) => {
    const p = await thrower(t, 0, -8, S, 2);
    t.fill(-3, 0, 2, 3, 4, 2, "minecraft:oak_planks");
    p.lookAtLocation(t.at(0.5, 2, 2));
    await t.wait(3);
    // some of them shatter
    for (let n = 0; n < 15 && t.entities(S).length === 0; n++) {
        p.setItem(new ItemStack(S, 2), 0, true);
        t.ok(p.useItemInSlot(0), "can be thrown");
        await t.wait(2);
        t.equal(t.entities(S).length, 1, "flying");
        t.equal(t.carried(p, S), 1, "left");
        t.ok(p.getItemCooldown("quality_of_life_shuriken") > 20, `cooldown ${p.getItemCooldown("quality_of_life_shuriken")}`);
        p.useItemInSlot(0);
        await t.wait(1);
        t.equal(t.carried(p, S), 1, "none goes during the cooldown");
        await t.wait(28);
    }
    const [one] = t.entities(S);
    const at = t.relative(one.location);
    t.near(at.z, 2, 0.6, "sticks in the wall");
    t.equal(one.getProperty(`${Q}stuck`), true, "stuck");
    await t.wait(40);
    t.near(t.relative(one.location).y, at.y, 0.01, "stays there");
    // nothing can destroy it
    p.attackEntity(one);
    one.applyDamage(5);
    const arrow = t.spawn("minecraft:arrow", 0, 2, -1);
    arrow.applyImpulse({ x: 0, y: at.y - t.relative(arrow.location).y, z: 1.5 });
    await t.wait(10);
    t.ok(one.isValid, "survives blows and arrows");
    t.near(t.relative(one.location).y, at.y, 0.01, "and doesn't move");
    // the world is closed and opened again, and the wall is gone
    system.sendScriptEvent(`${Q}obsidian_restart`, "");
    await t.wait(4);
    t.fill(-3, 0, 2, 3, 4, 2, "minecraft:air");
    await t.wait(25);
    t.near(t.relative(one.location).y, 0, 0.05, "on the ground");
    p.teleport(one.location);
    await t.wait(10);
    t.equal(t.carried(p, S), 2, "picked up");
    t.equal(t.entities(S).length, 0, "none lies there any more");
}, { ticks: 800 });

test("shuriken are gone once nobody is near", async (t) => {
    // land that is only loaded for this test
    const far = { x: t.origin.x, y: t.origin.y, z: t.origin.z + 600 };
    const load = async () => {
        t.dimension.runCommand(`tickingarea add circle ${far.x} ${far.y} ${far.z} 2 shuriken_far true`);
        await t.until(() => t.dimension.isChunkLoaded(far), 200, "loading");
        await t.wait(10);
    };
    t.cleanup.push(() => t.dimension.runCommand("tickingarea remove shuriken_far"));
    // somebody has to be in the world
    t.player(0, 0, 0);
    await load();
    const lies = () => t.dimension.getEntities({ type: S, location: far, maxDistance: 30 });
    t.spawn(S, 0, 2, 600).getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    await t.wait(260);
    t.equal(lies().map((e) => e.getProperty(`${Q}stuck`)).join(), "true", "it lies there");
    t.dimension.runCommand("tickingarea remove shuriken_far");
    await t.until(() => !t.dimension.isChunkLoaded(far), 400, "unloading");
    await t.wait(20);
    await load();
    await t.wait(10);
    t.equal(lies().length, 0, "after coming back");
}, { ticks: 1500 });

test("what a shuriken does to somebody", async (t) => {
    const enchanted = (...enchantments) => {
        const stack = new ItemStack(`${Q}shuriken_pouch`);
        stack.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 9));
        stack.getComponent("minecraft:enchantable").addEnchantments(enchantments.map(([type, level]) => ({ type: new EnchantmentType(type), level })));
        return stack;
    };
    /** @type {[string, string | ItemStack, string, number][]} */
    const all = [["plain", S, "minecraft:cow", 7], ["a friend", S, "player", 7], ["power 3", enchanted(["power", 3]), "minecraft:iron_golem", 13], ["power 5, flame", enchanted(["power", 5], ["flame", 1]), "minecraft:iron_golem", 16], ["punch 2", enchanted(["punch", 2]), "minecraft:cow", 7]];
    const wrong = [];
    await Promise.all(all.map(async ([name, item, type, damage], i) => {
        const x = i * 7 - 14;
        const p = await thrower(t, x, -4, item);
        const target = type === "player" ? t.player(x, 0, 2) : t.spawn(type, x, 0, 2, type === "minecraft:cow" ? GROWN_UP : undefined);
        target.addEffect("slowness", 400, { amplifier: 20, showParticles: false });
        await t.wait(6);
        const health = t.health(target);
        const before = target.location;
        const middle = target.getAABB().center;
        p.lookAtLocation(middle);
        await t.wait(3);
        p.useItemInSlot(0);
        let burns = false;
        for (let n = 0; n < 16; n++) { await t.wait(1); burns ||= target.isValid && target.hasComponent("minecraft:onfire"); }
        const lost = health - t.health(target);
        t.log(name, "lost", lost, "burns", burns, "pushed", +flat(target.location, before).toFixed(2), "shuriken at", t.entities(S).map((e) => t.relative(e.location)).filter((l) => Math.abs(l.x - x) < 3));
        if (Math.abs(lost - damage) > (burns ? 1 : 0.01)) wrong.push([name, lost, damage]);
        if (burns !== name.includes("flame")) wrong.push([name, "burns", burns]);
    }));
    t.equal(JSON.stringify(wrong), "[]", "wrong");
}, { ticks: 300 });

test("a pouch with Flame lights things, and a shield stops shuriken", async (t) => {
    const fiery = new ItemStack(`${Q}shuriken_pouch`);
    fiery.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 9));
    fiery.getComponent("minecraft:enchantable").addEnchantments([{ type: new EnchantmentType("flame"), level: 1 }, { type: new EnchantmentType("punch"), level: 2 }]);
    const places = [-15, -5, 5, 15];
    t.fill(-15, 0, 3, -15, 1, 3, "minecraft:tnt");
    t.set(-5, 0, 3, "minecraft:campfire", { extinguished: true });
    t.set(5, 0, 3, "minecraft:candle");
    const blocker = t.player(15, 0, 3);
    await t.wait(4);
    t.wear(blocker, "Offhand", "minecraft:shield");
    blocker.lookAtLocation(t.at(15.5, 1.2, -4));
    blocker.isSneaking = true;
    const players = await Promise.all(places.map((x) => thrower(t, x, x === 15 ? -4 : 0, fiery.clone())));
    for (const [i, p] of players.entries()) p.lookAtLocation(t.at(places[i] + 0.5, [1, 0.3, 0.3, 1][i], 3.4));
    await t.wait(12);
    for (const p of players) p.useItemInSlot(0);
    await t.wait(1);
    t.ok(t.entities(S).every((e) => e.hasComponent("minecraft:onfire")), "they burn");
    await t.wait(20);
    t.log("TNT", t.block(-15, 1, 3).typeId, t.entities("minecraft:tnt").length, "campfire", t.block(-5, 0, 3).permutation.getAllStates(), "candle", t.block(5, 0, 3).permutation.getAllStates(), "who blocks", t.health(blocker), t.relative(blocker.location), blocker.hasComponent("minecraft:onfire"), "shuriken", t.entities(S).map((e) => [t.relative(e.location), e.hasComponent("minecraft:onfire")]));
    t.ok(t.block(-15, 1, 3).typeId === "minecraft:air" || t.block(-15, 0, 3).typeId === "minecraft:air", "the TNT is lit");
    t.equal(t.block(-5, 0, 3).permutation.getState("extinguished"), false, "the campfire is out");
    t.equal(t.block(5, 0, 3).permutation.getState("lit"), true, "the candle is lit");
    t.equal(`${t.health(blocker)} ${blocker.hasComponent("minecraft:onfire")}`, "20 false", "who holds up a shield");
}, { ticks: 200 });

test("every hit hurts", async (t) => {
    const pairs = await Promise.all(Array.from({ length: 9 }, async (_, i) => {
        const x = i * 4 - 16;
        const p = await thrower(t, x, -4);
        const cow = t.spawn("minecraft:cow", x, 0, 2, GROWN_UP);
        cow.addEffect("slowness", 4000, { amplifier: 20, showParticles: false });
        return { p, cow, x };
    }));
    let wrong = 0;
    for (let n = 0; n < 4; n++) {
        for (const { p, cow, x } of pairs) { cow.getComponent("minecraft:health").resetToMaxValue(); cow.teleport(t.at(x + 0.5, 0, 2.5)); cow.clearVelocity(); p.setItem(new ItemStack(S, 1), 0, true); p.lookAtLocation(cow.getAABB().center); }
        for (const e of t.entities(S)) e.remove();
        await t.wait(3);
        for (const { p } of pairs) p.useItemInSlot(0);
        await t.wait(30);
        const lost = pairs.map(({ cow }) => 10 - t.health(cow));
        wrong += lost.filter((one) => one !== 7).length;
    }
    t.equal(wrong, 0, "of 36 hits did something else");
}, { ticks: 400 });

test("a pouch that gets destroyed", async (t) => {
    const pouch = new ItemStack(`${Q}shuriken_pouch_filled`);
    pouch.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 3));
    t.set(0, 0, 0, "minecraft:cactus");
    t.set(0, -1, 0, "minecraft:sand");
    t.dimension.spawnItem(pouch, t.at(0.5, 1.2, 0.5)).clearVelocity();
    // it falls onto the cactus again, so it doesn't lie there for long
    let most = 0;
    for (let i = 0; i < 60; i++) {
        await t.wait(1);
        most = Math.max(most, t.dropped(S));
    }
    t.equal(most, 3, "what was in the pouch");
}, { ticks: 100 });

const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

test("one in four shurikens shatters", async (t) => {
    t.fill(-20, 0, 4, 20, 4, 4, "minecraft:oak_planks");
    const players = await Promise.all(Array.from({ length: 10 }, (_, i) => thrower(t, i * 4 - 18, 0)));
    for (const p of players) p.lookAtLocation({ x: p.location.x, y: p.location.y + 2, z: t.at(0, 0, 4).z });
    await t.wait(3);
    for (let n = 0; n < 8; n++) {
        for (const p of players) { p.setItem(new ItemStack(S, 2), 0, true); }
        await t.wait(1);
        for (const p of players) p.useItemInSlot(0);
        await t.wait(1);
        for (const p of players) t.equal(t.carried(p, S), 1, "left in a hand");
        await t.wait(30);
        const all = t.entities(S);
        t.log("thrown", n * 10 + 10, "left", all.length, "stuck", all.filter((e) => e.getProperty(`${Q}stuck`)).length, "first", all.slice(0, 2).map((e) => t.relative(e.location)));
    }
    const left = t.entities(S).length;
    t.log("left of 80", left);
    t.ok(left >= 46 && left <= 74, `of 80 are left: ${left}`);
}, { ticks: 400 });

test("glass, panes and vines", async (t) => {
    // four rows: glass, tinted glass, vines, and adventure mode
    for (const [x, block] of [[-12, "minecraft:glass"], [-4, "minecraft:tinted_glass"], [12, "minecraft:glass"]]) t.fill(Number(x) - 1, 0, 0, Number(x) + 1, 3, 0, String(block));
    t.fill(3, 0, 0, 5, 6, 0, "minecraft:stone");
    t.fill(3, 0, -1, 5, 6, -1, "minecraft:vine", { vine_direction_bits: 1 });
    t.fill(-20, 0, 6, 20, 5, 6, "minecraft:stone");
    t.log("vines at first", t.count(3, 0, -1, 5, 6, -1, "minecraft:vine"));
    const players = await Promise.all([-12, -4, 4, 12].map((x) => thrower(t, x, -6, S, 1, { mode: x === 12 ? GameMode.Adventure : GameMode.Survival })));
    for (const [i, p] of players.entries()) p.lookAtLocation(t.at(i * 8 - 11.5, 1.9, 0)); // it sinks a little on its way, and should not fly from one block of glass into the one below
    await t.wait(3);
    for (const p of players) p.useItemInSlot(0);
    await t.wait(20);
    t.log("lie at", t.entities(S).map((e) => t.relative(e.location)));
    t.equal(t.count(-13, 0, 0, -11, 3, 0, "minecraft:glass"), 11, "glass left");
    t.equal(t.dropped("minecraft:tinted_glass"), 1, "tinted glass that drops");
    t.equal(t.count(11, 0, 0, 13, 3, 0, "minecraft:glass"), 12, "glass left in adventure mode");
    const vines = t.count(3, 0, -1, 5, 6, -1, "minecraft:vine");
    t.log("vines left", vines, "dropped", t.dropped("minecraft:vine"));
    t.ok(vines < 21 && vines >= 15, `vines left: ${vines}`);
    t.equal(t.dropped("minecraft:vine"), 21 - vines, "vines that drop");
}, { ticks: 200 });

test("whoever walks over a shuriken", async (t) => {
    /** Throws one into the ground at z 0. */
    const put = async (x) => {
        const p = await thrower(t, x, -3, S, 1);
        for (let n = 0; n < 12; n++) {
            p.setItem(new ItemStack(S), 0, true);
            p.lookAtLocation(t.at(x + 0.5, 0, 0.5));
            await t.wait(2);
            p.useItemInSlot(0);
            await t.wait(10);
            const [one] = t.entities(S).filter((e) => Math.abs(t.relative(e.location).x - x) < 2);
            if (one) { p.teleport(t.at(x + 0.5, 0, -14)); return one; }
            await t.wait(22);
        }
        throw new Error("all of them shattered");
    };
    const [a, b, c] = await Promise.all([-10, 0, 10].map(put));
    t.log("lie at", [a, b, c].map((e) => t.relative(e.location)));
    const walks = t.player(-10, 0, 4);
    const sneaks = t.player(0, 0, 4);
    await t.wait(5);
    sneaks.isSneaking = true;
    walks.move(0, -1);
    sneaks.move(0, -1);
    const zombie = t.spawn("minecraft:zombie", 10, 0, 4);
    zombie.addEffect("fire_resistance", 1000);
    t.player(10, 0, -3);
    const before = t.health(zombie);
    // health comes back by itself
    const lowest = { walks: 20, sneaks: 20 };
    for (let i = 0; i < 60; i++) {
        await t.wait(1);
        lowest.walks = Math.min(lowest.walks, t.health(walks));
        lowest.sneaks = Math.min(lowest.sneaks, t.health(sneaks));
    }
    t.log("lowest", lowest, "have", t.carried(walks, S), t.carried(sneaks, S), "zombie", before, t.health(zombie), t.relative(zombie.location));
    t.equal(lowest.walks, 18, "health of who walks over it");
    t.equal(t.carried(walks, S), 1, "and has it then");
    t.equal(lowest.sneaks, 20, "health of who sneaks");
    t.equal(t.carried(sneaks, S), 1, "and has it then, too");
    // it wears a little armor of its own
    t.near(t.health(zombie), before - 1.8, 0.21, "health of a zombie");
}, { ticks: 400 });

/** How many shuriken are in a pouch. The item has to stay while its container is used. */
function filling(pouch) {
    const n = count(pouch.getComponent("minecraft:inventory").container);
    return pouch.amount === 1 ? n : -1;
}

test("the pouch", async (t) => {
    const pouch = new ItemStack(`${Q}shuriken_pouch`);
    const inside = pouch.getComponent("minecraft:inventory").container;
    let left = 0;
    for (let i = 0; i < 6; i++) left += inside.addItem(new ItemStack(S, 3))?.amount ?? 0;
    t.equal(`${filling(pouch)} and ${left}`, "16 and 2", "how many fit");
    let refused = false;
    try { inside.addItem(new ItemStack("minecraft:cobblestone")); } catch { refused = true; }
    t.ok(refused, "takes only shuriken");
    const p = await thrower(t, 0, 0, pouch);
    await t.wait(15);
    t.equal(`${t.held(p).typeId} ${filling(t.held(p))}`, `${Q}shuriken_pouch_filled 16`, "a full one looks full");
    p.lookAtLocation(t.at(0.5, 1, 15));
    await t.wait(3);
    p.useItemInSlot(0);
    await t.wait(3);
    t.equal(filling(t.held(p)), 15, "after one throw");
    t.equal(`${t.entities(S).length} ${t.entities("minecraft:item").length}`, "1 0", "flying, and dropped as an item");
    await t.wait(35);
    for (let i = 14; i >= 0; i--) {
        p.useItemInSlot(0);
        await t.wait(2);
        t.equal(filling(t.held(p)), i, "after the next throw");
        await t.wait(31);
    }
    t.equal(t.held(p).typeId, `${Q}shuriken_pouch`, "an empty one looks empty");
    const before = t.entities(S).length;
    p.useItemInSlot(0);
    await t.wait(3);
    t.ok(t.entities(S).length <= before, "nothing comes out of an empty one");
}, { ticks: 800 });

test("a pouch with enchantments, and in creative mode", async (t) => {
    const pouch = new ItemStack(`${Q}shuriken_pouch_filled`);
    pouch.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 2));
    pouch.getComponent("minecraft:enchantable").addEnchantments([{ type: new EnchantmentType("unbreaking"), level: 3 }, { type: new EnchantmentType("infinity"), level: 1 }, { type: new EnchantmentType("punch"), level: 2 }]);
    pouch.nameTag = "Mine";
    const p = await thrower(t, 0, 0, pouch, 1, { mode: GameMode.Creative });
    await t.wait(15);
    const now = t.held(p);
    t.equal(now.getComponent("minecraft:enchantable").getEnchantments().map((e) => `${e.type.id.replace("minecraft:", "")} ${e.level}`).sort().join(), "flame 1,power 3,punch 2", "its enchantments");
    t.equal(`${filling(now)} ${now.nameTag}`, "2 Mine", "what is in it, and its name");
    p.lookAtLocation(t.at(0.5, 0, 5));
    await t.wait(3);
    for (let n = 0; n < 10 && t.entities(S).length === 0; n++) { p.useItemInSlot(0); await t.wait(33); }
    t.equal(filling(t.held(p)), 2, "creative mode uses none up");
    const [one] = t.entities(S);
    t.equal(one.getProperty(`${Q}gleams`), true, "it gleams");
    p.teleport(one.location);
    await t.wait(10);
    t.equal(`${t.entities(S).length} ${t.carried(p, S)}`, "0 0", "out of the way, but nobody has it");
}, { ticks: 600 });

test("a pouch is made of any bundle", async (t) => {
    for (const [i, bundle] of ["bundle", "red_bundle", "light_gray_bundle"].entries()) {
        const x = i * 5 - 5;
        t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
        await t.wait(2);
        const at = t.at(x, 0, 0);
        for (const slot of [1, 3, 5, 7, 4]) t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${slot} ${slot === 4 ? bundle : "iron_ingot"}`);
        await t.wait(2);
        t.set(x, 1, 0, "minecraft:redstone_block");
        for (let n = 0; n < 60 && t.dropped(`${Q}shuriken_pouch`) === i; n++) await t.wait(1);
        t.equal(t.dropped(`${Q}shuriken_pouch`), i + 1, `pouches after the ${bundle}`);
    }
}, { ticks: 400 });

test("how things are picked up", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(10);
    const seen = (items) => { const list = []; try { for (const i of items) list.push(i?.typeId ?? String(i)); } catch (e) { list.push(String(e)); } return [typeof items, Array.isArray(items), items?.length, Object.prototype.toString.call(items), typeof items?.forEach, Object.getOwnPropertyNames(items ?? {}).slice(0, 8), list, JSON.stringify(items)]; };
    for (const name of ["entityItemPickup", "entityItemDrop"]) world.afterEvents[name].subscribe((e) => { if (e.entity.name === p.name) t.log(name, seen(e.items)); });
    world.beforeEvents.entityItemPickup.subscribe((e) => { if (e.entity.name === p.name) t.log("before", e.item.getComponent("minecraft:item")?.itemStack.typeId, e.item.getComponent("minecraft:item")?.itemStack.amount); });
    world.afterEvents.playerInventoryItemChange.subscribe((e) => { if (e.player.name === p.name) t.log("slot", e.slot, e.beforeItemStack?.typeId, e.itemStack?.typeId, e.itemStack?.amount); });
    for (const item of [new ItemStack("minecraft:stick", 5), new ItemStack(`${Q}shuriken_pouch`), new ItemStack("minecraft:red_bundle"), new ItemStack("minecraft:iron_sword")]) {
        t.log("###", item.typeId);
        t.dimension.spawnItem(item, p.location);
        await t.wait(40);
    }
    const slots = p.getComponent("minecraft:inventory").container;
    for (let i = 0; i < 36; i++) slots.setItem(i, new ItemStack("minecraft:stone", i === 7 ? 60 : 64));
    await t.wait(5);
    t.log("### a part");
    t.dimension.spawnItem(new ItemStack("minecraft:stone", 10), p.location);
    await t.wait(40);
    p.dropSelectedItem();
    await t.wait(10);
});

test("whoever makes a pouch gets back what was in the bundle", async (t) => {
    const p = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:crafting_table");
    t.set(1, 0, 2, "minecraft:barrel");
    await t.wait(5);
    const slots = p.getComponent("minecraft:inventory").container;
    const filled = (type, ...stacks) => {
        const stack = new ItemStack(type);
        const inside = stack.getComponent("minecraft:inventory").container;
        for (const one of stacks) inside.addItem(one);
        return stack;
    };
    const red = (...more) => filled("minecraft:red_bundle", new ItemStack("minecraft:diamond", 7), new ItemStack("minecraft:apple", 5), new ItemStack(S, 3), ...more);
    /** How many there are of everything that somebody has or that lies around, also in bundles and pouches, but without what is in the hand. */
    const everything = () => {
        const n = {};
        const add = (stack) => {
            if (!stack) return;
            const type = stack.typeId.split(":")[1];
            n[type] = (n[type] ?? 0) + stack.amount;
            const inside = stack.getComponent("minecraft:inventory")?.container;
            for (let i = 0; i < (inside?.size ?? 0); i++) add(inside.getItem(i));
        };
        for (let i = 1; i < slots.size; i++) add(slots.getItem(i));
        for (const item of t.entities("minecraft:item", 10)) add(item.getComponent("minecraft:item").itemStack);
        return Object.entries(n).sort().map(([type, amount]) => `${type} ${amount}`).join(", ");
    };
    const use = async (x) => {
        p.lookAtBlock(t.at(x, 0, 2));
        await t.wait(8);
        p.selectedSlotIndex = 0;
        // with an empty hand the game tells nobody that a simulated player uses a block
        t.ok(p.useItemInSlotOnBlock(0, t.at(x, 0, 2), Direction.North), "can be used");
        p.stopUsingItem();
        await t.wait(3);
    };
    const wrong = [];
    /** A simulated player can't craft. So the slots change here in the same way as they did when a real player crafted. */
    const scene = async (name, expected, steps, given = {}) => {
        slots.clearAll();
        for (const item of t.entities("minecraft:item")) item.remove();
        slots.setItem(0, new ItemStack("minecraft:feather"));
        slots.setItem(4, red());
        slots.setItem(20, new ItemStack("minecraft:iron_ingot", 4));
        for (const [slot, item] of Object.entries(given)) slots.setItem(Number(slot), item);
        await t.wait(3);
        await use(0);
        for (const step of steps) {
            await step();
            await t.wait(3);
        }
        const now = everything();
        t.log(name, now === expected ? "right" : "wrong", now, Array.from({ length: slots.size }, (_, i) => slots.getItem(i)?.typeId.split(":")[1] ?? "-").join(" "));
        if (now !== expected) wrong.push(`${name}: ${now} instead of ${expected}`);
    };
    const into = () => { slots.setItem(4); slots.setItem(20); };
    const pouch = () => slots.setItem(12, new ItemStack(`${Q}shuriken_pouch`));
    const IN_IT = "apple 5, diamond 7, obsidian_shuriken 3";
    await scene("out of the grid", `${IN_IT}, shuriken_pouch_filled 1`, [into, pouch]);
    if (filling(slots.getItem(12)) !== 3) wrong.push("the shuriken are not in the new pouch");
    await scene("out of the recipe book", `${IN_IT}, shuriken_pouch_filled 1`, [() => { into(); pouch(); }]);
    await scene("into the same slot", `${IN_IT}, shuriken_pouch_filled 1`, [() => { slots.setItem(20); slots.setItem(4, new ItemStack(`${Q}shuriken_pouch`)); }]);
    await scene("no bundle", "apple 5, diamond 7, obsidian_shuriken 3, red_bundle 1, shuriken_pouch 1", [into, () => slots.setItem(6, red()), pouch]);
    await scene("things out of the bundle in the grid", `${IN_IT}, shuriken_pouch 1`, [into, () => slots.setItem(10, new ItemStack("minecraft:apple", 5)), () => slots.setItem(11, new ItemStack(S, 3)), pouch]);
    await scene("one of two that are alike", "apple 10, diamond 14, obsidian_shuriken 6, red_bundle 1, shuriken_pouch_filled 1", [into, pouch], { 5: red() });
    await scene("an old pouch that is moved", "shuriken_pouch 1", [into, () => { slots.moveItem(6, 7, slots); }], { 6: new ItemStack(`${Q}shuriken_pouch`) });
    await scene("an old pouch in the bundle", `${IN_IT}, shuriken_pouch 1, shuriken_pouch_filled 1`, [() => { slots.setItem(4, red(slots.getItem(6))); slots.setItem(6); }, into, pouch], { 6: new ItemStack(`${Q}shuriken_pouch`) });
    await scene("a bundle in the bundle", `${IN_IT}, red_bundle 1, shuriken_pouch_filled 1, stick 2`, [into, pouch], { 4: red(filled("minecraft:red_bundle", new ItemStack("minecraft:stick", 2))) });
    await scene("a bundle that is dropped", "apple 5, diamond 7, iron_ingot 4, obsidian_shuriken 3, red_bundle 1, shuriken_pouch 1", [() => { p.selectedSlotIndex = 4; }, () => p.dropSelectedItem(), pouch]);
    await scene("a pouch that is picked up", "shuriken_pouch 1", [into, () => t.dimension.spawnItem(new ItemStack(`${Q}shuriken_pouch`), p.location), () => t.until(() => t.carried(p, `${Q}shuriken_pouch`) > 0, 60, "picking it up")]);
    await scene("a pouch out of a barrel", "shuriken_pouch 1", [into, () => use(1), pouch]);
    const stone = Object.fromEntries(Array.from({ length: 36 }, (_, i) => [i, new ItemStack("minecraft:stone", 64)]));
    await scene("without room", `${IN_IT}, shuriken_pouch_filled 1, stone 2176`, [() => slots.setItem(4, new ItemStack(`${Q}shuriken_pouch`))], { ...stone, 4: red() });
    t.equal(wrong.join("; "), "", "what there is afterwards");
}, { ticks: 800 });

test("a pouch while stunned", async (t) => {
    const pouch = new ItemStack(`${Q}shuriken_pouch`);
    pouch.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 3));
    const p = await thrower(t, 0, 0, pouch);
    const other = await thrower(t, 0, 2, "minecraft:iron_axe", 1);
    t.set(2, 0, 2, `${Q}tesla_coil`, { [`${Q}lit`]: true });
    p.lookAtLocation(t.at(-10, 1, 0.5));
    other.lookAtBlock(t.at(2, 0, 2));
    await t.wait(10);
    await t.until(() => other.useItemInSlotOnBlock(0, t.at(2, 0, 2), Direction.West), 20, "charging the axe");
    other.stopUsingItem();
    other.stopInteracting();
    await t.wait(5);
    t.ok(t.held(other).getRawLore().length > 0, "the axe is charged");
    other.lookAtEntity(p);
    await t.wait(2);
    await t.until(() => other.attackEntity(p), 20, "a blow");
    await t.wait(2);
    const isStunned = () => !p.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement);
    t.ok(isStunned(), "stunned");
    p.useItemInSlot(0);
    await t.wait(3);
    t.equal(`${filling(t.held(p))} ${t.entities(S).length} ${p.getItemCooldown("quality_of_life_shuriken")}`, "3 0 0", "shuriken left, thrown ones and the time until the next one");
    await t.until(() => !isStunned(), 60, "the end of it");
    p.useItemInSlot(0);
    await t.wait(3);
    t.equal(`${filling(t.held(p))} ${t.entities(S).length}`, "2 1", "shuriken left and thrown ones afterwards");
});

test("a bundle unlocks the pouch that is made of it", async (t) => {
    for (const [item, known] of [["minecraft:iron_ingot", ""], ["minecraft:red_bundle", "shuriken_pouch_from_red_bundle"], ["minecraft:bundle", "shuriken_pouch"]]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        const recipes = ["shuriken_pouch", "shuriken_pouch_from_red_bundle", "shuriken_pouch_from_blue_bundle"];
        t.equal(recipes.filter((name) => t.dimension.runCommand(`recipe take "${p.name}" ${Q}${name}`).successCount > 0).join(), known, `what ${item} unlocks`);
        p.disconnect();
        await t.wait(4);
    }
});
