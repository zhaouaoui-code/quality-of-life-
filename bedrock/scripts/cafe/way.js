// The command /quality_of_life:cafe brings a player to the door of the nearest cafe.
import { addCommand } from "../lib/buildings.js";

addCommand({
    name: "cafe",
    biomes: ["minecraft:savanna", "minecraft:savanna_plateau"],
    placement: { spacing: 20, separation: 8, salt: 51873320n },
    // The place in front of its counter, in line with the door
    middle: { x: 5, z: 3 },
    reach: 5,
    // Its floor and terrace, its walls, its roof, its awning, and the front above that
    marks: [
        ["quality_of_life:coffee_planks", -1, 0, 1], ["quality_of_life:coffee_planks", 2, 0, 5], ["quality_of_life:coffee_planks", -1, 1, -2], ["quality_of_life:coffee_planks", 2, 2, 2], ["quality_of_life:coffee_planks", -4, 3, 0],
        ["quality_of_life:coffee_slab", 3, 4, 0], ["quality_of_life:coffee_slab", -5, 4, -3], ["minecraft:white_wool", 1, 3, 4], ["minecraft:brown_wool", -2, 3, 4],
        ["quality_of_life:stripped_coffee_log", 1, 4, 3], ["quality_of_life:coffee_planks", -1, 5, 3], ["quality_of_life:coffee_slab", -1, 6, 3],
    ],
    door: 4,
    sight: 1,
    arrival: { best: 11, min: 8, max: 18, aside: 6 },
    doorstep: [5, 4],
});
