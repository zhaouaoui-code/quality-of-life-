import { BlockVolume, Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WHOLE = `${Q}thors_hammer`, CHARGED = `${WHOLE}_charged`, BROKEN = `${WHOLE}_broken`, COIL = `${Q}tesla_coil`, WIRE = `${Q}copper_wire`;
const COOLDOWN = "quality_of_life_thors_hammer";

/** Gives a hammer with everything that only the add-on itself knows. */
async function give(t, player, hammer = {}, slot = 0) {
    system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot, charge: 0, damage: 0, ...hammer }));
    if (slot < 9) player.selectedSlotIndex = slot;
    await t.wait(3);
}
const container = (player) => player.getComponent("minecraft:inventory").container;
const inSlot = (player, slot = 0) => container(player).getItem(slot);
const equip = (mob) => { for (const [slot, name] of [["head", "helmet"], ["chest", "chestplate"], ["legs", "leggings"], ["feet", "boots"]]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 diamond_${name}`); };
const undress = (mob) => { for (const slot of ["head", "chest", "legs", "feet"]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`); };
const wornOf = (stack) => {
    const durability = stack?.getComponent("minecraft:durability");
    return durability?.damage;
};
/** What an item says about its charge. */
const chargeOf = (stack) => {
    const line = (stack?.getRawLore() ?? []).flatMap(({ rawtext }) => rawtext ?? []).flatMap((part) => [part, ...(part.rawtext ?? [])]).find(({ translate }) => translate?.endsWith("ground_slams"));
    return Number(line ? (Array.isArray(line.with) ? line.with[0] : line.with.rawtext[0].text) : 0);
};
const describe = (stack) => (stack ? `${stack.typeId.replace(Q, "")} charge ${chargeOf(stack)} damage ${wornOf(stack)}${stack.nameTag ? ` named ${stack.nameTag}` : ""}` : "nothing");
const flying = (t) => t.entities(WHOLE);
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);

/** Looks at a place. */
async function look(t, player, place) {
    player.lookAtLocation(place);
    await t.wait(4);
}
const middle = (entity) => entity.getAABB().center;
/** Holds the button for some ticks. */
async function press(t, player, ticks = 1, slot = 0) {
    player.useItemInSlot(slot);
    await t.wait(ticks);
    player.stopUsingItem();
    await t.wait(2);
}
/** Uses what a player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up, slot = 0) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    // A simulated player needs a break between two things that it does
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(slot, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(2);
    return used;
}
/** Uses a block with an empty hand. */
async function touch(t, player, x, y, z, face) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(6);
    const used = player.interactWithBlock(t.at(x, y, z), face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(2);
    return used;
}
async function hit(t, player, target) {
    let hits = false;
    for (let i = 0; i < 20 && !hits; i++) {
        player.lookAtEntity(target);
        await t.wait(1);
        hits = player.attackEntity(target);
    }
    await t.wait(1);
    return hits;
}
/** Somebody who stands still. */
async function dummy(t, type, x, y, z, health) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    if (type !== "minecraft:player") mob.addEffect("fire_resistance", 20000, { showParticles: false });
    if (health) {
        mob.addEffect("health_boost", 20000, { amplifier: Math.ceil(health / 4), showParticles: false });
        await t.wait(1);
        mob.getComponent("minecraft:health").setCurrentValue(health);
        // Some zombies come into the world with armor
        if (type === "minecraft:zombie") undress(mob);
    }
    return mob;
}
const leap = (player) => system.sendScriptEvent(`${Q}hammer_leap`, player.name);
const lightning = (t, x, y, z) => t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(x + 0.5, y, z + 0.5));
/** Lifts a player up, and presses sneak in the air. */
async function slam(t, player, high = 2.2) {
    const { x, y, z } = player.location;
    player.isSneaking = false;
    await t.wait(1);
    player.teleport({ x, y: y + high, z });
    await t.wait(3);
    player.isSneaking = true;
}

test("the item", async (t) => {
    const player = t.player();
    await t.wait(10);
    container(player).setItem(0, new ItemStack(WHOLE));
    container(player).setItem(20, new ItemStack(CHARGED));
    await t.wait(4);
    const plain = inSlot(player), charged = inSlot(player, 20);
    t.equal(JSON.stringify(plain.getRawLore()).match(/hint_\w+/g)?.join(), "hint_coil,hint_empty", "what a new one says");
    t.ok(plain.keepOnDeath, "a new one stays after death");
    t.equal(describe(charged), "thors_hammer_charged charge 6 damage 0", "one from a command");
    t.equal(JSON.stringify(charged.getRawLore()).match(/hint_\w+/g)?.join(), "hint_charged,hint_leap,hint_bolt", "what a charged one says");
    // Worn down by something else, and repaired in an anvil
    const worn = new ItemStack(CHARGED), bar = worn.getComponent("minecraft:durability");
    t.equal(bar.maxDurability, 1000, "uses");
    bar.damage = 999;
    container(player).setItem(0, worn);
    await t.wait(4);
    t.equal(describe(inSlot(player)), "thors_hammer_broken charge 0 damage 999", "worn down");
    const repaired = inSlot(player), less = repaired.getComponent("minecraft:durability");
    less.damage -= 125;
    container(player).setItem(0, repaired);
    await t.wait(4);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 6 damage 874", "repaired with one end rod");
});

test("blows", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const damages = {};
    for (const hammer of [{}, { charge: 2 }, { damage: 999 }]) {
        await give(t, player, hammer);
        const sheep = await dummy(t, "minecraft:cow", 0, 0, 2, 40);
        await t.wait(15);
        const before = t.health(sheep);
        await hit(t, player, sheep);
        const stack = inSlot(player);
        damages[describe(stack)] = before - t.health(sheep);
        sheep.remove();
    }
    t.log("blows", damages);
    t.equal(JSON.stringify(damages), JSON.stringify({ "thors_hammer charge 0 damage 1": 9, "thors_hammer_charged charge 2 damage 1": 9, "thors_hammer_broken charge 0 damage 999": 1 }), "damage of blows");
    await give(t, player, { damage: 998, charge: 3, name: "Mjolnir" });
    const cow = await dummy(t, "minecraft:cow", 0, 0, 2, 40);
    await t.wait(15);
    await hit(t, player, cow);
    await t.wait(4);
    t.equal(describe(inSlot(player)), "thors_hammer_broken charge 0 damage 999 named Mjolnir", "the last blow breaks it");
});

