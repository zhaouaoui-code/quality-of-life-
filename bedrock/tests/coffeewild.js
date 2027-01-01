// world: normal
// Where gold and iron can be panned for. Needs a world with land.
import { BlockPermutation, BlockVolume, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { METAL, METAL_PAN, PAN, ask, carriedMetal, inHand, isPan, press } from "./coffeetools.js";
import { test } from "./harness.js";

const Q = "quality_of_life:";
/** How far each way is looked at from the middle, if nothing else is said. */
const FAR = 88;

/** Looks at a part of the world that is loaded meanwhile. */
async function visit(middle, look, far = FAR) {
    const overworld = world.getDimension("overworld");
    await world.tickingAreaManager.createTickingArea("visit", { dimension: overworld, from: { x: middle.x - far, y: 80, z: middle.z - far }, to: { x: middle.x + far, y: 80, z: middle.z + far } });
    await system.waitTicks(20);
    try {
        return await look(overworld);
    } finally {
        world.tickingAreaManager.removeTickingArea("visit");
        await system.waitTicks(5);
    }
}
function somebody(t, overworld, at, name, mode = GameMode.Survival) {
    const player = spawnSimulatedPlayer({ dimension: overworld, ...at, x: at.x + 0.5, z: at.z + 0.5 }, name, mode);
    t.cleanup.push(() => player.disconnect());
    return player;
}

/** All pans that somebody has, with metal or without. */
function pansOf(player) {
    const container = player.getComponent("minecraft:inventory").container;
    return Array.from({ length: container.size }, (_, slot) => container.getItem(slot)).filter(isPan).reduce((sum, { amount }) => sum + amount, 0);
}
/** Everything that lies around and could come out of a pan. */
const lost = (overworld, at) => overworld.getEntities({ type: "minecraft:item", location: at, maxDistance: 24 }).map((item) => item.getComponent("minecraft:item").itemStack).filter((stack) => METAL.includes(stack.typeId) || isPan(stack)).map((stack) => `${stack.typeId} ${stack.amount}`).join();
const sum = (numbers) => numbers.reduce((all, n) => all + n, 0);

/** The highest water in rivers. */
const SURFACE = 62;
/** How far a river can be from what it has its metal from. */
const REACH = { mesa: 32, desert: 32, cherry_grove: 64 };
const KINDS = Object.keys(REACH);
/** Between the places that are looked at. */
const STEP = 4;

/** Reads the biomes of a part of the world. Returns what tells how far each of KINDS is from a place. */
async function survey(overworld, middle, far) {
    const cells = [], places = {};
    for (let x = middle.x - far; x <= middle.x + far; x += STEP) {
        for (let z = middle.z - far; z <= middle.z + far; z += STEP) {
            try {
                const found = [56, 120].map((y) => overworld.getBiome({ x, y, z }));
                cells.push({ x, z, isRiver: found[0].hasTags(["river"]), isRiverOnTop: overworld.getBiome({ x, y: SURFACE, z }).hasTags(["river"]), kinds: KINDS.filter((kind) => found.some((biome) => biome.hasTags([kind]))) });
            } catch { /* nothing is loaded there */ }
        }
        await system.waitTicks(1);
    }
    for (const kind of KINDS) places[kind] = cells.filter(({ kinds }) => kinds.includes(kind));
    return { rivers: cells.filter(({ isRiver }) => isRiver), onTop: cells.filter(({ isRiverOnTop }) => isRiverOnTop), places, away: (kind, { x, z }) => places[kind].reduce((best, one) => Math.min(best, Math.hypot(one.x - x, one.z - z)), Infinity) };
}

/** How far from the middle water at the edges of a river is looked for. All that it is joined to has to be loaded. */
const EDGES = 40;
/** All water of a river that already belongs to the desert or mesa beside it, the one furthest from the river's own biome first. */
async function edgesOf(overworld, middle, wanted, { onTop }, around) {
    const key = (x, z) => `${x} ${z}`, wet = new Set(), from = { x: middle.x - around, z: middle.z - around }, to = { x: middle.x + around, z: middle.z + around };
    for (let x = from.x; x <= to.x; x++) {
        for (const { z } of overworld.getBlocks(new BlockVolume({ x, y: SURFACE, z: from.z }, { x, y: SURFACE, z: to.z }), { includeTypes: ["minecraft:water"] }, true).getBlockLocationIterator()) wet.add(key(x, z));
        if (x % 8 === 0) await system.waitTicks(1);
    }
    // From the river's own biome over the water, block by block, but not through the sea
    const waters = [], todo = onTop.filter(({ x, z }) => wet.delete(key(x, z)));
    for (const { x, z } of todo) for (const [nextX, nextZ] of [[x + 1, z], [x - 1, z], [x, z + 1], [x, z - 1]]) {
        if (!wet.delete(key(nextX, nextZ))) continue;
        const at = { x: nextX, y: SURFACE, z: nextZ }, biome = overworld.getBiome(at);
        if (biome.hasTags(["ocean"])) continue;
        todo.push(at);
        if (todo.length % 2000 === 0) await system.waitTicks(1);
        if (Math.abs(nextX - middle.x) <= EDGES && Math.abs(nextZ - middle.z) <= EDGES && biome.hasTags([wanted]) && overworld.getBlock({ ...at, y: SURFACE + 1 }).isAir) waters.push({ ...at, away: onTop.reduce((best, one) => Math.min(best, Math.hypot(one.x + 1.5 - nextX, one.z + 1.5 - nextZ)), Infinity) });
    }
    return waters.sort((a, b) => b.away - a.away);
}
/** The water at the surface of a river, at places that are clearly near one of KINDS and not near another, or far from all. */
async function watersOf(overworld, middle, wanted, { rivers, away }) {
    const waters = [];
    for (const one of rivers.filter(({ x, z }) => Math.hypot(x - middle.x, z - middle.z) < 40)) {
        if (!KINDS.every((kind) => (kind === wanted ? away(kind, one) < REACH[kind] - 12 : away(kind, one) > REACH[kind] + 12))) continue;
        for (const dx of [0, 1, 2, 3]) for (const dz of [0, 1, 2, 3]) {
            const at = { x: one.x + dx, y: SURFACE, z: one.z + dz }, block = overworld.getBlock(at);
            if (block?.typeId === "minecraft:water" && block.above(1).isAir && overworld.getBiome(at).hasTags(["river"])) waters.push(at);
        }
        await system.waitTicks(1);
    }
    return waters;
}

/** Goes to a river by one of KINDS, or to one that is far from all, and looks for a place where somebody can stand on the bed with the head above the water, and for one on the shore. Or only for one at its edge in the desert or mesa. */
async function river(t, wanted, look, isEdge = false) {
    const closest = (x, z, biome) => world.getDimension("overworld").calculateClosestBiomeFromSeed({ x, y: 64, z }, `minecraft:${biome}`);
    const far = (a, b) => (a && b ? Math.hypot(a.x - b.x, a.z - b.z) : Infinity);
    const seen = [];
    for (const [x, z] of [[0, 0], [2500, 0], [0, -2500], [0, 2500], [-2500, 0], [5000, 0], [0, -5000], [0, 5000], [-5000, 0], [5000, 5000], [-5000, -5000], [-5000, 5000], [5000, -5000]]) {
        const start = wanted === "none" ? { x, z } : closest(x, z, wanted);
        for (const [dx, dz] of start ? [[0, 0], [150, 0], [0, 150], [-150, 0], [0, -150], [300, 0], [0, 300], [-300, 0], [0, -300]] : []) {
            await system.waitTicks(1);
            const there = closest(start.x + dx, start.z + dz, "river");
            if (!there || seen.some((one) => far(one, there) < 64)) continue;
            seen.push(there);
            const ways = KINDS.map((kind) => far(closest(there.x, there.z, kind), there));
            if (wanted === "none" ? Math.min(...ways) < 150 : ways[KINDS.indexOf(wanted)] > REACH[wanted] + 20) continue;
            const middle = { x: Math.floor(there.x), z: Math.floor(there.z) }, around = 40 + REACH[wanted === "none" ? "cherry_grove" : wanted] + 16;
            const isDone = await visit(middle, async (overworld) => {
                const biomes = await survey(overworld, middle, around), waters = await (isEdge ? edgesOf : watersOf)(overworld, middle, wanted, biomes, around);
                const isThere = (x, z) => waters.some((one) => one.x === x && one.z === z);
                // In the middle of the river, and on the shore
                const wet = waters.find(({ x, z }) => [-1, 0, 1].every((dx) => [-1, 0, 1, 2].every((dz) => isThere(x + dx, z + dz)))), dry = shoreBy(overworld, waters);
                t.log(wanted, "river at", middle, waters.length, "blocks of water, in it", wet, "on the shore", dry);
                if (!dry || (!wet && !isEdge)) return false;
                await look({ overworld, middle, biomes, waters, wet: wet && { feet: wet, water: { ...wet, z: wet.z + 1 } }, dry });
                return true;
            }, around);
            if (isDone) return;
        }
    }
    throw new Error(`no river by a ${wanted} where somebody can stand in the water and on the shore`);
}

/** Where the middle of a block of water is at the surface. */
const surfaceOf = ({ x, y, z }) => ({ x: x + 0.5, y: y + 0.89, z: z + 0.5 });
/** A place on land from where somebody can see one of these blocks of water. */
function shoreBy(overworld, waters) {
    for (const water of waters) for (let dx = -3; dx <= 3; dx++) for (let dz = -3; dz <= 3; dz++) {
        const ground = overworld.getBlockBelow({ x: water.x + dx, y: SURFACE + 6, z: water.z + dz }, { includeLiquidBlocks: true, includePassableBlocks: false });
        if (!ground || ground.isLiquid || ground.y < SURFACE || ground.y > SURFACE + 1 || !ground.above(1).isAir || !ground.above(2).isAir) continue;
        // A simulated player doesn't stand exactly in the middle
        const isClear = [[0.5, 0.5], [0.25, 0.25], [0.25, 0.75], [0.75, 0.25], [0.75, 0.75]].every(([x, z]) => {
            const eye = { x: ground.x + x, y: ground.y + 2.62, z: ground.z + z }, to = surfaceOf(water), way = { x: to.x - eye.x, y: to.y - eye.y, z: to.z - eye.z }, length = Math.hypot(way.x, way.y, way.z);
            const hit = overworld.getBlockFromRay(eye, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: 12, includeLiquidBlocks: true, includePassableBlocks: true });
            return length < 4.6 && hit?.block.typeId === "minecraft:water";
        });
        if (isClear) return { feet: { x: ground.x, y: ground.y + 1, z: ground.z }, water };
    }
}

