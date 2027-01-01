// Saplingers and the giant plants they turn into.
import { BlockVolume, Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

/** @type {Record<string, {ground: string, treat: string, drop: string, trunk: number, log: string, leaves: string[], blocks: number[], tall: number[], also?: string[]}>} */
const KINDS = {
    oak: { ground: "grass_block", treat: "carrot", drop: "oak_sapling", trunk: 1, log: "oak_log", leaves: ["oak_leaves"], blocks: [900, 1750], tall: [15, 26] },
    birch: { ground: "grass_block", treat: "carrot", drop: "birch_sapling", trunk: 1, log: "birch_log", leaves: ["birch_leaves"], blocks: [650, 1150], tall: [16, 32] },
    spruce: { ground: "podzol", treat: "carrot", drop: "spruce_sapling", trunk: 2, log: "spruce_log", leaves: ["spruce_leaves"], blocks: [1100, 1800], tall: [25, 45] },
    jungle: { ground: "grass_block", treat: "carrot", drop: "jungle_sapling", trunk: 2, log: "jungle_log", leaves: ["jungle_leaves"], blocks: [1500, 2400], tall: [22, 45], also: ["vine"] },
    dark_oak: { ground: "grass_block", treat: "carrot", drop: "dark_oak_sapling", trunk: 2, log: "dark_oak_log", leaves: ["dark_oak_leaves"], blocks: [850, 1400], tall: [12, 26] },
    cherry: { ground: "moss_block", treat: "carrot", drop: "cherry_sapling", trunk: 1, log: "cherry_log", leaves: ["cherry_leaves"], blocks: [700, 1550], tall: [10, 24] },
    pale_oak: { ground: "grass_block", treat: "carrot", drop: "pale_oak_sapling", trunk: 2, log: "pale_oak_log", leaves: ["pale_oak_leaves"], blocks: [900, 1700], tall: [15, 30], also: ["pale_hanging_moss"] },
    poplar: { ground: "grass_block", treat: "carrot", drop: "poplar_sapling", trunk: 1, log: "poplar_log", leaves: ["red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves"], blocks: [1000, 1800], tall: [20, 46] },
    crimson: { ground: "crimson_nylium", treat: "warped_fungus", drop: "crimson_fungus", trunk: 1, log: "crimson_stem", leaves: ["nether_wart_block"], blocks: [900, 1600], tall: [18, 30], also: ["shroomlight", "weeping_vines"] },
    warped: { ground: "warped_nylium", treat: "crimson_fungus", drop: "warped_fungus", trunk: 1, log: "warped_stem", leaves: ["warped_wart_block"], blocks: [850, 1350], tall: [20, 33], also: ["shroomlight"] },
    chorus: { ground: "end_stone", treat: "chorus_fruit", drop: "chorus_fruit", trunk: 1, log: "chorus_plant", leaves: ["chorus_flower"], blocks: [150, 500], tall: [12, 46] },
};
const TREES = Object.keys(KINDS).filter((kind) => KINDS[kind].treat === "carrot");
const isPassable = (typeId) => /(air|water|vines?|hanging_moss|short_grass|fern|dandelion|snow_layer|fence_gate)$/.test(typeId);

/** How many blocks of each type a plant around (x, z) has. */
function census(t, x = 0, z = 0) {
    const found = {};
    const box = { low: 99, high: -99, wide: 0 };
    for (const place of t.dimension.getBlocks(new BlockVolume(t.at(x - 14, -1, z - 14), t.at(x + 15, 46, z + 15)), { excludeTypes: ["minecraft:air"] }).getBlockLocationIterator()) {
        const { typeId } = t.dimension.getBlock(place);
        const at = t.relative(place);
        if (at.y < 0 && typeId !== "minecraft:dirt") continue;
        found[typeId.slice(10)] = (found[typeId.slice(10)] ?? 0) + 1;
        box.low = Math.min(box.low, at.y);
        box.high = Math.max(box.high, at.y);
        box.wide = Math.max(box.wide, Math.abs(at.x - x), Math.abs(at.z - z));
    }
    return { found, box, all: Object.values(found).reduce((sum, n) => sum + n, 0) };
}

/* TEMP */
function picture(t, name) {
    const L = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let text = "";
    for (const place of t.dimension.getBlocks(new BlockVolume(t.at(-14, 0, -14), t.at(15, 46, 15)), { excludeTypes: ["minecraft:air"] }).getBlockLocationIterator()) {
        const block = t.dimension.getBlock(place);
        const id = block.typeId;
        const axis = block.permutation.getState("pillar_axis");
        const part = /_(log|stem)$/.test(id) ? { x: 1, y: 2, z: 3 }[axis] : /_(wood|hyphae)$/.test(id) ? 4 : id.endsWith("chorus_plant") ? 5 : id.endsWith("chorus_flower") ? 6 : id.includes("orange_") ? 8 : id.includes("yellow_") ? 9 : /leaves|wart_block/.test(id) ? 7
            : id.endsWith("shroomlight") ? 10 : id.endsWith("vine") || id.endsWith("vines") ? 11 : id.endsWith("moss") ? 12 : 13;
        const at = t.relative(place);
        text += L[at.x + 20] + L[at.y] + L[at.z + 20] + L[part];
    }
    for (let i = 0; i < text.length; i += 2000) console.info(`[TEST] note PIC ${name} ${i} ${text.slice(i, i + 2000)}`);
}
/* TEMP END */

/** Puts the right ground around the middle of some land, and a saplinger onto it. */
function plant(t, kind, x = 0, z = 0) {
    t.fill(x - 2, -1, z - 2, x + 2, -1, z + 2, `minecraft:${KINDS[kind].ground}`);
    return t.spawn(`quality_of_life:${kind}_saplinger`, x, 0, z);
}

/** A player offers an item to an entity. */
async function offer(t, player, entity, item, amount = 3) {
    t.hold(player, `minecraft:${item}`, amount);
    await t.wait(2);
    return player.interactWithEntity(entity);
}

/** A player comes close, feeds a saplinger, and steps back again. */
async function feed(t, player, saplinger, treat = "carrot") {
    const { x, y, z } = saplinger.location;
    const back = player.location;
    player.teleport({ x, y, z: z + 4 }, { facingLocation: saplinger.location });
    await offer(t, player, saplinger, treat);
    await t.wait(1);
    player.teleport(back);
    return t.until(() => !saplinger.isValid, 200, `${saplinger.isValid && saplinger.typeId} takes the treat`);
}

/** Waits until a plant has not changed for a while. */
async function grown(t, x = 0, z = 0) {
    let last = -1;
    for (let i = 0; i < 40; i++) {
        await t.wait(20);
        const { all } = census(t, x, z);
        if (all === last) return;
        last = all;
    }
    throw new Error("it never stops growing");
}

/** Whether somebody can walk away from here: two blocks of room, one step up, three down. */
function getsOut(t, start) {
    const isFree = (x, y, z) => isPassable(t.block(x, y, z).typeId);
    const seen = new Set([start.join()]);
    const edge = [start];
    for (const [x, y, z] of edge) {
        if (Math.max(Math.abs(x), Math.abs(z)) >= 9) return true;
        for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            for (let rise = 1; rise >= -3; rise--) {
                const next = [x + dx, y + rise, z + dz];
                if (seen.has(next.join()) || isFree(next[0], next[1] - 1, next[2]) || rise === 1 && !isFree(x, y + 2, z)) continue;
                let fits = true;
                for (let h = next[1]; h < Math.max(y, next[1]) + 2; h++) fits &&= isFree(next[0], h, next[2]);
                if (!fits) continue;
                seen.add(next.join());
                edge.push(next);
            }
        }
    }
    return false;
}

