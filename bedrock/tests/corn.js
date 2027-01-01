import { Direction, EnchantmentType, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const CORN = `${Q}corn`, KERNELS = `${Q}corn_kernels`, BUTTER = `${Q}butter`, CROP = `${Q}corn_crop`, STALKS = `${Q}corn_stalks`;
const RAW = `${Q}unpopped_popcorn_bag`, BAG = `${Q}popcorn_bag`, RAW_BUTTERED = `${Q}unpopped_buttered_popcorn_bag`, BUTTERED = `${Q}buttered_popcorn_bag`;
const MILK = `${M}milk_bucket`, BUNDLE = `${M}bundle`;
const WAYS = { north: [0, -1], east: [1, 0], south: [0, 1], west: [-1, 0] };

const container = (holder) => holder.getComponent("minecraft:inventory").container;
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);
const need = (player, name) => player.getComponent(`minecraft:player.${name}`);
const sweep = (t) => t.entities("minecraft:item").forEach((item) => item.remove());
/** All items around here, as one text. */
const lying = (t, distance = 40) => Object.entries(t.entities("minecraft:item", distance).map((item) => item.getComponent("minecraft:item").itemStack).reduce((all, stack) => ({ ...all, [stack.typeId]: (all[stack.typeId] ?? 0) + stack.amount }), {})).sort().map(([type, amount]) => `${amount} ${type}`).join(", ");

/** Lets a player look a way and use what is in a hand on the side of a block. */
async function put(t, player, item, [x, y, z], face = Direction.Up, way = "south", height = 1) {
    player.setItem(typeof item === "string" ? new ItemStack(item, 16) : item, 0, true);
    const eyes = player.getHeadLocation(), [dx, dz] = WAYS[way];
    player.lookAtLocation({ x: eyes.x + dx * 8, y: eyes.y, z: eyes.z + dz * 8 });
    await t.wait(4);
    let used = false;
    for (let i = 0; i < 10 && !used; i++) {
        used = player.useItemInSlotOnBlock(0, t.at(x, y, z), face, { x: 0.5, y: height, z: 0.5 });
        await t.wait(1);
    }
    player.stopInteracting();
    await t.wait(5);
    return used;
}
/** Breaks a block and says how many ticks that took. */
async function mine(t, player, x, y, z, limit = 100) {
    const type = t.block(x, y, z).typeId;
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    const start = system.currentTick;
    player.breakBlock(t.at(x, y, z), Direction.Up);
    await t.until(() => t.block(x, y, z).typeId !== type, limit, `${type} breaks`);
    player.stopBreakingBlock();
    return system.currentTick - start;
}
function enchanted(item, ...enchantments) {
    const stack = new ItemStack(item);
    for (const [type, level] of enchantments) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(type), level });
    return stack;
}
function filled(type, ...stacks) {
    const stack = new ItemStack(type);
    for (const one of stacks) container(stack).addItem(one);
    return stack;
}

/** Puts things into a crafter and lets it work. */
async function craft(t, x, z, things) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const slots = container(t.block(x, 0, z));
    things.forEach((thing, i) => thing && slots.setItem(i, typeof thing === "string" ? new ItemStack(thing) : thing));
    await t.wait(2);
    t.set(x, 1, z, "minecraft:redstone_block");
    const items = () => t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    for (let i = 0; i < 60 && !items().length; i++) await t.wait(1);
    await t.wait(3);
    const made = items().map((entity) => entity.getComponent("minecraft:item").itemStack).map((stack) => `${stack.amount} ${stack.typeId}`).sort().join(", ");
    const left = Array.from({ length: 9 }, (_, i) => slots.getItem(i)).filter(Boolean).map((stack) => `${stack.amount} ${stack.typeId}`).join(", ");
    for (const entity of items()) entity.remove();
    t.set(x, 1, z, "minecraft:air");
    t.set(x, 0, z, "minecraft:air");
    return `${made || "nothing"}${left && ` and ${left} stays`}`;
}

// ---- the things

test("recipes of corn", async (t) => {
    const around = (bundle) => Array.from({ length: 9 }, (_, i) => (i === 4 ? bundle : KERNELS));
    const wanted = {
        kernels: [[CORN], `12 ${KERNELS}`], butter: [[null, null, MILK], `1 ${M}bucket, 4 ${BUTTER}`], bag: [around(BUNDLE), `1 ${RAW}`], "bag of a red bundle": [around(`${M}red_bundle`), `1 ${RAW}`],
        "bag of a light gray bundle": [around(`${M}light_gray_bundle`), `1 ${RAW}`], "butter on an unpopped bag": [[RAW, BUTTER], `1 ${RAW_BUTTERED}`], "butter on a popped bag": [[null, BUTTER, null, null, BAG], `1 ${BUTTERED}`],
        "seven kernels": [around(BUNDLE).slice(0, 8), `nothing and ${Array(4).fill(`1 ${KERNELS}`).join(", ")}, 1 ${BUNDLE}, ${Array(3).fill(`1 ${KERNELS}`).join(", ")} stays`],
    };
    const wrong = [], names = Object.keys(wanted);
    for (let i = 0; i < names.length; i += 6) {
        await Promise.all(names.slice(i, i + 6).map(async (name, k) => {
            const made = await craft(t, k * 5 - 12, 0, wanted[name][0]);
            if (made !== wanted[name][1]) wrong.push(`${name}: ${made}`);
        }));
    }
    t.equal(wrong.join("; "), "", "recipes");
}, { ticks: 800 });