/** Compares what the add-on finds all around with how far everything is away. */
async function compareMap(t, overworld, middle, wanted, { rivers, away }) {
    const size = 20, start = { x: middle.x - 40, y: 56, z: middle.z - 40 }, letters = Object.fromEntries(KINDS.map((kind) => [kind[0], kind]));
    const { map } = await ask(t, { dimension: overworld.id, ...start, size, step: STEP });
    const counts = {}, wrong = [];
    for (let i = 0; i < map.length; i++) {
        const cell = { x: start.x + (i % size) * STEP, z: start.z + Math.floor(i / size) * STEP };
        if (!rivers.some(({ x, z }) => x === cell.x && z === cell.z)) continue;
        counts[map[i]] = (counts[map[i]] ?? 0) + 1;
        const ways = Object.fromEntries(KINDS.map((kind) => [kind, away(kind, cell)])), found = letters[map[i]];
        // The biomes are only known every few blocks, and the add-on looks every 8 blocks
        const isRight = found ? ways[found] <= REACH[found] + 6 && KINDS.every((kind) => ways[kind] > ways[found] - 20 || ways[kind] > REACH[kind] - 8) : KINDS.every((kind) => ways[kind] > REACH[kind] - 12);
        if (!isRight) wrong.push(`${map[i]} ${KINDS.map((kind) => ways[kind].toFixed(0)).join("/")}`);
    }
    t.log(wanted, "what the river has", counts, "not as expected", wrong.length, wrong.slice(0, 12));
    t.ok(sum(Object.values(counts)) > 20, "too little of the river");
    t.ok(wrong.length <= 0.03 * sum(Object.values(counts)), `${wrong.length} places are wrong`);
}

