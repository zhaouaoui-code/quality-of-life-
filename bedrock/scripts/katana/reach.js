// Whom a one-two hits besides the one that the player clicked on.
import { distanceToBox, isVictim } from "../elementals/foes.js";
import { sees } from "../lib/places.js";
import { distance } from "../lib/vectors.js";
import { isFriend, isOut, isPlayer, pvp } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How much further away than any place on them the feet of somebody big can be, in blocks. */
const BIG = 7;
/** What lies around in great numbers. */
const LITTER = ["minecraft:item", "minecraft:xp_orb"];
/** Nobody wants to hit these by mistake. */
const PEACEFUL = new Set([...["villager", "villager_v2", "wandering_trader", "iron_golem", "snow_golem", "copper_golem"].map((name) => `minecraft:${name}`), "quality_of_life:barista"]);
/** Where a katana can get at somebody, if not at the nearest place: in the middle, at the top, at the bottom, and at the edges. 1 is how far the body goes to each side. */
const PLACES = [[0, 0, 0], [0, 1, 0], [0, -1, 0], [1, 0, 1], [1, 0, -1], [-1, 0, 1], [-1, 0, -1]];
/** These places are a little inside of the body, as a part of its size. */
const INSIDE = 0.9;

/** Whether a player can hurt somebody at all. @param {Entity} other */
export const canBeHurt = (other) => isVictim(other) && !(isPlayer(other) && (!pvp() || isOut(/** @type {Player} */ (other))));

/** Pets, mounts, villagers, golems and whoever is on a lead. @param {Player} player @param {Entity} other */
const isSpared = (player, other) => PEACEFUL.has(other.typeId) || isFriend(player, other)
    || other.hasComponent("minecraft:is_tamed") || other.getComponent("minecraft:tameable")?.isTamed === true || other.getComponent("minecraft:leashable")?.isLeashed === true;

/** No more than a quarter turn to either side. Whoever is above or below the player is always there. @param {Player} player @param {Vector3} eyes @param {Entity} other */
function isAhead(player, eyes, other) {
    const { center, extent } = other.getAABB(), x = center.x - eyes.x, z = center.z - eyes.z, yaw = player.getRotation().y * Math.PI / 180;
    return Math.abs(x) <= extent.x && Math.abs(z) <= extent.z || z * Math.cos(yaw) - x * Math.sin(yaw) >= 0;
}

/** Whether any place on somebody is near enough and not behind a wall. @param {Vector3} eyes @param {Entity} other @param {number} reach */
function isOpen(eyes, other, reach) {
    const { center, extent } = other.getAABB();
    /** @param {number[]} place */
    const on = ([x, y, z]) => ({ x: center.x + x * extent.x * INSIDE, y: center.y + y * extent.y * INSIDE, z: center.z + z * extent.z * INSIDE });
    const nearest = on([(eyes.x - center.x) / extent.x, (eyes.y - center.y) / extent.y, (eyes.z - center.z) / extent.z].map((way) => Math.min(Math.max(way, -1), 1)));
    return sees(other.dimension, eyes, nearest) || PLACES.map(on).some((place) => distance(eyes, place) <= reach && sees(other.dimension, eyes, place));
}

/** @param {Player} player @param {Entity} clicked who isn't among them @param {number} reach @returns {Entity[]} */
export function othersInReach(player, clicked, reach) {
    const eyes = player.getHeadLocation();
    for (const other of player.dimension.getEntities({ type: "minecraft:ender_dragon" })) console.info("[TEST] note dragon " + JSON.stringify([other.location, eyes, other.getAABB(), reach, player.dimension.getEntities({ location: eyes, maxDistance: reach + BIG }).map((e) => e.typeId), distanceToBox(other, eyes), canBeHurt(other), isSpared(player, other), isAhead(player, eyes, other), isOpen(eyes, other, reach)]));
    return player.dimension.getEntities({ location: eyes, maxDistance: reach + BIG, excludeTypes: LITTER }).filter((other) => other.id !== clicked.id && other.id !== player.id
        && distanceToBox(other, eyes) <= reach && canBeHurt(other) && !isSpared(player, other) && isAhead(player, eyes, other) && isOpen(eyes, other, reach));
}
