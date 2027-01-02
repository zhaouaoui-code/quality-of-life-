// The Colory in real land, in a world with this seed.
// world: normal
// seed: 4242
import { BlockVolume, BlockTypes, world } from "@minecraft/server";
import { ask } from "./colorytools.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

test("how long everything takes", async (t) => {
    t.hurry();
    const { places } = await ask(t, "places", { from: { x: 0, z: 0 }, far: 1200 });
    for (const [x, z] of places.slice(0, 40)) await ask(t, "visit", { place: { x, z } });
    const [x, z] = places[3], many = BlockTypes.getAll().map(({ id }) => id).filter((id) => /stone|ore|dirt|deepslate|water|lava|moss|vine|grass|mud|ice/.test(id)).slice(0, 100);
    await visit(t, { x, z }, 48, async (dimension) => {
        for (const y of [-48, -16, 16, 48]) {
            const at = (size) => new BlockVolume({ x, y, z }, { x: x + size - 1, y: y + size - 1, z: z + size - 1 }), took = {};
            const bench = async (name, n, action) => {
                const start = Date.now();
                for (let i = 0; i < n; i++) action();
                took[name] = Math.round((Date.now() - start) * 1000 / n * 10) / 10;
                await t.wait(1);
            };
            const no = { excludeTypes: ["minecraft:air"] }, known = { excludeTypes: many }, water = { includeTypes: ["minecraft:water", "minecraft:flowing_water", "minecraft:ice", "minecraft:seagrass", "minecraft:kelp", "minecraft:waterlily", "minecraft:bubble_column"] };
            await bench("volume", 2000, () => at(16));
            for (const size of [16, 8, 4]) {
                const box = at(size);
                for (const [name, filter] of Object.entries({ no, known, water, all: {} })) {
                    await bench(`get ${size} ${name} ${dimension.getBlocks(box, filter, true).getCapacity()}`, 500, () => dimension.getBlocks(box, filter, true));
                    await bench(`has ${size} ${name}`, 500, () => dimension.containsBlock(box, filter, true));
                }
            }
            const list = dimension.getBlocks(at(8), {}, true), n = list.getCapacity();
            await bench("capacity", 2000, () => list.getCapacity());
            await bench(`for of ${n}`, 40, () => { for (const { x, y, z } of list.getBlockLocationIterator()) x + y + z; });
            await bench(`all ${n}`, 40, () => [...list.getBlockLocationIterator()]);
            await bench(`next ${n}`, 40, () => { for (let it = list.getBlockLocationIterator(), one = it.next(); !one.done; one = it.next()) one.value.x; });
            await bench(`next only ${n}`, 40, () => { const it = list.getBlockLocationIterator(); for (let i = 0; i < n; i++) it.next(); });
            await bench("inside", 2000, () => list.isInside({ x, y, z }));
            await bench("block", 2000, () => dimension.getBlock({ x, y, z }));
            const block = dimension.getBlock({ x, y, z });
            await bench("typeId", 2000, () => block.typeId);
            await bench("isAir", 2000, () => block.isAir);
            await bench("above", 2000, () => block.above());
            await bench("top", 500, () => dimension.getTopmostBlock({ x, z }));
            await bench("biome", 500, () => dimension.getBiome({ x, y, z }));
            try {
                await bench("structure", 100, () => { world.structureManager.delete("t:t"); world.structureManager.createFromWorld("t:t", dimension, { x, y, z }, { x: x + 15, y: y + 15, z: z + 15 }, { includeEntities: false }); });
                const one = world.structureManager.get("t:t");
                await bench("of structure", 2000, () => one.getBlockPermutation({ x: 3, y: 3, z: 3 }));
                const what = one.getBlockPermutation({ x: 3, y: 3, z: 3 });
                await bench("type of it", 2000, () => what.type.id);
            } catch (error) { t.log("structure", `${error}`); }
            t.log("BENCH", y, took);
        }
    });
}, { ticks: 20 * 60 * 10, alone: true });