/** Lets somebody with pans look at the water of a river, and press the button. */
async function atRiver(t, overworld, { feet, water }, name) {
    const player = somebody(t, overworld, feet, name);
    await t.wait(30);
    player.setItem(new ItemStack(PAN, 5), 0, true);
    player.teleport({ x: feet.x + 0.5, y: feet.y, z: feet.z + 0.5 });
    await t.wait(5);
    player.lookAtLocation(surfaceOf(water));
    await t.wait(5);
    t.log(name, "feet", player.location, "in water", player.isInWater, "looks at", water);
    return player;
}
/** Everything around a place that could be a pan. */
const pansBy = (overworld, { x, y, z }) => [...overworld.getBlocks(new BlockVolume({ x: x - 6, y: y - 8, z: z - 6 }, { x: x + 6, y: y + 4, z: z + 6 }), { includeTypes: [PAN, METAL_PAN] }, true).getBlockLocationIterator()].length;
const leftAt = async (t, overworld, water) => (await ask(t, { dimension: overworld.id, ...water })).scoops;

for (const [wanted, kinds, enough] of [["desert", [2, 0], 1], ["mesa", [2, 0], 3], ["cherry_grove", [3, 1, 4], 3]]) {
    test(`panning in a river at a ${wanted}`, async (t) => {
        await river(t, wanted, async ({ overworld, middle, biomes, wet, dry }) => {
            await compareMap(t, overworld, middle, wanted, biomes);
            for (const [where, spot] of Object.entries({ "in the water": wet, "on the shore": dry })) {
                // somebody who stands in it needs the head above it
                if (spot === wet) overworld.getBlock({ ...wet.feet, y: SURFACE - 1 }).setType("minecraft:stone");
                const player = await atRiver(t, overworld, spot, `river_${wanted}_${where.length}`);
                const clock = world.getAbsoluteTime(), before = await leftAt(t, overworld, spot.water), start = system.currentTick, letGo = press(t, player);
                await t.wait(160);
                t.equal(before - await leftAt(t, overworld, spot.water), 3, `scoops in ${system.currentTick - start} ticks ${where}`);
                // until there are some things in the pan. A day later the river is full again
                let metal = await carriedMetal(t, player);
                for (let i = 0; i < 70 && sum(metal) < enough; i++) {
                    if (await leftAt(t, overworld, spot.water) < 5) world.setAbsoluteTime(world.getAbsoluteTime() + 24000);
                    await t.wait(50);
                    metal = await carriedMetal(t, player);
                }
                await letGo();
                t.log(where, "after", system.currentTick - start, "ticks", metal, inHand(player).typeId);
                t.ok(sum(metal) >= enough, `too little is found: ${metal}`);
                t.ok(metal.every((amount, kind) => amount === 0 || kinds.includes(kind)), `what is found there: ${metal}`);
                t.equal(`${pansOf(player)} ${lost(overworld, spot.feet)} ${pansBy(overworld, spot.feet)}`, "5  0", "pans, and what lies around");
                t.equal(overworld.getBlock(spot.water).typeId, "minecraft:water", "the water");
                const { glints } = await ask(t, { player: player.name, glints: 300 });
                t.ok(glints.length > 30 && glints.every(({ isIron }) => isIron === (wanted === "cherry_grove")), `${glints.length} glints ${where}: ${JSON.stringify(glints.slice(0, 2))}`);
                world.setAbsoluteTime(clock);
                player.disconnect();
            }
        });
    }, { ticks: 12000, alone: true });
}

