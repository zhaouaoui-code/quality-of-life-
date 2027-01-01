// world: normal
// Whether coffee bushes grow in savannas and jungles, and whether there is gold in deserts and mesas. Needs a world with land.
import { BlockPermutation, BlockVolume, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const PAN = `${Q}pan`, BUSH = `${Q}coffee_bush`;
const WITH = ["savanna", "savanna_plateau", "savanna_mutated", "savanna_plateau_mutated", "jungle", "jungle_edge", "bamboo_jungle", "jungle_hills", "jungle_mutated"];
const WITHOUT = ["plains", "forest", "desert", "taiga"];
/** How many chunks are looked at each way from the middle. */
const AROUND = 4;

/** Looks at a part of the world that is loaded meanwhile. */
async function visit(middle, look) {
    const overworld = world.getDimension("overworld"), far = AROUND * 16 + 24;
    await world.tickingAreaManager.createTickingArea("visit", { dimension: overworld, from: { x: middle.x - far, y: 80, z: middle.z - far }, to: { x: middle.x + far, y: 80, z: middle.z + far } });
    await system.waitTicks(20);
    try {
        return await look(overworld);
    } finally {
        world.tickingAreaManager.removeTickingArea("visit");
        await system.waitTicks(5);
    }
}
/** A place well inside of a biome: the nearest one from somewhere is always at its edge. */
async function findBiome(biome) {
    const closest = (x, z) => world.getDimension("overworld").calculateClosestBiomeFromSeed({ x, y: 80, z }, `minecraft:${biome}`);
    // The game looks only every 32 blocks, and not right where it starts
    const isIn = (x, z) => { const found = closest(x, z); return found && Math.hypot(found.x - x, found.z - z) < 50; };
    let best, most = -1;
    for (const [x, z] of [[0, 0], [2500, 0], [0, 2500], [-2500, 0], [0, -2500]]) {
        const edge = closest(x, z), way = edge ? Math.hypot(edge.x - x, edge.z - z) : 0;
        for (const further of edge ? [0, 50, 100] : []) {
            const there = { x: Math.floor(edge.x + ((edge.x - x) / (way || 1)) * further), y: 80, z: Math.floor(edge.z + ((edge.z - z) / (way || 1)) * further) };
            const inside = [-45, 0, 45].flatMap((dx) => [-45, 0, 45].map((dz) => [dx, dz])).filter(([dx, dz]) => isIn(there.x + dx, there.z + dz)).length;
            if (inside > most) [best, most] = [there, inside];
            await system.waitTicks(1);
        }
        if (most === 9) break;
    }
    return best;
}

test("bushes grow in savannas and jungles", async (t) => {
    const all = { savanna: { chunks: 0, groups: 0 }, jungle: { chunks: 0, groups: 0 } };
    for (const biome of [...WITH, ...WITHOUT]) {
        const place = await findBiome(biome);
        if (!place) {
            t.log("there is no", biome);
            continue;
        }
        const middle = { x: Math.floor(place.x / 16) * 16 + 8, z: Math.floor(place.z / 16) * 16 + 8 };
        await visit(middle, async (overworld) => {
            const perChunk = [], grounds = {}, biomes = {}, heights = [];
            let chunks = 0;
            for (let cx = -AROUND; cx <= AROUND; cx++) {
                for (let cz = -AROUND; cz <= AROUND; cz++) {
                    const x = middle.x + cx * 16 - 8, z = middle.z + cz * 16 - 8;
                    // only land where they should be, or should not
                    if (!overworld.getBiome({ x: x + 8, y: 80, z: z + 8 }).id.endsWith(`:${biome}`)) continue;
                    chunks++;
                    const found = [...overworld.getBlocks(new BlockVolume({ x, y: 50, z }, { x: x + 15, y: 200, z: z + 15 }), { includeTypes: [BUSH] }, true).getBlockLocationIterator()];
                    perChunk.push(found.length);
                    for (const at of found) {
                        const ground = overworld.getBlock({ x: at.x, y: at.y - 1, z: at.z }).typeId.slice(10), where = overworld.getBiome(at).id.slice(10);
                        grounds[ground] = (grounds[ground] ?? 0) + 1;
                        biomes[where] = (biomes[where] ?? 0) + 1;
                        heights.push(at.y);
                    }
                }
            }
            const bushes = perChunk.reduce((sum, n) => sum + n, 0), groups = perChunk.filter((n) => n > 0).length;
            t.log(biome, middle, `${bushes} bushes in ${chunks} chunks, ${groups} chunks have some, ${(bushes / chunks).toFixed(2)} in each`, perChunk.join(" "), grounds, biomes, `from ${Math.min(...heights)} to ${Math.max(...heights)}`);
            if (WITHOUT.includes(biome)) t.ok(Object.keys(biomes).every((where) => /savanna|jungle/.test(where)) || bushes < chunks / 8, `${bushes} bushes in ${biome}`);
            else {
                const kind = all[biome.startsWith("savanna") ? "savanna" : "jungle"];
                kind.chunks += chunks;
                kind.groups += groups;
            }
        });
    }
    for (const [kind, { chunks, groups }] of Object.entries(all)) t.ok(chunks >= 30 && groups > chunks * 0.25, `${groups} of ${chunks} chunks of ${kind} have some`);
}, { ticks: 30000, alone: true });

/** A stone floor high above the land, so that only the biome matters. */
async function platform(t, biome, look) {
    const place = await findBiome(biome);
    await visit(place, async (overworld) => {
        const far = [-64, -48, -32, -16, 0, 16, 32, 48, 64], isIn = (x, z) => overworld.getBiome({ x, y: 160, z }).id === `minecraft:${biome}`;
        const middle = far.flatMap((dx) => far.map((dz) => ({ x: Math.floor(place.x) + dx, z: Math.floor(place.z) + dz }))).sort((a, b) => Math.hypot(a.x - place.x, a.z - place.z) - Math.hypot(b.x - place.x, b.z - place.z))
            .find(({ x, z }) => [-12, -4, 4, 12].every((dx) => [-12, -4, 4, 12].every((dz) => isIn(x + dx, z + dz))));
        const at = (x, y, z) => ({ x: middle.x + x, y: 160 + y, z: middle.z + z });
        overworld.fillBlocks(new BlockVolume(at(-12, -1, -12), at(12, -1, 12)), "minecraft:stone");
        overworld.fillBlocks(new BlockVolume(at(-12, 0, -12), at(12, 6, 12)), "minecraft:air");
        t.log(biome, middle, overworld.getBiome(at(0, 0, 0)).id);
        try {
            await look({ overworld, at, block: (x, y, z) => overworld.getBlock(at(x, y, z)), set: (x, y, z, type) => overworld.getBlock(at(x, y, z)).setType(type), nuggets: () => overworld.getEntities({ type: "minecraft:item", location: at(0, 0, 0), maxDistance: 40 }).map((item) => ({ item, stack: item.getComponent("minecraft:item").itemStack })) });
        } finally {
            for (const entity of overworld.getEntities({ type: "minecraft:item", location: at(0, 0, 0), maxDistance: 40 })) entity.remove();
            overworld.fillBlocks(new BlockVolume(at(-12, -1, -12), at(12, 6, 12)), "minecraft:air");
        }
    });
}
function somebody(t, overworld, at, name, mode = GameMode.Survival) {
    const player = spawnSimulatedPlayer({ dimension: overworld, ...at, x: at.x + 0.5, z: at.z + 0.5 }, name, mode);
    t.cleanup.push(() => player.disconnect());
    return player;
}

for (const biome of ["desert", "mesa"]) {
    test(`panning for gold in a ${biome}`, async (t) => {
        await platform(t, biome, async ({ overworld, at, block, set, nuggets }) => {
            const player = somebody(t, overworld, at(0, 0, 0), `digger_${biome}`);
            await t.wait(20);
            player.setItem(new ItemStack(PAN, 5), 0, true);
            // A simulated player needs a break between two things that it does
            const again = async (action, what) => { await t.until(action, 20, what); };
            /** Clicks on a block and goes on holding the button, like everybody: first the block is asked, then the item is used. */
            const hold = async (x, y, z) => {
                player.lookAtBlock(at(x, y, z));
                await t.wait(3);
                await again(() => player.useItemInSlotOnBlock(0, at(x, y, z), Direction.Up), "a click on a block");
                await again(() => player.useItemInSlot(0), "holding the button");
            };
            const letGo = async () => { player.stopUsingItem(); player.stopInteracting(); await t.wait(8); };
            const pans = () => player.getComponent("minecraft:inventory").container.getItem(0)?.amount ?? 0;
            for (const ground of ["sand", "red_sand", "gravel"]) {
                set(0, 0, 2, `minecraft:${ground}`);
                await hold(0, 0, 2);
                const start = system.currentTick;
                await t.until(() => block(0, 0, 2).typeId === "minecraft:air", 80, `${ground} is sifted away`);
                t.log(ground, "took", system.currentTick - start);
                t.near(system.currentTick - start, 40, 8, `ticks for ${ground}`);
                await letGo();
                t.equal(pans(), 5, "pans left");
                t.ok(nuggets().every(({ stack }) => stack.typeId === "minecraft:gold_nugget"), "only gold");
            }
            t.ok(block(0, 1, 2).typeId === "minecraft:air", "no pan was put down");
            // letting go starts over
            set(0, 0, 2, "minecraft:sand");
            await hold(0, 0, 2);
            await t.wait(25);
            await letGo();
            await hold(0, 0, 2);
            await t.wait(25);
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after letting go in between");
            await letGo();
            // looking away too
            set(2, 0, 2, "minecraft:stone");
            await hold(0, 0, 2);
            await t.wait(25);
            player.lookAtBlock(at(2, 0, 2));
            await t.wait(6);
            player.lookAtBlock(at(0, 0, 2));
            await t.wait(25);
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after looking away in between");
            await t.until(() => block(0, 0, 2).typeId === "minecraft:air", 40, "it goes on");
            // a column: the next one falls down and is sifted too
            for (const y of [0, 1, 2]) set(0, y, 2, "minecraft:sand");
            player.lookAtBlock(at(0, 0, 2));
            await t.wait(160);
            t.ok([0, 1, 2].every((y) => block(0, y, 2).typeId === "minecraft:air"), "holding goes on with the next ones");
            await letGo();
            // sneaking puts the pan down, and a normal click does on other blocks
            set(0, 0, 2, "minecraft:sand");
            player.isSneaking = true;
            await t.wait(2);
            await hold(0, 0, 2);
            await t.wait(60);
            await letGo();
            player.isSneaking = false;
            t.equal(`${block(0, 0, 2).typeId} ${block(0, 1, 2).typeId} ${pans()}`, `minecraft:sand ${PAN} 4`, "sneaking");
            player.lookAtBlock(at(2, 0, 2));
            await t.wait(3);
            await again(() => player.useItemInSlotOnBlock(0, at(2, 0, 2), Direction.Up), "a click on stone");
            await t.wait(3);
            await letGo();
            t.equal(`${block(2, 1, 2).typeId} ${pans()}`, `${PAN} 3`, "on stone");
            // creative works, adventure doesn't
            for (const mode of [GameMode.Creative, GameMode.Adventure]) {
                player.setGameMode(mode);
                set(0, 1, 2, "minecraft:air");
                set(0, 0, 2, "minecraft:sand");
                await t.wait(5);
                await hold(0, 0, 2);
                await t.wait(55);
                t.equal(block(0, 0, 2).typeId, mode === GameMode.Creative ? "minecraft:air" : "minecraft:sand", `in ${mode} mode`);
                await letGo();
            }
        });
    }, { ticks: 3000, alone: true });
}

test("how much gold there is", async (t) => {
    for (const { biome, odds, most } of [{ biome: "desert", odds: 8, most: 1 }, { biome: "mesa", odds: 4, most: 2 }]) {
        await platform(t, biome, async ({ overworld, at, block, set, nuggets }) => {
            const players = [];
            for (let i = 0; i < 20; i++) players.push({ x: (i % 5) * 4 - 8, z: Math.floor(i / 5) * 5 - 9 });
            for (const [i, one] of players.entries()) one.player = somebody(t, overworld, at(one.x, 0, one.z), `${biome}_${i}`);
            await t.wait(20);
            for (const { player, x, z } of players) {
                set(x, 0, z + 2, "minecraft:sand");
                player.setItem(new ItemStack(PAN), 0, true);
                player.lookAtBlock(at(x, 0, z + 2));
            }
            await t.wait(4);
            for (const { player } of players) await t.until(() => player.useItemInSlot(0), 20, "holding the button");
            const found = {};
            let blocks = 0;
            for (let tick = 0; tick < 1700; tick++) {
                await t.wait(1);
                for (const one of players) {
                    const { x, z } = one;
                    if (block(x, 0, z + 2).typeId !== "minecraft:air") continue;
                    blocks++;
                    one.blocks = (one.blocks ?? 0) + 1;
                    set(x, 0, z + 2, "minecraft:sand");
                }
                for (const { item, stack } of nuggets()) {
                    found[stack.amount] = (found[stack.amount] ?? 0) + 1;
                    item.remove();
                }
            }
            const finds = Object.values(found).reduce((sum, n) => sum + n, 0);
            t.log(biome, blocks, "blocks", finds, "with gold, nuggets at once", found, "one in", (blocks / finds).toFixed(2), "by each", players.map((one) => one.blocks ?? 0).join(" "));
            t.ok(players.every((one) => one.blocks >= 38), "somebody found less to sift");
            t.near(finds / blocks, 1 / odds, 4 * Math.sqrt((1 / odds) * (1 - 1 / odds) / blocks), `${biome}: share of blocks with gold`);
            t.equal(Object.keys(found).join(), most === 1 ? "1" : "1,2", "nuggets at once");
            for (const { player } of players) player.disconnect();
        });
    }
}, { ticks: 6000, alone: true });

test("a pan dries while nobody is there", async (t) => {
    const overworld = world.getDimension("overworld"), middle = { x: 600, z: 600 }, at = { x: 600, y: 250, z: 600 };
    const filling = () => ["a", "b", "c"].map((letter) => overworld.getBlock(at).permutation.getState(`${Q}filling_${letter}`)).join();
    world.setAbsoluteTime(24000 * 5 + 3000);
    await visit(middle, async () => {
        overworld.getBlock(at).setPermutation(BlockPermutation.resolve(PAN, { [`${Q}filling_a`]: 0, [`${Q}filling_b`]: 0, [`${Q}filling_c`]: 1 }));
        await t.wait(45);
    });
    await t.until(() => !overworld.isChunkLoaded(at), 400, "the place is unloaded");
    // it comes back at night, when the sky is dark
    world.setAbsoluteTime(24000 * 8 + 18000);
    await visit(middle, async () => {
        await t.wait(45);
        t.equal(filling(), "0,1,1", "a berry after almost four days");
        overworld.getBlock(at).setType("minecraft:air");
    });
    world.setAbsoluteTime(6000);
}, { ticks: 1500, alone: true });
