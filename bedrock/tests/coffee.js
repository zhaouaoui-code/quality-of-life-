import { Direction, EnchantmentType, GameMode, ItemStack, system, world } from "@minecraft/server";
import { METAL, METAL_PAN, PAN, ask, carriedMetal as carriedBy, click, touch as touchBlock } from "./coffeetools.js";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const BERRIES = `${Q}coffee_berries`, LIGHT = `${Q}light_roast_beans`, MID = `${Q}mid_roast_beans`, DARK = `${Q}dark_roast_beans`;
const SUN = 12000, DAY = 24000;

const container = (player) => player.getComponent("minecraft:inventory").container;
const need = (player, name) => player.getComponent(`minecraft:player.${name}`).currentValue;
const needs = (player) => ["hunger", "saturation", "exhaustion"].map((name) => +need(player, name).toFixed(3)).join(" ");

/** Uses what a player holds on a block. */
const use = (t, player, x, y, z, face) => click(t, player, t.at(x, y, z), face);
/** Uses a block with an empty hand. */
const touch = (t, player, x, y, z, face) => touchBlock(t, player, t.at(x, y, z), face);
const empty = (player) => container(player).setItem(player.selectedSlotIndex, undefined);

const inPan = (t, x, y, z) => ask(t, { dimension: t.dimension.id, ...t.at(x, y, z) });
const rushOf = (t, player) => ask(t, { player: player.name });
const startRush = (player, seconds) => system.sendScriptEvent(`${Q}coffee_start`, JSON.stringify({ player: player.name, seconds }));

/** The states of a pan with so many dark, mid, light beans and berries. */
function filled(dark, mid, light, berries) {
    let number = 0;
    for (let d = 0; d <= 9; d++) for (let m = 0; m <= 9 - d; m++) for (let l = 0; l <= 9 - d - m; l++) for (let b = 0; b <= 9 - d - m - l; b++) {
        if (d === dark && m === mid && l === light && b === berries) return { [`${Q}filling_a`]: Math.floor(number / 81), [`${Q}filling_b`]: Math.floor(number / 9) % 9, [`${Q}filling_c`]: number % 9 };
        number++;
    }
}
/** How much there is of each in a pan that shows this. */
function shown(t, x, y, z) {
    const states = JSON.stringify(Object.entries(t.block(x, y, z).permutation.getAllStates()).filter(([name]) => name.startsWith(`${Q}filling`)).sort());
    for (let d = 0; d <= 9; d++) for (let m = 0; m <= 9 - d; m++) for (let l = 0; l <= 9 - d - m; l++) for (let b = 0; b <= 9 - d - m - l; b++) if (JSON.stringify(Object.entries(filled(d, m, l, b)).sort()) === states) return [d, m, l, b].join("/");
    return states;
}
const lying = (t, distance = 30) => [DARK, MID, LIGHT, BERRIES].map((type) => t.dropped(type, distance)).join("/");
const has = (t, player) => [DARK, MID, LIGHT, BERRIES].map((type) => t.carried(player, type)).join("/");

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things, z = 0) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, z);
    things.forEach((thing, i) => t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${thing} 1`));
    await t.wait(2);
    t.set(x, 1, z, "minecraft:redstone_block");
    let found = [];
    for (let i = 0; i < 60 && found.length === 0; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    }
    return found.map((e) => e.getComponent("minecraft:item").itemStack).map((stack) => `${stack.typeId} ${stack.amount}`).join();
}

test("berries and beans in a composter", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:composter");
    await t.wait(10);
    for (const item of [BERRIES, LIGHT, MID, DARK]) {
        t.set(0, 0, 2, "minecraft:composter");
        t.hold(player, item, 64);
        for (let i = 0; i < 12 && t.block(0, 0, 2).permutation.getState("composter_fill_level") === 0; i++) await use(t, player, 0, 0, 2);
        t.ok(t.block(0, 0, 2).permutation.getState("composter_fill_level") > 0, `${item} can't be composted`);
    }
}, { ticks: 1500 });

// ---- the pan

test("crafting a pan", async (t) => {
    const S = "minecraft:stick";
    t.equal(await craft(t, 0, [S, S, S, S, "minecraft:string", S, S, S, S]), `${PAN} 1`, "sticks around a string");
    // coffee comes out of a French press
    t.equal(await craft(t, 4, ["minecraft:potion", LIGHT, LIGHT]), "", "water and beans");
});

test("the pan in the recipe book", async (t) => {
    for (const item of ["minecraft:stick", "minecraft:string", BERRIES]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        t.equal(t.dimension.runCommand(`recipe take "${p.name}" ${PAN}`).successCount, Number(item !== "minecraft:stick"), `whether ${item} unlocks it`);
        p.disconnect();
        await t.wait(4);
    }
});

test("putting a pan down and breaking it", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.hold(player, PAN, 5);
    await use(t, player, 0, -1, 2);
    t.equal(t.block(0, 0, 2).typeId, PAN, "on grass");
    t.set(2, -1, 2, "minecraft:sand");
    await use(t, player, 2, -1, 2);
    t.equal(t.block(2, 0, 2).typeId, PAN, "on sand");
    t.set(-2, 0, 2, "minecraft:gravel");
    await use(t, player, -2, 0, 2, Direction.North);
    t.equal(t.block(-2, 0, 1).typeId, PAN, "at the side of gravel");
    t.set(3, -1, 0, "minecraft:suspicious_sand");
    await use(t, player, 3, -1, 0);
    t.equal(t.block(3, 0, 0).typeId, PAN, "on suspicious sand");
    t.equal(t.held(player).amount, 1, "pans left");
    // not in himself
    t.set(0, -1, 0, "minecraft:sand");
    await use(t, player, 0, -1, 0);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:air", "where somebody stands");
    t.equal(t.held(player).amount, 1, "pans left");
    // it needs no ground
    t.set(0, -1, 2, "minecraft:air");
    await t.wait(5);
    t.equal(t.block(0, 0, 2).typeId, PAN, "without ground");
    player.teleport(t.at(0.5, 0, 4.5));
    await t.wait(5);
    t.set(0, 0, 2, PAN, filled(1, 2, 3, 3));
    await t.wait(2);
    t.equal(shown(t, 0, 0, 2), "1/2/3/3", "the filling");
    empty(player);
    player.lookAtBlock(t.at(0, 0, 2));
    await t.wait(2);
    const start = system.currentTick;
    player.breakBlock(t.at(0, 0, 2), Direction.Up);
    await t.until(() => t.block(0, 0, 2).typeId !== PAN, 60, "it breaks");
    t.log("breaking took", system.currentTick - start);
    await t.wait(3);
    t.equal(`${lying(t)} ${t.dropped(PAN)}`, "1/2/3/3 1", "what it drops");
}, { ticks: 900 });

