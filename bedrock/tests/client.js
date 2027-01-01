// Only for now: what the game does when a real player crafts.
import { ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const isBundle = (s) => s?.typeId.endsWith("bundle") || s?.typeId.includes("pouch");
/** What is in an item that holds others. */
function content(stack) {
    if (!stack) return "-";
    try {
        const container = stack.getComponent("minecraft:inventory")?.container;
        if (!container) return `${stack.typeId} x${stack.amount}`;
        const list = [];
        for (let i = 0; i < container.size; i++) { const s = container.getItem(i); if (s) list.push(`${s.typeId.split(":")[1]} x${s.amount}`); }
        return `${stack.typeId}(${list.join(", ")})`;
    } catch (e) { return `${stack.typeId} unreadable: ${e}`; }
}
const filled = (type, ...stacks) => {
    const stack = new ItemStack(type);
    const container = stack.getComponent("minecraft:inventory").container;
    for (const one of stacks) container.addItem(one);
    return stack;
};
const loot = () => [new ItemStack("minecraft:diamond", 7), new ItemStack("minecraft:apple", 5), new ItemStack(`${Q}obsidian_shuriken`, 3)];

test("events of containers in items", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const slots = p.getComponent("minecraft:inventory").container;
    let held;
    const seen = [];
    world.afterEvents.playerInventoryItemChange.subscribe((e) => {
        if (e.player.id !== p.id) return;
        seen.push(`${e.slot}: ${content(e.beforeItemStack)} -> ${content(e.itemStack)}`);
        if (isBundle(e.beforeItemStack)) held = e.beforeItemStack;
    });
    world.afterEvents.playerInventoryItemChange.subscribe((e) => { if (e.player.id === p.id) seen.push(`with includeItems red_bundle: ${e.beforeItemStack?.typeId} -> ${e.itemStack?.typeId}`); }, { includeItems: ["minecraft:red_bundle"] });
    slots.setItem(3, filled("minecraft:red_bundle", ...loot()));
    await t.wait(3);
    slots.setItem(3, new ItemStack(`${Q}shuriken_pouch`));
    await t.wait(3);
    t.log("events", seen.splice(0));
    t.log("later still", content(held));
    await t.wait(40);
    t.log("much later", content(held));
    slots.setItem(4, filled("minecraft:bundle", ...loot()));
    await t.wait(2);
    slots.swapItems(4, 5, slots);
    await t.wait(2);
    slots.moveItem(5, 6, slots);
    await t.wait(2);
    t.log("moves", seen.splice(0));
});

