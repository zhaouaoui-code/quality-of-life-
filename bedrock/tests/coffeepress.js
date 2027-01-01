import { BlockPermutation, Direction, GameMode, ItemStack, Potions, system, world } from "@minecraft/server";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const PRESS = `${Q}french_press`, PAN = `${Q}pan`, METAL_PAN = `${Q}pan_with_metal`, BERRIES = `${Q}coffee_berries`, BOTTLE = "minecraft:glass_bottle", POTION = "minecraft:potion";
const ROASTS = ["light", "mid", "dark"];
const bean = (roast) => `${Q}${roast}_roast_beans`, coffee = (roast) => `${Q}${roast}_roast_coffee`;
const WATER = 1, PRESSING = 5, READY = 9, STEP = 25, BREWING = 200;

const container = (player) => player.getComponent("minecraft:inventory").container;
const empty = (player) => container(player).setItem(player.selectedSlotIndex, undefined);
const potion = (effect, delivery = "Consume") => Potions.resolve(`minecraft:${effect}`, delivery);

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
/** Everything that the press tells somebody. */
function listen(t, player) {
    const heard = [];
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life_test:coffeepress" && JSON.parse(message).player === player.name) heard.push(JSON.parse(message).what);
    });
    t.cleanup.push(() => system.afterEvents.scriptEventReceive.unsubscribe(listener));
    return () => [...new Set(heard.splice(0))].join();
}
const press = (beans = "none", step = 0) => ({ [`${Q}beans`]: beans, [`${Q}step`]: step });
/** What is in a press and how far it is. */
function inside(t, x, y, z) {
    const { permutation, typeId } = t.block(x, y, z);
    return typeId === PRESS ? `${permutation.getState(`${Q}beans`)} ${permutation.getState(`${Q}step`)}` : typeId;
}
const lying = (t, distance = 30) => ROASTS.map((roast) => t.dropped(bean(roast), distance)).join("/");
const has = (t, player) => ROASTS.map((roast) => t.carried(player, bean(roast))).join("/");
const command = (t, name, x, y, z, rest) => t.dimension.runCommand(`${name} ${Object.values(t.at(x, y, z)).join(" ")} ${rest}`);

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things, z = 0) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    things.forEach((thing, i) => thing && command(t, "replaceitem block", x, 0, z, `slot.container ${i} ${thing} 1`));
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
    return items.map((stack) => `${stack.typeId} ${stack.amount}`).join();
}

test("crafting a press", async (t) => {
    for (const column of [0, 1, 2]) {
        const things = Array(9);
        [BOTTLE, PAN, BOTTLE].forEach((thing, row) => (things[row * 3 + column] = thing));
        t.equal(await craft(t, column * 4, things), `${PRESS} 1`, `in column ${column}`);
    }
    const things = Array(9);
    [PAN, BOTTLE, BOTTLE].forEach((thing, row) => (things[row * 3] = thing));
    t.equal(await craft(t, 12, things), "", "with the pan on top");
});

test("the press in the recipe book", async (t) => {
    for (const item of [BOTTLE, PAN, ...ROASTS.map(bean)]) {
        const player = t.player(0, 0, 0);
        await t.wait(4);
        player.setItem(new ItemStack(item), 0);
        await t.wait(10);
        t.equal(t.dimension.runCommand(`recipe take "${player.name}" ${PRESS}`).successCount, Number(item !== BOTTLE), `whether ${item} unlocks it`);
        player.disconnect();
        await t.wait(4);
    }
});

test("putting a press down and breaking it", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.equal(new ItemStack(PRESS).maxAmount, 64, "how many make a stack");
    t.hold(player, PRESS, 10);
    for (const [name, x, z, right] of /** @type {[string, number, number, string][]} */ ([["north", 0, -2, "east"], ["east", 2, 0, "south"], ["south", 0, 2, "west"], ["west", -2, 0, "north"]])) {
        await use(t, player, x, -1, z);
        t.equal(inside(t, x, 0, z), "none 0", `looking ${name}`);
        t.equal(t.block(x, 0, z).permutation.getState("minecraft:cardinal_direction"), right, `the handle when looking ${name}`);
    }
    t.equal(t.held(player).amount, 6, "presses left");
    // it needs no ground
    t.set(0, -1, 2, "minecraft:air");
    await t.wait(5);
    t.equal(inside(t, 0, 0, 2), "none 0", "without ground");
    empty(player);
    player.lookAtBlock(t.at(2, 0, 0));
    await t.wait(2);
    const start = system.currentTick;
    player.breakBlock(t.at(2, 0, 0), Direction.Up);
    await t.until(() => t.block(2, 0, 0).typeId !== PRESS, 40, "it breaks");
    t.log("breaking took", system.currentTick - start);
    await t.wait(4);
    t.equal(t.dropped(PRESS) + t.carried(player, PRESS), 1, "presses that it drops");
});

