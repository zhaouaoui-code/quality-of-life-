// Goats that were tamed with coffee berries. Their behaviour does most of it: they follow their owner, and attack who attacks.
import { system, world } from "@minecraft/server";
import "../goats/ramming.js";
import { showMessage } from "../lib/bar.js";
import { showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";

/** What the owner reads when a goat was told something. @type {Record<string, string>} */
const ANSWERS = { "quality_of_life:goat_told_to_stay": "entity.quality_of_life.goat.stays", "quality_of_life:goat_told_to_follow": "entity.quality_of_life.goat.follows" };
const HEARTS = 5;

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity, eventId }) => {
    if (!entity.isValid) return;
    const owner = entity.getComponent("minecraft:is_tamed")?.tamedToPlayer;
    if (owner) showMessage(owner, { translate: ANSWERS[eventId] });
    if (TESTING) system.sendScriptEvent("quality_of_life_test:goats", JSON.stringify({ goat: entity.id, says: ANSWERS[eventId], to: owner?.id }));
}, { entityTypes: ["minecraft:goat"], eventTypes: Object.keys(ANSWERS) });

world.afterEvents.entityHeal.subscribe(({ healedEntity: goat, healing }) => {
    if (!goat.isValid || goat.typeId !== "minecraft:goat" || !goat.hasComponent("minecraft:is_tamed")) return;
    const { center, extent } = goat.getAABB(), around = (/** @type {number} */ size) => (Math.random() * 2 - 1) * (size + 0.2);
    for (let i = 0; i < HEARTS; i++) showParticle(goat.dimension, "minecraft:heart_particle", { x: center.x + around(extent.x), y: center.y + around(extent.y) + 0.4, z: center.z + around(extent.z) });
    if (TESTING) system.sendScriptEvent("quality_of_life_test:goats", JSON.stringify({ goat: goat.id, healing }));
});
