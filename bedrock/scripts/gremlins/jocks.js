/** Ore jocks smash both fists down, which sounds and pushes like an iron golem, and their stone is as good as some armor. */
import { Difficulty, EntityDamageCause, system, world } from "@minecraft/server";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { minus } from "../lib/vectors.js";

const JOCKS = ["quality_of_life:ore_jock", "quality_of_life:nether_ore_jock"];
const ARMOR = 4;
/** What armor helps against. */
const { anvil, blockExplosion, campfire, contact, entityAttack, entityExplosion, fallingBlock, fire, fireworks, lava, lightning, maceSmash, magma, projectile, ramAttack, soulCampfire, stalactite, thorns } = EntityDamageCause;
const allowedDamageCauses = [anvil, blockExplosion, campfire, contact, entityAttack, entityExplosion, fallingBlock, fire, fireworks, lava, lightning, maceSmash, magma, projectile, ramAttack, soulCampfire, stalactite, thorns];

for (const type of JOCKS) world.beforeEvents.entityHurt.subscribe((event) => {
    event.damage *= 1 - Math.min(Math.max(ARMOR - event.damage / 2, ARMOR * 0.2), 20) / 25;
}, { entityFilter: { type }, allowedDamageCauses });

world.afterEvents.entityHitEntity.subscribe(({ damagingEntity }) => {
    playSound(damagingEntity.dimension, "mob.irongolem.throw", damagingEntity.location, { pitch: 0.7 });
}, { entityTypes: JOCKS });

world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { cause, damagingEntity } }) => {
    if (cause !== entityAttack || !damagingEntity?.isValid || !JOCKS.includes(damagingEntity.typeId) || !hurtEntity.isValid) return;
    const way = minus(hurtEntity.location, damagingEntity.location);
    const far = Math.hypot(way.x, way.z) || 1;
    system.run(() => {
        if (hurtEntity.isValid) hurtEntity.applyKnockback({ x: way.x / far * 0.5, z: way.z / far * 0.5 }, 0);
    });
});

every(20, () => {
    if (world.getDifficulty() === Difficulty.Peaceful) for (const id of ["overworld", "nether", "the_end"]) world.getDimension(id).getEntities({ families: ["ore_jock"] }).forEach((jock) => jock.remove());
});