test("throw", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { damage: 10, name: "Mjolnir" });
    const row = [];
    for (const z of [6, 10, 13, 16]) row.push(await dummy(t, "minecraft:zombie", 0, 0, z, 20));
    const spared = [await dummy(t, "minecraft:cow", 2, 0, 8), await dummy(t, "minecraft:villager_v2", -2, 0, 8), await dummy(t, "minecraft:enderman", 3, 0, 10)];
    const named = await dummy(t, "minecraft:zombie", -2, 0, 11);
    named.nameTag = "Bob";
    await t.wait(5);
    const before = [...row, ...spared, named].map((mob) => t.health(mob));
    const hungry = player.getComponent("minecraft:player.exhaustion").currentValue;
    await look(t, player, middle(row[0]));
    const start = system.currentTick;
    await press(t, player);
    await t.wait(1);
    const [hammer] = flying(t);
    t.ok(hammer, "it flies");
    t.equal(inSlot(player), undefined, "it left the hand");
    t.near(hammer.getProperty(`${Q}yaw`), 0, 6, "its head points to the front");
    t.equal(hammer.getProperty(`${Q}kind`), "whole", "its look");
    t.near(player.getComponent("minecraft:player.exhaustion").currentValue - hungry, 1, 0.3, "a throw makes hungry");
    await t.until(() => inSlot(player), 120, "it comes back");
    t.log("back after", system.currentTick - start, "health", [...row, ...spared, named].map((mob) => t.health(mob)), "before", before);
    const lost = [...row, ...spared, named].map((mob, i) => before[i] - t.health(mob));
    t.equal(lost.slice(0, 4).map((n) => (n > 6 ? "hit" : n)).join(), "hit,hit,hit,0", "three of them are hit");
    t.equal(lost.slice(4).join(), "0,0,0,0", "nobody else is hit");
    t.equal(describe(inSlot(player)), "thors_hammer charge 0 damage 11 named Mjolnir", "what comes back");
    t.ok(player.getItemCooldown(COOLDOWN) > 15, "it rests");
    t.equal(flying(t).length, 0, "nothing flies any more");
    await press(t, player);
    await t.wait(2);
    t.ok(inSlot(player), "it can't be thrown while it rests");
    await t.wait(20);
    await press(t, player);
    await t.wait(2);
    t.equal(inSlot(player), undefined, "it can be thrown again");
    await t.until(() => inSlot(player), 200, "it comes back again");
});

test("throw at somebody peaceful", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 4 });
    const cows = [await dummy(t, "minecraft:cow", 0, 0, 6), await dummy(t, "minecraft:cow", 3, 0, 9)], pig = await dummy(t, "minecraft:pig", -3, 0, 8);
    await t.wait(5);
    await look(t, player, middle(cows[0]));
    await press(t, player, 3);
    await t.wait(1);
    t.equal(flying(t)[0]?.getProperty(`${Q}kind`), "charged", "its look");
    await t.until(() => inSlot(player), 120, "it comes back");
    t.equal([...cows, pig].map((mob) => mob.isValid && t.health(mob)).join(), "2,2,10", "more of the same kind, and nobody else");
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 4 damage 1", "a throw costs no charge");
});

test("throw at walls and far away", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player);
    t.fill(-2, 0, 8, 2, 4, 8, "minecraft:stone");
    t.set(0, 0, 7, "minecraft:decorated_pot");
    await look(t, player, t.at(0.5, 3.2, 8));
    await press(t, player);
    let still = 0, farthest = 0;
    const way = [];
    await t.until(() => {
        const [hammer] = flying(t);
        if (hammer?.getProperty(`${Q}still`)) still++;
        if (hammer) {
            farthest = Math.max(farthest, t.relative(hammer.location).z);
            way.push(Object.values(t.relative(hammer.location)).map((n) => n.toFixed(1)).join("/"));
        }
        return inSlot(player);
    }, 120, "it comes back from a wall");
    t.log("way", way);
    t.ok(still >= 2 && still <= 6, `it sticks for a moment: ${still}`);
    t.near(farthest, 8, 0.4, "it stops at the wall");
    await t.wait(25);
    await look(t, player, t.at(0.5, 0.5, 7.5));
    await press(t, player);
    await t.until(() => inSlot(player), 120, "it comes back from a pot");
    t.equal(t.block(0, 0, 7).typeId, "minecraft:air", "a pot breaks");
    t.fill(-2, 0, 8, 2, 4, 8, "minecraft:air");
    await t.wait(25);
    await look(t, player, t.at(0.5, 12, 30));
    const start = system.currentTick;
    await press(t, player);
    farthest = 0;
    await t.until(() => {
        for (const hammer of flying(t)) farthest = Math.max(farthest, t.relative(hammer.location).z);
        return inSlot(player);
    }, 160, "it comes back from far away");
    t.log("far", farthest, "ticks", system.currentTick - start);
    t.ok(farthest > 24 && farthest < 38, `it turns around: ${farthest}`);
});

test("it breaks and is just an item", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { damage: 998, charge: 2 });
    await look(t, player, t.at(0.5, 4, 20));
    await press(t, player, 2);
    await t.wait(1);
    t.equal(flying(t)[0]?.getProperty(`${Q}kind`), "broken", "its look in the air");
    await t.until(() => inSlot(player), 160, "it comes back");
    t.equal(describe(inSlot(player)), "thors_hammer_broken charge 0 damage 999", "it is broken");
    await t.wait(25);
    await press(t, player, 2);
    await t.wait(2);
    t.equal(flying(t).length, 0, "it can't be thrown");
    player.isSneaking = true;
    await t.wait(2);
    await use(t, player, 2, -1, 0);
    t.equal(t.block(2, 0, 0).typeId, "minecraft:air", "it can't be put down");
    player.isSneaking = false;
    t.equal(describe(inSlot(player)), "thors_hammer_broken charge 0 damage 999", "nothing wears it down");
});

