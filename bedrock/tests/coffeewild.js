// world: normal
// Whether there is gold in deserts, mesas and their rivers. Needs a world with land.
import { BlockPermutation, BlockVolume, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const PAN = `${Q}pan`;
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

// A simulated player needs a break between two things that it does
const again = (t, action, what) => t.until(action, 20, what);
/** Clicks on a block and goes on holding the button, like everybody: first the block is asked, then the item is used. */
async function hold(t, player, at) {
    player.lookAtBlock(at);
    await t.wait(3);
    await again(t, () => player.useItemInSlotOnBlock(0, at, Direction.Up), "a click on a block");
    await again(t, () => player.useItemInSlot(0), "holding the button");
}
async function letGo(t, player) {
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(8);
}
const pans = (player) => player.getComponent("minecraft:inventory").container.getItem(0)?.amount ?? 0;

for (const biome of ["desert", "mesa"]) {
    test(`panning for gold in a ${biome}`, async (t) => {
        await platform(t, biome, async ({ overworld, at, block, set, nuggets }) => {
            const player = somebody(t, overworld, at(0, 0, 0), `digger_${biome}`);
            await t.wait(20);
            player.setItem(new ItemStack(PAN, 5), 0, true);
            for (const ground of ["sand", "red_sand", "gravel"]) {
                set(0, 0, 2, `minecraft:${ground}`);
                await hold(t, player, at(0, 0, 2));
                const start = system.currentTick;
                await t.until(() => block(0, 0, 2).typeId === "minecraft:air", 80, `${ground} is sifted away`);
                t.log(ground, "took", system.currentTick - start);
                t.near(system.currentTick - start, 40, 8, `ticks for ${ground}`);
                await letGo(t, player);
                t.equal(pans(player), 5, "pans left");
                t.ok(nuggets().every(({ stack }) => stack.typeId === "minecraft:gold_nugget"), "only gold");
            }
            t.ok(block(0, 1, 2).typeId === "minecraft:air", "no pan was put down");
            // letting go starts over
            set(0, 0, 2, "minecraft:sand");
            await hold(t, player, at(0, 0, 2));
            await t.wait(25);
            await letGo(t, player);
            await hold(t, player, at(0, 0, 2));
            await t.wait(25);
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after letting go in between");
            await letGo(t, player);
            // looking away too
            set(2, 0, 2, "minecraft:stone");
            await hold(t, player, at(0, 0, 2));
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
            await letGo(t, player);
            // sneaking puts the pan down, and a normal click does on other blocks
            set(0, 0, 2, "minecraft:sand");
            player.isSneaking = true;
            await t.wait(2);
            await hold(t, player, at(0, 0, 2));
            await t.wait(60);
            await letGo(t, player);
            player.isSneaking = false;
            t.equal(`${block(0, 0, 2).typeId} ${block(0, 1, 2).typeId} ${pans(player)}`, `minecraft:sand ${PAN} 4`, "sneaking");
            player.lookAtBlock(at(2, 0, 2));
            await t.wait(3);
            await again(t, () => player.useItemInSlotOnBlock(0, at(2, 0, 2), Direction.Up), "a click on stone");
            await t.wait(3);
            await letGo(t, player);
            t.equal(`${block(2, 1, 2).typeId} ${pans(player)}`, `${PAN} 3`, "on stone");
            // creative works, adventure doesn't
            for (const mode of [GameMode.Creative, GameMode.Adventure]) {
                player.setGameMode(mode);
                set(0, 1, 2, "minecraft:air");
                set(0, 0, 2, "minecraft:sand");
                await t.wait(5);
                await hold(t, player, at(0, 0, 2));
                await t.wait(55);
                t.equal(block(0, 0, 2).typeId, mode === GameMode.Creative ? "minecraft:air" : "minecraft:sand", `in ${mode} mode`);
                await letGo(t, player);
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

// ---- rivers

/** The highest water in rivers. */
const SURFACE = 62;
const PANNABLE = ["minecraft:sand", "minecraft:red_sand", "minecraft:gravel"];

/** How often each biome is found from a place on: in a part of 0 to 1 of all places that are not farther away. */
function shareOf(biomes, x, z, distance) {
    const near = biomes.filter((one) => Math.hypot(one.x - x, one.z - z) <= distance);
    return (kind) => near.filter((one) => one.kinds.includes(kind)).length / near.length;
}

/** Looks at the bed of a river. gold: what biome it flows by, or none. Places that are not clear, where a desert or mesa begins about 32 blocks away, are left out. */
async function bedOf(t, overworld, middle, gold) {
    const biomes = [], beds = [];
    for (let x = middle.x - 100; x <= middle.x + 100; x += 4) for (let z = middle.z - 100; z <= middle.z + 100; z += 4) {
        try {
            biomes.push({ x, z, kinds: [56, 120].map((y) => overworld.getBiome({ x, y, z })).map((found) => ["river", "mesa", "desert"].find((kind) => found.hasTags([kind])) ?? "other") });
        } catch { /* nothing is loaded there */ }
    }
    for (const one of biomes.filter(({ x, z, kinds }) => kinds[0] === "river" && Math.hypot(x - middle.x, z - middle.z) < 64)) {
        const near = shareOf(biomes, one.x, one.z, 26), around = shareOf(biomes, one.x, one.z, 40);
        if (gold === "none" ? around("desert") + around("mesa") > 0 : near(gold) < 0.2 || around(gold === "mesa" ? "desert" : "mesa") > 0) continue;
        for (const dx of [0, 1, 2, 3]) for (const dz of [0, 1, 2, 3]) {
            const at = { x: one.x + dx, y: SURFACE, z: one.z + dz };
            if (overworld.getBlock(at).typeId !== "minecraft:water") continue;
            const block = overworld.getBlockBelow(at, { includeLiquidBlocks: false, includePassableBlocks: false });
            if (overworld.getBiome(block.location).hasTags(["river"])) beds.push({ ...block.location, type: block.typeId });
        }
        await system.waitTicks(1);
    }
    const counts = {};
    for (const { type } of beds) counts[type.slice(10)] = (counts[type.slice(10)] ?? 0) + 1;
    const share = beds.filter(({ type }) => PANNABLE.includes(type)).length / beds.length;
    t.log(gold, "river at", middle, beds.length, "blocks of its bed, to pan:", share.toFixed(2), counts);
    return beds;
}

/** Goes to a river by a desert or mesa, or to one that is far from both, which has enough places where somebody can stand on the bed beside a block at the same height. */
async function river(t, gold, needed, look) {
    const closest = (x, z, biome) => world.getDimension("overworld").calculateClosestBiomeFromSeed({ x, y: 64, z }, `minecraft:${biome}`);
    const far = (a, b) => (a && b ? Math.hypot(a.x - b.x, a.z - b.z) : Infinity);
    const seen = [];
    for (const [x, z] of [[0, 0], [2500, 0], [0, -2500], [0, 2500], [-2500, 0], [5000, 0], [0, -5000], [0, 5000], [-5000, 0]]) {
        const start = gold === "none" ? { x, z } : closest(x, z, gold);
        for (const [dx, dz] of start ? [[0, 0], [150, 0], [0, 150], [-150, 0], [0, -150], [300, 0], [0, 300], [-300, 0], [0, -300]] : []) {
            await system.waitTicks(1);
            const there = closest(start.x + dx, start.z + dz, "river");
            if (!there || seen.some((one) => far(one, there) < 64)) continue;
            seen.push(there);
            const ways = ["desert", "mesa"].map((biome) => far(closest(there.x, there.z, biome), there));
            if (gold === "none" ? Math.min(...ways) < 150 : ways[["desert", "mesa"].indexOf(gold)] > 50) continue;
            const isDone = await visit({ x: Math.floor(there.x), z: Math.floor(there.z) }, async (overworld) => {
                const beds = await bedOf(t, overworld, { x: Math.floor(there.x), z: Math.floor(there.z) }, gold);
                const spots = [];
                for (const bed of beds) {
                    const block = beds.find((one) => one.x === bed.x && one.y === bed.y && one.z === bed.z + 1);
                    if (block && SURFACE - bed.y >= 2 && !spots.some(({ feet }) => Math.abs(feet.x - bed.x) < 3 && Math.abs(feet.z - bed.z) < 4)) spots.push({ feet: { ...bed, y: bed.y + 1 }, block });
                }
                if (spots.length < needed) return false;
                await look({ overworld, beds, spots });
                return true;
            });
            if (isDone) return;
        }
    }
    throw new Error(`no river by a ${gold} with ${needed} places`);
}

/** A place on land from where somebody can see one of these blocks through the water. */
function shoreBy(overworld, blocks) {
    for (const block of blocks) for (let dx = -3; dx <= 3; dx++) for (let dz = -3; dz <= 3; dz++) {
        const ground = overworld.getBlockBelow({ x: block.x + dx, y: SURFACE + 6, z: block.z + dz }, { includeLiquidBlocks: true, includePassableBlocks: false });
        if (!ground || ground.isLiquid || ground.y < SURFACE || ground.y > SURFACE + 1 || !ground.above(1).isAir || !ground.above(2).isAir) continue;
        const eye = { x: ground.x + 0.5, y: ground.y + 2.62, z: ground.z + 0.5 }, way = { x: block.x + 0.5 - eye.x, y: block.y + 0.5 - eye.y, z: block.z + 0.5 - eye.z }, length = Math.hypot(way.x, way.y, way.z);
        const hit = overworld.getBlockFromRay(eye, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: 12, includeLiquidBlocks: false, includePassableBlocks: false });
        if (length < 5.3 && hit && hit.block.x === block.x && hit.block.y === block.y && hit.block.z === block.z) return { feet: { x: ground.x, y: ground.y + 1, z: ground.z }, block, length };
    }
}

for (const gold of ["desert", "mesa"]) {
    test(`panning for gold in a river at a ${gold}`, async (t) => {
        await river(t, gold, 1, async ({ overworld, beds, spots }) => {
            const events = [];
            const clicks = world.beforeEvents.playerInteractWithBlock.subscribe((event) => void events.push(`click on ${event.block.typeId} ${event.isFirstEvent} ${event.cancel}`));
            const uses = world.afterEvents.itemStartUse.subscribe(({ itemStack }) => void events.push(`use ${itemStack.typeId}`));
            t.cleanup.push(() => { world.beforeEvents.playerInteractWithBlock.unsubscribe(clicks); world.afterEvents.itemStartUse.unsubscribe(uses); });
            const wet = spots.find(({ block }) => PANNABLE.includes(block.type)) ?? spots[0];
            const dry = shoreBy(overworld, beds.filter(({ type, y }) => PANNABLE.includes(type) && y < SURFACE)) ?? shoreBy(overworld, beds.filter(({ y }) => y < SURFACE));
            t.log("in the water", wet, "on the shore", dry);
            const look = (at) => overworld.getBlock(at);
            const nuggets = (at) => overworld.getEntities({ type: "minecraft:item", location: at, maxDistance: 12 }).filter((item) => item.getComponent("minecraft:item").itemStack.typeId === "minecraft:gold_nugget");
            for (const [where, spot] of Object.entries({ "in the water": wet, "on the shore": dry })) {
                const { feet, block } = spot, player = somebody(t, overworld, feet, `river_${gold}_${where.length}`);
                player.addEffect("water_breathing", 20000, { showParticles: false });
                await t.wait(30);
                player.setItem(new ItemStack(PAN, 5), 0, true);
                if (!PANNABLE.includes(block.type)) look(block).setType("minecraft:sand");
                player.lookAtBlock(block);
                await t.wait(3);
                const views = Object.fromEntries([5.5, 7, 12].map((maxDistance) => [maxDistance, player.getBlockFromViewDirection({ maxDistance })?.block.typeId]));
                t.log(where, "feet", player.location, "in water", player.isInWater, "looks at", look(block).typeId, "above it", look({ ...block, y: block.y + 1 }).typeId, "sees", views);
                // what the game itself finds on the way to the block
                events.length = 0;
                t.log(where, "interact", player.interact(), events.splice(0));
                await letGo(t, player);
                player.startBuild();
                await t.wait(6);
                player.stopBuild();
                await letGo(t, player);
                t.log(where, "building", events.splice(0), look({ ...block, y: block.y + 1 }).typeId, pans(player));
                events.length = 0;
                await hold(t, player, block);
                const start = system.currentTick;
                await t.until(() => look(block).typeId !== "minecraft:sand" && look(block).typeId !== block.type, 80, `it is sifted away ${where}`);
                t.log(where, "took", system.currentTick - start, "now", look(block).typeId, events.splice(0));
                t.near(system.currentTick - start, 40, 8, `ticks ${where}`);
                await t.until(() => look(block).typeId === "minecraft:water" || look(block).typeId === "minecraft:flowing_water", 20, "the water flows back");
                await t.wait(20);
                t.log(where, "after a second", look(block).typeId, look(block).permutation.getAllStates());
                // until there is a nugget
                let blocks = 0, nugget;
                while (!nugget) {
                    for (const item of nuggets(feet)) item.remove();
                    look(block).setType("minecraft:gravel");
                    await t.until(() => look(block).typeId !== "minecraft:gravel", 90, `the next one is sifted ${where}`);
                    blocks++;
                    [nugget] = nuggets(feet);
                }
                await letGo(t, player);
                const way = [];
                for (let i = 0; i < 6 && nugget.isValid; i++) {
                    way.push([nugget.location.x - block.x, nugget.location.y - block.y, nugget.location.z - block.z].map((n) => n.toFixed(1)).join(" "));
                    await t.wait(20);
                }
                const picked = () => t.carried(player, "minecraft:gold_nugget");
                t.log(where, "nugget after", blocks, "blocks, goes", way, "picked up", picked());
                if (nugget.isValid) player.teleport(nugget.location);
                await t.until(() => picked() > 0, 60, `the nugget is picked up ${where}`);
                // sneaking puts the pan down
                player.teleport({ x: feet.x + 0.5, y: feet.y, z: feet.z + 0.5 });
                look(block).setType("minecraft:sand");
                await t.wait(20);
                t.equal(pans(player), 5, "pans left");
                player.isSneaking = true;
                await t.wait(2);
                await hold(t, player, block);
                await t.wait(60);
                await letGo(t, player);
                player.isSneaking = false;
                t.equal(`${look(block).typeId} ${look({ ...block, y: block.y + 1 }).typeId} ${pans(player)}`, `minecraft:sand ${PAN} 4`, `sneaking ${where}`);
                look({ ...block, y: block.y + 1 }).setType("minecraft:water");
                if (where === "in the water") {
                    player.teleport({ x: feet.x + 0.5, y: feet.y + 1.5, z: feet.z + 0.5 });
                    player.swim();
                    await t.wait(5);
                    await hold(t, player, block);
                    t.log("swims", player.isSwimming, player.location, player.getHeadLocation());
                    await t.until(() => look(block).typeId !== "minecraft:sand", 80, "a swimmer sifts it away");
                    t.log("swam", player.isSwimming, player.location, player.getHeadLocation());
                    await letGo(t, player);
                    player.stopSwimming();
                }
                player.disconnect();
            }
        });
    }, { ticks: 6000, alone: true });
}

test("no gold in other rivers", async (t) => {
    await river(t, "none", 1, async ({ overworld, spots }) => {
        const [{ feet, block }] = spots, player = somebody(t, overworld, feet, "river_none");
        const look = (at) => overworld.getBlock(at), above = { ...block, y: block.y + 1 };
        player.addEffect("water_breathing", 20000, { showParticles: false });
        await t.wait(20);
        player.setItem(new ItemStack(PAN, 5), 0, true);
        for (const ground of ["sand", "red_sand", "gravel"]) {
            look(block).setType(`minecraft:${ground}`);
            look(above).setType("minecraft:water");
            await hold(t, player, block);
            await t.wait(60);
            await letGo(t, player);
            t.equal(`${look(block).typeId} ${look(above).typeId}`, `minecraft:${ground} ${PAN}`, `on ${ground}`);
        }
        t.equal(pans(player), 2, "pans left");
        let start = Date.now();
        for (let i = 0; i < 12800; i++) overworld.getBiome({ x: block.x + (i % 32), y: block.y + (i % 2) * 64, z: block.z });
        t.log("looking for 12800 biomes takes", Date.now() - start, "ms");
        try {
            t.log("far away", overworld.getBiome({ x: block.x + 9000, y: 60, z: block.z }).id);
        } catch (error) {
            t.log("far away", error?.constructor?.name, String(error));
        }
    });
}, { ticks: 3000, alone: true });

test("how much gold there is in rivers", async (t) => {
    for (const { gold, odds, most } of [{ gold: "desert", odds: 8, most: 1 }, { gold: "mesa", odds: 4, most: 2 }]) {
        await river(t, gold, 20, async ({ overworld, spots }) => {
            const players = spots.slice(0, 20);
            for (const [i, one] of players.entries()) {
                one.player = somebody(t, overworld, one.feet, `river_${gold}_${i}`);
                one.player.addEffect("water_breathing", 20000, { showParticles: false });
            }
            await t.wait(40);
            const look = (one) => overworld.getBlock(one.block);
            for (const one of players) {
                look(one).setType("minecraft:sand");
                one.player.setItem(new ItemStack(PAN), 0, true);
                one.player.lookAtBlock(one.block);
            }
            await t.wait(4);
            for (const { player } of players) await t.until(() => player.useItemInSlot(0), 20, "holding the button");
            const found = {};
            let blocks = 0;
            for (let tick = 0; tick < 1700; tick++) {
                await t.wait(1);
                for (const one of players) {
                    if (look(one).typeId === "minecraft:sand") continue;
                    one.blocks = (one.blocks ?? 0) + 1;
                    blocks++;
                    look(one).setType("minecraft:sand");
                }
                for (const { player } of players) for (const item of overworld.getEntities({ type: "minecraft:item", location: player.location, maxDistance: 8 })) {
                    const stack = item.getComponent("minecraft:item").itemStack;
                    if (stack.typeId === "minecraft:gold_nugget") found[stack.amount] = (found[stack.amount] ?? 0) + 1;
                    item.remove();
                }
            }
            const finds = Object.values(found).reduce((sum, n) => sum + n, 0);
            t.log(gold, blocks, "blocks", finds, "with gold, nuggets at once", found, "one in", (blocks / finds).toFixed(2), "by each", players.map((one) => one.blocks ?? 0).join(" "));
            t.ok(players.every((one) => one.blocks >= 38), "somebody found less to sift");
            t.near(finds / blocks, 1 / odds, 4 * Math.sqrt((1 / odds) * (1 - 1 / odds) / blocks), `${gold}: share of blocks with gold`);
            t.equal(Object.keys(found).join(), most === 1 ? "1" : "1,2", "nuggets at once");
            for (const { player } of players) player.disconnect();
        });
    }
}, { ticks: 9000, alone: true });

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
