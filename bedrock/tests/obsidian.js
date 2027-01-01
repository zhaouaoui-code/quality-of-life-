import { Direction, EnchantmentType, GameMode, ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const S = `${Q}obsidian_shuriken`;

/** The components of an item are gone as soon as nobody holds the item itself. */
const wornDown = (stack) => stack.getComponent("minecraft:durability").damage;

const count = (container) => {
    let n = 0;
    for (let i = 0; i < container.size; i++) n += container.getItem(i)?.amount ?? 0;
    return n;
};

/** Tries one thing after the other and says what came out. */
const attempt = (t, what, action) => { try { t.log(what, "->", action()); } catch (error) { t.log(what, "!!", String(error)); } };

test("look: kinds of pouches", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const slots = p.getComponent("minecraft:inventory").container;
    const contents = (stack) => count(stack.getComponent("minecraft:inventory").container);
    for (const letter of ["a", "b", "c", "d", "e", "f"]) {
        const kind = `${Q}try_pouch_${letter}`;
        attempt(t, letter, () => {
            const stack = new ItemStack(kind);
            const inside = stack.getComponent("minecraft:inventory").container;
            inside.addItem(new ItemStack(S, 3));
            slots.setItem(5, stack);
            return [count(inside), "clone", contents(stack.clone()), "in a slot", contents(slots.getItem(5))];
        });
        await t.wait(2);
        attempt(t, `${letter} later`, () => contents(slots.getItem(5)));
        attempt(t, `${letter} one taken out`, () => {
            const stack = slots.getItem(5);
            const inside = stack.getComponent("minecraft:inventory").container;
            const three = inside.getItem(0);
            three.amount--;
            inside.setItem(0, three);
            slots.setItem(5, stack);
            return contents(slots.getItem(5));
        });
        attempt(t, `${letter} the last taken out`, () => {
            const stack = slots.getItem(5);
            stack.getComponent("minecraft:inventory").container.clearAll();
            slots.setItem(5, stack);
            const empty = contents(slots.getItem(5));
            stack.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 5));
            slots.setItem(5, stack);
            return [empty, "and five again", contents(slots.getItem(5))];
        });
        attempt(t, `${letter} something else`, () => {
            const stack = slots.getItem(5);
            return stack.getComponent("minecraft:inventory").container.addItem(new ItemStack("minecraft:cobblestone", 3))?.amount ?? "all in";
        });
        attempt(t, `${letter} weight`, () => { const inside = slots.getItem(5).getComponent("minecraft:inventory").container; return [inside.weight, inside.size]; });
        p.selectedSlotIndex = 5;
        await t.wait(2);
        attempt(t, `${letter} use`, () => p.useItemInSlot(5));
        await t.wait(4);
        attempt(t, `${letter} after use`, () => [contents(slots.getItem(5)), "lying around", t.dropped(S), "flying", t.entities(S).length]);
        for (const one of [...t.entities(S), ...t.entities("minecraft:item")]) one.remove();
        p.selectedSlotIndex = 0;
        await t.wait(32);
    }
}, { ticks: 500 });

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

/** Somebody with shuriken in the hand. */
async function thrower(t, x, z, item = S, amount = 16, options) {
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
    t.ok(p.useItemInSlot(0), "can be thrown");
    await t.wait(2);
    t.equal(t.entities(S).length, 1, "flying");
    t.equal(t.carried(p, S), 1, "left");
    t.ok(p.getItemCooldown("quality_of_life_shuriken") > 20, `cooldown ${p.getItemCooldown("quality_of_life_shuriken")}`);
    p.useItemInSlot(0);
    await t.wait(1);
    t.equal(t.carried(p, S), 1, "none goes during the cooldown");
    await t.wait(15);
    const [one] = t.entities(S);
    if (!one) return t.log("shattered");
    const at = t.relative(one.location);
    t.log("stuck at", at, one.getProperty(`${Q}stuck`));
    t.near(at.z, 2, 0.6, "sticks in the wall");
    t.equal(one.getProperty(`${Q}stuck`), true, "stuck");
    await t.wait(40);
    t.near(t.relative(one.location).y, at.y, 0.01, "stays there");
    // without the wall it falls
    t.fill(-3, 0, 2, 3, 4, 2, "minecraft:air");
    await t.wait(25);
    t.log("fell to", t.relative(one.location));
    t.near(t.relative(one.location).y, 0, 0.05, "on the ground");
    p.teleport(one.location);
    await t.wait(10);
    t.equal(t.carried(p, S), 2, "picked up");
    t.equal(t.entities(S).length, 0, "none lies there any more");
}, { ticks: 300 });

