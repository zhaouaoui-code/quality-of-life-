// world: normal
// Where gold and iron can be panned for. Needs a world with land.
import { BlockPermutation, BlockVolume, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { METAL, METAL_PAN, PAN, ask, carriedMetal, click, inHand, isPan, metalAt, press, touch } from "./coffeetools.js";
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
            await look({ overworld, at, block: (x, y, z) => overworld.getBlock(at(x, y, z)), set: (x, y, z, type) => overworld.getBlock(at(x, y, z)).setType(type) });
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

/** All pans that somebody has, with metal or without. */
function pansOf(player) {
    const container = player.getComponent("minecraft:inventory").container;
    return Array.from({ length: container.size }, (_, slot) => container.getItem(slot)).filter(isPan).reduce((sum, { amount }) => sum + amount, 0);
}
/** Everything that lies around and could come out of a pan. */
const lost = (overworld, at) => overworld.getEntities({ type: "minecraft:item", location: at, maxDistance: 24 }).map((item) => item.getComponent("minecraft:item").itemStack).filter((stack) => METAL.includes(stack.typeId) || isPan(stack)).map((stack) => `${stack.typeId} ${stack.amount}`).join();
const sum = (numbers) => numbers.reduce((all, n) => all + n, 0);

for (const biome of ["desert", "mesa"]) {
    test(`panning for gold in a ${biome}`, async (t) => {
        await platform(t, biome, async ({ overworld, at, block, set }) => {
            const player = somebody(t, overworld, at(0, 0, 0), `digger_${biome}`);
            await t.wait(20);
            player.setItem(new ItemStack(PAN, 5), 0, true);
            for (const ground of ["sand", "red_sand", "gravel"]) {
                set(0, 0, 2, `minecraft:${ground}`);
                player.lookAtBlock(at(0, 0, 2));
                await t.wait(3);
                const letGo = press(t, player);
                const start = await t.until(() => block(0, 0, 2).typeId === "minecraft:air", 80, `${ground} is sifted away`);
                t.near(start, 43, 8, `ticks for ${ground}`);
                await letGo();
                t.equal(pansOf(player), 5, "pans left");
            }
            t.ok(block(0, 1, 2).typeId === "minecraft:air", "no pan was put down");
            // letting go starts over
            set(0, 0, 2, "minecraft:sand");
            for (let i = 0; i < 2; i++) {
                const letGo = press(t, player);
                await t.wait(28);
                await letGo();
            }
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after letting go in between");
            // looking away too
            set(2, 0, 2, "minecraft:stone");
            let letGo = press(t, player);
            await t.wait(28);
            player.lookAtBlock(at(2, 0, 2));
            await t.wait(6);
            player.lookAtBlock(at(0, 0, 2));
            await t.wait(25);
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after looking away in between");
            await t.until(() => block(0, 0, 2).typeId === "minecraft:air", 40, "it goes on");
            // a column: the next one falls down and is sifted too. And behind it is stone, on which nobody wants to put the pan down.
            set(0, 0, 3, "minecraft:stone");
            for (let round = 0; round < 6; round++) {
                for (const y of [0, 1, 2]) set(0, y, 2, "minecraft:sand");
                player.lookAtBlock(at(0, 0, 2));
                // For a moment the last ones are on their way down
                let gone = 0;
                await t.until(() => (gone = [0, 1, 2].every((y) => block(0, y, 2).typeId === "minecraft:air") ? gone + 1 : 0) > 12, 210, "holding goes on with the next ones");
            }
            await t.wait(30);
            await letGo();
            t.equal(`${pansOf(player)} ${block(0, 1, 3).typeId} ${block(0, 0, 2).typeId}`, "5 minecraft:air minecraft:air", "no pan was put down meanwhile");
            t.log("found", await carriedMetal(t, player), inHand(player).typeId);
            // another pan in the hand starts over, and has its own metal
            set(0, 0, 2, "minecraft:sand");
            player.setItem(new ItemStack(PAN), 1);
            letGo = press(t, player);
            await t.wait(28);
            player.selectedSlotIndex = 1;
            await t.wait(28);
            t.equal(block(0, 0, 2).typeId, "minecraft:sand", "after changing the pan");
            await letGo();
            player.selectedSlotIndex = 0;
            // sneaking puts the pan down, and a normal click does on other blocks
            player.getComponent("minecraft:inventory").container.clearAll();
            player.setItem(new ItemStack(PAN, 5), 0, true);
            player.isSneaking = true;
            await t.wait(2);
            await click(t, player, at(0, 0, 2));
            player.isSneaking = false;
            t.equal(`${block(0, 0, 2).typeId} ${block(0, 1, 2).typeId} ${pansOf(player)}`, `minecraft:sand ${PAN} 4`, "sneaking");
            await click(t, player, at(2, 0, 2));
            t.equal(`${block(2, 1, 2).typeId} ${pansOf(player)}`, `${PAN} 3`, "on stone");
            // creative works, adventure doesn't
            for (const mode of [GameMode.Creative, GameMode.Adventure]) {
                player.setGameMode(mode);
                set(0, 1, 2, "minecraft:air");
                set(0, 0, 2, "minecraft:sand");
                player.lookAtBlock(at(0, 0, 2));
                await t.wait(5);
                const release = press(t, player);
                await t.wait(55);
                await release();
                t.equal(block(0, 0, 2).typeId, mode === GameMode.Creative ? "minecraft:air" : "minecraft:sand", `in ${mode} mode`);
            }
            t.equal(lost(overworld, at(0, 0, 0)), "", "what lies around");
        });
    }, { ticks: 4000, alone: true });
}

test("how much gold there is", async (t) => {
    const odds = 4;
    await platform(t, "mesa", async ({ overworld, at, block, set }) => {
        const players = [];
        for (let i = 0; i < 20; i++) players.push({ x: (i % 5) * 4 - 8, z: Math.floor(i / 5) * 5 - 9, blocks: 0 });
        for (const [i, one] of players.entries()) one.player = somebody(t, overworld, at(one.x, 0, one.z), `mesa_${i}`);
        await t.wait(20);
        for (const { player, x, z } of players) {
            set(x, 0, z + 2, "minecraft:sand");
            player.setItem(new ItemStack(PAN, 2), 0, true);
            player.lookAtBlock(at(x, 0, z + 2));
        }
        await t.wait(4);
        const releases = players.map(({ player }) => press(t, player));
        for (let tick = 0; tick < 1700; tick++) {
            await t.wait(1);
            for (const one of players) {
                if (block(one.x, 0, one.z + 2).typeId !== "minecraft:air") continue;
                one.blocks++;
                set(one.x, 0, one.z + 2, "minecraft:sand");
            }
        }
        await Promise.all(releases.map((release) => release()));
        for (const one of players) one.metal = await carriedMetal(t, one.player);
        const blocks = sum(players.map((one) => one.blocks)), nuggets = sum(players.map(({ metal }) => metal[2])), ingots = sum(players.map(({ metal }) => metal[0]));
        t.log(blocks, "blocks", nuggets, "nuggets", ingots, "ingots, blocks by each", players.map((one) => one.blocks).join(" "), "nuggets by each", players.map(({ metal }) => metal[2]).join(" "));
        t.ok(players.every((one) => one.blocks >= 36), "somebody had less to sift");
        // 1.5 in one of four blocks: the spread of that is about 0.7
        t.near(nuggets / blocks, 1.5 / odds, (4 * 0.7) / Math.sqrt(blocks), "nuggets in a block");
        t.ok(players.every(({ metal, player }) => metal[1] + metal[3] + metal[4] === 0 && pansOf(player) === 2), "only gold, and no pan is lost");
        t.equal(lost(overworld, at(0, 0, 0)), "", "what lies around");
    });
}, { ticks: 4000, alone: true });

test("no iron on land in cherry groves", async (t) => {
    await platform(t, "cherry_grove", async ({ overworld, at, block, set }) => {
        const player = somebody(t, overworld, at(0, 0, 0), "digger_cherry");
        await t.wait(20);
        player.setItem(new ItemStack(PAN, 3), 0, true);
        for (const ground of ["sand", "gravel"]) {
            set(0, 0, 2, `minecraft:${ground}`);
            set(0, 1, 2, "minecraft:air");
            await click(t, player, at(0, 0, 2));
            t.equal(`${block(0, 0, 2).typeId} ${block(0, 1, 2).typeId}`, `minecraft:${ground} ${PAN}`, `on ${ground}`);
        }
        t.equal(pansOf(player), 1, "pans left");
    });
}, { ticks: 2000, alone: true });

// ---- rivers

/** The highest water in rivers. */
const SURFACE = 62;
const PANNABLE = ["minecraft:sand", "minecraft:red_sand", "minecraft:gravel"];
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
                cells.push({ x, z, isRiver: found[0].hasTags(["river"]), kinds: KINDS.filter((kind) => found.some((biome) => biome.hasTags([kind]))) });
            } catch { /* nothing is loaded there */ }
        }
        await system.waitTicks(1);
    }
    for (const kind of KINDS) places[kind] = cells.filter(({ kinds }) => kinds.includes(kind));
    return { rivers: cells.filter(({ isRiver }) => isRiver), away: (kind, { x, z }) => places[kind].reduce((best, one) => Math.min(best, Math.hypot(one.x - x, one.z - z)), Infinity) };
}

