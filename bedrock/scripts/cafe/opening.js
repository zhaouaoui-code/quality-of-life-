// A cafe of new land. The game puts no mobs there, so a block that nobody sees stands where the barista belongs. As soon as somebody comes near, it makes the cafe ready and is gone.
import { BlockVolume } from "@minecraft/server";
import { wake } from "../coffee/pan.js";
import { PAN } from "../coffee/roasts.js";
import { TURNS } from "../lib/buildings.js";
import { standing } from "../lib/room.js";
import { add } from "../lib/vectors.js";
import { BARISTA, settle } from "./barista.js";

/** @typedef {import("@minecraft/server").Block} Block */

/** The ways that the barista can look, in the order of the turns. */
const WAYS = ["south", "west", "north", "east"];
/** From the block to the corners of the building, if the barista looks to the south. */
const WEST = -3, EAST = 6, NORTH = -5, SOUTH = 3, UP = 5;
/** Trees that stand this close can reach into it. They grow after the building is there. */
const TREES = 8;
/** What can grow into it. An acacia also has branches that go to the side. The logs of coffee trees belong to the building. */
const GROWN = ["minecraft:acacia_leaves", "minecraft:oak_leaves", "quality_of_life:coffee_leaves", "minecraft:acacia_log", "minecraft:oak_log"];

/** @param {Block} post */
export function open(post) {
    const { dimension, location, permutation } = post;
    const way = WAYS.indexOf(String(permutation.getState("minecraft:cardinal_direction"))), turn = TURNS[way];
    /** @param {number} x @param {number} y @param {number} z */
    const at = (x, y, z) => add(location, { y, ...turn({ x, z }) });
    const isLoaded = [WEST - TREES, 0, EAST + TREES].every((x) => [NORTH - TREES, 0, SOUTH + TREES].every((z) => dimension.isChunkLoaded(at(x, 0, z))));
    // It looks again a second later
    if (!isLoaded) return;
    // First of all, so that there can never be a second barista
    post.setType("minecraft:air");
    const building = new BlockVolume(at(WEST, 0, NORTH), at(EAST, UP, SOUTH));
    dimension.fillBlocks(building, "minecraft:air", { blockFilter: { includeTypes: GROWN } });
    for (const place of dimension.getBlocks(building, { includeTypes: [PAN] }).getBlockLocationIterator()) {
        const pan = dimension.getBlock(place);
        if (pan) wake(pan);
    }
    const barista = dimension.spawnEntity(BARISTA, standing(location));
    barista.setRotation({ x: 0, y: 90 * way });
    settle(barista);
}
