// An experiment: resistors and redstone lamps get the same signal, while land somewhere else is loaded and unloaded.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const state = (block, name) => block.permutation.getState(Q + name);
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const resistor = (block) => ["open", "powered"].map((name) => String(state(block, name))[0]).join("");
let over = 0, unloaded = [];

for (let run = 0; run < 2; run++) {
    test(`signals ${run}`, async (t) => {
        await t.wait(1 + run * 7);
        const all = [];
        for (let x = -14; x <= 10; x += 12) for (let z = -14; z <= 14; z += 7) all.push([x, z]);
        for (const [x, z] of all) {
            t.set(x + 1, 0, z, WIRE);
            t.set(x + 2, 0, z, RESISTOR, { [`${Q}axis`]: "x" });
            t.set(x + 3, 0, z, WIRE);
            t.set(x + 2, 0, z + 2, "minecraft:redstone_lamp");
            // Dust from a lever further away, as most people build it
            t.set(x + 6, 0, z, RESISTOR, { [`${Q}axis`]: "x" });
            t.set(x + 6, 0, z + 1, "minecraft:redstone_wire");
            t.set(x + 6, 0, z + 2, "minecraft:redstone_wire");
        }
        await t.wait(10);
        for (let round = 0; round < 24; round++) {
            for (const on of [true, false]) {
                const start = system.currentTick;
                const before = all.map(([x, z]) => [resistor(t.block(x + 2, 0, z)), resistor(t.block(x + 6, 0, z))]);
                for (const [x, z] of all) for (const [dx, dz] of [[2, 1], [6, 3]]) t.set(x + dx, 0, z + dz, on ? "minecraft:redstone_block" : "minecraft:air");
                await t.wait(20 + round % 3);
                const kinds = {};
                all.forEach(([x, z], k) => {
                    const key = `block ${before[k][0]}>${resistor(t.block(x + 2, 0, z))} lamp ${t.block(x + 2, 0, z + 2).typeId.slice(10)} dust ${before[k][1]}>${resistor(t.block(x + 6, 0, z))} ${t.block(x + 6, 0, z + 1).getRedstonePower()}`;
                    kinds[key] = (kinds[key] ?? 0) + 1;
                });
                t.log(String(round), on ? "on " : "off", "unloaded at", unloaded.map((tick) => tick - start).filter((n) => n > -12 && n < 22), kinds);
            }
        }
        over++;
    }, { ticks: 4000 });
}

test("unload", async (t) => {
    for (let n = 0; over < 2; n++) {
        const x = 60000 + (n % 5) * 400;
        t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 far${n} true`);
        await t.wait(23 + n % 11);
        t.dimension.runCommand(`tickingarea remove far${n}`);
        unloaded.push(system.currentTick);
        await t.wait(20 + n % 7);
    }
}, { ticks: 4000 });