test("a full bundle in a crafter", async (t) => {
    t.set(0, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    t.set(4, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const container = t.block(0, 0, 0).getComponent("minecraft:inventory")?.container;
    t.log("its container", container?.size, t.block(0, 0, 0).getComponents().map((c) => c.typeId));
    const at = t.at(0, 0, 0);
    for (const slot of [1, 3, 5, 7]) t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${slot} iron_ingot`);
    if (container) container.setItem(4, filled("minecraft:red_bundle", ...loot()));
    else {
        for (const slot of [0, 2, 6, 8]) t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${slot} stick`);
        t.set(0, 1, 0, "minecraft:hopper", { facing_direction: 0 });
        await t.wait(1);
        t.block(0, 1, 0).getComponent("minecraft:inventory").container.setItem(0, filled("minecraft:red_bundle", ...loot()));
        await t.wait(20);
        t.log("left in the hopper", content(t.block(0, 1, 0).getComponent("minecraft:inventory").container.getItem(0)));
        for (const slot of [0, 2, 6, 8]) t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${slot} air`);
    }
    await t.wait(3);
    t.set(1, 0, 0, "minecraft:redstone_block");
    await t.wait(40);
    t.log("what comes out", t.entities("minecraft:item").map((e) => content(e.getComponent("minecraft:item").itemStack)));
}, { ticks: 400 });

test("how shuriken are turned", async (t) => {
    for (const [name, dx, dy, dz] of [["south", 0, 0, 9], ["north", 0, 0, -9], ["east", 9, 0, 0], ["west", -9, 0, 0], ["up east", 6, 6, 0], ["down south", 0, -1.5, 3]]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(`${Q}obsidian_shuriken`, 2), 0, true);
        const head = p.getHeadLocation();
        p.lookAtLocation({ x: head.x + dx, y: head.y + dy, z: head.z + dz });
        await t.wait(4);
        p.useItemInSlot(0);
        await t.wait(2);
        const [one] = t.entities(`${Q}obsidian_shuriken`);
        t.log(name, one?.getRotation(), one?.getVelocity(), "the player", p.getRotation());
        for (const e of t.entities(`${Q}obsidian_shuriken`)) e.remove();
        p.disconnect();
        await t.wait(4);
    }
});

test("recipes that get unlocked", async (t) => {
    const knows = (p, recipe) => { try { return t.dimension.runCommand(`recipe take "${p.name}" ${recipe}`).successCount; } catch (e) { return String(e).slice(0, 120); } };
    for (const [item, recipes] of [["minecraft:iron_ingot", ["shuriken_pouch", "shuriken_pouch_from_red_bundle"]], ["minecraft:red_bundle", ["shuriken_pouch_from_red_bundle", "shuriken_pouch"]], ["minecraft:blaze_rod", ["liquid_aether", "liquid_aether_mix_1"]], [`${Q}wave_rod`, ["liquid_aether"]], ["minecraft:totem_of_undying", ["liquid_aether"]]]) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        const before = recipes.map((r) => knows(p, Q + r));
        p.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(item));
        await t.wait(10);
        t.log(item, "before", before, "after", recipes.map((r) => knows(p, Q + r)));
        p.disconnect();
        await t.wait(3);
    }
});

test("a real player", async (t) => {
    const folder = "tools/client";
    console.info(`[RUN] cd ${folder} && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node client.js Crafter`);
    const find = () => world.getAllPlayers().find((one) => one.name === "Crafter");
    await t.until(find, 3000, "joining");
    let p = find();
    t.log("joined", p.location);
    await t.wait(40);
    p.teleport(t.at(0.5, 0, 0.5));
    await t.wait(60);
    t.set(1, 0, 1, "minecraft:crafting_table");
    await t.wait(10);
    const say = (what, how) => p.sendMessage(`DO ${what} ${how ? JSON.stringify(how) : ""}`);
    let tick = 0;
    const log = (...parts) => t.log(`+${system.currentTick - tick}`, ...parts);
    const slots = () => p.getComponent("minecraft:inventory").container;
    const everything = () => { const all = []; for (let i = 0; i < 36; i++) { const s = slots().getItem(i); if (s) all.push(`${i}: ${content(s)}`); } return `${all.join(" | ")} cursor: ${content(p.getComponent("minecraft:cursor_inventory")?.item)}`; };
    const mine = (e) => e.player.name === "Crafter";
    world.afterEvents.playerInventoryItemChange.subscribe((e) => { if (mine(e)) log("inventory", `${e.inventoryType} ${e.slot}: ${content(e.beforeItemStack)} -> ${content(e.itemStack)}`); });
    const gone = [];
    world.afterEvents.playerInventoryItemChange.subscribe((e) => { if (mine(e) && isBundle(e.beforeItemStack)) gone.push(e.beforeItemStack); });
    world.afterEvents.playerCraftRecipe.subscribe((e) => { if (mine(e)) log("CRAFT", content(e.itemStack), e.block?.typeId, "then has", everything(), "and the bundles that are gone hold", gone.map(content)); });
    world.afterEvents.playerCursorItemGrab?.subscribe((e) => { if (mine(e)) log("grab", content(e.item)); });
    world.afterEvents.playerCursorItemRelease?.subscribe((e) => { if (mine(e)) log("release", content(e.item)); });
    world.afterEvents.entityItemDrop?.subscribe((e) => log("drops", e.entity.typeId, e.items?.map((i) => content(i.getComponent("minecraft:item")?.itemStack))));
    world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (mine(e)) log("uses", e.block.typeId); });
    const ready = async (bundle) => {
        t.log("held before", gone.splice(0).map(content));
        slots().clearAll();
        slots().setItem(4, bundle);
        slots().setItem(20, new ItemStack("minecraft:iron_ingot", 4));
        await t.wait(10);
        tick = system.currentTick;
        say("use", t.at(1, 0, 1));
        await t.wait(20);
    };
    const grid = { moves: [[20, "grid 1", 1], [20, "grid 3", 1], [20, "grid 5", 1], [20, "grid 7", 1], [4, "grid 4", 1]] };
    const taken = [["grid 1", 1], ["grid 3", 1], ["grid 5", 1], ["grid 7", 1], ["grid 4", 1]];
    const recipe = `${Q}shuriken_pouch_from_red_bundle`;
    await ready(filled("minecraft:red_bundle", ...loot()));
    say("show");
    say("move", grid);
    await t.wait(40);
    t.log("grid to the cursor");
    say("craft", { recipe, from: taken, to: "cursor" });
    await t.wait(20);
    say("move", { moves: [["cursor", 11, 1]] });
    await t.wait(20);
    say("close");
    await t.wait(20);
    t.log("in the end", everything(), "on the ground", t.entities("minecraft:item").map((e) => content(e.getComponent("minecraft:item").itemStack)));

    await ready(filled("minecraft:red_bundle", ...loot()));
    say("move", grid);
    await t.wait(40);
    t.log("grid to the inventory at once");
    say("craft", { recipe, from: taken, to: 12 });
    await t.wait(20);
    say("close");
    await t.wait(20);
    t.log("in the end", everything());

    await ready(filled("minecraft:red_bundle", ...loot()));
    t.log("from the recipe book to the inventory");
    say("craft", { recipe, from: [[20, 4], [4, 1]], to: 13, auto: true });
    await t.wait(20);
    say("close");
    await t.wait(20);
    t.log("in the end", everything());

    await ready(filled("minecraft:red_bundle", ...loot()));
    t.log("from the recipe book into the slot of the bundle");
    say("craft", { recipe, from: [[20, 4], [4, 1]], to: 4, auto: true });
    await t.wait(20);
    say("close");
    await t.wait(20);
    t.log("in the end", everything());

    await ready(filled("minecraft:red_bundle", ...loot()));
    t.log("a bundle that is only put into the grid, and the table closed");
    say("move", grid);
    await t.wait(40);
    say("move", { moves: [["grid 4", 6, 1], ["grid 1", 20, 1], ["grid 3", 20, 1], ["grid 5", 20, 1], ["grid 7", 20, 1]] });
    await t.wait(20);
    say("close");
    await t.wait(20);
    t.log("in the end", everything());

    await ready(filled("minecraft:red_bundle", ...loot()));
    t.log("its contents are taken while it is in the grid");
    say("move", grid);
    await t.wait(40);
    const last = gone[gone.length - 1];
    last.getComponent("minecraft:inventory").container.clearAll();
    t.log("now", content(last));
    say("move", { moves: [["grid 4", 6, 1], ["grid 1", 20, 1], ["grid 3", 20, 1], ["grid 5", 20, 1], ["grid 7", 20, 1]] });
    await t.wait(20);
    say("close");
    await t.wait(10);
    t.log("back again", everything());

    await ready(filled("minecraft:red_bundle", new ItemStack("minecraft:diamond", 7), filled("minecraft:blue_bundle", new ItemStack("minecraft:apple", 5), filled("minecraft:bundle", new ItemStack("minecraft:stick", 2)))));
    t.log("a bundle in a bundle");
    say("move", grid);
    await t.wait(40);
    say("craft", { recipe, from: taken, to: 16 });
    await t.wait(20);
    say("close");
    await t.wait(10);
    const used = gone.findLast((one) => one.typeId === "minecraft:red_bundle");
    const inUsed = used.getComponent("minecraft:inventory").container;
    const stacks = [];
    for (let i = 0; i < inUsed.size; i++) if (inUsed.getItem(i)) stacks.push(inUsed.getItem(i));
    t.log("in it", stacks.map(content), "the inner one", stacks.map((one) => one.typeId === "minecraft:blue_bundle" ? content(one.getComponent("minecraft:inventory").container.getItem(1)) : ""));
    inUsed.clearAll();
    t.log("after clearing", stacks.map(content));
    for (const one of stacks) slots().addItem(one);
    await t.wait(5);
    t.log("given back", everything());
    const blue = slots().getItem(slots().find?.(new ItemStack("minecraft:blue_bundle")) ?? 1);
    for (let i = 0; i < 36; i++) { const one = slots().getItem(i); if (one?.typeId === "minecraft:blue_bundle") t.log("the inner one", content(one.getComponent("minecraft:inventory").container.getItem(0)), content(one.getComponent("minecraft:inventory").container.getItem(1))); }
    const pouch = slots().getItem(16);
    pouch.getComponent("minecraft:inventory").container.addItem(new ItemStack(`${Q}obsidian_shuriken`, 2));
    await t.wait(3);
    t.log("put into the pouch without setting it", everything());

    t.log("taken from a bundle in a chest");
    slots().clearAll();
    await t.wait(2);
    gone.length = 0;
    t.set(3, 0, 3, "minecraft:chest");
    slots().setItem(4, filled("minecraft:red_bundle", ...loot()));
    await t.wait(3);
    slots().moveItem(4, 0, t.block(3, 0, 3).getComponent("minecraft:inventory").container);
    await t.wait(3);
    const inChest = () => content(t.block(3, 0, 3).getComponent("minecraft:inventory").container.getItem(0));
    t.log("chest", inChest(), "gone", gone.map(content));
    gone[gone.length - 1].getComponent("minecraft:inventory").container.clearAll();
    t.log("chest", inChest(), "gone", gone.map(content));

    await ready(filled("minecraft:red_bundle", ...loot()));
    t.log("with the cursor, and back");
    say("move", { moves: [[4, "cursor", 1], ["cursor", 7, 1], [7, "cursor", 1]] });
    await t.wait(10);
    t.log(everything());
    say("move", { moves: [["cursor", 4, 1]] });
    await t.wait(10);
    t.log("dropping");
    say("drop", { from: 4, count: 1 });
    await t.wait(20);

    const speed = () => p.getComponent("minecraft:movement");
    t.log("speed", speed().currentValue, speed().defaultValue, "water", p.getComponent("minecraft:underwater_movement")?.currentValue);
    speed().setCurrentValue(0.17);
    p.getComponent("minecraft:underwater_movement")?.setCurrentValue(0.09);
    p.addEffect("speed", 20000, { amplifier: 1 });
    await t.wait(20);
    t.log("with the potion", speed().currentValue);
    world.afterEvents.playerSpawn.subscribe((e) => { if (e.initialSpawn && mine(e)) t.log("spawns with", e.player.getComponent("minecraft:movement").currentValue, e.player.getComponent("minecraft:underwater_movement")?.currentValue, e.player.getEffects().map((one) => one.typeId)); });
    say("leave");
    await t.until(() => !find(), 200, "leaving");
    await t.wait(700);
    console.info("[RUN] cd tools/client && node client.js Crafter");
    await t.until(find, 1000, "coming back");
    await t.wait(40);
    p = find();
    t.log("again", speed().currentValue, p.getComponent("minecraft:underwater_movement")?.currentValue, p.getEffects().map((one) => `${one.typeId} ${one.amplifier}`), p.location);
    say("leave");
    await t.wait(20);
}, { ticks: 8000 });
