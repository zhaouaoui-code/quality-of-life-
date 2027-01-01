import { BlockPermutation, Direction, EnchantmentType, EntityDamageCause, InputPermissionCategory, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, COIL = `${Q}tesla_coil`, BATTERY = `${Q}battery`, RESISTOR = `${Q}resistor`, BALL = `${Q}lightning_ball`;
const DAY = 24000, STRIKE = 7 * DAY;

const state = (block, name) => block.permutation.getState(Q + name);
/** How a wire looks, such as "side none far none up". */
const shape = (block) => (block.typeId === WIRE ? ["north", "east", "south", "west"].map((side) => state(block, side)).join(" ") + (state(block, "up") ? " +up" : "") : block.typeId);
const isLit = (t, x, y, z) => state(t.block(x, y, z), "lit") === true;
const bolt = (t, x, y, z) => t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(x + 0.5, y, z + 0.5));
/** A row of wire along x. */
const row = (t, x1, x2, z = 0, y = 0) => { for (let x = x1; x <= x2; x++) t.set(x, y, z, WIRE); };
const rod = (t, x, y, z, facing = 1) => t.set(x, y, z, "minecraft:lightning_rod", { facing_direction: facing });
const empty = (player) => player.getComponent("minecraft:equippable").setEquipment("Mainhand", undefined);

/** Uses what a player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(2);
    // A simulated player needs a break between two things that it does
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(0, t.at(x, y, z), face);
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
/** Hits somebody. */
async function hit(t, player, target) {
    let hits = false;
    for (let i = 0; i < 20 && !hits; i++) {
        player.lookAtEntity(target);
        await t.wait(1);
        hits = player.attackEntity(target);
    }
    await t.wait(2);
    return hits;
}

/** Asks the add-on about a block. */
let asked = 0;
async function ask(t, x, y, z) {
    const number = ++asked;
    let answer;
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== "quality_of_life_test:lightning") return;
        const said = JSON.parse(message);
        if (said.number === number) answer = said;
    });
    system.sendScriptEvent(`${Q}lightning_ask`, JSON.stringify({ dimension: t.dimension.id, ...t.at(x, y, z), number }));
    await t.until(() => answer, 10, "answer of the add-on");
    system.afterEvents.scriptEventReceive.unsubscribe(listener);
    for (const floor of answer.floors) floor.corner = t.relative(floor.corner);
    return answer;
}
const fill = (t, x, y, z, charge) => system.sendScriptEvent(`${Q}lightning_set`, JSON.stringify({ dimension: t.dimension.id, ...t.at(x, y, z), charge }));

test("wires connect", async (t) => {
    row(t, -3, 0);
    t.set(0, 0, 1, WIRE);
    t.set(-3, 0, 1, COIL);
    await t.wait(4);
    t.equal(shape(t.block(-2, 0, 0)), "none side none side", "in the middle of a row");
    t.equal(shape(t.block(0, 0, 0)), "none none side side", "corner");
    t.equal(shape(t.block(0, 0, 1)), "side none none none", "end");
    t.equal(shape(t.block(-3, 0, 0)), "none side side none", "beside a coil");
    for (const [type, states, expected] of [["minecraft:lightning_rod", { facing_direction: 1 }, "far"], ["minecraft:lightning_rod", { facing_direction: 4 }, "side"], ["minecraft:waxed_oxidized_lightning_rod", { facing_direction: 1 }, "far"],
        ["minecraft:lever", { lever_direction: "up_north_south" }, "far"], ["minecraft:lever", { lever_direction: "west" }, "side"], [BATTERY, {}, "side"], ["minecraft:iron_block", {}, "side"], ["minecraft:waxed_cut_copper", {}, "side"],
        [RESISTOR, {}, "side"], ["minecraft:weathered_copper", {}, "none"], ["minecraft:stone", {}, "none"], ["minecraft:redstone_wire", {}, "none"], ["minecraft:diamond_block", {}, "none"]]) {
        t.set(5, 0, 0, WIRE);
        t.set(6, 0, 0, type, states);
        await t.wait(3);
        t.equal(state(t.block(5, 0, 0), "east"), expected, `beside ${type} ${JSON.stringify(states)}`);
        t.set(6, 0, 0, "minecraft:air");
        await t.wait(3);
        t.equal(shape(t.block(5, 0, 0)), "none none none none", `${type} is gone`);
    }
});

test("a wire can be tapped where it can be seen", async (t) => {
    const ways = { north: [0, -1], east: [1, 0], south: [0, 1], west: [-1, 0] }, wrong = [], seen = {};
    for (let arms = 0; arms < 16; arms++) {
        t.fill(-1, 0, -1, 1, 0, 1, "minecraft:air");
        t.set(0, 0, 0, WIRE);
        Object.values(ways).forEach(([dx, dz], i) => arms >> i & 1 && t.set(dx, 0, dz, WIRE));
        await t.wait(3);
        for (const [way, [dx, dz]] of Object.entries(ways)) {
            const hit = t.dimension.getBlockFromRay(t.at(0.5 + dx * 0.42, 0.9, 0.5 + dz * 0.42), { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: true });
            const tapped = hit?.block.typeId === WIRE, arm = state(t.block(0, 0, 0), way) !== "none";
            seen[`${way} ${arm}`] = (seen[`${way} ${arm}`] ?? 0) + 1;
            if (tapped !== arm) wrong.push(`${shape(t.block(0, 0, 0))}: ${tapped ? "can" : "can't"} be tapped in the ${way}`);
        }
    }
    t.log(seen);
    t.equal(wrong.join("; "), "", "arms");
});

test("wires climb", async (t) => {
    // A step: the lower wire runs up the side of the block
    t.set(1, 0, 0, "minecraft:stone");
    t.set(1, 1, 0, WIRE);
    t.set(0, 0, 0, WIRE);
    await t.wait(4);
    t.equal(shape(t.block(0, 0, 0)), "none up none none", "at the foot of a step");
    t.equal(shape(t.block(1, 1, 0)), "none none none side", "on a step");
    // A block above the lower one is in the way
    t.set(0, 1, 0, "minecraft:stone");
    await t.wait(4);
    t.equal(shape(t.block(0, 0, 0)), "none none none none", "under a block");
    t.equal(shape(t.block(1, 1, 0)), "none none none none", "cut off by a block");
    t.set(0, 1, 0, "minecraft:glass");
    await t.wait(4);
    t.equal(shape(t.block(0, 0, 0)), "none up none none", "under glass");
    t.set(0, 1, 0, "minecraft:air");
    t.set(1, 0, 0, "minecraft:air");
    await t.wait(4);
    t.equal(t.block(1, 1, 0).typeId, "minecraft:air", "without ground it falls off");
    t.equal(shape(t.block(0, 0, 0)), "none none none none", "the step is gone");
    t.equal(t.dropped(WIRE), 1, "and drops");
    // Up a wall
    for (let y = 0; y < 4; y++) t.set(6, y, 0, WIRE);
    await t.wait(4);
    t.equal(shape(t.block(6, 0, 0)), "none none none none +up", "at the foot of a post");
    t.equal(shape(t.block(6, 3, 0)), "none none none none", "at the top of a post");
    t.set(6, 1, 0, "minecraft:air");
    await t.wait(8);
    t.equal(t.block(6, 2, 0).typeId + t.block(6, 3, 0).typeId, "minecraft:airminecraft:air", "the post falls down");
    t.equal(shape(t.block(6, 0, 0)), "none none none none", "its foot stays");
    // Where it can lie
    const grounds = { stone: true, glass: true, hopper: true, smooth_stone_slab: false, oak_stairs: false, oak_leaves: false, farmland: false, iron_block: true, copper_grate: true, oak_fence: false, soul_sand: true, chest: false, scaffolding: false, ice: true };
    let x = -20;
    for (const [type, holds] of Object.entries(grounds)) {
        t.set(x, 0, 8, `minecraft:${type}`);
        t.set(x, 1, 8, WIRE);
        x += 2;
    }
    t.set(x, 0, 8, "minecraft:smooth_stone_slab", { "minecraft:vertical_half": "top" });
    t.set(x, 1, 8, WIRE);
    t.set(x + 2, 0, 8, "minecraft:oak_stairs", { upside_down_bit: true });
    t.set(x + 2, 1, 8, WIRE);
    await t.wait(5);
    const wrong = Object.entries(grounds).filter(([, holds], i) => (t.block(-20 + 2 * i, 1, 8).typeId === WIRE) !== holds).map(([type]) => type);
    t.equal(wrong.join(), "", "grounds that hold a wire or not");
    t.ok(t.block(x, 1, 8).typeId === WIRE && t.block(x + 2, 1, 8).typeId === WIRE, "on an upper slab and on stairs that are upside down");
});

