// The cafe and its barista.
import { BlockVolume, Direction, GameMode, ItemStack, StructureRotation, system, world } from "@minecraft/server";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:", BARISTA = `${Q}barista`, PRESS = `${Q}french_press`, PAN = `${Q}pan`, POST = `${Q}barista_post`, FULL = `${Q}barista_bucket`, EMPTY = "minecraft:bucket";
const COFFEE = ["light", "mid", "dark"].map((roast) => `${Q}${roast}_roast_coffee`);
const MONSTERS = ["zombie", "husk", "drowned", "skeleton", "stray", "creeper", "spider", "enderman", "witch", "slime", "zombie_villager_v2", "pillager", "vindicator", "bogged", "parched"].map((name) => `minecraft:${name}`);
const r = (n) => Math.round(n * 100) / 100;
const short = (v) => v && [r(v.x), r(v.y), r(v.z)];
const isOf = (entity, family) => entity.getComponent("minecraft:type_family").hasTypeFamily(family);
const container = (player) => player.getComponent("minecraft:inventory").container;

/** The building in its own numbers: the same as those of src/main/structures/cafe.json, if the cafe is built with build(). */
const WIDE = 10, DEEP = 9;
const build = (t, options) => world.structureManager.place(`${Q}cafe`, t.dimension, t.at(-4, -1, -3), options);
/** Behind the window. */
const isInside = ({ x, y, z }) => x >= -2 && x < 0 && z >= 2 && z < 3 && y > -0.1 && y < 0.1;
const cell = ({ x, z }) => `${Math.floor(x)},${Math.floor(z)}`;
/** Whether the barista has anything left to trade. */
async function isSoldOut(t, barista) {
    barista.triggerEvent(`${Q}examine`);
    await t.wait(2);
    return barista.getProperty(`${Q}sold_out`);
}
/** What the barista holds up. Scripts can't read the hands of a mob, but commands can. */
function shown(barista) {
    barista.addTag("asked");
    const wares = ["minecraft:emerald", ...COFFEE, `${Q}coffee_sapling`, PAN, PRESS, `${Q}dark_roast_beans`];
    const found = wares.filter((item) => barista.dimension.runCommand(`testfor @e[tag=asked,hasitem={item=${item},location=slot.weapon.mainhand}]`).successCount);
    barista.removeTag("asked");
    return found.map((item) => item.split(":")[1]).join();
}
/** What the barista holds up for somebody who shows something: that is what it would give for it. It doesn't always look at once. */
async function gives(t, player, barista, item, amount) {
    t.hold(player, "minecraft:dirt");
    await t.wait(80);
    t.hold(player, item, amount);
    const all = new Set();
    for (let i = 0, left = 50; i < left; i++) {
        await t.wait(10);
        const now = shown(barista);
        if (now && !all.size) left = i + 16;
        if (now) all.add(now);
    }
    return [...all].sort().join("|");
}
/** What the add-on knows about a pan. */
async function inPan(t, x, y, z) {
    let answer;
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life_test:coffee" && JSON.parse(message).number === `${x} ${z}`) answer = JSON.parse(message);
    });
    system.sendScriptEvent(`${Q}coffee_ask`, JSON.stringify({ number: `${x} ${z}`, dimension: t.dimension.id, ...t.at(x, y, z) }));
    await t.until(() => answer, 10, "answer of the add-on");
    system.afterEvents.scriptEventReceive.unsubscribe(listener);
    return answer.beans;
}
/** Uses what a player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(player.selectedSlotIndex, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(10);
    return used;
}
/** Uses a block with an empty hand. */
async function touch(t, player, x, y, z, face = Direction.Up) {
    container(player).setItem(player.selectedSlotIndex, undefined);
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(6);
    const used = player.interactWithBlock(t.at(x, y, z), face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(10);
    return used;
}
const click = async (t, player, entity) => {
    player.lookAtEntity(entity);
    await t.wait(3);
    const used = player.interactWithEntity(entity);
    await t.wait(10);
    return used;
};
/** Somebody that the tests have as a structure: Rosa, who has sold everything, and Clara, who only has dark roast coffee left. Both are of level 3. */
function known(t, name, x, y, z) {
    world.structureManager.place(`mystructure:barista_${name}`, t.dimension, t.at(x, y, z), { includeEntities: true });
    return t.entities(BARISTA).find((one) => one.nameTag.toLowerCase() === name);
}

// ---- the building

const SIDES = ["north", "east", "south", "west"], SIGN = [2, 5, 3, 4];
/** The states of a block as if it was turned back by so many quarters. */
function turnedBack(states, quarters) {
    const back = (side) => SIDES[(SIDES.indexOf(side) + 4 - quarters) % 4];
    // The campfire still has the state of old worlds as well
    return Object.entries(states).filter(([name]) => name !== "direction").map(([name, value]) => {
        if (name === "minecraft:cardinal_direction") return [name, back(value)];
        if (name === "facing_direction") return [name, back(SIDES[SIGN.indexOf(value)])];
        if (name === "minecraft:block_face" && SIDES.includes(value)) return [name, SIDES.indexOf(back(value)) % 2 ? "x" : "z"];
        const side = name.startsWith("minecraft:connection_") && name.slice(21);
        return SIDES.includes(side) ? [`connection ${back(side)}`, value] : [name, value];
    }).map((state) => state.join(" ")).sort().join(", ");
}

test("the cafe is the same whichever way it looks", async (t) => {
    const ways = [StructureRotation.None, StructureRotation.Rotate90, StructureRotation.Rotate180, StructureRotation.Rotate270];
    const all = [];
    for (const [turns, rotation] of ways.entries()) {
        const at = t.at(-30 + 16 * turns, -1, 0);
        world.structureManager.place(`${Q}cafe`, t.dimension, at, { rotation });
        await t.wait(2);
        const blocks = {};
        for (let x = 0; x < WIDE; x++) for (let y = 0; y < 7; y++) for (let z = 0; z < DEEP; z++) {
            const [dx, dz] = [[x, z], [DEEP - 1 - z, x], [WIDE - 1 - x, DEEP - 1 - z], [z, WIDE - 1 - x]][turns];
            const block = t.dimension.getBlock({ x: at.x + dx, y: at.y + y, z: at.z + dz });
            // Grass below a block becomes dirt after a while
            blocks[`${x - 4},${y},${z - 3}`] = block.typeId === "minecraft:dirt" ? "minecraft:grass_block " : `${block.typeId} ${turnedBack(block.permutation.getAllStates(), turns)}`;
            if (!block.isAir && y > 0) console.info(`[CAFE] ${turns} ${x} ${y} ${z} ${dx} ${dz} ${block.typeId} ${JSON.stringify(block.permutation.getAllStates())}`);
        }
        all.push(blocks);
    }
    const wrong = Object.keys(all[0]).flatMap((place) => [1, 2, 3].filter((turns) => all[turns][place] !== all[0][place]).map((turns) => `${place} turned ${turns} times: ${all[turns][place]} instead of ${all[0][place]}`));
    t.log(Object.keys(all[0]).length, "places", wrong.length, "differ", wrong.slice(0, 8));
    t.equal(wrong.length, 0, "blocks that differ");
    await t.wait(60);
    const baristas = t.entities(BARISTA).map((one) => t.relative(one.location));
    t.log("baristas", baristas.map(short));
    for (const [x, z] of [[-26.5, 5.5], [-10.5, 3.5], [8.5, 3.5], [23.5, 6.5]]) t.ok(baristas.some((at) => Math.hypot(at.x - x, at.z - z) < 1.7), `the barista at ${x}, ${z}`);
    t.equal(baristas.length, 4, "baristas");
});

test("a cafe gets ready when somebody comes", async (t) => {
    build(t);
    t.equal(t.block(-1, 0, 2).typeId, POST, "what waits for the barista");
    t.equal(t.entities(BARISTA).length, 0, "baristas at first");
    // A tree that grew into it, and one beside it
    for (const [x, y, z] of [[2, 1, 1], [1, 4, 0], [3, 3, 4], [-4, 2, 0], [5, 3, 5]]) t.set(x, y, z, x % 2 ? "minecraft:acacia_leaves" : "minecraft:oak_leaves", { persistent_bit: true });
    for (const [x, y, z] of [[6, 2, 0], [0, 6, 0]]) t.set(x, y, z, "minecraft:acacia_leaves", { persistent_bit: true });
    await t.until(() => t.block(-1, 0, 2).isAir, 100, "it gets ready");
    const [barista, ...others] = t.entities(BARISTA);
    t.log("barista", short(t.relative(barista.location)), barista.getRotation());
    t.equal(others.length, 0, "more baristas");
    t.near(t.relative(barista.location).x, -0.5, 0.01, "x");
    t.near(t.relative(barista.location).z, 2.5, 0.01, "z");
    t.near(barista.getRotation().y, 0, 1, "it looks out of the window");
    t.ok(!isOf(barista, "villager") && isOf(barista, "barista"), "its families");
    t.equal(t.count(-4, 0, -3, 5, 5, 5, "minecraft:acacia_leaves") + t.count(-4, 0, -3, 5, 5, 5, "minecraft:oak_leaves"), 0, "leaves in the cafe");
    t.ok(!t.block(6, 2, 0).isAir && !t.block(0, 6, 0).isAir, "the leaves around it are gone");
    await t.wait(300);
    t.equal(t.entities(BARISTA).length, 1, "baristas later");
});

test("cafes that the game places itself, and their chests", async (t) => {
    const loot = [];
    for (let i = 0; i < 4; i++) world.structureManager.placeJigsawStructure(`${Q}cafe`, t.dimension, t.at(-32 + 18 * i, 160, 0), { ignoreStartHeight: true });
    await t.wait(40);
    const all = new BlockVolume(t.at(-45, 156, -14), t.at(45, 172, 14));
    const places = (type) => [...t.dimension.getBlocks(all, { includeTypes: [type] }, true).getBlockLocationIterator()];
    t.equal(places(PRESS).length, 4, "cafes");
    t.equal(t.dimension.getEntities({ type: BARISTA, location: t.at(0, 160, 0), maxDistance: 80 }).length, 4, "baristas");
    t.equal(places("minecraft:chest").length, 8, "chests");
    for (const chest of places("minecraft:chest")) {
        t.dimension.runCommand(`setblock ${chest.x} ${chest.y} ${chest.z} air destroy`);
        await t.wait(2);
        const items = t.dimension.getEntities({ type: "minecraft:item", location: chest, maxDistance: 3 });
        const inside = {};
        for (const { typeId, amount } of items.map((item) => item.getComponent("minecraft:item").itemStack)) if (typeId !== "minecraft:chest") inside[typeId.split(":")[1]] = (inside[typeId.split(":")[1]] ?? 0) + amount;
        items.forEach((item) => item.remove());
        loot.push(inside);
        t.log("chest", inside);
    }
    for (const [item, low, high] of /** @type {[string, number, number][]} */ ([["coffee_berries", 4, 10], ["light_roast_beans", 2, 5], ["mid_roast_beans", 1, 4], ["dark_roast_beans", 1, 3]])) {
        t.ok(loot.every((inside) => inside[item] >= low && inside[item] <= high), `${item} in every chest`);
    }
    const other = new Set(loot.flatMap(Object.keys));
    t.ok([...other].every((item) => /^coffee_|_beans$|^(bread|emerald|glass_bottle|wheat|apple|paper)$/.test(item)), `what else is in there: ${[...other]}`);
    t.equal(new Set(loot.map((inside) => JSON.stringify(inside))).size, 8, "chests that differ");
});

test("X chests", async (t) => {
    const top = { "minecraft:vertical_half": "top" }, out = [];
    const all = [["minecraft:air", {}], [`${Q}coffee_slab`, top], [`${Q}coffee_slab`, {}], ["minecraft:jungle_slab", top], ["minecraft:jungle_slab", {}], ["minecraft:stone", {}], [`${Q}coffee_planks`, {}], ["minecraft:glass", {}], ["minecraft:glass_pane", {}],
        ["minecraft:jungle_stairs", { upside_down_bit: true }], [`${Q}coffee_stairs`, top], [`${Q}coffee_fence`, {}], ["minecraft:jungle_fence", {}], ["minecraft:jungle_trapdoor", { upside_down_bit: true }], ["minecraft:jungle_trapdoor", {}], [`${Q}coffee_trapdoor`, {}], ["minecraft:brown_carpet", {}], ["minecraft:jungle_shelf", {}], ["minecraft:iron_bars", {}], ["minecraft:lantern", {}], ["minecraft:air", {}]];
    t.log("trapdoor", t.set(0, 3, 8, `${Q}coffee_trapdoor`) ?? "", t.block(0, 3, 8).permutation.getAllStates());
    for (const [i, [above, states]] of all.entries()) {
        const x = 2 * i - 20;
        t.set(x, 0, 1, "minecraft:trapped_chest", { "minecraft:cardinal_direction": "north" });
        t.set(x, 1, 1, above, states);
        const player = t.player(x, 0, -1);
        await t.wait(10);
        player.lookAtBlock(t.at(x, 0, 1));
        await t.wait(6);
        player.interactWithBlock(t.at(x, 0, 1), Direction.North);
        let most = 0;
        for (let k = 0; k < 8; k++) { await t.wait(1); most = Math.max(most, t.block(x, 0, 1).getRedstonePower() ?? 0); }
        player.stopInteracting();
        player.disconnect();
        await t.wait(5);
        out.push(`${above} ${JSON.stringify(t.block(x, 1, 1).permutation.getAllStates())}: ${most}`);
    }
    for (const line of out) t.log("opens", line);
}, { ticks: 1500, alone: true });

test("the press and the pans of a cafe work", async (t) => {
    build(t);
    const player = t.player(-2, 0, 5);
    await t.wait(60);
    t.hold(player, `${Q}mid_roast_beans`, 4);
    for (let i = 0; i < 2; i++) await use(t, player, -2, 1, 3);
    t.hold(player, new ItemStack("minecraft:potion"));
    await use(t, player, -2, 1, 3);
    await t.wait(260);
    t.log("press", t.block(-2, 1, 3).permutation.getAllStates());
    t.hold(player, "minecraft:glass_bottle");
    await use(t, player, -2, 1, 3);
    t.log("holds", t.held(player)?.typeId);
    t.equal(t.carried(player, COFFEE[1]), 1, "coffee");
    player.teleport(t.at(7.5, 0, 0.5));
    await t.wait(5);
    player.isSneaking = true;
    for (const [z, sum] of [[0, 5], [1, 14]]) {
        await touch(t, player, 5, 1, z, Direction.East);
        t.equal(t.carried(player, `${Q}coffee_berries`), sum, `berries out of the pan at ${z}`);
    }
}, { ticks: 1200 });

test("the berries of a cafe dry", async (t) => {
    world.setAbsoluteTime(6000);
    t.cleanup.push(() => world.setAbsoluteTime(6000));
    build(t);
    await t.wait(60);
    for (const [z, berries] of [[0, 5], [1, 9]]) {
        const beans = await inPan(t, 5, 1, z);
        t.ok(beans.length === berries && beans.every((sun) => sun > 0 && sun < 100), `the pan at ${z}: ${beans}`);
    }
    world.setAbsoluteTime(6000 + 3 * 24000);
    await t.wait(60);
    for (const [z, berries] of [[0, 5], [1, 9]]) {
        const beans = await inPan(t, 5, 1, z);
        t.log("after three days", beans);
        t.ok(beans.length === berries && beans.every((sun) => sun > 30000), `the pan at ${z} after three days`);
    }
}, { ticks: 400, alone: true });

// ---- where it stays

test("the barista stays behind the counter", async (t) => {
    build(t);
    const player = t.player(0, 0, 8);
    await t.wait(60);
    const [barista] = t.entities(BARISTA);
    const where = {};
    const watch = async (ticks) => {
        for (let i = 0; i < ticks; i += 10) {
            await t.wait(10);
            const at = t.relative(barista.location);
            where[cell(at)] = (where[cell(at)] ?? 0) + 1;
            t.ok(isInside(at), `it is at ${short(at)}`);
        }
    };
    await watch(4000);
    t.log("where it was", where);
    t.ok(Object.keys(where).length > 1, "it never moves");
    // Pushed out
    barista.teleport(t.at(3.5, 0, 8.5));
    await t.until(() => isInside(t.relative(barista.location)), 120, "it comes back");
    await t.wait(60);
    t.ok(isInside(t.relative(barista.location)), "it stays there");
    t.equal(t.entities(BARISTA).length, 1, "baristas");
}, { ticks: 5000 });

test("without a press it strolls around its home, and a press gives it work", async (t) => {
    const barista = t.spawn(BARISTA, 0, 0, 0);
    await t.until(() => isOf(barista, "villager"), 320, "it counts as a villager");
    const far = (x, z) => { const at = t.relative(barista.location); return Math.hypot(at.x - x, at.z - z); };
    let most = 0;
    const cells = new Set();
    const watch = async (ticks, x, z) => {
        most = 0;
        cells.clear();
        for (let i = 0; i < ticks; i += 10) {
            await t.wait(10);
            most = Math.max(most, far(x, z));
            cells.add(cell(t.relative(barista.location)));
        }
    };
    await watch(2000, 0.5, 0.5);
    t.log("at most", r(most), "away,", cells.size, "places");
    t.ok(most < 13 && cells.size > 10, "how it strolls");
    barista.teleport(t.at(7.5, 0, 0.5));
    await t.wait(2);
    t.set(2, 0, 0, PRESS);
    await t.until(() => !isOf(barista, "villager"), 210, "it starts to work");
    await t.until(() => far(0.5, 0.5) < 2, 120, "it goes back to its press");
    await watch(600, 0.5, 0.5);
    t.log("at work at most", r(most), "away,", cells.size, "places");
    t.ok(most < 2.6, "it goes away from its press");
    t.set(2, 0, 0, "minecraft:air");
    await t.until(() => isOf(barista, "villager"), 210, "it stops to work");
    // Somebody brings it to another place
    barista.teleport(t.at(30.5, 0, 0.5));
    await t.wait(120);
    const { x, z } = t.relative(barista.location);
    await watch(1000, x, z);
    t.log("at its new home at most", r(most), "away,", cells.size, "places");
    t.ok(most < 13 && cells.size > 5, "how it strolls around its new home");
    // And puts a press there
    const at = t.relative(barista.location);
    t.set(Math.floor(at.x) + 2, 0, Math.floor(at.z), PRESS);
    await t.until(() => !isOf(barista, "villager"), 210, "it works at the press that is near");
}, { ticks: 6000 });

test("monsters hunt a barista only where it has no press", async (t) => {
    const fence = (x, z) => {
        t.fill(x - 3, 0, z - 3, x + 3, 2, z + 3, "minecraft:glass");
        t.fill(x - 2, 0, z - 2, x + 2, 2, z + 2, "minecraft:air");
    };
    const all = [[-15, "minecraft:husk", false], [-5, "minecraft:husk", true], [5, "minecraft:vindicator", false], [15, "minecraft:vindicator", true]].map(([x, monster, works]) => {
        fence(x, 0);
        if (works) t.set(x - 2, 0, -2, PRESS);
        return { x, monster, barista: t.spawn(BARISTA, x, 0, 0) };
    });
    // Without a player near the monsters would be gone at once
    t.player(0, 0, 10, { mode: GameMode.Creative });
    await t.until(() => isOf(all[0].barista, "villager") && isOf(all[2].barista, "villager"), 320, "they count as villagers");
    t.equal(all.map(({ barista }) => isOf(barista, "villager")).join(), "true,false,true,false", "who counts as a villager");
    const monsters = all.map(({ x, monster }) => t.spawn(monster, x + 2, 0, 2));
    await t.wait(500);
    const health = all.map(({ barista }) => (barista.isValid ? t.health(barista) : 0));
    t.log("health", health);
    t.ok(monsters.every((monster) => monster.isValid), "all monsters are still there");
    t.ok(health[0] < 20 && health[2] < 20, "nobody hunts it without a press");
    t.equal(`${health[1]} ${health[3]}`, "20 20", "its health at a press");
}, { ticks: 1000 });

// ---- trading

test("what a barista trades", async (t) => {
    const player = t.player(0, 0, 3), barista = t.spawn(BARISTA, 0, 0, 0);
    await t.wait(20);
    t.equal(await isSoldOut(t, barista), false, "sold out");
    t.equal(await gives(t, player, barista, "minecraft:emerald", 20), "light_roast_coffee", "for emeralds");
    t.equal(await gives(t, player, barista, `${Q}coffee_berries`, 20), "emerald", "for berries");
    t.equal(await gives(t, player, barista, `${Q}dark_roast_beans`, 20), "", "for dark roast beans, before it has learned more");
    t.equal(await click(t, player, barista), true, "a click opens the trades");
}, { ticks: 1500 });

test("new supplies twice a day", async (t) => {
    const player = t.player(0, 0, 3);
    t.set(-2, 0, 0, PRESS);
    const rosa = known(t, "rosa", 0, 0, 0);
    await t.wait(110);
    t.equal(await isSoldOut(t, rosa), true, "sold out");
    t.equal(await gives(t, player, rosa, "minecraft:emerald", 20), "", "for emeralds, when it is sold out");
    const now = world.getAbsoluteTime();
    world.setAbsoluteTime(now + 11000);
    await t.wait(120);
    t.equal(await isSoldOut(t, rosa), true, "sold out a while later");
    world.setAbsoluteTime(now + 24000);
    await t.wait(150);
    t.equal(await isSoldOut(t, rosa), false, "sold out half a day later");
    const offered = new Set();
    for (const [item, what] of [["minecraft:emerald", "emeralds"], [`${Q}coffee_berries`, "berries"], [`${Q}light_roast_beans`, "light"], [`${Q}mid_roast_beans`, "mid"]]) offered.add(`${what}: ${await gives(t, player, rosa, item, 20)}`);
    t.log("gives", [...offered]);
    t.equal(rosa.nameTag, "Rosa", "name");
}, { ticks: 3000, alone: true });

// ---- the bucket

test("a barista in a bucket is still the same", async (t) => {
    const player = t.player(0, 0, 3), clara = known(t, "clara", 0, 0, 0);
    await t.wait(110);
    clara.getComponent("minecraft:health").setCurrentValue(13);
    t.equal(await gives(t, player, clara, "minecraft:emerald", 20), "dark_roast_coffee", "what is left");
    t.hold(player, EMPTY, 3);
    await click(t, player, clara);
    t.log("holds", t.held(player)?.typeId, t.held(player)?.amount, "has", t.carried(player, FULL));
    t.equal(t.entities(BARISTA, 500).length, 0, "baristas while it is in the bucket");
    t.equal(t.carried(player, EMPTY), 2, "empty buckets");
    t.equal(t.carried(player, FULL), 1, "full buckets");
    const slot = Array.from({ length: 36 }, (_, i) => i).find((i) => container(player).getItem(i)?.typeId === FULL);
    const bucket = container(player).getItem(slot);
    t.log("lore", bucket.getLore());
    t.ok(bucket.getLore().join().includes("Clara"), "its name on the bucket");
    container(player).setItem(slot, undefined);
    t.hold(player, bucket);
    player.teleport(t.at(8.5, 0, 3.5));
    await t.wait(20);
    await use(t, player, 8, -1, 0);
    t.equal(t.held(player)?.typeId, EMPTY, "what is left in the hand");
    const [again, ...others] = t.entities(BARISTA);
    t.log("again", again?.nameTag, again && t.health(again), again && short(t.relative(again.location)), again?.getRotation());
    t.equal(others.length, 0, "more baristas");
    t.equal(again.nameTag, "Clara", "name");
    t.equal(t.health(again), 13, "health");
    t.equal(world.structureManager.getWorldStructureIds().filter((id) => id.startsWith(BARISTA)).length, 0, "what is still kept of it");
    t.equal(await gives(t, player, again, "minecraft:emerald", 20), "dark_roast_coffee", "what is left afterwards");
}, { ticks: 2000, alone: true });

test("a bucket takes the barista out of a cafe", async (t) => {
    build(t);
    const player = t.player(-1, 0, 4);
    await t.wait(60);
    t.hold(player, EMPTY);
    await click(t, player, t.entities(BARISTA)[0]);
    t.equal(t.held(player)?.typeId, FULL, "what the player holds");
    t.equal(t.entities(BARISTA).length, 0, "baristas");
    t.set(12, 0, 4, PRESS);
    player.teleport(t.at(12.5, 0, 7.5));
    await t.wait(20);
    await use(t, player, 12, -1, 5);
    t.equal(t.entities(BARISTA).length, 1, "baristas at the new press");
    await t.wait(300);
    t.ok(!isOf(t.entities(BARISTA)[0], "villager"), "it works there");
    t.equal(t.entities(BARISTA).length, 1, "no new one comes into the cafe");
}, { ticks: 900 });

test("buckets in other hands", async (t) => {
    const count = () => t.entities(BARISTA).length;
    t.spawn(BARISTA, 0, 0, 0);
    await t.wait(20);
    const visitor = t.player(0, 0, 3, { mode: GameMode.Adventure });
    await t.wait(10);
    t.hold(visitor, EMPTY);
    await click(t, visitor, t.entities(BARISTA)[0]);
    t.equal(`${t.held(visitor)?.typeId} ${count()}`, `${EMPTY} 1`, "in adventure mode");
    visitor.disconnect();
    await t.wait(5);
    const creator = t.player(0, 0, 3, { mode: GameMode.Creative });
    await t.wait(10);
    t.hold(creator, EMPTY);
    await click(t, creator, t.entities(BARISTA)[0]);
    t.equal(`${t.carried(creator, FULL)} ${count()}`, "1 0", "in creative mode");
    const slot = Array.from({ length: 36 }, (_, i) => i).find((i) => container(creator).getItem(i)?.typeId === FULL);
    const bucket = container(creator).getItem(slot);
    for (let i = 0; i < 36; i++) container(creator).setItem(i, undefined);
    // Not into a hole that is too small, and not into water
    t.fill(8, 0, -1, 10, 2, 1, "minecraft:stone");
    t.set(9, 0, 1, "minecraft:air");
    t.fill(-10, 0, -1, -8, 0, 1, "minecraft:water");
    t.hold(creator, bucket);
    creator.teleport(t.at(9.5, 0, 4.5));
    await t.wait(20);
    await use(t, creator, 9, -1, 1);
    t.equal(`${t.held(creator)?.typeId} ${count()}`, `${FULL} 0`, "in a hole");
    creator.teleport(t.at(-8.5, 0, 4.5));
    await t.wait(20);
    await use(t, creator, -9, -1, 1);
    t.equal(`${t.held(creator)?.typeId} ${count()}`, `${FULL} 0`, "in water");
    creator.teleport(t.at(0.5, 0, 4.5));
    await t.wait(20);
    await use(t, creator, 0, -1, 2);
    t.equal(`${t.held(creator)?.typeId} ${count()}`, `${EMPTY} 1`, "in creative mode, put down");
    // One from the creative menu
    t.hold(creator, FULL);
    await use(t, creator, 2, -1, 2);
    t.equal(`${t.held(creator)?.typeId} ${count()}`, `${EMPTY} 2`, "a bucket that nobody was in");
}, { ticks: 900 });

// ---- at night, and after a break

test("a night in the cafe", async (t) => {
    build(t);
    await t.wait(60);
    const [barista] = t.entities(BARISTA), { dimension } = t;
    const player = t.player(28, 0, 0, { mode: GameMode.Creative });
    dimension.runCommand("gamerule domobspawning true");
    world.setTimeOfDay(18000);
    t.cleanup.push(() => {
        dimension.runCommand("gamerule domobspawning false");
        world.setTimeOfDay(6000);
    });
    await t.wait(20);
    const light = {};
    for (const [name, places] of Object.entries({
        inside: [-2, -1, 1, 2].flatMap((x) => [0, 1, 2].map((z) => [x, 0, z])), terrace: [-2, 0, 2].map((x) => [x, 0, 5]), roof: [-4, -2, 0, 2, 4].flatMap((x) => [-3, 0, 2].map((z) => [x, 4, z])), front: [-2, 0, 2].map((x) => [x, 5, 3]),
    })) light[name] = places.map(([x, y, z]) => dimension.getLightLevel(t.at(x, y, z))).join(" ");
    t.log("light at night", light, "difficulty", world.getDifficulty());
    for (const [i, name] of ["zombie", "husk", "pillager", "vindicator", "skeleton", "spider"].entries()) t.spawn(`minecraft:${name}`, i * 2 - 4, 0, 8);
    const baby = t.spawn("minecraft:zombie", 0, 0, 6);
    baby.triggerEvent("minecraft:as_baby");
    const seen = { inside: 0, roof: 0, terrace: 0 }, spawned = new Set();
    for (let i = 0; i < 600; i++) {
        await t.wait(10);
        for (const monster of dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 60 }).filter((one) => MONSTERS.includes(one.typeId))) {
            const { x, y, z } = t.relative(monster.location);
            spawned.add(monster.id);
            if (x < -3 || x > 4 || z < -2 || z > 6) continue;
            if (y > 2.5) seen.roof++;
            else if (z > 4) seen.terrace++;
            else if (y > -0.5 && z < 3) { seen.inside++; if (seen.inside < 5) t.log("inside", monster.typeId, short({ x, y, z })); }
        }
        if (i % 100 === 0) t.log(i * 10, "ticks", spawned.size, "monsters", seen, "barista", t.health(barista), short(t.relative(barista.location)));
    }
    t.log(spawned.size, "monsters came", seen, "barista", t.health(barista), short(t.relative(barista.location)), "player", player.isValid);
    t.ok(spawned.size > 12, "monsters that came");
    t.equal(seen.inside, 0, "monsters inside");
    t.equal(t.health(barista), 20, "its health");
    t.ok(isInside(t.relative(barista.location)), "where it is");
}, { ticks: 7000, alone: true });