test("what a crafter does with a full bundle", async (t) => {
    const things = Array.from({ length: 9 }, (_, i) => (i === 4 ? filled(BUNDLE, new ItemStack("minecraft:diamond", 7)) : KERNELS));
    t.log("full bundle in a crafter:", await craft(t, 0, 0, things));
    t.log("full bundle in a crafter of the game, which dyes it:", await craft(t, 0, 0, [filled(BUNDLE, new ItemStack("minecraft:diamond", 7)), "minecraft:red_dye"]));
});

test("popcorn out of a furnace, a smoker and a campfire", async (t) => {
    const places = [[RAW, BAG], [RAW_BUTTERED, BUTTERED]].flatMap(([from, to], i) => [["furnace", 200], ["smoker", 100]].map(([type, ticks], k) => ({ from, to, type, ticks, x: i * 6 + k * 3 - 6 })));
    for (const { from, type, x } of places) {
        t.set(x, 0, 0, M + type);
        const slots = container(t.block(x, 0, 0));
        slots.setItem(0, new ItemStack(from, 2));
        slots.setItem(1, new ItemStack("minecraft:coal"));
    }
    t.set(0, 0, 6, "minecraft:blast_furnace");
    container(t.block(0, 0, 6)).setItem(0, new ItemStack(RAW));
    container(t.block(0, 0, 6)).setItem(1, new ItemStack("minecraft:coal"));
    const start = system.currentTick, took = {};
    while (system.currentTick - start < 450) {
        for (const { to, type, x } of places) {
            const made = container(t.block(x, 0, 0)).getItem(2);
            if (made?.typeId === to) took[`${type} ${to} ${made.amount}`] ??= system.currentTick - start;
        }
        await t.wait(1);
    }
    for (const { to, type, ticks } of places) for (const n of [1, 2]) t.near(took[`${type} ${to} ${n}`] ?? NaN, ticks * n, 6, `ticks of the ${type} for ${n} ${to}`);
    t.ok(!container(t.block(0, 0, 6)).getItem(2), "a blast furnace makes no popcorn");
    const player = t.player(0, 0, -3);
    await t.wait(5);
    for (const [x, type] of [[-1, "campfire"], [1, "soul_campfire"]]) {
        t.set(x, 0, -5, M + type);
        await put(t, player, new ItemStack(x < 0 ? RAW : RAW_BUTTERED, 2), [x, 0, -5], Direction.Up, "north");
    }
    t.equal(container(player).getItem(0)?.amount, 1, "bags that are left after one lies on a campfire");
    await t.until(() => t.dropped(BAG) + t.dropped(BUTTERED) >= 2, 700, "popcorn on a campfire");
    t.equal(`${t.dropped(BAG)} ${t.dropped(BUTTERED)}`, "1 1", "bags off the campfires");
}, { ticks: 1500 });

test("hoppers feed a furnace with bags and take them out", async (t) => {
    t.set(0, 0, 0, "minecraft:hopper");
    t.set(0, 1, 0, "minecraft:furnace");
    t.set(0, 2, 0, "minecraft:hopper");
    t.set(1, 1, 0, "minecraft:hopper", { facing_direction: 4 });
    container(t.block(1, 1, 0)).setItem(0, new ItemStack("minecraft:coal"));
    container(t.block(0, 2, 0)).setItem(0, new ItemStack(RAW, 2));
    await t.until(() => container(t.block(0, 0, 0)).getItem(0)?.amount === 2, 500, "two bags in the lower hopper");
    t.equal(container(t.block(0, 0, 0)).getItem(0).typeId, BAG, "what comes out");
});