test("wires break", async (t) => {
    row(t, 0, 3);
    await t.wait(3);
    t.dimension.runCommand(`setblock ${t.at(-3, 0, 0).x} ${t.at(0, 0, 0).y} ${t.at(0, 0, 0).z} flowing_water`);
    await t.wait(20);
    t.log("water", [-3, -2, -1, 0, 1].map((x) => [t.block(x, 0, 0).typeId, t.block(x, 0, 0).permutation.getState("liquid_depth")]));
    await t.until(() => t.block(0, 0, 0).typeId !== WIRE, 60, "water washes it away");
    t.dimension.runCommand(`setblock ${t.at(-3, 0, 0).x} ${t.at(0, 0, 0).y} ${t.at(0, 0, 0).z} air`);
    await t.wait(40);
    t.ok(t.dropped(WIRE) >= 1, "and it drops");
    t.set(10, 0, 0, WIRE);
    t.set(11, 0, 0, "minecraft:stone");
    t.set(12, 0, 0, "minecraft:piston", { facing_direction: 5 });
    t.dimension.runCommand(`setblock ${t.at(12, 1, 0).x} ${t.at(12, 1, 0).y} ${t.at(12, 1, 0).z} redstone_block`);
    await t.wait(20);
    t.log("piston", t.block(9, 0, 0).typeId, t.block(10, 0, 0).typeId, t.block(11, 0, 0).typeId, t.block(13, 0, 0).typeId);
    t.equal(t.block(10, 0, 0).typeId, "minecraft:stone", "a piston pushes a block over it");
    const player = t.player(0, 0, 10);
    await t.wait(10);
    t.hold(player, WIRE, 10);
    t.ok(await use(t, player, 2, -1, 10), "place a wire");
    t.equal(t.block(2, 0, 10).typeId, WIRE, "placed");
    t.equal(t.held(player).amount, 9, "wires left");
    t.set(3, 0, 12, "minecraft:smooth_stone_slab");
    await t.wait(2);
    await use(t, player, 3, 0, 12);
    t.equal(t.block(3, 1, 12).typeId, "minecraft:air", "not on a slab");
    t.equal(t.held(player).amount, 9, "and no wire is lost");
    player.breakBlock(t.at(2, 0, 10), Direction.Up);
    await t.until(() => t.block(2, 0, 10).typeId !== WIRE, 10, "breaks at once");
    for (const [i, type] of [COIL, BATTERY, RESISTOR].entries()) {
        t.set(2, 0, 14 + 2 * i, type);
        await t.wait(2);
        t.dimension.runCommand(`setblock ${t.at(2, 0, 0).x} ${t.at(0, 0, 0).y} ${t.at(0, 0, 14 + 2 * i).z} air destroy`);
        await t.wait(3);
        t.equal(t.dropped(type), 1, `${type} drops`);
    }
});

test("lightning runs through wires", async (t) => {
    rod(t, 0, 0, 0);
    row(t, 1, 12);
    t.set(13, 0, 0, COIL);
    row(t, 1, 3, 5);
    t.set(4, 0, 5, COIL);
    await t.wait(5);
    bolt(t, 0, 1, 0);
    await t.wait(4);
    t.ok(isLit(t, 1, 0, 0), "the first wire glows");
    t.ok(!isLit(t, 10, 0, 0) && !state(t.block(13, 0, 0), "lit"), "it takes its time");
    const ticks = await t.until(() => state(t.block(13, 0, 0), "lit"), 20, "the coil is charged");
    t.near(4 + ticks, 14, 4, "one block per tick");
    await t.wait(14);
    t.equal([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12].filter((x) => isLit(t, x, 0, 0)).join(), "", "the wires go out again");
    t.equal(state(t.block(4, 0, 5), "lit"), false, "another coil gets nothing");
    // Right on the ground below a wire
    bolt(t, 2, 0, 5);
    await t.until(() => state(t.block(4, 0, 5), "lit"), 10, "a bolt on a wire");
    // A wire that a command made glowing
    t.set(8, 0, 9, WIRE, { [`${Q}lit`]: true });
    await t.wait(14);
    t.ok(!isLit(t, 8, 0, 9), "it goes out");
    // A glowing one still connects and breaks like any other
    t.set(8, 0, 9, WIRE, { [`${Q}lit`]: true });
    await t.wait(2);
    t.set(9, 0, 9, WIRE);
    await t.wait(3);
    t.ok(isLit(t, 8, 0, 9), "it still glows");
    t.equal(state(t.block(8, 0, 9), "east"), "side", "it connects while it glows");
    t.set(8, -1, 9, "minecraft:air");
    await t.wait(3);
    t.equal(t.block(8, 0, 9).typeId, "minecraft:air", "it breaks while it glows");
    const wire = t.block(1, 0, 5);
    wire.setPermutation(wire.permutation.withState(`${Q}lit`, true));
    await t.until(() => !isLit(t, 1, 0, 5), 45, "one that nobody else puts out");
});

test("lightning runs far and up", async (t) => {
    rod(t, -35, 0, -35);
    for (let i = -34; i <= 34; i++) t.set(i, 0, -35, WIRE);
    for (let i = -34; i <= 34; i++) t.set(34, 0, i, WIRE);
    for (let i = 33; i >= -34; i--) t.set(i, 0, 34, WIRE);
    t.set(-35, 0, 34, COIL);
    // Up a wall, over a step and down again
    rod(t, 0, 0, 0);
    for (let y = 0; y < 4; y++) t.set(1, y, 0, WIRE);
    t.set(2, 2, 0, "minecraft:stone");
    t.set(2, 3, 0, WIRE);
    t.set(3, 3, 0, "minecraft:stone");
    t.set(3, 4, 0, WIRE);
    t.set(4, 1, 0, "minecraft:stone");
    t.set(4, 2, 0, "minecraft:stone");
    t.set(4, 3, 0, WIRE);
    t.set(5, 1, 0, "minecraft:stone");
    t.set(5, 2, 0, WIRE);
    t.set(6, 2, 0, COIL);
    await t.wait(6);
    t.log("steps", [1, 2, 3].map((y) => shape(t.block(1, y, 0))), shape(t.block(2, 3, 0)), shape(t.block(3, 4, 0)), shape(t.block(4, 3, 0)), shape(t.block(5, 2, 0)));
    bolt(t, -35, 1, -35);
    bolt(t, 0, 1, 0);
    await t.until(() => state(t.block(6, 2, 0), "lit"), 25, "over the steps");
    const ticks = await t.until(() => state(t.block(-35, 0, 34), "lit"), 60, "after 206 wires");
    t.log("206 wires took about", ticks, "ticks more");
});

test("a large net", async (t) => {
    // 900 wires, with a battery and a rod on one side, and a coil and a floor behind a lever on the other
    for (let x = -14; x <= 15; x++) {
        for (let z = -14; z <= 15; z++) t.set(x, 0, z, WIRE);
        await t.wait(1);
    }
    const lever = (open) => t.set(16, 0, 0, "minecraft:lever", { lever_direction: "up_north_south", open_bit: open });
    const floors = async () => (await ask(t, -15, 0, 0)).floors.length;
    /** Waits until there are as many electrified floors, and says how long that took. */
    const until = async (count, most, what) => {
        const start = system.currentTick;
        while (await floors() !== count) {
            t.ok(system.currentTick - start < most, `not within ${most} ticks: ${what}`);
            await t.wait(1);
        }
        t.log(what, system.currentTick - start);
    };
    t.fill(18, -1, 0, 20, -1, 2, "minecraft:iron_block");
    row(t, 17, 18);
    lever(false);
    t.set(16, 0, 5, COIL);
    t.set(-15, 0, 0, BATTERY);
    await t.wait(4);
    fill(t, -15, 0, 0, 2 * STRIKE);
    await t.until(() => state(t.block(16, 0, 5), "lit"), 60, "the battery charges the coil");
    t.equal(await floors(), 0, "floors behind a closed lever");
    lever(true);
    await until(1, 20, "the lever is switched on");
    lever(false);
    await until(0, 30, "the lever is switched off");
    lever(true);
    await until(1, 20, "the lever is switched on again");
    for (let z = -14; z <= 15; z++) t.set(3, 0, z, "minecraft:air");
    await until(0, 30, "a row of wires is gone");
    t.set(3, 0, -14, WIRE);
    await until(1, 20, "one of them is back");
    for (let z = -13; z <= 15; z++) t.set(3, 0, z, WIRE);
    t.set(-15, 0, 0, "minecraft:air");
    await until(0, 30, "the battery is gone");
    // The farthest wire is 48 blocks away, so it is two blocks per tick
    t.set(16, 0, 5, "minecraft:air");
    await t.wait(2);
    t.set(16, 0, 5, COIL);
    rod(t, -15, 0, 3);
    await t.wait(4);
    bolt(t, -15, 1, 3);
    t.near(await t.until(() => state(t.block(16, 0, 5), "lit"), 40, "lightning comes to the coil"), 17, 3, "how long it is on its way");
    await until(1, 20, "the floor is struck");
});

