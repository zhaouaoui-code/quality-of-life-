// A world that was made with the release that players have. tools/oldworld.py closes it, puts the new one in, and opens it again, twice.
// The second part of each test runs both times, and what it does to the old things comes the last time.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// real: players
import { BlockTypes, BlockVolume, Direction, EntityTypes, EquipmentSlot, GameMode, ItemStack, StructureSaveMode, system, world } from "@minecraft/server";
import { CLOSING, restartTest as twoParts } from "./harness.js";
import { Q, blockText, contents, differences, mobParts, ownItems, permutations, read, stackText, stacksOf, write } from "./oldthings.js";

const AGAIN = { times: 2, ticks: 2400 }, LAST = 2;
const M = "minecraft:";
/** These go away on their own. */
const PASSING = /fading_soul_fire|gremlin_glow|_roots/;

/** Like in the harness, but the land is there a little longer before anything happens on it. */
const restartTest = (name, before, after, options) => twoParts(name, before, async (t, data) => {
    await t.wait(40);
    return after(t, data);
}, options);

/** Says everything that is different, and fails if that is anything. */
function same(t, before, after, what) {
    const found = differences(before, after);
    t.log(`${what}: ${Object.keys(before).length} before, ${Object.keys(after).length} now, ${found.length} different`);
    for (const line of found.slice(0, 12)) t.log("DIFFERENT", line.slice(0, 900));
    t.equal(found.length, 0, `different ${what}`);
}

/** All blocks between two corners that are not air, with all of their states. */
function blocksBetween(t, [x1, y1, z1], [x2, y2, z2]) {
    const all = {};
    for (const place of t.dimension.getBlocks(new BlockVolume(t.at(x1, y1, z1), t.at(x2, y2, z2)), { excludeTypes: [`${M}air`] }).getBlockLocationIterator()) {
        const { x, y, z } = t.relative(place);
        all[`${x} ${y} ${z}`] = blockText(t.dimension.getBlock(place).permutation);
    }
    return all;
}

/** The same numbers every time. */
function dice(seed) {
    return (sides) => {
        seed = (seed * 1103515245 + 12345) % 2147483648;
        return Math.floor(seed / 65536) % sides;
    };
}

restartTest("blocks in each of their states", async (t) => {
    const types = BlockTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q)).sort(), all = types.flatMap(permutations);
    t.log(types.length, "blocks with", all.length, "states:", types.map((type) => `${type.replace(Q, "")} ${permutations(type).length}`).join(", "));
    t.ok(types.length === 17 && all.length > 1500, "not all blocks of the old version are here");
    // The player saved them in a structure
    const saved = world.structureManager.createEmpty("old:states", { x: 40, y: 1, z: 40 }, StructureSaveMode.World);
    all.forEach((permutation, i) => saved.setBlockPermutation({ x: i % 40, y: 0, z: Math.floor(i / 40) }, permutation));
    write("states", all.map(blockText));
    // Each of them stands alone, and most wires and fuses turn into the same then
    t.fill(-39, 4, -39, 39, 4, 39, `${M}stone`);
    all.forEach((permutation, i) => t.block((i % 39) * 2 - 38, i < 1521 ? 5 : 7, Math.floor(i / 39) % 39 * 2 - 38).setPermutation(permutation));
    // And two lands full of steps with wires and with gunpowder, which are connected in all ways
    for (const [type, from] of [["copper_wire", -30], ["gunpowder_fuse", 2]]) {
        const roll = dice(7);
        for (let x = from; x < from + 28; x++) for (let z = -14; z < 14; z++) {
            const high = roll(4) ? 0 : 1;
            if (high) t.set(x, 0, z, `${M}stone`);
            if (roll(5)) t.set(x, high, z, Q + type);
        }
    }
    await t.wait(700);
    await t.together();
    await t.wait(CLOSING);
    const land = blocksBetween(t, [-39, -1, -39], [39, 7, 39]);
    write("land", land);
    t.log("in the land", Object.keys(land).length, "and", new Set(Object.values(land)).size, "that look different");
}, async (t) => {
    const before = read("land"), passing = Object.keys(before).filter((key) => PASSING.test(before[key]));
    for (const key of passing) delete before[key];
    const now = blocksBetween(t, [-39, -1, -39], [39, 7, 39]);
    for (const key of passing) delete now[key];
    same(t, before, now, "blocks in the land");
    const saved = world.structureManager.get("old:states"), all = read("states");
    t.ok(saved, "the structure is gone");
    same(t, all, all.map((_, i) => { const found = saved.getBlockPermutation({ x: i % 40, y: 0, z: Math.floor(i / 40) }); return found && blockText(found); }), "blocks in the structure");
    if (t.round < LAST) return;
    // A change beside each of them makes them look again what they are connected to, and the new version has to come to the same
    const beside = new Set(Object.keys(before).filter((key) => /copper_wire|gunpowder_fuse/.test(before[key])));
    for (const key of beside) {
        const [x, y, z] = key.split(" ").map(Number), free = t.block(x, y + 1, z);
        if (!free?.isAir) continue;
        free.setType(`${M}stone`);
        free.setType(`${M}air`);
    }
    await t.wait(20);
    const after = blocksBetween(t, [-39, -1, -39], [39, 7, 39]);
    for (const key of passing) delete after[key];
    same(t, before, after, "blocks in the land after changes beside them");
    t.fill(-39, 20, -39, 39, 20, 39, `${M}stone`);
    world.structureManager.place(saved, t.dimension, t.at(-20, 21, -20));
    await t.wait(2);
    const count = (texts) => { const sums = {}; for (const text of texts) { const type = text.split("[")[0]; if (!PASSING.test(type)) sums[type] = (sums[type] ?? 0) + 1; } return sums; };
    same(t, count(all), count(Object.values(blocksBetween(t, [-20, 21, -20], [19, 21, 19]))), "blocks that come out of the structure");
}, AGAIN);