test("eating", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const eat = async () => { player.useItemInSlot(0); await t.wait(40); player.stopUsingItem(); await t.wait(5); };
    const wanted = { [CORN]: [2, 2.4], [BUTTER]: [1, 1.2], [BAG]: [4, 2.4], [BUTTERED]: [6, 7.2] };
    for (const [type, [hunger, saturation]] of Object.entries(wanted)) {
        container(player).clearAll();
        need(player, "hunger").setCurrentValue(8);
        need(player, "saturation").setCurrentValue(0);
        need(player, "exhaustion").setCurrentValue(0);
        t.hold(player, type, 3);
        await t.wait(3);
        await eat();
        t.equal(need(player, "hunger").currentValue, 8 + hunger, `hunger after ${type}`);
        t.near(need(player, "saturation").currentValue, saturation, 0.3, `saturation after ${type}`);
        t.equal(`${t.carried(player, type)} ${t.carried(player, BUNDLE)}`, `2 ${type.endsWith("bag") ? 1 : 0}`, `what is left of 3 ${type}, and bundles`);
    }
    // The last one leaves the bundle in the hand, and it is one that works
    t.hold(player, BAG, 1);
    need(player, "hunger").setCurrentValue(8);
    container(player).setItem(1);
    await eat();
    t.equal(t.held(player)?.typeId, BUNDLE, "what is in the hand after the last bag");
    const bundle = t.held(player);
    container(bundle).addItem(new ItemStack("minecraft:diamond", 3));
    t.equal(container(bundle).getItem(0)?.amount, 3, "diamonds in that bundle");
    // No room
    container(player).clearAll();
    for (let i = 1; i < 36; i++) container(player).setItem(i, new ItemStack("minecraft:stone", 64));
    t.hold(player, BUTTERED, 2);
    need(player, "hunger").setCurrentValue(8);
    await eat();
    await t.wait(10);
    t.equal(`${t.carried(player, BUTTERED)} ${t.dropped(BUNDLE)}`, "1 1", "bags that are left without room, and bundles on the ground");
    // Nobody eats the unpopped ones, or kernels
    for (const type of [RAW, RAW_BUTTERED, KERNELS]) {
        t.hold(player, type, 2);
        need(player, "hunger").setCurrentValue(8);
        await eat();
        t.equal(`${need(player, "hunger").currentValue} ${t.carried(player, type)}`, "8 2", `hunger and what is left after trying to eat ${type}`);
    }
    // In creative mode nothing is used up, and no bundle comes out of nowhere
    player.setGameMode(GameMode.Creative);
    container(player).clearAll();
    t.hold(player, BAG, 2);
    await eat();
    t.equal(`${t.carried(player, BAG)} ${t.carried(player, BUNDLE)}`, "2 0", "bags and bundles in creative mode");
}, { ticks: 1200 });

test("corn and kernels in a composter", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const seen = {};
    for (const [type, tries] of [[KERNELS, 40], [CORN, 40], [STALKS, 10]]) {
        let rose = 0;
        for (let i = 0; i < tries; i++) {
            // The first one always counts
            t.set(0, 0, 2, "minecraft:composter", { composter_fill_level: 1 });
            await put(t, player, new ItemStack(type, 2), [0, 0, 2]);
            t.equal(container(player).getItem(0)?.amount, 1, `${type} is used up`);
            if (t.block(0, 0, 2).permutation.getState("composter_fill_level") > 1) rose++;
        }
        seen[type] = rose / tries;
    }
    t.log("chances in the composter", seen);
    t.near(seen[KERNELS], 0.3, 0.25, "kernels");
    t.near(seen[CORN], 0.65, 0.25, "corn");
}, { ticks: 2500 });

// ---- the crafting table

test("an unpopped bag doesn't fit into a bundle, the others do", async (t) => {
    const made = [RAW, BAG, RAW_BUTTERED, BUTTERED, CORN].map((type) => {
        const bundle = new ItemStack(BUNDLE);
        try { container(bundle).addItem(new ItemStack(type)); } catch { return "no"; }
        return container(bundle).getItem(0) ? "yes" : "no";
    });
    t.equal(made.join(), "no,yes,yes,yes,yes", "what fits");
});

