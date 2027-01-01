// Villagers, golems and cats that got lost in a corn maze are brought back to its entrance after a while.
import { system, world } from "@minecraft/server";
import { MIDDLE, SIZE } from "./maze.js";
import { isMaze, recall, villagesAround } from "./villages.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("./villages.js").Maze} Maze */

const TYPES = ["minecraft:villager_v2", "minecraft:iron_golem", "minecraft:cat"];
/** How long somebody can be in there, in ticks, and how far all players have to be away from him. */
const LONG = 2400, UNSEEN = 12;
/** How near to a player the village of a maze is that is looked after, and how far up and down its ground can go. */
const NEAR = 200, DOWN = 8, HIGH = 16;

/** Who is in a maze, and since when. @type {Map<string, number>} */
const inside = new Map();

/** Those who live there, and nobody who belongs to a player or was named by one. @param {Maze} maze */
const guestsOf = ({ middle: { x, y, z } }) => TYPES.flatMap((type) => world.getDimension("overworld").getEntities({ type, location: { x: x - MIDDLE, y: y - DOWN, z: z - MIDDLE }, volume: { x: SIZE - 1, y: HIGH, z: SIZE - 1 } }))
    .filter((one) => !one.nameTag && !one.hasComponent("minecraft:is_tamed") && !one.hasComponent("minecraft:riding"));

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
            if (system.currentTick - since >= LONG && !one.dimension.getPlayers({ location: one.location, maxDistance: UNSEEN }).length) one.teleport(maze.feet);
        }
        yield;
    }
    for (const id of inside.keys()) if (!seen.has(id)) inside.delete(id);
}