/** What an armor stand wears. Scripts can only ask whether it does. */
const WORN = { "armor.head": `${Q}sea_diamond_helmet`, "armor.chest": `${Q}swift_iron_chestplate`, "armor.legs": `${Q}aether_golden_leggings`, "armor.feet": `${Q}leaping_netherite_boots` };
const stillWorn = (stand) => Object.entries(WORN).filter(([slot, item]) => stand.runCommand(`testfor @s[hasitem={item=${item},location=slot.${slot}}]`).successCount).length;
restartTest("items in chests", async (t) => {
    const stacks = ownItems().flatMap(stacksOf), pouch = new ItemStack(`${Q}shuriken_pouch_filled`), named = new ItemStack(`${Q}obsidian_shuriken`, 7), bundle = new ItemStack(`${M}bundle`);
    named.nameTag = "Old star";
    for (const stack of [new ItemStack(`${Q}obsidian_shuriken`, 64), named]) pouch.getComponent("minecraft:inventory").container.addItem(stack);
    for (const type of ["swift_iron_boots", "goldfish", "shuriken_pouch"]) bundle.getComponent("minecraft:inventory").container.addItem(new ItemStack(Q + type));
    stacks.push(pouch, bundle);
    const chests = [];
    for (let i = 0; i < stacks.length; i += 27) {
        const at = [(chests.length % 8) * 2, 0, Math.floor(chests.length / 8) * 2];
        t.set(...at, chests.length % 2 ? `${M}barrel` : `${M}undyed_shulker_box`);
        const container = t.block(...at).getComponent("minecraft:inventory").container;
        stacks.slice(i, i + 27).forEach((stack, slot) => container.setItem(slot, stack));
        chests.push(at);
    }
    world.structureManager.createFromWorld("old:chests", t.dimension, t.at(0, 0, 0), t.at(15, 0, 8), { includeEntities: false, saveMode: StructureSaveMode.World });
    // Some lie on the ground, and others are worn by an armor stand and held by a mob
    const lying = t.dimension.spawnItem(stacks[1], t.at(-10.5, 1, 0.5));
    lying.clearVelocity();
    const stand = t.spawn(`${M}armor_stand`, -10, 0, 5);
    for (const [slot, type] of Object.entries(WORN)) stand.runCommand(`replaceitem entity @s slot.${slot} 0 ${type}`);
    t.equal(stillWorn(stand), 4, "pieces of armor on the stand");
    await t.together();
    await t.wait(CLOSING);
    const all = {};
    chests.forEach((at, i) => { for (const [slot, text] of Object.entries(contents(t.block(...at).getComponent("minecraft:inventory").container))) all[`${i}/${slot}`] = text; });
    write("items", { all, lying: stackText(lying.getComponent("minecraft:item").itemStack) });
    t.log(ownItems().length, "items,", Object.keys(all).length, "stacks in", chests.length, "chests, such as", all["0/1"]);
    t.equal(Object.keys(all).length, stacks.length, "stacks in the chests");
    return chests;
}, async (t, chests) => {
    const { all, lying } = read("items"), now = {};
    const look = (into, place) => chests.forEach((at, i) => { for (const [slot, text] of Object.entries(contents(place(...at).getComponent("minecraft:inventory").container))) into[`${i}/${slot}`] = text; });
    look(now, (x, y, z) => t.block(x, y, z));
    same(t, all, now, "stacks in chests");
    const stand = t.entities(`${M}armor_stand`)[0];
    t.ok(stand, "the armor stand is gone");
    t.equal(stillWorn(stand), 4, "pieces of armor on the stand");
    const drops = t.entities(`${M}item`).map((entity) => stackText(entity.getComponent("minecraft:item").itemStack));
    same(t, [lying], drops, "items on the ground");
    if (t.round < LAST) return chests;
    // What is made now has to go onto the same stack as an old one
    const old = ownItems().filter((type) => new ItemStack(type).maxAmount > 1 && Object.values(all).some((text) => JSON.parse(text).type === type)), apart = [];
    t.set(20, 0, 0, `${M}chest`);
    const { container } = t.block(20, 0, 0).getComponent("minecraft:inventory");
    for (const type of old) {
        const [i, slot] = Object.keys(all).find((key) => JSON.parse(all[key]).type === type && !JSON.parse(all[key]).name).split("/").map(Number), stack = t.block(...chests[i]).getComponent("minecraft:inventory").container.getItem(slot);
        container.clearAll();
        stack.amount = 1;
        container.addItem(stack);
        container.addItem(new ItemStack(type));
        if (container.getItem(0).amount !== 2) apart.push(type);
    }
    t.log(old.length, "items go onto old ones, except", apart);
    t.equal(apart.length, 0, "items that don't go onto old ones");
    t.fill(0, 20, 0, 15, 20, 8, `${M}air`);
    world.structureManager.place("old:chests", t.dimension, t.at(0, 20, 0));
    await t.wait(2);
    const copied = {};
    look(copied, (x, y, z) => t.block(x, y + 20, z));
    same(t, all, copied, "stacks in chests out of a structure");
    return chests;
}, AGAIN);