for (const wanted of ["desert", "mesa"]) {
    test(`panning at the edge of a river that belongs to the ${wanted}`, async (t) => {
        await river(t, wanted, async ({ overworld, waters, middle, dry }) => {
            // What the add-on says about every 16th block of water
            const size = 2 * EDGES / 4, letters = {}, times = [];
            for (const [x, z] of [[0, 0], [1, 2], [2, 1], [3, 3]]) {
                const start = { x: middle.x - EDGES + x, y: SURFACE, z: middle.z - EDGES + z }, { map, ms } = await ask(t, { dimension: overworld.id, ...start, size, step: 4 });
                times.push(ms);
                [...map].forEach((letter, i) => { letters[`${start.x + (i % size) * 4} ${start.z + Math.floor(i / size) * 4}`] = letter; });
            }
            // TRIAL
            for (let z = middle.z - 88; z <= middle.z + 88; z += 4) {
                let row = "";
                for (let x = middle.x - 88; x <= middle.x + 88; x += 4) {
                    const biome = overworld.getBiome({ x, y: SURFACE, z }), letter = biome.id.replace("minecraft:", "")[0];
                    row += overworld.getBlock({ x, y: SURFACE, z })?.typeId === "minecraft:water" ? letter.toUpperCase() : letter;
                }
                t.log("TRIALMAP", String(z).padStart(6), row);
            }
            const counts = {}, seen = waters.filter(({ x, z }) => letters[`${x} ${z}`]), wrong = seen.filter(({ x, z }) => letters[`${x} ${z}`] !== wanted[0]);
            for (const { x, z, away } of seen) {
                const count = (counts[[16, 24, 32, 48, 999].find((most) => away <= most)] ??= [0, 0]);
                count[letters[`${x} ${z}`] === wanted[0] ? 0 : 1]++;
            }
            t.log(waters.length, "blocks of the river's water in this land, up to so far from its own biome with and without gold", counts, "without", wrong.slice(0, 12), "ms for 400 places", times);
            t.ok(waters.length > 50 && wrong.length <= 0.05 * seen.length, `no gold in ${wrong.length} of ${seen.length} places`);
            const player = await atRiver(t, overworld, dry, `edge_${wanted}`), before = await leftAt(t, overworld, dry.water), letGo = press(t, player);
            await t.wait(110);
            await letGo();
            const { glints } = await ask(t, { player: player.name, glints: 300 }), isOfDesert = ({ at }) => overworld.getBiome(at).hasTags([wanted]);
            t.log("panned at", dry.water, "glints", glints.length, "of them at the edge", glints.filter(isOfDesert).length);
            t.equal(`${before - await leftAt(t, overworld, dry.water)} ${pansOf(player)} ${pansBy(overworld, dry.feet)}`, "2 5 0", "scoops, and the pans");
            t.ok(glints.some(isOfDesert), "no glints at the edge");
        }, true);
    }, { ticks: 8000, alone: true });
}

test("nothing in other rivers", async (t) => {
    await river(t, "none", async ({ overworld, middle, biomes, dry }) => {
        await compareMap(t, overworld, middle, "none", biomes);
        const player = await atRiver(t, overworld, dry, "river_none"), letGo = press(t, player);
        await t.wait(110);
        await letGo();
        const { said, glints } = await ask(t, { player: player.name, glints: 300 });
        t.equal(`${said?.what} ${glints?.length} ${await leftAt(t, overworld, dry.water)} ${pansOf(player)} ${pansBy(overworld, dry.feet)}`, "none 0 40 5 0", "holding the button");
        const start = Date.now();
        for (let i = 0; i < 12800; i++) overworld.getBiome({ x: dry.water.x + (i % 32), y: SURFACE + (i % 2) * 64, z: dry.water.z });
        t.log("looking for 12800 biomes takes", Date.now() - start, "ms");
    });
}, { ticks: 5000, alone: true });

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