test("where it goes when it is back", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await look(t, player, t.at(0.5, 6, 12));
    const fly = async (prepare) => {
        await t.wait(22);
        container(player).clearAll();
        await give(t, player, {}, 2);
        await press(t, player, 1, 2);
        await t.wait(2);
        t.equal(flying(t).length, 1, "it flies");
        prepare();
        await t.until(() => !flying(t).length, 160, "it comes back");
        await t.wait(3);
    };
    await fly(() => container(player).setItem(2, new ItemStack("minecraft:rotten_flesh", 3)));
    t.equal(`${inSlot(player, 2)?.typeId} ${inSlot(player, 0)?.typeId}`, `${WHOLE} minecraft:rotten_flesh`, "what was picked up makes room");
    await fly(() => container(player).setItem(2, new ItemStack("minecraft:iron_sword")));
    t.equal(`${inSlot(player, 2)?.typeId} ${inSlot(player, 0)?.typeId}`, `minecraft:iron_sword ${WHOLE}`, "a sword stays");
    await fly(() => system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 2, charge: 0, damage: 999 })));
    t.equal(`${inSlot(player, 2)?.typeId} ${inSlot(player, 0)?.typeId}`, `${WHOLE} ${BROKEN}`, "a broken one makes room");
    await fly(() => { for (let slot = 0; slot < 36; slot++) container(player).setItem(slot, new ItemStack("minecraft:iron_sword")); });
    t.equal(t.dropped(WHOLE), 1, "without room it falls down");
    t.near(t.entities("minecraft:item")[0].location.z, player.location.z, 2, "at their feet");
});

test("mining wears it down", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 1 });
    t.set(2, 0, 0, "minecraft:dirt");
    player.lookAtBlock(t.at(2, 0, 0));
    await t.wait(3);
    player.breakBlock(t.at(2, 0, 0), Direction.Up);
    await t.until(() => t.block(2, 0, 0).typeId === "minecraft:air", 100, "the dirt breaks");
    await t.wait(4);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 1 damage 2", "a block wears it down like a trident");
});

test("put down and pick up", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 3, damage: 200, name: "Mjolnir" });
    await use(t, player, 2, -1, 0);
    t.equal(t.block(2, 0, 0).typeId, "minecraft:air", "only who sneaks puts it down");
    await t.wait(40);
    t.ok(inSlot(player), "it is in the hand");
    for (const [x, z, front] of [[2, 0, "west"], [-2, 0, "east"], [0, 2, "north"], [0, -2, "south"]]) {
        t.set(x, 0, z, front === "west" ? "minecraft:short_grass" : front === "east" ? "minecraft:water" : "minecraft:air");
        player.isSneaking = true;
        await t.wait(12);
        await use(t, player, x, -1, z);
        t.equal(t.block(x, 0, z).typeId, WHOLE, `it stands in the ${front}`);
        t.equal(state(t.block(x, 0, z), "minecraft:cardinal_direction"), front, "its front");
        t.equal(state(t.block(x, 0, z), "lit"), true, "it is lit");
        t.equal(inSlot(player), undefined, "it left the hand");
        player.isSneaking = false;
        await t.wait(12);
        await touch(t, player, x, 0, z, Direction.Up);
        t.equal(t.block(x, 0, z).typeId, "minecraft:air", "it is picked up");
        t.equal(describe(inSlot(player)), "thors_hammer_charged charge 3 damage 200 named Mjolnir", "what is picked up");
    }
    // With something else in the hand
    player.isSneaking = true;
    await t.wait(12);
    await use(t, player, 2, -1, 0);
    player.isSneaking = false;
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await t.wait(12);
    await use(t, player, 2, 0, 0, Direction.Up);
    t.equal(t.block(2, 0, 0).typeId, "minecraft:air", "picked up with a sword in the hand");
    t.equal(`${inSlot(player)?.typeId} ${describe(inSlot(player, 1))}`, "minecraft:iron_sword thors_hammer_charged charge 3 damage 200 named Mjolnir", "both are there");
    t.equal(t.carried(player, CHARGED) + t.dropped(CHARGED), 1, "there is only one");
    // Whoever sneaks wants to place something, as with a chest. Simulated players can't do that with a chest either
    t.set(2, 0, 0, WHOLE);
    player.setItem(new ItemStack("minecraft:stone", 4), 0, true);
    player.isSneaking = true;
    await t.wait(12);
    await use(t, player, 2, 0, 0, Direction.Up);
    t.equal(t.block(2, 0, 0).typeId, WHOLE, "nobody picks it up with a block in the hand who sneaks");
});

test("who may put it down, and where", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Adventure });
    await t.wait(10);
    await give(t, player);
    player.isSneaking = true;
    await t.wait(2);
    await use(t, player, 2, -1, 0);
    t.equal(t.block(2, 0, 0).typeId, "minecraft:air", "not in adventure mode");
    t.set(2, 0, 2, WHOLE);
    player.setGameMode(GameMode.Survival);
    await dummy(t, "minecraft:cow", 2, 0, 0);
    await t.wait(5);
    await use(t, player, 2, -1, 0);
    t.equal(t.block(2, 0, 0).typeId, "minecraft:air", "not where a cow stands");
    await use(t, player, -2, -1, 0);
    t.equal(t.block(-2, 0, 0).typeId, WHOLE, "where there is room");
});