test("what is water", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.set(0, 0, 2, PRESS);
    for (const stack of [potion("water", "ThrownSplash"), potion("water", "ThrownLingering"), potion("awkward"), potion("water_breathing")]) {
        t.hold(player, stack);
        await use(t, player, 0, 0, 2);
        t.equal(`${inside(t, 0, 0, 2)} ${t.held(player)?.typeId}`, `none 0 ${stack.typeId}`, "something else than water");
    }
    // all kinds of potions, as the game counts them
    const wet = [];
    for (let data = 0; data <= 46; data++) {
        empty(player);
        t.dimension.runCommand(`give "${player.name}" potion 1 ${data}`);
        await use(t, player, 0, 0, 2);
        if (inside(t, 0, 0, 2) !== "none 0") wet.push(data);
        t.set(0, 0, 2, PRESS);
    }
    t.equal(wet.join(), "0", "which potions it takes for water");
    // one from a command, and one that somebody filled
    for (const fill of [async () => t.dimension.runCommand(`give "${player.name}" potion 1 0`), async () => {
        t.hold(player, BOTTLE);
        t.set(3, 0, 2, "minecraft:cauldron", { fill_level: 6, cauldron_liquid: "water" });
        await use(t, player, 3, 0, 2);
    }]) {
        t.set(0, 0, 2, PRESS);
        empty(player);
        await fill();
        await t.wait(2);
        t.equal(t.held(player)?.typeId, POTION, "the bottle");
        await use(t, player, 0, 0, 2);
        t.equal(`${inside(t, 0, 0, 2)} ${t.held(player)?.typeId} ${t.held(player)?.amount}`, `none ${WATER} ${BOTTLE} 1`, "after pouring it in");
    }
}, { ticks: 1600 });

