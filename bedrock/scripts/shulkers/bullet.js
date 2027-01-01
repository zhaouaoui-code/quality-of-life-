import { EntityInitializationCause, MolangVariableMap, world } from "@minecraft/server";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, length, minus, normalize, times } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";
import { distanceToBox, isFoe, isVictim, throwBack } from "../elementals/foes.js";
import { findTarget } from "./target.js";

/** What a shulker shoots, but thrown by a player. It follows whoever it was thrown at and makes them float up. Without anyone to follow it flies straight ahead. */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{entity: Entity, age: number, heading: Vector3, dimension: import("@minecraft/server").Dimension, place: Vector3, owner?: Entity, target?: Entity, thrownBackBy?: string}} Bullet place: where it was in the last tick. thrownBackBy: the last breeze that did so. */

const TYPE = "quality_of_life:shulker_bullet", DRAGON = "minecraft:ender_dragon";
/** Both are the same as when a shulker hits somebody. */
const DAMAGE = 4, LEVITATION_TICKS = 200;
/** In blocks per tick */
const SPEED = 0.8;
/** How much it turns towards its target in each tick. */
const TURN = 0.3;
/** It leaves the hand straight ahead. */
const STRAIGHT_TICKS = 2;
const LIFETIME = 100;
/** Everyone can hit it to stop it, but not right in front of whoever threw it, or they would hit their own. */
const SAFE_TICKS = 5;
const MARGIN = 0.3;

/** @type {Map<string, Bullet>} */
const bullets = new Map();

world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
    if (!entity.isValid || entity.typeId !== TYPE) return;
    // One that was still flying when the world was closed has nobody to fly for any more.
    if (cause === EntityInitializationCause.Loaded) {
        entity.remove();
        return;
    }
    const owner = entity.getComponent("minecraft:projectile")?.owner;
    const player = owner && isPlayer(owner) ? /** @type {import("@minecraft/server").Player} */ (owner) : undefined;
    bullets.set(entity.id, { entity, age: 0, heading: player ? player.getViewDirection() : normalize(entity.getVelocity()), dimension: entity.dimension, place: entity.location, owner, target: player && findTarget(player) });
    if (player) playSound(player.dimension, "quality_of_life.shulker_bullet.throw", player.location, { volume: 0.6, pitch: 0.8 + 0.3 * Math.random() });
});

every(1, () => {
    for (const [id, bullet] of bullets) {
        const { entity } = bullet;
        if (!entity.isValid) {
            bullets.delete(id);
            stopped(bullet);
        } else if (++bullet.age > LIFETIME) burst(bullet, entity.location);
        else {
            // The wings of a dragon hit everything around them, and would stop each bullet that flies at it.
            if (bullet.age === SAFE_TICKS && bullet.target?.typeId !== DRAGON) {
                const projectile = entity.getComponent("minecraft:projectile");
                if (projectile) projectile.destroyOnProjectileHurt = true;
            }
            bullet.place = entity.location;
            if (bullet.age > STRAIGHT_TICKS) steer(bullet);
        }
    }
});

/** @param {Bullet} bullet */
function steer(bullet) {
    const { entity, owner, target } = bullet;
    if (!target) return;
    // They can also become friends, or leave.
    if (!target.isValid || target.dimension.id !== entity.dimension.id || !isVictim(target) || !isFoe(owner, target)) {
        bullet.target = undefined;
        return;
    }
    // From inside of somebody it would never run into them.
    if (distanceToBox(target, entity.location) <= MARGIN) {
        hit(bullet, target, entity.location);
        return;
    }
    const way = minus(target.getAABB().center, entity.location);
    // Close to them it turns faster, or it would fly circles around them.
    const turn = length(way) < 3 * SPEED ? 1 : TURN;
    const turned = add(times(bullet.heading, 1 - turn), times(normalize(way), turn));
    // Right behind it there is no direction in between.
    bullet.heading = normalize(length(turned) < 0.03 ? way : turned);
    entity.clearVelocity();
    entity.applyImpulse(times(bullet.heading, SPEED));
}

/** @param {Bullet} bullet @param {Entity} victim @param {Vector3} place */
function hit(bullet, victim, place) {
    const { entity, owner } = bullet;
    if (victim.id === bullet.thrownBackBy) return;
    const back = throwBack(entity, victim);
    if (back) {
        bullet.heading = normalize(back);
        bullet.target = undefined;
        bullet.thrownBackBy = victim.id;
        return;
    }
    // Shields stop it, and so does everything else that keeps them from being hurt.
    if (victim.applyDamage(DAMAGE, { damagingProjectile: entity, damagingEntity: owner?.isValid ? owner : undefined }) && victim.isValid) victim.addEffect("levitation", LEVITATION_TICKS);
    burst(bullet, place);
}

/** @param {Bullet} bullet @param {Vector3} place */
function burst({ entity }, place) {
    const { dimension } = entity;
    bullets.delete(entity.id);
    entity.remove();
    for (let i = 0; i < 2; i++) showParticle(dimension, "minecraft:large_explosion", { x: place.x + (Math.random() - 0.5) * 0.4, y: place.y + (Math.random() - 0.5) * 0.4, z: place.z + (Math.random() - 0.5) * 0.4 });
    playSound(dimension, "quality_of_life.shulker_bullet.hit", place);
}

/** One hit stops it in the air, like those of shulkers. If a player does it, the game removes it at once. @param {Bullet} bullet */
function stopped({ dimension, place }) {
    // It can also be gone because nobody is near any more.
    if (!blockAt(dimension, place)) return;
    const variables = new MolangVariableMap();
    variables.setFloat("variable.particle_count", 15);
    showParticle(dimension, "minecraft:critical_hit_emitter", { ...place, y: place.y + 0.7 }, variables);
    playSound(dimension, "quality_of_life.shulker_bullet.hit", place);
}
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource }) => {
    const bullet = bullets.get(hurtEntity.id);
    if (bullet && bullet.age >= SAFE_TICKS && hurtEntity.isValid && damageSource.damagingEntity?.typeId !== DRAGON) hurtEntity.remove();
});

// It flies through everyone that it may not hurt, and the game tells about each of them.
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const bullet = bullets.get(event.projectile?.id);
    const victim = event.getEntityHit().entity;
    if (bullet?.entity.isValid && victim?.isValid && isFoe(bullet.owner, victim)) hit(bullet, victim, event.location);
});
world.afterEvents.projectileHitBlock.subscribe((event) => {
    const bullet = bullets.get(event.projectile?.id);
    if (bullet?.entity.isValid) burst(bullet, event.location);
});