test("rods lead into what they are mounted on", async (t) => {
    t.set(0, 0, 0, COIL);
    rod(t, 0, 1, 0);
    t.set(4, 0, 0, BATTERY);
    rod(t, 4, 1, 0);
    t.set(8, 0, 0, COIL);
    rod(t, 9, 0, 0, 5);
    t.set(12, 0, 0, COIL);
    rod(t, 13, 0, 0, 1);
    await t.wait(3);
    for (const [x, y] of [[0, 2], [4, 2], [9, 1], [13, 1]]) bolt(t, x, y, 0);
    await t.wait(8);
    t.ok(state(t.block(0, 0, 0), "lit"), "a coil under a rod");
    t.equal(state(t.block(4, 0, 0), "charge"), 2, "a battery under a rod");
    t.ok(state(t.block(8, 0, 0), "lit"), "a coil with a rod at its side");
    t.ok(!state(t.block(12, 0, 0), "lit"), "not a rod that stands beside it");
    t.equal((await ask(t, 4, 0, 0)).charge, STRIKE, "charge of the battery");
    bolt(t, 4, 2, 0);
    await t.wait(6);
    bolt(t, 4, 2, 0);
    await t.wait(6);
    t.equal((await ask(t, 4, 0, 0)).charge, 2 * STRIKE, "no more than two strikes");
    t.equal(state(t.block(4, 0, 0), "charge"), 4, "four bars");
});

test("levers and resistors", async (t) => {
    const lever = (open) => t.set(2, 0, 0, "minecraft:lever", { lever_direction: "up_north_south", open_bit: open });
    rod(t, 0, 0, 0);
    row(t, 1, 1);
    lever(false);
    row(t, 3, 3);
    t.set(4, 0, 0, COIL);
    await t.wait(4);
    bolt(t, 0, 1, 0);
    await t.wait(10);
    t.ok(!state(t.block(4, 0, 0), "lit"), "a lever stops it");
    lever(true);
    await t.wait(3);
    bolt(t, 0, 1, 0);
    await t.wait(10);
    t.ok(state(t.block(4, 0, 0), "lit"), "a switched on lever lets it through");
    // A resistor between two wires, redstone at its side
    rod(t, 0, 0, 6);
    row(t, 1, 1, 6);
    t.set(2, 0, 6, RESISTOR, { [`${Q}axis`]: "z" });
    row(t, 3, 3, 6);
    t.set(4, 0, 6, COIL);
    await t.wait(4);
    const resistor = () => ["axis", "open", "powered"].map((name) => state(t.block(2, 0, 6), name)).join(" ");
    t.equal(resistor(), "x false false", "it turns to the wires");
    bolt(t, 0, 1, 6);
    await t.wait(10);
    t.ok(!state(t.block(4, 0, 6), "lit"), "a closed resistor stops it");
    t.set(2, 0, 7, "minecraft:redstone_block");
    await t.until(() => resistor() === "x true true", 10, "a signal opens it");
    bolt(t, 0, 1, 6);
    await t.wait(10);
    t.ok(state(t.block(4, 0, 6), "lit"), "an open resistor lets it through");
    t.set(2, 0, 7, "minecraft:air");
    await t.until(() => resistor() === "x true false", 10, "it stays open without the signal");
    t.set(2, 0, 7, "minecraft:lever", { lever_direction: "up_north_south", open_bit: true });
    await t.until(() => resistor() === "x false true", 10, "the next signal closes it");
    // Power from an end does nothing
    t.set(10, 0, 0, RESISTOR);
    t.set(9, 0, 0, WIRE);
    await t.wait(3);
    t.set(11, 0, 0, "minecraft:redstone_block");
    await t.wait(8);
    t.equal(["axis", "open", "powered"].map((name) => state(t.block(10, 0, 0), name)).join(" "), "x false false", "power at its end");
    // A signal that is already there is no new one
    t.set(10, 0, 5, "minecraft:redstone_block");
    await t.wait(2);
    t.set(10, 0, 4, RESISTOR);
    await t.wait(8);
    t.equal(["axis", "open", "powered"].map((name) => state(t.block(10, 0, 4), name)).join(" "), "x false true", "placed beside a signal");
    // Dust
    t.set(16, 0, 0, RESISTOR);
    t.set(16, 0, 1, "minecraft:redstone_wire");
    t.set(16, 0, 2, "minecraft:redstone_wire");
    t.set(17, 0, 2, "minecraft:redstone_wire");
    await t.wait(4);
    t.set(18, 0, 2, "minecraft:redstone_block");
    await t.wait(8);
    t.equal(state(t.block(16, 0, 0), "open"), true, "a signal through dust");
});

test("resistors count every quick signal, like copper bulbs", async (t) => {
    const BULB = "minecraft:copper_bulb", faces = { "minecraft:cardinal_direction": "south" }, missed = {}, lost = {}, kinds = ["a block of redstone", "a lever behind a stone", "a repeater behind a stone", "an observer"];
    /** @param {number} kind @param {number} x @param {number} z @param {boolean} on */
    const give = (kind, x, z, on) => {
        if (kind === 0) t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
        else if (kind === 1) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else if (kind === 2) t.set(x, 0, z + 3, on ? "minecraft:redstone_block" : "minecraft:air");
        else t.set(x, 0, z + 2, on ? "minecraft:stone" : "minecraft:glass");
    };
    // Each kind in five places, a bulb and a resistor in each of them
    const places = [-20, -10, 0, 10, 20].flatMap((z) => kinds.flatMap((_, kind) => [[kind, kind * 10 - 18, z, false], [kind, kind * 10 - 13, z, true]]));
    for (const [kind, x, z, ours] of places) {
        if (ours) for (const dx of [-1, 1]) t.set(x + dx, 0, z, WIRE);
        t.set(x, 0, z, ours ? RESISTOR : BULB, ours ? { [`${Q}axis`]: "x" } : {});
        if (kind === 1 || kind === 2) t.set(x, 0, z + 1, "minecraft:stone");
        if (kind === 2) t.set(x, 0, z + 2, "minecraft:unpowered_repeater", faces);
        if (kind === 3) t.set(x, 0, z + 1, "minecraft:observer", { "minecraft:facing_direction": "south" });
        give(kind, x, z, false);
    }
    await t.wait(20);
    const isOpen = ([, x, z, ours]) => (ours ? state(t.block(x, 0, z), "open") : t.block(x, 0, z).permutation.getState("lit")), sums = kinds.map(() => 0);
    /** Whether the thing that gives a signal there does so now. The game itself loses one now and then, and then each of them has to do what its own one did. */
    const gives = ([kind, x, z]) => {
        const { typeId, permutation } = t.block(x, 0, z + (kind === 1 || kind === 2 ? 2 : 1));
        return [typeId === "minecraft:redstone_block", permutation.getState("open_bit"), typeId === "minecraft:powered_repeater", permutation.getState("powered_bit")][kind] === true;
    };
    const gave = places.map(() => false), signals = places.map(() => 0);
    const waitAndCount = async (ticks) => {
        for (let i = 0; i < ticks; i++) {
            places.forEach((place, j) => {
                const now = gives(place);
                if (now && !gave[j]) signals[j]++;
                gave[j] = now;
            });
            await t.wait(1);
        }
    };
    for (let round = 0; round < 60; round++) {
        const pulses = 1 + round % 3, length = 2 + round % 5, before = places.map(isOpen);
        signals.fill(0);
        for (let i = 0; i < pulses * 2; i++) {
            for (const [kind, x, z] of places) give(kind, x, z, i % 2 === 0);
            await waitAndCount(length);
        }
        await waitAndCount(14);
        places.forEach((place, i) => {
            const [kind, , , ours] = place, hasTurned = isOpen(place) !== before[i];
            if (hasTurned && !ours) sums[kind]++;
            if (hasTurned !== (signals[i] % 2 === 1)) ((ours ? missed : lost)[kinds[kind]] ??= []).push(`${signals[i]} of ${pulses} of ${length}`);
            if (kind < 3 && signals[i] !== pulses) (lost[`${kinds[kind]} itself`] ??= []).push(`${signals[i]} of ${pulses} of ${length}`);
        });
    }
    t.log("times that bulbs changed in 60 rounds:", sums, "missed by them:", lost, "by resistors:", missed);
    t.ok(sums.slice(0, 3).every((sum) => sum > 100), "the bulbs don't hear the signals");
    t.equal(JSON.stringify(missed), "{}", "signals missed");
}, { ticks: 3000, alone: true });