test("brewing coffee", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, PRESS);
    await t.wait(10);
    const heard = listen(t, player);
    const says = async (what, message) => {
        empty(player);
        heard();
        await touch(t, player, 0, 0, 2);
        t.equal(heard(), what, message);
    };
    /** Whoever has just taken a coffee can hold the button a moment longer, or wants to drink it. */
    const leavesCoffeeAlone = async (when) => {
        for (const roast of ROASTS) {
            t.hold(player, coffee(roast), 2);
            heard();
            const before = inside(t, 0, 0, 2);
            await use(t, player, 0, 0, 2);
            t.equal(`${heard()} ${inside(t, 0, 0, 2)} ${t.held(player)?.typeId} ${t.held(player)?.amount}`, ` ${before} ${coffee(roast)} 2`, `a coffee at a press that ${when}`);
        }
    };
    await says("empty", "what an empty one says");
    await leavesCoffeeAlone("is empty");
    t.hold(player, BERRIES, 3);
    await use(t, player, 0, 0, 2);
    t.equal(`${heard()} ${inside(t, 0, 0, 2)} ${t.held(player).amount}`, "berries none 0 3", "berries");
    t.hold(player, bean("dark"), 5);
    await use(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player).amount}`, "dark 0 4", "one bean");
    await says("one_bean", "what one with a bean says");
    t.hold(player, bean("mid"), 5);
    await use(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player).amount}`, "mid_dark 0 4", "two beans");
    await use(t, player, 0, 0, 2);
    t.equal(`${heard()} ${inside(t, 0, 0, 2)} ${t.held(player).amount}`, "no_water mid_dark 0 4", "a third bean");
    t.hold(player, potion("water"));
    await use(t, player, 0, 0, 2);
    const start = system.currentTick;
    t.equal(`${t.held(player).typeId} ${t.held(player).amount}`, `${BOTTLE} 1`, "the empty bottle");
    await says("brewing", "what it says while it brews");
    const steps = [];
    for (let i = 0; i < BREWING + 20 && inside(t, 0, 0, 2) !== `mid_dark ${READY}`; i++) {
        if (steps.at(-1)?.[0] !== inside(t, 0, 0, 2)) steps.push([inside(t, 0, 0, 2), system.currentTick - start]);
        if (i === 30) {
            t.hold(player, bean("light"), 2);
            player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(0, 0, 2), Direction.Up);
        }
        await t.wait(1);
    }
    t.log("steps", steps, "ready after", system.currentTick - start);
    t.equal(inside(t, 0, 0, 2), `mid_dark ${READY}`, "in the end");
    t.near(system.currentTick - start, BREWING, 15, "how long it took");
    player.stopInteracting();
    await t.wait(10);
    t.equal(t.carried(player, bean("light")), 2, "beans that went in while it brewed");
    await says("ready", "what it says when it is ready");
    await leavesCoffeeAlone("is ready");
    for (const stack of [new ItemStack(bean("light"), 2), potion("water")]) {
        t.hold(player, stack);
        await use(t, player, 0, 0, 2);
        t.equal(`${inside(t, 0, 0, 2)} ${t.held(player).typeId} ${t.held(player).amount} ${heard()}`, `mid_dark ${READY} ${stack.typeId} ${stack.amount} ready`, "when it is ready");
    }
    t.hold(player, BOTTLE, 3);
    await use(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player).typeId} ${t.held(player).amount} ${t.carried(player, coffee("mid"))}`, `none 0 ${BOTTLE} 2 1`, "taking the coffee");
    await use(t, player, 0, 0, 2);
    t.equal(`${heard()} ${t.held(player).amount}`, "empty 2", "a bottle at an empty press");
    // and the other way round
    container(player).clearAll();
    t.hold(player, potion("water"));
    await use(t, player, 0, 0, 2);
    await says("no_beans", "what one with water says");
    t.hold(player, potion("water"));
    await use(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player).typeId} ${heard()}`, `none ${WATER} ${POTION} no_beans`, "more water");
    t.hold(player, bean("light"), 2);
    await use(t, player, 0, 0, 2);
    await says("one_bean", "what one with water and a bean says");
    await t.wait(STEP * 2);
    t.equal(inside(t, 0, 0, 2), `light ${WATER}`, "it waits for the other bean");
    t.hold(player, bean("light"), 1);
    await use(t, player, 0, 0, 2);
    t.ok(!t.held(player), "the last bean is used up");
    await t.until(() => inside(t, 0, 0, 2) === `light_light ${READY}`, BREWING + 20, "the second coffee");
    t.hold(player, BOTTLE);
    await use(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player)?.typeId}`, `none 0 ${coffee("light")}`, "the last bottle turns into the coffee");
    heard();
    await use(t, player, 0, 0, 2);
    t.equal(`${heard()} ${t.held(player)?.typeId}`, ` ${coffee("light")}`, "whoever still holds the button");
}, { ticks: 1500 });

test("holding the button puts both beans in", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, PRESS);
    await t.wait(10);
    t.hold(player, bean("mid"), 5);
    player.lookAtBlock(t.at(0, 0, 2));
    await t.wait(4);
    player.startBuild();
    player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(0, 0, 2), Direction.Up);
    await t.wait(40);
    player.stopBuild();
    player.stopInteracting();
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player)?.amount}`, "mid_mid 0 3", "after holding for two seconds");
    // and whoever takes the coffee with the last bottle has it in the hand while the button is still down
    t.set(0, 0, 2, PRESS, press("mid_mid", READY));
    t.hold(player, BOTTLE);
    const heard = listen(t, player);
    await t.wait(10);
    heard();
    player.startBuild();
    player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(0, 0, 2), Direction.Up);
    await t.wait(20);
    player.stopBuild();
    player.stopInteracting();
    t.equal(`${inside(t, 0, 0, 2)} ${t.held(player)?.typeId} ${heard()}`, `none 0 ${coffee("mid")} `, "after holding the last bottle for a second");
});

test("all kinds of beans", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const places = [];
    for (const [i, first] of ROASTS.entries()) for (const [j, second] of ROASTS.entries()) places.push({ x: i * 2 - 2, z: j * 2 + 2, beans: [first, second], weaker: ROASTS[Math.min(i, j)] });
    for (const { x, z, beans } of places) {
        player.teleport(t.at(x + 0.5, 0, z - 0.5));
        t.set(x, 0, z, PRESS);
        for (const one of beans) {
            t.hold(player, bean(one));
            await use(t, player, x, 0, z);
        }
        t.hold(player, potion("water"));
        await use(t, player, x, 0, z);
    }
    await t.wait(BREWING + 10);
    for (const { x, z, beans, weaker } of places) {
        player.teleport(t.at(x + 0.5, 0, z - 0.5));
        t.hold(player, BOTTLE);
        await use(t, player, x, 0, z);
        t.equal(t.held(player)?.typeId, coffee(weaker), `out of ${beans}`);
    }
}, { ticks: 1800 });

