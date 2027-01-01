// An experiment: what blocks say about redstone next to a resistor.
import { BlockPermutation } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WIRE = `${Q}copper_wire`, RESISTOR = `${Q}resistor`;
const SOURCES = [
    ["minecraft:redstone_block", {}], ["minecraft:redstone_torch", { torch_facing_direction: "top" }], ["minecraft:unlit_redstone_torch", { torch_facing_direction: "top" }],
    ...["west", "east", "north", "south"].map((side) => ["minecraft:redstone_torch", { torch_facing_direction: side }]),
    ["minecraft:lever", { lever_direction: "up_north_south", open_bit: true }], ["minecraft:lever", { lever_direction: "up_north_south", open_bit: false }], ["minecraft:lever", { lever_direction: "south", open_bit: true }],
    ["minecraft:stone_button", { facing_direction: 1, button_pressed_bit: true }], ["minecraft:stone_button", { facing_direction: 1, button_pressed_bit: false }],
    ["minecraft:stone_pressure_plate", { redstone_signal: 15 }], ["minecraft:stone_pressure_plate", { redstone_signal: 0 }],
    ["minecraft:daylight_detector", { redstone_signal: 15 }], ["minecraft:daylight_detector", { redstone_signal: 0 }], ["minecraft:trapped_chest", {}], ["minecraft:target", {}], ["minecraft:lectern", {}], ["minecraft:detector_rail", { rail_data_bit: true }],
    ["minecraft:tripwire_hook", { direction: 0, powered_bit: true }], ["minecraft:tripwire_hook", { direction: 0, powered_bit: false }],
    ...["south", "west", "north", "east"].map((side) => ["minecraft:powered_repeater", { "minecraft:cardinal_direction": side }, true]),
    ...["south", "west", "north", "east"].map((side) => ["minecraft:unpowered_comparator", { "minecraft:cardinal_direction": side }, true]),
    ...["south", "west", "north", "east"].map((side) => ["minecraft:observer", { "minecraft:facing_direction": side, powered_bit: true }]),
    ["minecraft:stone", {}, true], ["minecraft:glass", {}, true], ["minecraft:copper_bulb", {}, true], ["minecraft:redstone_lamp", {}, true], ["minecraft:redstone_wire", {}, true],
];

test("powers", async (t) => {
    const places = SOURCES.map((_, i) => [-32 + (i % 9) * 8, -30 + Math.floor(i / 9) * 8]);
    const set = (x, y, z, type, states) => t.dimension.setBlockPermutation(t.at(x, y, z), BlockPermutation.resolve(type, states));
    SOURCES.forEach(([type, states, behind], i) => {
        const [x, z] = places[i];
        t.set(x - 1, 0, z, WIRE);
        t.set(x, 0, z, RESISTOR, { [`${Q}axis`]: "x" });
        t.set(x + 1, 0, z, WIRE);
        t.set(x, 0, z - 1, "minecraft:stone");
        try { set(x, 0, z + 1, type, states); } catch (error) { t.log("can't place", type, states, String(error)); }
        // Something that powers it from all other sides
        if (behind) for (const [dx, dz] of [[0, 2], [1, 1], [-1, 1]]) t.set(x + dx, 0, z + dz, "minecraft:redstone_block");
    });
    for (const wait of [1, 1, 2, 6]) {
        await t.wait(wait);
        SOURCES.forEach(([, states], i) => {
            const [x, z] = places[i], other = t.block(x, 0, z + 1), block = t.block(x, 0, z);
            t.log(`after ${wait}`, other.typeId.slice(10), Object.values(states).join(" "), "| it", String(other.getRedstonePower()), "| resistor", String(block.getRedstonePower()), String(block.permutation.getState(`${Q}powered`)), block.permutation.getState(`${Q}axis`));
        });
    }
}, { ticks: 400 });