test("it is broken like a block", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const put = async (hammer) => {
        container(player).clearAll();
        t.entities("minecraft:item").forEach((item) => item.remove());
        await give(t, player, hammer);
        player.isSneaking = true;
        await t.wait(12);
        await use(t, player, 2, -1, 0);
        player.isSneaking = false;
        t.equal(t.block(2, 0, 0).typeId, WHOLE, "it stands there");
        await t.wait(12);
    };
    const found = () => t.entities("minecraft:item").map((entity) => { const { itemStack } = entity.getComponent("minecraft:item"); return describe(itemStack); }).filter((name) => name.includes("hammer")).join();
    await put({ charge: 5, damage: 77, name: "Mjolnir" });
    // Nothing but a player breaks it
    t.dimension.createExplosion(t.at(3.5, 0.5, 0.5), 4, { breaksBlocks: true });
    await t.wait(3);
    t.equal(t.block(2, 0, 0).typeId, WHOLE, "explosions don't destroy it");
    t.dimension.runCommand(`setblock ${Object.values(t.at(2, 0, 0)).join(" ")} air destroy`);
    await t.wait(4);
    t.equal(found(), "thors_hammer_charged charge 5 damage 77 named Mjolnir", "what drops");
    t.fill(-3, -1, -3, 6, -1, 3, "minecraft:stone");
    player.setGameMode(GameMode.Creative);
    await put({});
    t.equal(describe(inSlot(player)), "thors_hammer charge 0 damage 0", "in creative mode it also stays in the hand");
    player.selectedSlotIndex = 1;
    await t.wait(2);
    player.breakBlock(t.at(2, 0, 0), Direction.Up);
    await t.until(() => t.block(2, 0, 0).typeId !== WHOLE, 40, "creative mode breaks it");
    await t.wait(4);
    t.equal(found(), "", "a plain one is gone in creative mode");
    await put({ charge: 2 });
    container(player).clearAll();
    player.breakBlock(t.at(2, 0, 0), Direction.Up);
    await t.until(() => t.block(2, 0, 0).typeId !== WHOLE, 40, "creative mode breaks it");
    await t.wait(4);
    t.equal(found(), "thors_hammer_charged charge 2 damage 0", "a charged one is not lost");
}, { ticks: 800 });

test("lightning charges it", async (t) => {
    const player = t.player(0, 0, 4);
    await t.wait(10);
    const charged = (x, y, z) => state(t.block(x, y, z), "lit");
    // Struck itself, beside and below a rod, beside a coil, at the end of a wire
    t.set(0, 0, 0, WHOLE);
    lightning(t, 0, 1, 0);
    await t.wait(4);
    t.equal(charged(0, 0, 0), true, "struck by lightning");
    t.set(8, 0, 0, WHOLE);
    t.set(9, 0, 0, "minecraft:lightning_rod", { facing_direction: 1 });
    lightning(t, 9, 1, 0);
    await t.wait(6);
    t.equal(charged(8, 0, 0), true, "beside a rod");
    t.set(-8, 0, 0, WHOLE);
    t.set(-8, 1, 0, "minecraft:lightning_rod", { facing_direction: 1 });
    lightning(t, -8, 2, 0);
    await t.wait(6);
    t.equal(charged(-8, 0, 0), true, "below a rod");
    t.set(0, 0, 10, COIL);
    for (const x of [1, 2, 3]) t.set(x, 0, 10, WIRE);
    t.set(4, 0, 10, WHOLE);
    lightning(t, 0, 1, 10);
    await t.until(() => charged(4, 0, 10), 60, "a coil charges it through a wire");
    await touch(t, player, 0, 0, 0, Direction.Up);
    t.log("touch from far", describe(inSlot(player)));
    player.teleport(t.at(0.5, 0, 2.5));
    await t.wait(4);
    if (!inSlot(player)) await touch(t, player, 0, 0, 0, Direction.Up);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 6 damage 0", "all its charges");
});

test("the charge of a coil goes into the hand", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 2 });
    t.set(2, 0, 0, COIL);
    await use(t, player, 2, 0, 0, Direction.West);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 2 damage 0", "an empty coil has nothing");
    t.set(2, 0, 0, COIL, { [`${Q}lit`]: true });
    await t.wait(2);
    await use(t, player, 2, 0, 0, Direction.West);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 6 damage 0", "a charged coil fills it");
    t.equal(state(t.block(2, 0, 0), "lit"), false, "the coil is empty");
    t.set(2, 0, 0, COIL, { [`${Q}lit`]: true });
    await t.wait(15);
    await use(t, player, 2, 0, 0, Direction.West);
    t.equal(state(t.block(2, 0, 0), "lit"), true, "a full hammer takes nothing");
    t.equal(flying(t).length, 0, "and doesn't fly off");
});

test("ground slam", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 2 });
    const near = await dummy(t, "minecraft:cow", 2, 0, 0, 40), far = await dummy(t, "minecraft:cow", 0, 0, 4, 40), out = await dummy(t, "minecraft:cow", 0, 0, -7, 40);
    const wolf = await dummy(t, "minecraft:wolf", -2, 0, 0);
    wolf.getComponent("minecraft:tameable")?.tame(player);
    t.fill(-5, 0, 3, -3, 2, 3, "minecraft:stone");
    const hidden = await dummy(t, "minecraft:cow", -4, 0, 4, 40);
    await t.wait(10);
    const before = [near, far, out, wolf, hidden].map((mob) => t.health(mob)), places = [near, far].map((mob) => mob.location);
    await slam(t, player);
    await t.wait(4);
    t.equal(chargeOf(inSlot(player)), 2, "it costs nothing before it hits");
    let high = 0;
    for (let i = 0; i < 14; i++) {
        high = Math.max(high, t.relative(near.location).y);
        await t.wait(1);
    }
    t.log("health", before, [near, far, out, wolf, hidden].map((mob) => t.health(mob)), "pushed", Math.hypot(near.location.x - places[0].x, near.location.z - places[0].z), Math.hypot(far.location.x - places[1].x, far.location.z - places[1].z), "up", high);
    t.equal([near, far, out, wolf, hidden].map((mob, i) => before[i] - t.health(mob)).join(), "10,10,0,0,0", "damage");
    t.ok(near.location.x - places[0].x > 2 && far.location.z - places[1].z > 1, "they are pushed away");
    t.ok(high > 0.4, `and up: ${high}`);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 1 damage 2", "what it costs");
    t.equal(t.health(player), 20, "the player isn't hurt");
    await slam(t, player);
    await t.wait(12);
    t.equal(chargeOf(inSlot(player)), 1, "it rests");
    await t.wait(20);
    await slam(t, player, 8);
    await t.wait(2);
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the ground is too far away");
    await t.wait(40);
    player.addEffect("instant_health", 1, { amplifier: 5 });
    await slam(t, player);
    await t.wait(12);
    t.equal(describe(inSlot(player)), "thors_hammer charge 0 damage 4", "the last charge");
    // From a fall: it stops that, and the last blocks don't hurt
    await give(t, player, { charge: 1 });
    player.isSneaking = false;
    await t.wait(30);
    const health = t.health(player);
    player.teleport(t.at(0.5, 9, 0.5));
    await t.until(() => t.relative(player.location).y < 2.9, 40, "falls");
    player.isSneaking = true;
    await t.wait(16);
    t.equal(chargeOf(inSlot(player)), 0, "a slam out of a fall");
    t.equal(t.health(player), health, "without damage from the fall");
}, { ticks: 800 });