test("whoever makes a popcorn bag gets back what was in the bundle", async (t) => {
    const p = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:crafting_table");
    t.set(1, 0, 2, "minecraft:barrel");
    await t.wait(5);
    const slots = container(p);
    const red = (...more) => filled(`${M}red_bundle`, new ItemStack("minecraft:diamond", 7), new ItemStack("minecraft:apple", 5), ...more);
    /** How many there are of everything that somebody has or that lies around, also in bundles, but without what is in the hand. */
    const everything = () => {
        const n = {};
        const add = (stack) => {
            if (!stack) return;
            const type = stack.typeId.split(":")[1];
            n[type] = (n[type] ?? 0) + stack.amount;
            const inside = stack.getComponent("minecraft:inventory")?.container;
            for (let i = 0; i < (inside?.size ?? 0); i++) add(inside.getItem(i));
        };
        for (let i = 1; i < slots.size; i++) add(slots.getItem(i));
        for (const item of t.entities("minecraft:item", 10)) add(item.getComponent("minecraft:item").itemStack);
        return Object.entries(n).sort().map(([type, amount]) => `${type} ${amount}`).join(", ");
    };
    const use = async (x) => {
        p.lookAtBlock(t.at(x, 0, 2));
        await t.wait(8);
        p.selectedSlotIndex = 0;
        t.ok(p.useItemInSlotOnBlock(0, t.at(x, 0, 2), Direction.North), "can be used");
        p.stopUsingItem();
        await t.wait(3);
    };
    const wrong = [];
    /** A simulated player can't craft. So the slots change here in the same way as they did when a real player crafted. */
    const scene = async (name, expected, steps, given = {}) => {
        slots.setItem(0, new ItemStack("minecraft:feather"));
        await use(1);
        slots.clearAll();
        sweep(t);
        slots.setItem(0, new ItemStack("minecraft:feather"));
        slots.setItem(4, red());
        slots.setItem(20, new ItemStack(KERNELS, 8));
        for (const [slot, item] of Object.entries(given)) slots.setItem(Number(slot), item);
        await t.wait(3);
        await use(0);
        for (const step of steps) {
            await step();
            await t.wait(3);
        }
        const now = everything();
        if (now !== expected) wrong.push(`${name}: ${now} instead of ${expected}`);
    };
    const into = () => { slots.setItem(4); slots.setItem(20); };
    const bags = (amount = 1) => new ItemStack(RAW, amount);
    const IN_IT = "apple 5, diamond 7";
    await scene("into the grid, and the bag into a slot", `${IN_IT}, unpopped_popcorn_bag 1`, [into, () => slots.setItem(12, bags())]);
    await scene("out of the recipe book", `${IN_IT}, unpopped_popcorn_bag 1`, [() => { into(); slots.setItem(12, bags()); }]);
    await scene("onto bags that are there already", `${IN_IT}, unpopped_popcorn_bag 4`, [into, () => slots.setItem(12, bags(4))], { 12: bags(3) });
    await scene("no bundle", "apple 5, diamond 7, red_bundle 1, unpopped_popcorn_bag 1", [into, () => slots.setItem(6, red()), () => slots.setItem(12, bags())]);
    await scene("an empty bundle", "unpopped_popcorn_bag 1", [into, () => slots.setItem(12, bags())], { 4: new ItemStack(BUNDLE) });
    await scene("one after the other", "apple 10, diamond 14, unpopped_popcorn_bag 2", [into, () => slots.setItem(12, bags()), () => slots.setItem(5), () => slots.setItem(12, bags(2))], { 5: red() });
    await scene("a bag in the grid and back", "apple 5, corn_kernels 8, diamond 7, red_bundle 1, unpopped_popcorn_bag 2", [() => slots.setItem(12), () => slots.setItem(13, bags(2))], { 12: bags(2) });
    await scene("bags and a full bundle in the grid and back", "apple 5, corn_kernels 8, diamond 7, red_bundle 1, unpopped_popcorn_bag 2", [() => slots.setItem(4), () => slots.setItem(12), () => slots.setItem(13, bags(2)), () => slots.setItem(4, red())], { 12: bags(2) });
    await scene("butter on a bag, then a new bag", `${IN_IT}, unpopped_buttered_popcorn_bag 1, unpopped_popcorn_bag 1`,
        [() => slots.setItem(12), () => slots.setItem(13), () => slots.setItem(14, new ItemStack(RAW_BUTTERED)), into, () => slots.setItem(12, bags())], { 12: bags(), 13: new ItemStack(BUTTER) });
    await scene("buttered bags in the grid and back", "apple 5, butter 1, corn_kernels 8, diamond 7, red_bundle 1, unpopped_buttered_popcorn_bag 1, unpopped_popcorn_bag 1",
        [() => slots.setItem(4), () => slots.setItem(12), () => slots.setItem(14), () => slots.setItem(14, new ItemStack(RAW_BUTTERED)), () => slots.setItem(12, bags()), () => slots.setItem(4, red())], { 12: bags(), 13: new ItemStack(BUTTER), 14: new ItemStack(RAW_BUTTERED) });
    await scene("a bundle in the bundle", `${IN_IT}, red_bundle 1, stick 2, unpopped_popcorn_bag 1`, [into, () => slots.setItem(12, bags())], { 4: red(filled(`${M}red_bundle`, new ItemStack("minecraft:stick", 2))) });
    await scene("other bags in the bundle", `${IN_IT}, popcorn_bag 3, unpopped_popcorn_bag 1`, [into, () => slots.setItem(12, bags())], { 4: red(new ItemStack(BAG, 3)) });
    t.equal(wrong.join("; "), "", "what there is afterwards");
}, { ticks: 1500 });

test("recipes show up with what they are made of", async (t) => {
    const knows = { [CORN]: "corn_kernels", [KERNELS]: "unpopped_popcorn_bag", [MILK]: "butter", [RAW]: "popcorn_bag,unpopped_buttered_popcorn_bag", [`${M}red_bundle`]: "unpopped_popcorn_bag_from_red_bundle" };
    for (const [item, recipes] of Object.entries(knows)) {
        const p = t.player(0, 0, 0);
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        const all = ["corn_kernels", "unpopped_popcorn_bag", "butter", "popcorn_bag", "unpopped_buttered_popcorn_bag", "unpopped_popcorn_bag_from_red_bundle"];
        t.equal(all.filter((name) => t.dimension.runCommand(`recipe take "${p.name}" ${Q}${name}`).successCount > 0).join(), recipes, `what ${item} unlocks`);
        p.disconnect();
        await t.wait(4);
    }
});

// ---- the plant

/** What stands in the two blocks of a plant. */
const plant = (t, x, z, y = 0) => [0, 1].map((up) => { const block = t.block(x, y + up, z); return block.typeId === CROP ? `${state(block, "growth")}${state(block, "upper") ? "+" : ""}` : block.typeId.split(":")[1]; }).join(" ");
const field = (t, x1, z1, x2 = x1, z2 = z1) => t.fill(x1, -1, z1, x2, -1, z2, "minecraft:farmland", { moisturized_amount: 7 });
/** A plant as it is after so many steps. */
function grown(t, x, z, step) {
    field(t, x, z);
    t.set(x, 0, z, CROP, { [`${Q}growth`]: step, [`${Q}upper`]: false });
    if (step >= 3) t.set(x, 1, z, CROP, { [`${Q}growth`]: step, [`${Q}upper`]: true });
}

