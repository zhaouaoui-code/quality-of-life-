import { BlockPermutation, Direction, EnchantmentType, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const PAN = `${Q}pan`, BUSH = `${Q}coffee_bush`, BERRIES = `${Q}coffee_berries`, LIGHT = `${Q}light_roast_beans`, MID = `${Q}mid_roast_beans`, DARK = `${Q}dark_roast_beans`;
const SUN = 12000, DAY = 24000;

const container = (player) => player.getComponent("minecraft:inventory").container;
const need = (player, name) => player.getComponent(`minecraft:player.${name}`).currentValue;
const needs = (player) => ["hunger", "saturation", "exhaustion"].map((name) => +need(player, name).toFixed(3)).join(" ");

/** Uses what a player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    // A simulated player needs a break between two things that it does
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(8);
    return used;
}
/** Uses a block with an empty hand. */
async function touch(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(6);
    const used = player.interactWithBlock(t.at(x, y, z), face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(8);
    return used;
}
const empty = (player) => container(player).setItem(player.selectedSlotIndex, undefined);

let asked = 0;
/** What only the add-on knows about a pan or a player. */
async function ask(t, what) {
    const number = ++asked;
    let answer;
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life_test:coffee" && JSON.parse(message).number === number) answer = JSON.parse(message);
    });
    system.sendScriptEvent(`${Q}coffee_ask`, JSON.stringify({ ...what, number }));
    await t.until(() => answer, 10, "answer of the add-on");
    system.afterEvents.scriptEventReceive.unsubscribe(listener);
    return answer;
}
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

