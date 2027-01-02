import { BlockPermutation, BlockVolume, Direction, EnchantmentType, GameMode, ItemStack, system, world } from "@minecraft/server";
import { ask, barrelOf, dump, inspect, wrongLoot } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { restartTest, test } from "./harness.js";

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
    const at = t.at(x, 0, z);
    things.forEach((thing, i) => thing && t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${thing} 1`));
    return start(t, x, z);
}
/** The same with things that no command can make: a hopper fills the places of the crafter one after the other. */
async function craftByHopper(t, x, z, things) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    t.set(x, 1, z, "minecraft:hopper", { facing_direction: 0 });
    await t.wait(2);
    things.forEach((thing, i) => container(t.block(x, 1, z)).setItem(i, thing));
    await t.until(() => container(t.block(x, 1, z)).emptySlotsCount === 5, 400, "the hopper is empty");
    return start(t, x, z);
}
async function start(t, x, z) {
    await t.wait(2);
    t.set(x, 1, z, "minecraft:redstone_block");
    const items = () => t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    for (let i = 0; i < 60 && !items().length; i++) await t.wait(1);
    await t.wait(3);
    // What the crafter still has comes out when it breaks
    const at = t.at(x, 0, z);
    t.dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} air destroy`);
    await t.wait(3);
    const made = items().map((entity) => entity.getComponent("minecraft:item").itemStack).map((stack) => `${stack.amount} ${stack.typeId}${stack.typeId.endsWith("bundle") ? ` with ${container(stack).getItem(0)?.typeId}` : ""}`).filter((one) => one !== "1 minecraft:crafter").sort().join(", ");
    for (const entity of items()) entity.remove();
    t.set(x, 1, z, "minecraft:air");
    t.set(x, 0, z, "minecraft:air");
    return made || "nothing";
}

// ---- the things

