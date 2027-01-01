// An experiment: things that wait for redstone for a long time while land with redstone on it is unloaded all the time.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const state = (block, name) => block.permutation.getState(Q + name);
let over = false, unloads = 0;

test("standing", async (t) => {
    const all = [];
    for (let x = -30; x <= 30; x += 6) for (let z = -30; z <= 30; z += 6) all.push([x, z]);
    const quarter = (k) => k % 4;
    for (const [x, z] of all) {
        t.set(x - 1, 0, z, WIRE);
        t.set(x, 0, z, RESISTOR, { [`${Q}axis`]: "x" });
        t.set(x + 1, 0, z, WIRE);
        // A stone between the resistor and the repeater that will power it
        t.set(x, 0, z + 1, "minecraft:stone");
        t.set(x + 3, 0, z, `${Q}smoke_tnt`);
    }
    for (let round = 0; round < 4; round++) {
        await t.wait(350);
        const before = unloads;
        all.forEach(([x, z], k) => {
            if (quarter(k) !== round) return;
            t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: true });
            t.set(x + 3, 0, z + 1, "minecraft:redstone_block");
        });
        await t.wait(12);
        const mine = all.filter((_, k) => quarter(k) === round);
        t.log("after", String(before), "unloads", "resistors that heard it", String(mine.filter(([x, z]) => state(t.block(x, 0, z), "open")).length), "tnt", String(mine.filter(([x, z]) => t.block(x + 3, 0, z).typeId === "minecraft:air").length), "of", String(mine.length), t.block(mine[0][0], 0, mine[0][1]).getRedstonePower(), t.block(mine[0][0], 0, mine[0][1] + 2).typeId);
    }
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
