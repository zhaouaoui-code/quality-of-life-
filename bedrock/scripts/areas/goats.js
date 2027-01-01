// Goats that were tamed with coffee berries. Their behaviour does most of it: they follow their owner, and ram whoever attacks.
import { world } from "@minecraft/server";

/** What the owner reads when a goat was told something. @type {Record<string, string>} */
const ANSWERS = { "quality_of_life:goat_stays": "Goat stays", "quality_of_life:goat_follows": "Goat follows you" };

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity, eventId }) => {
    entity.getComponent("minecraft:is_tamed")?.tamedToPlayer?.onScreenDisplay.setActionBar(ANSWERS[eventId]);
}, { entityTypes: ["minecraft:goat"], eventTypes: Object.keys(ANSWERS) });