test("planting kernels", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    field(t, 0, 2);
    await put(t, player, KERNELS, [0, -1, 2]);
    t.equal(`${plant(t, 0, 2)} ${container(player).getItem(0).amount}`, "0 air 15", "a plant on farmland, and kernels that are left");
    for (const type of ["grass_block", "dirt", "sand", "stone"]) {
        t.set(1, -1, 2, M + type);
        await put(t, player, KERNELS, [1, -1, 2]);
        t.equal(plant(t, 1, 2), "air air", `a plant on ${type}`);
    }
    // Nothing is planted into the side of a block, or where it is not free
    t.set(2, -1, 2, "minecraft:farmland");
    t.set(2, 0, 2, "minecraft:stone");
    await put(t, player, KERNELS, [2, -1, 2], Direction.North);
    t.equal(t.block(2, 0, 2).typeId, "minecraft:stone", "a block on farmland");
});

test("corn grows with bone meal, and only as high as there is room", async (t) => {
    const player = t.player(0, 0, 0), seen = new Set();
    await t.wait(10);
    for (let i = 0; i < 6; i++) {
        field(t, 0, 2);
        t.set(0, 0, 2, CROP);
        t.set(0, 1, 2, "minecraft:air");
        let used = 0;
        for (let before = ""; used < 12 && !plant(t, 0, 2).startsWith("5"); used++) {
            before = plant(t, 0, 2);
            await put(t, player, new ItemStack("minecraft:bone_meal", 2), used % 2 && t.block(0, 1, 2).typeId === CROP ? [0, 1, 2] : [0, 0, 2]);
            const now = plant(t, 0, 2), step = Number(now[0]);
            seen.add(now);
            t.equal(container(player).getItem(0).amount, 1, `bone meal that is left at ${before}`);
            t.ok(step > Number(before[0]) && step - Number(before[0]) <= 3, `from ${before} to ${now}`);
            t.equal(now, step >= 3 ? `${step} ${step}+` : `${step} air`, "both halves");
        }
        t.equal(plant(t, 0, 2), "5 5+", `a plant after ${used} bone meal`);
    }
    t.log("steps with bone meal", [...seen].sort());
    await put(t, player, new ItemStack("minecraft:bone_meal", 2), [0, 0, 2]);
    t.equal(container(player).getItem(0).amount, 2, "bone meal on a ripe plant");
    // Below a block it stays small
    for (const above of ["stone", "torch", "oak_leaves", "water"]) {
        t.fill(0, 0, 2, 0, 1, 2, "minecraft:air");
        field(t, 0, 2);
        t.set(0, 0, 2, CROP);
        t.fill(0, 2, 2, 0, 2, 2, "minecraft:stone");
        t.set(0, 1, 2, M + above);
        for (let i = 0; i < 6; i++) await put(t, player, new ItemStack("minecraft:bone_meal", 16), [0, 0, 2]);
        const kind = t.block(0, 1, 2).typeId;
        t.ok(above === "water" ? t.block(0, 0, 2).typeId !== CROP || kind !== CROP : plant(t, 0, 2) === `2 ${above}`, `a plant below ${above}: ${plant(t, 0, 2)}`);
        t.set(0, 1, 2, "minecraft:air");
    }
}, { ticks: 2500 });

test("halves of corn break together, and leave behind what they should", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (let step = 0; step <= 5; step++) for (const upper of step >= 3 ? [false, true] : [false]) {
        sweep(t);
        grown(t, 0, 2, step);
        container(player).setItem(0);
        await mine(t, player, 0, upper ? 1 : 0, 2);
        await t.wait(8);
        t.equal(plant(t, 0, 2), "air air", `what is left of step ${step}`);
        t.ok(step < 5 ? lying(t) === `1 ${KERNELS}` : [`1 ${CORN}`, `2 ${CORN}`].includes(lying(t)), `step ${step} gives ${lying(t)}`);
    }
    // In creative mode nothing is left behind
    player.setGameMode(GameMode.Creative);
    for (const y of [0, 1]) {
        sweep(t);
        grown(t, 0, 2, 5);
        await mine(t, player, 0, y, 2);
        await t.wait(8);
        t.equal(`${plant(t, 0, 2)} ${lying(t)}`, "air air ", `after breaking ${y ? "the upper" : "the lower"} half in creative mode`);
    }
}, { ticks: 1500 });