for (const [kind, { treat, trunk, log, leaves, blocks, tall, also = [] }] of Object.entries(KINDS)) {
    test(`a ${kind} saplinger turns into a giant plant`, async (t) => {
        const saplinger = plant(t, kind);
        const player = t.player(0, 0, 12);
        await t.wait(10);
        t.equal(t.health(saplinger), 8, "health");
        const first = await feed(t, player, saplinger, treat);
        const start = system.currentTick;
        t.equal(t.held(player)?.amount, 2, "treats left");
        await t.wait(30);
        const half = census(t);
        await grown(t);
        const { found, box, all } = census(t);
        t.log(`after ${first} ticks; halfway ${half.all}, then ${all} blocks, ${box.high + 1} high, ${box.wide} out`, found, `${system.currentTick - start} ticks`);
        picture(t, kind); // TEMP
        t.ok(half.all > 0.1 * all && half.all < 0.9 * all, "it grows bit by bit");
        t.ok(all >= blocks[0] && all <= blocks[1], `${all} blocks`);
        t.ok(box.high + 1 >= tall[0] && box.high + 1 <= tall[1], `${box.high + 1} high`);
        t.ok(box.wide <= 14, "no wider than in Java");
        for (const type of [log, ...leaves, ...also]) t.ok(found[type] > 0, `has no ${type}`);
        for (let i = 0; i < trunk * trunk; i++) {
            let column = false;
            for (const x of [-1, 0]) for (const z of [-1, 0]) column ||= t.block(x + i % trunk, 0, z + Math.floor(i / trunk)).typeId === `minecraft:${log}`;
            t.ok(column, "the trunk stands where the saplinger was");
        }
        t.equal(t.entities("minecraft:item").length, 0, "nothing lies around");
    }, { ticks: 1500 });
}

