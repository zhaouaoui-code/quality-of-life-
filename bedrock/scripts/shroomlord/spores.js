// The glowing spores that the Shroomlord shoots. They fly in a slight arc and burst at whatever they hit. Whoever is close to that is poisoned, burns,
// is locked in by plants, or finds himself somewhere else, depending on the kind of mushroom.
import { Difficulty, Direction, system, world } from "@minecraft/server";
import { mobsMayChangeBlocks, playSound, sees, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { SIDES, add, distance, minus, times } from "../lib/vectors.js";
import { isAlive, isBoss, isMonster, isOut, isPlayer } from "../lib/who.js";
import { GLOW, KINDS, cloud, poof } from "./clouds.js";
import { findGround, isOpen, isSafe, standing } from "./room.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** What a spore has to know about the one who shot it. @typedef {{entity: Entity, target?: Entity, growAround: (victim: Entity) => void}} Lord */

const SPORE = "quality_of_life:shroomlord_spore";
/** Blocks a tick. */
export const SPEED = 1;
/** How much faster it falls with each tick, like in gen/shroomlord_mobs.py. */
export const WEIGHT = 0.01;
/** For whoever it hits directly. */
const DAMAGE = 3;
/** How far away from where it bursts it still does something to somebody. */
const REACH = 2;
const LIFETIME = 80;
const POISON = 80;
const BURN_SECONDS = 2;
/** In blocks, how far away from the Shroomlord it takes people. */
const MIN_WARP = 8;
const MAX_WARP = 14;
/** How much higher or lower they can end up. */
const MAX_WARP_CLIMB = 6;
/** And at least this far from where they were, or they would hardly notice it. */
const MIN_WARP_STEP = 4;
const WARP_ATTEMPTS = 64;

/** All that fly right now. @type {Map<string, {entity: Entity, lord: Lord, kind: number, end: number}>} */
const flying = new Map();

/** Somebody that he means: no other monster unless he fights with it, and nobody in creative mode. @param {Lord} lord @param {Entity} entity */
export function isFoe(lord, entity) {
    if (entity.id === lord.entity.id || !isAlive(entity)) return false;
    if (isPlayer(entity)) return !isOut(/** @type {Player} */ (entity));
    return !isMonster(entity) || lord.target?.id === entity.id;
}

/** @param {Lord} lord @param {number} kind @param {Vector3} place @param {Vector3} way which way it flies, no matter how long */
export function shoot(lord, kind, place, way) {
    const spore = lord.entity.dimension.spawnEntity(SPORE, place);
    spore.setProperty("quality_of_life:kind", kind);
    flying.set(spore.id, { entity: spore, lord, kind, end: system.currentTick + LIFETIME });
    const projectile = spore.getComponent("minecraft:projectile");
    if (!projectile) return;
    projectile.owner = lord.entity;
    projectile.shoot(times(way, SPEED / Math.hypot(way.x, way.y, way.z)));
}

/** @type {Record<Direction, Vector3>} */
const AWAY = { [Direction.Up]: SIDES.up, [Direction.Down]: SIDES.down, [Direction.North]: SIDES.north, [Direction.South]: SIDES.south, [Direction.East]: SIDES.east, [Direction.West]: SIDES.west };

world.afterEvents.projectileHitBlock.subscribe((event) => {
    // Not inside of the wall, or it would be between the spores and everybody.
    burst(event.projectile?.id, add(event.location, times(AWAY[event.getBlockHit().face], 0.15)));
});

// They fly through each other and through everybody that he doesn't mean. The game tells about each of them.
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const spore = flying.get(event.projectile?.id);
    const victim = event.getEntityHit().entity;
    if (spore && victim?.isValid && isFoe(spore.lord, victim)) burst(spore.entity.id, event.location, victim);
});

every(1, () => {
    for (const [id, { entity, end }] of flying) {
        if (!entity.isValid) flying.delete(id);
        else if (system.currentTick >= end) burst(id, entity.location);
    }
});

// Nobody knows any more whose it is after the world was opened again.
world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (entity.typeId === SPORE && !flying.has(entity.id)) entity.remove();
});

/**
 * @param {string | undefined} id the spore
 * @param {Vector3} spot where it bursts
 * @param {Entity} [hit] who was hit directly. He always gets the effect
 */
function burst(id, spot, hit) {
    const spore = flying.get(id ?? "");
    if (!spore?.entity.isValid) return;
    const { entity, lord, kind } = spore;
    const { dimension } = entity;
    flying.delete(entity.id);
    // Shields stop it, and so does everything else that keeps somebody from being hurt.
    hit?.applyDamage(damageFor(hit), { damagingProjectile: entity, damagingEntity: lord.entity.isValid ? lord.entity : undefined });
    entity.remove();
    cloud(dimension, spot, GLOW[kind], { amount: 45, size: 1.7, wide: 0.7, high: 0.6 });
    poof(dimension, spot, { amount: 8, wide: 0.3, high: 0.3, speed: 0.08 });
    sprinkle(dimension, spot, kind);
    playSound(dimension, "quality_of_life.shroomlord_spore.burst", spot, { volume: 1.4, pitch: 0.9 + 0.2 * Math.random() });
    if (!lord.entity.isValid) return;
    for (const victim of dimension.getEntities({ location: spot, maxDistance: REACH + 3, excludeTypes: ["minecraft:item", SPORE] })) {
        if (isFoe(lord, victim) && (victim.id === hit?.id || distanceTo(spot, victim) <= REACH && isOpen(dimension, spot, victim))) infect(lord, kind, victim);
    }
}