test("however a pan goes, its beans stay", async (t) => {
    const ways = {
        explosion: (x) => t.dimension.createExplosion(t.at(x + 0.5, 0.5, 0.5), 2, { breaksBlocks: true }),
        "setblock air": (x) => t.dimension.runCommand(`setblock ${Object.values(t.at(x, 0, 0)).join(" ")} air`),
        "setblock destroy": (x) => t.dimension.runCommand(`setblock ${Object.values(t.at(x, 0, 0)).join(" ")} air destroy`),
    };
    for (const [i, [name, way]] of Object.entries(ways).entries()) {
        const x = i * 14 - 24;
        t.set(x, 0, 0, PAN, filled(0, 1, 2, 3));
        await t.wait(3);
        way(x);
        await t.wait(5);
        const near = t.entities("minecraft:item").filter((item) => Math.abs(item.location.x - t.at(x, 0, 0).x) < 6).map((item) => item.getComponent("minecraft:item").itemStack);
        t.log(name, t.block(x, 0, 0).typeId, near.map((stack) => `${stack.typeId} ${stack.amount}`));
        t.equal([DARK, MID, LIGHT, BERRIES].map((type) => near.filter((stack) => stack.typeId === type).reduce((sum, { amount }) => sum + amount, 0)).join("/"), "0/1/2/3", name);
    }
    // a piston can't push it, and a copy has the same beans
    t.set(-2, 0, 10, PAN, filled(0, 1, 0, 0));
    t.set(-3, 0, 10, "minecraft:piston", { facing_direction: 4 });
    t.set(-4, 0, 10, "minecraft:redstone_block");
    await t.wait(20);
    t.equal(shown(t, -2, 0, 10), "0/1/0/0", "in front of a piston");
});

test("putting berries in and taking beans out", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, PAN);
    await t.wait(10);
    t.hold(player, BERRIES, 12);
    await use(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${t.carried(player, BERRIES)}`, "0/0/0/1 11", "one berry");
    for (let i = 0; i < 9; i++) await use(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${t.carried(player, BERRIES)}`, "0/0/0/9 3", "a full pan takes no more");
    t.equal(JSON.stringify((await inPan(t, 0, 0, 2)).says), JSON.stringify({ translate: "block.quality_of_life.pan.days", with: ["3"] }), "what it says");
    empty(player);
    await touch(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${has(t, player)}`, "0/0/0/9 0/0/0/0", "berries stay in it");
    player.isSneaking = true;
    await touch(t, player, 0, 0, 2);
    player.isSneaking = false;
    t.equal(`${shown(t, 0, 0, 2)} ${has(t, player)}`, "0/0/0/0 0/0/0/9", "sneaking takes everything out");
    t.ok(!t.held(player), "they are not in the hand");
    // the strongest come first
    t.set(0, 0, 2, PAN, filled(2, 3, 1, 1));
    for (const [left, got] of [["0/3/1/1", "2/0/0/9"], ["0/0/1/1", "2/3/0/9"], ["0/0/0/1", "2/3/1/9"], ["0/0/0/1", "2/3/1/9"]]) {
        await touch(t, player, 0, 0, 2);
        t.equal(`${shown(t, 0, 0, 2)} ${has(t, player)}`, `${left} ${got}`, "what is left, and what came out");
    }
    // light and mid beans dry on, dark ones don't
    t.set(0, 0, 2, PAN);
    for (const [bean, filling] of [[LIGHT, "0/0/1/0"], [MID, "0/1/1/0"], [BERRIES, "0/1/1/1"]]) {
        t.hold(player, bean, 3);
        await use(t, player, 0, 0, 2);
        t.equal(`${shown(t, 0, 0, 2)} ${t.held(player).amount}`, `${filling} 2`, `after ${bean}`);
    }
    t.equal((await inPan(t, 0, 0, 2)).beans.map((sun) => Math.floor(sun / SUN)).join(), "6,3,0", "days of sun");
    t.hold(player, DARK, 3);
    await use(t, player, 0, 0, 2);
    t.equal(shown(t, 0, 0, 2), "0/0/1/1", "a dark bean takes the strongest out");
    // another item takes out too
    t.hold(player, "minecraft:iron_sword");
    await use(t, player, 0, 0, 2);
    t.equal(shown(t, 0, 0, 2), "0/0/0/1", "a sword");
    t.set(0, 0, 2, PAN, filled(1, 0, 0, 0));
    t.hold(player, "minecraft:stone", 3);
    player.isSneaking = true;
    await use(t, player, 0, 0, 2);
    player.isSneaking = false;
    // Simulated players that sneak can't place anything on a chest either
    t.equal(shown(t, 0, 0, 2), "1/0/0/0", "somebody who sneaks wants to place the block");
    await use(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${t.block(0, 1, 2).typeId} ${t.carried(player, DARK)}`, "0/0/0/0 minecraft:air 3", "a block");
}, { ticks: 1500 });