test("leap", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    const top = async () => {
        let high = 0;
        for (let i = 0; i < 60 && (i < 5 || !player.isOnGround); i++) {
            high = Math.max(high, t.relative(player.location).y);
            await t.wait(1);
        }
        await t.wait(2);
        return high;
    };
    leap(player);
    await t.wait(3);
    t.ok(player.isOnGround, "only who sneaks leaps");
    player.isSneaking = true;
    await t.wait(2);
    leap(player);
    const high = await top();
    t.log("top", high, "health", t.health(player));
    t.near(high, 12.1, 0.5, "how high");
    t.near(t.health(player), 11, 1, "the way down hurts");
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 5 damage 1", "what it costs");
    // Onto somebody
    player.addEffect("instant_health", 1, { amplifier: 5 });
    await t.wait(25);
    const below = await dummy(t, "minecraft:cow", 0, 0, 0, 40), beside = await dummy(t, "minecraft:cow", 2, 0, 0, 40), away = await dummy(t, "minecraft:cow", 5, 0, 0, 40);
    await t.wait(5);
    const before = [below, beside, away].map((cow) => t.health(cow)), places = [below, beside].map((cow) => cow.location), health = t.health(player);
    leap(player);
    await t.wait(5);
    below.teleport(t.at(0.5, 0, 0.5));
    await top();
    t.log("landing", before, [below, beside, away].map((cow) => t.health(cow)), "player", health, t.health(player));
    t.equal([below, beside, away].map((cow, i) => before[i] - t.health(cow)).join(), "4,4,0", "those below take the damage");
    t.equal(t.health(player), health, "the player doesn't");
    await t.wait(5);
    t.ok(Math.hypot(beside.location.x - places[1].x, beside.location.z - places[1].z) < 0.3, "nobody is pushed away");
    for (const cow of [below, beside, away]) cow.remove();
    // No room, and stuck
    t.set(0, 2, 0, "minecraft:stone");
    await t.wait(25);
    leap(player);
    await t.wait(3);
    t.equal(chargeOf(inSlot(player)), 4, "no room");
    t.set(0, 2, 0, "minecraft:air");
    t.set(0, 0, 0, "minecraft:web");
    await t.wait(2);
    leap(player);
    await t.wait(3);
    t.equal(chargeOf(inSlot(player)), 4, "stuck");
    t.set(0, 0, 0, "minecraft:air");
    // In the air, out of a fall
    player.addEffect("instant_health", 1, { amplifier: 5 });
    player.teleport(t.at(0.5, 20, 0.5));
    await t.wait(14);
    const from = t.relative(player.location).y;
    leap(player);
    let low = from;
    for (let i = 0; i < 4; i++) {
        low = Math.min(low, t.relative(player.location).y);
        await t.wait(1);
    }
    const second = await top();
    t.log("out of a fall", from, low, second, "health", t.health(player));
    t.near(second - low, 12, 0.6, "also in the air");
}, { ticks: 900 });

test("leap while running", async (t) => {
    const player = t.player(0, 0, -10);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    player.isSprinting = true;
    player.moveToLocation(t.at(0.5, 0, 30), { speed: 1 });
    await t.wait(15);
    const before = player.getVelocity(), start = t.relative(player.location);
    player.isSneaking = true;
    await t.wait(1);
    leap(player);
    const way = [];
    for (let i = 0; i < 20; i++) {
        await t.wait(1);
        const { y, z } = t.relative(player.location);
        way.push(`${y.toFixed(1)}/${z.toFixed(1)}`);
    }
    t.log("running", before, start, way);
});

test("lightning bolt", async (t) => {
    const player = t.player(0, 0, -20);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    const target = await dummy(t, "minecraft:zombie", 0, 0, 15, 20), next = await dummy(t, "minecraft:zombie", 2, 0, 16, 20), cow = await dummy(t, "minecraft:cow", -2, 0, 15);
    equip(target);
    target.addEffect("health_boost", 2000, { amplifier: 18 });
    await t.wait(2);
    target.getComponent("minecraft:health").setCurrentValue(95);
    await t.wait(3);
    await look(t, player, middle(target));
    // Too early
    await press(t, player, 25);
    await t.wait(3);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 6 damage 0", "too early");
    t.equal(flying(t).length, 0, "and it isn't thrown");
    await t.wait(5);
    const before = t.health(next), calm = t.health(cow);
    let credit;
    const deaths = world.afterEvents.entityDie.subscribe(({ damageSource, deadEntity }) => { if (deadEntity.id === target.id) credit = damageSource.damagingEntity?.id; });
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(deaths));
    await press(t, player, 42);
    await t.wait(3);
    t.log("after the bolt", describe(inSlot(player)), "player", t.relative(player.location), player.getViewDirection(), "target", target.isValid && t.relative(target.location), "others", t.health(next), t.entities().map((e) => `${e.typeId} ${e.isValid && JSON.stringify(t.relative(e.location))}`));
    t.ok(!target.isValid || t.health(target) <= 0, `it kills through armor: ${target.isValid && t.health(target)}`);
    t.equal(credit, player.id, "the player killed it");
    t.near(before - t.health(next), 4, 0.1, "it jumps to the next one");
    t.equal(t.health(cow), calm, "but not to a cow");
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 5 damage 2", "what it costs");
    t.ok(player.getItemCooldown(COOLDOWN) > 20, "it rests");
    next.remove();
    await t.wait(35);
    const ravager = await dummy(t, "minecraft:ravager", 0, 0, 10);
    await t.wait(3);
    await look(t, player, middle(ravager));
    const strong = t.health(ravager);
    await press(t, player, 42);
    await t.wait(3);
    t.near(strong - t.health(ravager), 25, 0.1, "bosses lose less");
    ravager.remove();
    // A pet is in the way
    await t.wait(35);
    const wolf = await dummy(t, "minecraft:wolf", 0, 0, 3), pig = await dummy(t, "minecraft:pig", 0, 0, 6);
    wolf.getComponent("minecraft:tameable")?.tame(player);
    await t.wait(3);
    await look(t, player, middle(pig));
    await press(t, player, 42);
    await t.wait(3);
    t.ok(wolf.isValid && t.health(wolf) > 0, "pets are spared");
    t.ok(!pig.isValid || t.health(pig) <= 0, "and it goes on behind them");
    await t.wait(35);
    player.addEffect("resistance", 2000, { amplifier: 5 });
    const crystal = t.spawn("minecraft:ender_crystal", 0, 0, 12);
    await t.wait(3);
    await look(t, player, middle(crystal));
    await press(t, player, 42);
    await t.wait(3);
    t.ok(!crystal.isValid, "end crystals break");
    await t.wait(35);
    player.teleport(t.at(0.5, 0, 0.5));
    t.fill(-2, 0, -4, 2, 3, -4, "minecraft:glass");
    const safe = await dummy(t, "minecraft:zombie", 0, 0, -7);
    await t.wait(3);
    await look(t, player, middle(safe));
    await press(t, player, 42);
    await t.wait(3);
    t.equal(t.health(safe), 20, "not through glass");
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 1 damage 10", "what is left");
    // Something else in the hand ends it
    await t.wait(35);
    player.useItemInSlot(0);
    await t.wait(15);
    player.selectedSlotIndex = 3;
    await t.wait(35);
    player.selectedSlotIndex = 0;
    player.stopUsingItem();
    await t.wait(3);
    t.equal(chargeOf(inSlot(player)), 1, "whoever takes something else doesn't shoot");
}, { ticks: 1200 });

