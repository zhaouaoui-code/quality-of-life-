// The command /quality_of_life:mushroom_hut brings a player to the door of the nearest mushroom hut.
import { addCommand } from "../lib/buildings.js";

addCommand({
    name: "mushroom_hut",
    biomes: ["minecraft:mushroom_island"],
    placement: { spacing: 9, separation: 4, salt: 20611207n },
    middle: { x: 13, z: 13 },
    reach: 13,
    // The heart, its windows with their frames, the frame of its door, and two of the shelves. Nothing that the Shroomlord tears down.
    marks: [
        ["quality_of_life:spore_heart", 0, 2, 0], ["minecraft:yellow_stained_glass", 8, 4, 0], ["minecraft:yellow_stained_glass", -8, 4, 0], ["minecraft:yellow_stained_glass", 0, 4, -8],
        ["minecraft:stripped_spruce_wood", 8, 2, 0], ["minecraft:stripped_spruce_wood", -8, 2, 0], ["minecraft:stripped_spruce_wood", 0, 2, -8],
        ["minecraft:stripped_spruce_wood", -2, 1, 8], ["minecraft:stripped_spruce_wood", 2, 3, 9], ["minecraft:stripped_spruce_wood", 0, 5, 9], ["minecraft:bookshelf", 7, 1, -2], ["minecraft:bookshelf", -2, 2, -7],
    ],
    door: 9,
    // It is 4 blocks high.
    sight: 2.5,
    arrival: { best: 18, min: 15, max: 26, aside: 8 },
    doorstep: [12, 11, 10],
});
