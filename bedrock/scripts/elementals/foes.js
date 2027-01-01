import { Direction } from "@minecraft/server";
import { isAlive, isMonster, isOf, isPlayer, mayHurt } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** Monsters that Bedrock itself doesn't count as monsters. */
const MORE_MONSTERS = new Set(["minecraft:hoglin", "minecraft:ender_dragon"]);
/** @param {Entity} entity */
export const isEnemy = (entity) => isMonster(entity) || MORE_MONSTERS.has(entity.typeId);

/** Something that can be hurt. Boats and minecarts also have health in Bedrock. @param {Entity} entity */
export const isVictim = (entity) => isAlive(entity) && !isOf(entity, "inanimate") && !(isPlayer(entity) && /** @type {import("@minecraft/server").Player} */ (entity).getGameMode() === "Spectator");

/**
 * Whether something that hits everyone around it hurts somebody: friends, pets and mounts are safe, and monsters don't hurt each other unless they fight.
 * @param {Entity | undefined} attacker whose attack it is. Whoever threw it may have left, and nobody knows their friends any more.
 * @param {Entity} victim
 * @param {string} [fights] the id of the one that a monster fights with
 */
export function isFoe(attacker, victim, fights) {
    if (!isVictim(victim) || attacker?.id === victim.id) return false;
    if (!attacker?.isValid) return isEnemy(victim);
    if (isPlayer(attacker)) return mayHurt(attacker, victim);
    return !isEnemy(attacker) || !isEnemy(victim) || victim.id === fights;
}

/** How far a place is from the box of somebody, 0 inside. @param {Entity} entity @param {Vector3} place */
export function distanceToBox(entity, place) {
    const { center, extent } = entity.getAABB();
    return Math.hypot(...[place.x - center.x, place.y - center.y, place.z - center.z].map((way, i) => Math.max(Math.abs(way) - [extent.x, extent.y, extent.z][i], 0)));
}

/** @type {Record<string, Vector3>} */
const WAYS = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.East]: { x: 1, y: 0, z: 0 }, [Direction.West]: { x: -1, y: 0, z: 0 },
};
/** A place a little away from the side of a block that something has hit, so that it isn't inside of the wall. @param {Vector3} place @param {Direction} side */
export const outOfWall = (place, side) => ({ x: place.x + WAYS[side].x * 0.1, y: place.y + WAYS[side].y * 0.1, z: place.z + WAYS[side].z * 0.1 });