test("how much corn a plant gives", async (t) => {
    const tries = 300, mean = (amounts) => amounts.reduce((a, b) => a + b, 0) / amounts.length;
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const amounts = [];
    for (let i = 0; i < tries; i += 25) {
        sweep(t);
        for (let k = 0; k < 25; k++) grown(t, k - 12, 4, 5);
        await t.wait(1);
        for (let k = 0; k < 25; k++) {
            const { x, y, z } = t.at(k - 12, 0, 4);
            t.dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
        }
        await t.wait(4);
        amounts.push(t.dropped(CORN) / 25);
    }
    t.near(mean(amounts), 4 / 3, 0.1, "corn of one plant");
    const wanted = { "fortune 1": 5 / 3, "fortune 3": 7 / 3, "silk_touch 1": 4 / 3 }, got = {};
    for (const name of Object.keys(wanted)) {
        const [type, level] = name.split(" "), found = [];
        for (let i = 0; i < 14; i++) {
            sweep(t);
            grown(t, 0, 2, 5);
            t.hold(player, enchanted("minecraft:diamond_hoe", [type, Number(level)]));
            await mine(t, player, 0, i % 2, 2);
            await t.wait(6);
            found.push(t.dropped(CORN));
            t.equal(lying(t), `${t.dropped(CORN)} ${CORN}`, `what lies there after ${name}`);
        }
        got[name] = mean(found);
        t.ok(Math.min(...found) >= 1 && Math.max(...found) <= 2 + (type === "fortune" ? Number(level) : 0), `${name}: ${found}`);
    }
    t.log("corn of one plant", mean(amounts), got);
    t.ok(got["fortune 3"] > got["silk_touch 1"], "Fortune gives more");
}, { ticks: 2500 });

test("what else breaks corn", async (t) => {
    const look = async (name, step, harm, wait = 40) => {
        t.fill(-4, 0, -4, 4, 4, 4, "minecraft:air");
        t.fill(-4, -1, -4, 4, -1, 4, "minecraft:dirt");
        sweep(t);
        grown(t, 0, 0, step);
        await t.wait(3);
        t.equal(plant(t, 0, 0), step >= 3 ? `${step} ${step}+` : `${step} air`, `the plant before ${name}`);
        await harm();
        await t.wait(wait);
        return `${plant(t, 0, 0)}: ${lying(t)}`;
    };
    const found = {};
    found["without farmland"] = await look("taking the ground", 5, () => t.set(0, -1, 0, "minecraft:dirt"));
    found["water from the side"] = await look("water", 5, () => t.set(2, 0, 0, "minecraft:water"));
    found["water from above"] = await look("water from above", 5, () => t.set(0, 3, 0, "minecraft:water"));
    found["a piston at the foot"] = await look("a piston", 5, () => { t.set(2, 0, 0, "minecraft:piston", { facing_direction: 5 }); t.set(3, 0, 0, "minecraft:redstone_block"); });
    found["a piston at the head"] = await look("a piston at the head", 5, () => { t.set(2, 1, 0, "minecraft:piston", { facing_direction: 5 }); t.set(3, 1, 0, "minecraft:redstone_block"); });
    found["an explosion"] = await look("an explosion", 5, () => void t.dimension.createExplosion(t.at(2.5, 0.5, 0.5), 2, { breaksBlocks: true }));
    found["the upper half is replaced"] = await look("a block in the upper half", 4, () => t.set(0, 1, 0, "minecraft:stone"));
    found["the upper half is gone"] = await look("no upper half", 4, () => t.set(0, 1, 0, "minecraft:air"));
    found["the lower half is gone"] = await look("no lower half", 4, () => t.set(0, 0, 0, "minecraft:air"));
    found["somebody jumps on the field"] = await look("a fall", 2, async () => { t.spawn("minecraft:cow", 0, 6, 0); }, 60);
    t.entities("minecraft:cow").forEach((cow) => cow.remove());
    found["a ravager"] = await look("a ravager", 5, async () => { const ravager = t.spawn("minecraft:ravager", 1, 0, 0); ravager.applyImpulse({ x: -0.6, y: 0, z: 0 }); }, 60);
    t.entities("minecraft:ravager").forEach((ravager) => ravager.remove());
    t.log("what breaks corn", found);
    const wrong = Object.entries(found).filter(([, what]) => !/^(air|stone|water|flowing_water|piston_arm_collision|moving_block|piston) (air|stone|water|flowing_water|piston_arm_collision|moving_block|piston): [12] quality_of_life:corn(_kernels)?$/.test(what));
    t.equal(JSON.stringify(wrong), "[]", "what is left");
}, { ticks: 2000 });

test("corn grows as fast as wheat", async (t) => {
    // In rows, as one plants it
    const rows = [];
    for (let x = -18; x <= 18; x++) for (let z = -16; z <= 16; z += 2) rows.push([x, z]);
    t.fill(-19, -1, -17, 19, -1, 17, "minecraft:farmland", { moisturized_amount: 7 });
    const isCorn = (z) => z < 0;
    for (const [x, z] of rows) t.set(x, 0, z, isCorn(z) ? CROP : "minecraft:wheat");
    t.dimension.runCommand("gamerule randomtickspeed 120");
    t.cleanup.push(() => t.dimension.runCommand("gamerule randomtickspeed 1"));
    const steps = { corn: [], wheat: [] };
    for (let i = 1; i <= 8; i++) {
        await t.wait(60);
        t.fill(-19, -1, -17, 19, -1, 17, "minecraft:farmland", { moisturized_amount: 7 });
        const mean = (wanted, name) => { const all = rows.filter(([, z]) => isCorn(z) === wanted).map(([x, z]) => t.block(x, 0, z)).map((block) => Number(block.permutation.getState(name) ?? NaN)).filter((n) => !isNaN(n)); return +(all.reduce((a, b) => a + b, 0) / all.length).toFixed(2); };
        steps.corn.push(mean(true, `${Q}growth`));
        steps.wheat.push(mean(false, "growth"));
    }
    t.dimension.runCommand("gamerule randomtickspeed 1");
    t.log("mean steps after every 60 ticks", steps);
    // Wheat has 7 steps to go and corn 5, so this only compares how often something happens, while none is ripe
    const last = steps.wheat.findIndex((step) => step > 2.5);
    t.ok(last >= 0, "the wheat grows");
    t.near(steps.corn[last] / steps.wheat[last], 1, 0.35, "steps of corn for one of wheat");
}, { ticks: 1200, alone: true });

