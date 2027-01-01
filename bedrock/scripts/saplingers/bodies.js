import { world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** The space that somebody takes up. @typedef {{low: Vector3, high: Vector3}} Box */

const PLAYER_HEIGHT = 1.8;
/** How many ticks of moving on are kept free. */
const AHEAD = 2;

/** Where players left the game. They come back to the same spot, so nothing may close around it. @type {Map<string, {dimension: string, feet: Vector3, room: Box}>} */
const absent = new Map();

/** @param {Player} player */
const isGhost = (player) => player.getGameMode() === "Spectator";
/** Whatever can suffocate. @param {Entity} entity */
const lives = (entity) => entity.isValid && entity.hasComponent("minecraft:health") && !(entity.typeId === "minecraft:player" && isGhost(/** @type {Player} */ (entity)));

/** @param {Entity} entity @returns {Box} */
function boxOf(entity) {
    const { center, extent } = entity.getAABB();
    return { low: { x: center.x - extent.x, y: center.y - extent.y, z: center.z - extent.z }, high: { x: center.x + extent.x, y: center.y + extent.y, z: center.z + extent.z } };
}

/** @param {Entity} entity */
function vehicleOf(entity) {
    let vehicle = entity.getComponent("minecraft:riding")?.entityRidingOn;
    while (vehicle?.isValid) {
        const next = vehicle.getComponent("minecraft:riding")?.entityRidingOn;
        if (!next) return vehicle;
        vehicle = next;
    }
    return undefined;
}

/** Enough to stand up, to get off a boat or a horse, and to keep moving for a moment. @param {Player} player @returns {Box} */
function roomFor(player) {
    const { low, high } = boxOf(player);
    let feet = low.y;
    const vehicle = vehicleOf(player);
    if (vehicle) {
        const seat = boxOf(vehicle);
        for (const axis of /** @type {const} */ (["x", "y", "z"])) {
            low[axis] = Math.min(low[axis], seat.low[axis]);
            high[axis] = Math.max(high[axis], seat.high[axis]);
        }
        feet = seat.high.y;
    }
    high.y = Math.max(high.y, feet + PLAYER_HEIGHT);
    const moves = player.getVelocity();
    for (const axis of /** @type {const} */ (["x", "y", "z"])) {
        low[axis] += Math.min(0, moves[axis] * AHEAD);
        high[axis] += Math.max(0, moves[axis] * AHEAD);
    }
    return { low, high };
}

/** @param {Box} box @param {Vector3} low @param {Vector3} high */
export const overlaps = (box, low, high) => box.low.x < high.x && box.high.x > low.x && box.low.y < high.y && box.high.y > low.y && box.low.z < high.z && box.high.z > low.z;

/** Everybody whose body touches this space, except for players. The game only looks at where their feet are, so this asks for a little more. @param {Dimension} dimension @param {Vector3} low @param {Vector3} high */
const mobsIn = (dimension, low, high) => dimension.getEntities({
    location: { x: low.x - 2, y: low.y - 4, z: low.z - 2 }, volume: { x: high.x - low.x + 4, y: high.y - low.y + 4, z: high.z - low.z + 4 }, excludeTypes: ["minecraft:item", "minecraft:xp_orb", "minecraft:player"],
}).filter((entity) => lives(entity) && overlaps(boxOf(entity), low, high));

/**
 * The space of everybody in a part of the world, also of the players who left the game there.
 * @param {Dimension} dimension @param {Vector3} low @param {Vector3} high @param {number} elbowRoom how much more space each player gets on all sides
 */
export function bodiesIn(dimension, low, high, elbowRoom) {
    const rooms = dimension.getPlayers().filter((player) => !isGhost(player)).map(roomFor);
    for (const spot of absent.values()) if (spot.dimension === dimension.id) rooms.push(spot.room);
    const wide = rooms.map((room) => ({
        low: { x: room.low.x - elbowRoom, y: room.low.y - elbowRoom, z: room.low.z - elbowRoom }, high: { x: room.high.x + elbowRoom, y: room.high.y + elbowRoom, z: room.high.z + elbowRoom },
    }));
    return [...mobsIn(dimension, low, high).map(boxOf), ...wide.filter((room) => overlaps(room, low, high))];
}

/** Everybody whose body touches this space. @param {Dimension} dimension @param {Vector3} low @param {Vector3} high @returns {Entity[]} */
export const livingIn = (dimension, low, high) => [...mobsIn(dimension, low, high), ...dimension.getPlayers().filter((player) => !isGhost(player) && overlaps(boxOf(player), low, high))];

/** The feet of players who left the game in this space. @param {Dimension} dimension @param {Vector3} low @param {Vector3} high */
export const absentIn = (dimension, low, high) => [...absent.values()]
    .filter(({ dimension: id, feet }) => id === dimension.id && feet.x >= low.x && feet.x < high.x && feet.y >= low.y && feet.y < high.y && feet.z >= low.z && feet.z < high.z).map((spot) => spot.feet);

world.beforeEvents.playerLeave.subscribe(({ player }) => {
    if (!isGhost(player)) absent.set(player.id, { dimension: player.dimension.id, feet: { ...player.location }, room: roomFor(player) });
});
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn) absent.delete(player.id);
});
