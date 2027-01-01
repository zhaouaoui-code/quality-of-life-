// The small angry mushlings that the Shroomlord calls. They grow out of the ground, go after players, and wither after half a minute, or as soon as he is gone.
import { Difficulty, world } from "@minecraft/server";
import { steady } from "../armor/protection.js";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { KINDS, SPORE_COLORS, bits, cloud, groundOf, poof } from "./clouds.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** In ticks: how long it takes to grow out of the ground, when it begins to wither, and how long that takes. */
const GROWTH_TICKS = 16;
const LIFETIME = 600;
const WITHER_TICKS = 20;
/** How much of the push of a bite is left. */
const PUSH = 0.5;

/** @type {Map<string, {entity: Entity, kind: number, age: number, isWanted: () => boolean}>} */
const mushlings = new Map();
/** @param {string} type */
const kindOf = (type) => KINDS.findIndex((kind) => type === `quality_of_life:angry_${kind}_mushling`);

/**
 * Lets one grow out of the ground.
 * @param {Dimension} dimension @param {Vector3} place @param {number} kind @param {number} yaw
 * @param {() => boolean} isWanted whether whoever called it is still there and has not called others. Otherwise it withers
 * @returns {string} its id
 */
export function grow(dimension, place, kind, yaw, isWanted) {
    const entity = dimension.spawnEntity(`quality_of_life:angry_${KINDS[kind]}_mushling`, place, { initialRotation: yaw });
    mushlings.set(entity.id, { entity, kind, age: 0, isWanted });
    playSound(dimension, "dig.fungus", place, { volume: 1, pitch: 0.6 });
    return entity.id;
}

/** Whether one of these is still alive. @param {string[]} ids */
export const isAnyLeft = (ids) => ids.some((id) => mushlings.get(id)?.entity.isValid);

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid || mushlings.has(entity.id)) return;
    const kind = kindOf(entity.typeId);
    // Whoever comes from a command belongs to nobody.
    if (kind >= 0) mushlings.set(entity.id, { entity, kind, age: 0, isWanted: () => true });
});

/** Its time also runs out while this part of the world is put away. @param {Entity} entity */
function meet(entity) {
    const kind = kindOf(entity.typeId);
    if (kind >= 0 && !mushlings.has(entity.id)) mushlings.set(entity.id, { entity, kind, age: LIFETIME - 1, isWanted: () => true });
}
world.afterEvents.entityLoad.subscribe(({ entity }) => meet(entity));

// Because there are several of them, each one only gives a small push.
world.afterEvents.entityHurt.subscribe(({ damageSource: { damagingEntity }, hurtEntity }) => {
    if (damagingEntity?.isValid && hurtEntity.isValid && kindOf(damagingEntity.typeId) >= 0) steady(hurtEntity, damagingEntity.location, 1 - PUSH);
}, { entityTypes: ["minecraft:player"] });

every(1, () => {
    if (!mushlings.size) return;
    const isPeaceful = world.getDifficulty() === Difficulty.Peaceful;
    for (const [id, mushling] of mushlings) {
        const { entity, kind } = mushling;
        if (!entity.isValid || (entity.getComponent("minecraft:health")?.currentValue ?? 0) <= 0) {
            mushlings.delete(id);
            continue;
        }
        const { dimension, location } = entity;
        mushling.age++;
        if (mushling.age < LIFETIME && (isPeaceful || !mushling.isWanted())) mushling.age = LIFETIME;
        if (mushling.age < GROWTH_TICKS && mushling.age % 2) bits(dimension, location, groundOf(dimension, location), { amount: 8, wide: 0.3, high: 0.05, up: 4 });
        if (mushling.age === GROWTH_TICKS) entity.triggerEvent("quality_of_life:wake_up");
        if (mushling.age === LIFETIME) entity.triggerEvent("quality_of_life:wither");
        if (mushling.age < LIFETIME) continue;
        if (mushling.age % 2) cloud(dimension, { ...location, y: location.y + 0.45 }, SPORE_COLORS[kind], { amount: 2, size: 1, wide: 0.3, high: 0.4 });
        if (mushling.age < LIFETIME + WITHER_TICKS) continue;
        mushlings.delete(id);
        poof(dimension, { ...location, y: location.y + 0.2 }, { amount: 8, wide: 0.2, high: 0.1, speed: 0.03 });
        playSound(dimension, "dig.fungus", location, { volume: 0.6, pitch: 0.7 });
        entity.remove();
    }
});

world.afterEvents.worldLoad.subscribe(() => {
    for (const id of ["overworld", "nether", "the_end"]) for (const entity of world.getDimension(id).getEntities({ families: ["angry_mushling"] })) meet(entity);
});