test("resistors only hear redstone at their two sides", async (t) => {
    const lever = (place, way, on) => t.set(...place, "minecraft:lever", { lever_direction: way, open_bit: on });
    // At the sides are a lever behind a stone and dust, both without power. Another lever is below the stone under it, and then on a stone above it.
    t.fill(-1, 1, -1, 1, 1, 1, "minecraft:stone");
    t.set(0, 2, 0, RESISTOR, { [`${Q}axis`]: "x" });
    for (const dx of [-1, 1]) t.set(dx, 2, 0, WIRE);
    t.set(0, 2, 1, "minecraft:stone");
    t.set(0, 3, 0, "minecraft:stone");
    t.set(0, 2, -1, "minecraft:redstone_wire");
    const levers = { below: [[0, 0, 0], "down_north_south"], above: [[0, 4, 0], "up_north_south"], beside: [[0, 2, 2], "south"] };
    lever(...levers.beside, false);
    const turned = {};
    for (const [where, place] of Object.entries(levers)) {
        lever(...place, false);
        await t.wait(20);
        for (const length of [2, 3, 4, 5, 20]) {
            const before = state(t.block(0, 2, 0), "open");
            lever(...place, true);
            await t.wait(length);
            lever(...place, false);
            await t.wait(16);
            (turned[where] ??= []).push(state(t.block(0, 2, 0), "open") !== before);
        }
        t.set(...place[0], "minecraft:air");
    }
    t.equal(JSON.stringify(turned), JSON.stringify({ below: Array(5).fill(false), above: Array(5).fill(false), beside: Array(5).fill(true) }), "whether signals of 2, 3, 4, 5 and 20 ticks count");
    // When the land of another test is unloaded, a short signal can get lost
}, { alone: true });

test("resistors don't count a signal twice that only gets stronger and weaker", async (t) => {
    const BULB = "minecraft:copper_bulb", places = [[-9, false, false], [-3, true, false], [3, false, true], [9, true, true]], turned = [0, 0, 0, 0];
    for (const [x, ours, throughStone] of places) {
        const y = throughStone ? 1 : 0;
        if (ours) for (const dx of [-1, 1]) t.set(x + dx, 0, 0, WIRE);
        t.set(x, 0, 0, ours ? RESISTOR : BULB, ours ? { [`${Q}axis`]: "x" } : {});
        if (throughStone) t.fill(x - 1, 0, 1, x + 1, 0, 3, "minecraft:stone");
        t.fill(x, y, 1, x, y, 2, "minecraft:redstone_wire");
        t.set(x, y, 3, "minecraft:redstone_block");
    }
    await t.wait(20);
    const open = () => places.map(([x, ours]) => (ours ? state(t.block(x, 0, 0), "open") : t.block(x, 0, 0).permutation.getState("lit")));
    t.equal(open().join(), "true,true,true,true", "the signal that is always there");
    for (let round = 0; round < 40; round++) {
        const before = open();
        for (const [x,, throughStone] of places) t.set(x - 1, throughStone ? 1 : 0, 1, round % 2 ? "minecraft:air" : "minecraft:redstone_block");
        for (let i = 0; i < 1 + round % 7; i++) {
            await t.wait(1);
            open().forEach((is, k) => { if (is !== before[k]) turned[k]++; });
        }
    }
    await t.wait(20);
    // A bulb right beside dust does turn
    t.log("turned by a signal that never stops:", turned);
    t.equal(`${turned[1]} ${turned[3]}`, "0 0", "how often resistors turned");
}, { ticks: 600 });

test("players place resistors and batteries", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const [type, x, z, name, expected] of [[RESISTOR, 3, 0, `${Q}axis`, "x"], [RESISTOR, 0, 3, `${Q}axis`, "z"], [BATTERY, -3, 0, "minecraft:cardinal_direction", "east"], [BATTERY, 0, -3, "minecraft:cardinal_direction", "south"]]) {
        player.setItem(new ItemStack(type, 2), 0, true);
        t.ok(await use(t, player, x, -1, z), `place ${type}`);
        t.equal(t.block(x, 0, z).permutation.getState(name), expected, `${type} at ${x} ${z}`);
    }
});

