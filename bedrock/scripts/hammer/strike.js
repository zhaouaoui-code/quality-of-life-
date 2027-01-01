// Whom the slam and the landing hit, and how.
import { EntityDamageCause } from "@minecraft/server";
import { isFoe } from "../elementals/foes.js";
import { harm } from "../lib/harm.js";
import { isStunned } from "../lightning/stun.js";
import { seesSome } from "./rays.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far it is along the ground to the side of somebody. @param {Vector3} center @param {Entity} entity */
export function distanceOnGround(center, entity) {
    const { extent } = entity.getAABB();
    return Math.max(Math.hypot(entity.location.x - center.x, entity.location.z - center.z) - extent.x, 0);
}

/** Everybody around this place on the ground whom the player may hit, and whom no wall protects. @param {Player} player @param {Vector3} center @param {number} radius @param {number} height @returns {Entity[]} */
export function findFoes(player, center, radius, height) {
    // Seen from a little above the ground, or every carpet would be a wall
    const eye = { x: center.x, y: center.y + 0.6, z: center.z };
    return player.dimension.getEntities({ location: center, maxDistance: Math.hypot(radius, height) + 4 }).filter((entity) => {
        if (!isFoe(player, entity)) return false;
        const box = entity.getAABB();
        return Math.abs(box.center.y - center.y) <= height + box.extent.y && distanceOnGround(center, entity) <= radius && seesSome(eye, entity);
    });
}

/** Hurts somebody without pushing them away. Nobody can do that while they are stunned. @param {Player} player @param {Entity} victim @param {number} damage @param {EntityDamageCause} [cause] @returns {boolean} */
export function hurt(player, victim, damage, cause = EntityDamageCause.entityAttack) {
    const before = victim.getVelocity();
    if (isStunned(player) || !harm(victim, damage, { cause, damagingEntity: player })) return false;
    if (!victim.isValid) return true;
    try {
        victim.clearVelocity();
        victim.applyImpulse(before);
    } catch { /* nothing moves it */ }
    return true;
}