restartTest("a cafe and a bucket after the world was closed", async (t) => {
    build(t);
    const player = t.player(12, 0, 3), clara = known(t, "clara", 12, 0, 0);
    await t.wait(110);
    clara.getComponent("minecraft:health").setCurrentValue(7);
    t.hold(player, EMPTY);
    await click(t, player, clara);
    t.equal(t.held(player)?.typeId, FULL, "what the player holds");
    t.set(16, 0, 0, "minecraft:chest");
    t.block(16, 0, 0).getComponent("minecraft:inventory").container.setItem(0, t.held(player));
    const [barista] = t.entities(BARISTA);
    t.equal(t.entities(BARISTA).length, 1, "baristas before");
    await t.together();
    await t.wait(CLOSING - 20);
    return { id: barista.id };
}, async (t, { id }) => {
    await t.wait(150);
    const all = t.entities(BARISTA);
    t.log("baristas", all.map((one) => [one.id, short(t.relative(one.location))]));
    t.equal(all.map((one) => one.id).join(), id, "the barista of the cafe");
    t.ok(isInside(t.relative(all[0].location)) && !isOf(all[0], "villager"), "it is at its place");
    const player = t.player(12, 0, 3);
    await t.wait(20);
    t.hold(player, t.block(16, 0, 0).getComponent("minecraft:inventory").container.getItem(0));
    await use(t, player, 12, -1, 0);
    const clara = t.entities(BARISTA).find((one) => one.id !== id);
    t.equal(`${clara?.nameTag} ${clara && t.health(clara)}`, "Clara 7", "who was in the bucket");
}, { ticks: 1200 });
