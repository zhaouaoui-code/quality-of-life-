// Apples of purest iron: what they are, where they are found, whom they can be given to, and silver hunger.
import { Direction, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { APPLE, ENCHANTED, ENCHANTED_GOLDEN, GOLDEN, areEqual, ask, boxOf, click, count, openAll, say, stacksIn, sum } from "./appletools.js";
import { restartTest, test } from "./harness.js";

const Q = "quality_of_life:", INGOT = `${Q}purest_iron_ingot`;
const NEEDS = ["hunger", "saturation", "exhaustion"];
const needOf = (player, name) => player.getComponent(`minecraft:player.${name}`);
const needs = (player) => NEEDS.map((name) => +needOf(player, name).currentValue.toFixed(2)).join(" ");
const setNeeds = (player, ...values) => values.forEach((value, i) => needOf(player, NEEDS[i]).setCurrentValue(value));
/** What the game takes one point of food or saturation for. */
const POINT = 4;
const effectsOf = (player) => player.getEffects().map(({ typeId, amplifier }) => `${typeId.replace("minecraft:", "")} ${amplifier}`).sort().join(", ");
const secondsOf = (player, effect) => (player.getEffect(effect)?.duration ?? 0) / 20;
const healthOf = (entity) => entity.getComponent("minecraft:health");

/** Eats what somebody holds, and tells how many ticks that took. */
async function eat(t, player, item, amount = 1) {
    player.setItem(new ItemStack(item, amount), 0, true);
    await t.wait(2);
    const start = system.currentTick;
    let isDone = false;
    const listener = world.afterEvents.itemCompleteUse.subscribe(({ source }) => { if (source.id === player.id) isDone = true; });
    t.cleanup.push(() => world.afterEvents.itemCompleteUse.unsubscribe(listener));
    player.useItemInSlot(0);
    for (let i = 0; i < 50 && !isDone; i++) await t.wait(1);
    world.afterEvents.itemCompleteUse.unsubscribe(listener);
    return isDone ? system.currentTick - start : undefined;
}

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things) {
    t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, 0);
    things.forEach((thing, i) => thing && t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${thing} 1`));
    await t.wait(2);
    t.set(x, 1, 0, "minecraft:redstone_block");
    let found = [];
    for (let i = 0; i < 60 && found.length === 0; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, -1), maxDistance: 1.9 });
    }
    return found.map((e) => e.getComponent("minecraft:item").itemStack).map((stack) => `${stack.typeId} ${stack.amount}`).join();
}

test("like golden ones", async (t) => {
    const player = t.player(0, 0, 0), results = {};
    await t.wait(10);
    for (const [golden, iron] of [[GOLDEN, APPLE], [ENCHANTED_GOLDEN, ENCHANTED]]) {
        const [a, b] = [golden, iron].map((type) => new ItemStack(type));
        t.equal(b.maxAmount, a.maxAmount, "how many fit into a stack");
        t.equal(b.getTags().join(), a.getTags().join(), "tags");
        for (const type of [golden, iron]) {
            // also with a full stomach, and out of a stack
            for (const hunger of [20, 10]) {
                for (const { typeId } of player.getEffects()) player.removeEffect(typeId);
                await ask(t, player, "shorten", { left: 0 });
                await t.wait(2);
                setNeeds(player, hunger, 0, 0);
                const ticks = await eat(t, player, type, 3);
                results[`${type} ${hunger}`] = `${ticks} ticks, ${t.held(player)?.amount} left, ${needs(player)}`;
            }
        }
        for (const hunger of [20, 10]) t.equal(results[`${iron} ${hunger}`], results[`${golden} ${hunger}`], `${iron} with ${hunger} points of food`);
    }
    t.log(results);
}, { ticks: 900 });

test("effects", async (t) => {
    const player = t.player(0, 0, 0), all = [];
    await t.wait(10);
    await eat(t, player, APPLE);
    t.equal(effectsOf(player), "speed 0, strength 0", "the normal one");
    for (const effect of ["strength", "speed"]) t.near(secondsOf(player, effect), 120, 1, effect);
    await eat(t, player, ENCHANTED);
    const strong = "haste 0, jump_boost 0, speed 1, strength 1";
    t.equal(effectsOf(player), strong, "the enchanted one after that");
    for (const [effect, seconds] of [["strength", 120], ["speed", 120], ["haste", 300], ["jump_boost", 300]]) t.near(secondsOf(player, effect), seconds, 1, effect);
    await t.wait(40);
    await eat(t, player, APPLE);
    all.push(effectsOf(player), secondsOf(player, "strength"));
    t.equal(effectsOf(player), strong, "a normal one doesn't take them away");
    t.ok(secondsOf(player, "strength") < 118, "and doesn't make them longer");
    t.log(all);
}, { ticks: 600 });

test("in creative mode, and interrupted", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), other = t.player(3, 0, 0);
    await t.wait(10);
    t.ok(await eat(t, player, ENCHANTED, 2), "nobody can eat it in creative mode");
    t.equal(`${t.held(player).amount} ${effectsOf(player)}`, "2 haste 0, jump_boost 0, speed 1, strength 1", "what is left, and the effects");
    t.equal((await ask(t, player)).row, "", "nobody sees hunger in creative mode");
    other.setItem(new ItemStack(APPLE, 2), 0, true);
    await t.wait(2);
    other.useItemInSlot(0);
    await t.wait(20);
    other.selectedSlotIndex = 3;
    await t.wait(30);
    t.equal(`${t.carried(other, APPLE)} ${effectsOf(other)} ${(await ask(t, other)).points}`, "2  undefined", "whoever stops in the middle of it");
});

test("crafting", async (t) => {
    const I = INGOT;
    t.equal(await craft(t, 0, [I, I, I, I, "minecraft:apple", I, I, I, I]), `${APPLE} 1`, "eight ingots around an apple");
    t.equal(await craft(t, 4, ["minecraft:paper", ENCHANTED]), "minecraft:mojang_banner_pattern 1", "the banner pattern");
    t.equal(await craft(t, 8, ["minecraft:paper", APPLE]), "", "a banner pattern of the normal one");
    for (const [x, thing] of [[-4, `${Q}purest_iron_nugget`], [-8, ENCHANTED_GOLDEN]]) t.equal(await craft(t, x, [thing, thing, thing, thing, "minecraft:apple", thing, thing, thing, thing]), "", `${thing} around an apple`);
    for (const [item, unlocks] of [["minecraft:apple", 1], [INGOT, 0]]) {
        const player = t.player(0, 0, 4);
        await t.wait(4);
        player.setItem(new ItemStack(item), 0);
        await t.wait(10);
        t.equal(t.dimension.runCommand(`recipe take "${player.name}" ${APPLE}`).successCount, 1 - unlocks, `whether ${item} unlocks it`);
        player.disconnect();
        await t.wait(4);
    }
}, { ticks: 900 });

// ---- where they are found

const TABLES = ["abandoned_mineshaft", "ancient_city", "bastion_hoglin_stable", "bastion_other", "bastion_treasure", "desert_pyramid", "igloo_chest", "monster_room", "ruined_portal", "simple_dungeon", "stronghold_corridor",
    "trial_chambers/reward_ominous_rare", "trial_chambers/reward_ominous_unique", "trial_chambers/reward_unique", "underwater_ruin_big", "woodland_mansion", "mushroom_hut"];
const IGLOO = TABLES.indexOf("igloo_chest"), LEFT = -16, chestAt = (t, i, z) => t.at(LEFT + 2 * i, 0, z);
/** A row of chests that nobody has opened yet, one for each table. */
const place = (t, z) => world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(LEFT, 0, z));

for (let part = 1; part <= 3; part++) test(`many chests ${part}`, async (t) => {
    const counts = TABLES.map(() => [0, 0, 0, 0]), wrong = [], all = [];
    let full = 0;
    const openers = Array.from({ length: 8 }, (_, i) => t.player(4 * i - 14, 0, -38));
    await t.wait(10);
    for (let y = 0; y <= 6; y += 2) for (let z = -36; z <= 36; z += 3) {
        world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(LEFT, y, z));
        all.push(...TABLES.map((_, i) => ({ i, at: t.at(LEFT + 2 * i, y, z) })));
    }
    await t.wait(2);
    for (const { at } of all.slice(0, 3)) t.equal(boxOf(t.dimension.getBlock(at)).emptySlotsCount, 27, "a chest before somebody opens it");
    await openAll(t, openers, all.map(({ at }) => at));
    for (const { i, at } of all) {
        const box = boxOf(t.dimension.getBlock(at)), found = count(stacksIn(box));
        counts[i] = sum([counts[i], found]);
        if (box.emptySlotsCount < 2 && found.some(Boolean)) full++;
        if (box.emptySlotsCount === box.size) wrong.push(`${TABLES[i]} is empty`);
        else if (!areEqual(found)) wrong.push(`${TABLES[i]}: ${found} of ${stacksIn(box).length} stacks`);
    }
    t.log(`${all.length / TABLES.length} of each, and ${full} with apples are full`, Object.fromEntries(TABLES.map((table, i) => [table, counts[i].join(" ")])));
    t.equal(wrong.length, 0, `${wrong.slice(0, 5)}`);
    t.ok(counts[IGLOO][0] >= all.length / TABLES.length, "every igloo has one");
}, { ticks: 3600 });

for (const dimension of ["nether", "the_end"]) test(`chests in ${dimension}`, async (t) => {
    const player = t.player(-4, 0, -2), [opened, broken] = [chestAt(t, IGLOO, 0), chestAt(t, IGLOO, 4)];
    await t.wait(10);
    // the other way only works in the Overworld
    for (const z of [0, 4]) t.dimension.runCommand(`structure load mystructure:apple_chests ${Object.values(t.at(LEFT, 0, z)).join(" ")}`);
    await t.wait(2);
    await openAll(t, [player], [opened]);
    t.equal(count(stacksIn(boxOf(t.dimension.getBlock(opened)))).join(), "1,0,1,0", "an opened one");
    player.setGameMode(GameMode.Creative);
    player.teleport({ x: broken.x + 0.5, y: broken.y, z: broken.z + 2.5 });
    await t.wait(3);
    player.breakBlock(broken);
    await t.until(() => t.dimension.getBlock(broken).isAir, 40, "breaking it");
    await t.wait(1);
    t.equal(sum([count(t.entities("minecraft:item").map((item) => item.getComponent("minecraft:item").itemStack)), count(stacksIn(boxOf(player)))]).join(), "1,0,1,0", "a broken one");
}, { dimension });

test("chests that were opened before", async (t) => {
    const [player, other] = [t.player(-4, 0, -2), t.player(-3, 0, -2)], at = chestAt(t, IGLOO, 0), box = () => boxOf(t.dimension.getBlock(at));
    await t.wait(10);
    place(t, 0);
    await t.wait(2);
    // two at once
    for (const one of [player, other]) one.setItem(new ItemStack("minecraft:stick"), 0, true), one.teleport({ x: at.x + 0.5, y: at.y, z: at.z + 2.5 });
    await t.wait(3);
    for (const one of [player, other]) one.useItemInSlotOnBlock(0, at, Direction.South);
    await t.wait(3);
    t.equal(count(stacksIn(box())).join(), "1,0,1,0", "after two have opened it in the same tick");
    const before = JSON.stringify(stacksIn(box()).map(({ typeId, amount }) => [typeId, amount]));
    await openAll(t, [player], [at, at]);
    t.equal(JSON.stringify(stacksIn(box()).map(({ typeId, amount }) => [typeId, amount])), before, "opened once more");
    // a chest of a player
    box().clearAll();
    await openAll(t, [player], [at]);
    box().setItem(3, new ItemStack(GOLDEN, 5)), box().setItem(4, new ItemStack("minecraft:bread"));
    await openAll(t, [player], [at]);
    t.equal(count(stacksIn(box())).join(), "5,0,0,0", "golden apples that somebody has put in");
    // a hopper that gives its apples to an empty chest whenever somebody opens it
    t.dimension.getBlock({ ...at, z: at.z - 1 }).setType("minecraft:hopper");
    const gifts = [];
    let clicks = 0;
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe(({ block }) => { if (block.x === at.x && block.z === at.z) clicks++; });
    t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(listener));
    for (let i = 0; i < 12; i++) {
        box().clearAll();
        await t.wait(12);
        system.run(() => box().addItem(new ItemStack(GOLDEN)));
        player.useItemInSlotOnBlock(0, at, Direction.South);
        await t.wait(3);
        gifts.push(count(stacksIn(box())).join());
    }
    t.log(clicks, "clicks", gifts);
    t.ok(clicks > 6 && gifts.every((found) => found === "1,0,0,0"), "golden apples that come into an empty chest in this moment");
});

test("chests that are broken before anybody opens them", async (t) => {
    const player = t.player(0, 0, -2, { mode: GameMode.Creative }), at = (z) => t.relative(chestAt(t, IGLOO, z)), results = {};
    await t.wait(10);
    const lying = () => count(t.entities("minecraft:item", 70).map((item) => item.getComponent("minecraft:item").itemStack));
    const clear = () => t.entities("minecraft:item", 70).forEach((item) => item.remove());
    const alone = (z) => { place(t, z), t.fill(LEFT, 0, z, at(z).x - 1, 0, z, "minecraft:air"), t.fill(at(z).x + 1, 0, z, -LEFT, 0, z, "minecraft:air"), clear(); };
    for (const mode of [GameMode.Creative, GameMode.Survival]) {
        alone(0);
        // somebody else's apple lies there already
        t.dimension.spawnItem(new ItemStack(GOLDEN, 3), t.at(at(0).x + 0.5, 0.9, 0.5)).clearVelocity();
        player.setGameMode(mode);
        player.teleport(t.at(at(0).x + 0.5, 0, 2.5));
        t.hold(player, "minecraft:netherite_axe");
        await t.wait(3);
        player.breakBlock(chestAt(t, IGLOO, 0));
        await t.until(() => t.block(at(0).x, 0, 0).typeId === "minecraft:air", 80, "breaking it");
        player.stopBreakingBlock();
        await t.wait(1);
        results[mode] = sum([lying(), count(stacksIn(boxOf(player)))]).join();
        t.equal(results[mode], "4,0,1,0", `broken in ${mode} mode`);
        boxOf(player).clearAll(), clear();
    }
    player.teleport(t.at(30, 0, 30));
    alone(4);
    await t.wait(2);
    t.dimension.createExplosion(t.at(at(4).x + 0.5, 0.5, 5.8), 3, { breaksBlocks: true });
    await t.wait(1);
    results.explosion = lying().join();
    t.equal(results.explosion, "1,0,1,0", "an explosion");
    t.log(results);
});

/** What blows a chest up: sticks that fall beside it, and blocks that are lit. */
const STICKS = ["dynamite", "mining_dynamite", "fire_dynamite", "soul_fire_dynamite", "smoke_dynamite", "nausea_dynamite"].map((name) => Q + name);
const BLOCKS = ["mining_tnt", "fire_tnt", "soul_fire_tnt", "smoke_tnt", "nausea_tnt"].map((name) => Q + name);
for (const [name, kinds] of [["sticks of dynamite", STICKS], ["TNT", [...BLOCKS, "minecraft:tnt"]]]) test(`chests that are blown up with ${name}`, async (t) => {
    const results = {}, x = t.relative(chestAt(t, IGLOO, 0)).x;
    for (const [i, kind] of kinds.entries()) {
        const z = 12 * i - 30, isThere = () => t.block(x, 0, z).typeId === "minecraft:chest";
        place(t, z), t.fill(LEFT, 0, z, x - 1, 0, z, "minecraft:air"), t.fill(x + 1, 0, z, -LEFT, 0, z, "minecraft:air");
        await t.wait(2);
        if (STICKS.includes(kind)) t.dimension.spawnEntity(kind, t.at(x + 0.5, 2.5, z + 1.5)).getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
        else t.set(x, 0, z + 1, kind), t.set(x + 1, 0, z + 1, "minecraft:redstone_block");
        await t.until(() => !isThere(), 120, `${kind} breaks the chest`);
        await t.wait(2);
        results[kind.split(":")[1]] = count(t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z + 0.5), maxDistance: 5.9 }).map((item) => item.getComponent("minecraft:item").itemStack)).join();
    }
    t.log(results);
    for (const [kind, found] of Object.entries(results)) t.equal(found, "1,0,1,0", kind);
}, { ticks: 900 });

/** A chest as in the middle of an ancient city: one golden apple in this slot, and far above it, behind it, a frame that nobody can build. */
function cityChest(t, side, { x = 0, z = 0, things = [[13, GOLDEN, 1]], hasFrame = true, type = "chest" } = {}) {
    const [dx, dz] = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] }[side];
    if (hasFrame) for (let i = -10; i <= 11; i++) t.set(x - 4 * dx + i * dz, 9, z - 4 * dz - i * dx, "minecraft:reinforced_deepslate");
    // Otherwise a chest that is there already keeps what is in it
    t.set(x, 0, z, "minecraft:air");
    t.set(x, 0, z, `minecraft:${type}`, { "minecraft:cardinal_direction": side });
    for (const [slot, item, amount] of things) boxOf(t.block(x, 0, z)).setItem(slot, new ItemStack(item, amount));
    return t.at(x, 0, z);
}
for (const side of ["north", "south", "west", "east"]) test(`the golden apple of an ancient city, ${side}`, async (t) => {
    const player = t.player(0, 0, -6), found = (at) => count(stacksIn(boxOf(t.dimension.getBlock(at)))).join(), results = [];
    const open = async (at) => (await openAll(t, [player], [at]), results.push(found(at)));
    await t.wait(10);
    let at = cityChest(t, side);
    await t.wait(2);
    if (side === "north" || side === "east") await open(at);
    else {
        if (side === "south") {
            player.setGameMode(GameMode.Creative);
            player.teleport(t.at(0.5, 0, 2.5));
            await t.wait(3);
            player.breakBlock(at);
            await t.until(() => t.dimension.getBlock(at).isAir, 40, "breaking it");
        } else {
            t.dimension.spawnEntity(`${Q}dynamite`, t.at(0.5, 2.5, 1.5)).getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
            await t.until(() => t.dimension.getBlock(at).typeId !== "minecraft:chest", 40, "blowing it up");
        }
        await t.wait(2);
        results.push(count([...t.entities("minecraft:item").map((item) => item.getComponent("minecraft:item").itemStack), ...stacksIn(boxOf(player))]).join());
        t.fill(-3, -3, -3, 3, -1, 3, "minecraft:stone");
    }
    // Nobody gets another one by putting a golden one there, or beside it
    at = cityChest(t, side);
    await open(at);
    await open(cityChest(t, side, { [side === "north" || side === "south" ? "x" : "z"]: 2, hasFrame: false }));
    t.equal(results.join(" "), "1,0,1,0 1,0,0,0 1,0,0,0", side);
});

test("golden apples like that of an ancient city", async (t) => {
    const player = t.player(0, 0, -6), results = {}, tries = {
        "without the frame": { hasFrame: false }, "in another slot": { things: [[12, GOLDEN, 1]] }, "two of them": { things: [[13, GOLDEN, 2]] }, "with something else": { things: [[13, GOLDEN, 1], [5, "minecraft:bread", 1]] },
        "in another chest": { type: "trapped_chest" }, "an enchanted one": { things: [[13, ENCHANTED_GOLDEN, 1]] },
    };
    await t.wait(10);
    for (const [name, how] of Object.entries(tries)) {
        const at = cityChest(t, "south", how);
        await openAll(t, [player], [at]);
        const [golden, enchantedGolden, iron, enchanted] = count(stacksIn(boxOf(t.dimension.getBlock(at))));
        results[name] = `${golden + enchantedGolden} golden and ${iron + enchanted} iron`;
        t.ok(golden + enchantedGolden && !iron && !enchanted, `${name}: ${results[name]}`);
        t.set(0, 0, 0, "minecraft:air");
        t.fill(-20, 9, -20, 20, 9, 20, "minecraft:air");
    }
    t.log(results);
});

test("chests in minecarts", async (t) => {
    const player = t.player(0, 0, -2), AMOUNT = 60, results = {};
    await t.wait(10);
    const carts = () => t.entities("minecraft:chest_minecart");
    const fill = async () => {
        for (let i = 0; i < AMOUNT; i++) world.structureManager.place("mystructure:apple_minecart", t.dimension, t.at(3 * (i % 10) - 15, 0, 3 * Math.floor(i / 10)), { includeEntities: true });
        await t.wait(5);
        t.equal(carts().length, AMOUNT, "carts");
    };
    await fill();
    const opened = [];
    for (const cart of carts()) {
        player.teleport({ x: cart.location.x, y: cart.location.y, z: cart.location.z - 1.5 });
        await t.wait(2);
        t.equal(stacksIn(boxOf(cart)).length, 0, "what is in it before that");
        player.interactWithEntity(cart);
        await t.wait(1);
        await ask(t, player, "fill", { mob: cart.id });
        const stacks = stacksIn(boxOf(cart));
        opened.push(count(stacks));
        t.ok(stacks.length, "nothing was in it");
        t.ok(areEqual(count(stacks)), `${count(stacks)} in one cart`);
    }
    results.opened = sum(opened).join(" ");
    // The game likes to fill nearly all slots, and then the empty one is the last one now and then. A hopper only brings a few things
    for (const [stacks, slot, more] of [[26, 3, 1], [26, 25, 1], [11, 0, 1], [1, 0, 0], [3, 2, 0]]) {
        const cart = carts()[0], box = boxOf(cart);
        box.clearAll();
        for (let i = 0; i < stacks; i++) box.setItem(i, new ItemStack(i === slot ? GOLDEN : "minecraft:rail"));
        await ask(t, player, "fill", { mob: cart.id });
        t.equal(count(stacksIn(box)).join(), `1,0,${more},0`, `${stacks} stacks in a row with a golden apple in slot ${slot}`);
    }
    carts().forEach((cart) => cart.remove());
    t.entities("minecraft:item").forEach((item) => item.remove());
    const broken = [];
    for (let round = 0; round < 6; round++) {
        await fill();
        carts().forEach((cart) => cart.kill());
        await t.wait(3);
        // the player may have taken one already
        broken.push(count([...t.entities("minecraft:item").map((item) => item.getComponent("minecraft:item").itemStack), ...stacksIn(boxOf(player))]));
        t.entities("minecraft:item").forEach((item) => item.remove());
        boxOf(player).clearAll();
    }
    const lying = sum(broken);
    results.broken = lying.join(" ");
    t.log(`${AMOUNT} opened and ${6 * AMOUNT} broken: golden, enchanted golden, purest iron, enchanted`, results);
    for (const list of [sum(opened), lying]) t.ok(list[0] > 3 && areEqual(list), `${list}`);
}, { ticks: 1500 });

test("vaults", async (t) => {
    const ROWS = 3, EACH = 24, seen = [];
    const players = Array.from({ length: ROWS }, (_, row) => t.player(-36, 0, 12 * row - 14));
    for (let row = 0; row < ROWS; row++) for (let i = 0; i < EACH; i++) t.set(3 * i - 36, 0, 12 * row - 12, "minecraft:vault", { ominous: false });
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (entity.isValid && entity.typeId === "minecraft:item" && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 60) seen.push(entity.getComponent("minecraft:item").itemStack);
    });
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(listener));
    await t.wait(10);
    await Promise.all(players.map(async (player, row) => {
        player.setItem(new ItemStack("minecraft:trial_key", 64), 0, true);
        for (let i = 0; i < EACH; i++) {
            player.teleport(t.at(3 * i - 35.5, 0, 12 * row - 13.5));
            await t.wait(25);
            player.useItemInSlotOnBlock(0, t.at(3 * i - 36, 0, 12 * row - 12), Direction.North);
            await t.wait(5);
        }
        player.teleport(t.at(38, 0, 12 * row - 17));
    }));
    await t.wait(200);
    const found = count(seen), keys = players.reduce((sum, player) => sum + 64 - t.carried(player, "minecraft:trial_key"), 0);
    t.log(keys, "vaults gave", seen.length, "stacks, with golden, enchanted golden, purest iron and enchanted apples:", found.join(" "));
    t.ok(keys > 60, `only ${keys} vaults were opened`);
    t.ok(found[0] > 0, "there was no golden apple at all");
    t.ok(areEqual(found), `${found}`);
}, { ticks: 1500 });

// ---- zombie villagers

test("zombie villagers", async (t) => {
    const player = t.player(0, 0, 0), results = {};
    await t.wait(10);
    const give = async (name, { item = APPLE, weak = true, type = "minecraft:zombie_villager_v2", before = () => {}, mode = GameMode.Survival } = {}) => {
        t.spawn(type, 0, 0, 2);
        await t.wait(3);
        // the old kind may become the new one
        const mob = t.dimension.getEntities({ location: t.at(0.5, 0, 2.5), maxDistance: 3, families: ["zombie"] })[0];
        if (mob.typeId !== type) t.log(type, "became", mob.typeId);
        mob.addEffect("slowness", 2000, { amplifier: 250 });
        if (weak) mob.addEffect("weakness", 2000);
        player.setGameMode(mode);
        before(mob);
        player.setItem(new ItemStack(item, 3), 0, true);
        player.lookAtEntity(mob);
        await t.wait(3);
        t.ok(mob.isValid, `${type} is gone`);
        await click(t, player, mob);
        results[name] = `${3 - t.held(player).amount} ${mob.hasComponent("minecraft:is_shaking") ? "shakes" : "-"} ${mob.getEffect("strength") ? "strong" : "-"} ${mob.getEffect("weakness") ? "weak" : "-"}`;
        mob.remove();
        player.stopUsingItem();
        await t.wait(4);
    };
    await give("golden", { item: GOLDEN });
    await give("iron");
    await give("iron, old kind", { type: "minecraft:zombie_villager" });
    await give("iron, not weak", { weak: false });
    await give("iron, cured already", { before: (mob) => mob.triggerEvent("villager_converted") });
    await give("golden, enchanted", { item: ENCHANTED_GOLDEN });
    await give("iron, enchanted", { item: ENCHANTED });
    await give("golden, creative", { item: GOLDEN, mode: GameMode.Creative });
    await give("iron, creative", { mode: GameMode.Creative });
    t.log(results);
    t.equal(results.golden, "1 shakes strong -", "a golden apple still works");
    t.equal(results.iron, results.golden, "purest iron");
    t.equal(results["iron, old kind"], results.golden, "purest iron and the old kind");
    t.equal(results["iron, not weak"], "0 - - -", "without weakness");
    t.equal(results["iron, cured already"].slice(0, 1), "0", "used up for one that shakes already");
    t.equal(results["iron, enchanted"], results["golden, enchanted"], "enchanted ones");
    t.equal(results["iron, creative"], results["golden, creative"], "in creative mode");
}, { ticks: 900 });

test("a zombie villager becomes a villager", async (t) => {
    const player = t.player(0, 0, 0), villagers = () => t.entities("minecraft:villager_v2"), times = [];
    await t.wait(10);
    for (const [i, item] of [APPLE, GOLDEN, APPLE, GOLDEN].entries()) {
        const mob = t.spawn("minecraft:zombie_villager_v2", 4 * i - 6, 0, 3);
        for (const effect of ["weakness", "slowness", "fire_resistance"]) mob.addEffect(effect, 9000, { amplifier: effect === "slowness" ? 250 : 0 });
        player.teleport({ ...mob.location, z: mob.location.z - 2 });
        player.setItem(new ItemStack(item), 0, true);
        await t.wait(3);
        await click(t, player, mob);
        t.equal(t.held(player)?.amount ?? 0, 0, "it doesn't take the apple");
    }
    player.teleport(t.at(0, 0, -12));
    player.addEffect("resistance", 9000, { amplifier: 4 });
    // the game decides how long that takes, for each of them
    for (let i = 0; i < 400 && times.length < 4; i++) {
        await t.wait(20);
        for (const { location } of villagers().slice(times.length)) times.push(`${Math.round(t.relative(location).x)}: ${i + 1} seconds`);
    }
    t.log(times);
    t.equal(villagers().length, 4, "villagers");
}, { ticks: 8400 });

test("on a touch screen", async (t) => {
    const player = t.player(0, 0, 0), mob = t.spawn("minecraft:zombie_villager_v2", 0, 0, 3), horse = t.spawn("minecraft:horse", 20, 0, 3, { spawnEvent: "minecraft:spawn_tame_adult" });
    for (const effect of ["weakness", "slowness"]) mob.addEffect(effect, 2000, { amplifier: effect === "slowness" ? 250 : 0 });
    horse.addEffect("slowness", 2000, { amplifier: 250 });
    await t.wait(10);
    player.setItem(new ItemStack(APPLE, 5), 0, true);
    // a finger beside the middle of the screen: only the game knows where it is
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 20 } });
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(5);
    player.stopUsingItem();
    t.equal(`${t.held(player).amount} ${mob.hasComponent("minecraft:is_shaking")}`, "5 false", "with a mouse one has to look at it");
    say("touch", { player: player.name });
    await t.wait(15);
    player.useItemInSlot(0);
    await t.wait(40);
    player.stopUsingItem();
    t.equal(`${t.held(player).amount} ${mob.hasComponent("minecraft:is_shaking")} ${effectsOf(player)}`, "4 true ", "with a finger");
    // and whoever has nobody in front of them eats
    await t.wait(10);
    player.useItemInSlot(0);
    await t.wait(40);
    player.stopUsingItem();
    t.equal(`${t.held(player).amount} ${effectsOf(player)}`, "3 speed 0, strength 0", "eating beside one that shakes already");
    healthOf(horse).setCurrentValue(5);
    player.teleport({ ...horse.location, z: horse.location.z - 2.5 }, { facingLocation: horse.getHeadLocation() });
    await t.wait(3);
    const seen = player.getEntitiesFromViewDirection({ maxDistance: 5 }).map(({ entity, distance }) => `${entity.typeId} ${distance.toFixed(2)}`), isUsed = player.useItemInSlot(0);
    await t.wait(10);
    player.stopUsingItem();
    t.equal(`${t.held(player).amount} ${healthOf(horse).currentValue}`, "2 15", `a horse, ${isUsed}, in front of him ${seen}`);
});

test("eating beside a horse on a touch screen", async (t) => {
    const player = t.player(0, 0, 0), results = {}, wrong = [];
    await t.wait(10);
    say("touch", { player: player.name });
    for (const [name, spawnEvent, hearts] of [["a healthy one", "minecraft:spawn_tame_adult"], ["a hurt one", "minecraft:spawn_tame_adult", 5], ["a foal", "minecraft:entity_born"], ["a wild one", "minecraft:spawn_adult"]]) for (const item of [APPLE, ENCHANTED]) for (const beside of [30, -25, 0]) {
        for (const { typeId } of player.getEffects()) player.removeEffect(typeId);
        const horse = t.spawn("minecraft:horse", 0, 0, 3, { spawnEvent });
        horse.addEffect("slowness", 2000, { amplifier: 250 });
        await t.wait(3);
        if (hearts) healthOf(horse).setCurrentValue(hearts);
        player.setItem(new ItemStack(item, 2), 0, true);
        player.teleport(t.at(0.5, 0, 0.5));
        // A foal is small, so they look down. Simulated players don't do that when they are teleported
        player.lookAtLocation(t.at(0.5 - 3 * Math.sin(beside / 180 * Math.PI), 0.5, 0.5 + 3 * Math.cos(beside / 180 * Math.PI)));
        await t.wait(5);
        const seen = player.getEntitiesFromViewDirection()[0]?.distance;
        player.useItemInSlot(0);
        await t.wait(beside ? 38 : 10);
        player.stopUsingItem();
        const ate = player.getEffect("strength") !== undefined, { amount } = t.held(player), isHealed = healthOf(horse).currentValue >= hearts + 9;
        // Whoever is in love takes no other one, and the others show what an apple did
        const { isTaken } = await ask(t, player, "click", { mob: horse.id, amount });
        await t.wait(3);
        const isFed = name === "a healthy one" ? !isTaken : name === "a hurt one" ? isHealed : undefined;
        const what = `${name}, ${item === APPLE ? "normal" : "enchanted"}, ${beside} degrees beside it`;
        results[what] = `${amount} ${ate ? "ate" : "-"} ${isFed ?? "?"} ${seen?.toFixed(2)} ${player.getRotation().x.toFixed(0)}`;
        if (`${amount} ${ate} ${isFed ?? !beside}` !== `1 ${beside !== 0} ${beside === 0}`) wrong.push(what);
        horse.remove();
        await t.wait(8);
    }
    // Nobody can reach a horse from so far away
    const horse = t.spawn("minecraft:horse", 0, 0, 4, TAMED);
    horse.addEffect("slowness", 2000, { amplifier: 250 });
    await t.wait(3);
    player.setItem(new ItemStack(ENCHANTED, 2), 0, true);
    player.teleport(t.at(0.5, 0, 0.5), { facingLocation: { ...horse.location, y: horse.location.y + 1 } });
    await t.wait(5);
    const far = player.getEntitiesFromViewDirection()[0]?.distance;
    player.useItemInSlot(0);
    await t.wait(38);
    results["far away"] = `${far?.toFixed(1)} blocks, ${t.held(player).amount} left, ${effectsOf(player)}`;
    t.log(results);
    t.equal(wrong.join("; "), "", "whether one apple was used up, and who had it");
    t.ok(far > 3 && far < 5 && t.held(player).amount === 1 && player.getEffect("strength"), `a horse that is too far away: ${results["far away"]}`);
}, { ticks: 2400 });

// ---- horses

const pen = (t, size = 8) => { for (const [x1, z1, x2, z2] of [[-size, -size, size, -size], [-size, size, size, size], [-size, -size, -size, size], [size, -size, size, size]]) t.fill(x1, 0, z1, x2, 1, z2, "minecraft:glass"); };
const isBaby = (horse) => horse.hasComponent("minecraft:is_baby");
const isTamed = (horse) => horse.hasComponent("minecraft:is_tamed");
const TAMED = { spawnEvent: "minecraft:spawn_tame_adult" }, WILD = { spawnEvent: "minecraft:spawn_adult" }, BORN = { spawnEvent: "minecraft:entity_born" };
/** Gives one thing to a horse, and tells whether it took it. */
async function feed(t, player, horse, item = APPLE) {
    player.setItem(new ItemStack(item, 10), 0, true);
    player.teleport({ x: horse.location.x + 1.4, y: horse.location.y, z: horse.location.z });
    await t.wait(2);
    await click(t, player, horse);
    return t.held(player)?.amount === 9;
}

test("horses heal and grow", async (t) => {
    pen(t);
    const player = t.player(0, 0, 0), results = {};
    await t.wait(10);
    for (const kind of ["horse", "donkey", "mule"]) for (const item of [GOLDEN, APPLE, ENCHANTED_GOLDEN, ENCHANTED]) {
        const horse = t.spawn(`minecraft:${kind}`, 2, 0, 2, TAMED);
        await t.wait(3);
        healthOf(horse).setCurrentValue(3);
        // they also heal a little by themselves
        const took = [await feed(t, player, horse, item), Math.floor((healthOf(horse).currentValue - 3) / 5) * 5], hurt = healthOf(horse);
        hurt.setCurrentValue(hurt.effectiveMax - 2);
        took.push(await feed(t, player, horse, item), hurt.effectiveMax - hurt.currentValue);
        horse.remove();
        const foal = t.spawn(`minecraft:${kind}`, 2, 0, 2, BORN), parts = foal.getComponent("minecraft:ageable").getFeedItems().filter((one) => one.item === "minecraft:golden_apple").map(({ growth }) => growth.toFixed(2));
        await t.wait(3);
        for (let i = 1; i <= 5; i++) took.push(await feed(t, player, foal, item), isBaby(foal));
        foal.remove();
        results[`${kind} ${item.split(":")[1]}`] = `${took} ${parts}`;
    }
    t.log(results);
    for (const kind of ["horse", "donkey", "mule"]) for (const [golden, iron] of [["golden_apple", "purest_iron_apple"], ["enchanted_golden_apple", "enchanted_purest_iron_apple"]]) t.equal(results[`${kind} ${iron}`], results[`${kind} ${golden}`], `${kind} and ${iron}`);
}, { ticks: 2400 });

test("wild horses become calm", async (t) => {
    pen(t);
    const player = t.player(0, 0, 0), results = {};
    await t.wait(10);
    for (const kind of ["horse", "donkey", "mule"]) {
        const wild = t.spawn(`minecraft:${kind}`, 2, 0, 2, WILD);
        await t.wait(3);
        let took = 0;
        for (let i = 0; i < 10; i++) took += Number(await feed(t, player, wild));
        t.equal(took, 10, `a wild ${kind} takes them`);
        wild.getComponent("minecraft:rideable").addRider(player);
        const start = system.currentTick;
        await t.until(() => isTamed(wild), 75, `riding a ${kind}`);
        await t.wait(20);
        t.ok(player.getComponent("minecraft:riding"), `a tame ${kind} throws somebody off`);
        t.equal(wild.getComponent("minecraft:is_tamed").tamedToPlayerId, player.id, "whose it is");
        results[kind] = system.currentTick - start - 20;
        wild.remove();
        await t.wait(3);
    }
    t.log("tame after so many ticks", results);
}, { ticks: 900 });

for (const [one, other, kind, second] of [["horse", "horse", "horse", APPLE], ["horse", "donkey", "mule", APPLE], ["donkey", "donkey", "donkey", ENCHANTED], ["horse", "horse", "horse", GOLDEN], ["horse", "horse", "horse", "minecraft:golden_carrot"]]) test(`${one} and ${other}, and ${second.split(":")[1]}`, async (t) => {
    pen(t);
    const player = t.player(0, 0, 0), a = t.spawn(`minecraft:${one}`, 2, 0, 4, TAMED), b = t.spawn(`minecraft:${other}`, -2, 0, 4, TAMED);
    await t.wait(10);
    t.ok(await feed(t, player, a, APPLE), "the first takes it");
    t.ok(!await feed(t, player, a, APPLE), "it takes none while it is in love");
    t.ok(await feed(t, player, b, second), "the second takes it");
    const start = system.currentTick, foals = () => ["horse", "donkey", "mule"].flatMap((type) => t.entities(`minecraft:${type}`, 30)).filter(isBaby);
    player.teleport(t.at(0.5, 0, -6.5));
    await t.until(() => foals().length, 590, "a foal");
    const [foal] = foals();
    t.equal(foal.typeId, `minecraft:${kind}`, "what it is");
    await t.wait(2);
    t.log("after", system.currentTick - start, "ticks", "orbs", t.entities("minecraft:xp_orb").length, "speed", [a, b, foal].map((horse) => horse.getComponent("minecraft:movement").currentValue.toFixed(3)), "health", healthOf(foal).effectiveMax, "color", [a, b, foal].map((horse) => horse.getComponent("minecraft:variant")?.value));
    t.ok(t.entities("minecraft:xp_orb").length > 0, "experience");
    t.ok(!isTamed(foal), "it has to be tamed");
    for (const horse of [a, b]) t.ok(!await feed(t, player, horse, APPLE), "they rest");
    t.equal(foals().length, 1, "foals");
}, { ticks: 900 });

test("golden apples still bring horses together", async (t) => {
    pen(t);
    const player = t.player(0, 0, 0), a = t.spawn("minecraft:horse", 2, 0, 2, TAMED), b = t.spawn("minecraft:horse", 4, 0, 2, TAMED), mule = t.spawn("minecraft:mule", -5, 0, -5, TAMED);
    await t.wait(10);
    t.ok(!await feed(t, player, mule), "a healthy mule takes none");
    for (const horse of [a, b]) t.ok(await feed(t, player, horse, GOLDEN), "it takes a golden one");
    await t.until(() => t.entities("minecraft:horse", 30).some(isBaby), 590, "a foal");
    for (const horse of [a, b]) t.ok(!await feed(t, player, horse, APPLE), "they rest");
    await t.wait(150);
    t.equal(t.entities("minecraft:horse", 30).length, 3, "horses");
}, { ticks: 900 });

// ---- silver hunger

const WHOLE = "\uF600", HALF = "\uF601";
const row = (points) => HALF.repeat(points % 2) + WHOLE.repeat(Math.floor(points / 2));
/** Somebody with so much food, saturation and silver. */
async function eater(t, { food = 14, saturation = 3, points = 4, x = 0 } = {}) {
    const player = t.player(x, 0, 0);
    await t.wait(10);
    setNeeds(player, food, saturation, 0);
    if (points) await ask(t, player, "give", { points });
    return player;
}
/** Makes somebody so hungry that the game takes so many points, and tells how they are after that. */
async function tire(t, player, points) {
    if (points > 4) await tire(t, player, points - 4);
    needOf(player, "exhaustion").setCurrentValue(Math.min(points, 4) * POINT + 1);
    await t.wait(points + 3);
    const { points: left = 0, row: signs, lent } = await ask(t, player);
    t.equal(signs, row(left), "the row");
    return `${left} silver, ${needs(player)}${lent ? `, ${lent} lent` : ""}`;
}

test("silver goes first", async (t) => {
    const player = await eater(t), other = await eater(t, { x: 4, points: 16 }), results = [];
    t.equal((await ask(t, player)).row, row(4), "two drumsticks");
    t.equal((await ask(t, other)).row, row(16), "eight drumsticks");
    for (const points of [1, 2]) results.push(await tire(t, player, points));
    t.equal(results.join(" | "), "3 silver, 14 3 1 | 1 silver, 14 3 1", "saturation stays as long as there is silver");
    t.equal(await tire(t, player, 3), "0 silver, 14 1 1", "the rest of a bigger cost goes on to the saturation");
    t.equal(await tire(t, player, 2), "0 silver, 13 0 1", "and then to the food");
    t.equal(await tire(t, other, 1), "15 silver, 14 3 1", "somebody else has their own");
    setNeeds(other, 14, 0, 0);
    await ask(t, other, "forget");
    t.equal(await tire(t, other, 5), "10 silver, 14 0 1", "without any saturation, after coming back");
});

test("hungry people with silver", async (t) => {
    const player = await eater(t, { food: 0, saturation: 0, points: 4 });
    await t.wait(2);
    t.equal(`${needs(player)} ${(await ask(t, player)).lent}`, "7 0 0 7", "what they see, and what is lent");
    const health = t.health(player);
    await t.wait(200);
    t.equal(t.health(player), health, "nobody starves");
    t.equal(await tire(t, player, 1), "3 silver, 7 0 1, 7 lent", "a cost");
    // eating: 5 points of food
    await eat(t, player, "minecraft:bread");
    t.equal(`${needOf(player, "hunger").currentValue} ${(await ask(t, player)).lent}`, "7 2", "after some bread");
    await eat(t, player, "minecraft:bread");
    t.equal(`${needOf(player, "hunger").currentValue} ${(await ask(t, player)).lent} ${(await ask(t, player)).points}`, "10 0 3", "after more");
    const other = await eater(t, { food: 2, saturation: 0, points: 3, x: 4 });
    t.equal(`${needOf(other, "hunger").currentValue} ${(await ask(t, other)).lent}`, "7 5", "lent to somebody else");
    t.equal(await tire(t, other, 4), "0 silver, 1 0 1", "the last silver, and a point of their own. What was lent is taken back");
}, { ticks: 900 });

test("silver ends", async (t) => {
    const player = await eater(t, { food: 3, saturation: 0, points: 16 });
    await ask(t, player, "shorten", { left: 60 });
    t.equal(needOf(player, "hunger").currentValue, 7, "lent");
    await t.wait(50);
    t.equal((await ask(t, player)).points, 16, "a moment before");
    await t.wait(15);
    t.equal(`${(await ask(t, player)).points} ${needs(player)}`, "undefined 3 0 0", "after its time");
    await ask(t, player, "give", { points: 4 });
    t.ok(await eat(t, player, "minecraft:milk_bucket"), "drinking milk");
    t.equal(`${(await ask(t, player)).points} ${needs(player)}`, "undefined 3 0 0", "after milk");
    await ask(t, player, "give", { points: 4 });
    player.kill();
    await t.wait(10);
    player.respawn();
    await t.until(() => t.health(player) > 0, 60, "a new life");
    await t.wait(10);
    const { points, lent } = await ask(t, player);
    t.equal(`${points} ${lent} ${needOf(player, "hunger").currentValue}`, "undefined 0 20", "after dying");
}, { ticks: 600 });

test("silver doesn't add up", async (t) => {
    const player = await eater(t, { points: 0 });
    await eat(t, player, APPLE);
    t.equal((await ask(t, player)).points, 4, "one apple");
    await eat(t, player, APPLE);
    t.equal((await ask(t, player)).points, 4, "two apples");
    await eat(t, player, ENCHANTED);
    t.equal((await ask(t, player)).points, 16, "an enchanted one after that");
    await ask(t, player, "shorten", { left: 100 });
    await eat(t, player, APPLE);
    const { points, meals } = await ask(t, player);
    t.ok(points === 16 && meals[0].left < 100, `a normal one changes nothing for now: ${points} ${JSON.stringify(meals)}`);
    await t.wait(80);
    const later = await ask(t, player);
    t.ok(later.points === 4 && later.meals.length === 1 && later.meals[0].left > 2200, `but it counts when the other one is over: ${JSON.stringify(later)}`);
    await ask(t, player, "give", { points: 16 });
    setNeeds(player, 20, 5);
    await ask(t, player, "forget");
    await tire(t, player, 14);
    t.equal((await ask(t, player)).points, 2, "nearly empty");
    await eat(t, player, APPLE);
    t.equal((await ask(t, player)).points, 4, "a normal one fills it up to its own amount");
}, { ticks: 900 });

test("silver and healing", async (t) => {
    const player = await eater(t, { food: 20, saturation: 5, points: 16 }), other = await eater(t, { food: 17, saturation: 5, points: 16, x: 4 });
    healthOf(player).setCurrentValue(10), healthOf(other).setCurrentValue(10);
    await t.wait(260);
    t.log("healed", t.health(player), needs(player), (await ask(t, player)).points, "other", t.health(other), needs(other), (await ask(t, other)).points);
    t.ok(t.health(player) >= 12, "healing with enough food");
    t.ok((await ask(t, player)).points < 15, "which silver pays for");
    t.equal(needs(player).split(" ").slice(0, 2).join(" "), "20 5", "and not the food");
    t.equal(t.health(other), 10, "silver doesn't count as food for healing");
}, { ticks: 600 });

test("what costs silver", async (t) => {
    const player = await eater(t, { points: 16 }), results = {};
    // right before the game takes a point
    const nearly = async (name, action) => {
        const { points: before } = await ask(t, player);
        needOf(player, "exhaustion").setCurrentValue(3.995);
        await t.wait(2);
        await action();
        await t.wait(4);
        results[name] = `${before - (await ask(t, player)).points} ${needs(player).split(" ").slice(0, 2)}`;
    };
    await nearly("nothing", () => {});
    await nearly("a hammer", async () => {
        system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 0, charge: 0, damage: 0 }));
        await t.wait(3);
        player.lookAtLocation(t.at(0.5, 6, 20));
        player.useItemInSlot(0);
        await t.wait(20);
    });
    t.wear(player, "Feet", `${Q}purest_iron_boots`);
    t.fill(-3, -3, 4, 3, -1, 10, "minecraft:water");
    await nearly("boots", async () => {
        player.teleport(t.at(0.5, 1, 7.5)), player.clearVelocity();
        await t.wait(3);
        system.sendScriptEvent(`${Q}boots_press`, JSON.stringify({ player: player.name, steer: { x: 0, y: 1 } }));
        await t.wait(4);
    });
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    t.wear(player, "Feet", undefined), setNeeds(player, 14, 3, 0);
    await t.wait(10);
    t.log(results);
    t.equal(results.nothing, "0 14,3", "without doing anything");
    for (const what of ["a hammer", "boots"]) t.equal(results[what], "1 14,3", what);
}, { ticks: 600 });

test("katanas and silver", async (t) => {
    const player = await eater(t, { food: 0, saturation: 0, points: 0 }), results = {};
    const arm = (main) => {
        for (const [slot, stack] of [["Mainhand", new ItemStack(main)], ["Offhand", new ItemStack(`${Q}katana`)]]) t.wear(player, slot, stack);
        player.runCommand("scriptevent quality_of_life:guard_rest 0");
    };
    const crosses = async () => {
        let isOn;
        const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => { if (id === "quality_of_life_test:guard" && JSON.parse(message).player === player.id) isOn = JSON.parse(message).guards; });
        player.runCommand("scriptevent quality_of_life:guard_look");
        await t.until(() => isOn !== undefined, 10, "an answer");
        system.afterEvents.scriptEventReceive.unsubscribe(listener);
        return isOn;
    };
    arm(`${Q}katana`);
    await t.wait(5);
    player.runCommand("scriptevent quality_of_life:guard_use");
    await t.wait(2);
    results.hungry = await crosses();
    await ask(t, player, "give", { points: 4 });
    await t.wait(2);
    player.runCommand("scriptevent quality_of_life:guard_use");
    await t.wait(2);
    results.silver = await crosses();
    const zombie = t.spawn("minecraft:iron_golem", 0, 0, 3);
    for (const damage of [3, 12]) {
        player.applyDamage(damage, { cause: "entityAttack", damagingEntity: zombie });
        await t.wait(12);
        results[`hit ${damage}`] = `${(await ask(t, player)).points ?? 0} ${needs(player).split(" ")[0]}`;
    }
    zombie.remove();
    await t.wait(60);
    t.log(results);
    t.equal(results.hungry, false, "crossing them with an empty stomach");
    t.equal(results.silver, true, "crossing them with silver");
    t.equal(results["hit 3"], "3 7", "a hit");
    t.equal(results["hit 12"], "0 0", "a hard hit, which takes the last of it");
}, { ticks: 600 });

test("a dash and silver", async (t) => {
    const player = await eater(t, { food: 0, saturation: 0, points: 2 });
    t.wear(player, "Mainhand", `${Q}dash_katana`), t.wear(player, "Offhand", `${Q}dash_katana`);
    await t.wait(10);
    const from = t.relative(player.location).z;
    player.useItemInSlot(0);
    await t.wait(40);
    t.log("dashed", t.relative(player.location).z - from, await ask(t, player), needs(player));
    t.ok(t.relative(player.location).z - from > 3, "a dash");
    t.equal(`${(await ask(t, player)).points} ${needOf(player, "hunger").currentValue}`, "1 7", "what it costs");
}, { ticks: 600 });

test("coffee and silver", async (t) => {
    const player = await eater(t, { food: 3, saturation: 0, points: 4 }), coffee = (seconds) => system.sendScriptEvent(`${Q}coffee_start`, JSON.stringify({ player: player.name, seconds }));
    const now = async () => `${needOf(player, "hunger").currentValue} ${(await ask(t, player)).lent} ${(await ask(t, player)).points}`;
    coffee(3);
    await t.wait(5);
    t.equal(await now(), "7 4 4", "both");
    await t.wait(80);
    t.equal(await now(), "7 4 4", "the coffee is over, and silver still lends them food");
    coffee(8);
    await ask(t, player, "shorten", { left: 40 });
    await t.wait(50);
    t.equal(await now(), "7 4 undefined", "the silver is over, and coffee still lends them food");
    await t.wait(160);
    t.equal(await now(), "3 0 undefined", "both are over");
}, { ticks: 600 });

test("silver in a peaceful world", async (t) => {
    t.cleanup.push(() => t.dimension.runCommand("difficulty normal"));
    t.dimension.runCommand("difficulty peaceful");
    const player = await eater(t);
    await tire(t, player, 3);
    t.equal((await ask(t, player)).points, 4, "silver");
}, { alone: true });

restartTest("horses, a zombie villager and a chest when the world is closed", async (t) => {
    pen(t, 10);
    const player = t.player(0, 0, 0), foal = t.spawn("minecraft:horse", 2, 0, 2, BORN), wild = t.spawn("minecraft:donkey", -2, 0, 2, WILD), mob = t.spawn("minecraft:zombie_villager_v2", 0, 0, -4);
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(LEFT, 0, 20));
    await t.wait(10);
    for (const effect of ["weakness", "slowness", "fire_resistance"]) mob.addEffect(effect, 6000, { amplifier: effect === "slowness" ? 250 : 0 });
    for (const [horse, apples] of [[foal, 3], [wild, 10]]) for (let i = 0; i < apples; i++) t.ok(await feed(t, player, horse), "it doesn't take one");
    await t.together();
    return { foal: foal.id, wild: wild.id, mob: mob.id };
}, async (t, ids) => {
    const player = t.player(0, 0, 0), [foal, wild, mob] = [ids.foal, ids.wild, ids.mob].map((id) => world.getEntity(id));
    await t.wait(20);
    for (let i = 4; i <= 5; i++) t.ok(isBaby(foal) && await feed(t, player, foal), `apple ${i} of a foal`);
    t.ok(!isBaby(foal), "the apples from before don't count any more");
    wild.getComponent("minecraft:rideable").addRider(player);
    await t.until(() => isTamed(wild), 75, "riding the donkey");
    player.teleport(t.at(0.5, 0, -7.5));
    player.setItem(new ItemStack(APPLE), 0, true);
    await t.wait(3);
    t.ok(await click(t, player, mob) && mob.hasComponent("minecraft:is_shaking"), "the zombie villager");
    const at = chestAt(t, IGLOO, 20);
    await openAll(t, [player], [at]);
    t.equal(count(stacksIn(boxOf(t.dimension.getBlock(at)))).join(), "1,0,1,0", "a chest from before");
}, { ticks: 1200 });

// ---- what they do in a fight

test("how hard katanas hit", async (t) => {
    const player = t.player(0, 0, 0), results = {}, round = (n) => Math.round(n * 100) / 100;
    /** Somebody who stands there and does nothing. A dash only hits enemies. */
    const victim = (type, far) => {
        const mob = t.spawn(`minecraft:${type}`, 0, 0, far);
        for (const [effect, level] of [["slowness", 250], ["weakness", 250], ["health_boost", 9]]) mob.addEffect(effect, 20000, { amplifier: level, showParticles: false });
        return mob;
    };
    const ready = (mob, far) => {
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        mob.teleport(t.at(0.5, 0, 0.5 + far));
        healthOf(mob).resetToMaxValue();
    };
    const lossOf = (mob) => healthOf(mob).effectiveMax - healthOf(mob).currentValue;
    const arm = (type) => {
        player.setItem(new ItemStack(type), 0, true);
        player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack(type));
    };
    await t.wait(10);
    for (const [name, item, cut, dash] of [["nothing", undefined, 7, 6], ["the normal one", APPLE, 10.1, 8.8], ["the enchanted one", ENCHANTED, 14.13, 12.44]]) {
        if (item) await eat(t, player, item);
        arm(`${Q}katana`);
        const cow = victim("cow", 2);
        player.runCommand("scriptevent quality_of_life:katana_next 0");
        await t.wait(13);
        let lost = 0;
        for (let i = 0; i < 10; i++) {
            ready(cow, 2);
            await t.wait(1);
            player.attackEntity(cow);
            await t.wait(9);
            lost += lossOf(cow);
        }
        cow.remove();
        arm(`${Q}dash_katana`);
        const enemy = victim("vindicator", 3);
        player.runCommand("scriptevent quality_of_life:dash_rest 0");
        await t.wait(12);
        ready(enemy, 3);
        player.useItemInSlot(0);
        await t.until(() => lossOf(enemy), 20, "the dash");
        results[name] = [round(lost), round(lossOf(enemy))];
        // 19 cuts, because they come in threes of one, two and three
        t.near(results[name][0], 19 * cut, 0.2, `ten clicks after ${name}`);
        t.near(results[name][1], dash, 0.02, `a dash after ${name}`);
        enemy.remove();
        await t.wait(30);
    }
    t.log("ten clicks and a dash", results);
}, { ticks: 900 });
