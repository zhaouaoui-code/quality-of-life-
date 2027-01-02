// The glowing spores that the Shroomlord shoots. They fly in a slight arc and burst at whatever they hit. Whoever is close to that is poisoned, burns,
// is locked in by plants, or is blown away, depending on the kind of mushroom.
import { Direction, system, world } from "@minecraft/server";
import { steadinessOf } from "../armor/protection.js";
import { mobsMayChangeBlocks, placeOfHit, playSound, showParticle } from "../lib/places.js";
import { findGround, isOpen } from "../lib/room.js";
import { every } from "../lib/ticks.js";
import { SIDES, add, distance, minus, times } from "../lib/vectors.js";
import { isAlive, isBoss, isMonster, isOut, isPlayer, shotDamage } from "../lib/who.js";
import { GLOW, KINDS, cloud, gust, poof } from "./clouds.js";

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
/** How fast the wind blows people away from the Shroomlord and up, in blocks a tick. They end up about seven blocks further back. */
const PUSH = 0.8;
const LIFT = 0.4;
/** First it lifts them off the ground, which would slow them down. And whoever was thrown out of a boat has to stand in the world again before the wind can take them. */
const WIND_TICKS = 1;
const DISMOUNT_TICKS = 2;

/** All that fly right now. blown: whom the wind has blown away already. @type {Map<string, {entity: Entity, lord: Lord, kind: number, end: number, blown: Set<string>}>} */
const flying = new Map();

/** Somebody that he means: no other monster unless he fights with it, and nobody in creative mode. @param {Lord} lord @param {Entity} entity */
export function isFoe(lord, entity) {
    if (entity.id === lord.entity.id || !isAlive(entity)) return false;
    if (isPlayer(entity)) return !isOut(/** @type {Player} */ (entity));
    return !isMonster(entity) || lord.target?.id === entity.id;
}

/**
 * @param {Lord} lord @param {number} kind @param {Vector3} place @param {Vector3} way which way it flies, no matter how long
 * @param {Set<string>} blown the same one for all that he shoots at once. They don't burst in the same tick, and each would push a little further
 */
export function shoot(lord, kind, place, way, blown) {
    const spore = lord.entity.dimension.spawnEntity(SPORE, place);
    spore.setProperty("quality_of_life:kind", kind);
    flying.set(spore.id, { entity: spore, lord, kind, end: system.currentTick + LIFETIME, blown });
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
    if (spore && victim?.isValid && isFoe(spore.lord, victim)) burst(spore.entity.id, placeOfHit(event), victim);
});

every(1, () => {
    for (const [id, { entity, end }] of flying) {
        if (!entity.isValid) flying.delete(id);
        else if (system.currentTick >= end) burst(id, entity.location);
    }
});

// Nobody knows any more whose it is after the world was opened again.
world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (entity.isValid && entity.typeId === SPORE && !flying.has(entity.id)) entity.remove();
});

/**
 * @param {string | undefined} id the spore
 * @param {Vector3} spot where it bursts
 * @param {Entity} [hit] who was hit directly. He always gets the effect
 */
function burst(id, spot, hit) {
    const spore = flying.get(id ?? "");
    if (!spore?.entity.isValid) return;
    const { entity, lord, kind, blown } = spore;
    const { dimension } = entity;
    flying.delete(entity.id);
    // Shields stop it, and so does everything else that keeps somebody from being hurt.
    hit?.applyDamage(shotDamage(DAMAGE, hit), { damagingProjectile: entity, damagingEntity: lord.entity.isValid ? lord.entity : undefined });
    entity.remove();
    cloud(dimension, spot, GLOW[kind], { amount: 45, size: 1.7, wide: 0.7, high: 0.6 });
    poof(dimension, spot, { amount: 8, wide: 0.3, high: 0.3, speed: 0.08 });
    sprinkle(dimension, spot, kind);
    playSound(dimension, "quality_of_life.shroomlord_spore.burst", spot, { volume: 1.4, pitch: 0.9 + 0.2 * Math.random() });
    if (!lord.entity.isValid) return;
    for (const victim of dimension.getEntities({ location: spot, maxDistance: REACH + 3, excludeTypes: ["minecraft:item", SPORE] })) {
        if (isFoe(lord, victim) && (victim.id === hit?.id || distanceTo(spot, victim) <= REACH && isOpen(dimension, spot, victim))) infect(lord, kind, victim, blown);
    }
}

/** From a place to the nearest part of somebody. @param {Vector3} place @param {Entity} entity */
export function distanceTo(place, entity) {
    const { center, extent } = entity.getAABB();
    return Math.hypot(...[place.x - center.x, place.y - center.y, place.z - center.z].map((way, i) => Math.max(0, Math.abs(way) - [extent.x, extent.y, extent.z][i])));
}

/** What each kind leaves in the air. That of the warped one is a whole gust of wind. */
const SPRINKLES = ["minecraft:mycelium_dust_particle", "minecraft:villager_happy", "minecraft:wind_explosion_emitter", "minecraft:basic_flame_particle"];

/** @param {Dimension} dimension @param {Vector3} spot @param {number} kind */
function sprinkle(dimension, spot, kind) {
    const wind = KINDS[kind] === "warped";
    const [amount, wide] = wind ? [1, 0] : [12, 1.5];
    for (let i = 0; i < amount; i++) showParticle(dimension, SPRINKLES[kind], add(spot, { x: (Math.random() - 0.5) * wide, y: (Math.random() - 0.5) * wide, z: (Math.random() - 0.5) * wide }));
    if (wind) playSound(dimension, "breeze_wind_charge.burst", spot, { volume: 1, pitch: 0.8 });
}

/** @param {Lord} lord @param {number} kind @param {Entity} victim @param {Set<string>} blown */
function infect(lord, kind, victim, blown) {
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
            blowAway(lord, victim, blown);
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

/** Pushes him straight back from the Shroomlord, once for all spores that were shot together. @param {Lord} lord @param {Entity} victim @param {Set<string>} blown */
function blowAway(lord, victim, blown) {
    if (isBoss(victim) || blown.has(victim.id)) return;
    blown.add(victim.id);
    const from = lord.entity.location;
    const mount = victim.getComponent("minecraft:riding")?.entityRidingOn;
    mount?.getComponent("minecraft:rideable")?.ejectRider(victim);
    const part = 1 - steadinessOf(victim);
    push(victim, { x: 0, z: 0 }, LIFT * part);
    system.runTimeout(() => {
        if (!victim.isValid || !isAlive(victim)) return;
        const x = victim.location.x - from.x, z = victim.location.z - from.z, far = Math.max(Math.hypot(x, z), 0.01);
        // The game gives 0.4 blocks per tick for each 1 of it, and looks how heavy somebody is.
        const speed = PUSH / 0.4 * part;
        gust(victim.dimension, victim.location, { x: x / far, z: z / far });
        push(victim, { x: x / far * speed, z: z / far * speed }, LIFT * part);
    }, mount ? DISMOUNT_TICKS : WIND_TICKS);
}

/** @param {Entity} victim @param {{x: number, z: number}} way @param {number} up */
function push(victim, way, up) {
    try {
        victim.clearVelocity();
        victim.applyKnockback(way, up);
    } catch { /* nothing moves it */ }
}

/** Where a shot has to go so that its arc ends at a place. @param {Vector3} from @param {Vector3} to */
export function aim(from, to) {
    const time = distance(from, to) / SPEED;
    return add(minus(to, from), { x: 0, y: 0.5 * WEIGHT * time * time, z: 0 });
}