test("they eat only what they like", async (t) => {
    const player = t.player(0, 0, 4);
    const oak = plant(t, "oak");
    const crimson = plant(t, "crimson", 8);
    await t.wait(10);
    for (const [saplinger, items] of [[oak, ["stick", "crimson_fungus", "chorus_fruit"]], [crimson, ["carrot", "chorus_fruit"]]]) {
        for (const item of items) {
            await offer(t, player, saplinger, item);
            await t.wait(20);
            t.ok(saplinger.isValid, `${saplinger.typeId} doesn't eat ${item}`);
            t.equal(t.held(player)?.amount, 3, `${item} left`);
        }
    }
    // It likes either fungus. It may have followed the first one off its nylium.
    crimson.teleport(t.at(8.5, 0, 0.5));
    await feed(t, player, crimson, "crimson_fungus");
});

test("they need the right ground and room", async (t) => {
    const player = t.player(0, 0, 4);
    const refuses = async (saplinger, treat, why) => {
        await offer(t, player, saplinger, treat);
        await t.wait(40);
        t.ok(saplinger.isValid, `${why}: it stays`);
        t.equal(t.held(player)?.amount, 3, `${why}: treats left`);
        saplinger.remove();
    };
    t.fill(-3, -1, -3, 3, -1, 3, "minecraft:stone");
    await refuses(t.spawn("quality_of_life:oak_saplinger", 0, 0, 0), "carrot", "on stone");
    await refuses(t.spawn("quality_of_life:crimson_saplinger", 0, 0, 0), "warped_fungus", "without nylium");
    await refuses(t.spawn("quality_of_life:chorus_saplinger", 0, 0, 0), "chorus_fruit", "without end stone");
    // One row of grass is enough for an oak, but not for a spruce.
    t.fill(-3, -1, 0, 3, -1, 0, "minecraft:grass_block");
    await refuses(t.spawn("quality_of_life:spruce_saplinger", 0, 0, 0), "carrot", "without a square");
    t.fill(-1, 4, -1, 1, 4, 1, "minecraft:glass");
    await refuses(t.spawn("quality_of_life:oak_saplinger", 0, 0, 0), "carrot", "below a roof");
    t.equal(t.count(-1, 4, -1, 1, 4, 1, "minecraft:glass"), 9, "glass");
    t.fill(-1, 4, -1, 1, 4, 1, "minecraft:air");
    const oak = t.spawn("quality_of_life:oak_saplinger", 0, 0, 0);
    await offer(t, player, oak, "carrot");
    await t.until(() => !oak.isValid, 100, "it grows once there is room");
});

test("a square is found beside the saplinger", async (t) => {
    const player = t.player(0, 0, 5);
    t.fill(-4, -1, -4, 4, -1, 4, "minecraft:stone");
    t.fill(-1, -1, 0, 0, -1, 1, "minecraft:dirt");
    const spruce = t.spawn("quality_of_life:spruce_saplinger", 0, 0, 0);
    await t.wait(5);
    await offer(t, player, spruce, "carrot");
    await t.until(() => !spruce.isValid, 100, "it grows");
    await t.wait(20);
    t.equal(t.count(-1, 0, 0, 0, 2, 1, "minecraft:spruce_log"), 12, "logs of the trunk");
});