test("taking beans back", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(0, 0, 2, PRESS, press("light_dark"));
    await t.wait(10);
    player.isSneaking = true;
    await touch(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${has(t, player)}`, "none 0 1/0/1", "both beans");
    container(player).clearAll();
    t.set(0, 0, 2, PRESS, press("mid", WATER));
    await touch(t, player, 0, 0, 2);
    t.equal(`${inside(t, 0, 0, 2)} ${has(t, player)}`, `none ${WATER} 0/1/0`, "the water stays");
    container(player).clearAll();
    for (const step of [3, READY]) {
        t.set(0, 0, 2, PRESS, press("mid_mid", step));
        await touch(t, player, 0, 0, 2);
        t.ok(inside(t, 0, 0, 2).startsWith("mid_mid"), `in step ${step}`);
        t.equal(has(t, player), "0/0/0", `out of step ${step}`);
    }
    // whoever sneaks with something uses the thing itself
    t.set(0, 0, 2, PRESS);
    for (const stack of [new ItemStack(bean("mid")), potion("water")]) {
        t.hold(player, stack);
        await use(t, player, 0, 0, 2);
        t.equal(`${inside(t, 0, 0, 2)} ${t.carried(player, stack.typeId)}`, "none 0 1", stack.typeId);
    }
    player.isSneaking = false;
});

test("two players at one press", async (t) => {
    const players = [t.player(-1, 0, 1), t.player(1, 0, 1)];
    t.set(0, 0, 2, PRESS, press("mid"));
    await t.wait(10);
    /** Both of them use it in the same tick. */
    const together = async (items) => {
        players.forEach((player, i) => {
            t.hold(player, items[i]);
            player.lookAtBlock(t.at(0, 0, 2));
        });
        await t.wait(8);
        players.forEach((player) => player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(0, 0, 2), Direction.Up));
        await t.wait(2);
        players.forEach((player) => player.stopInteracting());
        await t.wait(8);
    };
    const all = (type) => players.reduce((sum, player) => sum + t.carried(player, type), 0) + t.dropped(type);
    await together([bean("dark"), bean("dark")]);
    t.equal(`${inside(t, 0, 0, 2)} ${all(bean("dark"))}`, "mid_dark 0 1", "one place for two beans");
    players.forEach((player) => container(player).clearAll());
    await together([potion("water"), potion("water")]);
    t.equal(`${all(POTION)} ${all(BOTTLE)}`, "1 1", "two bottles of water");
    await t.until(() => inside(t, 0, 0, 2) === `mid_dark ${READY}`, BREWING + 20, "the coffee");
    players.forEach((player) => container(player).clearAll());
    await together([new ItemStack(BOTTLE), new ItemStack(BOTTLE)]);
    t.equal(`${inside(t, 0, 0, 2)} ${all(BOTTLE)} ${all(coffee("mid"))}`, "none 0 1 1", "one coffee for two");
});

test("no room in the inventory", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const stuff = () => { for (let i = 0; i < container(player).size; i++) if (i !== player.selectedSlotIndex) container(player).setItem(i, new ItemStack("minecraft:iron_sword")); };
    stuff();
    t.set(0, 0, 2, PRESS);
    t.hold(player, potion("water"));
    await use(t, player, 0, 0, 2);
    t.equal(`${t.held(player)?.typeId} ${t.dropped(BOTTLE)}`, `${BOTTLE} 0`, "the empty bottle stays in the hand");
    t.set(0, 0, 2, PRESS, press("dark_dark", READY));
    t.hold(player, BOTTLE, 2);
    await use(t, player, 0, 0, 2);
    t.equal(`${t.held(player)?.amount} ${t.dropped(coffee("dark"))} ${inside(t, 0, 0, 2)}`, "1 1 none 0", "the coffee falls down");
    t.set(0, 0, 2, PRESS, press("light_dark"));
    for (const item of t.entities("minecraft:item")) item.remove();
    empty(player);
    player.isSneaking = true;
    await touch(t, player, 0, 0, 2);
    player.isSneaking = false;
    t.equal(`${ROASTS.map((roast) => t.carried(player, bean(roast)) + t.dropped(bean(roast))).join("/")} ${inside(t, 0, 0, 2)}`, "1/0/1 none 0", "one of the beans falls down");
});

test("creative and adventure mode", async (t) => {
    const creative = t.player(0, 0, 0, { mode: GameMode.Creative }), adventurer = t.player(6, 0, 0, { mode: GameMode.Adventure });
    for (const x of [0, 6]) t.set(x, 0, 2, PRESS);
    await t.wait(10);
    for (const [player, x] of [[creative, 0], [adventurer, 6]]) for (const item of [bean("mid"), bean("mid"), potion("water")]) {
        t.hold(player, item);
        await use(t, player, x, 0, 2);
    }
    t.equal(t.held(creative)?.typeId, POTION, "the water of somebody in creative mode");
    t.equal(t.held(adventurer)?.typeId, BOTTLE, "the water of somebody in adventure mode");
    await t.wait(BREWING + 10);
    for (const [player, x] of [[creative, 0], [adventurer, 6]]) {
        t.hold(player, BOTTLE);
        await use(t, player, x, 0, 2);
        t.equal(t.carried(player, coffee("mid")), 1, `coffee for ${x ? "adventure" : "creative"} mode`);
    }
});

test("however a press goes, its beans stay", async (t) => {
    const player = t.player(0, 0, -6);
    await t.wait(10);
    const ways = {
        explosion: (x) => t.dimension.createExplosion(t.at(x + 0.5, 0.5, 0.5), 2, { breaksBlocks: true }),
        "setblock air": (x) => command(t, "setblock", x, 0, 0, "air"),
        "setblock destroy": (x) => command(t, "setblock", x, 0, 0, "air destroy"),
        "setblock stone": (x) => command(t, "setblock", x, 0, 0, "stone"),
        "fill air": (x) => command(t, "fill", x, 0, 0, `${Object.values(t.at(x, 1, 0)).join(" ")} air`),
        "fill destroy": (x) => command(t, "fill", x, 0, 0, `${Object.values(t.at(x, 1, 0)).join(" ")} air destroy`),
        "fill stone": (x) => command(t, "fill", x, 0, 0, `${Object.values(t.at(x, 1, 0)).join(" ")} stone`),
        "script air": (x) => t.set(x, 0, 0, "minecraft:air"),
        dynamite: async (x) => {
            const stick = t.dimension.spawnEntity(/** @type {any} */ (`${Q}dynamite`), t.at(x + 0.5, 3, 0.5));
            stick.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
            await t.until(() => !stick.isValid, 40, "the stick lands");
        },
        hand: async (x) => {
            player.teleport(t.at(x + 0.5, 0, -1.5));
            player.lookAtBlock(t.at(x, 0, 0));
            await t.wait(3);
            player.breakBlock(t.at(x, 0, 0), Direction.North);
            await t.until(() => t.block(x, 0, 0).typeId !== PRESS, 40, "it breaks");
        },
    };
    const results = [], wrong = [];
    for (const [beans, step, found] of /** @type {[string, number, string][]} */ ([["light_dark", 0, "1/0/1"], ["mid", WATER, "0/1/0"], ["mid_mid", 4, "0/2/0"], ["dark_dark", READY, "0/0/2"]])) {
        for (const [name, way] of Object.entries(ways)) {
            t.set(0, 0, 0, PRESS, press(beans, step));
            await t.wait(2);
            await way(0);
            await t.wait(4);
            const got = ROASTS.map((roast) => t.dropped(bean(roast)) + t.carried(player, bean(roast))).join("/");
            results.push(`${name} ${beans} ${step}: ${got}, ${t.dropped(PRESS) + t.carried(player, PRESS)} presses, ${inside(t, 0, 0, 0)}`);
            if (got !== found) wrong.push(results.at(-1));
            for (const item of t.entities("minecraft:item")) item.remove();
            container(player).clearAll();
            t.fill(0, 0, 0, 0, 1, 0, "minecraft:air");
            t.fill(-3, -1, -3, 3, -1, 3, "minecraft:grass_block");
            await t.wait(2);
        }
    }
    t.log(results);
    t.equal(wrong.join("; "), "", "beans that got lost or doubled");
}, { ticks: 2000 });

test("presses next to TNT", async (t) => {
    const places = [[1, 0], [-1, 0], [0, 1], [0, -1]];
    places.forEach(([x, z], i) => t.set(x, 0, z, PRESS, press("light_dark", [0, WATER, PRESSING, READY][i])));
    t.dimension.spawnEntity("minecraft:tnt", t.at(0.5, 0, 0.5));
    await t.until(() => places.every(([x, z]) => t.block(x, 0, z).typeId !== PRESS), 120, "they break");
    await t.wait(5);
    t.equal(`${t.dropped(PRESS)} ${lying(t)}`, "4 4/0/4", "presses and beans that are left");
});

test("a piston can't push a press", async (t) => {
    t.set(0, 0, 0, PRESS, press("dark_dark"));
    t.set(-1, 0, 0, "minecraft:piston", { facing_direction: 4 });
    t.set(-2, 0, 0, "minecraft:redstone_block");
    t.set(0, 0, 6, PRESS, press("dark_dark"));
    t.set(0, 2, 6, "minecraft:sticky_piston", { facing_direction: 0 });
    t.set(0, 3, 6, "minecraft:redstone_block");
    await t.wait(20);
    t.set(0, 3, 6, "minecraft:air");
    await t.wait(20);
    t.equal(`${inside(t, 0, 0, 0)} ${inside(t, 0, 0, 6)} ${lying(t)}`, "dark_dark 0 dark_dark 0 0/0/0", "beside the pistons");
});

// What is no full block has to behave like that
const LOW = [PRESS, PAN, METAL_PAN], WAYS = { north: [0, -1], east: [1, 0], south: [0, 1], west: [-1, 0] }, BACK = { north: "south", south: "north", east: "west", west: "east" };

test("a chest opens below a press and below a pan", async (t) => {
    const opens = await Promise.all(["minecraft:stone", ...LOW].map(async (type, i) => {
        const x = i * 6 - 9;
        // This kind gives power while somebody looks into it
        t.set(x, 0, 1, "minecraft:trapped_chest", { "minecraft:cardinal_direction": "north" });
        t.set(x, 1, 1, type);
        const player = t.player(x, 0, -1);
        await t.wait(10);
        player.lookAtBlock(t.at(x, 0, 1));
        await t.wait(6);
        player.interactWithBlock(t.at(x, 0, 1), Direction.North);
        let most = 0;
        for (let k = 0; k < 8; k++) {
            await t.wait(1);
            most = Math.max(most, t.block(x, 0, 1).getRedstonePower() ?? 0);
        }
        player.stopInteracting();
        return most > 0;
    }));
    t.equal(opens.join(), "false,true,true,true", "below stone, a press, a pan, and a pan with metal");
});

test("fences, panes, bars and walls don't reach out to a press or a pan", async (t) => {
    const types = ["oak_fence", "nether_brick_fence", "glass_pane", "iron_bars", "cobblestone_wall"], found = {};
    for (const [row, type] of ["minecraft:stone", ...LOW].entries()) {
        for (const [i, neighbor] of types.entries()) {
            const x = i * 5 - 10, z = row * 5 - 8;
            t.set(x, 0, z, type);
            for (const [dx, dz] of Object.values(WAYS)) t.set(x + dx, 0, z + dz, `minecraft:${neighbor}`);
        }
        await t.wait(4);
        for (const [i, neighbor] of types.entries()) {
            const x = i * 5 - 10, z = row * 5 - 8;
            (found[type] ??= []).push(`${neighbor} ${Object.entries(WAYS).filter(([way, [dx, dz]]) => {
                const states = t.block(x + dx, 0, z + dz).permutation.getAllStates();
                return !/** @type {any[]} */ ([undefined, false, "none"]).includes(states[`minecraft:connection_${BACK[way]}`] ?? states[`wall_connection_type_${BACK[way]}`]);
            }).length}`);
        }
    }
    t.log("how many of four hold on to:", found);
    t.equal(found["minecraft:stone"].join(), types.map((type) => `${type} 4`).join(), "at stone");
    for (const type of LOW) t.equal(found[type].join(), types.map((neighbor) => `${neighbor} 0`).join(), `at ${type}`);
});

test("nothing hangs on a press or a pan", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), tried = [];
    const listener = world.afterEvents.playerInteractWithBlock.subscribe((event) => void (event.player.name === player.name && tried.push(event.block.typeId)));
    t.cleanup.push(() => world.afterEvents.playerInteractWithBlock.unsubscribe(listener));
    player.isSneaking = true;
    await t.wait(10);
    const found = {};
    for (const type of ["minecraft:stone", ...LOW]) {
        for (const [face, [dx, dy, dz]] of Object.entries({ North: [0, 0, -1], Up: [0, 1, 0] })) {
            for (const thing of ["torch", "lever", "lantern", "stone_button", "rail", "ladder"]) {
                t.fill(-1, 0, 1, 1, 3, 3, "minecraft:air");
                t.set(0, 1, 2, type);
                t.hold(player, `minecraft:${thing}`);
                tried.length = 0;
                await use(t, player, 0, 1, 2, Direction[face]);
                const { isAir } = t.block(dx, 1 + dy, 2 + dz);
                (found[`${type} ${face}`] ??= []).push(`${thing} ${tried.length ? "tried" : "refused"} ${isAir ? "no" : "hangs"}`);
            }
        }
    }
    for (const [where, things] of Object.entries(found)) t.log(where, things);
    t.ok(found["minecraft:stone North"][0] === "torch tried hangs", "a torch on stone");
    for (const type of LOW) for (const face of ["North", "Up"]) t.ok(found[`${type} ${face}`].every((one) => one.endsWith("refused no")), `${type} ${face}: ${found[`${type} ${face}`]}`);
}, { ticks: 2400 });

test("a press that a command made goes on", async (t) => {
    t.set(0, 0, 0, PRESS, press("light_mid", 3));
    command(t, "setblock", 4, 0, 0, `${PRESS}["${Q}beans"="dark_dark","${Q}step"=6]`);
    t.set(8, 0, 0, PRESS, press("mid", WATER));
    await t.wait(5);
    command(t, "clone", 0, 0, 0, `${Object.values(t.at(0, 0, 0)).join(" ")} ${Object.values(t.at(0, 0, 4)).join(" ")}`);
    await t.wait(STEP * 6 + 10);
    t.equal([inside(t, 0, 0, 0), inside(t, 4, 0, 0), inside(t, 0, 0, 4), inside(t, 8, 0, 0)].join(), `light_mid ${READY},dark_dark ${READY},light_mid ${READY},mid ${WATER}`, "in the end");
});

test("brewing goes on when somebody comes back", async (t) => {
    const at = t.at(0, 0, 200), ring = `${at.x} ${at.y} ${at.z}`;
    const load = () => t.dimension.runCommand(`tickingarea add circle ${ring} 1 press true`);
    load();
    t.cleanup.push(() => t.dimension.runCommand("tickingarea remove press"));
    await t.until(() => t.dimension.isChunkLoaded(at), 200, "the land is there");
    const permutation = BlockPermutation.resolve(PRESS, press("mid_dark", WATER));
    t.dimension.getBlock(at).setPermutation(permutation);
    await t.wait(STEP + 10);
    const before = inside(t, 0, 0, 200);
    t.dimension.runCommand("tickingarea remove press");
    await t.until(() => !t.dimension.isChunkLoaded(at), 400, "the land is gone");
    await t.wait(40);
    load();
    await t.until(() => t.dimension.isChunkLoaded(at) && t.dimension.getBlock(at), 200, "the land is there again");
    t.log("before", before, "after", inside(t, 0, 0, 200));
    await t.until(() => inside(t, 0, 0, 200) === `mid_dark ${READY}`, BREWING + 20, "the coffee");
}, { ticks: 1400 });

restartTest("a press when the world is closed", async (t) => {
    await t.together();
    await t.wait(CLOSING - STEP * 2);
    t.set(0, 0, 2, PRESS, press("mid_dark", WATER));
    t.set(3, 0, 2, PRESS, press("light_light", READY));
    t.set(6, 0, 2, PRESS, press("dark"));
}, async (t) => {
    const before = inside(t, 0, 0, 2);
    t.log("right after the restart", before);
    t.ok(before.startsWith("mid_dark") && !before.endsWith(READY), "it is not ready yet");
    await t.until(() => inside(t, 0, 0, 2) === `mid_dark ${READY}`, BREWING + 20, "the coffee");
    t.equal(`${inside(t, 3, 0, 2)} ${inside(t, 6, 0, 2)}`, `light_light ${READY} dark 0`, "the others");
});
