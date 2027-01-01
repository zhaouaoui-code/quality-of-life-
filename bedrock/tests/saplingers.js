import { BlockPermutation, BlockVolume, Direction, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const line = (t, y, z, from = 0, to = 14) => Array.from({ length: to - from + 1 }, (_, i) => t.block(from + i, y, z)).map((b) => b.typeId.replace("minecraft:", "").slice(0, 7)).join(" ");

test("decay", async (t) => {
    const rows = [["minecraft:oak_log", "minecraft:oak_leaves", false], ["minecraft:oak_log", "minecraft:oak_leaves", true], ["minecraft:oak_wood", "minecraft:oak_leaves", true], ["minecraft:birch_wood", "minecraft:spruce_leaves", true],
        ["minecraft:cherry_wood", "minecraft:cherry_leaves", true], ["minecraft:poplar_wood", "minecraft:yellow_poplar_leaves", true], ["minecraft:pale_oak_wood", "minecraft:pale_oak_leaves", true]];
    rows.forEach(([log, leaf, update], i) => {
        t.set(0, 5, i * 3, log);
        for (let x = 1; x <= 9; x++) t.set(x, 5, i * 3, leaf, { update_bit: update });
    });
    t.log("states", t.block(3, 5, 0).permutation.getAllStates());
    t.dimension.runCommand("gamerule randomtickspeed 4000");
    for (let n = 0; n < 4; n++) {
        await t.wait(40);
        rows.forEach((row, i) => t.log(n, row[0], row[1], row[2], line(t, 5, i * 3, 0, 9)));
    }
    // and now the log goes
    rows.forEach((row, i) => t.set(0, 5, i * 3, "minecraft:air"));
    await t.wait(60);
    rows.forEach((row, i) => t.log("without log", row[1], line(t, 5, i * 3, 0, 9)));
    t.dimension.runCommand("gamerule randomtickspeed 1");
}, { alone: true });

test("hanging", async (t) => {
    t.set(0, 8, 0, "minecraft:jungle_leaves", { persistent_bit: true });
    t.set(-1, 8, 0, "minecraft:jungle_leaves", { persistent_bit: true });
    const states = (x, y, z) => `${t.block(x, y, z).typeId} ${JSON.stringify(t.block(x, y, z).permutation.getAllStates())}`;
    // beside leaves, each of the sides, and one below
    for (const [x, z, bits] of [[1, 0, 2], [0, 1, 4], [0, -1, 1], [-2, 0, 8]]) {
        t.set(x, 8, z, "minecraft:vine", { vine_direction_bits: bits });
        t.set(x, 7, z, "minecraft:vine", { vine_direction_bits: bits });
    }
    t.set(0, 7, 0, "minecraft:vine", { vine_direction_bits: 15 });
    t.set(5, 8, 0, "minecraft:vine", { vine_direction_bits: 1 });
    await t.wait(10);
    for (const [x, z] of [[1, 0], [0, 1], [0, -1], [-2, 0], [0, 0], [5, 0]]) t.log("vine", x, z, states(x, 8, z), states(x, 7, z));
    t.set(0, 8, 5, "minecraft:pale_oak_leaves", { persistent_bit: true });
    for (let y = 7; y >= 4; y--) t.set(0, y, 5, "minecraft:pale_hanging_moss", { tip: false });
    t.set(3, 8, 5, "minecraft:pale_hanging_moss", { tip: true });
    t.set(0, 8, 10, "minecraft:nether_wart_block");
    for (let y = 7; y >= 4; y--) t.set(0, y, 10, "minecraft:weeping_vines", { weeping_vines_age: 25 });
    t.set(3, 8, 10, "minecraft:weeping_vines", { weeping_vines_age: 20 });
    await t.wait(10);
    for (const y of [8, 7, 6, 5, 4]) t.log("moss", y, states(0, y, 5), "weeping", states(0, y, 10));
    t.log("alone", states(3, 8, 5), states(3, 8, 10));
    t.set(0, 7, 5, "minecraft:air");
    t.set(0, 7, 10, "minecraft:air");
    await t.wait(10);
    for (const y of [6, 5, 4]) t.log("cut off", y, states(0, y, 5), "weeping", states(0, y, 10));
    t.log("dropped", t.dropped("minecraft:vine"), t.dropped("minecraft:weeping_vines"), t.dropped("minecraft:pale_hanging_moss"));
});

test("chorus", async (t) => {
    const states = (x, y, z) => `${t.block(x, y, z).typeId} ${JSON.stringify(t.block(x, y, z).permutation.getAllStates())}`;
    t.set(0, -1, 0, "minecraft:end_stone");
    for (const [x, y] of [[0, 0], [0, 1], [0, 2], [1, 2], [1, 3], [2, 3], [2, 4], [-1, 2], [-1, 3]]) t.set(x, y, 0, "minecraft:chorus_plant");
    t.set(2, 5, 0, "minecraft:chorus_flower", { age: 5 });
    await t.wait(20);
    for (const [x, y] of [[0, 0], [0, 1], [0, 2], [1, 2], [1, 3], [2, 3], [2, 4], [-1, 2], [-1, 3], [2, 5]]) t.log("chorus", x, y, states(x, y, 0));
    t.set(5, -1, 0, "minecraft:end_stone");
    t.set(5, 1, 0, "minecraft:chorus_plant");
    t.set(5, 0, 0, "minecraft:chorus_plant");
    await t.wait(20);
    t.log("upside down", states(5, 0, 0), states(5, 1, 0));
});

test("water and weak plants", async (t) => {
    const states = (x, y, z) => `${t.block(x, y, z).typeId} ${JSON.stringify(t.block(x, y, z).permutation.getAllStates())} wet ${t.block(x, y, z).isWaterlogged}`;
    t.fill(-3, -1, -3, 3, 2, 3, "minecraft:stone");
    t.fill(-2, 0, -2, 2, 2, 2, "minecraft:water");
    t.set(0, 1, 0, "minecraft:oak_leaves");
    t.set(1, 1, 1, "minecraft:oak_leaves");
    t.log("can", t.block(0, 1, 0).canContainLiquid("Water"), states(0, 1, 0));
    t.block(0, 1, 0).setWaterlogged(true);
    t.set(-1, 1, -1, "minecraft:oak_log", { pillar_axis: "x" });
    await t.wait(20);
    t.log("leaves", states(0, 1, 0), states(1, 1, 1), states(-1, 1, -1));
    t.set(8, 0, 0, "minecraft:tall_grass", { upper_block_bit: false });
    t.set(8, 1, 0, "minecraft:tall_grass", { upper_block_bit: true });
    t.set(8, 0, 2, "minecraft:large_fern", { upper_block_bit: false });
    t.set(8, 1, 2, "minecraft:large_fern", { upper_block_bit: true });
    t.set(8, 0, 4, "minecraft:snow_layer", { height: 0 });
    t.set(8, 0, 6, "minecraft:snow_layer", { height: 1 });
    await t.wait(5);
    t.log("tall", states(8, 0, 0), states(8, 1, 0), states(8, 0, 2), states(8, 1, 2), states(8, 0, 4), states(8, 0, 6));
    t.set(8, 0, 0, "minecraft:oak_log");
    t.set(8, 1, 2, "minecraft:oak_log");
    await t.wait(5);
    t.log("halves", states(8, 1, 0), states(8, 0, 2));
    t.log("tags", t.block(8, 0, 0).getTags(), t.block(0, 1, 0).getTags(), t.block(8, 0, 2).getTags(), t.block(8, 0, 4).getTags(), t.block(9, -1, 9).getTags());
});

test("how fast", async (t) => {
    const time = (name, action, n = 1) => {
        const start = Date.now();
        let result;
        for (let i = 0; i < n; i++) result = action();
        t.log(name, (Date.now() - start) / n, "ms", typeof result === "number" ? result : "");
    };
    const all = new BlockVolume(t.at(-15, -5, -15), t.at(15, 45, 15));
    time("not air", () => { let n = 0; for (const p of t.dimension.getBlocks(all, { excludeTypes: ["minecraft:air"] }).getBlockLocationIterator()) n += p.x; return n; }, 5);
    time("only count", () => t.dimension.getBlocks(all, { excludeTypes: ["minecraft:air"] }).getCapacity(), 5);
    time("air", () => { let n = 0; for (const p of t.dimension.getBlocks(all, { includeTypes: ["minecraft:air"] }).getBlockLocationIterator()) n += 1; return n; }, 5);
    time("1000 blocks", () => { let n = 0; for (let i = 0; i < 1000; i++) n += t.dimension.getBlock(t.at(i % 10, Math.floor(i / 100), Math.floor(i / 10) % 10)).isAir ? 1 : 0; return n; }, 5);
    const leaves = BlockPermutation.resolve("minecraft:oak_leaves");
    time("1000 leaves", () => { for (let i = 0; i < 1000; i++) t.dimension.getBlock(t.at(i % 10, 5 + Math.floor(i / 100), Math.floor(i / 10) % 10)).setPermutation(leaves); }, 1);
    time("1000 leaves with dimension.setBlockPermutation", () => { for (let i = 0; i < 1000; i++) t.dimension.setBlockPermutation(t.at(i % 10, 15 + Math.floor(i / 100), Math.floor(i / 10) % 10), leaves); }, 1);
    time("numbers", () => { let n = 0; for (let i = 0; i < 100000; i++) n += Math.hypot(i, 3) > 4 ? 1 : 0; return n; }, 3);
    const paper = new Uint8Array(262144);
    time("paper", () => { paper.fill(0); return 0; }, 20);
    time("1000 rays", () => { let n = 0; for (let i = 0; i < 1000; i++) n += t.dimension.getBlockFromRay({ ...t.at(0.5, 1.45, 0.5) }, { x: 0, y: -1, z: 0 }, { maxDistance: 1.45, includePassableBlocks: false }) ? 1 : 0; return n; }, 1);
});

test("heights", async (t) => {
    const types = ["minecraft:oak_fence", "minecraft:cobblestone_wall", "minecraft:fence_gate", "minecraft:white_carpet", "minecraft:smooth_stone_slab", "minecraft:snow_layer", "minecraft:farmland", "minecraft:grass_path", "minecraft:chest", "minecraft:lantern", "minecraft:torch",
        "minecraft:short_grass", "minecraft:glass_pane", "minecraft:wooden_door", "minecraft:trapdoor", "minecraft:vine", "minecraft:pale_hanging_moss", "minecraft:flower_pot", "minecraft:bed", "minecraft:water", "minecraft:oak_leaves", "minecraft:oak_stairs", "minecraft:chorus_plant", "minecraft:chain"];
    for (const [i, type] of types.entries()) {
        try {
            t.set(i % 8 * 2, 3, Math.floor(i / 8) * 2, type);
        } catch (error) { t.log(type, String(error)); }
        const at = t.at(i % 8 * 2 + 0.5, 4.49, Math.floor(i / 8) * 2 + 0.5);
        const hit = t.dimension.getBlockFromRay(at, { x: 0, y: -1, z: 0 }, { maxDistance: 1.49, includePassableBlocks: false });
        t.log("height", type, t.block(i % 8 * 2, 3, Math.floor(i / 8) * 2).typeId, hit ? hit.faceLocation.y + hit.block.y - t.at(0, 3, 0).y : "passable", t.block(i % 8 * 2, 3, Math.floor(i / 8) * 2).getTags());
    }
});

test("walking and eating", async (t) => {
    const player = t.player(0, 0, 0);
    const cases = [];
    for (const name of ["before", "after"]) {
        const signal = world[`${name}Events`].playerInteractWithEntity;
        const listener = signal.subscribe((event) => { if (event.player.id === player.id) cases.push(`${name}@${system.currentTick} ${event.target?.typeId} ${event.itemStack?.typeId ?? event.beforeItemStack?.typeId}`); });
        t.cleanup.push(() => signal.unsubscribe(listener));
    }
    const oak = t.spawn("quality_of_life:oak_saplinger", 2, 0, 0);
    await t.wait(20);
    t.log("box", oak.getAABB(), player.getAABB(), "components", oak.getComponents().map((c) => c.typeId));
    t.hold(player, "minecraft:carrot", 5);
    await t.wait(2);
    t.log("with entity", player.interactWithEntity(oak), cases.splice(0), t.held(player)?.amount);
    await t.wait(5);
    player.lookAtEntity(oak);
    await t.wait(2);
    t.log("interact", player.interact(), cases.splice(0), t.held(player)?.amount, oak.isValid);
    await t.wait(5);
    if (!oak.isValid) return;
    t.hold(player, "minecraft:lead", 2);
    await t.wait(2);
    t.log("lead", player.interactWithEntity(oak), cases.splice(0), t.held(player)?.amount);
    await t.wait(5);
    const leash = oak.getComponent("minecraft:leashable");
    t.log("leashed", leash?.isLeashed, leash?.leashHolder?.typeId, leash?.softDistance, leash?.hardDistance, leash?.maxDistance);
    if (!leash.isLeashed) leash.leashTo(player);
    await t.wait(5);
    t.log("leashed now", leash?.isLeashed, leash?.leashHolder?.typeId);
    t.hold(player, "minecraft:carrot", 5);
    await t.wait(2);
    t.log("carrot while leashed", player.interactWithEntity(oak), cases.splice(0), leash.isLeashed);
    await t.wait(5);
    if (!leash.isLeashed) leash.leashTo(player);
    await t.wait(5);
    leash.unleash();
    await t.wait(10);
    t.log("unleash", leash.isLeashed, "dropped", t.dropped("minecraft:lead"), "carried", t.carried(player, "minecraft:lead"));
});

test("how quick they walk", async (t) => {
    const player = t.player(12, 0, 0);
    await t.wait(5);
    t.hold(player, "minecraft:carrot", 5);
    const oak = t.spawn("quality_of_life:oak_saplinger", 4, 0, 0);
    let last = oak.location;
    const speeds = [];
    for (let i = 0; i < 100; i++) {
        await t.wait(1);
        speeds.push(Math.round(Math.hypot(oak.location.x - last.x, oak.location.z - last.z) * 1000));
        last = oak.location;
    }
    t.log("tempted", speeds);
    oak.applyDamage(1);
    last = oak.location;
    const fast = [];
    for (let i = 0; i < 60; i++) {
        await t.wait(1);
        fast.push(Math.round(Math.hypot(oak.location.x - last.x, oak.location.z - last.z) * 1000));
        last = oak.location;
    }
    t.log("scared", fast);
    t.hold(player, "minecraft:stone");
    const slow = [];
    for (let i = 0; i < 300; i++) {
        last = oak.location;
        await t.wait(1);
        slow.push(Math.round(Math.hypot(oak.location.x - last.x, oak.location.z - last.z) * 1000));
    }
    t.log("strolling", slow.filter((n) => n > 5).slice(0, 80));
});

test("pictures", async (t) => {
    t.fill(0, 0, 0, 6, 5, 0, "minecraft:stone");
    t.dimension.runCommand(`summon painting ${t.at(3, 2, 1).x} ${t.at(3, 2, 1).y} ${t.at(3, 2, 1).z}`);
    await t.wait(5);
    const player = t.player(3, 0, 3);
    await t.wait(5);
    player.setItem(new ItemStack("minecraft:painting", 4), 0, true);
    await t.wait(2);
    t.log("hang", player.useItemInSlotOnBlock(0, t.at(3, 2, 0), Direction.South));
    await t.wait(5);
    for (const e of t.dimension.getEntities({ location: t.at(3, 2, 1), maxDistance: 20 })) t.log(e.typeId, t.relative(e.location), e.getAABB().extent, t.relative(e.getAABB().center));
    t.log("biome", t.dimension.getBiome(t.at(0, 0, 0)).id, t.dimension.getTopmostBlock({ x: t.at(3, 0, 0).x, z: t.at(3, 0, 0).z }).typeId);
});