test("resistors hear redstone while land with redstone on it is unloaded", async (t) => {
    // If that happens just when a block changes, the game never tells this block about redstone again. So a resistor has to look for itself
    const all = [], faces = { "minecraft:cardinal_direction": "south" };
    for (let x = -30; x <= 30; x += 12) for (let z = -30; z <= 30; z += 10) all.push([x, z]);
    for (const [x, z] of all) {
        for (const at of [x, x + 6]) {
            t.set(at - 1, 0, z, WIRE);
            t.set(at, 0, z, RESISTOR, { [`${Q}axis`]: "x" });
            t.set(at + 1, 0, z, WIRE);
        }
        t.set(x + 6, 0, z + 1, "minecraft:unpowered_repeater", faces);
        // a signal that comes through a stone
        t.set(x, 0, z + 5, RESISTOR, { [`${Q}axis`]: "x" });
        t.set(x, 0, z + 6, "minecraft:stone");
    }
    await t.wait(5);
    const opened = () => all.filter(([x, z]) => [[x, z], [x + 6, z], [x, z + 5]].every(([x, z]) => state(t.block(x, 0, z), "open"))).length;
    let over = false, unloaded = 0;
    const unload = async (lane) => {
        for (let n = 0; !over; n++) {
            const x = 60000 + lane * 20000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 far${lane}_${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            for (let dx = -16; dx <= 16; dx += 4) {
                for (let dz = -16; dz <= 16 && t.dimension.isChunkLoaded(at(dx, dz)); dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                }
            }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove far${lane}_${n}`);
            unloaded++;
            await t.wait(1 + n % 7);
        }
    };
    const lanes = [unload(0), unload(1), unload(2)];
    try {
        for (let round = 0; round < 30; round++) {
            for (const on of [true, false]) {
                for (const [x, z] of all) {
                    if (on && round % 2) t.set(x, 0, z + 1, "minecraft:lever", { lever_direction: "up_north_south", open_bit: true });
                    else t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
                    t.set(x + 6, 0, z + 2, on ? "minecraft:redstone_block" : "minecraft:air");
                    t.set(x, 0, z + 7, "minecraft:lever", { lever_direction: "south", open_bit: on });
                }
                await t.wait(15 + round % 3);
                t.equal(opened(), round % 2 ? 0 : all.length, `round ${round}, ${on ? "on" : "off"}, after ${unloaded} times`);
            }
        }
    } finally {
        over = true;
        await Promise.all(lanes);
    }
    t.log("unloaded", String(unloaded));
}, { ticks: 2000 });

test("batteries find the best place on a floor", async (t) => {
    // The wire runs over a path of metal first
    t.fill(-5, -1, 0, 1, -1, 0, "minecraft:iron_block");
    t.fill(2, -1, -4, 9, -1, 3, "minecraft:iron_block");
    row(t, -5, 4);
    t.set(-6, 0, 0, BATTERY);
    await t.wait(4);
    fill(t, -6, 0, 0, 2 * STRIKE);
    await t.wait(25);
    const { floors } = await ask(t, -6, 0, 0);
    t.equal(floors.length, 1, "patches");
    t.equal(floors[0].size, 36, "a whole patch");
    t.ok(floors[0].corner.x >= 2, `it is not on the path: ${JSON.stringify(floors[0].corner)}`);
});

test("batteries power floors", async (t) => {
    t.fill(0, -1, 0, 5, -1, 5, "minecraft:iron_block");
    row(t, -2, 0, 2);
    t.set(-3, 0, 2, BATTERY);
    t.set(-3, 0, -2, BATTERY);
    for (let z = -1; z < 2; z++) t.set(-2, 0, z, WIRE);
    t.set(-2, 0, -2, WIRE);
    await t.wait(4);
    fill(t, -3, 0, 2, 1000);
    fill(t, -3, 0, -2, 1000);
    await t.wait(25);
    let first = await ask(t, -3, 0, 2);
    let second = await ask(t, -3, 0, -2);
    t.log("floor", first);
    t.equal(first.floors.length, 1, "one floor");
    t.equal(first.floors[0].size, 36, "all of it");
    t.ok((first.charge < 1000) !== (second.charge < 1000), `only one pays: ${first.charge} ${second.charge}`);
    t.ok(isLit(t, -1, 0, 2), "the wire glows");
    t.equal(state(t.block(-3, 0, 2), "charge"), 1, "one bar");
    const before = first.charge + second.charge;
    await t.wait(40);
    first = await ask(t, -3, 0, 2);
    second = await ask(t, -3, 0, -2);
    t.near(before - first.charge - second.charge, 42, 11, "one charge per tick");
    t.player(-10, 0, 2);
    await t.wait(5);
    const cow = t.spawn("minecraft:cow", 3, 0, 3);
    await t.wait(40);
    t.ok(t.health(cow) < 10, `the floor hurts: ${t.health(cow)}`);
    cow.remove();
    // Off and empty
    const player = t.player(-6, 0, 2);
    await t.wait(10);
    empty(player);
    for (const z of [2, -2]) {
        player.teleport(t.at(-4.5, 0, z + 0.5));
        t.ok(await touch(t, player, -3, 0, z, Direction.West), "use a battery");
        t.equal(state(t.block(-3, 0, z), "on"), false, "switched off");
    }
    await t.wait(25);
    t.equal((await ask(t, -3, 0, 2)).floors.length, 0, "no floor any more");
    t.ok(!isLit(t, -1, 0, 2), "the wire is dark");
    player.setItem(new ItemStack("minecraft:stick"), 0, true);
    await t.wait(2);
    await use(t, player, -3, 0, 2, Direction.West);
    t.equal(state(t.block(-3, 0, 2), "on"), true, "switched on with a stick in the hand");
    player.setItem(new ItemStack("minecraft:stone", 2), 0, true);
    await t.wait(2);
    await use(t, player, -3, 0, 2);
    t.equal(state(t.block(-3, 0, 2), "on"), false, "switched off with a block in the hand");
    t.equal(t.block(-3, 1, 2).typeId, "minecraft:air", "which isn't placed");
    await use(t, player, -3, 0, 2);
    player.isSneaking = true;
    await t.wait(2);
    await use(t, player, -3, 0, 2);
    player.isSneaking = false;
    // (A simulated player that sneaks can't place anything on a crafting table either)
    t.equal(state(t.block(-3, 0, 2), "on"), true, "whoever sneaks doesn't switch it");
    fill(t, -3, 0, 2, 15);
    await t.wait(40);
    t.equal((await ask(t, -3, 0, 2)).charge, 0, "empty");
    t.equal(state(t.block(-3, 0, 2), "charge"), 0, "no bars");
    t.equal((await ask(t, -3, 0, 2)).floors.length, 0, "no floor without charge");
});

test("batteries charge coils", async (t) => {
    t.set(0, 0, 0, BATTERY);
    row(t, 1, 3);
    for (const x of [1, 2, 3]) t.set(x, 0, 1, COIL);
    await t.wait(4);
    fill(t, 0, 0, 0, STRIKE + STRIKE / 2);
    await t.until(() => [1, 2, 3].filter((x) => state(t.block(x, 0, 1), "lit")).length === 2, 60, "two coils for one and a half strikes");
    await t.wait(45);
    t.equal([1, 2, 3].map((x) => state(t.block(x, 0, 1), "lit")).join(), "true,true,false", "the nearest ones, and no more");
    t.equal((await ask(t, 0, 0, 0)).charge, 0, "charge left");
    t.equal(state(t.block(0, 0, 0), "charge"), 0, "no bars");
});

test("a bare strike electrifies a floor", async (t) => {
    t.player(-10, 0, 0);
    t.fill(0, -1, 0, 3, -1, 3, "minecraft:gold_block");
    rod(t, -2, 0, 0);
    row(t, -1, 0);
    await t.wait(4);
    bolt(t, -2, 1, 0);
    await t.wait(10);
    const { floors } = await ask(t, 0, -1, 0);
    t.equal(floors.length, 1, "floors");
    t.equal(floors[0].size, 16, "blocks");
    t.near(floors[0].left, 590, 12, "half a minute");
    const cow = t.spawn("minecraft:cow", 1, 0, 1);
    await t.wait(30);
    t.ok(t.health(cow) < 10, "it hurts");
    cow.remove();
    await t.wait(575);
    t.equal((await ask(t, 0, -1, 0)).floors.length, 0, "it has cooled down");
}, { ticks: 800 });

test("floors find their place", async (t) => {
    const touch = async (x, z) => {
        t.set(x, 0, z, BATTERY);
        await t.wait(3);
        fill(t, x, 0, z, 2 * STRIKE);
        await t.wait(25);
        const { floors } = await ask(t, x, 0, z);
        return floors;
    };
    // 10 x 10 blocks with a battery in a corner
    t.fill(-30, -1, -30, -21, -1, -21, "minecraft:copper_block");
    let floors = (await touch(-30, -30)).filter(({ corner }) => corner.x < -15 && corner.z < -15);
    t.equal(floors.length, 1, "one patch of a large floor");
    t.equal(floors[0].size, 35, "36 blocks without the one under the battery");
    t.ok(floors[0].corner.x >= -30 && floors[0].corner.z >= -30, "on the floor");
    // Covered by blocks and carpets
    t.fill(-30, 0, -28, -21, 0, -28, "minecraft:stone");
    t.fill(-29, 0, -29, -21, 0, -29, "minecraft:white_carpet");
    await t.wait(50);
    floors = (await ask(t, -30, 0, -30)).floors.filter(({ corner }) => corner.x < -15 && corner.z < -15);
    t.log("covered", floors);
    t.equal(floors[0].size, 24, "what lies under carpets and stones can't be stepped on");
    // Old copper, and metal that isn't connected
    t.fill(20, -1, -30, 23, -1, -27, "minecraft:exposed_copper");
    t.equal((await touch(20, -30)).filter(({ corner }) => corner.x > 10 && corner.z < -15).length, 0, "old copper");
    t.fill(20, -1, 20, 21, -1, 21, "minecraft:netherite_block");
    t.fill(23, -1, 20, 24, -1, 21, "minecraft:netherite_block");
    floors = (await touch(20, 20)).filter(({ corner }) => corner.x > 10 && corner.z > 10);
    t.equal(floors[0]?.size, 3, "only what is connected");
    t.set(21, -1, 21, "minecraft:air");
    await t.wait(8);
    floors = (await ask(t, 20, 0, 20)).floors.filter(({ corner }) => corner.x > 10 && corner.z > 10);
    t.equal(floors[0]?.size, 2, "a block was mined");
});

test("a wire over a large floor makes one patch", async (t) => {
    t.fill(-15, -1, -3, 15, -1, 3, "minecraft:iron_block");
    rod(t, -17, 0, 0);
    row(t, -16, 15);
    await t.wait(5);
    bolt(t, -17, 1, 0);
    await t.wait(45);
    const { floors } = await ask(t, 0, -1, 0);
    t.log(floors);
    t.equal(floors.length, 1, "patches");
});

test("how floors hurt", async (t) => {
    t.fill(0, -1, 0, 5, -1, 5, "minecraft:netherite_block");
    t.set(-1, 0, 0, BATTERY);
    t.set(-1, -1, 0, "minecraft:netherite_block");
    const player = t.player(2, 0, 2);
    const other = t.player(3, 0, 3, { mode: "Creative" });
    await t.wait(10);
    fill(t, -1, 0, 0, 2 * STRIKE);
    await t.until(() => t.health(player) < 20, 30, "it hurts");
    t.near(t.health(player), 18.5, 0.01, "one and a half");
    await t.until(() => t.health(player) < 18, 12, "twice a second");
    const held = () => !player.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement);
    let stops = 0, ticksHeld = 0, was = false;
    player.addEffect("instant_health", 1, { amplifier: 3 });
    for (let i = 0; i < 100; i++) {
        const now = held();
        if (now && !was) stops++;
        if (now) ticksHeld++;
        was = now;
        if (i % 30 === 0) player.addEffect("instant_health", 1, { amplifier: 3 });
        await t.wait(1);
    }
    t.log("netherite", stops, "stops", ticksHeld, "ticks of 100");
    t.ok(stops >= 4 && stops <= 6, `netherite stops about once a second: ${stops} times in five`);
    t.near(ticksHeld, stops * 10, 8, "for half a second");
    t.equal(t.health(other), 20, "nobody in creative mode");
    player.teleport(t.at(-10, 0, 0));
    await t.wait(15);
    t.ok(!held(), "free again");
    t.equal(player.getEffects().filter((effect) => effect.typeId.includes("slow")).length, 0, "nobody is slowed");
});

test("how often metals stop somebody", async (t) => {
    const kinds = [["minecraft:iron_block", 30], ["minecraft:gold_block", 20], ["minecraft:netherite_block", 15]];
    const cows = [];
    // Without a player near, they would vanish
    t.player(0, 0, 15);
    await t.wait(5);
    for (const [i, [type]] of kinds.entries()) {
        const x = -20 + i * 15;
        t.fill(x, -1, 0, x + 5, -1, 5, type);
        t.fill(x - 1, 0, -1, x + 6, 1, 6, "minecraft:glass");
        t.fill(x, 0, 0, x + 5, 1, 5, "minecraft:air");
        // From below it touches the floor and isn't in the way
        t.set(x, -2, 0, BATTERY);
        cows[i] = [];
        for (let n = 0; n < 6; n++) cows[i].push(t.spawn("minecraft:cow", x + (n % 3) * 2, 0, n < 3 ? 2 : 4));
    }
    await t.wait(5);
    for (const i of [0, 1, 2]) fill(t, -20 + i * 15, -2, 0, 2 * STRIKE);
    const stops = [0, 0, 0], was = new Map();
    const hits = [0, 0, 0], gaps = [{}, {}, {}], last = new Map(), lastHit = new Map(), hitGaps = [{}, {}, {}];
    const kindOf = (cow) => cows.findIndex((herd) => herd.some(({ id }) => id === cow.id));
    let tick = 0;
    const hurts = world.afterEvents.entityHurt.subscribe(({ hurtEntity: cow, damageSource }) => {
        const i = kindOf(cow);
        if (i < 0 || damageSource.cause !== "lightning") return;
        hits[i]++;
        const gap = tick - (lastHit.get(cow.id) ?? 0);
        hitGaps[i][gap] = (hitGaps[i][gap] ?? 0) + 1;
        lastHit.set(cow.id, tick);
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hurts));
    for (; tick < 400; tick++) {
        cows.forEach((herd, i) => herd.forEach((cow) => {
            if (!cow.isValid) return;
            if (tick % 5 === 0) cow.getComponent("minecraft:health").resetToMaxValue();
            const now = cow.getEffect("slowness") !== undefined;
            if (now && !was.get(cow.id)) {
                stops[i]++;
                const gap = tick - (last.get(cow.id) ?? 0);
                gaps[i][gap] = (gaps[i][gap] ?? 0) + 1;
                last.set(cow.id, tick);
            }
            was.set(cow.id, now);
        }));
        await t.wait(1);
    }
    t.log("hits", hits, "gaps", hitGaps, "stops", gaps, cows.map((herd) => herd.filter((cow) => cow.isValid).length));
    t.log("stops of six cows in 20 seconds", stops, "average ticks between", stops.map((n) => 2400 / n));
    t.ok(stops[0] >= 45 && stops[0] <= 75, `iron about every two seconds: ${stops[0]}`);
    t.ok(stops[1] > stops[0] && stops[2] > stops[1], `gold more often, and netherite even more: ${stops}`);
});

const lore = (stack) => JSON.stringify(stack.getRawLore());
const left = (stack) => { const found = /"with":\["(\d+)","(\d+)"\]/.exec(lore(stack)); return found ? `${found[1]}/${found[2]}` : "none"; };
/** Charges the item in the hand of a player at a coil. */
async function chargeWeapon(t, player, x, y, z) {
    t.set(x, y, z, COIL, { [`${Q}lit`]: true });
    await t.wait(2);
    return use(t, player, x, y, z);
}

test("coils charge weapons", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const [type, strikes] of [["iron_sword", 125], ["golden_axe", 16], ["copper_sword", 95], ["netherite_axe", 1015], ["iron_spear", 125], ["copper_spear", 95], ["netherite_spear", 1015]]) {
        player.setItem(new ItemStack(`minecraft:${type}`), 0, true);
        await t.wait(2);
        const used = await chargeWeapon(t, player, 2, 0, 0);
        t.log(type, used, left(t.held(player)), lore(t.held(player)));
        t.equal(left(t.held(player)), `${strikes}/${strikes}`, `strikes of ${type}`);
        t.equal(state(t.block(2, 0, 0), "lit"), false, "the coil is empty");
    }
    // Full, then used coils stay as they are
    await chargeWeapon(t, player, 2, 0, 0);
    t.equal(state(t.block(2, 0, 0), "lit"), true, "a full weapon takes nothing");
    for (const type of ["diamond_sword", "stone_axe", "wooden_spear"]) {
        player.setItem(new ItemStack(`minecraft:${type}`), 0, true);
        await t.wait(2);
        await chargeWeapon(t, player, 2, 0, 0);
        t.equal(left(t.held(player)), "none", `${type} can't be charged`);
        t.equal(state(t.block(2, 0, 0), "lit"), true, "the coil keeps its charge");
    }
    const enchanted = new ItemStack("minecraft:iron_sword");
    enchanted.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("sharpness"), level: 1 });
    player.setItem(enchanted, 0, true);
    await t.wait(2);
    await chargeWeapon(t, player, 2, 0, 0);
    t.equal(left(t.held(player)), "none", "nor an enchanted weapon");
    // Half worn out
    const worn = new ItemStack("minecraft:iron_sword");
    const durability = worn.getComponent("minecraft:durability");
    durability.damage = 150;
    player.setItem(worn, 0, true);
    await t.wait(2);
    await chargeWeapon(t, player, 2, 0, 0);
    t.equal(left(t.held(player)), "50/50", "half of what is left");
    t.equal(t.held(player).typeId, "minecraft:iron_sword", "it still is the same sword");
    // Something else
    player.setItem(new ItemStack("minecraft:stone"), 0, true);
    await t.wait(2);
    await chargeWeapon(t, player, 2, 0, 0);
    t.equal(t.block(2, 1, 0).typeId, "minecraft:stone", "blocks can be placed on a coil");
    t.equal(state(t.block(2, 0, 0), "lit"), true, "which keeps its charge");
}, { ticks: 900 });