test("a plant grows around what people built, and through weak plants, water and snow", async (t) => {
    const player = t.player(0, 0, 12);
    for (const y of [8, 12]) t.fill(4, y, -14, 5, y + 1, 14, "minecraft:stone_bricks");
    t.fill(-9, 9, -3, -5, 9, 3, "minecraft:bookshelf");
    t.set(0, 0, 0, "minecraft:short_grass");
    t.set(-1, 0, 2, "minecraft:tall_grass", { upper_block_bit: false });
    t.set(-1, 1, 2, "minecraft:tall_grass", { upper_block_bit: true });
    for (let x = -3; x <= 3; x++) for (let z = -3; z <= 3; z++) if (t.block(x, 0, z).isAir) t.set(x, 0, z, x > 0 ? "minecraft:snow_layer" : "minecraft:dandelion");
    const wall = 2 * 2 * 2 * 29;
    const oak = t.spawn("quality_of_life:oak_saplinger", 0, 0, 0);
    await t.wait(5);
    await feed(t, player, oak);
    await grown(t);
    t.equal(t.count(4, 8, -14, 5, 13, 14, "minecraft:stone_bricks"), wall, "stone bricks");
    t.equal(t.count(-9, 9, -3, -5, 9, 3, "minecraft:bookshelf"), 35, "bookshelves");
    t.log(census(t).found);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:oak_log", "instead of the grass");
}, { ticks: 1200 });

test("in creative mode nothing is used up", async (t) => {
    const player = t.player(0, 0, 3, { mode: GameMode.Creative });
    const oak = plant(t, "oak");
    await t.wait(5);
    oak.getComponent("minecraft:leashable").leashTo(player);
    await feed(t, player, oak);
    await t.wait(10);
    t.equal(t.carried(player, "minecraft:carrot"), 3, "carrots");
    t.equal(t.carried(player, "minecraft:lead") + t.dropped("minecraft:lead"), 0, "leads");
});

test("adventurers and spectators feed nobody", async (t) => {
    const player = t.player(0, 0, 3, { mode: GameMode.Adventure });
    const oak = plant(t, "oak");
    await t.wait(5);
    await offer(t, player, oak, "carrot");
    await t.wait(40);
    t.ok(oak.isValid, "it stays");
    t.equal(t.carried(player, "minecraft:carrot"), 3, "carrots");
});

test("whoever puts the treat away still pays, and nobody pays twice", async (t) => {
    const player = t.player(0, 0, 3);
    const oak = plant(t, "oak");
    await t.wait(5);
    await offer(t, player, oak, "carrot");
    await t.wait(1);
    player.interactWithEntity(oak);
    player.selectedSlotIndex = 4;
    t.ok(oak.isValid, "it is still thinking");
    await t.until(() => !oak.isValid, 100, "it takes the treat");
    await t.wait(10);
    t.equal(t.carried(player, "minecraft:carrot"), 2, "carrots");
});

test("two at once", async (t) => {
    const players = [t.player(-3, 0, 4), t.player(3, 0, 4)];
    const two = [plant(t, "birch", -3), plant(t, "poplar", 3)];
    await t.wait(5);
    for (const [i, player] of players.entries()) {
        t.hold(player, "minecraft:carrot", 3);
        player.lookAtEntity(two[i]);
    }
    await t.wait(3);
    for (const [i, player] of players.entries()) player.interactWithEntity(two[i]);
    await t.until(() => two.every((one) => !one.isValid), 200, "both grow");
    for (const player of players) player.teleport(t.at(0, 0, 14));
    await grown(t);
    const { found } = census(t);
    t.log(found);
    t.ok(found.birch_log + found.birch_wood > 30 && found.poplar_log + found.poplar_wood > 30, "both are there");
    for (const player of players) t.equal(t.carried(player, "minecraft:carrot"), 2, "carrots");
}, { ticks: 1500 });

