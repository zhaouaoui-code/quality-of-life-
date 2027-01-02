import { world } from "@minecraft/server";
import { removeLeftovers } from "../lib/leftovers.js";
import { blockAt, placeOfHit, playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isPlayer, shotDamage } from "../lib/who.js";
import { isFoe, outOfWall, throwBack } from "./foes.js";
import { LARGE, SMALL, splash } from "./splash.js";

/**
 * A ball of water that bursts at the first one it hits, or on the ground, and drenches everyone far around. Under water it is as fast as in the air, and does not sink.
 * It only flies straight ahead and never follows anyone.
 */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{entity: Entity, age: number, size: import("./splash.js").Size, owner?: Entity, fights?: string, wet: boolean, thrownBackBy?: string}} Ball fights: the id of the one that its owner fights with. thrownBackBy: the last breeze that did so */

const TYPE = "quality_of_life:wave_ball";
/** For whoever it hits. */
const DAMAGE = 4;
/** In the air it falls a little, like a snowball. */
const WEIGHT = 0.03;
const LIFETIME = 60;

/** @type {Map<string, Ball>} */
const balls = new Map();
removeLeftovers(TYPE, balls);

/** @param {Entity} entity @param {Entity | undefined} owner @param {string} [fights] */
function add(entity, owner, fights) {
    /** @type {Ball} */
    const ball = { entity, age: 0, size: owner?.typeId === "quality_of_life:wave" ? SMALL : LARGE, owner, fights, wet: false };
    balls.set(entity.id, ball);
    if (blockAt(entity.dimension, entity.location)?.typeId.endsWith("water")) setWet(ball, true);
}

/** Water carries it. @param {Ball} ball @param {boolean} wet */
function setWet(ball, wet) {
    ball.wet = wet;
    const projectile = ball.entity.getComponent("minecraft:projectile");
    if (projectile) projectile.gravity = wet ? 0 : WEIGHT;
}

/** Shoots one. @param {Entity} owner @param {Entity} target @param {Vector3} from @param {Vector3} velocity in blocks per tick */
export function shootBall(owner, target, from, velocity) {
    const entity = owner.dimension.spawnEntity(TYPE, from);
    add(entity, owner, target.id);
    const projectile = entity.getComponent("minecraft:projectile");
    if (!projectile) return;
    projectile.owner = owner;
    projectile.shoot(velocity);
}

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid) return;
    const owner = entity.getComponent("minecraft:projectile")?.owner;
    if (entity.typeId === TYPE && !balls.has(entity.id)) add(entity, owner);
    const thrown = owner && isPlayer(owner) && THROWN[entity.typeId];
    if (thrown) playSound(owner.dimension, thrown, owner.location, { volume: 0.6, pitch: 0.8 + 0.3 * Math.random() });
});
/** @type {Record<string, string>} */
const THROWN = { [TYPE]: "quality_of_life.wave_ball.throw", "quality_of_life:graze_ball": "quality_of_life.graze_ball.throw" };

every(1, () => {
    for (const [id, ball] of balls) {
        const { entity } = ball;
        if (!entity.isValid) balls.delete(id);
        else if (++ball.age >= LIFETIME) burst(ball, entity.location);
        else if (entity.isInWater !== ball.wet) setWet(ball, entity.isInWater);
    }
});

/** @param {Ball} ball @param {Vector3} place @param {Entity} [hit] */
function burst({ entity, size, owner, fights }, place, hit) {
    const { dimension } = entity;
    balls.delete(entity.id);
    entity.remove();
    splash(dimension, place, size, owner, fights, hit);
}

// It flies through everyone that it may not hurt, and the game tells about each of them.
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const ball = balls.get(event.projectile?.id);
    const victim = event.getEntityHit().entity;
    if (!ball?.entity.isValid || !victim?.isValid || victim.id === ball.thrownBackBy || !isFoe(ball.owner, victim, ball.fights)) return;
    if (throwBack(ball.entity, victim)) {
        ball.thrownBackBy = victim.id;
        return;
    }
    const owner = ball.owner?.isValid ? ball.owner : undefined, place = placeOfHit(event);
    victim.applyDamage(owner && !isPlayer(owner) ? shotDamage(DAMAGE, victim) : DAMAGE, { damagingProjectile: ball.entity, damagingEntity: owner });
    burst(ball, place, victim);
});
world.afterEvents.projectileHitBlock.subscribe((event) => {
    const ball = balls.get(event.projectile?.id);
    if (ball?.entity.isValid) burst(ball, outOfWall(event.location, event.getBlockHit().face));
});