/** Players lose less on easy and more on hard. The game does this by itself for blows, but not for shots. @param {Entity} victim */
function damageFor(victim) {
    const difficulty = isPlayer(victim) ? world.getDifficulty() : Difficulty.Normal;
    return difficulty === Difficulty.Easy ? DAMAGE / 2 + 1 : difficulty === Difficulty.Hard ? DAMAGE * 1.5 : DAMAGE;
}

/** From a place to the nearest part of somebody. @param {Vector3} place @param {Entity} entity */
export function distanceTo(place, entity) {
    const { center, extent } = entity.getAABB();
    return Math.hypot(...[place.x - center.x, place.y - center.y, place.z - center.z].map((way, i) => Math.max(0, Math.abs(way) - [extent.x, extent.y, extent.z][i])));
}

/** What each kind leaves in the air. */
const SPRINKLES = ["minecraft:mycelium_dust_particle", "minecraft:villager_happy", "minecraft:portal_reverse_particle", "minecraft:basic_flame_particle"];

/** @param {Dimension} dimension @param {Vector3} spot @param {number} kind */
function sprinkle(dimension, spot, kind) {
    const wide = KINDS[kind] === "warped" ? 0.4 : 1.5;
    for (let i = 0; i < 12; i++) showParticle(dimension, SPRINKLES[kind], add(spot, { x: (Math.random() - 0.5) * wide, y: (Math.random() - 0.5) * wide, z: (Math.random() - 0.5) * wide }));
}

/** @param {Lord} lord @param {number} kind @param {Entity} victim */
function infect(lord, kind, victim) {
    if (!isAlive(victim)) return;
    switch (KINDS[kind]) {
        case "brown":
            victim.addEffect("poison", POISON);
            break;
        case "crimson":
            victim.setOnFire(BURN_SECONDS, true);
            break;
        case "red":
            overgrow(lord, victim);
            break;
        case "warped":
            warp(lord, victim);
            break;
    }
}

/** Roots hold him by his feet, and mushroom stems shoot up around him. @param {Lord} lord @param {Entity} victim */
function overgrow(lord, victim) {
    // The world stays as it is where monsters may not change it.
    if (!mobsMayChangeBlocks()) return;
    const { dimension } = victim;
    const feet = { x: Math.floor(victim.location.x), y: Math.floor(victim.location.y + 0.01), z: Math.floor(victim.location.z) };
    for (let x = -1; x <= 1; x++) {
        for (let z = -1; z <= 1; z++) {
            const place = findGround(dimension, { x: feet.x + x, y: feet.y, z: feet.z + z }, 1);
            if (place) dimension.setBlockType(place, "quality_of_life:slowing_roots");
        }
    }
    lord.growAround(victim);
}

/** Takes him away from the Shroomlord. If there is no safe place for that he just stays. @param {Lord} lord @param {Entity} victim */
function warp(lord, victim) {
    if (isBoss(victim)) return;
    const refuge = findRefuge(victim, lord.entity.location);
    if (!refuge) return;
    showWarp(victim);
    victim.getComponent("minecraft:riding")?.entityRidingOn?.getComponent("minecraft:rideable")?.ejectRider(victim);
    victim.teleport(refuge);
    victim.clearVelocity();
    showWarp(victim);
}

/** @param {Entity} victim */
function showWarp(victim) {
    const { dimension } = victim;
    const { center } = victim.getAABB();
    for (let i = 0; i < 14; i++) showParticle(dimension, "minecraft:basic_portal_particle", add(center, { x: Math.random() - 0.5, y: 1.6 * (Math.random() - 0.5), z: Math.random() - 0.5 }));
    cloud(dimension, center, GLOW[KINDS.indexOf("warped")], { amount: 24, size: 1.2, wide: 0.5, high: 0.8 });
    playSound(dimension, "mob.endermen.portal", victim.location, { volume: 1, pitch: 0.8 });
}

/** A safe place this far from the center, rather behind him than elsewhere, that he can see or that is under the open sky. If all of them are close to him, it is one of those. @param {Entity} victim @param {Vector3} center */
function findRefuge(victim, center) {
    const { dimension, location } = victim;
    const away = Math.atan2(location.z - center.z, location.x - center.x);
    const high = Math.max(1, Math.ceil(2 * victim.getAABB().extent.y - 0.01));
    const eyes = victim.getHeadLocation();
    /** @type {Vector3 | undefined} */
    let near;
    for (let i = 0; i < WARP_ATTEMPTS; i++) {
        // Looks further and further around him.
        const angle = away + (Math.random() - 0.5) * 2 * Math.PI * Math.min(1, (i + 16) / WARP_ATTEMPTS);
        const far = MIN_WARP + 1 + Math.random() * (MAX_WARP - MIN_WARP - 2);
        const start = { x: Math.floor(center.x + far * Math.cos(angle)), y: Math.floor(location.y + 0.01), z: Math.floor(center.z + far * Math.sin(angle)) };
        for (let step = 0; step <= MAX_WARP_CLIMB; step++) {
            for (const y of step ? [start.y + step, start.y - step] : [start.y]) {
                const place = { ...start, y };
                if (!isSafe(dimension, place, 1, high)) continue;
                const spot = standing(place);
                if (dimension.getSkyLightLevel(place) < 15 && !sees(dimension, eyes, { ...spot, y: y + 1.6 })) continue;
                if (Math.hypot(location.x - spot.x, location.z - spot.z) >= MIN_WARP_STEP) return spot;
                near ??= spot;
            }
        }
    }
    return near;
}

/** Where a shot has to go so that its arc ends at a place. @param {Vector3} from @param {Vector3} to */
export function aim(from, to) {
    const time = distance(from, to) / SPEED;
    return add(minus(to, from), { x: 0, y: 0.5 * WEIGHT * time * time, z: 0 });
}
