// The command /quality_of_life:cafe brings a player to the door of the nearest cafe.
import { addCommand } from "../lib/buildings.js";

addCommand({
    name: "cafe",
    biomes: ["minecraft:savanna", "minecraft:savanna_plateau", "minecraft:savanna_mutated", "minecraft:savanna_plateau_mutated"],
    placement: { spacing: 20, separation: 8, salt: 51873320n },
    // The place in front of its counter, in line with the door
    middle: { x: 5, z: 3 },
    reach: 5,
    marks: [["quality_of_life:french_press", 2], ["quality_of_life:coffee_door", 1], ["minecraft:furnace", 1], ["minecraft:chest", 1]],
    door: 4,
    sight: 2,
    arrival: { best: 11, min: 8, max: 18, aside: 6 },
    doorstep: [5, 4],
});