/** Those that don't live, or that only live for a moment, or that have a test of their own. */
const NO_MOB = /_ball$|_bomb$|dynamite$|^primed_|^gas_|scare$|earthquake|shuriken|shulker_bullet|^thors_hammer$|shroomlord/;
const pen = (i) => [(i % 9) * 8 - 32, 0, Math.floor(i / 9) * 8 - 28];
async function makeMobs(t, types) {
    for (const [i, [type, born]] of types.entries()) {
        const [x, y, z] = pen(i);
        t.fill(x - 2, y, z - 2, x + 2, y + 4, z + 2, `${M}bedrock`);
        t.fill(x - 1, y, z - 1, x + 1, y + 3, z + 1, type === `${Q}wave` ? `${M}water` : `${M}air`);
        const mob = t.dimension.spawnEntity(type, t.at(x + 0.5, y, z + 0.5), born ? { spawnEvent: "minecraft:entity_born" } : {});
        mob.nameTag = `Old ${i}`;
        mob.addTag(`old ${i}`);
    }
    await t.wait(20);
    for (const [i] of types.entries()) {
        const mob = named(t, i), health = mob?.getComponent("minecraft:health");
        // Not as healthy as new ones
        if (health && i % 2) health.setCurrentValue(health.effectiveMax - 1);
    }
}
/** Ties every third of them to a fence. */
async function tie(t, types) {
    const player = t.player(0, 0, 38);
    for (const i of types.keys()) {
        const [x, y, z] = pen(i), mob = named(t, i);
        if (i % 3 || !mob.hasComponent("minecraft:leashable")) continue;
        t.set(x + 1, y, z + 1, `${M}oak_fence`);
        for (let n = 0; n < 10 && !lead(mob); n++) {
            player.teleport(t.at(x - 0.3, y, z - 0.3), { facingLocation: mob.location });
            t.hold(player, `${M}lead`, 2);
            await t.wait(2);
            player.interactWithEntity(mob);
            await t.wait(2);
        }
        player.lookAtBlock(t.at(x + 1, y, z + 1));
        await t.wait(3);
        player.interactWithBlock(t.at(x + 1, y, z + 1), Direction.North);
        await t.wait(2);
        player.stopInteracting();
        await t.wait(5);
    }
    player.disconnect();
}
const named = (t, i) => t.dimension.getEntities({ tags: [`old ${i}`] })[0];
/** What a leash is tied to. */
const lead = (mob) => { const leash = mob.getComponent("minecraft:leashable"); return leash?.isLeashed ? leash.leashHolder?.typeId ?? "unknown" : undefined; };
/** What is in one of them, as texts with names. */
function mobsIn(t, types) {
    const all = {};
    types.forEach(([type], i) => {
        const mob = named(t, i);
        if (!mob) all[`${i} ${type}`] = "gone";
        else for (const [name, text] of Object.entries({ ...mobParts(mob), lead: lead(mob) })) all[`${i} ${type} ${name}`] = text;
    });
    return all;
}
/** They move and breathe, so this can be different. */
const MOVING = / (movement|underwater_movement|breathable|health|ground_offset|is_ignited|ageable)$/;
function checkMobs(t, types) {
    const { mobs, places } = read(`mobs ${t.entry.name}`), now = mobsIn(t, types);
    t.log(types.length, "mobs,", Object.keys(mobs).filter((name) => name.endsWith(" lead") && mobs[name]).length, "on a lead");
    for (const name of Object.keys(mobs)) if (MOVING.test(name) && mobs[name] !== now[name]) t.log("changed", name, mobs[name], "->", now[name]);
    for (const list of [mobs, now]) for (const name of Object.keys(list)) if (MOVING.test(name) && !name.endsWith("health")) delete list[name];
    same(t, mobs, now, "parts of mobs");
    places.forEach((place, i) => { const at = named(t, i).location; t.ok(Math.hypot(at.x - place.x, at.z - place.z) < 4 && Math.abs(at.y - place.y) < 4, `${types[i][0]} is somewhere else`); });
}
/** Whether old ones have the same parts as those that come now. */
async function compareWithNew(t, types) {
    const news = [];
    for (const [i, [type, born]] of types.entries()) {
        const [x, y, z] = pen(i), old = mobParts(named(t, i));
        named(t, i).remove();
        const mob = t.dimension.spawnEntity(type, t.at(x + 0.5, y, z + 0.5), born ? { spawnEvent: "minecraft:entity_born" } : {});
        mob.nameTag = `Old ${i}`;
        mob.addTag(`old ${i}`);
        news.push([type, old]);
    }
    await t.wait(20);
    const before = {}, after = {};
    news.forEach(([type, old], i) => {
        for (const [list, parts] of [[before, old], [after, mobParts(named(t, i))]]) for (const [name, text] of Object.entries(parts)) if (!MOVING.test(` ${name}`)) list[`${i} ${type} ${name}`] = text;
    });
    same(t, before, after, "parts of old mobs and new ones");
}
const mobTypes = () => EntityTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q) && !NO_MOB.test(id.replace(Q, ""))).sort();

