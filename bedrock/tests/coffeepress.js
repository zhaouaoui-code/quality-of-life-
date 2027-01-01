import { BlockPermutation, Direction, GameMode, ItemStack, Potions, system } from "@minecraft/server";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const PRESS = `${Q}french_press`, PAN = `${Q}pan`, BERRIES = `${Q}coffee_berries`, BOTTLE = "minecraft:glass_bottle", POTION = "minecraft:potion";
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

test("experiment with water", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const water = potion("water"), rows = [];
    const say = (name, stack) => {
        let id;
        try { id = stack?.getComponent("minecraft:potion")?.potionEffectType.id; } catch (error) { id = String(error); }
        rows.push(`${name}: ${stack?.typeId} ${id} ${stack?.localizationKey} ${stack && water.isStackableWith(stack)} ${stack && stack.isStackableWith(water)} ${stack?.getTags()}`);
    };
    say("resolved", water);
    say("new", new ItemStack(POTION));
    for (const effect of ["awkward", "mundane", "thick", "nightvision"]) say(effect, potion(effect));
    for (let data = 0; data <= 46; data++) {
        empty(player);
        t.dimension.runCommand(`give "${player.name}" potion 1 ${data}`);
        await t.wait(1);
        say(`give ${data}`, t.held(player));
    }
    t.set(3, 0, 2, "minecraft:cauldron", { fill_level: 6, cauldron_liquid: "water" });
    t.hold(player, BOTTLE);
    await use(t, player, 3, 0, 2);
    say("cauldron", t.held(player));
    for (let x = -4; x <= -2; x++) for (let z = 1; z <= 3; z++) t.set(x, -1, z, "minecraft:water");
    await t.wait(5);
    t.hold(player, BOTTLE);
    player.teleport(t.at(-1.5, 0, 2.5));
    await t.wait(3);
    player.lookAtLocation(t.at(-2.5, -0.2, 2.5));
    await t.wait(5);
    player.useItemInSlot(player.selectedSlotIndex);
    await t.wait(5);
    say("lake", t.held(player));
    t.hold(player, BOTTLE);
    await t.wait(3);
    player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(-3, -1, 2), Direction.Up);
    await t.wait(5);
    say("lake block", t.held(player));
    const at = t.at(0, 0, -4);
    t.set(0, 0, -4, "minecraft:chest");
    t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container 0 potion 1 0`);
    say("chest", t.block(0, 0, -4).getComponent("minecraft:inventory").container.getItem(0));
    for (let i = 0; i < rows.length; i += 8) t.log(rows.slice(i, i + 8));
}, { ticks: 1600 });
