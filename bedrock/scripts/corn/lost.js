// Villagers, golems and cats that got lost in a corn maze are brought back to its entrance after a while.
import { BlockVolume, system, world } from "@minecraft/server";
import { findGround } from "../lib/buildings.js";
import { blockAt } from "../lib/places.js";
import { isSafe } from "../lib/room.js";
import { SIDES, add, distance, floor } from "../lib/vectors.js";
import { GROUND, isSoil } from "./ground.js";
import { MIDDLE, SIZE } from "./maze.js";
import { STALKS } from "./stalks.js";
import { isMaze, recall, villagesAround } from "./villages.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./villages.js").Maze} Maze */

const TYPES = ["minecraft:villager_v2", "minecraft:iron_golem", "minecraft:cat"];
/** How long somebody can be in there, in ticks, and how far all players have to be away from him and from where he comes out. */
const LONG = 2400, UNSEEN = 12;
/** How near to a player the village of a maze is that is looked after, and how far up and down its ground can go. */
const NEAR = 200, DOWN = 8, HIGH = 16;
/** Half as wide as a player or a villager, and how high a golem is. */
const HALF = 0.3, TALL = 3;
/** Where nobody can stand in front of the entrance, one comes out so far from the corn on any side of it. The places there are so far apart. */
const AWAY = 4, APART = 4;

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

/** Whether somebody can stand in front of an entrance, which is on two blocks. @param {Dimension} dimension @param {Vector3} feet @param {number} [high] */
export const isFree = (dimension, { x, y, z }, high) => [-HALF, HALF].every((a) => [-HALF, HALF].every((c) => isSafe(dimension, floor({ x: x + a, y, z: z + c }), 1, high)));

/** Places on the land around a maze, those near its entrance first, and not on a roof. @param {Dimension} dimension @param {Maze} maze */
function* placesBeside(dimension, { feet, middle }) {
    const far = MIDDLE + AWAY, places = [];
    for (let side = -far; side < far; side += APART) for (const [x, z] of [[side, far], [far, -side], [-side, -far], [-far, side]]) places.push({ x: middle.x + x, y: feet.y, z: middle.z + z });
    for (const place of places.sort((a, b) => distance(a, feet) - distance(b, feet))) {
        const ground = dimension.isChunkLoaded(place) ? findGround(dimension, place) : undefined;
        if (ground && isSoil(blockAt(dimension, add(ground, SIDES.down))?.typeId ?? "")) yield ground;
    }
}

/** Whether a player would see who comes out there. @param {Dimension} dimension @param {Vector3} location */
const isWatched = (dimension, location) => dimension.getPlayers({ location, maxDistance: UNSEEN }).length > 0;

/** Puts somebody in front of the entrance, or beside the maze if a player has built or dug something there. @param {Entity} one @param {Maze} maze @returns {boolean} whether he is out */
function bringOut(one, maze) {
    const { dimension } = one;
    // Who is wider than a villager may need to come down from a block higher
    /** @param {Vector3} place */
    const goes = (place) => [0, 1].some((up) => one.tryTeleport({ ...place, y: place.y + up }, { checkForBlocks: true }));
    if (isFree(dimension, maze.feet, TALL) && goes(maze.feet)) return true;
    for (const place of placesBeside(dimension, maze)) if (!isWatched(dimension, place) && goes(place)) return true;
    return false;
}

/** Looks who is in the mazes near players. */
let lastRound = 0;
export function* findLost() {
    if (system.currentTick - lastRound > 100) console.info(`[LOST] a round at ${system.currentTick} after ${system.currentTick - lastRound}`);
    lastRound = system.currentTick;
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
            if (system.currentTick - since >= LONG) console.info(`[LOST] ${one.typeId} ${one.id} due at ${system.currentTick} since ${since} watched ${isWatched(one.dimension, one.location)} ${isWatched(one.dimension, maze.feet)} lost ${isLost(maze, one)} at ${JSON.stringify(one.location)}`);
            if (system.currentTick - since < LONG || isWatched(one.dimension, one.location) || isWatched(one.dimension, maze.feet) || !isLost(maze, one)) continue;
            // If he goes in again at once, he has as much time as before
            if (bringOut(one, maze)) inside.delete(one.id);
            console.info(`[LOST] ${one.id} now at ${JSON.stringify(one.location)} ${inside.has(one.id)}`);
        }
        yield;
    }
    for (const id of inside.keys()) if (!seen.has(id)) {
        const one = world.getEntity(id);
        console.info(`[LOST] forgot ${id} ${one?.typeId} at ${JSON.stringify(one?.location)} since ${inside.get(id)} tick ${system.currentTick}`);
        inside.delete(id);
    }
}
