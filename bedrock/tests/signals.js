// An experiment: things that wait for redstone for a long time while land with redstone on it is unloaded all the time.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const state = (block, name) => block.permutation.getState(Q + name);
let over = false, unloads = 0;

const KINDS = [...["a", "b", "c", "d", "e", "f", "g"].map((letter) => `${Q}test_${letter}`), RESISTOR, "minecraft:redstone_lamp", "minecraft:copper_bulb"];
// When the block itself changes after something changed beside it, in ticks
const ROWS = [-1, 0, 1, 2, 3];
test("standing", async (t) => {
    const all = [];
    KINDS.forEach((type, k) => ROWS.forEach((delay, row) => {
        for (let n = 0; n < 4; n++) all.push({ type, row, delay, x: -33 + k * 6, z: -34 + row * 16 + n * 4, deaf: 0, last: false });
    }));
    for (const { type, x, z } of all) t.set(x, 0, z, type);
    await t.wait(5);
    const turn = ({ type, x, z }) => { if (!/test_[a-e]/.test(type)) return; const block = t.block(x, 0, z), name = `${Q}open`; block.setPermutation(block.permutation.withState(name, !block.permutation.getState(name))); };
    const isDeaf = ({ type, x, z }) => { const block = t.block(x, 0, z); return /lamp$/.test(type) ? !/lit_/.test(block.typeId) : block.getRedstonePower() !== 15; };
    const tell = () => KINDS.map((type) => `${type.replace(/^.*:(test_)?/, "")} ${ROWS.map((_, row) => { const mine = all.filter((one) => one.type === type && one.row === row); return `${mine.reduce((sum, one) => sum + one.deaf, 0)}${mine.some((one) => one.last) ? "!" : ""}`; }).join("/")}`).join(" | ");
    for (let round = 0; round < 50; round++) {
        for (const on of [true, false]) {
            for (const { x, z } of all) t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
            for (let tick = 0; tick < 12 + round % 3; tick++) {
                for (const one of all) if (one.delay === tick) turn(one);
                await t.wait(1);
            }
            if (on) for (const one of all) { one.last = isDeaf(one); if (one.last) one.deaf++; }
        }
        if (round % 10 === 9) t.log("after", String(unloads), "unloads, deaf:", tell());
    }
    const source = (one, type) => t.set(one.x, 0, one.z + 1, type);
    const check = async (what, some) => {
        for (const one of some) source(one, "minecraft:redstone_block");
        await t.wait(8);
        const deaf = some.filter(isDeaf);
        for (const one of some) source(one, "minecraft:air");
        await t.wait(8);
        t.log(what, String(deaf.length), "of", String(some.length));
        return deaf;
    };
    let deaf = await check("deaf at the end", all);
    for (const one of deaf) turn(one);
    await t.wait(5);
    deaf = await check("deaf after a change", deaf);
    for (const { x, z } of deaf) { const block = t.block(x, 0, z), { permutation } = block; block.setType("minecraft:air"); block.setPermutation(permutation); }
    await t.wait(5);
    await check("deaf after placing it again", deaf);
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
