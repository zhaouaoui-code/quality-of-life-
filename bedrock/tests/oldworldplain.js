// An old world without experiments, like most players have it. Nothing is played in there, because that needs simulated players.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// real: players
// experiments: none
import { BlockVolume, ItemStack, world } from "@minecraft/server";
import { CLOSING } from "./harness.js";
import { LAST, M, come, find, items, restartTest } from "./oldkeeps.js";
import { Q } from "./oldthings.js";

const KINDS = ["brown", "red", "warped", "crimson"];
const knows = (player, recipe) => { try { return player.runCommand(`recipe take @s ${Q}${recipe}`).successCount === 1; } catch { return false; } };
// Not for oldworld.js: there are ten tests in there already, and the game loads no more than ten pieces of land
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
    for (const [name, recipes] of [["Gatherer", "red"], ["Farmer", ""]]) t.equal(KINDS.filter((kind) => knows(find(name), `${kind}_spore_ball_from_spores`)).join(), recipes, `recipes of ${name}`);
    // A hopper puts one of the old ones into a crafter
    for (const [i, kind] of KINDS.entries()) {
        const x = 20 + i * 4, one = old.getItem(i);
        one.amount = 1;
        t.set(x, 0, -6, `${M}crafter`, { orientation: "north_up" });
        t.set(x, 1, -6, `${M}hopper`, { facing_direction: 0 });
        t.block(x, 1, -6).getComponent("minecraft:inventory").container.setItem(0, one);
        await t.wait(20);
        t.set(x, 1, -6, `${M}redstone_block`);
        await t.until(() => t.dropped(`${Q}${kind}_spore_ball`) === 1, 60, `no ball out of an old ${kind} spore`);
    }
    for (const item of t.entities(`${M}item`)) item.remove();
    /** How many balls of each kind, and then spores, fall out of each block of a type in the hut. */
    const breakAll = async (type) => {
        const found = [], dropped = (thing) => KINDS.map((kind) => t.dropped(`${Q}${kind}_${thing}`));
        for (const { x, y, z } of t.dimension.getBlocks(new BlockVolume(t.at(-13, -1, -13), t.at(13, 20, 13)), { includeTypes: [type] }).getBlockLocationIterator()) {
            t.dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
            await t.wait(3);
            found.push([...dropped("spore_ball"), ...dropped("spores")]);
            for (const item of t.entities(`${M}item`)) item.remove();
        }
        t.log("balls of each kind, and then spores, in", type, found);
        return found;
    };
    const chests = await breakAll(`${M}chest`);
    t.ok(chests.length === 3 && chests.every(([brown, red, ...others]) => [brown, red].every((n) => n >= 3 && n <= 6) && !others.some(Boolean)), "what is in the chests");
    // Huts of the old version had two spores on a shelf, and those that stand already keep them
    const shelves = await breakAll(`${M}dark_oak_shelf`);
    t.equal(shelves.filter((things) => things.some(Boolean)).join(" and "), "1,0,0,0,1,1,0,0", "what is on the shelves");
    t.equal(shelves.length, 3, "shelves");
}, { times: 2, ticks: 4800 });
