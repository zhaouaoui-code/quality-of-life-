// What makes a ram of the attack of a tame goat: it lowers its head on the way, and whoever it hits flies far away.
import { world } from "@minecraft/server";
import { playSound } from "../lib/places.js";
import { isBoss } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */

const GOATS = { entityTypes: ["minecraft:goat"] };
/** How hard it throws somebody back, and how much of that a young one can do. */
const FORCE = 2.5, LIFT = 0.4, YOUNG = 0.4;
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
}, { ...GOATS, eventTypes: ["quality_of_life:goat_lowers_head", "quality_of_life:goat_raises_head"] });

world.afterEvents.entityHitEntity.subscribe(({ damagingEntity: goat, hitEntity: enemy }) => {
    if (!goat.isValid || !goat.hasComponent("minecraft:is_tamed")) return;
    move(goat, "raise_head");
    cry(goat, "ram_impact");
    if (!enemy.isValid || isBoss(enemy)) return;
    const x = enemy.location.x - goat.location.x, z = enemy.location.z - goat.location.z, far = Math.hypot(x, z) || 1;
    const force = FORCE * (goat.hasComponent("minecraft:is_baby") ? YOUNG : 1);
    enemy.applyKnockback({ x: x / far * force, z: z / far * force }, LIFT);
}, GOATS);
