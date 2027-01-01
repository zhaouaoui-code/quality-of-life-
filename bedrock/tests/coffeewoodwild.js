// world: normal
// Whether coffee trees grow in savannas and jungles, and whether all of them are whole. Needs a world with land.
import { BlockPermutation, BlockVolume, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const LOG = `${Q}coffee_log`, LEAVES = `${Q}coffee_leaves`, PLANKS = `${Q}coffee_planks`;
const WITH = ["savanna", "savanna_plateau", "savanna_mutated", "savanna_plateau_mutated", "jungle", "jungle_edge", "bamboo_jungle", "jungle_hills", "jungle_mutated"];
const WITHOUT = ["plains", "forest", "desert", "taiga"];
const GROUND = ["grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mycelium", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block"];
const SIDES = [[1, 0], [-1, 0], [0, 1], [0, -1]];
/** How many chunks are looked at each way from the middle. */
const AROUND = 5;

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

/** What a tree looks like, and everything that is wrong with it. */
function judge(overworld, { x, y, z }) {
    const type = (dx, dy, dz) => overworld.getBlock({ x: x + dx, y: y + dy, z: z + dz })?.typeId;
    let high = 1;
    while (type(0, high, 0) === LOG) high++;
    const leaves = [], wrong = [];
    for (let dy = 0; dy <= 5; dy++) for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) if (type(dx, dy, dz) === LEAVES) leaves.push([dx, dy, dz].join());
    const has = (...at) => leaves.includes(at.join());
    const ground = type(0, -1, 0).slice(10);
    if (!GROUND.includes(ground)) wrong.push(`stands on ${ground}`);
    if (high !== 2 && high !== 3) wrong.push(`${high} logs`);
    if (!has(0, high, 0)) wrong.push(`${type(0, high, 0)} on top`);
    for (let dy = 1; dy < high; dy++) for (const [dx, dz] of SIDES) if (!has(dx, dy, dz)) wrong.push(`${type(dx, dy, dz)} instead of leaves`);
    // Another tree close by can have some of them
    if (leaves.length < 6 || leaves.length > 18) wrong.push(`${leaves.length} leaves`);
    if (SIDES.every(([dx, dz]) => !/air|grass|fern|vine|flower|leaf_litter|melon|cocoa|bush|snow/.test(type(dx, 0, dz)))) wrong.push(`hidden between ${SIDES.map(([dx, dz]) => type(dx, 0, dz))}`);
    if (SIDES.some(([dx, dz]) => /water|lava/.test(type(dx, 0, dz)))) wrong.push("in water");
    const states = overworld.getBlock({ x, y: y + high, z }).permutation.getState(`${Q}natural`);
    if (states !== true) wrong.push("leaves that don't count as grown");
    return { high, leaves: leaves.sort().join(" "), count: leaves.length, ground, wrong };
}

test("trees grow in savannas and jungles, and all of them are whole", async (t) => {
    const all = { savanna: { chunks: 0, trees: 0, some: 0 }, jungle: { chunks: 0, trees: 0, some: 0 } }, shapes = new Set(), bad = [], sizes = {};
    let felled;
    for (const biome of [...WITH, ...WITHOUT]) {
        const place = await findBiome(biome);
        if (!place) {
            t.log("there is no", biome);
            continue;
        }
        const middle = { x: Math.floor(place.x / 16) * 16 + 8, z: Math.floor(place.z / 16) * 16 + 8 };
        await visit(middle, async (overworld) => {
            const perChunk = [], grounds = {}, trees = [];
            let lost = 0;
            for (let cx = -AROUND; cx <= AROUND; cx++) {
                for (let cz = -AROUND; cz <= AROUND; cz++) {
                    const x = middle.x + cx * 16 - 8, z = middle.z + cz * 16 - 8;
                    // only land where they should be, or should not
                    if (!overworld.getBiome({ x: x + 8, y: 80, z: z + 8 }).id.endsWith(`:${biome}`)) continue;
                    const volume = new BlockVolume({ x, y: 50, z }, { x: x + 15, y: 200, z: z + 15 });
                    const logs = [...overworld.getBlocks(volume, { includeTypes: [LOG] }, true).getBlockLocationIterator()].map(({ x, y, z }) => ({ x, y, z }));
                    const lowest = logs.filter((at) => overworld.getBlock({ x: at.x, y: at.y - 1, z: at.z }).typeId !== LOG)
                        // the wood of a house is no tree
                        .filter((at) => !overworld.containsBlock(new BlockVolume({ x: at.x - 8, y: at.y - 5, z: at.z - 8 }, { x: at.x + 8, y: at.y + 5, z: at.z + 8 }), { includeTypes: [PLANKS] }, true));
                    perChunk.push(lowest.length);
                    for (const at of lowest) {
                        const tree = judge(overworld, at);
                        grounds[tree.ground] = (grounds[tree.ground] ?? 0) + 1;
                        sizes[`${tree.high} logs, ${tree.count} leaves`] = (sizes[`${tree.high} logs, ${tree.count} leaves`] ?? 0) + 1;
                        shapes.add(tree.leaves);
                        trees.push(at);
                        if (tree.wrong.length) bad.push(`${biome} ${at.x} ${at.y} ${at.z}: ${tree.wrong.join(", ")}`);
                    }
                    // leaves without any log beside them
                    for (const at of overworld.getBlocks(volume, { includeTypes: [LEAVES] }, true).getBlockLocationIterator()) {
                        let held = false;
                        for (let dx = -1; dx <= 1; dx++) for (let dy = -2; dy <= 1; dy++) for (let dz = -1; dz <= 1; dz++) held ||= overworld.getBlock({ x: at.x + dx, y: at.y + dy, z: at.z + dz })?.typeId === LOG;
                        if (!held) lost++;
                    }
                }
                await t.wait(1);
            }
            const chunks = perChunk.length, some = perChunk.filter((n) => n > 0).length;
            const pairs = trees.filter((a) => trees.some((b) => b !== a && Math.hypot(a.x - b.x, a.z - b.z) < 9)).length;
            t.log(biome, middle, `${trees.length} trees in ${chunks} chunks, ${some} chunks have some, ${(trees.length / chunks).toFixed(2)} in each, ${pairs} stand near another one`, perChunk.join(" "), grounds, trees.slice(0, 3));
            if (lost) bad.push(`${biome}: ${lost} leaves without a log`);
            if (WITHOUT.includes(biome)) t.ok(trees.length < chunks / 8, `${trees.length} trees in ${biome}`);
            else {
                const kind = all[biome.startsWith("savanna") ? "savanna" : "jungle"];
                kind.chunks += chunks;
                kind.trees += trees.length;
                kind.some += some;
            }
            if (!felled && trees.length && biome === "jungle") {
                // A tree of the wild is felled like any other
                felled = trees[0];
                for (let y = 0; y < 4; y++) if (overworld.getBlock({ ...felled, y: felled.y + y }).typeId === LOG) overworld.getBlock({ ...felled, y: felled.y + y }).setType("minecraft:air");
                const left = () => [...overworld.getBlocks(new BlockVolume({ x: felled.x - 1, y: felled.y, z: felled.z - 1 }, { x: felled.x + 1, y: felled.y + 4, z: felled.z + 1 }), { includeTypes: [LEAVES] }, true).getBlockLocationIterator()].length;
                const before = left();
                await t.until(() => left() === 0, 1000, "all leaves of a felled tree fall");
                t.log("the tree at", felled, "lost its", before, "leaves");
            }
        });
    }
    t.log(all, shapes.size, "different trees", sizes);
    t.log(bad.length, "are not as they should be:", bad.slice(0, 20));
    t.equal(bad.length, 0, "trees that are not as they should be");
    for (const [kind, { chunks, trees }] of Object.entries(all)) t.ok(chunks >= 30 && trees / chunks > 0.3 && trees / chunks < 1, `${trees} trees in ${chunks} chunks of ${kind}`);
    t.ok(shapes.size > 20, `only ${shapes.size} different trees`);
}, { ticks: 30000, alone: true });

test("snow lies on coffee wood as on other wood", async (t) => {
    const Q_ = `${Q}coffee_`, P = "minecraft:poplar_", top = { "minecraft:vertical_half": "top" };
    const kinds = {
        planks: [{}, {}], log: [{}, {}], "bottom slab": [{}, {}], "top slab": [top, top], "double slab": [{}, { [`${Q}double`]: true }], "bottom stairs": [{}, {}], "top stairs": [{ upside_down_bit: true }, top],
        fence: [{}, {}], fence_gate: [{}, {}], sapling: [{}, {}], trapdoor: [{}, {}], "top trapdoor": [{ upside_down_bit: true }, top], "open trapdoor": [{ open_bit: true }, { [`${Q}open`]: true }],
        pressure_plate: [{}, {}], button: [{ facing_direction: 1 }, { "minecraft:block_face": "up" }], leaves: [{}, {}],
    };
    const place = await findBiome("ice_plains"), names = Object.keys(kinds), y = 120, overworld = world.getDimension("overworld");
    t.ok(place, "there are no ice plains");
    const middle = { x: Math.floor(place.x / 16) * 16, z: Math.floor(place.z / 16) * 16 }, chunks = [-16, 0, 16].flatMap((x) => [-16, 0, 16].map((z) => ({ x: middle.x + x, z: middle.z + z })));
    await world.tickingAreaManager.createTickingArea("snow", { dimension: overworld, from: { x: middle.x - 16, y, z: middle.z - 16 }, to: { x: middle.x + 31, y, z: middle.z + 31 } });
    t.cleanup.push(() => {
        for (const command of ["weather clear", "gamerule doweathercycle false", "gamerule randomtickspeed 1", "time set 6000"]) overworld.runCommand(command);
        world.tickingAreaManager.removeTickingArea("snow");
    });
    await t.wait(20);
    for (const { x, z } of chunks) {
        overworld.fillBlocks(new BlockVolume({ x, y: y - 1, z }, { x: x + 15, y: y - 1, z: z + 15 }), "minecraft:stone");
        const soil = { x, y: y - 1, z: z + names.indexOf("sapling") };
        overworld.fillBlocks(new BlockVolume(soil, { ...soil, x: x + 15 }), "minecraft:dirt");
        names.forEach((kind, i) => {
            const name = kind.split(" ").pop(), theirs = name === "leaves" ? "minecraft:red_poplar_leaves" : kind === "double slab" ? `${P}double_slab` : P + name;
            for (const [k, type] of [theirs, Q_ + name].entries()) for (let n = k; n < 16; n += 2) overworld.setBlockPermutation({ x: x + n, y, z: z + i }, BlockPermutation.resolve(type, kinds[kind][k]));
        });
    }
    // At night saplings don't grow
    overworld.runCommand("time set 18000");
    // Without this game rule it rains, but no snow falls
    overworld.runCommand("gamerule doweathercycle true");
    overworld.runCommand("weather rain 1000000");
    overworld.runCommand("gamerule randomtickspeed 200");
    const count = (i, k, dy) => chunks.reduce((sum, { x, z }) => {
        const at = { x, y: y + dy, z: z + i };
        return sum + [...overworld.getBlocks(new BlockVolume(at, { ...at, x: x + 15 }), { includeTypes: ["minecraft:snow_layer"] }, true).getBlockLocationIterator()].filter((found) => (found.x - x) % 2 === k).length;
    }, 0);
    await t.wait(600);
    const snow = Object.fromEntries(names.map((kind, i) => [kind, [0, 1].map((k) => count(i, k, 1))]));
    t.log("snow on 72 blocks of each kind:", snow);
    t.ok(snow.planks[0] > 30, "it doesn't snow");
    t.equal(names.filter((kind) => snow[kind][0] > 0 !== snow[kind][1] > 0).join(), "", "where snow lies on one of them only");
}, { ticks: 3000, alone: true });
