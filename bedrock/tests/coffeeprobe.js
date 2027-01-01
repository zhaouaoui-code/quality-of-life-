import { world, system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";

test("X resistor", async (t) => {
    const BULB = "minecraft:copper_bulb";
    const setups = { lever: [-12, 0], "lever long": [-6, 0], repeater: [0, 0], observer: [6, 0], "lever without wires": [12, 0] };
    const give = (kind, x, on) => {
        if (kind.startsWith("lever")) t.set(x, 0, 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else if (kind === "repeater") t.set(x, 0, 3, on ? "minecraft:redstone_block" : "minecraft:air");
        else t.set(x, 0, 2, on ? "minecraft:stone" : "minecraft:glass");
    };
    for (const [kind, [x]] of Object.entries(setups)) {
        if (kind !== "lever without wires") for (const dx of [-1, 1]) t.set(x + dx, 0, 0, `${Q}copper_wire`);
        t.set(x, 0, 0, `${Q}resistor`, { [`${Q}axis`]: "x" });
        if (kind !== "observer") t.set(x, 0, 1, "minecraft:stone");
        if (kind === "repeater") t.set(x, 0, 2, "minecraft:unpowered_repeater", { "minecraft:cardinal_direction": "south" });
        if (kind === "observer") t.set(x, 0, 1, "minecraft:observer", { "minecraft:facing_direction": "south" });
        give(kind, x, false);
    }
    await t.wait(30);
    for (const length of [20, 6, 3]) {
        for (const on of [true, false, true, false]) {
            const lines = Object.fromEntries(Object.keys(setups).map((kind) => [kind, []]));
            for (const [kind, [x]] of Object.entries(setups)) give(kind, x, on);
            for (let i = 0; i < length; i++) {
                for (const [kind, [x]] of Object.entries(setups)) {
                    const block = t.block(x, 0, 0), s = (name) => (block.permutation.getState(Q + name) ? 1 : 0);
                    lines[kind].push(`${block.getRedstonePower()}/${t.block(x, 0, 1).getRedstonePower()}${s("powered") ? "P" : ""}${s("open") ? "O" : ""}${block.permutation.getState(`${Q}axis`)}`);
                }
                await t.wait(1);
            }
            for (const [kind, line] of Object.entries(lines)) t.log(length, on ? "on" : "off", kind, line.join(" "));
        }
        await t.wait(20);
    }
    void BULB, world, system;
}, { ticks: 1000 });