test("a chorus plant stays whole", async (t) => {
    const player = t.player(0, 0, 12);
    const chorus = plant(t, "chorus");
    await t.wait(5);
    await feed(t, player, chorus, "chorus_fruit");
    await grown(t);
    const before = census(t).found;
    const volume = new BlockVolume(t.at(-14, 0, -14), t.at(15, 46, 15));
    // Changes something beside every part, so that it looks again at what holds it.
    for (const place of t.dimension.getBlocks(volume, { includeTypes: ["minecraft:chorus_plant", "minecraft:chorus_flower"] }).getBlockLocationIterator()) {
        const beside = t.dimension.getBlock({ ...place, y: place.y + 1 });
        if (!beside.isAir) continue;
        beside.setType("minecraft:glass");
        beside.setType("minecraft:air");
    }
    await t.wait(100);
    const after = census(t).found;
    t.log(before, after);
    t.equal(JSON.stringify(after), JSON.stringify(before), "blocks");
    t.equal(t.dropped("minecraft:chorus_fruit"), 0, "fruit on the ground");
}, { ticks: 1500 });

test("what is in the way of somebody", async (t) => {
    // 0 is open, 1 is a block, 2 is nothing to stand on
    const types = {
        dirt: 1, smooth_stone_slab: 1, oak_log: 1, oak_leaves: 1, farmland: 1, chest: 1, glass: 1, spruce_stairs: 1, chorus_plant: 1, chorus_flower: 1, glass_pane: 1, bed: 1, cactus: 1, soul_sand: 1, grass_path: 1,
        oak_fence: 3, cobblestone_wall: 3, fence_gate: 2,
        air: 0, water: 0, white_carpet: 0, snow_layer: 0, vine: 0, wooden_door: 0, trapdoor: 0, short_grass: 0, torch: 0, ladder: 0, pale_hanging_moss: 0, weeping_vines: 0, stone_pressure_plate: 0, sweet_berry_bush: 0,
    };
    for (const [i, [type, expected]] of Object.entries(types).entries()) {
        // Both below the open sky and between two blocks of stone
        t.fill(i, 2, 3, i, 4, 3, "minecraft:stone");
        for (const [y, z] of [[4, 0], [3, 3]]) {
            t.set(i, y, z, `minecraft:${type}`);
            system.sendScriptEvent("quality_of_life:saplingers_way", JSON.stringify({ dimension: t.dimension.id, at: t.at(i, y, z), expected }));
        }
    }
    await t.wait(3);
});

test("its lead comes back", async (t) => {
    const player = t.player(0, 0, 3);
    const oak = plant(t, "oak");
    await t.wait(5);
    const leash = oak.getComponent("minecraft:leashable");
    t.hold(player, "minecraft:lead");
    await t.wait(2);
    player.interactWithEntity(oak);
    await t.wait(5);
    t.ok(leash.isLeashed, "it is on the lead");
    // Somebody who sneaks lets go of it
    player.isSneaking = true;
    await offer(t, player, oak, "carrot");
    await t.wait(20);
    player.isSneaking = false;
    t.ok(oak.isValid, "no treat for somebody who sneaks");
    t.ok(!leash.isLeashed, "it is free again");
    t.log("the lead lies there", t.dropped("minecraft:lead"));
    for (const item of t.entities("minecraft:item")) item.remove();
    leash.leashTo(player);
    await t.wait(5);
    await offer(t, player, oak, "carrot");
    await t.until(() => !oak.isValid, 100, "it eats on the lead too");
    await t.wait(10);
    t.log("leads carried", t.carried(player, "minecraft:lead"), "dropped", t.dropped("minecraft:lead"));
    t.equal(t.carried(player, "minecraft:lead") + t.dropped("minecraft:lead"), 1, "leads");
    t.equal(t.carried(player, "minecraft:lead"), 1, "leads in the inventory");
});