/** Looks at the bed of a river at places that are clearly near one of KINDS and not near another, or far from all. */
async function bedOf(t, overworld, middle, wanted, { rivers, away }) {
    const beds = [];
    for (const one of rivers.filter(({ x, z }) => Math.hypot(x - middle.x, z - middle.z) < 40)) {
        if (!KINDS.every((kind) => (kind === wanted ? away(kind, one) < REACH[kind] - 12 : away(kind, one) > REACH[kind] + 12))) continue;
        for (const dx of [0, 1, 2, 3]) for (const dz of [0, 1, 2, 3]) {
            const at = { x: one.x + dx, y: SURFACE, z: one.z + dz };
            if (overworld.getBlock(at)?.typeId !== "minecraft:water") continue;
            const block = overworld.getBlockBelow(at, { includeLiquidBlocks: false, includePassableBlocks: false });
            if (block && overworld.getBiome(block.location).hasTags(["river"])) beds.push({ ...block.location, type: block.typeId });
        }
        await system.waitTicks(1);
    }
    const counts = {};
    for (const { type } of beds) counts[type.slice(10)] = (counts[type.slice(10)] ?? 0) + 1;
    t.log(wanted, "river at", middle, beds.length, "blocks of its bed, to pan:", (beds.filter(({ type }) => PANNABLE.includes(type)).length / beds.length).toFixed(2), counts);
    return beds;
}