test("a pan keeps creative and adventure mode apart", async (t) => {
    const creative = t.player(0, 0, 0, { mode: GameMode.Creative }), adventurer = t.player(6, 0, 0, { mode: GameMode.Adventure });
    for (const x of [0, 6]) t.set(x, 0, 2, PAN);
    await t.wait(10);
    for (const player of [creative, adventurer]) t.hold(player, BERRIES, 3);
    await use(t, creative, 0, 0, 2);
    await use(t, adventurer, 6, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${t.held(creative).amount}`, "0/0/0/1 3", "creative");
    t.equal(`${shown(t, 6, 0, 2)} ${t.held(adventurer).amount}`, "0/0/0/1 2", "adventure");
    t.hold(adventurer, PAN, 3);
    await use(t, adventurer, 6, -1, 1);
    t.equal(t.block(6, 0, 1).typeId, "minecraft:air", "a pan in adventure mode");
    t.set(6, -1, 1, "minecraft:sand");
    await use(t, adventurer, 6, -1, 1);
    t.equal(t.block(6, 0, 1).typeId, "minecraft:air", "a pan on sand in adventure mode");
});

test("beans dry in the sun", async (t) => {
    const overworld = world.getDimension("overworld");
    world.setAbsoluteTime(DAY * 10);
    const spots = { open: 0, glass: 4, roof: 8, leaves: 12 };
    t.fill(3, 3, -1, 5, 3, 1, "minecraft:glass");
    t.fill(7, 3, -1, 9, 3, 1, "minecraft:stone");
    t.fill(11, 3, -1, 13, 3, 1, "minecraft:oak_leaves", { persistent_bit: true });
    for (const x of Object.values(spots)) t.set(x, 0, 0, PAN, filled(0, 0, 0, 2));
    await t.wait(45);
    const suns = async () => Object.fromEntries(await Promise.all(Object.entries(spots).map(async ([name, x]) => [name, (await inPan(t, x, 0, 0)).beans.join()])));
    const first = await suns();
    t.log("the clock stands still in the morning", first);
    const real = Number(first.open.split(",")[0]);
    t.ok(real >= 20 && real <= 50, `${real} ticks of sun in 45 ticks`);
    t.equal(first.roof, "0,0", "below a roof");
    t.equal(first.leaves, "0,0", "below leaves");
    t.near(Number(first.glass.split(",")[0]), real, 25, "below glass");
    t.equal((await inPan(t, 8, 0, 0)).says.translate, "block.quality_of_life.pan.no_sky", "what it says below a roof");
    // half a day on, and into the night
    const open = async () => (await inPan(t, 0, 0, 0)).beans[0];
    const step = async (name, change, wanted) => {
        const before = await open();
        change();
        await t.wait(25);
        const got = await open() - before;
        t.log(name, got, world.getAbsoluteTime());
        t.near(got, wanted, 50, name);
    };
    await step("into the evening", () => overworld.runCommand("time add 12000"), SUN);
    await step("the night", () => overworld.runCommand("time add 11000"), 0);
    await step("the clock stands still at night", () => {}, 0);
    await step("to the next noon", () => overworld.runCommand("time add 7000"), 6000);
    t.equal((await inPan(t, 0, 0, 0)).says.with.join(), "2", "days that are left");
    await step("a day", () => overworld.runCommand("time add 24000"), SUN);
    t.equal((await inPan(t, 0, 0, 0)).says.translate, "block.quality_of_life.pan.soon", "what it says at last");
    await step("back in time", () => world.setAbsoluteTime(DAY * 2), 0);
    t.equal(shown(t, 0, 0, 0), "0/0/0/2", "still berries");
    await step("another half", () => overworld.runCommand("time add 6000"), 6000);
    t.equal(shown(t, 0, 0, 0), "0/0/2/0", "a light roast");
    // each bean on its own
    const player = t.player(0, 0, -2);
    await t.wait(10);
    t.hold(player, BERRIES, 1);
    await use(t, player, 0, 0, 0);
    await step("three days", () => overworld.runCommand("time add 72000"), 3 * SUN);
    t.equal(shown(t, 0, 0, 0), "0/2/1/0", "after three more days");
    await step("three days again", () => overworld.runCommand("time add 72000"), 9 * SUN - (await open()));
    t.equal(shown(t, 0, 0, 0), "2/1/0/0", "a dark roast");
    overworld.runCommand("time add 240000");
    await t.wait(25);
    t.equal(shown(t, 0, 0, 0), "3/0/0/0", "dark for ever");
    t.equal(shown(t, 8, 0, 0), "0/0/0/2", "below the roof");
    world.setAbsoluteTime(6000);
}, { alone: true, ticks: 1200 });

test("where the sun reaches a pan", async (t) => {
    const above = { air: true, glass: true, glass_pane: true, oak_fence: true, oak_leaves: false, stone: false, water: false, tinted_glass: false };
    const spots = Object.entries(above).map(([type, isOpen], i) => ({ type, isOpen, x: i * 4 - 13 }));
    for (const { type, x } of spots) {
        t.fill(x - 1, 3, -1, x + 1, 3, 1, `minecraft:${type}`);
        t.set(x, 0, 0, PAN, filled(0, 0, 0, 1));
    }
    const look = async (when) => {
        for (const { type, isOpen, x } of spots) {
            const { says } = await inPan(t, x, 0, 0);
            t.equal(says.translate, `block.quality_of_life.pan.${isOpen ? "days" : "no_sky"}`, `below ${type} ${when}`);
        }
    };
    await t.wait(20);
    for (const time of [0, 6000, 12000, 13000, 18000, 23500]) {
        world.setTimeOfDay(time);
        await t.wait(5);
        await look(`at ${time}`);
    }
    world.setTimeOfDay(6000);
    for (const weather of ["rain", "thunder", "clear"]) {
        world.getDimension("overworld").runCommand(`weather ${weather}`);
        await t.wait(150);
        await look(`in ${weather}`);
    }
}, { alone: true, ticks: 900 });

test("rain", async (t) => {
    const overworld = world.getDimension("overworld");
    t.set(0, 0, 0, PAN, filled(0, 0, 0, 1));
    t.set(4, 0, 0, PAN, filled(0, 0, 0, 1));
    t.set(4, 5, 0, "minecraft:glass");
    world.setAbsoluteTime(DAY);
    await t.wait(25);
    overworld.runCommand("weather rain");
    await t.wait(45);
    const before = await Promise.all([0, 4].map(async (x) => (await inPan(t, x, 0, 0)).beans[0]));
    overworld.runCommand("time add 6000");
    await t.wait(45);
    const after = await Promise.all([0, 4].map(async (x) => (await inPan(t, x, 0, 0)).beans[0]));
    overworld.runCommand("weather clear");
    await t.wait(45);
    overworld.runCommand("time add 1000");
    await t.wait(25);
    const dry = await Promise.all([0, 4].map(async (x) => (await inPan(t, x, 0, 0)).beans[0]));
    t.log("biome", t.dimension.getBiome(t.at(0, 0, 0)).id, before, after, dry);
    t.equal(after[0], before[0], "in the rain");
    t.ok(after[1] - before[1] >= 6000, "below glass in the rain");
    t.near(dry[0] - after[0], 1000, 60, "after the rain");
    world.setAbsoluteTime(6000);
}, { alone: true });

test("rain that was there before the add-on", async (t) => {
    const overworld = world.getDimension("overworld"), beans = async () => (await inPan(t, 0, 0, 0)).beans[0];
    t.set(0, 0, 0, PAN, filled(0, 0, 0, 1));
    world.setAbsoluteTime(DAY);
    const found = {};
    for (const weather of ["thunder", "clear", "rain"]) {
        overworld.runCommand(`weather ${weather}`);
        // The sky gets darker and lighter bit by bit
        await t.wait(100);
        system.sendScriptEvent("quality_of_life:forget_weather", "");
        await t.wait(25);
        const before = await beans();
        // In the morning, at noon and right before the evening
        found[weather] = [];
        for (const time of [0, 5000, 11000]) {
            world.setTimeOfDay(time);
            await t.wait(45);
            found[weather].push((await beans()) - before);
        }
        world.setAbsoluteTime(world.getAbsoluteTime() + DAY - world.getTimeOfDay());
        await t.wait(25);
    }
    overworld.runCommand("weather clear");
    t.log("dried", found);
    for (const weather of ["thunder", "rain"]) t.equal(found[weather].join(), "0,0,0", `what dries in ${weather}`);
    [0, 5000, 11000].forEach((sun, i) => t.near(found.clear[i], sun, 200, "what dries when the sky is clear"));
}, { alone: true, ticks: 1500 });

test("no sun in the Nether", async (t) => {
    t.set(0, 0, 0, PAN, filled(0, 0, 0, 1));
    await t.wait(45);
    const { beans, says } = await inPan(t, 0, 0, 0);
    t.equal(`${beans} ${says.translate}`, "0 block.quality_of_life.pan.no_sun", "berries in the Nether");
}, { dimension: "nether" });

test("how far a pan reaches", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const [x, z] of [[0, 2], [0, 3], [0, 4], [0, 5], [0, 6], [2, 2], [3, 3], [4, 4]]) {
        player.lookAtBlock(t.at(x, -1, z));
        await t.wait(3);
        const eye = player.getHeadLocation();
        t.log(x, z, [4, 5, 5.5, 6, 7, 8, 9, 12].map((maxDistance) => {
            const hit = player.getBlockFromViewDirection({ maxDistance });
            return hit ? `${maxDistance}: ${Math.hypot(hit.block.x + hit.faceLocation.x - eye.x, hit.block.y + hit.faceLocation.y - eye.y, hit.block.z + hit.faceLocation.z - eye.z).toFixed(1)}` : `${maxDistance}: no`;
        }));
    }
});

// ---- metal in the pan

const GOLD = "minecraft:gold_nugget", IRON = "minecraft:iron_nugget";
/** Lets somebody find something, as if it had been in a block. */
async function find(t, player, found) {
    system.sendScriptEvent(`${Q}coffee_find`, JSON.stringify({ player: player.name, found }));
    await t.wait(2);
}
/** Gives somebody a pan with this in it. */
async function holdFilled(t, player, found) {
    t.hold(player, PAN);
    await find(t, player, found);
}
const carriedMetal = async (t, player) => (await carriedBy(t, player)).join("/");
const chestAt = (t, x, y, z) => t.block(x, y, z).getComponent("minecraft:inventory").container;
const pocketed = (t, player) => METAL.map((type) => t.carried(player, type)).join("/");
const metalAround = (t, distance = 30) => METAL.map((type) => t.dropped(type, distance)).join("/");
const metalIn = async (t, x, y, z) => (await inPan(t, x, y, z)).metal?.join("/");
const lore = (stack) => stack.getRawLore().map(({ translate, with: what }) => `${translate.split(".").slice(2).join(".")} ${what?.length ? what : ""}`.trim()).join(", ");

test("what is found stays in the pan", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.hold(player, PAN, 5);
    await find(t, player, [0, 0, 2, 0, 0]);
    t.equal(`${t.held(player).typeId} ${t.held(player).amount} ${t.carried(player, PAN)} ${t.dropped(PAN)}`, `${Q}pan_with_little_gold 1 4 0`, "one pan has it, the others are put away");
    t.log("lore", t.held(player).getRawLore());
    t.equal(lore(t.held(player)), "holds.gold_nugget 2, take", "what it says");
    await find(t, player, [0, 0, 1, 0, 0]);
    await find(t, player, [0, 0, 3, 0, 0]);
    t.equal(`${t.held(player).typeId} ${await carriedMetal(t, player)}`, `${Q}pan_with_much_gold 0/0/6/0/0`, "more of it");
    await find(t, player, [1, 0, 0, 0, 0]);
    await find(t, player, [0, 0, 0, 2, 1]);
    await find(t, player, [0, 1, 0, 0, 1]);
    t.equal(`${t.held(player).typeId} ${await carriedMetal(t, player)}`, `${Q}pan_with_much_gold_ingot_and_iron_ingot_and_dust 1/1/6/2/2`, "everything");
    t.equal(lore(t.held(player)), "holds.gold_ingot 1, holds.iron_ingot 1, holds.gold_nugget 6, holds.iron_nugget 2, holds.ferrite_dust 2, take", "what it says");
    t.equal(metalAround(t), "0/0/0/0/0", "nothing falls down");
    // 64 of each fit in
    await find(t, player, [0, 0, 57, 0, 64]);
    await find(t, player, [0, 0, 2, 1, 1]);
    t.equal(await carriedMetal(t, player), "1/1/64/3/64", "a full pan");
    await t.wait(20);
    t.equal(METAL.map((type) => t.dropped(type) + t.carried(player, type)).join("/"), "0/0/1/0/3", "what doesn't fit");
    // a name stays
    const named = new ItemStack(PAN);
    named.nameTag = "Goldie";
    t.hold(player, named);
    await find(t, player, [0, 0, 1, 0, 0]);
    t.equal(t.held(player).nameTag, "Goldie", "its name");
}, { ticks: 300 });

test("every look of a pan with metal", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const seen = new Set();
    for (const gold of [0, 1, 2]) for (const iron of [0, 1, 2]) for (const dust of [0, 1]) for (const much of [0, 1]) {
        if (!gold && !iron && !dust) continue;
        // 1: nuggets, 2: an ingot, and nuggets only if it is much
        const nuggets = (kind) => (kind === 1 || (kind === 2 && much) ? (much ? 6 : 1) : 0);
        const found = [Number(gold === 2), Number(iron === 2), nuggets(gold), nuggets(iron), dust * (much ? 6 : 1)];
        await holdFilled(t, player, found);
        t.equal(await carriedMetal(t, player), found.join("/"), "what is in it");
        seen.add(t.held(player).typeId);
        await use(t, player, 0, -1, 2);
        t.equal(`${t.block(0, 0, 2).typeId} ${await metalIn(t, 0, 0, 2)}`, `${METAL_PAN} ${found.join("/")}`, "the block");
        t.ok(!t.held(player), "the pan is not in the hand any more");
        await touch(t, player, 0, 0, 2);
        t.equal(`${t.block(0, 0, 2).typeId} ${pocketed(t, player)}`, `${PAN} ${found.join("/")}`, "what comes out");
        container(player).clearAll();
        t.set(0, 0, 2, "minecraft:air");
    }
    t.log([...seen].map((type) => type.slice(Q.length)).join(" "));
    t.equal(seen.size, 34, "looks");
}, { ticks: 2600 });

test("putting metal down and taking it out", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await holdFilled(t, player, [2, 0, 40, 0, 0]);
    await use(t, player, 0, -1, 2);
    t.equal(await metalIn(t, 0, 0, 2), "2/0/40/0/0", "on grass");
    // berries in the hand: first the metal comes out, and then one goes in
    t.hold(player, BERRIES, 3);
    await use(t, player, 0, 0, 2);
    t.equal(`${t.block(0, 0, 2).typeId} ${shown(t, 0, 0, 2)} ${pocketed(t, player)} ${t.carried(player, BERRIES)}`, `${PAN} 0/0/0/0 2/0/40/0/0 3`, "the first click with berries");
    await use(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${pocketed(t, player)} ${t.carried(player, BERRIES)}`, "0/0/0/1 2/0/40/0/0 2", "the second one");
    // on sand the script puts it down
    container(player).clearAll();
    t.set(2, -1, 2, "minecraft:sand");
    await holdFilled(t, player, [0, 1, 0, 64, 7]);
    await use(t, player, 2, -1, 2);
    t.equal(`${await metalIn(t, 2, 0, 2)} ${t.held(player)?.typeId}`, "0/1/0/64/7 undefined", "on sand");
    // pockets that are full: what has no place falls down
    for (let slot = 0; slot < container(player).size; slot++) container(player).setItem(slot, new ItemStack("minecraft:stone", 64));
    container(player).setItem(20, new ItemStack(IRON, 60));
    await use(t, player, 2, 0, 2);
    await t.wait(5);
    t.equal(`${t.block(2, 0, 2).typeId} ${pocketed(t, player)} ${metalAround(t)}`, `${PAN} 0/0/0/64/0 0/1/0/60/7`, "with full pockets");
    for (const item of t.entities("minecraft:item")) item.remove();
    // a stack of pans, and no room for the others
    t.hold(player, PAN, 3);
    await find(t, player, [0, 0, 1, 0, 0]);
    t.equal(`${t.held(player).typeId} ${t.carried(player, PAN)} ${t.dropped(PAN)}`, `${Q}pan_with_little_gold 0 2`, "the others");
}, { ticks: 400 });

