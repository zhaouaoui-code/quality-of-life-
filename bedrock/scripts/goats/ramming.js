// What makes a ram of the attack of a tame goat: it lowers its head on the way, and whoever it hits flies far away.
import { system, world } from "@minecraft/server";
import { playSound } from "../lib/places.js";
import { isBoss } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const GOATS = { entityTypes: ["minecraft:goat"] };
/** How hard it throws somebody back, and how much of that a young one can do. Who is in the air already needs less to fly as far. */
const FORCE = 3.6, IN_AIR = 0.55, LIFT = 0.4, YOUNG = 0.5;
/** A ram dazes creepers for this many ticks, so that they aren't back before the goat can ram again. */
const DAZED = 80;
const SCREAMER = 1;

/** @param {Entity} goat @param {"prepare_ram" | "ram_impact"} sound */
function cry(goat, sound) {
    const screams = goat.getComponent("minecraft:variant")?.value === SCREAMER;
    playSound(goat.dimension, `mob.goat.${sound}${screams ? ".screamer" : ""}`, goat.location);
}
/** @param {Entity} goat @param {"lower_head" | "raise_head"} what */
const move = (goat, what) => goat.playAnimation(`animation.quality_of_life.goat.${what}`, { controller: "quality_of_life.goat", blendOutTime: 0.1 });

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity: goat, eventId }) => {
    if (!goat.isValid) return;
    const lowers = eventId === "quality_of_life:goat_lowers_head";
    move(goat, lowers ? "lower_head" : "raise_head");
    if (lowers) cry(goat, "prepare_ram");
}, { ...GOATS, eventTypes: ["quality_of_life:goat_lowers_head", "quality_of_life:goat_raises_head", "quality_of_life:goat_stops_running"] });

/** Where somebody flies who is hit: away from the goat, but past its owner. @param {Entity} goat @param {Entity} enemy */
function away(goat, enemy) {
    const { x, z } = flat(enemy.location, goat.location);
    const owner = goat.getComponent("minecraft:is_tamed")?.tamedToPlayer;
    if (!owner?.isValid || owner.dimension.id !== enemy.dimension.id) return { x, z };
    const to = flat(owner.location, enemy.location), towards = x * to.x + z * to.z;
    if (towards <= 0) return { x, z };
    const past = { x: x - to.x * towards, z: z - to.z * towards }, size = Math.hypot(past.x, past.z);
    return size < 0.1 ? { x: -to.z, z: to.x } : { x: past.x / size, z: past.z / size };
}
/** The way from one place to another, one block long. @param {Vector3} to @param {Vector3} from */
function flat(to, from) {
    const x = to.x - from.x, z = to.z - from.z, size = Math.hypot(x, z) || 1;
    return { x: x / size, z: z / size };
}

world.afterEvents.entityHitEntity.subscribe(({ damagingEntity: goat, hitEntity: enemy }) => {
    if (!goat.isValid || !goat.hasComponent("minecraft:is_tamed")) return;
    move(goat, "raise_head");
    cry(goat, "ram_impact");
    if (!enemy.isValid || isBoss(enemy)) return;
    if (enemy.typeId === "minecraft:creeper") {
        enemy.triggerEvent("minecraft:stop_exploding");
        enemy.addEffect("slowness", DAZED, { amplifier: 3, showParticles: false });
    }
    const { x, z } = away(goat, enemy), force = FORCE * (goat.hasComponent("minecraft:is_baby") ? YOUNG : 1);
    // The game pushes them too, but not when somebody else hit them right before. Later that push can be taken back, so that they always fly as far
    system.run(() => {
        if (!enemy.isValid) return;
        const speed = enemy.isOnGround ? force : force * IN_AIR;
        enemy.clearVelocity();
        enemy.applyKnockback({ x: x * speed, z: z * speed }, LIFT);
    });
}, GOATS);
