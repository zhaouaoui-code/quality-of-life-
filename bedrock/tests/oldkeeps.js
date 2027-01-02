// What a world remembers: blocks, items, mobs, and what players have. All of it is compared completely, with what was written down right before the world was closed.
import { BlockTypes, BlockVolume, Direction, EntityTypes, EquipmentSlot, ItemStack, ItemTypes, StructureSaveMode, system, world } from "@minecraft/server";
import { CLOSING, canSimulate, restartTest as twoParts } from "./harness.js";
import { Q, blockText, contents, differences, mobParts, ownItems, permutations, read, stackText, stacksOf, write } from "./oldthings.js";

export const AGAIN = { times: 2, ticks: 4800 }, LAST = 2;
export const M = "minecraft:";
/** These go away on their own. */
const PASSING = /fading_soul_fire|gremlin_glow|_roots/;

/** Whether the version of the add-on that runs is the new one. */
const isNew = () => ItemTypes.get(`${Q}coffee_berries`) !== undefined;

/** Like in the harness, but the land is there a little longer before anything happens on it. */
export const restartTest = (name, before, after, options) => twoParts(name, before, async (t, data) => {
    await t.wait(40);
    return after(t, data);
}, options);

/** Says everything that is different, and fails if that is anything. */
export function same(t, before, after, what) {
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
        // Grass dies and spreads on its own
        all[`${x} ${y} ${z}`] = blockText(t.dimension.getBlock(place).permutation).replace("minecraft:grass_block[]", "minecraft:dirt[dirt_type=normal]");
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
    saved.saveToWorld();
    write("states", all.map(blockText));
    // Each of them stands alone, and most wires and fuses turn into the same then
    t.fill(-39, 4, -39, 39, 4, 39, `${M}stone`);
    for (const [i, permutation] of all.entries()) {
        t.block((i % 39) * 2 - 38, i < 1521 ? 5 : 7, Math.floor(i / 39) % 39 * 2 - 38).setPermutation(permutation);
        // All of them in the same tick would take seconds
        if (i % 100 === 99) await t.wait(1);
    }
    // And two lands full of steps with wires and with gunpowder, which are connected in all ways
    for (const [type, from] of [["copper_wire", -30], ["gunpowder_fuse", 2]]) {
        const roll = dice(7);
        for (let x = from; x < from + 28; x++) for (let z = -14; z < 14; z++) {
            const high = roll(4) ? 0 : 1;
            if (high) t.set(x, 0, z, `${M}stone`);
            if (roll(5)) t.set(x, high, z, Q + type);
            if (z === 13) await t.wait(1);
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
    // For the old version there is nothing where the next chunk isn't loaded yet, so what lies at its edge can look away from there
    if (!isNew()) for (const all of [before, now]) for (const key of Object.keys(all)) all[key] = all[key].replace(/(copper_wire|gunpowder_fuse)\[.*/, "$1");
    same(t, before, now, "blocks in the land");
    const saved = world.structureManager.get("old:states"), all = read("states");
    t.ok(saved, "the structure is gone");
    same(t, all, all.map((_, i) => { const found = saved.getBlockPermutation({ x: i % 40, y: 0, z: Math.floor(i / 40) }); return found && blockText(found); }), "blocks in the structure");
    if (t.round < LAST) return;
    // A change beside each of them makes them look again what they are connected to, and the new version has to come to the same
    const beside = new Set(Object.keys(before).filter((key) => /copper_wire|gunpowder_fuse/.test(before[key])));
    for (const [i, key] of [...beside].entries()) {
        if (i % 100 === 99) await t.wait(1);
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
const NO_MOB = /^angry_|_ball$|_bomb$|dynamite$|^primed_|^gas_|scare$|earthquake|shuriken|shulker_bullet|^thors_hammer$|shroomlord/;
const pen = (i) => [(i % 9) * 8 - 32, 0, Math.floor(i / 9) * 8 - 28];
async function makeMobs(t, types) {
    for (const [i, [type, born]] of types.entries()) {
        const [x, y, z] = pen(i);
        t.fill(x - 2, y, z - 2, x + 2, y + 4, z + 2, `${M}bedrock`);
        t.fill(x - 1, y, z - 1, x + 1, y + 3, z + 1, type === `${Q}wave` ? `${M}water` : `${M}air`);
        const mob = t.dimension.spawnEntity(type, t.at(x + 0.5, y, z + 0.5), born ? { spawnEvent: "minecraft:entity_born" } : {});
        mob.addTag(`old ${i}`);
    }
    await t.wait(20);
    for (const [i] of types.entries()) {
        const mob = known(t, i), health = mob?.getComponent("minecraft:health");
        // Not as healthy as new ones
        if (health && i % 2) health.setCurrentValue(health.effectiveMax - 1);
    }
}
/** Uses a name tag. Mobs that only got a name from a script go away when all players are far from them. */
export async function nameIt(t, player, mob, name) {
    const tag = new ItemStack(`${M}name_tag`), { x, y, z } = mob.location;
    tag.nameTag = name;
    for (let i = 0; i < 20 && mob.nameTag !== name; i++) {
        player.teleport(i % 2 ? { x: x - 0.8, y, z: z - 0.8 } : { ...mob.location, x: mob.location.x + 1 }, { facingLocation: mob.location });
        t.hold(player, tag);
        await t.wait(2);
        player.interactWithEntity(mob);
        await t.wait(2);
    }
    t.equal(mob.nameTag, name, `the name of ${mob.typeId}`);
}
/** Gives all of them a name, and ties every third to a fence. Only players can use name tags and leads. */
async function nameAndTie(t, types) {
    if (!canSimulate) return types.forEach((_, i) => void (known(t, i).nameTag = `Old ${i}`));
    const player = t.player(0, 0, 38);
    for (const i of types.keys()) {
        const [x, y, z] = pen(i), mob = known(t, i);
        await nameIt(t, player, mob, `Old ${i}`);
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
const known = (t, i) => t.dimension.getEntities({ tags: [`old ${i}`] })[0];
/** What a leash is tied to. */
const lead = (mob) => { const leash = mob.getComponent("minecraft:leashable"); return leash?.isLeashed ? leash.leashHolder?.typeId ?? "unknown" : undefined; };
/** What is in one of them, as texts with names. */
function mobsIn(t, types) {
    const all = {};
    types.forEach(([type], i) => {
        const mob = known(t, i);
        if (!mob) all[`${i} ${type}`] = "gone";
        else for (const [name, text] of Object.entries({ ...mobParts(mob), lead: lead(mob) })) all[`${i} ${type} ${name}`] = text;
    });
    return all;
}
/** They move and breathe, so this can be different. */
const MOVING = / (movement|underwater_movement|breathable|health|ground_offset|is_ignited|ageable)$/;
function checkMobs(t, types) {
    const { mobs, places } = read("mobs"), now = mobsIn(t, types);
    t.log(types.length, "mobs,", Object.keys(mobs).filter((name) => name.endsWith(" lead") && mobs[name]).length, "on a lead");
    for (const name of Object.keys(mobs)) if (MOVING.test(name) && mobs[name] !== now[name]) t.log("changed", name, mobs[name], "->", now[name]);
    for (const list of [mobs, now]) for (const name of Object.keys(list)) if (MOVING.test(name) && !name.endsWith("health")) delete list[name];
    // Goats can be tamed now, also those that were there already
    for (const name of Object.keys(now)) if (name.endsWith("goat tameable") && !mobs[name]) delete now[name];
    same(t, mobs, now, "parts of mobs");
    places.forEach((place, i) => { const at = known(t, i).location; t.ok(Math.hypot(at.x - place.x, at.z - place.z) < 4 && Math.abs(at.y - place.y) < 4, `${types[i][0]} is somewhere else`); });
}
/** What the game draws lots for when they come. */
const BY_CHANCE = / (variant|mark_variant|is_baby|scale|rideable)$/;
/** Whether old ones have the same parts as those that come now. */
async function compareWithNew(t, types) {
    const news = [];
    for (const [i, [type, born]] of types.entries()) {
        const [x, y, z] = pen(i), old = mobParts(known(t, i));
        known(t, i).remove();
        const mob = t.dimension.spawnEntity(type, t.at(x + 0.5, y, z + 0.5), born ? { spawnEvent: "minecraft:entity_born" } : {});
        mob.nameTag = `Old ${i}`;
        mob.addTag(`old ${i}`);
        news.push([type, old]);
    }
    await t.wait(20);
    const before = {}, after = {};
    news.forEach(([type, old], i) => {
        for (const [list, parts] of [[before, old], [after, mobParts(known(t, i))]]) for (const [name, text] of Object.entries(parts)) if (!MOVING.test(` ${name}`) && !BY_CHANCE.test(` ${name}`)) list[`${i} ${type} ${name}`] = text;
    });
    same(t, before, after, "parts of old mobs and new ones");
}
const mobTypes = () => EntityTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q) && !NO_MOB.test(id.replace(Q, ""))).sort();

// In the Nether, where nobody comes by, and where hoglins and piglins stay what they are
restartTest("mobs", async (t) => {
    const types = [...mobTypes().map((id) => [id, false]), ...["red", "brown", "crimson", "warped"].map((kind) => [`${Q}${kind}_mushling`, true]), ...["goat", "hoglin", "piglin"].flatMap((type) => [[M + type, false], [M + type, true]])];
    t.log(types.length, "mobs", types.map(([type, born]) => type.replace(Q, "") + (born ? " (young)" : "")).join(", "));
    await makeMobs(t, types);
    await nameAndTie(t, types);
    await t.together();
    await t.wait(CLOSING);
    write("mobs", { mobs: mobsIn(t, types), places: types.map((_, i) => known(t, i)?.location) });
    t.equal(types.filter((_, i) => !known(t, i)).join(), "", "who is gone before the world was closed");
    return types;
}, async (t, types) => {
    checkMobs(t, types);
    if (t.round === LAST) await compareWithNew(t, types);
    return types;
}, { ...AGAIN, dimension: "nether" });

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
const speedOf = (name) => find(name).getComponent("minecraft:movement").currentValue;
const BAGS = ["Bag1", "Bag2", "Bag3", "Bag4", "Bag5", "Bag6"], ALLOYS = ["swift", "fireproof", "leaping", "aether", "sea", "swift"];
restartTest("what players have", async (t) => {
    // Each item, used for a while, in the inventory of somebody
    const stacks = ownItems().map((type) => stacksOf(type)[1]);
    await come(t, [...BAGS, "Thrower", "Dead"]);
    for (const [i, name] of BAGS.entries()) {
        const player = find(name);
        player.teleport(t.at(i * 2 - 4, 0, 0));
        stacks.slice(i * 36, i * 36 + 36).forEach((stack, slot) => items(player).setItem(slot, stack));
        for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, stacksOf(`${Q}${ALLOYS[i]}_netherite_${piece}`)[1]);
        t.wear(player, "Offhand", stacksOf(`${Q}shuriken_pouch`)[1]);
        const chest = player.getComponent("minecraft:ender_inventory")?.container;
        for (let slot = 0; chest && slot < 27; slot++) chest.setItem(slot, stacks[(i * 27 + slot) % stacks.length]);
    }
    t.ok(stacks.length <= BAGS.length * 36, "not all items fit");
    // Somebody who throws the hammer right before the world is closed, and somebody who died with one
    const thrower = find("Thrower"), dead = find("Dead");
    for (const [player, x, type] of [[thrower, 20, "thors_hammer"], [dead, 30, "thors_hammer_charged"]]) {
        const hammer = new ItemStack(Q + type);
        hammer.getComponent("minecraft:durability").damage = 7;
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
    await t.wait(10);
    write("belongings", Object.fromEntries(BAGS.map((name) => [name, belongings(find(name))])));
    t.log("in their ender chests", Object.keys(belongings(find(BAGS[0]))).filter((name) => name.startsWith("ender")).length, "the thrower has", contents(items(thrower)), "the dead one", contents(items(dead)));
    const inTheAir = () => t.dimension.getEntities({ type: `${Q}thors_hammer` }).length, seen = [];
    for (let i = 10; i < CLOSING; i++) {
        // It is back after about 40 ticks
        if (i > 25 && i % 10 === 0 && !inTheAir()) tell(thrower, "use");
        await t.wait(1);
        seen.push(inTheAir());
    }
    const flying = inTheAir();
    t.log("in the air in each tick", seen.join(""), "thrower", thrower.location);
    t.log("hammers in the air", flying, contents(items(thrower)));
    return { flying, ids: [...BAGS, "Thrower", "Dead"].map((name) => find(name).id) };
}, async (t, before) => {
    const all = read("belongings");
    await come(t, [...BAGS, "Thrower", "Dead"]);
    for (const [i, name] of BAGS.entries()) {
        const player = find(name);
        t.equal(player.id, before.ids[i], `${name} is somebody else`);
        same(t, all[name], belongings(player), `things of ${name}`);
        // The old version can make them faster when they come back
        if (isNew()) t.near(speedOf(name), ALLOYS[i] === "swift" ? 0.11 : 0.1, 0.0002, `how fast ${name} is`);
    }
    const thrower = find("Thrower"), dead = find("Dead");
    await t.until(() => items(thrower).getItem(0), 60, "the hammer that was in the air is back");
    const back = items(thrower).getItem(0);
    t.log("the hammer that was in the air", before.flying, stackText(back));
    t.equal(before.flying, t.round === 1 ? 1 : 0, "hammers in the air when the world was closed");
    t.ok(back.typeId === `${Q}thors_hammer` && back.nameTag === "The hammer of Thrower" && back.getComponent("minecraft:durability").damage >= 7, "it is another hammer");
    if (t.round === 1) {
        await t.wait(20);
        // The game lets them live again as soon as they come back
        if (!t.health(dead)) tell(dead, "respawn");
        await t.until(() => items(dead).getItem(0), 200, "the hammer comes back to who died");
    }
    const kept = items(dead).getItem(0);
    t.log("the hammer of who died", stackText(kept));
    t.ok(kept?.typeId === `${Q}thors_hammer_charged` && kept.nameTag === "The hammer of Dead" && kept.getComponent("minecraft:durability").damage === 7, "it is another hammer");
    return { ...before, flying: 0 };
}, { times: 2, ticks: 4800 });

const KINDS = ["brown", "red", "warped", "crimson"];
const knows = (player, recipe) => { try { return player.runCommand(`recipe take @s ${Q}${recipe}`).successCount === 1; } catch { return false; } };
restartTest("spores, which nobody finds any more, and a hut whose chests nobody has opened", async (t) => {
    world.structureManager.place(`${Q}mushroom_hut`, t.dimension, t.at(-13, -1, -13));
    t.set(20, 0, 0, `${M}barrel`);
    KINDS.forEach((kind, i) => t.block(20, 0, 0).getComponent("minecraft:inventory").container.setItem(i, new ItemStack(`${Q}${kind}_spores`, 64)));
    // Both have the old recipes in their books, because an apple was enough for that
    await come(t, ["Gatherer", "Farmer"]);
    for (const name of ["Gatherer", "Farmer"]) {
        find(name).teleport(t.at(20, 0, 10));
        for (const kind of KINDS) find(name).runCommand(`recipe give @s ${Q}${kind}_spore_ball`);
    }
    items(find("Gatherer")).setItem(0, new ItemStack(`${Q}red_spores`, 7));
    items(find("Farmer")).setItem(0, new ItemStack(`${M}apple`));
    await t.together();
    await t.wait(CLOSING);
}, async (t) => {
    await come(t, ["Gatherer", "Farmer"]);
    const old = t.block(20, 0, 0).getComponent("minecraft:inventory").container;
    t.equal(KINDS.map((kind, i) => `${old.getItem(i)?.amount} ${old.getItem(i)?.typeId}`).join(), KINDS.map((kind) => `64 ${Q}${kind}_spores`).join(), "spores in the barrel");
    t.equal(t.carried(find("Gatherer"), `${Q}red_spores`), 7, "spores that somebody has");
    if (t.round < LAST) return;
    for (const [name, recipes] of [["Gatherer", "red"], ["Farmer", ""]]) {
        t.equal(KINDS.filter((kind) => knows(find(name), `${kind}_spore_ball_from_spores`)).join(), recipes, `recipes of ${name}`);
        t.equal(KINDS.filter((kind) => knows(find(name), `${kind}_spore_ball`)).join(), "", `old recipes of ${name}`);
    }
    // A hopper puts one of the old ones into a crafter
    for (const [i, kind] of KINDS.entries()) {
        const x = 20 + i * 4, one = old.getItem(i);
        one.amount = 1;
        t.set(x, 0, -6, `${M}crafter`, { orientation: "north_up" });
        t.set(x, 1, -6, `${M}hopper`, { facing_direction: 0 });
        t.block(x, 1, -6).getComponent("minecraft:inventory").container.setItem(0, one);
        await t.wait(20);
        t.set(x, 1, -6, `${M}redstone_block`);
        await t.wait(15);
        t.equal(`${t.dropped(`${Q}${kind}_spore_ball`)} ${t.dropped(`${Q}${kind}_spores`)}`, "1 0", `balls and spores out of an old ${kind} one`);
    }
    for (const item of t.entities(`${M}item`)) item.remove();
    const found = [];
    for (const { x, y, z } of t.dimension.getBlocks(new BlockVolume(t.at(-13, -1, -13), t.at(13, 20, 13)), { includeTypes: [`${M}chest`] }).getBlockLocationIterator()) {
        t.dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
        await t.wait(3);
        found.push(KINDS.flatMap((kind) => ["spore_ball", "spores"].map((thing) => t.dropped(`${Q}${kind}_${thing}`))));
        for (const item of t.entities(`${M}item`)) item.remove();
    }
    t.log("balls and spores of each kind in the chests", found);
    t.ok(found.length === 3 && found.every(([brown, , red, , ...others]) => brown >= 3 && brown <= 6 && red >= 3 && red <= 6 && !others.some(Boolean)) && found.every((all) => !all[1] && !all[3]), "what is in the chests");
}, { times: 2, ticks: 4800 });

const speeds = (names) => names.map((name) => `${name} ${speedOf(name).toFixed(5)}`).join(", ");
const SWIFT = `${Q}swift_iron_chestplate`, COMERS = ["Comer1", "Comer2", "Comer3", "Comer4"];
/**
 * How fast they have to be. The comers left and came back again and again with the armor on, which could make them faster each time with 1.11.1.
 * Somebody else has become faster that way on two evenings, somebody then took the armor off, two have drunk a potion, and one runs when the world is closed.
 */
const FAST = { ...Object.fromEntries(COMERS.map((name) => [name, 0.11])), Twice: 0.11, Bare: 0.1, Drinker: 0.132, Bold: 0.12, Runner: 0.11 };
restartTest("how fast players are who came back often", async (t) => {
    const all = Object.keys(FAST), seen = new Map(), early = [], start = system.currentTick;
    // Whoever is about to join already counts as a player
    const watch = system.runInterval(() => { for (const { name } of world.getAllPlayers()) if (!seen.has(name)) seen.set(name, system.currentTick); });
    const spawned = world.afterEvents.playerSpawn.subscribe(({ player: { name }, initialSpawn }) => { if (initialSpawn && all.includes(name)) early.push(system.currentTick - (seen.get(name) ?? system.currentTick)); });
    t.cleanup.push(() => system.clearRun(watch), () => world.afterEvents.playerSpawn.unsubscribe(spawned));
    await come(t, all);
    t.log("the speed of players", speeds(all), "normally", find("Bare").getComponent("minecraft:movement").defaultValue);
    for (const [i, name] of all.entries()) find(name).teleport(t.at(i * 2 - 8, 0, 0));
    for (const name of all) if (name !== "Bold") t.wear(find(name), "Chest", SWIFT);
    for (const name of ["Drinker", "Bold"]) find(name).addEffect("speed", 200000, { showParticles: false });
    await t.wait(20);
    t.log("with the armor", speeds(all));
    // That is how fast they are after the first time
    for (const name of ["Twice", "Bare"]) find(name).getComponent("minecraft:movement").setCurrentValue(0.121);
    await t.wait(20);
    find("Bare").getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Chest);
    const tooFast = () => COMERS.filter((name) => speedOf(name) > 0.1101);
    for (let i = 0; i < 20 && system.currentTick - start < 2400 && tooFast().length < 2; i++) {
        for (const name of COMERS) tell(find(name), "leave");
        await t.until(() => !COMERS.some(find), 200, "they leave");
        for (const name of COMERS) seen.delete(name);
        await come(t, COMERS);
    }
    t.log("ticks between being a player and being there", early);
    t.log("who came back with 1.11.1", speeds(COMERS), "after", system.currentTick - start, "ticks");
    // Running makes it right
    const [runner] = tooFast();
    if (runner) {
        tell(find(runner), "run");
        await t.wait(20);
        t.log(runner, "runs", find(runner).isSprinting, speedOf(runner));
        tell(find(runner), "walk");
        await t.wait(20);
        t.log(runner, "walks again", find(runner).isSprinting, speedOf(runner));
    }
    await t.together();
    tell(find("Runner"), "run");
    await t.wait(20);
    t.log("before the world is closed", speeds(all));
    await t.wait(CLOSING - 20);
}, async (t) => {
    const all = Object.keys(FAST), check = (when, expected = FAST) => {
        t.log(when, speeds(Object.keys(expected)));
        const wrong = Object.entries(expected).filter(([name, speed]) => Math.abs(speedOf(name) - speed) > 0.0002).map(([name, speed]) => `${name} ${speedOf(name)} instead of ${speed}`);
        t.equal(wrong.join(", "), "", `too fast or too slow ${when}`);
    };
    await come(t, all);
    t.log("who came back", speeds(all));
    // The old version is still the active one
    if (!isNew()) return;
    check("after the update");
    for (const name of all) tell(find(name), "leave");
    await t.until(() => !all.some(find), 200, "they leave");
    await come(t, all);
    check("when they come back");
    if (t.round < LAST) return;
    for (const name of [...COMERS, "Twice", "Runner"]) find(name).getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Chest);
    for (const name of ["Drinker", "Bold"]) find(name).removeEffect("speed");
    tell(find("Bare"), "run");
    await t.wait(20);
    check("without the armor, without the potion, and while somebody runs", { ...Object.fromEntries([...COMERS, "Twice", "Runner", "Bold"].map((name) => [name, 0.1])), Drinker: 0.11, Bare: 0.13 });
    tell(find("Bare"), "walk");
    await t.wait(20);
    check("walking again", { Bare: 0.1 });
}, { times: 2, ticks: 4800 });
