/** Ore jocks smash both fists down, which sounds and pushes like an iron golem, and their stone is as good as some armor. */
import { Difficulty, EntityDamageCause, world } from "@minecraft/server";
import { changeDamage } from "../lib/hits.js";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { minus } from "../lib/vectors.js";

const JOCKS = ["quality_of_life:ore_jock", "quality_of_life:nether_ore_jock"];
const ARMOR = 4;
/** How fast somebody flies away who was hit, in blocks per tick. The game gives 0.4 for each 1 of its knockback. */
const PUSH = 0.7 / 0.4, LIFT = 0.4;
/** What armor helps against. */
const { anvil, blockExplosion, campfire, contact, entityAttack, entityExplosion, fallingBlock, fire, fireworks, lava, lightning, maceSmash, magma, projectile, ramAttack, soulCampfire, stalactite, thorns } = EntityDamageCause;
const allowedDamageCauses = [anvil, blockExplosion, campfire, contact, entityAttack, entityExplosion, fallingBlock, fire, fireworks, lava, lightning, maceSmash, magma, projectile, ramAttack, soulCampfire, stalactite, thorns];

for (const type of JOCKS) world.beforeEvents.entityHurt.subscribe((event) => {
    changeDamage(event, (damage) => damage * (1 - Math.min(Math.max(ARMOR - damage / 2, ARMOR * 0.2), 20) / 25));
}, { entityFilter: { type }, allowedDamageCauses });

world.afterEvents.entityHitEntity.subscribe(({ damagingEntity }) => {
    if (damagingEntity.isValid) playSound(damagingEntity.dimension, "mob.irongolem.throw", damagingEntity.location, { pitch: 0.7 });
}, { entityTypes: JOCKS });

world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { cause, damagingEntity } }) => {
    if (cause !== entityAttack || !damagingEntity?.isValid || !JOCKS.includes(damagingEntity.typeId) || !hurtEntity.isValid) return;
    const way = minus(hurtEntity.location, damagingEntity.location);
    const far = Math.hypot(way.x, way.z) || 1;
    // Instead of the push of a normal hit.
    hurtEntity.clearVelocity();
    hurtEntity.applyKnockback({ x: way.x / far * PUSH, z: way.z / far * PUSH }, LIFT);
});

every(20, () => {
    if (world.getDifficulty() === Difficulty.Peaceful) for (const id of ["overworld", "nether", "the_end"]) world.getDimension(id).getEntities({ families: ["ore_jock"] }).forEach((jock) => jock.remove());
});