/** Puts things into a crafter and lets it work. Each thing is an id, or an id with a data value. */
async function craft(t, x, things, z = 0) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, z);
    things.forEach((thing, i) => {
        if (!thing) return;
        const [type, data] = Array.isArray(thing) ? thing : [thing, 0];
        try { t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${type} 1 ${data}`); } catch (error) { t.log("replaceitem", String(error)); }
    });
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

// ---- what the game does

test("measure the clock", async (t) => {
    const clock = () => `${world.getAbsoluteTime()} day ${world.getDay()} time ${world.getTimeOfDay()} tick ${system.currentTick}`;
    t.log("start", clock());
    for (const command of ["time add 1000", "time add 24000", "time set day", "time set 13000", "time set noon", "time set 6000", "time set 0"]) {
        const done = world.getDimension("overworld").runCommand(command).successCount;
        await t.wait(1);
        t.log(command, done, clock());
    }
    world.gameRules.doDayLightCycle = true;
    await t.wait(20);
    t.log("20 ticks with the cycle", clock());
    world.gameRules.doDayLightCycle = false;
    world.setAbsoluteTime(DAY * 3 + 6000);
    await t.wait(1);
    t.log("set to day 3", clock());
}, { alone: true });

test("measure the light", async (t) => {
    const look = (x, y, z) => { const block = t.block(x, y, z), top = t.dimension.getTopmostBlock(t.at(x, 0, z)); return `${block.typeId} sky ${block.getSkyLightLevel()} light ${block.getLightLevel()} top ${top.typeId} ${t.relative(top.location).y}`; };
    for (const [i, above] of ["air", "glass", "oak_leaves", "stone", "water", "tinted_glass", "glass_pane", "oak_fence"].entries()) {
        t.fill(i * 4 - 14, 3, -1, i * 4 - 12, 3, 1, `minecraft:${above}`);
        t.set(i * 4 - 13, 0, 0, PAN);
    }
    await t.wait(20);
    for (const time of [6000, 13000, 18000]) {
        world.setTimeOfDay(time);
        await t.wait(5);
        for (let i = 0; i < 8; i++) t.log("at", time, look(i * 4 - 13, 0, 0));
    }
    world.setTimeOfDay(6000);
    const changes = world.afterEvents.weatherChange.subscribe(({ dimension, newWeather, previousWeather }) => t.log("weather", dimension, previousWeather, "to", newWeather));
    for (const weather of ["rain", "thunder", "clear"]) {
        world.getDimension("overworld").runCommand(`weather ${weather}`);
        await t.wait(20);
        t.log("weather", weather, look(-13, 0, 0));
    }
    world.afterEvents.weatherChange.unsubscribe(changes);
}, { alone: true });

test("measure hunger", async (t) => {
    const player = t.player(0, 0, -30);
    await t.wait(20);
    const way = async (name, start) => {
        player.teleport(t.at(0.5, 0, -29.5));
        await t.wait(10);
        const lines = [needs(player)], from = player.location;
        start();
        for (let i = 0; i < 40; i++) {
            await t.wait(1);
            if (i % 4 === 0) lines.push(`${needs(player)} z${t.relative(player.location).z.toFixed(2)}${player.isSprinting ? " sprints" : ""}${player.isOnGround ? "" : " air"}`);
        }
        player.stopMoving();
        player.isSprinting = false;
        t.log(name, Math.hypot(player.location.x - from.x, player.location.z - from.z).toFixed(2), "blocks", lines);
        await t.wait(10);
    };
    await way("walking", () => player.moveToLocation(t.at(0.5, 0, 30), { speed: 1 }));
    await way("sprinting", () => { player.isSprinting = true; player.moveToLocation(t.at(0.5, 0, 30), { speed: 1 }); });
    await way("jumping", () => player.jump());
    await way("sprint and jump", () => { player.isSprinting = true; player.moveToLocation(t.at(0.5, 0, 30), { speed: 1 }); system.runTimeout(() => player.jump(), 10); });
}, { ticks: 900 });

test("measure holding the pan", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:sand");
    t.set(2, 0, 2, "minecraft:stone");
    await t.wait(10);
    t.hold(player, PAN, 5);
    const log = (name) => (event) => event.source?.id === player.id || event.player?.id === player.id ? t.log(name, system.currentTick, event.itemStack?.typeId, event.useDuration ?? "", event.block?.typeId ?? "", event.isFirstEvent ?? "") : undefined;
    const subscriptions = ["itemStartUse", "itemStopUse", "itemReleaseUse", "itemUse", "playerInteractWithBlock"].map((name) => [name, world.afterEvents[name].subscribe(log(name))]);
    for (const [x, name] of [[0, "sand"], [2, "stone"]]) {
        player.lookAtBlock(t.at(x, 0, 2));
        await t.wait(4);
        t.log(name, "on block", player.useItemInSlotOnBlock(0, t.at(x, 0, 2), Direction.Up), t.block(x, 1, 2).typeId);
        await t.wait(20);
        player.stopUsingItem();
        player.stopInteracting();
        await t.wait(4);
        t.log(name, "in the air", player.useItemInSlot(0), t.block(x, 1, 2).typeId);
        await t.wait(20);
        player.stopUsingItem();
        await t.wait(4);
    }
    for (const [name, one] of subscriptions) world.afterEvents[name].unsubscribe(one);
});

// ---- the bush

test("a bush breaks, and what it drops", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const tools = { nothing: undefined, shears: ["minecraft:shears"], silk: ["minecraft:diamond_hoe", "silk_touch", 1], fortune: ["minecraft:diamond_hoe", "fortune", 3], sword: ["minecraft:iron_sword"] };
    const results = {};
    for (const [name, tool] of Object.entries(tools)) {
        if (tool) {
            const stack = new ItemStack(tool[0]);
            if (tool[1]) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(tool[1]), level: tool[2] });
            t.hold(player, stack);
        } else empty(player);
        const found = [];
        for (let i = 0; i < 12; i++) {
            t.set(0, 0, 2, BUSH);
            await t.wait(2);
            player.lookAtBlock(t.at(0, 0, 2));
            await t.wait(1);
            player.breakBlock(t.at(0, 0, 2), Direction.Up);
            await t.until(() => t.block(0, 0, 2).typeId !== BUSH, 20, `it breaks with ${name}`);
            player.stopBreakingBlock();
            await t.wait(3);
            const items = t.entities("minecraft:item").filter((item) => Math.hypot(item.location.x - t.at(0.5, 0, 0).x) < 3);
            found.push(`${t.dropped(BERRIES) + t.carried(player, BERRIES)}+${t.dropped(BUSH) + t.carried(player, BUSH)}`);
            for (const item of items) item.remove();
            for (let slot = 1; slot < 36; slot++) container(player).setItem(slot, undefined);
            if (!tool) empty(player);
        }
        results[name] = found;
    }
    t.log(results);
    const allowed = { nothing: /^[23]\+0$/, sword: /^[23]\+0$/, shears: /^0\+1$/, silk: /^0\+1$/, fortune: /^[2-6]\+0$/ };
    for (const [name, pattern] of Object.entries(allowed)) for (const one of results[name]) t.ok(pattern.test(one), `${name}: ${one}`);
}, { ticks: 1500 });

test("a bush where it can stand, and what ends it", async (t) => {
    const player = t.player(0, 0, -4);
    await t.wait(10);
    const grounds = { grass_block: true, dirt: true, podzol: true, coarse_dirt: true, farmland: true, mud: true, moss_block: true, sand: false, stone: false, oak_planks: false };
    for (const [i, [ground, can]] of Object.entries(grounds).entries()) {
        const x = i * 2 - 10;
        t.set(x, -1, 0, `minecraft:${ground}`);
        t.hold(player, BUSH, 5);
        player.teleport(t.at(x + 0.5, 0, -2.5));
        await use(t, player, x, -1, 0);
        t.equal(t.block(x, 0, 0).typeId, can ? BUSH : "minecraft:air", `on ${ground}`);
        t.equal(t.held(player).amount, can ? 4 : 5, `bushes left after ${ground}`);
    }
    // nothing takes its place, and it is in nobody's way
    t.hold(player, "minecraft:stone", 5);
    player.teleport(t.at(-9.5, 0, -2.5));
    await use(t, player, -10, 0, 0);
    t.equal(t.block(-10, 0, 0).typeId, BUSH, "after a click with stone");
    player.teleport(t.at(-9.5, 0, 0.5));
    await t.wait(5);
    t.near(t.relative(player.location).y, 0, 0.1, "somebody stands in it");
    t.equal(t.health(player), 20, "it does not hurt");
    for (const item of t.entities("minecraft:item")) item.remove();
    // water, a missing ground, an explosion
    t.set(-8, 1, 0, "minecraft:flowing_water");
    t.set(-4, -1, 0, "minecraft:air");
    await t.wait(40);
    for (const [x, what] of [[-8, "water"], [-4, "no ground"]]) {
        t.ok(t.block(x, 0, 0).typeId !== BUSH, `it survives ${what}`);
        const berries = t.entities("minecraft:item").filter((item) => Math.abs(item.location.x - t.at(x + 0.5, 0, 0).x) < 3);
        t.log(what, berries.map((item) => `${item.getComponent("minecraft:item").itemStack.typeId} ${item.getComponent("minecraft:item").itemStack.amount}`));
    }
    t.ok(t.dropped(BERRIES) >= 4, `only ${t.dropped(BERRIES)} berries from water and missing ground`);
    for (const item of t.entities("minecraft:item")) item.remove();
    t.fill(-20, 0, -4, 0, 3, 4, "minecraft:air");
    t.fill(10, -1, 10, 14, -1, 14, "minecraft:dirt");
    t.fill(10, 0, 10, 14, 0, 14, BUSH);
    await t.wait(2);
    t.dimension.createExplosion(t.at(12.5, 0.5, 12.5), 3, { breaksBlocks: true });
    await t.wait(10);
    t.log("explosion: bushes left", t.count(10, 0, 10, 14, 0, 14, BUSH), "berries", t.dropped(BERRIES));
    t.ok(t.count(10, 0, 10, 14, 0, 14, BUSH) < 10, "an explosion breaks them");
}, { ticks: 1200 });

test("berries, beans and bushes in a composter", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:composter");
    await t.wait(10);
    for (const item of [BERRIES, LIGHT, MID, DARK, BUSH]) {
        t.set(0, 0, 2, "minecraft:composter");
        t.hold(player, item, 64);
        for (let i = 0; i < 12 && t.block(0, 0, 2).permutation.getState("composter_fill_level") === 0; i++) await use(t, player, 0, 0, 2);
        t.ok(t.block(0, 0, 2).permutation.getState("composter_fill_level") > 0, `${item} can't be composted`);
    }
}, { ticks: 1500 });