/** Goes to a river by one of KINDS, or to one that is far from all, and looks for places where somebody can stand on the bed beside a block at the same height. */
async function river(t, wanted, look) {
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
                const biomes = await survey(overworld, middle, around), beds = await bedOf(t, overworld, middle, wanted, biomes);
                const spots = [];
                for (const bed of beds) {
                    const block = beds.find((one) => one.x === bed.x && one.y === bed.y && one.z === bed.z + 1);
                    if (block && SURFACE - bed.y >= 2) spots.push({ feet: { ...bed, y: bed.y + 1 }, block });
                }
                const shallow = beds.filter(({ y }) => y < SURFACE && y > SURFACE - 4), dry = shoreBy(overworld, shallow.filter(({ type }) => PANNABLE.includes(type))) ?? shoreBy(overworld, shallow);
                if (!spots.length || !dry) return false;
                await look({ overworld, middle, biomes, spots, dry });
                return true;
            }, around);
            if (isDone) return;
        }
    }
    throw new Error(`no river by a ${wanted} where somebody can stand in the water and on the shore`);
}

/** A place on land from where somebody can see one of these blocks through the water. */
function shoreBy(overworld, blocks) {
    for (const block of blocks) for (let dx = -3; dx <= 3; dx++) for (let dz = -3; dz <= 3; dz++) {
        const ground = overworld.getBlockBelow({ x: block.x + dx, y: SURFACE + 6, z: block.z + dz }, { includeLiquidBlocks: true, includePassableBlocks: false });
        if (!ground || ground.isLiquid || ground.y < SURFACE || ground.y > SURFACE + 1 || !ground.above(1).isAir || !ground.above(2).isAir) continue;
        // A simulated player doesn't stand exactly in the middle
        const views = [[0.5, 0.5], [0.25, 0.25], [0.25, 0.75], [0.75, 0.25], [0.75, 0.75]].map(([x, z]) => {
            const eye = { x: ground.x + x, y: ground.y + 2.62, z: ground.z + z }, way = { x: block.x + 0.5 - eye.x, y: block.y + 0.5 - eye.y, z: block.z + 0.5 - eye.z }, length = Math.hypot(way.x, way.y, way.z);
            const hit = overworld.getBlockFromRay(eye, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: 12, includeLiquidBlocks: false, includePassableBlocks: true });
            return { length, isClear: hit && hit.block.x === block.x && hit.block.y === block.y && hit.block.z === block.z };
        });
        if (views.every(({ length, isClear }) => length < 5.5 && isClear)) return { feet: { x: ground.x, y: ground.y + 1, z: ground.z }, block, length: views[0].length };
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

for (const [wanted, kinds] of Object.entries({ desert: [2, 0], mesa: [2, 0], cherry_grove: [3, 1, 4] })) {
    test(`panning in a river at a ${wanted}`, async (t) => {
        await river(t, wanted, async ({ overworld, middle, biomes, spots, dry }) => {
            await compareMap(t, overworld, middle, wanted, biomes);
            const wet = spots.find(({ block }) => PANNABLE.includes(block.type)) ?? spots[0], look = (at) => overworld.getBlock(at);
            t.log("in the water", wet, "on the shore", dry);
            for (const [where, spot] of Object.entries({ "in the water": wet, "on the shore": dry })) {
                const { feet } = spot, player = somebody(t, overworld, feet, `river_${wanted}_${where.length}`);
                player.addEffect("water_breathing", 20000, { showParticles: false });
                await t.wait(30);
                player.setItem(new ItemStack(PAN, 5), 0, true);
                // Plants are in the way, like for everything else that somebody does
                overworld.fillBlocks(new BlockVolume({ x: feet.x - 3, y: spot.block.y + 1, z: feet.z - 3 }, { x: feet.x + 3, y: SURFACE, z: feet.z + 3 }), "minecraft:water", { blockFilter: { includeTypes: ["minecraft:seagrass", "minecraft:kelp"] } });
                player.teleport({ x: feet.x + 0.5, y: feet.y, z: feet.z + 0.5 });
                await t.wait(5);
                player.lookAtBlock(spot.block);
                await t.wait(3);
                // At the edge of a block it can be the one beside it
                const block = player.getBlockFromViewDirection({ maxDistance: 12 }).block.location, above = { ...block, y: block.y + 1 };
                if (!PANNABLE.includes(look(block).typeId)) look(block).setType("minecraft:sand");
                const ground = look(block).typeId;
                t.log(where, "feet", player.location, "in water", player.isInWater, "should see", spot.block, "sees", ground, block, "above it", look(above).typeId);
                t.equal(look(above).typeId, "minecraft:water", "above it");
                let letGo = press(t, player);
                const took = await t.until(() => look(block).typeId !== ground, 90, `it is sifted away ${where}`);
                t.near(took, 43, 8, `ticks ${where}`);
                await t.until(() => look(block).typeId === "minecraft:water" || look(block).typeId === "minecraft:flowing_water", 20, "the water flows back");
                // until there are some things in the pan
                let blocks = 0, metal;
                do {
                    look(block).setType("minecraft:gravel");
                    await t.until(() => look(block).typeId !== "minecraft:gravel", 90, `the next one is sifted ${where}`);
                    blocks++;
                    await t.wait(1);
                    metal = await carriedMetal(t, player);
                } while (metal.filter((amount) => amount > 0).length < 1 || sum(metal) < 3);
                await letGo();
                t.log(where, "after", blocks, "blocks", metal, inHand(player).typeId);
                t.ok(metal.every((amount, kind) => amount === 0 || kinds.includes(kind)), `what is found there: ${metal}`);
                t.equal(`${pansOf(player)} ${lost(overworld, feet)}`, "5 ", "pans, and what lies around");
                // sneaking puts the pan down, and everything comes out of it
                look(block).setType("minecraft:sand");
                await t.wait(20);
                player.isSneaking = true;
                await t.wait(2);
                await click(t, player, block);
                player.isSneaking = false;
                t.equal(`${look(block).typeId} ${look(above).typeId} ${pansOf(player)} ${await metalAt(t, look(above))}`, `minecraft:sand ${METAL_PAN} 4 ${metal}`, `sneaking ${where}`);
                await touch(t, player, above);
                t.equal(`${look(above).typeId} ${METAL.map((type) => t.carried(player, type))}`, `${PAN} ${metal}`, `what comes out ${where}`);
                look(above).setType("minecraft:water");
                if (where === "in the water") {
                    player.setItem(new ItemStack(PAN), 0, true);
                    player.teleport({ x: feet.x + 0.5, y: feet.y + 1.5, z: feet.z + 0.5 });
                    player.swim();
                    await t.wait(5);
                    player.lookAtBlock(block);
                    await t.wait(3);
                    letGo = press(t, player);
                    await t.until(() => look(block).typeId !== "minecraft:sand", 90, "a swimmer sifts it away");
                    t.log("swims", player.isSwimming, player.location);
                    await letGo();
                    player.stopSwimming();
                }
                player.disconnect();
            }
        });
    }, { ticks: 9000, alone: true });
}

test("nothing in other rivers", async (t) => {
    await river(t, "none", async ({ overworld, middle, biomes, spots }) => {
        await compareMap(t, overworld, middle, "none", biomes);
        const [{ feet, block }] = spots, player = somebody(t, overworld, feet, "river_none");
        const look = (at) => overworld.getBlock(at), above = { ...block, y: block.y + 1 };
        player.addEffect("water_breathing", 20000, { showParticles: false });
        await t.wait(20);
        player.setItem(new ItemStack(PAN, 5), 0, true);
        for (const ground of ["sand", "red_sand", "gravel"]) {
            look(block).setType(`minecraft:${ground}`);
            look(above).setType("minecraft:water");
            player.lookAtBlock(block);
            await t.wait(5);
            player.useItemInSlot(0);
            await t.wait(60);
            player.stopUsingItem();
            t.equal(look(block).typeId, `minecraft:${ground}`, `holding the button on ${ground}`);
            await click(t, player, block);
            t.equal(`${look(block).typeId} ${look(above).typeId}`, `minecraft:${ground} ${PAN}`, `a click on ${ground}`);
        }
        t.equal(pansOf(player), 2, "pans left");
        const start = Date.now();
        for (let i = 0; i < 12800; i++) overworld.getBiome({ x: block.x + (i % 32), y: block.y + (i % 2) * 64, z: block.z });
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