test("what a shuriken does to somebody", async (t) => {
    const enchanted = (...enchantments) => {
        const stack = new ItemStack(`${Q}shuriken_pouch`);
        stack.getComponent("minecraft:inventory").container.addItem(new ItemStack(S, 9));
        stack.getComponent("minecraft:enchantable").addEnchantments(enchantments.map(([type, level]) => ({ type: new EnchantmentType(type), level })));
        return stack;
    };
    /** @type {[string, any, string, number][]} */
    const all = [["plain", S, "minecraft:cow", 7], ["a friend", S, "player", 7], ["power 3", enchanted(["power", 3]), "minecraft:iron_golem", 13], ["power 5, flame", enchanted(["power", 5], ["flame", 1]), "minecraft:iron_golem", 16], ["punch 2", enchanted(["punch", 2]), "minecraft:cow", 7]];
    const wrong = [];
    await Promise.all(all.map(async ([name, item, type, damage], i) => {
        const x = i * 7 - 14;
        const p = await thrower(t, x, -4, item);
        const target = type === "player" ? t.player(x, 0, 2) : t.spawn(type, x, 0, 2);
        target.addEffect("slowness", 400, { amplifier: 20, showParticles: false });
        await t.wait(6);
        const health = t.health(target);
        const before = target.location;
        p.lookAtEntity(target);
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

const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

test("one in four shurikens shatters", async (t) => {
    t.fill(-20, 0, 4, 20, 4, 4, "minecraft:oak_planks");
    const players = await Promise.all(Array.from({ length: 10 }, (_, i) => thrower(t, i * 4 - 18, 0)));
    for (const p of players) p.lookAtLocation({ x: p.location.x, y: p.location.y + 2, z: t.at(0, 0, 4).z });
    await t.wait(3);
    for (let n = 0; n < 8; n++) {
        for (const p of players) p.useItemInSlot(0);
        await t.wait(33);
    }
    const thrown = 160 - players.reduce((sum, p) => sum + t.carried(p, S), 0);
    const left = t.entities(S).length;
    t.log("thrown", thrown, "left", left);
    t.equal(thrown, 80, "thrown");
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
    for (const [i, p] of players.entries()) p.lookAtLocation(t.at(i * 8 - 11.5, 1.6, 0));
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
        for (let n = 0; n < 12; n++) {
            const p = await thrower(t, x, -3, S, 1);
            p.lookAtLocation(t.at(x + 0.5, 0, 0.5));
            await t.wait(2);
            p.useItemInSlot(0);
            await t.wait(10);
            p.disconnect();
            const [one] = t.entities(S).filter((e) => Math.abs(t.relative(e.location).x - x) < 2);
            if (one) return one;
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
    const bait = t.player(10, 0, -3, { mode: GameMode.Survival });
    const before = t.health(zombie);
    await t.wait(60);
    t.log("walks", t.health(walks), t.carried(walks, S), "sneaks", t.health(sneaks), t.carried(sneaks, S), "zombie", before, t.health(zombie), t.relative(zombie.location), "bait", t.health(bait));
    t.equal(t.health(walks), 18, "health of who walks over it");
    t.equal(t.carried(walks, S), 1, "and has it then");
    t.equal(t.health(sneaks), 20, "health of who sneaks");
    t.equal(t.carried(sneaks, S), 1, "and has it then, too");
    t.equal(t.health(zombie), before - 2, "health of a zombie");
}, { ticks: 400 });
