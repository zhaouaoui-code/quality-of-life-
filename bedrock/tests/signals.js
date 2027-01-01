// An experiment: things that wait for redstone for a long time while land with redstone on it is unloaded all the time.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const state = (block, name) => block.permutation.getState(Q + name);
let over = false, unloads = 0;

const KINDS = [...["a", "b", "c", "d", "e", "f", "g"].map((letter) => `${Q}test_${letter}`), RESISTOR, `${Q}smoke_tnt`, "minecraft:redstone_lamp", "minecraft:copper_bulb"];
const ROWS = ["source beside it", "source 3 blocks away", "changes itself", "nothing"];
test("standing", async (t) => {
    const all = [];
    KINDS.forEach((type, k) => ROWS.forEach((_, row) => {
        for (let n = 0; n < 4; n++) all.push({ type, row, x: -33 + k * 6, z: -34 + row * 20 + n * 4 });
    }));
    for (const { type, x, z } of all) t.set(x, 0, z, type);
    const isDead = ({ type, x, z }) => { const block = t.block(x, 0, z); return block.typeId !== "minecraft:air" && !/lit_/.test(block.typeId) && block.getRedstonePower() === undefined; };
    for (let round = 0; round < 40; round++) {
        await t.wait(20 + round % 5);
        const on = round % 2 === 0;
        for (const one of all) {
            const { type, row, x, z } = one;
            if (row === 0 && type !== `${Q}smoke_tnt`) t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
            if (row === 1) t.set(x + 3, 0, z, on ? "minecraft:redstone_block" : "minecraft:air");
            if (row === 2 && /test_[a-e]|resistor/.test(type)) { const block = t.block(x, 0, z), name = `${Q}open`; block.setPermutation(block.permutation.withState(name, !block.permutation.getState(name))); }
        }
        if (round % 5 === 4) {
            await t.wait(6);
            t.log("after", String(unloads), "unloads, dead:", KINDS.map((type) => `${type.replace(/^.*:(test_)?/, "")} ${ROWS.map((_, row) => all.filter((one) => one.type === type && one.row === row && isDead(one)).length).join("/")}`).join(" | "));
        }
    }
    const dead = all.filter(isDead);
    for (const { type, x, z } of dead) { const block = t.block(x, 0, z), name = `${Q}open`; if (/test_[a-e]|resistor/.test(type)) block.setPermutation(block.permutation.withState(name, !block.permutation.getState(name))); }
    await t.wait(6);
    t.log("dead", String(dead.length), "after a change", String(dead.filter(isDead).length));
    const still = dead.filter(isDead);
    for (const { x, z } of still) { const block = t.block(x, 0, z), { permutation } = block; block.setType("minecraft:air"); block.setPermutation(permutation); }
    await t.wait(6);
    t.log("after placing it again", String(still.filter(isDead).length));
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