for (const kind of Object.keys(KINDS)) {
    test(`nobody suffocates or is shut in by a ${kind} plant`, async (t) => {
        const players = [t.player(1, 0, 1), t.player(-1, 0, 2)];
        const cow = t.spawn("minecraft:cow", -3, 0, -2);
        const feeder = t.player(0, 0, 13);
        const saplinger = plant(t, kind);
        await t.wait(5);
        // Simulated players come into the world at the corner of a block.
        for (const player of players) player.teleport({ x: player.location.x + 0.5, y: player.location.y, z: player.location.z + 0.5 });
        await t.wait(5);
        await feed(t, feeder, saplinger, KINDS[kind].treat);
        await t.wait(160);
        const before = census(t).all;
        for (const one of [...players, cow]) {
            const at = t.relative(one.location);
            const start = [Math.floor(at.x), Math.floor(at.y + 0.5), Math.floor(at.z)];
            const space = [t.block(...start).typeId, t.block(start[0], start[1] + 1, start[2]).typeId];
            t.ok(space.every(isPassable), `${one.typeId} has room at ${start}: ${space}`);
            t.ok(getsOut(t, start), `${one.typeId} can walk away from ${start}`);
            t.equal(t.health(one), one.typeId === "minecraft:player" ? 20 : 10, `health of ${one.typeId}`);
        }
        for (const player of players) player.teleport(t.at(0, 0, 14));
        cow.remove();
        await t.wait(40);
        t.log("blocks while they were there", before, "and after they left", census(t).all);
        t.ok(before > 50, "it doesn't wait for those who stand beside it");
        t.ok(census(t).all >= before, "the rest grows once they are gone");
    }, { ticks: 1200 });
}

test("somebody in a boat has room too", async (t) => {
    const player = t.player(2, 0, 1);
    const boat = t.spawn("minecraft:boat", 2, 0, 1);
    await t.wait(5);
    boat.getComponent("minecraft:rideable").addRider(player);
    const feeder = t.player(0, 0, 13);
    const saplinger = plant(t, "pale_oak");
    await t.wait(5);
    t.ok(player.getComponent("minecraft:riding") !== undefined, "sits in the boat");
    await feed(t, feeder, saplinger);
    await t.wait(160);
    const { center, extent } = boat.getAABB();
    const low = t.relative({ x: center.x - extent.x, y: center.y - extent.y + 0.1, z: center.z - extent.z });
    const high = t.relative({ x: center.x + extent.x, y: center.y + extent.y + 1.7, z: center.z + extent.z });
    for (let x = Math.floor(low.x); x <= high.x; x++) for (let y = Math.floor(low.y); y <= high.y; y++) for (let z = Math.floor(low.z); z <= high.z; z++) t.ok(isPassable(t.block(x, y, z).typeId), `${t.block(x, y, z).typeId} at ${x} ${y} ${z}`);
    t.log("the boat takes", low, high, "health", t.health(player));
    t.equal(t.health(player), 20, "health");
});

test("pictures stay, and leaves under water are full of it", async (t) => {
    const player = t.player(0, 0, 12);
    t.fill(-12, 8, -5, -5, 14, 5, "minecraft:birch_leaves", { persistent_bit: true });
    t.fill(-11, 9, -4, -6, 13, 4, "minecraft:water");
    t.fill(5, 7, -6, 5, 13, 6, "minecraft:stone_bricks");
    t.fill(4, 7, -6, 4, 7, 6, "minecraft:stone_bricks");
    for (const z of [-4, 0, 4]) {
        player.teleport(t.at(4.5, 8, z + 0.5));
        player.setItem(new ItemStack("minecraft:painting", 4), 0, true);
        await t.wait(2);
        player.useItemInSlotOnBlock(0, t.at(5, 10, z), Direction.West);
        await t.wait(2);
    }
    player.teleport(t.at(0, 0, 12));
    const pictures = t.entities("minecraft:painting");
    const places = pictures.map((picture) => picture.getAABB()).map(({ center, extent }) => ({ center: t.relative(center), extent }));
    t.log("pictures", places);
    const oak = plant(t, "oak");
    await t.wait(5);
    await feed(t, player, oak);
    await grown(t);
    let wet = 0;
    for (const place of t.dimension.getBlocks(new BlockVolume(t.at(-11, 9, -4), t.at(-6, 13, 4)), { includeTypes: ["minecraft:oak_leaves"] }).getBlockLocationIterator()) {
        t.ok(t.dimension.getBlock(place).isWaterlogged, "a leaf in the water is dry");
        wet++;
    }
    t.log("leaves in the water", wet, "water left", t.count(-11, 9, -4, -6, 13, 4, "minecraft:water"));
    t.ok(wet > 0, "leaves grow into the water");
    t.equal(pictures.filter((picture) => picture.isValid).length, pictures.length, "pictures");
    for (const { center } of places) t.ok(t.block(Math.floor(center.x), Math.floor(center.y), Math.floor(center.z)).isAir, "something grew into a picture");
}, { ticks: 1200 });

