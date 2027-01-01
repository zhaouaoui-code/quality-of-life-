// Villagers, golems and cats that got lost in a corn maze are brought back to its entrance after a while.
import { BlockVolume, system, world } from "@minecraft/server";
import { GROUND } from "./ground.js";
import { MIDDLE, SIZE } from "./maze.js";
import { STALKS } from "./stalks.js";
import { isMaze, recall, villagesAround } from "./villages.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("./villages.js").Maze} Maze */

const TYPES = ["minecraft:villager_v2", "minecraft:iron_golem", "minecraft:cat"];
/** How long somebody can be in there, in ticks, and how far all players have to be away from him. */
const LONG = 2400, UNSEEN = 12;
/** How near to a player the village of a maze is that is looked after, and how far up and down its ground can go. */
const NEAR = 200, DOWN = 8, HIGH = 16;

/** What there is in a maze. On a slope the ground beside somebody can be higher than his feet. */
const MAZE = [...GROUND, STALKS, "minecraft:air", "minecraft:hay_block", "minecraft:lit_pumpkin", "minecraft:carved_pumpkin", "minecraft:oak_fence", "minecraft:barrel"];

/** Who is in a maze, and since when. @type {Map<string, number>} */
const inside = new Map();

/** Those who live in the village, and nobody who belongs to a player or was named by one. @param {Maze} maze */
const guestsOf = ({ middle: { x, y, z } }) => TYPES.flatMap((type) => world.getDimension("overworld").getEntities({ type, location: { x: x - MIDDLE, y: y - DOWN, z: z - MIDDLE }, volume: { x: SIZE - 1, y: HIGH, z: SIZE - 1 } }))
    .filter((one) => !one.nameTag && !one.hasComponent("minecraft:is_tamed") && !one.hasComponent("minecraft:riding") && !one.getComponent("minecraft:leashable")?.isLeashed);

/** Whether there is still a maze around somebody. Where a player has built something, he may be at home. What grows beside the maze doesn't count. @param {Maze} maze @param {Entity} one */
function isLost({ middle }, { dimension, location }) {
    const { x, y, z } = { x: Math.floor(location.x), y: Math.floor(location.y + 0.1), z: Math.floor(location.z) };
    const around = new BlockVolume({ x: Math.max(x - 3, middle.x - MIDDLE), y, z: Math.max(z - 3, middle.z - MIDDLE) }, { x: Math.min(x + 3, middle.x + MIDDLE), y: y + 1, z: Math.min(z + 3, middle.z + MIDDLE) });
    return dimension.containsBlock(around, { includeTypes: [STALKS] }, true) && !dimension.containsBlock(around, { excludeTypes: MAZE }, true);
}

/** Looks who is in the mazes near players. */
export function* findLost() {
    const places = new Map();
    for (const player of world.getDimension("overworld").getPlayers()) for (const place of yield* villagesAround(player.location, NEAR)) places.set(`${place.x} ${place.z}`, place);
    const seen = new Set();
    for (const place of places.values()) {
        const maze = recall(place);
        if (!isMaze(maze)) continue;
        for (const one of guestsOf(maze)) {
            const since = inside.get(one.id) ?? system.currentTick;
            inside.set(one.id, since);
            seen.add(one.id);
            if (system.currentTick - since < LONG || one.dimension.getPlayers({ location: one.location, maxDistance: UNSEEN }).length || !isLost(maze, one)) continue;
            one.teleport(maze.feet);
            // If he goes in again at once, he has as much time as before
            inside.delete(one.id);
        }
        yield;
    }
    for (const id of inside.keys()) if (!seen.has(id)) inside.delete(id);
}