test("corn needs light", async (t) => {
    t.fill(-6, -2, -6, 6, 5, 6, "minecraft:stone");
    t.fill(-5, 0, -5, 5, 3, 5, "minecraft:air");
    t.fill(-5, -1, -5, 5, -1, 5, "minecraft:farmland", { moisturized_amount: 7 });
    for (let x = -5; x <= 5; x += 2) for (let z = -5; z <= 5; z += 2) t.set(x, 0, z, CROP);
    const sum = () => { let n = 0; for (let x = -5; x <= 5; x += 2) for (let z = -5; z <= 5; z += 2) n += Number(state(t.block(x, 0, z), "growth") ?? 0); return n; };
    await t.wait(20);
    t.dimension.runCommand("gamerule randomtickspeed 200");
    t.cleanup.push(() => t.dimension.runCommand("gamerule randomtickspeed 1"));
    await t.wait(200);
    const dark = sum();
    t.fill(-5, 3, -5, 5, 3, 5, "minecraft:glowstone");
    await t.wait(200);
    t.dimension.runCommand("gamerule randomtickspeed 1");
    t.log("steps in the dark and then in the light", dark, sum());
    t.equal(dark, 0, "steps in the dark");
    t.ok(sum() > 20, `it grows in the light: ${sum()}`);
}, { ticks: 800, alone: true });

// ---- the stalks

/** What stands from the ground up: height, whether it is covered, whether it has ears. */
const column = (t, x, z) => [0, 1, 2, 3].map((y) => t.block(x, y, z)).map((block) => (block.typeId === STALKS ? `${state(block, "height")}${state(block, "covered") ? "c" : ""}${state(block, "ears") ? "e" : ""}` : block.typeId.split(":")[1])).join(" ");
const tower = (t, x, z, ears = false) => [1, 2, 3].forEach((height, y) => t.set(x, y, z, STALKS, { [`${Q}height`]: height, [`${Q}covered`]: height < 3, [`${Q}ears`]: ears && height === 2 }));

test("putting up corn stalks", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.set(0, -1, 2, "minecraft:grass_block");
    await put(t, player, STALKS, [0, -1, 2]);
    t.equal(column(t, 0, 2), "1 air air air", "the first");
    await put(t, player, STALKS, [0, 0, 2]);
    t.equal(column(t, 0, 2), "1c 2 air air", "the second");
    await put(t, player, STALKS, [0, 1, 2]);
    t.equal(column(t, 0, 2), "1c 2c 3 air", "the third");
    await put(t, player, STALKS, [0, 2, 2]);
    t.equal(`${column(t, 0, 2)} ${container(player).getItem(0).amount}`, "1c 2c 3 air 16", "a fourth one, and how many are left");
    const grounds = {};
    for (const type of ["dirt", "coarse_dirt", "podzol", "farmland", "moss_block", "mud", "stone", "sand", "oak_planks", "glass", "grass_path"]) {
        t.set(1, 0, 2, "minecraft:air");
        t.set(1, -1, 2, M + type);
        await put(t, player, STALKS, [1, -1, 2]);
        grounds[type] = t.block(1, 0, 2).typeId === STALKS;
    }
    t.equal(Object.keys(grounds).filter((type) => grounds[type]).join(), "dirt,coarse_dirt,podzol,farmland,moss_block,mud", "what they stand on");
}, { ticks: 900 });