test("the place of a player who left the game stays free", async (t) => {
    const guest = t.player(1, 0, 1);
    const feeder = t.player(0, 0, 13);
    const spruce = plant(t, "spruce");
    await t.wait(5);
    guest.disconnect();
    await t.wait(5);
    await feed(t, feeder, spruce);
    await t.wait(120);
    t.log(t.block(1, 0, 1).typeId, t.block(1, 1, 1).typeId, census(t).all);
    t.ok(t.block(1, 0, 1).isAir && t.block(1, 1, 1).isAir, "there is room");
    t.ok(getsOut(t, [1, 0, 1]), "and a way out");
}, { ticks: 1200 });

test("who comes back inside a trunk gets out", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(5);
    const join = async () => {
        // Simulated players come into the world above or below the blocks, so the test says when somebody is there.
        system.sendScriptEvent("quality_of_life:saplingers_join", JSON.stringify({ name: player.name }));
        await t.wait(2);
        return t.relative(player.location);
    };
    const first = t.relative(player.location);
    const before = await join();
    t.ok(Math.hypot(before.x - first.x, before.z - first.z) < 0.1, "stays where there is room");
    t.fill(-2, 0, -2, 2, 5, 2, "minecraft:spruce_log");
    const at = await join();
    t.log("stands at", at);
    t.ok(Math.max(Math.abs(at.x - 0.5), Math.abs(at.z - 0.5)) > 2 && at.y > -0.1, "beside the trunk");
});

test("a plant goes on growing after a restart", async (t) => {
    const player = t.player(0, 0, 12);
    const birch = plant(t, "birch");
    await t.wait(5);
    await feed(t, player, birch);
    await t.wait(33);
    const half = census(t).all;
    // The same as after the world was closed: all that the script knew is gone.
    system.sendScriptEvent("quality_of_life:saplingers_restart", "");
    await grown(t);
    const { all, found } = census(t);
    t.log(half, all, found);
    t.ok(half < 600 && all > 650, "the rest came after the restart");
}, { ticks: 1200 });

test("a plant waits while nobody is near", async (t) => {
    const player = t.player(0, 0, 12);
    const oak = plant(t, "oak");
    await t.wait(5);
    await feed(t, player, oak);
    await t.wait(25);
    const half = census(t).all;
    player.teleport({ x: t.origin.x, y: 100, z: t.origin.z + 3000 });
    t.dimension.runCommand(`tickingarea remove ${t.area}`);
    const gone = await t.until(() => !t.dimension.isChunkLoaded(t.at(0, 0, 0)), 400, "the land is unloaded");
    await t.wait(100);
    t.dimension.runCommand(`tickingarea add circle ${t.origin.x} ${t.origin.y} ${t.origin.z} 4 ${t.area} true`);
    await t.until(() => [-40, 0, 40].every((x) => [-40, 0, 40].every((z) => t.dimension.isChunkLoaded(t.at(x, 0, z)))), 400, "the land is loaded again");
    const back = census(t).all;
    await grown(t);
    const { all } = census(t);
    t.log("halfway", half, `gone after ${gone} ticks, then`, back, "at last", all);
    t.ok(back < 0.9 * all && all > 850, "the rest came later");
}, { ticks: 3000 });