test("charged weapons stun", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_axe"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    t.equal(left(t.held(player)), "125/125", "charged");
    const camel = t.spawn("minecraft:camel", 2, 0, 0);
    camel.addEffect("resistance", 1000, { amplifier: 2 });
    await t.wait(5);
    t.ok(await hit(t, player, camel), "hit a camel");
    t.equal(left(t.held(player)), "124/125", "one strike is used");
    const effect = camel.getEffect("slowness");
    t.ok(effect && effect.amplifier >= 200, "it is stunned");
    await t.wait(12);
    await hit(t, player, camel);
    t.equal(left(t.held(player)), "124/125", "no strike for somebody who has just been stunned");
    await t.wait(20);
    t.ok(!camel.getEffect("slowness"), "after one and a half seconds it can move again");
    await hit(t, player, camel);
    t.equal(left(t.held(player)), "124/125", "nor for three seconds after that");
    await t.wait(55);
    await hit(t, player, camel);
    t.equal(left(t.held(player)), "123/125", "but then again");
    camel.remove();
    // Bosses
    const ravager = t.spawn("minecraft:ravager", 2, 0, 0);
    await t.wait(5);
    await hit(t, player, ravager);
    t.equal(left(t.held(player)), "123/125", "no strike for a boss");
    t.ok(!ravager.getEffect("slowness"), "which isn't stunned");
    ravager.remove();
    // Killed by the blow
    const chicken = t.spawn("minecraft:chicken", 2, 0, 0);
    await t.wait(5);
    await hit(t, player, chicken);
    t.equal(left(t.held(player)), "122/125", "a strike for who died of it");
    // The last one
    const old = new ItemStack("minecraft:golden_sword");
    const durability = old.getComponent("minecraft:durability");
    durability.damage = durability.maxDurability - 3;
    player.setItem(old, 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    t.equal(left(t.held(player)), "1/1", "the smallest charge");
    const cow = t.spawn("minecraft:cow", 2, 0, 0);
    await t.wait(5);
    await hit(t, player, cow);
    t.equal(left(t.held(player)), "none", "the last strike");
    t.equal(t.held(player)?.getRawLore().length, 0, "no line any more");
    t.ok(cow.getEffect("slowness"), "stunned by it");
    // Spears stun too
    player.setItem(new ItemStack("minecraft:iron_spear"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    cow.remove();
    const pig = t.spawn("minecraft:cow", 2, 0, 0);
    await t.wait(5);
    await hit(t, player, pig);
    t.equal(left(t.held(player)), "124/125", "a stab uses a strike");
    t.ok(pig.getEffect("slowness"), "and stuns");
}, { ticks: 900 });

/** Somebody who stays where they are, without the effect of a stun. */
function still(t, type, x, y, z) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, { amplifier: 100, showParticles: false });
    return mob;
}
const isStunned = (mob) => mob.getEffect("slowness").amplifier > 200;

/** Throws an item, and takes something else into the hand right after that. */
async function toss(t, player, item, pitch, then) {
    player.setItem(new ItemStack(item), 0, true);
    await t.wait(3);
    player.setRotation({ x: pitch, y: 0 });
    player.useItemInSlot(0);
    await t.wait(1);
    player.setItem(then, 0, true);
}

test("what was thrown is no blow", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    const sword = t.held(player);
    t.equal(left(sword), "125/125", "charged");
    const before = new Map(), hurts = [];
    const first = world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => void before.set(hurtEntity.id, system.currentTick));
    const second = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity, damagingProjectile } }) => {
        if (damagingEntity?.id === player.id) hurts.push({ id: hurtEntity.id, script: !damagingProjectile, later: system.currentTick - before.get(hurtEntity.id) });
    });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(first), () => world.afterEvents.entityHurt.unsubscribe(second));
    for (const ball of ["graze_ball", "wave_ball"]) {
        const husks = [-1, 0, 1].map((x) => still(t, "minecraft:husk", 2 * x, 0, 5));
        await t.wait(5);
        await toss(t, player, Q + ball, 20, sword);
        await t.until(() => hurts.some(({ script }) => script), 40, `a ${ball} hurts somebody`);
        await t.wait(8);
        t.equal(left(t.held(player)), "125/125", `a ${ball} uses no strike`);
        t.ok(!husks.some(isStunned), `a ${ball} stuns nobody`);
        for (const husk of husks) husk.remove();
        hurts.length = 0;
        await t.wait(20);
    }
    const husk = still(t, "minecraft:husk", 0, 0, 2);
    await t.wait(5);
    await hit(t, player, husk);
    t.equal(left(t.held(player)), "124/125", "but a blow does");
    t.ok(isStunned(husk), "and stuns");
    t.log("ticks from the event before the damage to the one after it", hurts.map(({ later }) => later));
});

