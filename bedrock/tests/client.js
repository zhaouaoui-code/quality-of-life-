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
    /** How many of everything there are, in the slots, on the cursor and on the ground, also in bundles and pouches. */
    const total = () => {
        const n = {};
        const add = (stack) => {
            if (!stack) return;
            n[stack.typeId.split(":")[1]] = (n[stack.typeId.split(":")[1]] ?? 0) + stack.amount;
            const inside = stack.getComponent("minecraft:inventory")?.container;
            for (let i = 0; inside && i < inside.size; i++) add(inside.getItem(i));
        };
        for (let i = 0; i < 36; i++) add(slots().getItem(i));
        add(p.getComponent("minecraft:cursor_inventory")?.item);
        for (const e of t.entities("minecraft:item")) add(e.getComponent("minecraft:item").itemStack);
        return Object.entries(n).sort().map(([k, v]) => `${k} ${v}`).join(", ");
    };
    const wrong = [];
    /** Gives a player some things, opens the table, lets them do something, and looks whether everything is there afterwards. */
    const scene = async (name, items, steps, expected) => {
        slots().clearAll();
        for (const e of t.entities("minecraft:item")) e.remove();
        for (const [slot, item] of Object.entries({ 20: new ItemStack("minecraft:iron_ingot", 4), ...items })) slots().setItem(Number(slot), item);
        await t.wait(8);
        tick = system.currentTick;
        t.log(`##### ${name}`);
        say("use", t.at(1, 0, 1));
        await t.wait(20);
        for (const [what, how] of steps) {
            if (typeof what === "function") what();
            else say(what, how);
            await t.wait(typeof what === "function" ? 30 : how?.moves ? how.moves.length * 4 + 6 : 10);
        }
        say("close");
        await t.wait(10);
        const now = total();
        t.log(now === expected ? "RIGHT" : "WRONG!", now, "|", everything(), "| ground", t.entities("minecraft:item").map((e) => content(e.getComponent("minecraft:item").itemStack)));
        if (now !== expected) wrong.push(`${name}: ${now} instead of ${expected}`);
    };
    const red = (...stacks) => filled("minecraft:red_bundle", ...(stacks.length ? stacks : loot()));
    const iron = [[20, "grid 1", 1], [20, "grid 3", 1], [20, "grid 5", 1], [20, "grid 7", 1]];
    const into = (slot) => ["move", { moves: [...iron, [slot, "grid 4", 1]] }];
    const back = (slot) => ["move", { moves: [["grid 4", slot, 1], ["grid 1", 20, 1], ["grid 3", 20, 1], ["grid 5", 20, 1], ["grid 7", 20, 1]] }];
    const taken = [["grid 1", 1], ["grid 3", 1], ["grid 5", 1], ["grid 7", 1], ["grid 4", 1]];
    const recipe = `${Q}shuriken_pouch_from_red_bundle`;
    const craft = (to) => ["craft", { recipe, from: taken, to }];
    const book = (slot, to) => ["craft", { recipe, from: [[20, 1], [20, 1], [slot, 1], [20, 1], [20, 1]], to, auto: true }];
    const ALL = "apple 5, diamond 7, obsidian_shuriken 3";
    const made = `${ALL}, shuriken_pouch 1`;
    const madeFull = `${ALL}, shuriken_pouch_filled 1`;
    const bundle = ["bundle", { slot: 4 }];
    const dirt = () => new ItemStack("minecraft:dirt", 3);
    const ALL4 = "apple 5, diamond 7, iron_ingot 4, obsidian_shuriken 3, red_bundle 1";
    const pouch = () => new ItemStack(`${Q}shuriken_pouch`);
    await scene("an old pouch in the bundle, which was in a slot before", { 6: pouch() }, [[() => slots().setItem(4, red(...loot(), slots().getItem(6)))], [() => slots().setItem(6)], bundle, into(4), craft(12)], `apple 5, diamond 7, obsidian_shuriken 3, shuriken_pouch 1, shuriken_pouch_filled 1`);
    const emerald = () => red(new ItemStack("minecraft:emerald", 2));
    const bookFrom = (ingots, slot, to) => ["craft", { recipe, from: [[ingots, 1], [ingots, 1], [slot, 1], [ingots, 1], [ingots, 1]], to, auto: true }];
    await scene("to the cursor", { 4: red() }, [into(4), craft("cursor"), ["move", { moves: [["cursor", 11, 1]] }]], made);
    await scene("to a slot", { 4: red() }, [into(4), craft(12)], madeFull);
    await scene("out of the book", { 4: red() }, [book(4, 13)], madeFull);
    await scene("out of the book into the same slot", { 4: red() }, [book(4, 4)], madeFull);
    await scene("into the grid and back", { 4: red() }, [into(4), back(6)], ALL4);
    await scene("one of two that are the same", { 4: red(), 5: red() }, [into(4), craft(12)], `apple 10, diamond 14, obsidian_shuriken 6, red_bundle 1, shuriken_pouch_filled 1`);
    await scene("out of a bundle in the grid", { 4: red(), 21: dirt() }, [bundle, into(4), ["move", { moves: [["in 1", 10, 5], ["in 0", "cursor", 7], ["cursor", 11, 7]] }], craft(12)], `apple 5, diamond 7, dirt 3, obsidian_shuriken 3, shuriken_pouch_filled 1`);
    await scene("out of a bundle on the cursor", { 4: red(), 21: dirt() }, [bundle, ["move", { moves: [...iron, [4, "cursor", 1], ["in 1", 10, 5], ["cursor", "grid 4", 1]] }], craft(12)], `apple 5, diamond 7, dirt 3, obsidian_shuriken 3, shuriken_pouch_filled 1`);
    await scene("a part, and one after the other", { 4: red(), 21: dirt() }, [bundle, into(4), ["move", { moves: [["in 1", 10, 2]] }], ["move", { moves: [["in 1", 11, 1]] }], craft("cursor"), ["move", { moves: [["cursor", 12, 1]] }]], `apple 5, diamond 7, dirt 3, obsidian_shuriken 3, shuriken_pouch 1`);
    await scene("an old pouch in the bundle", { 4: red(...loot(), pouch()) }, [into(4), craft(12)], `apple 5, diamond 7, obsidian_shuriken 3, shuriken_pouch 1, shuriken_pouch_filled 1`);
    await scene("an old pouch in the bundle, and back", { 4: red(...loot(), pouch()) }, [into(4), back(6)], `${ALL4}, shuriken_pouch 1`);
    await scene("an old pouch out of the bundle in the grid", { 6: pouch() }, [[() => slots().setItem(4, red(...loot(), slots().getItem(6)))], [() => slots().setItem(6)], bundle, into(4), ["move", { moves: [["in 3", 10, 1]] }], back(6)], `${ALL4}, shuriken_pouch 1`);
    await scene("a new pouch lies in the grid for a while", { 4: red(), 5: emerald(), 20: new ItemStack("minecraft:iron_ingot", 8) }, [into(4), craft("cursor"), ["move", { moves: [["cursor", "grid 0", 1], [5, "grid 4", 1]] }], ["move", { moves: [["grid 0", 12, 1], ["grid 4", 5, 1]] }]], `apple 5, diamond 7, emerald 2, iron_ingot 4, obsidian_shuriken 3, red_bundle 1, shuriken_pouch 1`);
    await scene("two after each other", { 4: red(), 5: emerald(), 20: new ItemStack("minecraft:iron_ingot", 8) }, [into(4), craft("cursor"), ["move", { moves: [["cursor", 12, 1]] }], into(5), craft(13)], `apple 5, diamond 7, emerald 2, obsidian_shuriken 3, shuriken_pouch 2`);
    await scene("the book while another bundle is in the grid", { 4: red(), 5: emerald(), 22: new ItemStack("minecraft:iron_ingot", 4) }, [into(4), bookFrom(22, 5, 13), back(4)], `${ALL4.replace("diamond 7", "diamond 7, emerald 2")}, shuriken_pouch 1`);
    await scene("swapped in the grid", { 4: red(), 5: emerald() }, [into(5), ["swap", { a: 4, b: "grid 4" }], craft(12)], `apple 5, diamond 7, emerald 2, obsidian_shuriken 3, red_bundle 1, shuriken_pouch_filled 1`);
    await scene("dropped out of the grid", { 4: red(), 5: emerald() }, [into(4), ["drop", { from: "grid 4", count: 1 }], ["move", { moves: [[5, "grid 4", 1]] }], craft(12)], `apple 5, diamond 7, emerald 2, obsidian_shuriken 3, red_bundle 1, shuriken_pouch 1`);
    await scene("iron in the bundle", { 4: red(new ItemStack("minecraft:iron_ingot", 9), new ItemStack("minecraft:diamond", 7)), 20: new ItemStack("minecraft:iron_ingot", 8) }, [into(4), craft(12)], `diamond 7, iron_ingot 13, shuriken_pouch 1`);
    await scene("iron out of the bundle in the grid", { 4: red(new ItemStack("minecraft:iron_ingot", 9), new ItemStack("minecraft:diamond", 7)), 20: new ItemStack("minecraft:iron_ingot", 8) }, [bundle, into(4), ["move", { moves: [["in 0", 10, 9]] }], craft(12)], `diamond 7, iron_ingot 13, shuriken_pouch 1`);
    await scene("a bundle in the bundle", { 4: red(new ItemStack("minecraft:diamond", 7), filled("minecraft:red_bundle", new ItemStack("minecraft:apple", 5), filled("minecraft:bundle", new ItemStack("minecraft:stick", 2)))) }, [into(4), craft(12)], `apple 5, bundle 1, diamond 7, red_bundle 1, shuriken_pouch 1, stick 2`);
    const full = Object.fromEntries(Array.from({ length: 36 }, (_, i) => [i, new ItemStack("minecraft:stone", 64)]));
    await scene("without any free slot", { ...full, 4: red(), 20: new ItemStack("minecraft:iron_ingot", 4) }, [into(4), craft(20)], `apple 5, diamond 7, obsidian_shuriken 3, shuriken_pouch_filled 1, stone 2176`);
    t.log("WRONG SCENES", wrong);

    const speed = () => p.getComponent("minecraft:movement");
    t.log("speed", speed().currentValue, speed().defaultValue, "water", p.getComponent("minecraft:underwater_movement")?.currentValue);
    const water = () => p.getComponent("minecraft:underwater_movement");
    world.afterEvents.playerSpawn.subscribe((e) => { if (e.initialSpawn && mine(e)) t.log("spawns with", e.player.getComponent("minecraft:movement").currentValue, e.player.getComponent("minecraft:underwater_movement")?.currentValue, e.player.getEffects().map((one) => `${one.typeId} ${one.amplifier}`)); });
    const again = async (name) => {
        t.log(`##### ${name}: leaves with`, speed().currentValue, water().currentValue, p.getDynamicPropertyIds());
        say("leave");
        await t.until(() => !find(), 200, "leaving");
        await t.wait(600);
        console.info("[RUN] cd tools/client && node client.js Crafter 2>&1");
        await t.until(find, 1000, "coming back");
        p = find();
        await t.wait(60);
        t.log("comes back with", speed().currentValue, water().currentValue, p.getEffects().map((one) => `${one.typeId} ${one.amplifier}`), t.relative(p.location));
    };
    say("leave");
    await t.wait(20);
}, { ticks: 12000 });