restartTest("mobs", async (t) => {
    const types = [...mobTypes().map((id) => [id, false]), ...["red", "brown", "crimson", "warped"].map((kind) => [`${Q}${kind}_mushling`, true]), [`${M}goat`, false], [`${M}goat`, true]];
    t.log(types.length, "mobs", types.map(([type, born]) => type.replace(Q, "") + (born ? " (young)" : "")).join(", "));
    await makeMobs(t, types);
    await tie(t, types);
    await t.together();
    await t.wait(CLOSING);
    write(`mobs ${t.entry.name}`, { mobs: mobsIn(t, types), places: types.map((_, i) => named(t, i)?.location) });
    t.ok(types.every((_, i) => named(t, i)), "some are gone before the world was closed");
    return types;
}, async (t, types) => {
    checkMobs(t, types);
    if (t.round === LAST) await compareWithNew(t, types);
    return types;
}, AGAIN);

restartTest("mobs of the Nether", async (t) => {
    const types = [`${M}hoglin`, `${M}piglin`, `${Q}nether_ore_jock`, `${Q}nether_gold_gremlin`, `${Q}graze`].flatMap((type) => (type.startsWith(M) ? [[type, false], [type, true]] : [[type, false]]));
    await makeMobs(t, types);
    await t.together();
    await t.wait(CLOSING);
    write(`mobs ${t.entry.name}`, { mobs: mobsIn(t, types), places: types.map((_, i) => named(t, i)?.location) });
    return types;
}, async (t, types) => {
    checkMobs(t, types);
    return types;
}, { ...AGAIN, dimension: "nether" });