/** Two players, and the first one stuns the other one. */
async function duel(t) {
    const player = t.player(0, 0, 0), victim = t.player(2, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    const strike = async () => {
        player.teleport({ x: victim.location.x - 2, y: victim.location.y, z: victim.location.z });
        await t.wait(1);
        t.ok(await hit(t, player, victim), "hit the other one");
    };
    const held = () => victim.isValid && !victim.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement);
    return { player, victim, strike, held };
}

test("stunned players", async (t) => {
    const { player, victim, strike, held } = await duel(t);
    await strike();
    t.ok(held(), "can't move");
    await t.wait(6);
    const from = victim.location;
    victim.move(0, 1);
    victim.applyKnockback({ x: 1, z: 1 }, 0.4);
    await t.wait(15);
    t.ok(held(), "still can't move");
    t.near(Math.hypot(victim.location.x - from.x, victim.location.z - from.z), 0, 0.3, "stays in the same place");
    victim.stopMoving();
    // Hands
    victim.setItem(new ItemStack("minecraft:snowball", 4), 0, true);
    victim.useItemInSlot(0);
    await t.wait(1);
    t.equal(t.entities("minecraft:snowball").length, 0, "throws nothing");
    const health = t.health(player);
    victim.attackEntity(player);
    await t.wait(1);
    t.equal(t.health(player), health, "hurts nobody");
    victim.setItem(new ItemStack("minecraft:stone", 4), 0, true);
    victim.useItemInSlotOnBlock(0, t.at(3, -1, 3), Direction.Up);
    await t.wait(1);
    t.equal(t.block(3, 0, 3).typeId, "minecraft:air", "places nothing");
    await t.until(() => !held(), 12, "free again");
    victim.stopUsingItem();
    victim.stopInteracting();
    const health2 = t.health(player);
    await t.wait(10);
    victim.attackEntity(player);
    await t.wait(1);
    t.ok(t.health(player) < health2, "can attack again");
    victim.move(0, 1);
    const start = victim.location;
    await t.wait(10);
    t.ok(Math.hypot(victim.location.x - start.x, victim.location.z - start.z) > 1, "can walk again");
});

test("what stunned players threw before", async (t) => {
    const { victim, strike, held } = await duel(t);
    const husks = [10, 12, 14, 16, 18, 20].map((z) => still(t, "minecraft:husk", 2, 0, z));
    await t.wait(5);
    await toss(t, victim, `${Q}graze_ball`, 0, new ItemStack("minecraft:stick"));
    await strike();
    t.ok(held(), "can't move");
    await t.until(() => husks.some((husk) => t.health(husk) < 20), 28, "the ground still shakes");
    t.ok(held(), "while the one who threw the ball is stunned");
});

test("stunned players who get somewhere else", async (t) => {
    // High up, because it only went wrong if the other place was lower
    t.fill(-4, 199, -4, 4, 199, 4, "minecraft:stone");
    const player = t.player(0, 200, 0), victim = t.player(2, 200, 0);
    await t.wait(10);
    for (const [where, place, dimension] of [["down a cliff", t.at(20.5, 0, 0.5)], ["down beside a wall", t.at(5.5, 0, 0.5)], ["in the nether", { ...t.at(0.5, 0, 0.5), y: 128 }, world.getDimension("nether")]]) {
        player.teleport(t.at(0.5, 200, 0.5));
        victim.teleport(t.at(2.5, 200, 0.5));
        player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
        await chargeWeapon(t, player, -2, 200, 0);
        t.ok(await hit(t, player, victim), "hit the other one");
        t.ok(!victim.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement), "stunned");
        await t.wait(6);
        victim.teleport(place, dimension && { dimension });
        for (let i = 0; i < 10; i++) {
            await t.wait(1);
            t.ok(Math.hypot(victim.location.x - place.x, victim.location.z - place.z) < 0.5 && victim.location.y < place.y + 2, `${where}: stays there, and isn't at ${JSON.stringify(t.relative(victim.location))}`);
        }
        t.equal(victim.dimension.id, (dimension ?? t.dimension).id, where);
        victim.teleport(t.at(2.5, 200, 0.5), { dimension: t.dimension });
        // It can only be stunned again after a while
        await t.wait(95);
    }
}, { ticks: 900 });

test("stunned players who die", async (t) => {
    const { victim, strike, held } = await duel(t);
    await strike();
    t.ok(held(), "can't move");
    victim.applyDamage(100, { cause: EntityDamageCause.override });
    await t.wait(5);
    t.log("dead", t.health(victim));
    victim.respawn();
    await t.wait(10);
    t.ok(!held(), "free after coming back");
    t.ok(t.health(victim) > 0, "alive");
});

test("after a restart", async (t) => {
    const { strike, held } = await duel(t);
    rod(t, 0, 0, 12);
    row(t, 1, 12, 12);
    t.set(13, 0, 12, COIL);
    await t.wait(4);
    await strike();
    t.ok(held(), "can't move");
    bolt(t, 0, 1, 12);
    await t.wait(5);
    t.ok(isLit(t, 2, 0, 12) && !state(t.block(13, 0, 12), "lit"), "lightning is on its way");
    system.sendScriptEvent(`${Q}lightning_restart`, "");
    await t.until(() => !held(), 22, "nobody stays held");
    await t.until(() => state(t.block(13, 0, 12), "lit"), 40, "the lightning arrives");
}, { alone: true });

test("blocked blows", async (t) => {
    const { player, victim, held } = await duel(t);
    victim.getComponent("minecraft:equippable").setEquipment("Offhand", new ItemStack("minecraft:shield"));
    victim.teleport(t.at(2.5, 0, 0.5));
    player.teleport(t.at(0.5, 0, 0.5));
    await t.wait(2);
    victim.lookAtEntity(player);
    victim.isSneaking = true;
    await t.wait(12);
    const health = t.health(victim), before = left(t.held(player));
    await hit(t, player, victim);
    t.log("blocked", health, t.health(victim), before, left(t.held(player)), held());
    if (t.health(victim) < health) return;
    t.equal(left(t.held(player)), before, "a blocked blow uses no strike");
    t.ok(!held(), "and doesn't stun");
});

test("stunned players who leave", async (t) => {
    const { player, victim, strike, held } = await duel(t);
    await strike();
    t.ok(held(), "can't move");
    victim.disconnect();
    await t.wait(20);
    t.ok(!victim.isValid, "gone");
    const next = t.player(4, 0, 0);
    await t.wait(20);
    t.ok(next.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement), "the next one can move");
    t.ok(player.isValid, "nothing else happened");
});

test("stunned mobs stay", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    for (const type of ["zombie", "slime", "bee", "enderman", "horse", "ghast", "phantom", "rabbit", "skeleton", "blaze"]) {
        const high = ["ghast", "phantom", "bee", "blaze"].includes(type) ? 1 : 0;
        const mob = t.spawn(`minecraft:${type}`, 2, high, 0, type === "slime" ? { spawnEvent: "spawn_large" } : undefined);
        // Otherwise the blow would kill the small ones
        mob.addEffect("resistance", 1000, { amplifier: 3, showParticles: false });
        await t.wait(4);
        mob.teleport(t.at(2.5, high, 0.5));
        player.getComponent("minecraft:health").resetToMaxValue();
        await t.wait(1);
        await hit(t, player, mob);
        t.ok(mob.isValid && mob.getEffect("slowness"), `${type} is stunned`);
        const from = mob.location, health = t.health(player);
        let most = 0, rose = 0;
        for (let i = 0; i < 24; i++) {
            await t.wait(1);
            if (!mob.isValid) break;
            most = Math.max(most, Math.hypot(mob.location.x - from.x, mob.location.z - from.z));
            rose = Math.max(rose, mob.location.y - from.y);
        }
        t.log(type, "moved", most, "rose", rose, "fell", mob.isValid && from.y - mob.location.y);
        t.ok(most < (type === "enderman" ? 40 : 0.35), `${type} stays: ${most}`);
        t.ok(rose < 0.5, `${type} doesn't rise: ${rose}`);
        t.equal(t.health(player), health, `${type} hurts nobody`);
        if (type === "enderman") t.ok(Math.hypot(mob.location.x - from.x, mob.location.z - from.z) < 1, "brought back");
        mob.remove();
        for (const arrow of t.entities("minecraft:arrow")) arrow.remove();
        await t.wait(3);
    }
    // It falls, but isn't pushed away
    t.set(2, 4, 0, "minecraft:stone");
    const husk = t.spawn("minecraft:husk", 2, 5, 0);
    player.teleport(t.at(0.5, 5, 0.5));
    t.set(0, 4, 0, "minecraft:stone");
    await t.wait(4);
    await hit(t, player, husk);
    t.ok(husk.getEffect("slowness"), "stunned on a pillar");
    t.near(t.relative(husk.location).x, 2.5, 0.5, "not pushed down");
    t.set(2, 4, 0, "minecraft:air");
    await t.wait(20);
    t.near(t.relative(husk.location).y, 0, 0.2, "falls");
}, { ticks: 900 });

