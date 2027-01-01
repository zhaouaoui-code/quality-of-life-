// An experiment: many resistors get a signal while a large net is built next to them.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const state = (block, name) => block.permutation.getState(Q + name);
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const resistor = (block) => ["axis", "open", "powered"].map((name) => String(state(block, name))[0]).join("");

test("load", async (t) => {
    for (let n = 0; n < 6; n++) {
        for (let x = -14; x <= 15; x++) {
            for (let z = -14; z <= 15; z++) t.set(x, 0, z, WIRE);
            await t.wait(1);
        }
        for (let x = -14; x <= 15; x++) for (let z = -14; z <= 15; z++) t.set(x, 0, z, "minecraft:air");
    }
}, { ticks: 2000 });

for (let run = 0; run < 6; run++) {
    test(`signals ${run}`, async (t) => {
        await t.wait(1 + run * 23);
        const all = [];
        for (let x = -14; x <= 10; x += 6) for (let z = -14; z <= 14; z += 4) all.push([x, z]);
        for (const [x, z] of all) {
            t.set(x + 1, 0, z, WIRE);
            t.set(x + 2, 0, z, RESISTOR, { [`${Q}axis`]: "z" });
            t.set(x + 3, 0, z, WIRE);
        }
        await t.wait(4);
        for (const [what, type, states] of [["on", "minecraft:redstone_block"], ["off", "minecraft:air"], ["lever on", "minecraft:lever", { lever_direction: "up_north_south", open_bit: true }], ["lever gone", "minecraft:air"], ["on again", "minecraft:redstone_block"]]) {
            const histories = all.map(() => []);
            const start = system.currentTick;
            for (const [x, z] of all) t.set(x + 2, 0, z + 1, type, states);
            for (let i = 0; i < 40; i++) {
                all.forEach(([x, z], k) => {
                    const block = t.block(x + 2, 0, z), now = `${resistor(block)}:${block.getRedstonePower()}:${t.block(x + 2, 0, z + 1).getRedstonePower()}`;
                    const h = histories[k];
                    if (h.at(-1)?.[1] !== now) h.push([system.currentTick - start, now]);
                });
                await t.wait(1);
            }
            const kinds = {};
            for (const h of histories) { const key = h.map(([tick, now]) => `${tick} ${now}`).join(", "); kinds[key] = (kinds[key] ?? 0) + 1; }
            for (const [key, n] of Object.entries(kinds)) t.log(what, "|", String(n), "x |", key);
        }
    }, { ticks: 2000 });
}