test("nobody loses it", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 3, damage: 20, name: "Mjolnir" }, 4);
    await give(t, player, { damage: 999 }, 20);
    container(player).setItem(8, new ItemStack("minecraft:dirt", 5));
    await give(t, player, { charge: 1 }, 2);
    // One of them is in the air
    await look(t, player, t.at(0.5, 8, 15));
    await press(t, player, 2, 2);
    await t.wait(4);
    t.equal(flying(t).length, 1, "one flies");
    player.teleport(t.at(10.5, 0, 0.5));
    await t.wait(1);
    player.kill();
    await t.wait(10);
    t.equal(t.dropped(CHARGED) + t.dropped(BROKEN) + t.dropped(WHOLE), 0, "none drops");
    t.equal(t.dropped("minecraft:dirt"), 5, "everything else does");
    t.equal(flying(t).length, 0, "nothing flies");
    player.respawn();
    await t.wait(3);
    player.teleport(t.at(0.5, 0, 0.5));
    const start = system.currentTick;
    t.equal([2, 4, 20].map((slot) => inSlot(player, slot)?.typeId).join(), ",,", "not back yet");
    await t.until(() => flying(t).length === 3, 60, "they come flying");
    const places = flying(t).map((hammer) => t.relative(hammer.location));
    t.log("after", system.currentTick - start, "from", places);
    t.ok(places.every(({ x }) => x > 6), "from where they died");
    await t.until(() => !flying(t).length, 120, "they arrive");
    await t.wait(2);
    t.equal([2, 4, 20].map((slot) => describe(inSlot(player, slot))).join("; "), "thors_hammer_charged charge 1 damage 1; thors_hammer_charged charge 3 damage 20 named Mjolnir; thors_hammer_broken charge 0 damage 999", "each in its place");
});

test("it stays with keepInventory", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 3 }, 4);
    world.gameRules.keepInventory = true;
    t.cleanup.push(() => { world.gameRules.keepInventory = false; });
    player.kill();
    await t.wait(10);
    player.respawn();
    await t.wait(5);
    t.equal(describe(inSlot(player, 4)), "thors_hammer_charged charge 3 damage 0", "it is there at once");
    await t.wait(60);
    t.equal(flying(t).length, 0, "nothing flies");
    t.equal(t.carried(player, CHARGED), 1, "one hammer");
}, { alone: true });

test("what harms it", async (t) => {
    let x = -30;
    for (const [name, harm] of Object.entries({
        lightning: (at) => t.dimension.spawnEntity("minecraft:lightning_bolt", at),
        fire: () => {},
    })) {
        const at = t.at((x += 12) + 0.5, 0, 20.5);
        if (name === "fire") t.set(x, 0, 20, "minecraft:lava");
        const item = t.dimension.spawnItem(new ItemStack(CHARGED), at), other = t.dimension.spawnItem(new ItemStack("minecraft:cobblestone"), at);
        await t.wait(3);
        harm(at);
        await t.wait(20);
        t.log("lying around", name, item.isValid, "cobblestone", other.isValid);
        t.ok(item.isValid, `${name} doesn't destroy it`);
    }
});

test("throw at something else", async (t) => {
    const player = t.player(0, 0, 0), other = t.player(0, 0, 6);
    await t.wait(10);
    const shoot = async (target, prepare) => {
        await t.wait(22);
        // Some of them push the player away
        player.teleport(t.at(0.5, 0, 0.5));
        await give(t, player);
        await look(t, player, middle(target));
        prepare?.();
        await press(t, player);
        t.equal(flying(t).length, 1, "it flies");
        await t.until(() => inSlot(player), 120, "it comes back");
    };
    await shoot(other);
    t.equal(t.health(other), 12, "players are hit");
    world.gameRules.pvp = false;
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    other.addEffect("instant_health", 1, { amplifier: 5 });
    await shoot(other);
    t.equal(t.health(other), 20, "but not where they can't fight each other");
    other.teleport(t.at(-15, 0, -15));
    const breeze = await dummy(t, "minecraft:breeze", 0, 0, 6);
    await shoot(breeze);
    t.equal(t.health(breeze), 30, "breezes throw it back");
    breeze.remove();
    const cow = await dummy(t, "minecraft:cow", 0, 0, 7, 20);
    let item;
    await shoot(cow, () => { item = t.dimension.spawnItem(new ItemStack("minecraft:cobblestone"), t.at(0.5, 1.2, 4)); });
    t.equal([t.health(cow), item.isValid].join(), "12,true", "items are not in the way");
    cow.remove();
    const boat = t.spawn("minecraft:boat", 0, 0, 6);
    await t.wait(3);
    await shoot(boat);
    t.ok(!boat.isValid, "boats break");
    player.addEffect("resistance", 2000, { amplifier: 5 });
    const crystal = t.spawn("minecraft:ender_crystal", 0, 0, 8);
    await t.wait(3);
    await shoot(crystal);
    t.ok(!crystal.isValid, "end crystals break");
}, { alone: true });