test("holding the button with a pan with metal", async (t) => {
    const player = t.player(0, 0, 0), events = [];
    for (const name of ["itemStartUse", "itemStopUse", "itemReleaseUse", "itemUse"]) {
        const listener = world.afterEvents[name].subscribe(({ source, itemStack }) => source.id === player.id && events.push(`${system.currentTick} ${name} ${itemStack?.typeId.slice(Q.length)}`));
        t.cleanup.push(() => world.afterEvents[name].unsubscribe(listener));
    }
    await t.wait(10);
    // what the game does when something changes in the hand that is being used
    t.hold(player, PAN, 2);
    player.useItemInSlot(0);
    await t.wait(10);
    for (const found of [[0, 0, 1, 0, 0], [0, 0, 1, 0, 0], [0, 0, 5, 0, 0]]) {
        events.push(`${system.currentTick} finds ${found}`);
        await find(t, player, found);
        await t.wait(10);
        events.push(`${system.currentTick} presses again ${player.useItemInSlot(0)}`);
        await t.wait(10);
    }
    t.log(events);
    player.stopUsingItem();
    await t.wait(20);
    // somebody who still holds the button doesn't put it down on the next best block, but as soon as they press it again
    for (const found of [undefined, [0, 0, 1, 0, 0]]) {
        t.hold(player, PAN);
        // where nothing can be put down, because they stand there
        player.lookAtBlock(t.at(0, -1, 0));
        await t.wait(5);
        player.startBuild(0);
        await t.wait(5);
        if (found) await find(t, player, found);
        player.lookAtBlock(t.at(0, -1, 2));
        await t.wait(50);
        // Without a find it is like every other block: it stands on the first one that they came across
        const pans = [0, 1, 2, 3].filter((z) => [PAN, METAL_PAN].includes(t.block(0, 0, z).typeId)).length;
        t.equal(`${pans} ${await carriedMetal(t, player)}`, found ? `0 ${found.join("/")}` : "1 0/0/0/0/0", `while the button is held, and ${found ? "something" : "nothing"} was found`);
        player.stopBuild();
        if (found) {
            await t.wait(3);
            await t.until(() => player.useItemInSlotOnBlock(0, t.at(0, -1, 2), Direction.Up), 20, "a new click");
            await t.wait(2);
            t.equal(await metalIn(t, 0, 0, 2), found.join("/"), "a new click");
        }
        t.fill(0, 0, 0, 0, 0, 3, "minecraft:air");
        await t.wait(10);
        // The metal of a pan that is gone lies there, and rolls to them now and then
        for (const item of t.entities("minecraft:item")) item.remove();
        container(player).clearAll();
    }
    // and doesn't empty it at once
    await holdFilled(t, player, [0, 0, 3, 0, 0]);
    player.lookAtBlock(t.at(0, -1, 3));
    await t.wait(4);
    player.useItemInSlotOnBlock(0, t.at(0, -1, 3), Direction.Up);
    await t.until(() => t.block(0, 0, 3).typeId === METAL_PAN, 5, "it is put down");
    for (let i = 0; i < 4; i++) {
        await t.wait(4);
        player.interactWithBlock(t.at(0, 0, 3), Direction.Up);
    }
    t.equal(`${await metalIn(t, 0, 0, 3)} ${pocketed(t, player)}`, "0/0/3/0/0 0/0/0/0/0", "while the button is still held");
}, { ticks: 500 });

