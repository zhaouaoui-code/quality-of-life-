// Only for now: golden apples that the structures of the game have in chests without a loot table.
// world: normal
import { BlockVolume, world } from "@minecraft/server";
import { boxOf, stacksIn } from "./appletools.js";
import { test } from "./harness.js";

const CHESTS = ["minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel"];
const over = () => world.getDimension("overworld");
/** Every chest in there that isn't empty. */
function filled(from, size) {
    const found = [];
    for (let x = 0; x < size.x; x += 32) for (let z = 0; z < size.z; z += 32) {
        const a = { x: from.x + x, y: from.y, z: from.z + z }, b = { x: Math.min(a.x + 31, from.x + size.x - 1), y: from.y + size.y - 1, z: Math.min(a.z + 31, from.z + size.z - 1) };
        for (const at of over().getBlocks(new BlockVolume(a, b), { includeTypes: CHESTS }, true).getBlockLocationIterator()) {
            const box = boxOf(over().getBlock(at));
            const stacks = box ? Array.from({ length: box.size }, (_, slot) => [slot, box.getItem(slot)]).filter(([, stack]) => stack).map(([slot, stack]) => `${slot} ${stack.typeId.split(":")[1]} ${stack.amount}`) : [];
            found.push({ at, stacks });
        }
    }
    return found;
}
const show = (v) => `${v.x} ${v.y} ${v.z}`;
function around(t, at) {
    const near = [];
    for (let dx = -12; dx <= 12; dx++) for (let dy = -12; dy <= 12; dy++) for (let dz = -12; dz <= 12; dz++) {
        const block = over().getBlock({ x: at.x + dx, y: at.y + dy, z: at.z + dz });
        if (block?.typeId === "minecraft:reinforced_deepslate") near.push(`${dx} ${dy} ${dz}`);
    }
    const beside = [[0, -1, 0], [0, 1, 0], [1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1]].map(([x, y, z]) => over().getBlock({ x: at.x + x, y: at.y + y, z: at.z + z })?.typeId.split(":")[1]);
    t.log("around", show(at), "beside", beside, "facing", over().getBlock(at).permutation.getAllStates(), "biome", over().getBiome(at).id, "reinforced", near);
}

test("structures in the packs", async (t) => {
    const ids = world.structureManager.getPackStructureIds(), groups = {};
    for (const id of ids) groups[id.split("/")[0]] = (groups[id.split("/")[0]] ?? 0) + 1;
    t.log(ids.length, "structures", groups);
    for (const id of ids.filter((one) => /city|apple/.test(one)).slice(0, 60)) t.log(id);
}, { ticks: 4000 });

test("the city that grew there", async (t) => {
    console.info("[CONSOLE] locate structure ancient_city");
    over().runCommand("tickingarea remove_all");
    await t.wait(20);
    const CITY = { x: 40, z: 552 };
    for (const [i, dx] of [-96, 0, 96].entries()) for (const [j, dz] of [-96, 0, 96].entries()) over().runCommand(`tickingarea add circle ${CITY.x + dx} 0 ${CITY.z + dz} 4 c${i}${j} true`);
    const steps = Array.from({ length: 15 }, (_, i) => i * 16 - 112), missing = () => steps.reduce((n, dx) => n + steps.filter((dz) => !over().isChunkLoaded({ x: CITY.x + dx, y: 0, z: CITY.z + dz })).length, 0);
    for (let i = 0; i < 300 && missing(); i++) await t.wait(20);
    t.log("not loaded", missing());
    await t.wait(100);
    const all = filled({ x: CITY.x - 112, y: -60, z: CITY.z - 112 }, { x: 224, y: 60, z: 224 });
    t.log(all.length, "chests", all.filter(({ stacks }) => stacks.length).length, "filled");
    for (const { at, stacks } of all) if (stacks.length) t.log(show(at), stacks), around(t, at);
}, { ticks: 9000, alone: true });

test("cities that a command makes", async (t) => {
    over().runCommand("tickingarea remove_all");
    await t.wait(20);
    for (let round = 0; round < 8; round++) {
        const CITY = { x: 3000 + 400 * round, z: 3000 };
        for (const [i, dx] of [-96, 0, 96].entries()) for (const [j, dz] of [-96, 0, 96].entries()) over().runCommand(`tickingarea add circle ${CITY.x + dx} 0 ${CITY.z + dz} 4 c${i}${j} true`);
        const steps = Array.from({ length: 15 }, (_, i) => i * 16 - 112), missing = () => steps.reduce((n, dx) => n + steps.filter((dz) => !over().isChunkLoaded({ x: CITY.x + dx, y: 0, z: CITY.z + dz })).length, 0);
        for (let i = 0; i < 300 && missing(); i++) await t.wait(20);
        try {
            const box = world.structureManager.placeJigsawStructure("minecraft:ancient_city", over(), { x: CITY.x, y: -27, z: CITY.z });
            t.log("made", round, box.min, box.max);
            await t.wait(20);
            const all = filled({ x: CITY.x - 128, y: -60, z: CITY.z - 128 }, { x: 256, y: 60, z: 256 });
            t.log(round, all.length, "chests", all.filter(({ stacks }) => stacks.length).length, "filled");
            for (const { at, stacks } of all) if (stacks.length) t.log(show(at), stacks), around(t, at);
        } catch (error) {
            t.log("round", round, String(error), missing());
        }
        over().runCommand("tickingarea remove_all");
        await t.wait(20);
    }
}, { ticks: 20000, alone: true });