test("fire burns a bush", async (t) => {
    t.fill(-3, -1, -3, 3, -1, 3, "minecraft:netherrack");
    for (let x = -2; x <= 2; x++) { t.set(x, -1, 0, "minecraft:dirt"); t.set(x, 0, 0, BUSH); t.set(x, 0, 1, "minecraft:fire"); }
    await t.until(() => t.count(-2, 0, 0, 2, 0, 0, BUSH) < 5, 590, "a bush burns");
});

// ---- recipes

test("everything can be crafted", async (t) => {
    const S = "minecraft:stick", water = ["minecraft:potion", 0];
    const roasts = { light: LIGHT, mid: MID, dark: DARK };
    const all = [
        [[S, S, S, S, "minecraft:string", S, S, S, S], "pan"],
        ...["light", "mid", "dark"].flatMap((one, i, names) => names.slice(i).map((other) => [[roasts[other], water, roasts[one]], `${one}_roast_coffee`])),
        [[water, BERRIES, BERRIES], undefined], [[water, LIGHT, BERRIES], undefined], [[water, DARK], undefined],
        ...[1, 2, 3, 4, 5, 8, 14, 21, 25, 28, 32, 35, 42].map((data) => [[["minecraft:potion", data], LIGHT, LIGHT], undefined]),
        [[["minecraft:splash_potion", 0], LIGHT, LIGHT], undefined], [[["minecraft:lingering_potion", 0], LIGHT, LIGHT], undefined], [["minecraft:glass_bottle", LIGHT, LIGHT], undefined],
    ];
    const results = await Promise.all(all.map(([things], i) => craft(t, (i % 9) * 4 - 16, things, Math.floor(i / 9) * 6 - 12)));
    const wrong = all.map(([things, result], i) => [String(things), results[i].map((one) => `${one.typeId} x${one.amount}`).join(), result ? `${Q}${result} x1` : ""]).filter(([, got, wanted]) => got !== wanted);
    for (const one of wrong) t.log("wrong", ...one);
    t.equal(wrong.length, 0, "wrong recipes");
}, { ticks: 400 });