test("letting go after something was found", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    /** One click that isn't repeated, whatever it does. */
    const tap = async (x, y, z) => {
        player.lookAtBlock(t.at(x, y, z));
        await t.until(() => player.useItemInSlotOnBlock(0, t.at(x, y, z), Direction.Up), 20, "a click");
        await t.wait(2);
    };
    const isOpen = () => t.block(0, 0, 2).permutation.getState("open_bit");
    t.set(0, 0, 2, "minecraft:trapdoor");
    t.set(2, -1, 2, "minecraft:sand");
    for (const [before, what] of [[0, "a pan that looks different now"], [1, "a pan that looks the same"]]) {
        t.hold(player, PAN);
        if (before) await find(t, player, [0, 0, before, 0, 0]);
        await t.wait(20);
        player.lookAtLocation(t.at(0.5, 8, 6));
        await t.wait(3);
        player.useItemInSlot(0);
        await t.wait(10);
        await find(t, player, [0, 0, 1, 0, 0]);
        player.stopUsingItem();
        await t.wait(3);
        // tapping quickly: each of them counts
        for (const expected of [true, false, true, false]) {
            await tap(0, 0, 2);
            t.equal(isOpen(), expected, `a trapdoor, and ${what}`);
            await t.wait(2);
        }
        await find(t, player, [0, 0, 1, 0, 0]);
        player.isSneaking = true;
        await t.wait(2);
        await tap(2, -1, 2);
        t.equal(t.block(2, 0, 2).typeId, METAL_PAN, `on sand, and ${what}`);
        player.isSneaking = false;
        t.set(2, 0, 2, "minecraft:air");
        player.stopUsingItem();
        await t.wait(10);
    }
}, { ticks: 400 });