/** Uses what a simulated player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(0, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(3);
    return used;
}
const state = (block, name) => block.permutation.getState(Q + name);
const strike = (t, x, y, z) => t.dimension.spawnEntity(`${M}lightning_bolt`, t.at(x + 0.5, y, z + 0.5));
const places = (t, size, types, low = -1, high = 40) => [...t.dimension.getBlocks(new BlockVolume(t.at(-size, low, -size), t.at(size, high, size)), { includeTypes: types }, true).getBlockLocationIterator()];

restartTest("wires, batteries, resistors and a hammer", async (t) => {
    const player = t.player(0, 0, 30);
    // A full battery with a floor
    t.fill(-10, -1, -30, -5, -1, -25, `${M}iron_block`);
    for (let x = -12; x <= -10; x++) t.set(x, 0, -28, `${Q}copper_wire`);
    t.set(-13, 0, -28, `${Q}battery`, { [`${Q}on`]: true });
    for (const _ of [1, 2]) strike(t, -13, 1, -28);
    // One with the lightning of a single strike that is off, and a coil
    t.set(0, 0, -28, `${Q}battery`, { [`${Q}on`]: false });
    t.set(1, 0, -28, `${Q}copper_wire`);
    t.set(2, 0, -28, `${Q}tesla_coil`);
    strike(t, 0, 1, -28);
    // A coil that is charged
    t.set(10, 0, -28, `${Q}tesla_coil`);
    strike(t, 10, 1, -28);
    // A long wire from a lightning rod over a lever and an open resistor to a coil
    t.set(-34, 0, 0, `${M}lightning_rod`, { facing_direction: 1 });
    for (let x = -33; x <= 33; x++) t.set(x, 0, 0, `${Q}copper_wire`);
    t.set(0, 0, 0, `${M}lever`, { lever_direction: "up_east_west", open_bit: true });
    t.set(20, 0, 0, `${Q}resistor`, { [`${Q}axis`]: "x", [`${Q}open`]: true });
    t.set(34, 0, 0, `${Q}tesla_coil`);
    // Resistors that wait for a signal
    for (const x of [-20, -10]) t.set(x, 0, 15, `${Q}resistor`, { [`${Q}axis`]: "x" });
    t.set(-20, 0, 17, `${M}lever`, { lever_direction: "up_north_south" });
    t.set(-20, 0, 16, `${M}redstone_wire`);
    t.set(-10, 0, 16, `${M}stone`);
    t.set(-10, 0, 17, `${M}lever`, { lever_direction: "south" });
    // A hammer that somebody put down, and that lightning struck
    const hammer = new ItemStack(`${Q}thors_hammer`);
    hammer.nameTag = "Mjolnir";
    hammer.getComponent("minecraft:durability").damage = 200;
    player.setItem(hammer, 0, true);
    await t.wait(15);
    player.isSneaking = true;
    await t.wait(12);
    await use(t, player, 2, -1, 30);
    player.isSneaking = false;
    t.equal(t.block(2, 0, 30).typeId, `${Q}thors_hammer`, "the hammer stands there");
    strike(t, 2, 0, 30);
    // A sword that was charged
    player.teleport(t.at(8.5, 0, -28.5), { facingLocation: t.at(10.5, 0.5, -27.5) });
    player.setItem(new ItemStack(`${M}iron_sword`), 0, true);
    await t.wait(20);
    await use(t, player, 10, 0, -28, Direction.West);
    const sword = t.held(player);
    t.set(20, 0, 30, `${M}chest`);
    t.block(20, 0, 30).getComponent("minecraft:inventory").container.setItem(0, sword);
    strike(t, 10, 1, -28);
    await t.wait(40);
    const look = () => ({ full: state(t.block(-13, 0, -28), "charge"), half: state(t.block(0, 0, -28), "charge"), coil: state(t.block(10, 0, -28), "lit"), hammer: state(t.block(2, 0, 30), "lit"), sword: stackText(sword) });
    t.equal(JSON.stringify(Object.values(look()).slice(0, 4)), "[4,2,true,true]", "all are charged");
    t.ok(look().sword.includes("lightning_strikes"), "the sword is charged");
    await t.together();
    await t.wait(CLOSING);
    strike(t, -34, 1, 0);
    return look();
}, async (t, before) => {
    const player = t.player(0, 0, 25);
    await t.wait(5);
    const now = { full: state(t.block(-13, 0, -28), "charge"), half: state(t.block(0, 0, -28), "charge"), coil: state(t.block(10, 0, -28), "lit"), hammer: state(t.block(2, 0, 30), "lit"),
        sword: stackText(t.block(20, 0, 30).getComponent("minecraft:inventory").container.getItem(0)) };
    same(t, before, now, "charges");
    await t.until(() => state(t.block(34, 0, 0), "lit"), 120, "the lightning that was on its way comes to the end of the wire");
    const cow = t.spawn(`${M}cow`, -8, 0, -28), health = t.health(cow);
    await t.wait(60);
    t.ok(!cow.isValid || t.health(cow) < health, "the floor is not electrified any more");
    if (t.round < LAST) return before;
    // A whole strike was in there, and a coil takes that
    player.teleport(t.at(0.5, 0, -30.5), { facingLocation: t.at(0.5, 0.5, -27.5) });
    await t.wait(6);
    player.interactWithBlock(t.at(0, 0, -28), Direction.North);
    await t.wait(2);
    player.stopInteracting();
    await t.until(() => state(t.block(2, 0, -28), "lit"), 120, "the battery charges the coil");
    await t.wait(20);
    t.equal(state(t.block(0, 0, -28), "charge"), 0, "what is left in it");
    // Signals beside old resistors, and beside a new one
    t.set(0, 0, 15, `${Q}resistor`, { [`${Q}axis`]: "x" });
    t.set(0, 0, 16, `${M}stone`);
    t.set(0, 0, 17, `${M}lever`, { lever_direction: "south" });
    await t.wait(10);
    for (const x of [-20, -10, 0]) { const lever = t.block(x, 0, 17); lever.setPermutation(lever.permutation.withState("open_bit", true)); }
    await t.wait(40);
    const heard = [-20, -10, 0].map((x) => `${state(t.block(x, 0, 15), "powered")} ${state(t.block(x, 0, 15), "open")}`);
    t.log("resistors with a lever and dust, with a lever behind a stone, and a new one with that", heard);
    t.ok(heard.every((text) => text === "true true"), "a resistor didn't hear the signal");
    for (const x of [-20, -10, 0]) { const lever = t.block(x, 0, 17); lever.setPermutation(lever.permutation.withState("open_bit", false)); }
    await t.wait(40);
    t.ok([-20, -10, 0].every((x) => !state(t.block(x, 0, 15), "powered")), "a resistor didn't hear the end of the signal");
    // The hammer still knows its name and how worn it is
    player.teleport(t.at(0.5, 0, 30.5), { facingLocation: t.at(2.5, 0.5, 30.5) });
    await t.wait(8);
    player.interactWithBlock(t.at(2, 0, 30), Direction.Up);
    await t.wait(2);
    player.stopInteracting();
    await t.wait(5);
    const held = t.held(player);
    t.log("the hammer", stackText(held));
    t.ok(held?.typeId === `${Q}thors_hammer_charged` && held.nameTag === "Mjolnir" && held.getComponent("minecraft:durability").damage === 200 && stackText(held).includes('["6","6"]'), "it is another hammer");
    // And the sword how many strikes it has
    player.setItem(t.block(20, 0, 30).getComponent("minecraft:inventory").container.getItem(0), 0, true);
    const target = t.spawn(`${M}husk`, 4, 0, 30);
    await t.wait(15);
    const strikes = () => JSON.stringify(t.held(player).getRawLore()).match(/"with":\["(\d+)"/)?.[1], full = strikes();
    for (let i = 0; i < 40 && strikes() === full; i++) {
        player.teleport({ x: target.location.x - 1.5, y: target.location.y, z: target.location.z }, { facingLocation: target.location });
        player.attackEntity(target);
        await t.wait(1);
    }
    t.log("strikes of the sword", full, strikes());
    t.equal(Number(strikes()), Number(full) - 1, "strikes of the sword after one");
    return before;
}, AGAIN);

restartTest("a tree that grows, and goats", async (t) => {
    const player = t.player(0, 0, 12), birch = t.spawn(`${Q}birch_saplinger`, 0, 0, 0);
    for (const [name, x, born] of [["Old goat", 25, false], ["Old kid", 28, true]]) t.dimension.spawnEntity(`${M}goat`, t.at(x + 0.5, 0, 25.5), born ? { spawnEvent: "minecraft:entity_born" } : {}).nameTag = name;
    await t.wait(10);
    await t.together();
    birch.teleport(t.at(0.5, 0, 0.5));
    player.teleport(t.at(0.5, 0, 4.5), { facingLocation: birch.location });
    t.hold(player, `${M}carrot`, 3);
    await t.wait(2);
    t.ok(player.interactWithEntity(birch), "it takes no carrot");
    await t.wait(1);
    player.teleport(t.at(0.5, 0, 12.5));
    await t.until(() => !birch.isValid, 200, "it turns into a tree");
    await t.wait(28);
    return places(t, 16, [`${M}birch_log`, `${M}birch_leaves`]).length;
}, async (t, before) => {
    const player = t.player(0, 0, 12), count = () => places(t, 16, [`${M}birch_log`, `${M}birch_leaves`]).length;
    if (t.round === 1) {
        let last = -1;
        for (let i = 0; i < 20 && count() !== last; i++) {
            last = count();
            await t.wait(30);
        }
        t.log("blocks of the tree before and after", before, count());
        t.ok(before < 600 && count() > 600, "the rest never grew");
        return count();
    }
    t.ok(Math.abs(count() - before) < 60, `the tree changed from ${before} to ${count()} blocks`);
    // Old goats can be tamed like new ones
    const goat = t.entities(`${M}goat`).find((one) => one.nameTag === "Old goat");
    t.ok(goat && t.entities(`${M}goat`).some((one) => one.nameTag === "Old kid"), "a goat is gone");
    if (goat.hasComponent("minecraft:is_baby")) goat.triggerEvent("minecraft:ageable_grow_up");
    for (let i = 0; i < 40 && !goat.getComponent("minecraft:tameable")?.tamedToPlayerId; i++) {
        player.teleport({ x: goat.location.x + 1.5, y: goat.location.y, z: goat.location.z }, { facingLocation: goat.getHeadLocation() });
        t.hold(player, `${Q}coffee_berries`, 16);
        await t.wait(2);
        player.interactWithEntity(goat);
        await t.wait(3);
    }
    t.equal(goat.getComponent("minecraft:tameable")?.tamedToPlayerId, player.id, "whose goat it is");
    t.equal(goat.getProperty(`${Q}goat`), "follows", "what it does");
    t.equal(goat.getComponent("minecraft:health").effectiveMax, 30, "its health at most");
}, AGAIN);

restartTest("a fight with the Shroomlord", async (t) => {
    const player = t.player(0, 0, 4);
    for (const [x, y] of [[0, 0], [-1, 1], [1, 1]]) t.set(x, y, 0, `${M}mushroom_stem`);
    t.set(0, 1, 0, `${Q}spore_heart`);
    player.setItem(new ItemStack(`${Q}red_mushroom_cap`, 2), 0, true);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.wait(10);
    player.teleport(t.at(0.5, 0, 2.5), { facingLocation: t.at(0.5, 1.5, 0.5) });
    await use(t, player, 0, 1, 0, Direction.South);
    await t.until(() => t.entities(`${Q}shroomlord`).length === 1, 40, "he comes to life");
    const lord = t.entities(`${Q}shroomlord`)[0];
    player.teleport(t.at(0.5, 0, 9.5));
    await t.wait(120);
    lord.getComponent("minecraft:health").setCurrentValue(80);
    lord.nameTag = "Old boss";
    await t.together();
    await t.wait(CLOSING);
    return { health: t.health(lord), does: lord.getProperty(`${Q}act`), mushlings: t.entities().filter((one) => one.typeId.includes("angry_")).length };
}, async (t, before) => {
    await t.wait(20);
    const lords = t.entities(`${Q}shroomlord`);
    t.log("before", before, "now", lords.length, lords[0] && t.health(lords[0]), "does", lords[0]?.getProperty(`${Q}act`));
    t.equal(lords.length, 1, "bosses");
    t.near(t.health(lords[0]), before.health, 1, "his health");
    t.equal(lords[0].nameTag, "Old boss", "his name");
    const player = t.player(0, 0, 9), start = t.health(player);
    await t.until(() => !player.isValid || t.health(player) < start, 600, "he fights on");
    if (t.round < LAST) return { ...before, health: t.health(lords[0]) };
    lords[0].kill();
    await t.until(() => t.entities(`${Q}shroomlord`).length === 0, 200, "he dies");
    await t.wait(10);
    t.ok(t.dropped(`${Q}spore_chestplate`) === 1, "he drops no chestplate");
}, AGAIN);

restartTest("roots, smoke, TNT, gunpowder and things that fly", async (t) => {
    t.player(0, 0, 16);
    t.fill(10, -1, -14, 10, -1, 8, `${M}obsidian`);
    for (let z = -12; z <= 8; z++) t.set(10, 0, z, `${Q}gunpowder_fuse`);
    t.fill(-25, 20, -6, -13, 24, 6, `${M}glass`);
    t.fill(-24, 21, -5, -14, 23, 5, `${M}air`);
    t.fill(20, 0, 30, 30, 4, 30, `${M}oak_planks`);
    const gremlin = t.spawn(`${Q}copper_gremlin`, -19, 21, 0);
    gremlin.nameTag = "Old light";
    await t.together();
    const shoot = (type, [x, y, z], way) => t.dimension.spawnEntity(Q + type, t.at(x + 0.5, y, z + 0.5)).getComponent("minecraft:projectile").shoot(way);
    for (const [kind, x] of [["brown", -7], ["warped", 0]]) shoot(`${kind}_spore_ball`, [x, 3, -25], { x: 0, y: -0.8, z: 0 });
    shoot("smoke_bomb", [0, 2, 0], { x: 0, y: -1, z: 0 });
    t.set(10, 0, 9, `${M}fire`);
    // One in four shuriken shatters
    for (const x of [22, 25, 28]) shoot("obsidian_shuriken", [x, 2, 26], { x: 0, y: -0.1, z: 1 });
    await t.wait(CLOSING - 5);
    for (const type of ["mining", "nausea", "smoke", "fire", "soul_fire"]) t.dimension.spawnEntity(`${Q}primed_${type}_tnt`, t.at(-30.5, 0, 20.5));
    shoot("wave_ball", [-14, 30, 30], { x: 0, y: 0.5, z: 0 });
    shoot("graze_ball", [14, 30, 30], { x: 0, y: 0.5, z: 0 });
    await t.wait(5);
    return { entities: t.entities().filter((one) => one.typeId.startsWith(Q)).map((one) => one.typeId.replace(Q, "")).sort(), roots: places(t, 39, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length,
        fuses: places(t, 14, [`${Q}gunpowder_fuse`], 0, 0).length, lights: places(t, 30, [`${Q}gremlin_glow`], 21, 24).length };
}, async (t, before) => {
    const player = t.player(0, 0, 16), roots = () => places(t, 39, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length, fuses = () => places(t, 14, [`${Q}gunpowder_fuse`], 0, 0), lit = () => t.entities().filter((one) => one.typeId.startsWith(`${Q}primed_`));
    t.log("before", before, "now", { entities: t.entities().filter((one) => one.typeId.startsWith(Q)).map((one) => one.typeId.replace(Q, "")).sort(), roots: roots(), fuses: fuses().length });
    t.ok(before.roots > 10 && roots() > 10, "there are no roots");
    for (const type of ["wave_ball", "graze_ball", "primed_mining_tnt", "gas_cloud"]) t.ok(before.entities.includes(type), `there was no ${type} when the world was closed`);
    await t.until(() => lit().length === 0, 100, "the TNT goes off");
    t.ok(t.entities().some((one) => one.typeId === `${Q}copper_gremlin` && one.nameTag === "Old light") && places(t, 30, [`${Q}gremlin_glow`], 21, 24).length === 1, "the gremlin doesn't shine any more");
    await t.until(() => roots() === 0, 640, "the roots wither");
    await t.wait(300);
    t.equal(fuses().filter((place) => t.dimension.getBlock(place).permutation.getState(`${Q}burning`)).length, 0, "gunpowder that burns forever");
    t.equal(t.entities().filter((one) => /ball$|gas_|primed_/.test(one.typeId)).map((one) => one.typeId).join(), "", "what never ends");
    const stuck = t.entities(`${Q}obsidian_shuriken`);
    t.equal(stuck.length, before.entities.filter((type) => type === "obsidian_shuriken").length, "shuriken in the wall");
    for (const shuriken of stuck) {
        player.teleport({ x: shuriken.location.x, y: t.at(0, 0, 0).y, z: shuriken.location.z - 0.6 });
        await t.until(() => !shuriken.isValid, 40, "somebody can still pick it up");
    }
    t.equal(t.carried(player, `${Q}obsidian_shuriken`), stuck.length, "shuriken that were picked up");
}, { ticks: 2400 });

const FIGHTERS = [`${Q}ore_jock`, `${Q}graze`, ...["red", "brown", "crimson", "warped"].map((kind) => `${Q}angry_${kind}_mushling`)];
/** Each of them stands in a yard of its own with a player. */
async function fighters(t) {
    const hurt = new Map();
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity, damagingProjectile } }) => {
        if (hurtEntity.typeId === `${M}player`) hurt.set(hurtEntity.id, (hurt.get(hurtEntity.id) ?? 0) + 1);
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    const players = [];
    for (let i = 0; i < FIGHTERS.length; i++) {
        const player = t.player((i % 3) * 20 - 20, 0, Math.floor(i / 3) * 20 - 4);
        player.addEffect("regeneration", 20000, { amplifier: 4, showParticles: false });
        player.addEffect("resistance", 20000, { amplifier: 2, showParticles: false });
        players.push(player);
    }
    return () => players.map(({ id }) => hurt.get(id) ?? 0);
}
restartTest("mobs in the middle of an attack", async (t) => {
    FIGHTERS.forEach((_, i) => {
        const x = (i % 3) * 20 - 20, z = Math.floor(i / 3) * 20 - 10;
        t.fill(x - 8, 0, z - 8, x + 8, 5, z + 8, `${M}bedrock`);
        t.fill(x - 7, 0, z - 7, x + 7, 5, z + 7, `${M}air`);
    });
    const hits = await fighters(t);
    await t.wait(5);
    FIGHTERS.forEach((type, i) => { const mob = t.spawn(type, (i % 3) * 20 - 20, 0, Math.floor(i / 3) * 20 - 12); mob.nameTag = `Old ${i}`; mob.addTag(`fights ${i}`); });
    await t.together();
    await t.wait(CLOSING + 100);
    t.log("hits before", hits());
}, async (t) => {
    const hits = await fighters(t);
    await t.wait(300);
    t.log("hits after", hits());
    const gone = FIGHTERS.filter((_, i) => !t.dimension.getEntities({ tags: [`fights ${i}`] }).length);
    t.equal(gone.join(), "", "who is gone");
    t.ok(hits().every((count) => count > 0), "one of them doesn't fight any more");
}, { ...AGAIN });

