// What players build with ferrite.
import { system } from "@minecraft/server";
import { stoneButton, stonePlate } from "../coffeewood/signals.js";
import { wall } from "../ferriteset/wall.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    const components = { wall, stone_button: stoneButton, stone_pressure_plate: stonePlate };
    for (const [name, component] of Object.entries(components)) blockComponentRegistry.registerCustomComponent(`quality_of_life:${name}`, component);
});