test("stunned creepers calm down", async (t) => {
    const player = t.player(0, 0, 0), other = t.player(20, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    const booms = [];
    const listener = world.beforeEvents.explosion.subscribe((event) => {
        if (!event.source || Math.abs(event.source.location.x - t.origin.x) > 60) return;
        booms.push(event.source.id);
        event.cancel = true;
    });
    t.cleanup.push(() => world.beforeEvents.explosion.unsubscribe(listener));
    const creeper = t.spawn("minecraft:creeper", 2, 0, 0), control = t.spawn("minecraft:creeper", 22, 0, 0);
    await t.wait(12);
    await hit(t, player, creeper);
    t.ok(creeper.getEffect("slowness"), "stunned");
    await t.wait(27);
    t.ok(!booms.includes(creeper.id), "a stunned one doesn't explode");
    t.ok(booms.includes(control.id), "the other one does");
    t.ok(other.isValid, "");
});

test("lightning balls", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const bolts = [];
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (entity.isValid && entity.typeId === "minecraft:lightning_bolt" && Math.abs(entity.location.x - t.origin.x) < 60) bolts.push(t.relative(entity.location));
    });
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(listener));
    const throwAt = async (at) => {
        player.setItem(new ItemStack(BALL, 4), 0, true);
        await t.wait(2);
        player.lookAtLocation(at);
        await t.wait(3);
        t.ok(player.useItemInSlot(0), "throw");
        await t.wait(1);
        t.equal(t.held(player).amount, 3, "one ball is used up");
        t.equal(t.entities(BALL).length, 1, "it flies");
        await t.until(() => !t.entities(BALL).length, 60, "it lands");
        await t.wait(6);
        t.log("bolt", bolts.slice(-1));
        return bolts.splice(0);
    };
    t.fill(5, 0, -1, 5, 3, 1, COIL);
    let struck = await throwAt(t.at(5, 2.5, 0.5));
    t.equal(struck.length, 1, "one bolt");
    const lit = [];
    for (let y = 0; y < 4; y++) for (let z = -1; z < 2; z++) if (state(t.block(5, y, z), "lit")) lit.push([y, z]);
    t.equal(lit.length, 1, "one coil is charged");
    t.fill(5, 0, -1, 5, 3, 1, "minecraft:air");
    // A rod near the place where it lands
    rod(t, 6, 0, 1);
    struck = await throwAt(t.at(6.5, 0, 0.5));
    t.near(struck[0].x, 6.5, 0.01, "at the rod");
    t.near(struck[0].z, 1.5, 0.01, "at the rod");
    t.near(struck[0].y, 1, 0.01, "on top of the rod");
    t.set(6, 0, 1, "minecraft:air");
    // A wire on the ground, with a coil behind it
    t.fill(5, 0, -2, 9, 0, 2, WIRE);
    t.set(10, 0, 0, COIL);
    await t.wait(3);
    await throwAt(t.at(7.5, 0, 0.5));
    await t.until(() => state(t.block(10, 0, 0), "lit"), 15, "a wire takes it along");
    t.fill(5, 0, -2, 10, 0, 2, "minecraft:air");
    // Somebody
    await t.wait(5);
    const golem = t.spawn("minecraft:iron_golem", 5, 0, 0);
    await t.wait(3);
    struck = await throwAt({ ...golem.location, y: golem.location.y + 1.3 });
    t.near(Math.hypot(struck[0].x - t.relative(golem.location).x, struck[0].z - t.relative(golem.location).z), 0, 1, "at the one who was hit");
    t.ok(t.health(golem) < 100, "which hurts");
}, { ticks: 900 });

test("something like a hammer takes strikes", async (t) => {
    // (The add-on counts strikes at a lodestone while it is tested, up to two)
    const HAMMER = "minecraft:lodestone", strikes = async (x, z) => (await ask(t, x, 0, z)).strikes;
    rod(t, 0, 0, 0);
    row(t, 1, 3);
    t.set(4, 0, 0, HAMMER);
    await t.wait(4);
    t.equal(state(t.block(3, 0, 0), "east"), "far", "a wire reaches into its block");
    bolt(t, 0, 1, 0);
    await t.wait(12);
    t.equal(await strikes(4, 0), 1, "through wires");
    bolt(t, 4, 1, 0);
    await t.wait(4);
    t.equal(await strikes(4, 0), 2, "right from the sky");
    // Coils
    t.set(0, 0, 6, COIL, { [`${Q}lit`]: true });
    row(t, 1, 3, 6);
    t.set(4, 0, 6, HAMMER);
    await t.wait(5);
    t.equal(state(t.block(0, 0, 6), "lit"), true, "not right away");
    await t.until(() => !state(t.block(0, 0, 6), "lit"), 30, "a coil gives its charge to it");
    t.ok(isLit(t, 2, 0, 6), "the wires glow");
    t.equal(await strikes(4, 6), 1, "from a coil");
    await t.wait(18);
    t.ok(!isLit(t, 2, 0, 6), "and go out again");
    t.set(5, 0, 6, COIL, { [`${Q}lit`]: true });
    await t.until(() => !state(t.block(5, 0, 6), "lit"), 40, "a coil right beside it");
    t.equal(await strikes(4, 6), 2, "full");
    t.set(0, 0, 6, COIL, { [`${Q}lit`]: true });
    await t.wait(45);
    t.equal(state(t.block(0, 0, 6), "lit"), true, "a coil keeps what nobody wants");
});

test("how the blocks break and move", async (t) => {
    const types = [COIL, BATTERY, RESISTOR], stays = [true, true, false];
    for (const [i, type] of types.entries()) {
        const z = 3 * i;
        t.set(1, 0, z, type);
        t.set(0, 0, z, "minecraft:piston", { facing_direction: 4 });
    }
    await t.wait(2);
    for (const i of types.keys()) t.set(0, 1, 3 * i, "minecraft:redstone_block");
    await t.wait(10);
    for (const [i, type] of types.entries()) t.equal(t.block(stays[i] ? 1 : 2, 0, 3 * i).typeId, type, stays[i] ? "a piston can't push it" : "a piston pushes it");
    const player = t.player(0, 0, -5);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_pickaxe"), 0, true);
    for (const [i, type] of types.entries()) {
        const x = -2 + 2 * i;
        t.set(x, 0, -3, type);
        await t.wait(3);
        player.lookAtBlock(t.at(x, 0, -3));
        player.breakBlock(t.at(x, 0, -3), Direction.North);
        const ticks = await t.until(() => t.block(x, 0, -3).isAir, 100, `${type} breaks`);
        t.log("broke", type, "in", ticks);
        t.ok(ticks <= 24, `a pickaxe is fast: ${ticks}`);
        player.stopBreakingBlock();
        await t.wait(8);
        t.equal(t.dropped(type) + (player.getComponent("minecraft:inventory").container.contains(new ItemStack(type)) ? 1 : 0), 1, `${type} drops`);
    }
});

test("odd places", async (t) => {
    // Metal at the very top of the world
    const top = t.dimension.heightRange.max - 1 - t.origin.y;
    t.fill(0, top, 0, 2, top, 2, "minecraft:iron_block");
    t.set(3, top, 0, BATTERY);
    await t.wait(3);
    fill(t, 3, top, 0, STRIKE);
    await t.wait(25);
    const { floors } = await ask(t, 3, top, 0);
    t.equal(floors.map(({ size }) => size).join(), "9", "a floor at the top of the world");
    t.fill(0, top, 0, 3, top, 2, "minecraft:air");
    // Strikes are only for the living
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await chargeWeapon(t, player, -2, 0, 0);
    for (const type of ["armor_stand", "boat", "minecart"]) {
        if (type === "minecart") t.set(2, 0, 0, "minecraft:rail");
        const thing = t.spawn(`minecraft:${type}`, 2, 0, 0);
        await t.wait(4);
        await hit(t, player, thing);
        t.equal(left(t.held(player)), "125/125", `nothing for a ${type}`);
        if (thing.isValid) thing.remove();
        await t.wait(2);
    }
});