test("corn stalks break with those above them, and what they leave behind", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const found = {};
    for (const [name, tool, y, ears] of [["by hand", undefined, 0, true], ["the top by hand", undefined, 2, true], ["ears by hand", undefined, 1, true], ["without ears", undefined, 0, false], ["ears with shears", new ItemStack("minecraft:shears"), 1, true],
        ["the top with shears", new ItemStack("minecraft:shears"), 2, true], ["ears with Silk Touch", enchanted("minecraft:diamond_hoe", ["silk_touch", 1]), 1, true], ["all with an axe", new ItemStack("minecraft:iron_axe"), 0, true], ["with a sword", new ItemStack("minecraft:iron_sword"), 1, true]]) {
        sweep(t);
        t.set(0, -1, 2, "minecraft:dirt");
        tower(t, 0, 2, ears);
        await t.wait(4);
        if (tool) t.hold(player, tool);
        else container(player).setItem(0);
        const ticks = await mine(t, player, 0, y, 2);
        await t.wait(10);
        found[name] = `${column(t, 0, 2)}, ${ticks} ticks: ${lying(t)}`;
        t.ok(ticks <= 3, `${name}: ${ticks} ticks`);
    }
    t.log("stalks", found);
    const wanted = { "by hand": ["air air air air", `1 ${CORN}`], "the top by hand": ["1c 2e air air", ""], "ears by hand": ["1 air air air", `1 ${CORN}`], "without ears": ["air air air air", ""], "ears with shears": ["1 air air air", `1 ${STALKS}`],
        "the top with shears": ["1c 2e air air", `1 ${STALKS}`], "ears with Silk Touch": ["1 air air air", `1 ${STALKS}`], "all with an axe": ["air air air air", `1 ${CORN}`], "with a sword": ["1 air air air", `1 ${CORN}`] };
    const wrong = Object.entries(wanted).filter(([name, [left, things]]) => !found[name].startsWith(`${left},`) || !found[name].endsWith(`: ${things}`)).map(([name]) => `${name}: ${found[name]}`);
    t.equal(wrong.join("; "), "", "stalks");
}, { ticks: 1200 });

test("what else happens to corn stalks", async (t) => {
    const found = {};
    const look = async (name, harm, wait = 40) => {
        t.fill(-4, 0, -4, 4, 4, 4, "minecraft:air");
        t.fill(-4, -1, -4, 4, -1, 4, "minecraft:dirt");
        sweep(t);
        tower(t, 0, 0, true);
        await t.wait(3);
        await harm();
        await t.wait(wait);
        found[name] = `${column(t, 0, 0)}: ${lying(t)}`;
    };
    await look("the ground turns into stone", () => t.set(0, -1, 0, "minecraft:stone"));
    await look("the ground is gone", () => t.set(0, -1, 0, "minecraft:air"));
    await look("water beside it", () => t.set(2, 0, 0, "minecraft:water"), 60);
    await look("a piston", () => { t.set(2, 1, 0, "minecraft:piston", { facing_direction: 5 }); t.set(3, 1, 0, "minecraft:redstone_block"); });
    await look("an explosion", () => void t.dimension.createExplosion(t.at(2.5, 0.5, 0.5), 2, { breaksBlocks: true }));
    await look("the middle one is replaced", () => t.set(0, 1, 0, "minecraft:stone"));
    await look("a stone on top", () => t.set(0, 3, 0, "minecraft:stone"));
    t.log("stalks", found);
    t.equal(found["the ground turns into stone"], `air air air air: 1 ${CORN}`, "on stone");
    t.equal(found["the ground is gone"], `air air air air: 1 ${CORN}`, "without ground");
    t.ok(found["water beside it"].startsWith("1c 2ce 3 air"), "water flows around it");
    t.equal(found["a stone on top"], "1c 2ce 3 stone: ", "below a stone");
}, { ticks: 900 });

test("nobody walks through corn stalks, and everybody walks through corn", async (t) => {
    const player = t.player(0, 0, 0), other = t.player(6, 0, 0);
    for (const x of [-1, 0, 1]) { t.set(x, -1, 2, "minecraft:dirt"); tower(t, x, 2); }
    for (const x of [5, 6, 7]) grown(t, x, 2, 5);
    await t.wait(10);
    player.lookAtLocation(t.at(0.5, 1.5, 9));
    other.lookAtLocation(t.at(6.5, 1.5, 9));
    await t.wait(3);
    player.move(0, 1);
    other.move(0, 1);
    await t.wait(40);
    player.stopMoving();
    other.stopMoving();
    t.ok(t.relative(player.location).z < 1.8, `stopped by stalks: ${t.relative(player.location).z}`);
    t.ok(t.relative(other.location).z > 3.5, `not stopped by corn: ${t.relative(other.location).z}`);
});

test("corn stalks burn like leaves", async (t) => {
    world.gameRules.doFireTick = true;
    t.fill(-6, -1, -6, 6, -1, 6, "minecraft:dirt");
    for (const [x, type] of [[-4, STALKS], [4, "minecraft:oak_leaves"]]) for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) for (let y = 0; y < 3; y++) {
        if (type === STALKS) t.set(x + dx, y, dz, STALKS, { [`${Q}height`]: y + 1, [`${Q}covered`]: y < 2 });
        else t.set(x + dx, y, dz, type, { persistent_bit: true });
    }
    for (const x of [-4, 4]) for (let dx = -1; dx <= 1; dx++) t.set(x + dx, 0, 2, "minecraft:fire");
    const left = () => [STALKS, "minecraft:oak_leaves"].map((type) => t.count(-6, 0, -2, 6, 3, 2, type));
    await t.wait(700);
    t.log("stalks and leaves of 27 that are left after 35 seconds of fire", left());
    t.ok(left()[0] < 27, "stalks burn");
}, { ticks: 1000 });

test("who picks corn in creative mode gets kernels", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    container(player).setItem(3, new ItemStack(CROP));
    await t.wait(4);
    t.equal(container(player).getItem(3)?.typeId, KERNELS, "what is in the slot");
});