test("recipes of corn", async (t) => {
    const around = (bundle) => Array.from({ length: 9 }, (_, i) => (i === 4 ? bundle : KERNELS));
    const wanted = {
        kernels: [[CORN], `12 ${KERNELS}`], butter: [[null, null, MILK], `1 ${M}bucket, 4 ${BUTTER}`], cake: [[MILK, MILK, MILK, "sugar", "egg", "sugar", "wheat", "wheat", "wheat"], `1 ${M}cake, 3 ${M}bucket`], bag: [around(BUNDLE), `1 ${RAW}`], "bag of a red bundle": [around(`${M}red_bundle`), `1 ${RAW}`],
        "bag of a light gray bundle": [around(`${M}light_gray_bundle`), `1 ${RAW}`], "butter on an unpopped bag": [[RAW, BUTTER], `1 ${RAW_BUTTERED}`], "butter on a popped bag": [[null, BUTTER, null, null, BAG], `1 ${BUTTERED}`],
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
    const full = () => filled(BUNDLE, new ItemStack("minecraft:diamond", 7));
    t.log("full bundle in a crafter:", await craftByHopper(t, 0, 0, [new ItemStack(KERNELS, 4), full(), new ItemStack(KERNELS, 4)]));
    t.log("full bundle in a crafter that dyes it:", await craftByHopper(t, 6, 0, [full(), new ItemStack("minecraft:red_dye")]));
    t.log("empty bundle in a crafter:", await craftByHopper(t, -6, 0, [new ItemStack(KERNELS, 4), new ItemStack(BUNDLE), new ItemStack(KERNELS, 4)]));
}, { ticks: 1500 });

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
    const wanted = { [CORN]: [2, 2.4], [BUTTER]: [1, 0.6], [BAG]: [4, 2.4], [BUTTERED]: [6, 7.2] };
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
    for (const type of [BAG, BUTTERED]) {
        container(player).clearAll();
        container(player).setItem(5, filled(BUNDLE, new ItemStack("minecraft:diamond")));
        t.hold(player, type, 2);
        await eat();
        await t.wait(3);
        t.equal(`${t.carried(player, type)} ${t.carried(player, BUNDLE)}`, "2 1", `${type} and bundles in creative mode`);
        const full = container(player).getItem(5), inside = container(full);
        t.equal(inside.emptySlotsCount, inside.size - 1, "free places in the bundle that was full before");
    }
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
        // The game remembers what a player with the same name knew
        const p = t.player(0, 0, 0, { name: `knows_${recipes.length}` });
        await t.wait(4);
        p.setItem(new ItemStack(item), 0);
        await t.wait(10);
        const all = ["corn_kernels", "unpopped_popcorn_bag", "butter", "popcorn_bag", "unpopped_buttered_popcorn_bag", "unpopped_popcorn_bag_from_red_bundle"];
        // Somebody who has a thing also knows how it is made
        t.equal(all.filter((name) => `${Q}${name.replace(/_from.*/, "")}` !== item && t.dimension.runCommand(`recipe take "${p.name}" ${Q}${name}`).successCount > 0).join(), recipes, `what ${item} unlocks`);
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
        t.fill(0, 0, 2, 0, 1, 2, "minecraft:air");
        await t.wait(2);
        t.set(0, 0, 2, CROP);
        let used = 0;
        for (let before = ""; used < 12 && !plant(t, 0, 2).startsWith("5"); used++) {
            before = plant(t, 0, 2);
            const said = await put(t, player, new ItemStack("minecraft:bone_meal", 2), used % 2 && t.block(0, 1, 2).typeId === CROP ? [0, 1, 2] : [0, 0, 2]);
            const now = plant(t, 0, 2), step = Number(now[0]);
            seen.add(now);
            t.equal(container(player).getItem(0)?.amount, 1, `bone meal that is left at ${before} after ${used} in round ${i}, which is now ${now}, and the game said ${said}`);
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
        await t.wait(2);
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

test("dispensers can't put bone meal on corn", async (t) => {
    for (const [x, type] of [[-2, CROP], [2, "minecraft:wheat"]]) {
        t.set(x, -1, 0, "minecraft:farmland", { moisturized_amount: 7 });
        t.set(x, 0, 0, type);
        t.set(x, 0, 1, "minecraft:dispenser", { facing_direction: 2 });
        container(t.block(x, 0, 1)).setItem(0, new ItemStack("minecraft:bone_meal", 5));
    }
    for (let n = 0; n < 3; n++) for (const type of ["redstone_block", "air"]) {
        for (const x of [-2, 2]) t.set(x, 0, 2, M + type);
        await t.wait(8);
    }
    const left = [-2, 2].map((x) => container(t.block(x, 0, 1)).getItem(0)?.amount);
    t.log("corn", plant(t, -2, 0), "wheat", t.block(2, 0, 0).permutation.getState("growth"), "bone meal that is left", left, "on the ground", lying(t));
    // The corn can have grown by itself meanwhile
    t.equal(left[0], 5, "bone meal beside the corn");
    t.ok(left[1] < 5 && t.block(2, 0, 0).permutation.getState("growth") > 0, "wheat grows");
});

test("bees with nectar help corn to grow", async (t) => {
    for (const x of [0, 6]) {
        field(t, x, 0);
        t.set(x, 0, 0, CROP);
        t.fill(x - 1, 0, -1, x + 1, 4, 1, "minecraft:glass");
        t.fill(x, 0, 0, x, 3, 0, "minecraft:air");
        t.set(x, 0, 0, CROP);
        const bee = t.spawn("minecraft:bee", x, 2, 0);
        if (!x) bee.triggerEvent("collected_nectar");
    }
    await t.until(() => plant(t, 0, 0) === "5 5+", 1600, "a ripe plant");
    t.log("with nectar", plant(t, 0, 0), "without", plant(t, 6, 0));
    t.ok(Number(plant(t, 6, 0)[0]) < 3, "the plant below a bee without nectar");
}, { ticks: 1800 });

test("what else breaks corn", async (t) => {
    // Everything happens to wheat as well, 20 blocks away
    const AWAY = 20, found = {}, wheat = {};
    const command = (x, y, z, what) => { const at = t.at(x, y, z); t.dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} ${what}`); };
    const look = async (name, step, harm, wait = 40) => {
        // Water goes far
        t.fill(-12, 0, -12, 32, 4, 12, "minecraft:air");
        for (const x of [0, AWAY]) t.fill(x - 4, -1, -4, x + 4, -1, 4, "minecraft:dirt");
        await t.wait(2);
        sweep(t);
        grown(t, 0, 0, step);
        field(t, AWAY, 0);
        t.set(AWAY, 0, 0, "minecraft:wheat", { growth: 7 });
        await t.wait(3);
        const before = plant(t, 0, 0);
        t.equal(before, step >= 3 ? `${step} ${step}+` : `${step} air`, `the plant before ${name}`);
        for (const x of [0, AWAY]) await harm(x);
        await t.wait(wait);
        const lies = Object.entries(t.entities("minecraft:item").map((item) => item.getComponent("minecraft:item").itemStack).filter((stack) => stack.typeId.startsWith(Q)).reduce((all, stack) => ({ ...all, [stack.typeId]: (all[stack.typeId] ?? 0) + stack.amount }), {})).map(([type, amount]) => `${amount} ${type}`).join();
        found[name] = plant(t, 0, 0) === before ? "nothing" : `${plant(t, 0, 0)}: ${lies}`;
        wheat[name] = t.block(AWAY, 0, 0).typeId;
    };
    await look("no farmland", 5, (x) => t.set(x, -1, 0, "minecraft:dirt"));
    await look("water from the side", 5, (x) => command(x + 2, 0, 0, "flowing_water"), 60);
    await look("water from above", 5, (x) => command(x, 3, 0, "flowing_water"), 60);
    await look("a piston at the foot", 5, (x) => { t.set(x + 1, 0, 0, "minecraft:piston", { facing_direction: 5 }); command(x + 2, 0, 0, "redstone_block"); });
    await look("a piston at the head", 5, (x) => { t.set(x + 1, x ? 0 : 1, 0, "minecraft:piston", { facing_direction: 5 }); command(x + 2, x ? 0 : 1, 0, "redstone_block"); });
    await look("an explosion", 5, (x) => void t.dimension.createExplosion(t.at(x + 2.5, 0.5, 0.5), 2, { breaksBlocks: true }));
    await look("a block in the upper half", 4, (x) => t.set(x, x ? 0 : 1, 0, "minecraft:stone"));
    await look("no upper half", 4, (x) => t.set(x, x ? 0 : 1, 0, "minecraft:air"));
    const players = [0, AWAY].map((x) => t.player(x, 0, 3));
    await look("somebody jumps down on the field", 5, (x) => players[x ? 1 : 0].teleport(t.at(x + 0.5, 6, 0.5)), 60);
    // He picks it up at once
    const picked = Array.from({ length: 36 }, (_, i) => container(players[0]).getItem(i)).find((stack) => stack?.typeId === CORN)?.amount ?? 0;
    found["somebody jumps down on the field"] = found["somebody jumps down on the field"].replace(/: $/, `: ${picked} ${CORN}`);
    players.forEach((player) => player.teleport(t.at(10, 0, 12)));
    await look("a ravager", 5, (x) => void t.spawn("minecraft:ravager", x + 1, 0, 0));
    t.entities("minecraft:ravager").forEach((ravager) => ravager.remove());
    t.log("what breaks corn", found, "and wheat", wheat);
    const wrong = Object.entries(found).filter(([name, what]) => (wheat[name] === "minecraft:wheat") !== (what === "nothing") || !/^(nothing|[a-z_]+ [a-z_]+: [12] quality_of_life:corn(_kernels)?)$/.test(what));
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
    for (const [name, tool, y, ears] of [["by hand", undefined, 0, true], ["the top by hand", undefined, 2, true], ["ears by hand", undefined, 1, true], ["without ears", undefined, 0, false], ["ears with shears", new ItemStack("minecraft:shears"), 1, true], ["all with shears", new ItemStack("minecraft:shears"), 0, true],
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
    const wanted = { "by hand": ["air air air air", `1 ${CORN}`], "the top by hand": ["1c 2e air air", ""], "ears by hand": ["1 air air air", `1 ${CORN}`], "without ears": ["air air air air", ""], "ears with shears": ["1 air air air", `2 ${STALKS}`], "all with shears": ["air air air air", `3 ${STALKS}`],
        "the top with shears": ["1c 2e air air", `1 ${STALKS}`], "ears with Silk Touch": ["1 air air air", `2 ${STALKS}`], "all with an axe": ["air air air air", `1 ${CORN}`], "with a sword": ["1 air air air", `1 ${CORN}`] };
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
    await look("water beside it", () => { const { x, y, z } = t.at(2, 0, 0); t.dimension.runCommand(`setblock ${x} ${y} ${z} flowing_water`); }, 60);
    await look("a piston", () => { t.set(1, 1, 0, "minecraft:piston", { facing_direction: 5 }); t.set(2, 1, 0, "minecraft:redstone_block"); });
    await look("an explosion", () => void t.dimension.createExplosion(t.at(2.5, 0.5, 0.5), 2, { breaksBlocks: true }));
    await look("the middle one is replaced", () => t.set(0, 1, 0, "minecraft:stone"));
    await look("a stone on top", () => t.set(0, 3, 0, "minecraft:stone"));
    t.log("stalks", found);
    t.equal(found["the ground turns into stone"], `air air air air: 1 ${CORN}`, "on stone");
    t.equal(found["the ground is gone"], `air air air air: 1 ${CORN}`, "without ground");
    t.ok(found["water beside it"].startsWith("1c 2ce 3 air"), "water flows around it");
    t.ok(found["a piston"].startsWith("1 "), "a piston breaks it");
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

// ---- the mazes. Those of real villages are looked at in cornwild

/** Land with slopes, flowers, grass and a few trees, one of them right beside the maze. */
async function wildLand(t) {
    const high = (x, z) => 5 + Math.round(1.4 * Math.sin(x / 6) + 1.1 * Math.cos(z / 7));
    for (let x = -30; x <= 30; x++) {
        for (let z = -30; z <= 30; z++) {
            const y = high(x, z);
            t.fill(x, 0, z, x, y - 2, z, "minecraft:dirt");
            t.set(x, y - 1, z, "minecraft:grass_block");
            const what = (x * 7 + z * 13 & 15);
            if (what < 3) t.set(x, y, z, ["minecraft:short_grass", "minecraft:poppy", "minecraft:fern"][what]);
            if (what === 3) {
                t.set(x, y, z, "minecraft:tall_grass", { upper_block_bit: false });
                t.set(x, y + 1, z, "minecraft:tall_grass", { upper_block_bit: true });
            }
        }
        if (x % 4 === 0) await t.wait(1);
    }
    for (const [x, z] of [[-7, -6], [3, 4], [9, -9], [-18, 2], [3, -18]]) {
        const y = high(x, z);
        t.fill(x - 2, y + 3, z - 2, x + 2, y + 4, z + 2, "minecraft:oak_leaves");
        t.fill(x - 1, y + 5, z - 1, x + 1, y + 6, z + 1, "minecraft:oak_leaves");
        t.fill(x, y, z, x, y + 5, z, "minecraft:oak_log");
    }
}
const check = (t, maze, found) => {
    t.equal(found.wrong.slice(0, 12).join("; "), "", "what is wrong");
    t.ok(found.corn > 200 && found.ears >= 15 && found.ears <= 65, `${found.corn} columns of corn with ${found.ears} ears`);
    t.ok(found.length >= 40, `the way to the middle has ${found.length} blocks`);
    t.ok(found.steepest <= 1, `a step of ${found.steepest}`);
    t.equal(wrongLoot(barrelOf(maze)).join(), "", "what is wrong with the barrel");
};

for (let turn = 0; turn < 4; turn++) test(`a corn maze whose entrance looks ${["south", "west", "north", "east"][turn]}`, async (t) => {
    await wildLand(t);
    const { x, z } = t.at(0, 0, 0), { maze } = await ask(t, "build", { middle: { x, z }, turn, number: 1000 + turn });
    t.ok(maze, "there is no maze");
    const found = inspect(maze);
    t.log(maze, { ...found, route: undefined }, barrelOf(maze));
    const logs = [[-18, 2], [3, -18]].map(([x, z]) => t.count(x, 0, z, x, 20, z, "minecraft:oak_log"));
    if (turn < 2) await dump(t, `flat_${turn}`, t.at(-22, 0, -22), t.at(22, 16, 22));
    check(t, maze, found);
    t.equal(logs.join(), "6,6", "logs of the trees beside it");
    t.equal(t.count(-13, 0, -13, 13, 20, 13, "minecraft:oak_log"), 0, "logs in it");
    if (turn) return;
    // Somebody walks it
    const player = t.player(0, 30, 0);
    player.teleport(maze.feet);
    await t.wait(10);
    const start = system.currentTick;
    for (const { x, y, z } of found.route.slice(1)) {
        if (y > player.location.y + 0.5) player.jump();
        player.moveToLocation({ x: x + 0.5, y, z: z + 0.5 });
        await t.until(() => Math.hypot(player.location.x - x - 0.5, player.location.z - z - 0.5) < 0.5, 60, `comes to ${x} ${y} ${z}, but is at ${JSON.stringify(player.location)}`);
    }
    t.log("walked", found.route.length, "blocks to the middle in", system.currentTick - start, "ticks");
    const barrel = Math.hypot(player.location.x - maze.middle.x, player.location.z - maze.middle.z);
    t.ok(barrel < 3, `${barrel} blocks away from the middle`);
}, { ticks: 4000 });

test("the ways of corn mazes", async (t) => {
    const lengths = [], wide = 25;
    for (let number = 1; number <= 60; number++) {
        const { maze: { walls, entrance, length } } = await ask(t, "ways", { number: number * 7919 }), isWall = (x, z) => x < 0 || z < 0 || x >= wide || z >= wide || walls[x * wide + z] === "1";
        const seen = new Set([entrance * wide + wide - 1]), todo = [...seen];
        for (const at of todo) for (const [a, c] of Object.values(WAYS)) {
            const x = Math.floor(at / wide) + a, z = at % wide + c;
            if (isWall(x, z) || seen.has(x * wide + z)) continue;
            seen.add(x * wide + z);
            todo.push(x * wide + z);
        }
        t.equal(seen.size, [...walls].filter((wall) => wall === "0").length, `places on the ways of maze ${number} that one can reach`);
        t.ok(seen.has(12 * wide + 12), "the middle can be reached");
        t.ok(length >= 15, `the way of maze ${number} has ${length} cells`);
        lengths.push(length);
    }
    t.log("cells on the shortest way", lengths.sort((a, b) => a - b));
}, { ticks: 2000 });

test("what is in the barrel", async (t) => {
    const loot = world.getLootTableManager(), table = loot.getLootTable("quality_of_life/chests/corn_maze"), all = {}, tries = 400;
    for (let i = 0; i < tries; i++) {
        const found = {};
        for (const { typeId, amount } of loot.generateLootFromTable(table)) found[typeId.split(":")[1]] = (found[typeId.split(":")[1]] ?? 0) + amount;
        t.equal(wrongLoot(found).join(), "", "what is wrong");
        for (const [name, amount] of Object.entries(found)) all[name] = (all[name] ?? 0) + amount / tries;
    }
    t.log("on average", all);
    for (const [name, amount] of Object.entries({ corn: 4.5, popcorn_bag: 2, butter: 2, buttered_popcorn_bag: 0.25, wheat_seeds: 3.5, emerald: 1 })) t.near(all[name], amount, 0.25, name);
});

restartTest("a corn maze that was half done when the world was closed", async (t) => {
    await wildLand(t);
    const { x, z } = t.at(0, 0, 0), village = { x: Math.floor(x / 16) * 16, z: Math.floor(z / 16) * 16 };
    await t.together();
    await ask(t, "build", { middle: { x, z }, turn: 1, number: 77, village, steps: 28 });
    const count = t.count(-13, 0, -13, 13, 20, 13, STALKS);
    t.ok(count > 0 && count < 600, `${count} blocks of corn are there already`);
    return village;
}, async (t, village) => {
    await t.until(() => t.dimension.isChunkLoaded(t.at(0, 0, 0)), 400, "the land is there");
    let maze;
    for (let n = 0; n < 60 && !maze?.feet; n++) {
        await t.wait(20);
        ({ maze } = await ask(t, "recall", { place: village }));
    }
    t.ok(maze?.feet, `it isn't done: ${JSON.stringify(maze)}`);
    const found = inspect(maze);
    t.log(maze, { ...found, route: undefined });
    check(t, maze, found);
    // And nothing grows a second time
    t.set(0, 12, 0, "minecraft:stone");
    await ask(t, "visit", { place: village });
    t.equal(JSON.stringify((await ask(t, "recall", { place: village })).maze), JSON.stringify(maze), "what is remembered");
}, { ticks: 4000 });

test("a corn maze that is half done goes on when nobody is near, around what somebody has put there", async (t) => {
    await wildLand(t);
    const { x, y, z } = t.at(0, 0, 0), village = { x: Math.floor(x / 16) * 16, z: Math.floor(z / 16) * 16 }, player = t.player(30, 12, 0, { mode: GameMode.Creative });
    await ask(t, "build", { middle: { x, z }, turn: 0, number: 78, village, steps: 28 });
    // Chests where there is corn already, and where more would come above it, and one in the ground
    const low = [...t.dimension.getBlocks(new BlockVolume(t.at(-12, 0, -12), t.at(12, 20, 12)), { includeTypes: [STALKS] }).getBlockLocationIterator()].filter((at) => t.dimension.getBlock(at).below()?.typeId !== STALKS);
    const chests = [0, 1, 2, -2].map((up, i) => ({ ...low[Math.floor(low.length * (i + 0.5) / 4)], up })).map(({ up, ...at }) => ({ ...at, y: at.y + up }));
    for (const at of chests) t.dimension.setBlockType(at, "minecraft:chest");
    await t.wait(5);
    const count = t.count(-13, 0, -13, 13, 20, 13, STALKS), { maze } = await ask(t, "visit", { place: village });
    t.log("blocks of corn", count, "chests", chests.map((at) => at.y - y), "while somebody is there", maze);
    t.equal(maze, undefined, "what it became while somebody is there");
    t.equal(t.count(-13, 0, -13, 13, 20, 13, STALKS), count, "blocks of corn while somebody is there");
    player.teleport(t.at(46, 12, 0), { facingLocation: t.at(100, 12, 0) });
    await t.wait(5);
    const { maze: done } = await ask(t, "visit", { place: village });
    t.ok(done?.feet, `it isn't done: ${JSON.stringify(done)}`);
    t.ok(t.count(-13, 0, -13, 13, 20, 13, STALKS) > 2.5 * low.length, "the corn stays low");
    t.equal(chests.filter((at) => t.dimension.getBlock(at).typeId !== "minecraft:chest").length, 0, "chests that are gone");
    t.equal(chests.slice(0, 3).filter((at) => [1, 2].some((up) => t.dimension.getBlock({ ...at, y: at.y + up }).typeId === STALKS)).length, 0, "chests with corn on top");
}, { ticks: 4000, alone: true });

test("villagers near a corn maze", async (t) => {
    await wildLand(t);
    const { x, z } = t.at(0, 0, 0), { maze } = await ask(t, "build", { middle: { x, z }, turn: 0, number: 5 });
    const { x: fx, y: fy, z: fz } = t.relative(maze.feet), isInside = ({ location }) => Math.abs(location.x - maze.middle.x) < 12.5 && Math.abs(location.z - maze.middle.z) < 12.5;
    const all = ["villager_v2", "villager_v2", "villager_v2", "villager_v2", "iron_golem", "cat"].map((type, i) => t.spawn(M + type, Math.floor(fx) - 3 + i, Math.ceil(fy) + 1, Math.floor(fz) + 1));
    const counts = [];
    for (let n = 0; n < 24; n++) {
        await t.wait(100);
        counts.push(all.filter((one) => one.isValid && isInside(one)).length);
    }
    t.log("how many of 6 were in the maze every 5 seconds", counts, all.map((one) => (one.isValid ? `${one.typeId} ${JSON.stringify(t.relative(one.location))}` : "gone")));
    t.ok(all.slice(0, 5).every((one) => one.isValid), "somebody is gone");
}, { ticks: 6000 });

const HALF = 96, FLAT = -60;
/** How many places for villages were used already. */
let villages = 0;
/** Level land where the game would put a village, far from all other tests. Nothing marks flat land as new, so that is done here. Then something is built there. */
async function villageLand(t, builds) {
    const { places } = await ask(t, "villages", { from: { x: 0, z: -4000 }, far: 2500 }), [x, z] = places[villages++], dimension = t.dimension;
    await visit(t, { x, z }, HALF, async () => {
        const mark = BlockPermutation.resolve("minecraft:bedrock", { infiniburn_bit: true });
        for (let a = 0; a < 2 * HALF; a += 16) for (let c = 0; c < 2 * HALF; c += 16) dimension.getBlock({ x: x - HALF + a + 8, y: -64, z: z - HALF + c + 8 }).setPermutation(mark);
        builds((a, b, c, d, e, f, type) => dimension.fillBlocks(new BlockVolume({ x: x + a, y: FLAT + b, z: z + c }, { x: x + d, y: FLAT + e, z: z + f }), type));
    });
    return { x, z };
}
const boulders = (fill, all) => { for (const x of all) for (const z of [-72, -24, 24, 72]) fill(x - 1, 0, z - 1, x + 1, 1, z + 1, "minecraft:mossy_cobblestone"); };
const houses = (fill) => { for (const x of [0, 10, 20]) fill(x, 0, 0, x + 6, 4, 6, "minecraft:oak_planks"); };

test("boulders of mossy cobblestone are no village", async (t) => {
    const wild = await villageLand(t, (fill) => boulders(fill, [-72, -24, 24, 72])), none = (await ask(t, "why", { place: wild })).why, { maze } = await ask(t, "visit", { place: wild });
    t.log("land with 16 boulders", none, maze);
    const village = await villageLand(t, (fill) => { boulders(fill, [-72, -24]); houses(fill); }), some = (await ask(t, "why", { place: village })).why, { maze: beside } = await ask(t, "visit", { place: village });
    t.log("land with 3 houses and 8 boulders", some, beside);
    t.equal(none.houses, 0, "columns of houses in land with boulders");
    t.equal(maze, null, "the maze in land with boulders");
    t.equal(some.houses, 135, "columns of houses beside boulders, without their corners");
    const { feet, sight } = beside, far = { x: Math.max(village.x - feet.x, 0, feet.x - village.x - 27), z: Math.max(village.z - feet.z, 0, feet.z - village.z - 7) };
    t.ok(Math.hypot(far.x, far.z) <= 40, `the nearest house is ${Math.hypot(far.x, far.z)} blocks from the entrance`);
    t.ok((feet.x - sight.x) * (village.x + 13 - feet.x) + (feet.z - sight.z) * (village.z + 3 - feet.z) > 0, "the entrance looks away from the houses");
}, { ticks: 6000, alone: true });

test("nobody who was lost in a corn maze comes out in a wall, in lava or in front of a player", async (t) => {
    world.gameRules.doFireTick = false;
    const place = await villageLand(t, houses), { maze } = await ask(t, "visit", { place }), { feet, middle, sight } = maze, { dimension } = t;
    const blockAt = (x, y, z) => dimension.getBlock({ x: Math.floor(x), y: Math.floor(y), z: Math.floor(z) }), isFree = (x, z, high) => Array.from({ length: high }, (_, up) => blockAt(x, feet.y + up, z).isAir).every(Boolean);
    const away = (at) => Math.hypot(at.x - feet.x, at.z - feet.z), apart = (a, b) => Math.hypot(a.x - b.x, a.z - b.z), isInside = ({ location }) => Math.abs(location.x - middle.x - 0.5) < 12.5 && Math.abs(location.z - middle.z - 0.5) < 12.5;
    const fill = (from, [a, b, c, d, e, f], type) => dimension.fillBlocks(new BlockVolume({ x: Math.floor(from.x) + a, y: from.y + b, z: Math.floor(from.z) + c }, { x: Math.floor(from.x) + d, y: from.y + e, z: Math.floor(from.z) + f }), type);
    const out = { x: Math.sign(Math.round(feet.x - sight.x)), z: Math.sign(Math.round(feet.z - sight.z)) };
    await visit(t, middle, 48, async () => {
        // The middles of all free cells, 2 x 2 blocks each, the farthest first
        const cells = [];
        for (let i = 0; i < 8; i++) for (let k = 0; k < 8; k++) {
            const at = { x: middle.x + 3 * i - 10, y: feet.y, z: middle.z + 3 * k - 10 };
            if ([-1, 0].every((a) => [-1, 0].every((c) => isFree(at.x + a, at.z + c, 3)))) cells.push(at);
        }
        cells.sort((a, b) => away(b) - away(a));
        const first = cells[0], second = cells.find((at) => apart(at, first) > 15), [third, fourth] = cells.filter((at) => away(at) > 14 && apart(at, first) > 13 && apart(at, second) > 13);
        const stay = (type, at) => {
            const one = dimension.spawnEntity(M + type, at);
            one.addEffect("slowness", 20000, { amplifier: 255 });
            return one;
        };
        const lost = { "behind a wall": stay("villager_v2", first), "a golem behind a wall": stay("iron_golem", third), "a cat behind a wall": stay("cat", fourth), "behind lava": stay("villager_v2", second) };
        const full = Object.fromEntries(Object.entries(lost).map(([name, one]) => [name, t.health(one)])), at = (one) => (one.isValid ? { x: +(one.location.x - feet.x).toFixed(2), y: +(one.location.y - feet.y).toFixed(2), z: +(one.location.z - feet.z).toFixed(2) } : "gone");
        // Nobody is brought out as long as somebody is beside him, so two of them wait for what comes later
        const [watcher, ...others] = [{ x: feet.x + out.x * 6, y: feet.y, z: feet.z + out.z * 6 }, first, second].map((place) => {
            const player = t.player(0, 0, 0, { mode: GameMode.Creative });
            player.teleport(place, { dimension });
            return player;
        }), leave = (player) => player.teleport({ x: middle.x + 40, y: feet.y, z: middle.z + 40 }, { dimension }), wrong = [];
        await t.wait(2800);
        t.log("with a player in front of the entrance", Object.entries(lost).map(([name, one]) => [name, isInside(one), at(one)]));
        for (const [name, one] of Object.entries(lost)) if (!isInside(one)) wrong.push(`${name}: came out in front of a player`);
        /** Whether those who come out now are well a few seconds later. */
        const look = async (names) => {
            await t.until(() => names.every((name) => !lost[name].isValid || !isInside(lost[name])), 600, `all are out: ${names.map((name) => JSON.stringify(at(lost[name])))}`).catch((error) => wrong.push(error.message));
            const places = names.map((name) => at(lost[name]));
            await t.wait(80);
            for (const [i, name] of names.entries()) {
                const one = lost[name], health = one.isValid ? t.health(one) : 0, blocks = one.isValid ? [0.1, 0.9, 1.6].map((up) => blockAt(one.location.x, one.location.y + up, one.location.z).typeId) : [];
                t.log(name, "came out at", places[i], "and is at", at(one), "health", health, "of", full[name], "in", blocks);
                if (health < full[name] || blocks.some((type) => type !== "minecraft:air")) wrong.push(`${name}: has ${health} of ${full[name]} health in ${blocks.join()}`);
                else if (one.location.y !== feet.y) wrong.push(`${name}: stands ${one.location.y - feet.y} blocks above the ground`);
            }
        };
        fill(feet, [-2, 0, -2, 2, 4, 2], "minecraft:stone");
        leave(watcher);
        leave(others[0]);
        await look(Object.keys(lost).slice(0, 3));
        fill(feet, [-2, 0, -2, 2, 4, 2], "minecraft:air");
        fill(feet, [-1, -3, -1, 1, -1, 1], "minecraft:lava");
        leave(others[1]);
        await look(["behind lava"]);
        // Somebody who comes by command stands on two blocks there, and only one of them is taken
        fill(feet, [-1, -3, -1, 1, -1, 1], "minecraft:dirt");
        const beside = { x: feet.x - (Number.isInteger(feet.x) ? 1 : 0), y: feet.y, z: feet.z - (Number.isInteger(feet.z) ? 1 : 0) };
        fill(beside, [0, 0, 0, 0, 2, 0], "minecraft:stone");
        watcher.runCommand("cornmaze");
        await t.until(() => away(watcher.location) < 9, 2400, "the command brings somebody there");
        await t.wait(5);
        const { x, z } = watcher.location, touched = [-0.29, 0.29].flatMap((a) => [-0.29, 0.29].map((c) => blockAt(x + a, feet.y + 1, z + c).typeId));
        t.log("the command beside a wall", at(watcher), touched);
        if (touched.some((type) => type !== "minecraft:air")) wrong.push(`the command brings somebody into ${touched.join()}`);
        t.equal(wrong.join("; "), "", "what is wrong");
    });
}, { ticks: 9000, alone: true });
