// An experiment: things that wait for redstone for a long time while land with redstone on it is unloaded all the time.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const state = (block, name) => block.permutation.getState(Q + name);
let over = false, unloads = 0;

const KINDS = [...["a", "b", "c", "d", "e", "f", "g"].map((letter) => `${Q}test_${letter}`), RESISTOR, `${Q}smoke_tnt`, "minecraft:redstone_lamp", "minecraft:copper_bulb"];
test("standing", async (t) => {
    // In the first row with a stone beside them, in the second alone, in the third with a lamp beside them
    const beside = ["minecraft:stone", undefined, "minecraft:redstone_lamp"];
    const all = [];
    KINDS.forEach((type, k) => beside.forEach((other, row) => {
        for (let n = 0; n < 8; n++) all.push({ type, row, x: -33 + k * 6, z: -34 + row * 24 + n * 3, other });
    }));
    for (const { type, x, z, other } of all) {
        t.set(x, 0, z, type);
        if (other) t.set(x, 0, z + 1, other);
    }
    for (let round = 0; round < 7; round++) {
        await t.wait(round ? 200 : 10);
        const alive = KINDS.map((type) => `${type.replace(/^.*:(test_)?/, "")} ${beside.map((_, row) => all.filter((one) => one.type === type && one.row === row && t.block(one.x, 0, one.z).getRedstonePower() !== undefined).length).join("/")}`);
        t.log("after", String(unloads), "unloads", alive.join(" | "));
    }
    // Does it come back if the block changes?
    const dead = all.filter((one) => /test_[a-e]/.test(one.type) && t.block(one.x, 0, one.z).getRedstonePower() === undefined);
    for (const { x, z } of dead) { const block = t.block(x, 0, z); block.setPermutation(block.permutation.withState(`${Q}open`, true)); }
    await t.wait(5);
    t.log("dead", String(dead.length), "back after a change", String(dead.filter(({ x, z }) => t.block(x, 0, z).getRedstonePower() !== undefined).length));
    over = true;
}, { ticks: 4000 });

for (let lane = 0; lane < 3; lane++) {
    test(`unload ${lane}`, async (t) => {
        for (let n = 0; !over; n++) {
            const x = 60000 + lane * 20000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 far${lane}_${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            try {
                for (let dx = -16; dx <= 16; dx += 4) for (let dz = -16; dz <= 16; dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                    t.dimension.setBlockType(at(dx + 1, dz + 1), "minecraft:redstone_wire");
                }
            } catch (error) { t.log("no land at", String(x), String(error)); }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove far${lane}_${n}`);
            unloads++;
            await t.wait(1 + n % 7);
        }
    }, { ticks: 4000 });
}