test("what they drop", async (t) => {
    const player = t.player(0, 0, 10);
    for (const [kind, { drop }] of Object.entries(KINDS)) {
        const saplinger = t.spawn(`quality_of_life:${kind}_saplinger`, 0, 0, 0);
        await t.wait(1);
        saplinger.applyDamage(100, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        await t.until(() => t.entities("minecraft:item").length > 0, 60, `${kind} drops something`);
        const items = t.entities("minecraft:item").map((item) => item.getComponent("minecraft:item").itemStack).map((stack) => `${stack.amount} ${stack.typeId}`);
        t.equal(items.join(), `1 minecraft:${drop}`, kind);
        for (const item of t.entities("minecraft:item")) item.remove();
    }
});

test("they follow a treat and run from an attack", async (t) => {
    const player = t.player(9, 0, 0);
    await t.wait(5);
    t.hold(player, "minecraft:carrot", 5);
    const oak = t.spawn("quality_of_life:oak_saplinger", 2, 0, 0);
    const speed = async (ticks) => {
        let most = 0;
        for (let i = 0; i < ticks; i++) {
            const { x, z } = oak.location;
            await t.wait(1);
            most = Math.max(most, Math.hypot(oak.location.x - x, oak.location.z - z));
        }
        return most;
    };
    const tempted = await speed(60);
    const near = t.relative(oak.location);
    t.ok(near.x > 4, `comes closer, now at ${near.x}`);
    t.hold(player, "minecraft:stone_sword");
    player.teleport(t.at(near.x + 1.5, 0, near.z), { facingLocation: oak.location });
    await t.wait(3);
    const hit = player.attackEntity(oak);
    await t.wait(12);
    const scared = await speed(40);
    t.log("blocks per tick: tempted", tempted, "scared", scared, "hit", hit, "health", t.health(oak));
    t.near(tempted, 0.107, 0.01, "speed when tempted");
    t.near(scared, 0.198, 0.03, "speed when scared");
});

// The speed of time for leaves is the same everywhere, so this runs alone.
test("trees never lose a leaf, until somebody chops them", async (t) => {
    /** @type {[number, number][]} */
    const spots = [[-17, -17], [17, -17], [-17, 17], [17, 17]];
    const player = t.player(0, 0, 0);
    const volume = ([x, z]) => new BlockVolume(t.at(x - 14, 0, z - 14), t.at(x + 15, 46, z + 15));
    const leavesAt = (spot) => t.dimension.getBlocks(volume(spot), { includeTags: ["minecraft:leaves"] }).getBlockLocationIterator();
    const countLeaves = (kinds) => kinds.map((kind, i) => `${kind} ${[...leavesAt(spots[i])].length}`);
    for (const kinds of [TREES.slice(0, 4), TREES.slice(4)]) {
        for (const [i, kind] of kinds.entries()) await feed(t, player, plant(t, kind, ...spots[i]));
        for (const [x, z] of spots) await grown(t, x, z);
        const before = countLeaves(kinds);
        // Lets every leaf think about whether it is still close enough to a log.
        for (const spot of spots) {
            for (const place of leavesAt(spot)) {
                const block = t.dimension.getBlock(place);
                block.setPermutation(block.permutation.withState("update_bit", true));
            }
            await t.wait(1);
        }
        t.dimension.runCommand("gamerule randomtickspeed 4000");
        await t.wait(60);
        const after = countLeaves(kinds);
        for (const spot of spots) for (const tag of ["log", "wood"]) for (const place of t.dimension.getBlocks(volume(spot), { includeTags: [tag] }).getBlockLocationIterator()) t.dimension.getBlock(place).setType("minecraft:air");
        await t.wait(150);
        t.dimension.runCommand("gamerule randomtickspeed 1");
        const chopped = countLeaves(kinds);
        t.log("leaves", after, "once chopped", chopped);
        t.equal(after.join(), before.join(), "leaves");
        t.ok(chopped.every((line) => line.endsWith(" 0")), "leaves without logs decay");
        for (const spot of spots) for (const place of t.dimension.getBlocks(volume(spot), { excludeTypes: ["minecraft:air"] }).getBlockLocationIterator()) t.dimension.getBlock(place).setType("minecraft:air");
        for (const item of t.entities("minecraft:item")) item.remove();
    }
}, { ticks: 4000, alone: true });

test("how long planning takes", async (t) => {
    system.sendScriptEvent("quality_of_life:saplingers_plan", JSON.stringify({ dimension: t.dimension.id, at: t.at(0, 0, 0) }));
    let worst = 0;
    for (let i = 0; i < 200; i++) {
        const start = Date.now();
        await t.wait(1);
        worst = Math.max(worst, Date.now() - start);
    }
    t.log("longest tick", worst, "ms");
}, { alone: true });
