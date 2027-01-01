// The command /quality_of_life:mushroom_hut brings a player to the door of the nearest mushroom hut.
import { addCommand } from "../lib/buildings.js";

addCommand({
    name: "mushroom_hut",
    biomes: ["minecraft:mushroom_island"],
    placement: { spacing: 9, separation: 4, salt: 20611207n },
    middle: { x: 13, z: 13 },
    reach: 13,
    marks: [["quality_of_life:spore_heart", 2], ["minecraft:yellow_stained_glass", 3], ["minecraft:chest", 1], ["minecraft:bookshelf", 1]],
    door: 9,
    // It is 4 blocks high.
    sight: 2.5,
    arrival: { best: 18, min: 15, max: 26, aside: 8 },
    doorstep: [12, 11, 10],
});