test("a bolt at the head of the dragon", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    for (const name of ["head", "body"]) {
        const dragon = t.spawn("minecraft:ender_dragon", 0, 10, 25), aim = () => (name === "head" ? dragon.getHeadLocation() : middle(dragon));
        player.useItemInSlot(0);
        for (let i = 0; i < 44; i++) {
            player.lookAtLocation(aim());
            await t.wait(1);
        }
        const before = t.health(dragon), far = Math.hypot(...Object.values(aim()).map((n, i) => n - Object.values(player.location)[i]));
        player.stopUsingItem();
        await t.wait(3);
        t.log("dragon", name, before - t.health(dragon), "far", far, describe(inSlot(player)));
        if (name === "head") t.near(before - t.health(dragon), 25, 0.1, "at its head");
        else t.near(before - t.health(dragon), 7.25, 0.1, "everywhere else");
        dragon.remove();
        await t.wait(32);
    }
}, { dimension: "the_end" });

test("somebody leaves while it flies", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player);
    await look(t, player, t.at(0.5, 8, 15));
    await press(t, player);
    await t.wait(2);
    t.equal(flying(t).length, 1, "it flies");
    player.disconnect();
    await t.wait(3);
    t.equal(flying(t).length, 0, "it doesn't stay in the air");
    t.equal(t.dropped(WHOLE), 0, "and doesn't drop");
});

test("something takes it away", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 2, name: "Mjolnir" });
    await look(t, player, t.at(0.5, 8, 15));
    await press(t, player);
    await t.wait(3);
    t.dimension.runCommand(`kill @e[type=${WHOLE},x=${t.origin.x},y=${t.origin.y},z=${t.origin.z},r=60]`);
    await t.wait(3);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 2 damage 1 named Mjolnir", "a command that kills it gives it back");
    await t.wait(25);
    await press(t, player);
    await t.wait(3);
    player.teleport({ x: t.origin.x, y: 130, z: t.origin.z }, { dimension: world.getDimension("the_end") });
    await t.until(() => inSlot(player), 10, "it is there in another dimension too");
    t.equal(flying(t).length, 0, "nothing is left behind");
});

test("out of an anvil", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.set(2, 0, 0, "minecraft:anvil");
    const touched = [];
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe(({ block, player: by }) => { if (by.id === player.id) touched.push(block.typeId); });
    t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(listener));
    player.setItem(new ItemStack("minecraft:stick"), 0, true);
    await use(t, player, 2, 0, 0, Direction.Up);
    t.log("touched", touched);
    // No script can use the anvil, so this is only about what comes out of it
    await give(t, player, { charge: 3, damage: 500, name: "Mjolnir" }, 5);
    await give(t, player, { charge: 2, damage: 999 }, 6);
    t.equal([5, 6].map((slot) => describe(inSlot(player, slot))).join("; "), "thors_hammer_charged charge 3 damage 500 named Mjolnir; thors_hammer_broken charge 0 damage 999", "a new one is just the same");
    const mended = inSlot(player, 6);
    mended.getComponent("minecraft:durability").damage = 874;
    container(player).setItem(6, undefined);
    await t.wait(2);
    container(player).setItem(6, mended);
    await t.wait(3);
    t.equal(describe(inSlot(player, 6)), "thors_hammer_charged charge 2 damage 874", "one end rod wakes its lightning up");
});

test("the dragon doesn't break it", async (t) => {
    // It flies through everything else
    t.fill(-9, 8, 14, 9, 13, 34, "minecraft:dirt");
    let hammers = 0;
    for (let x = -8; x <= 8; x += 4) for (let y = 9; y <= 13; y += 2) for (let z = 15; z <= 33; z += 3) {
        t.set(x, y, z, WHOLE);
        hammers++;
    }
    const count = (type) => [...t.dimension.getBlocks(new BlockVolume(t.at(-9, 8, 14), t.at(9, 13, 34)), { includeTypes: [type] }).getBlockLocationIterator()].length;
    const dirt = count("minecraft:dirt");
    const dragon = t.spawn("minecraft:ender_dragon", 0, 10, 25);
    await t.wait(60);
    t.log("dirt", dirt, count("minecraft:dirt"), "hammers", hammers, count(WHOLE), "dropped", t.dropped(WHOLE));
    dragon.remove();
    t.ok(count("minecraft:dirt") < dirt, "it broke the dirt");
    await t.wait(4);
    t.equal([count(WHOLE), t.dropped(WHOLE)].join(), `${hammers},0`, "and no hammer");
}, { dimension: "the_end" });

test("a slam while gathering lightning", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 4 });
    player.useItemInSlot(0);
    await t.wait(15);
    await slam(t, player);
    await t.wait(30);
    player.stopUsingItem();
    await t.wait(3);
    t.equal(describe(inSlot(player)), "thors_hammer_charged charge 3 damage 2", "it slams the ground, but doesn't shoot");
});

test("from above the highest block", async (t) => {
    // Somebody who stands on the highest block that one can place has the eyes outside of the world
    const top = t.dimension.heightRange.max - t.origin.y;
    t.fill(-3, top - 1, -3, 3, top - 1, 12, "minecraft:stone");
    const player = t.player(0, top, 0);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    /** Far above everything else in this test. */
    const upThere = () => t.entities(WHOLE, 500);
    const fly = async () => {
        const way = [];
        await press(t, player);
        t.equal(upThere().length, 1, "it flies");
        await t.until(() => {
            for (const { location } of upThere()) way.push(t.relative(location));
            return inSlot(player);
        }, 160, "it comes back");
        t.log("way", way.map(({ y, z }) => `${(y - top).toFixed(1)}/${z.toFixed(1)}`));
        await t.wait(25);
        return way;
    };
    const zombie = await dummy(t, "minecraft:zombie", 0, top, 9, 40);
    await look(t, player, middle(zombie));
    await fly();
    t.near(t.health(zombie), 32, 0.2, "it hits somebody up there");
    await look(t, player, t.at(0.5, top + 20, 20));
    t.ok((await fly()).some(({ y }) => y > top + 10), "it flies even higher");
    await look(t, player, middle(zombie));
    await press(t, player, 42);
    await t.wait(3);
    t.ok(!zombie.isValid || t.health(zombie) <= 0, "a bolt hits somebody up there");
    const cow = await dummy(t, "minecraft:cow", 2, top, 0, 40);
    await t.wait(35);
    await slam(t, player, 1.5);
    await t.wait(12);
    t.equal(t.health(cow), 30, "a slam too");
    // Without room in the inventory
    await t.wait(25);
    await look(t, player, t.at(0.5, top + 20, 20));
    await press(t, player);
    for (let slot = 0; slot < 36; slot++) container(player).setItem(slot, new ItemStack("minecraft:iron_sword"));
    await t.until(() => !upThere().length, 160, "it is back again");
    await t.wait(2);
    t.equal(t.entities("minecraft:item", 500).filter((item) => item.getComponent("minecraft:item").itemStack.typeId === CHARGED).length, 1, "without room it falls down");
});

