// Only for now: what the game does when a real player makes popcorn bags.
import { ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", RAW = `${Q}unpopped_popcorn_bag`, KERNELS = `${Q}corn_kernels`, BUTTER = `${Q}butter`, RAW_BUTTERED = `${Q}unpopped_buttered_popcorn_bag`;
function content(stack) {
    if (!stack) return "-";
    const container = stack.getComponent("minecraft:inventory")?.container;
    if (!container) return `${stack.typeId} x${stack.amount}`;
    const list = [];
    for (let i = 0; i < container.size; i++) { const s = container.getItem(i); if (s) list.push(`${s.typeId.split(":")[1]} x${s.amount}`); }
    return `${stack.typeId}(${list.join(", ")})`;
}
const filled = (type, ...stacks) => {
    const stack = new ItemStack(type);
    for (const one of stacks) stack.getComponent("minecraft:inventory").container.addItem(one);
    return stack;
};
const loot = () => [new ItemStack("minecraft:diamond", 7), new ItemStack("minecraft:apple", 5)];

test("a real player", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node client.js Crafter");
    const find = () => world.getAllPlayers().find((one) => one.name === "Crafter");
    await t.until(find, 3000, "joining");
    const p = find();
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
    world.afterEvents.playerInventoryItemChange.subscribe((e) => { if (e.player.name === "Crafter") log("inventory", `${e.slot}: ${content(e.beforeItemStack)} -> ${content(e.itemStack)}`); });
    world.afterEvents.playerCraftRecipe.subscribe((e) => log("the game says that this was made:", content(e.itemStack)));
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
    const scene = async (name, items, steps, expected) => {
        slots().clearAll();
        for (const e of t.entities("minecraft:item")) e.remove();
        for (const [slot, item] of Object.entries({ 20: new ItemStack(KERNELS, 8), ...items })) if (item) slots().setItem(Number(slot), item);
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
    const around = [0, 1, 2, 3, 5, 6, 7, 8];
    const into = (slot, from = 20) => ["move", { moves: [...around.map((n) => [from, `grid ${n}`, 1]), [slot, "grid 4", 1]] }];
    const back = (slot) => ["move", { moves: [["grid 4", slot, 1], ...around.map((n) => [`grid ${n}`, 20, 1])] }];
    const recipe = `${Q}unpopped_popcorn_bag_from_red_bundle`;
    const craft = (to) => ["craft", { recipe, makes: RAW, from: [...around, 4].map((n) => [`grid ${n}`, 1]), to }];
    const book = (slot, to) => ["craft", { recipe, makes: RAW, from: [[20, 1], [20, 1], [20, 1], [20, 1], [slot, 1], [20, 1], [20, 1], [20, 1], [20, 1]], to, auto: true }];
    const ALL = "apple 5, diamond 7", made = `${ALL}, unpopped_popcorn_bag 1`;
    const bags = (n = 1) => new ItemStack(RAW, n);
    await scene("to a slot", { 4: red() }, [into(4), craft(12)], made);
    await scene("to the cursor", { 4: red() }, [into(4), craft("cursor"), ["move", { moves: [["cursor", 11, 1]] }]], made);
    await scene("onto others", { 4: red(), 12: bags(3) }, [into(4), craft(12)], `${ALL}, unpopped_popcorn_bag 4`);
    await scene("out of the book", { 4: red() }, [book(4, 13)], made);
    await scene("out of the book into the same slot", { 4: red() }, [book(4, 4)], made);
    await scene("into the grid and back", { 4: red() }, [into(4), back(6)], `apple 5, corn_kernels 8, diamond 7, red_bundle 1`);
    await scene("two after each other", { 4: red(), 5: red(new ItemStack("minecraft:emerald", 2)), 20: new ItemStack(KERNELS, 16) }, [into(4), craft("cursor"), ["move", { moves: [["cursor", 12, 1]] }], into(5), craft(12)], `apple 5, diamond 7, emerald 2, unpopped_popcorn_bag 2`);
    await scene("an empty bundle", { 4: new ItemStack("minecraft:red_bundle") }, [into(4), craft(12)], "unpopped_popcorn_bag 1");
    await scene("butter on a bag, then a new one", { 4: red(), 6: bags(), 7: new ItemStack(BUTTER) }, [["move", { moves: [[6, "grid 0", 1], [7, "grid 1", 1]] }], ["craft", { recipe: `${Q}unpopped_buttered_popcorn_bag`, makes: RAW_BUTTERED, from: [["grid 0", 1], ["grid 1", 1]], to: 14 }], into(4), craft(12)],
        `${ALL}, unpopped_buttered_popcorn_bag 1, unpopped_popcorn_bag 1`);
    await scene("a milk bucket", { 4: new ItemStack("minecraft:milk_bucket"), 20: undefined }, [["move", { moves: [[4, "grid 4", 1]] }], ["craft", { recipe: `${Q}butter`, makes: BUTTER, from: [["grid 4", 1]], to: 12, count: 4, more: ["minecraft:bucket", 13] }]], "bucket 1, butter 4");
    const full = Object.fromEntries(Array.from({ length: 36 }, (_, i) => [i, new ItemStack("minecraft:stone", 64)]));
    await scene("without any free slot", { ...full, 4: red(), 20: new ItemStack(KERNELS, 8) }, [into(4), craft(20)], `${ALL}, stone 2176, unpopped_popcorn_bag 1`);
    t.set(1, 0, 1, "minecraft:crafter");
    await scene("at a crafter", { 4: red(), 5: new ItemStack("minecraft:red_bundle"), 20: undefined }, [[() => slots().setItem(5)], ["show"], [() => slots().setItem(4)], ["show"]], "");
    t.set(1, 0, 1, "minecraft:crafting_table");
    await scene("a bag into a bundle", { 4: red(), 6: bags(), 20: undefined }, [["bundle", { slot: 4 }], ["move", { moves: [[6, "in 2", 1]] }]], `${ALL}, red_bundle 1, unpopped_popcorn_bag 1`);
    t.equal(wrong.join("; "), "", "scenes");
    say("leave");
    await t.wait(20);
}, { ticks: 12000 });