test("recipes in the recipe book", async (t) => {
    for (const [item, known] of [["minecraft:stick", ""], ["minecraft:string", "pan"], [BERRIES, "pan"], [LIGHT, "light_roast_coffee"], [MID, "mid_roast_coffee"], [DARK, "dark_roast_coffee"]]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        const recipes = ["pan", "light_roast_coffee", "mid_roast_coffee", "dark_roast_coffee", "light_roast_coffee_with_mid", "light_roast_coffee_with_dark", "mid_roast_coffee_with_dark"];
        t.equal(recipes.filter((name) => t.dimension.runCommand(`recipe take "${p.name}" ${Q}${name}`).successCount > 0).join(), known, `what ${item} unlocks`);
        p.disconnect();
        await t.wait(4);
    }
});

// ---- the pan

test("putting a pan down and breaking it", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.hold(player, PAN, 5);
    await use(t, player, 0, -1, 2);
    t.equal(t.block(0, 0, 2).typeId, PAN, "on grass");
    t.set(2, -1, 2, "minecraft:sand");
    await use(t, player, 2, -1, 2);
    t.equal(t.block(2, 0, 2).typeId, PAN, "on sand where there is no gold");
    t.set(-2, 0, 2, "minecraft:gravel");
    await use(t, player, -2, 0, 2, Direction.North);
    t.equal(t.block(-2, 0, 1).typeId, PAN, "at the side of gravel");
    t.equal(t.held(player).amount, 2, "pans left");
    // not in himself
    t.set(0, -1, 0, "minecraft:sand");
    await use(t, player, 0, -1, 0);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:air", "where somebody stands");
    t.equal(t.held(player).amount, 2, "pans left");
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
        stone: (x) => t.set(x, 0, 0, "minecraft:stone"),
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
    // another item takes out too, but a block is put on top
    t.hold(player, "minecraft:iron_sword");
    await use(t, player, 0, 0, 2);
    t.equal(shown(t, 0, 0, 2), "0/0/0/1", "a sword");
    t.set(0, 0, 2, PAN, filled(1, 0, 0, 0));
    t.hold(player, "minecraft:stone", 3);
    await use(t, player, 0, 0, 2);
    t.equal(`${shown(t, 0, 0, 2)} ${t.block(0, 1, 2).typeId}`, "1/0/0/0 minecraft:stone", "a block");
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

test("no sun in the Nether", async (t) => {
    t.set(0, 0, 0, PAN, filled(0, 0, 0, 1));
    await t.wait(45);
    const { beans, says } = await inPan(t, 0, 0, 0);
    t.equal(`${beans} ${says.translate}`, "0 block.quality_of_life.pan.no_sun", "berries in the Nether");
}, { dimension: "nether" });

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
}, { ticks: 1000 });