test("somebody comes back who left while it was in the air", async (t) => {
    const player = t.player(0, 0, 0), heir = t.player(5, 0, -5);
    await t.wait(10);
    await give(t, player, { charge: 3, damage: 20, name: "Mjolnir" }, 4);
    await look(t, player, t.at(0.5, 8, 15));
    await press(t, player, 2, 4);
    await t.wait(2);
    t.equal(flying(t).length, 1, "it flies");
    const recall = (from) => system.sendScriptEvent(`${Q}hammer_recall`, JSON.stringify([from.name, heir.name]));
    recall(player);
    await t.wait(2);
    t.equal(describe(inSlot(heir, 4)), "thors_hammer_charged charge 3 damage 21 named Mjolnir", "it is where it was");
    player.disconnect();
    await t.wait(3);
    recall(heir);
    await t.wait(3);
    t.equal([flying(t).length, t.dropped(CHARGED), t.carried(heir, CHARGED)].join(), "0,0,1", "and there is only one");
});

test("ground slam in water and on a ladder", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await give(t, player, { charge: 6 });
    const cow = await dummy(t, "minecraft:cow", 4, 0, 0, 400);
    /** Presses sneak at a place, and tells how many charges that took and whether it hit. */
    const slamAt = async (y) => {
        player.isSneaking = false;
        await t.wait(35);
        const before = [chargeOf(inSlot(player)), t.health(cow)];
        cow.teleport(t.at(4.5, 0, 0.5));
        player.teleport(t.at(0.5, y, 0.5));
        await t.wait(3);
        const now = `${t.relative(player.location).y.toFixed(2)} water ${player.isInWater} climbs ${player.isClimbing} ground ${player.isOnGround}`;
        player.isSneaking = true;
        await t.wait(12);
        const cost = [before[0] - chargeOf(inSlot(player)), before[1] - t.health(cow)].join();
        t.log("slam at", y, now, cost);
        return cost;
    };
    const pool = (deep) => {
        t.fill(-3, 0, -3, 3, 5, 3, "minecraft:air");
        t.fill(-3, 0, -3, 3, deep - 1, 3, "minecraft:glass");
        t.fill(-2, 0, -2, 2, deep - 1, 2, "minecraft:water");
    };
    // The side of a pool protects those outside
    pool(1);
    t.equal((await slamAt(0.9)).split(",")[0], "1", "in shallow water");
    pool(2);
    t.equal((await slamAt(1.1)).split(",")[0], "1", "with the head above deeper water");
    pool(4);
    t.equal((await slamAt(1)).split(",")[0], "0", "not below the surface");
    t.fill(-2, 1, -2, 2, 2, 2, "minecraft:kelp");
    t.equal((await slamAt(1)).split(",")[0], "0", "and not among plants there");
    t.fill(-3, 0, -3, 3, 5, 3, "minecraft:air");
    t.fill(0, 0, -1, 0, 9, -1, "minecraft:stone");
    t.fill(0, 0, 0, 0, 9, 0, "minecraft:ladder", { facing_direction: 3 });
    t.equal(await slamAt(2), "1,10", "on a ladder");
    t.equal(await slamAt(6), "0,0", "but not far up on it");
});

for (const far of [160, 320]) test(`TRY somebody leaves ${far} blocks away`, async (t) => {
    const player = t.player(0, 0, 0), gone = {}, results = [];
    await t.wait(10);
    await give(t, player, { damage: 10 });
    const isThere = (z) => { try { return t.block(0, 0, z) !== undefined; } catch { return false; } };
    for (let round = 0; round < 24; round++) {
        const row = [];
        for (const z of [6, 10, 13]) row.push(await dummy(t, "minecraft:zombie", 0, 0, z, 20));
        const at = { x: t.origin.x - far, y: t.origin.y, z: t.origin.z }, area = `away${far}_${round}`;
        t.dimension.runCommand(`tickingarea add circle ${at.x} ${at.y} ${at.z} 4 ${area} true`);
        const other = spawnSimulatedPlayer({ dimension: t.dimension, ...at }, area, GameMode.Survival);
        await look(t, player, middle(row[0]));
        await t.wait(20);
        const early = round % 8, start = system.currentTick;
        let thrown = -1, back = -1;
        for (let tick = 0; tick < 60; tick++) {
            if (tick === 0) { other.disconnect(); if (round % 3) t.dimension.runCommand(`tickingarea remove ${area}`); }
            if (tick === early) { player.useItemInSlot(0); thrown = system.currentTick; }
            if (tick === early + 1) player.stopUsingItem();
            if (back < 0 && tick > early + 3 && inSlot(player)) back = system.currentTick - thrown;
            for (const z of [3, 9, 20, 35]) if (!isThere(z)) gone[`${round % 3 ? "area" : "player"} ${tick}`] = (gone[`${round % 3 ? "area" : "player"} ${tick}`] ?? 0) + 1;
            await t.wait(1);
        }
        if (!(round % 3)) t.dimension.runCommand(`tickingarea remove ${area}`);
        results.push(`${early}:${row.filter((mob) => mob.isValid && t.health(mob) < 20).length}/${back}`);
        for (const mob of row) if (mob.isValid) mob.remove();
        await t.wait(5);
    }
    t.log("hits and when it was back", results.join(" "), "land gone in ticks", gone);
}, { ticks: 3600 });