const find = (name) => world.getAllPlayers().find((player) => player.name === name);
const tell = (player, what) => player.sendMessage(`DO ${what}`);
const items = (player) => player.getComponent("minecraft:inventory").container;
/** Real players come, who are the same ones every time. */
async function come(t, names) {
    for (const name of names) console.info(`[PLAYER] ${name}`);
    await t.until(() => names.every(find), 1200, "all players come");
    await t.wait(20);
}
const WEARS = ["Head", "Chest", "Legs", "Feet", "Offhand"];
/** Everything that a player has with them. */
function belongings(player) {
    const all = contents(items(player)), equipment = player.getComponent("minecraft:equippable"), chest = player.getComponent("minecraft:ender_inventory")?.container;
    for (const slot of WEARS) all[slot] = stackText(equipment.getEquipment(EquipmentSlot[slot]));
    for (const [slot, text] of Object.entries(chest ? contents(chest) : {})) all[`ender ${slot}`] = text;
    return all;
}
const BAGS = ["Bag1", "Bag2", "Bag3", "Bag4", "Bag5", "Bag6"];
restartTest("what players have", async (t) => {
    // Each item, used for a while, in the inventory of somebody
    const stacks = ownItems().map((type) => stacksOf(type)[1]);
    await come(t, [...BAGS, "Thrower", "Dead"]);
    for (const [i, name] of BAGS.entries()) {
        const player = find(name);
        player.teleport(t.at(i * 2 - 4, 0, 0));
        stacks.slice(i * 36, i * 36 + 36).forEach((stack, slot) => items(player).setItem(slot, stack));
        for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, stacksOf(`${Q}${["swift", "fireproof", "leaping", "aether", "sea", "swift"][i]}_netherite_${piece}`)[1]);
        t.wear(player, "Offhand", stacksOf(`${Q}shuriken_pouch`)[1]);
        const chest = player.getComponent("minecraft:ender_inventory")?.container;
        for (let slot = 0; chest && slot < 27; slot++) chest.setItem(slot, stacks[(i * 27 + slot) % stacks.length]);
    }
    t.ok(stacks.length <= BAGS.length * 36, "not all items fit");
    // Somebody who throws the hammer right before the world is closed, and somebody who died with one
    const thrower = find("Thrower"), dead = find("Dead"), hammer = new ItemStack(`${Q}thors_hammer_charged`);
    hammer.getComponent("minecraft:durability").damage = 7;
    for (const [player, x] of [[thrower, 20], [dead, 30]]) {
        player.teleport(t.at(x, 0, 20), { rotation: { x: -70, y: 0 } });
        hammer.nameTag = `The hammer of ${player.name}`;
        items(player).clearAll();
        items(player).setItem(0, hammer);
        player.addTag("old");
    }
    t.wear(thrower, "Chest", `${Q}swift_iron_chestplate`);
    await t.wait(40);
    dead.runCommand(`spawnpoint @s ${Object.values(t.at(30, 0, 10)).join(" ")}`);
    dead.kill();
    await t.together();
    await t.wait(CLOSING - 12);
    write("speed", BAGS.map((name) => find(name).getComponent("minecraft:movement").currentValue));
    write("belongings", Object.fromEntries(BAGS.map((name) => [name, belongings(find(name))])));
    t.log("in their ender chests", Object.keys(belongings(find(BAGS[0]))).filter((name) => name.startsWith("ender")).length, "the thrower has", contents(items(thrower)), "the dead one", contents(items(dead)));
    tell(thrower, "use");
    await t.wait(12);
    const flying = t.entities(`${Q}thors_hammer`).length;
    t.log("hammers in the air", flying, contents(items(thrower)));
    return { flying, ids: [...BAGS, "Thrower", "Dead"].map((name) => find(name).id) };
}, async (t, before) => {
    const all = read("belongings"), speed = read("speed");
    await come(t, [...BAGS, "Thrower", "Dead"]);
    for (const [i, name] of BAGS.entries()) {
        const player = find(name);
        t.equal(player.id, before.ids[i], `${name} is somebody else`);
        same(t, all[name], belongings(player), `things of ${name}`);
        t.near(player.getComponent("minecraft:movement").currentValue, speed[i], 0.001, `how fast ${name} is`);
    }
    const thrower = find("Thrower"), dead = find("Dead");
    await t.until(() => items(thrower).getItem(0), 60, "the hammer that was in the air is back");
    const back = items(thrower).getItem(0);
    t.log("the hammer that was in the air", before.flying, stackText(back));
    t.equal(before.flying, t.round === 1 ? 1 : 0, "hammers in the air when the world was closed");
    t.ok(back.typeId === `${Q}thors_hammer_charged` && back.nameTag === "The hammer of Thrower" && back.getComponent("minecraft:durability").damage >= 7, "it is another hammer");
    if (t.round === 1) {
        await t.wait(20);
        t.equal(t.health(dead), 0, "health of who died");
        tell(dead, "respawn");
        await t.until(() => items(dead).getItem(0), 200, "the hammer comes back to who died");
    }
    const kept = items(dead).getItem(0);
    t.log("the hammer of who died", stackText(kept));
    t.ok(kept?.typeId === `${Q}thors_hammer_charged` && kept.nameTag === "The hammer of Dead" && kept.getComponent("minecraft:durability").damage === 7, "it is another hammer");
    return { ...before, flying: 0 };
}, { times: 2, ticks: 4800 });