test("metal in creative mode", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    t.set(2, -1, 2, "minecraft:gravel");
    for (const [x, where] of [[0, "on grass"], [2, "on gravel"]]) {
        container(player).clearAll();
        t.hold(player, PAN, 3);
        await find(t, player, [1, 0, 9, 0, 0]);
        t.equal(`${await carriedMetal(t, player)} ${t.carried(player, PAN)}`, "1/0/9/0/0 2", "one pan has it");
        await use(t, player, x, -1, 2);
        t.equal(`${await metalIn(t, x, 0, 2)} ${t.held(player)?.typeId} ${t.held(player)?.amount}`, `1/0/9/0/0 ${PAN} 1`, `the pan in the hand is empty ${where}`);
    }
    empty(player);
    await touch(t, player, 0, 0, 2);
    t.equal(`${t.block(0, 0, 2).typeId} ${pocketed(t, player)}`, `${PAN} 1/0/9/0/0`, "taking it out");
    player.breakBlock(t.at(2, 0, 2), Direction.Up);
    await t.until(() => t.block(2, 0, 2).typeId === "minecraft:air", 60, "it breaks");
    await t.wait(3);
    t.equal(`${metalAround(t)} ${t.dropped(PAN)}`, "1/0/9/0/0 0", "breaking it");
    // what the button for picking a block gives
    container(player).setItem(3, new ItemStack(METAL_PAN));
    container(player).setItem(20, new ItemStack(METAL_PAN));
    await t.wait(3);
    t.equal(`${container(player).getItem(3)?.typeId} ${container(player).getItem(20)?.typeId}`, `${PAN} ${PAN}`, "a copy of the block");
}, { ticks: 400 });

test("however a pan goes, its metal stays", async (t) => {
    const player = t.player(0, 0, -6);
    await t.wait(10);
    /** Puts down a pan with these things, and goes away from it. */
    const ready = async (x) => {
        player.teleport(t.at(x + 0.5, 0, -1.5));
        await t.wait(5);
        await holdFilled(t, player, [1, 2, 64, 30, 11]);
        await use(t, player, x, -1, 0);
        t.equal(await metalIn(t, x, 0, 0), "1/2/64/30/11", "the pan");
    };
    const ways = {
        explosion: (x) => t.dimension.createExplosion(t.at(x + 0.5, 0.5, 0.5), 2, { breaksBlocks: true }),
        "setblock air": (x) => t.dimension.runCommand(`setblock ${Object.values(t.at(x, 0, 0)).join(" ")} air`),
        "setblock destroy": (x) => t.dimension.runCommand(`setblock ${Object.values(t.at(x, 0, 0)).join(" ")} air destroy`),
    };
    for (const [i, [name, way]] of Object.entries(ways).entries()) {
        const x = i * 14 - 24;
        await ready(x);
        player.teleport(t.at(x + 0.5, 0, -9.5));
        await t.wait(5);
        way(x);
        await t.wait(5);
        const near = t.entities("minecraft:item").filter((item) => Math.abs(item.location.x - t.at(x, 0, 0).x) < 6).map((item) => item.getComponent("minecraft:item").itemStack);
        const count = (type) => near.filter((stack) => stack.typeId === type).reduce((sum, { amount }) => sum + amount, 0);
        t.log(name, t.block(x, 0, 0).typeId, near.map((stack) => `${stack.typeId} ${stack.amount}`));
        t.equal(METAL.map(count).join("/"), "1/2/64/30/11", name);
        t.ok(near.every(({ typeId }) => !typeId.includes("pan_with")), "the pan itself is empty");
    }
    for (const item of t.entities("minecraft:item")) item.remove();
    await ready(4);
    t.set(3, 0, 0, "minecraft:piston", { facing_direction: 4 });
    t.set(2, 0, 0, "minecraft:redstone_block");
    await t.wait(20);
    t.equal(await metalIn(t, 4, 0, 0), "1/2/64/30/11", "in front of a piston");
    for (const x of [2, 3]) t.set(x, 0, 0, "minecraft:air");
    empty(player);
    player.breakBlock(t.at(4, 0, 0), Direction.Up);
    await t.until(() => t.block(4, 0, 0).typeId === "minecraft:air", 60, "it breaks");
    await t.wait(2);
    t.equal([...METAL, PAN].map((type) => t.dropped(type) + t.carried(player, type)).join("/"), "1/2/64/30/11/1", "by hand");
    // the next one at the same place has nothing of it
    for (const item of t.entities("minecraft:item")) item.remove();
    container(player).clearAll();
    await holdFilled(t, player, [0, 0, 64, 0, 0]);
    await use(t, player, 4, -1, 0);
    t.equal(await metalIn(t, 4, 0, 0), "0/0/64/0/0", "the next pan at this place");
}, { ticks: 900 });

test("pans with metal and Silk Touch", async (t) => {
    const player = t.player(0, 0, -2);
    await t.wait(10);
    for (const x of [0, 1]) {
        await holdFilled(t, player, [1, 0, 10 + x, 3, 0]);
        await use(t, player, x, -1, 1);
        t.equal(await metalIn(t, x, 0, 1), `1/0/${10 + x}/3/0`, "the pan");
    }
    const axe = new ItemStack("minecraft:iron_axe");
    axe.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("silk_touch"), level: 1 });
    t.hold(player, axe);
    for (const x of [0, 1]) {
        player.breakBlock(t.at(x, 0, 1), Direction.Up);
        await t.until(() => t.block(x, 0, 1).typeId === "minecraft:air", 60, "it breaks");
    }
    // until they lie on one pile
    await t.wait(40);
    t.equal(`${t.dropped(PAN)} ${t.dropped(METAL_PAN)}`, "2 0", "normal pans, and others that a hopper could take");
    for (const item of t.entities("minecraft:item")) item.teleport(player.location);
    await t.until(() => t.entities("minecraft:item").length === 0, 100, "everything is picked up");
    await t.wait(2);
    t.equal(`${t.carried(player, PAN)} ${pocketed(t, player)}`, "2 2/0/21/6/0", "all of it");
}, { ticks: 500 });

test("two players at one pan with metal", async (t) => {
    const players = [t.player(-1, 0, 0), t.player(1, 0, 0)];
    await t.wait(10);
    await holdFilled(t, players[0], [1, 0, 20, 0, 0]);
    await use(t, players[0], 0, -1, 2);
    t.equal(await metalIn(t, 0, 0, 2), "1/0/20/0/0", "the pan");
    for (const player of players) player.lookAtBlock(t.at(0, 0, 2));
    await t.wait(5);
    for (const player of players) player.interactWithBlock(t.at(0, 0, 2), Direction.Up);
    await t.wait(5);
    t.log(players.map((player) => pocketed(t, player)));
    t.equal(METAL.map((type) => t.carried(players[0], type) + t.carried(players[1], type)).join("/"), "1/0/20/0/0", "both together");
    // and both put one down at the same place
    for (const [i, player] of players.entries()) {
        container(player).clearAll();
        await holdFilled(t, player, [0, 0, 10 + i, 0, 0]);
    }
    for (const player of players) player.lookAtBlock(t.at(0, -1, 4));
    await t.wait(5);
    for (const player of players) player.useItemInSlotOnBlock(0, t.at(0, -1, 4), Direction.Up);
    await t.wait(5);
    const inBlocks = await Promise.all([[0, 0, 4], [0, 1, 4]].map(async ([x, y, z]) => (t.block(x, y, z).typeId === METAL_PAN ? (await inPan(t, x, y, z)).metal[2] : 0)));
    const inHands = await Promise.all(players.map(async (player) => (await rushOf(t, player)).carried[2]));
    t.log("in blocks", inBlocks, "in hands", inHands);
    t.equal([...inBlocks, ...inHands].reduce((sum, n) => sum + n), 21, "all nuggets");
});

test("a pan with metal is dropped, dies, and waits in a chest", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await holdFilled(t, player, [1, 0, 12, 0, 3]);
    player.lookAtLocation(t.at(0.5, 0, 6));
    await t.wait(3);
    player.dropSelectedItem();
    await t.until(() => t.dropped(`${Q}pan_with_much_gold_ingot_and_dust`) === 1, 10, "it lies there");
    t.ok(!t.held(player), "nothing is in the hand");
    const [item] = t.entities("minecraft:item");
    await t.wait(40);
    player.teleport(item.location);
    await t.until(() => t.held(player), 60, "it is picked up");
    t.equal(await carriedMetal(t, player), "1/0/12/0/3", "after dropping it");
    player.kill();
    await t.wait(30);
    t.equal(`${t.dropped(`${Q}pan_with_much_gold_ingot_and_dust`)} ${metalAround(t)}`, "1 0/0/0/0/0", "after dying");
    const [lost] = t.entities("minecraft:item"), place = lost.location;
    player.respawn();
    await t.wait(20);
    player.teleport(place);
    await t.until(() => t.held(player), 60, "it is picked up again");
    t.equal(await carriedMetal(t, player), "1/0/12/0/3", "after dying");
    t.set(0, 0, 4, "minecraft:chest");
    await t.wait(2);
    const chest = chestAt(t, 0, 0, 4);
    container(player).transferItem(player.selectedSlotIndex, chest);
    await t.wait(5);
    chest.moveItem(0, player.selectedSlotIndex, container(player));
    await t.wait(2);
    t.equal(await carriedMetal(t, player), "1/0/12/0/3", "out of a chest");
}, { ticks: 400 });

test("putting a pan down in water", async (t) => {
    t.fill(-2, -2, 1, 2, -2, 5, "minecraft:stone");
    t.fill(-2, -1, 1, 2, 0, 5, "minecraft:water");
    for (const [x1, z1, x2, z2] of [[-3, 0, 3, 0], [-3, 6, 3, 6], [-3, 0, -3, 6], [3, 0, 3, 6]]) t.fill(x1, -2, z1, x2, 0, z2, "minecraft:stone");
    t.set(1, -2, 2, "minecraft:sand");
    const player = t.player(0, 1, 0);
    player.addEffect("water_breathing", 2000, { showParticles: false });
    await t.wait(10);
    for (const [x, where] of [[0, "on stone"], [1, "on sand"]]) {
        await holdFilled(t, player, [0, 0, 4, 2, 0]);
        await use(t, player, x, -2, 2);
        t.log(where, t.block(x, -1, 2).typeId, t.block(x, -1, 2).isWaterlogged);
        t.equal(`${await metalIn(t, x, -1, 2)} ${t.block(x, -1, 2).isWaterlogged}`, "0/0/4/2/0 true", `${where} in water`);
        container(player).clearAll();
        await touch(t, player, x, -1, 2);
        t.equal(`${t.block(x, -1, 2).typeId} ${t.block(x, -1, 2).isWaterlogged} ${pocketed(t, player)}`, `${PAN} true 0/0/4/2/0`, `taken out ${where}`);
        player.breakBlock(t.at(x, -1, 2), Direction.Up);
        await t.until(() => t.block(x, -1, 2).typeId !== PAN, 200, "it breaks");
        t.equal(t.block(x, -1, 2).typeId, "minecraft:water", "what is left");
    }
}, { ticks: 900 });

test("how often something is found", async (t) => {
    const times = 300000, near = (count, odds, what) => t.near(count / times, 1 / odds, 4 * Math.sqrt((1 / odds) * (1 - 1 / odds) / times), what);
    for (const { biome, nugget, ingot, odds, most, dust } of [
        { biome: "desert", nugget: 2, ingot: 0, odds: 8, most: 1, dust: 0 }, { biome: "mesa", nugget: 2, ingot: 0, odds: 4, most: 2, dust: 0 },
        { biome: "cherry_grove", nugget: 3, ingot: 1, odds: 4, most: 2, dust: 3 }, { biome: "pale_garden", nugget: 3, ingot: 1, odds: 8, most: 1, dust: 6 },
    ]) {
        const { counts } = await ask(t, { biome, times });
        t.log(biome, counts);
        const finds = Object.entries(counts).map(([found, count]) => ({ found: found.split(",").map(Number), count }));
        const total = (isOne) => finds.filter(({ found }) => isOne(found)).reduce((sum, { count }) => sum + count, 0);
        near(total((found) => found[ingot] === 1), 300, `${biome}: ingots`);
        near(total((found) => found[nugget] > 0), odds / (1 - 1 / 300), `${biome}: scoops with nuggets`);
        for (let amount = 1; amount <= most; amount++) near(total((found) => found[nugget] === amount), (odds * most) / (1 - 1 / 300), `${biome}: ${amount} nuggets at once`);
        if (dust) {
            near(total((found) => found[4] === 1), dust, `${biome}: dust`);
            near(total((found) => found[4] === 1 && found[nugget] > 0), (dust * odds) / (1 - 1 / 300), `${biome}: dust and nuggets`);
        }
        t.equal(total((found) => (found[ingot] && found[nugget]) || found[nugget] > most || found[ingot] > 1 || found[4] > Math.min(dust, 1) || found[1 - ingot] || found[5 - nugget]), 0, `${biome}: what can't be`);
    }
});

// ---- coffee

test("drinking coffee", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.hold(player, `${Q}light_roast_coffee`, 16);
    t.equal(t.held(player).maxAmount, 16, "in a stack");
    const drink = async () => { player.useItemInSlot(0); await t.wait(40); player.stopUsingItem(); await t.wait(5); };
    await drink();
    let rush = await rushOf(t, player);
    t.log("full and not hungry", rush, t.held(player)?.amount, t.carried(player, "minecraft:glass_bottle"), needs(player));
    t.near(rush.left, 180, 3, "seconds of a light roast");
    t.equal(`${t.held(player).amount} ${t.carried(player, "minecraft:glass_bottle")}`, "15 1", "the bottle comes back");
    t.hold(player, `${Q}dark_roast_coffee`, 1);
    await drink();
    rush = await rushOf(t, player);
    t.near(rush.left, 540, 3, "seconds of a dark roast");
    t.hold(player, `${Q}mid_roast_coffee`, 1);
    await drink();
    rush = await rushOf(t, player);
    t.near(rush.left, 538, 6, "a shorter one doesn't shorten it");
    t.hold(player, "minecraft:milk_bucket");
    await drink();
    t.equal((await rushOf(t, player)).left, 0, "after milk");
    startRush(player, 100);
    await t.wait(5);
    player.kill();
    await t.wait(20);
    player.respawn();
    await t.wait(20);
    t.equal((await rushOf(t, player)).left, 0, "after dying");
    startRush(player, 3);
    await t.wait(75);
    t.equal((await rushOf(t, player)).left, 0, "after its time");
}, { ticks: 900 });

/** Runs for some ticks, and tells how much food that cost in all. Simulated players never get hungry by themselves, so this takes what the game takes from everybody else. */
async function run(t, player, { ticks = 60, sprint = true, jumps = false } = {}) {
    player.teleport(t.at(0.5, 0, -29.5));
    await t.wait(10);
    const total = () => need(player, "hunger") + need(player, "saturation") - need(player, "exhaustion") / 4;
    const before = total(), from = player.location;
    const set = (name, value) => player.getComponent(`minecraft:player.${name}`).setCurrentValue(value);
    const tire = (amount) => {
        const all = need(player, "exhaustion") + amount;
        set("exhaustion", all >= 4 ? all - 4 : all);
        if (all >= 4) need(player, "saturation") > 0 ? set("saturation", Math.max(need(player, "saturation") - 1, 0)) : set("hunger", need(player, "hunger") - 1);
    };
    player.isSprinting = sprint;
    player.moveToLocation(t.at(0.5, 0, 35), { speed: 1 });
    let took = 0, last = { at: player.location, isOnGround: true };
    for (let i = 0; i < ticks; i++) {
        if (jumps && player.isOnGround && i % 12 === 5) player.jump();
        await t.wait(1);
        const now = { at: player.location, isOnGround: player.isOnGround };
        const cost = (sprint ? Math.hypot(now.at.x - last.at.x, now.at.z - last.at.z) * 0.1 : 0) + (last.isOnGround && !now.isOnGround && now.at.y > last.at.y ? (sprint ? 0.2 : 0.05) : 0);
        took += cost / 4;
        if (cost) tire(cost);
        last = now;
    }
    player.stopMoving();
    player.isSprinting = false;
    await t.wait(5);
    return { cost: +(before - total()).toFixed(4), took: +took.toFixed(4), way: +(player.location.z - from.z).toFixed(1) };
}

test("sprinting costs nothing with coffee", async (t) => {
    const player = t.player(0, 0, -30);
    await t.wait(20);
    const results = {};
    results.plain = await run(t, player);
    results.jumps = await run(t, player, { jumps: true });
    results.walk = await run(t, player, { sprint: false, jumps: true });
    startRush(player, 300);
    await t.wait(5);
    results.coffee = await run(t, player);
    results.coffeeJumps = await run(t, player, { jumps: true });
    results.coffeeWalk = await run(t, player, { sprint: false, jumps: true });
    // right before a point of food would be taken
    player.getComponent("minecraft:player.saturation").setCurrentValue(0);
    player.getComponent("minecraft:player.exhaustion").setCurrentValue(3.95);
    results.edge = await run(t, player, { jumps: true });
    t.log(results, needs(player));
    for (const name of ["plain", "jumps", "walk", "coffeeWalk"]) t.ok(results[name].cost > 0.04 && Math.abs(results[name].cost - results[name].took) < 0.01, `${name}: ${results[name].cost} of ${results[name].took}`);
    for (const name of ["coffee", "coffeeJumps", "edge"]) t.near(results[name].cost, 0, 0.005, name);
}, { ticks: 1200 });

test("hungry people can sprint with coffee", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const hunger = (value) => player.getComponent("minecraft:player.hunger").setCurrentValue(value);
    player.getComponent("minecraft:player.saturation").setCurrentValue(0);
    hunger(3);
    startRush(player, 8);
    await t.wait(5);
    t.equal(`${need(player, "hunger")} ${(await rushOf(t, player)).lent}`, "7 4", "what they see, and what is lent");
    // a point is lost: it is theirs
    hunger(6);
    await t.wait(3);
    t.equal(`${need(player, "hunger")} ${(await rushOf(t, player)).lent}`, "7 5", "after losing a point");
    // eating gives it back
    hunger(13);
    await t.wait(3);
    t.equal(`${need(player, "hunger")} ${(await rushOf(t, player)).lent}`, "8 0", "after eating");
    hunger(2);
    await t.until(() => need(player, "hunger") === 7, 5, "lent again");
    await t.until(() => need(player, "hunger") === 2, 200, "it is taken back at the end");
    t.equal((await rushOf(t, player)).lent, 0, "nothing is lent any more");
}, { ticks: 500 });

restartTest("a pan and a rush when the world is closed", async (t) => {
    const player = t.player(0, 0, -2, { name: "drinker" });
    t.set(0, 0, 0, PAN);
    await t.wait(10);
    t.hold(player, BERRIES, 2);
    await use(t, player, 0, 0, 0);
    // metal in a pan that stands there, and in one in a chest
    await holdFilled(t, player, [1, 0, 33, 2, 5]);
    await use(t, player, 2, -1, 0);
    t.set(4, 0, 0, "minecraft:chest");
    await holdFilled(t, player, [0, 1, 2, 44, 0]);
    container(player).moveItem(player.selectedSlotIndex, 0, chestAt(t, 4, 0, 0));
    startRush(player, 300);
    await t.together();
    await t.wait(CLOSING - 5);
    return { ...(await inPan(t, 0, 0, 0)), ...(await rushOf(t, player)), tick: system.currentTick, clock: world.getAbsoluteTime() };
}, async (t, before) => {
    await t.wait(5);
    const first = await inPan(t, 0, 0, 0);
    t.log("before", before, "after", first, "tick", system.currentTick, "clock", world.getAbsoluteTime());
    t.equal(first.beans.length, 1, "berries");
    t.ok(first.beans[0] >= before.beans[0], "what it has dried");
    await t.wait(45);
    const later = await inPan(t, 0, 0, 0);
    t.ok(later.beans[0] > first.beans[0], `it dries on: ${later.beans[0]}`);
    const player = t.player(0, 0, -2, { name: "drinker" });
    await t.wait(25);
    t.log("the rush", before.left, await rushOf(t, player));
    t.equal(await metalIn(t, 2, 0, 0), "1/0/33/2/5", "metal in the pan that stands there");
    empty(player);
    await touch(t, player, 2, 0, 0);
    t.equal(`${t.block(2, 0, 0).typeId} ${pocketed(t, player)}`, `${PAN} 1/0/33/2/5`, "taken out");
    chestAt(t, 4, 0, 0).moveItem(0, player.selectedSlotIndex, container(player));
    t.equal(await carriedMetal(t, player), "0/1/2/44/0", "metal in the pan in the chest");
}, { ticks: 1000 });
