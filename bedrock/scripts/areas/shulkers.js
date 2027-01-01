// Shulkers drop cartridges. With a wind charge they become bullets that players can throw.
import { world } from "@minecraft/server";
import { drop } from "../lib/items.js";
import "../shulkers/bullet.js";

// Their own drops stay as they are, also when another pack has changed them.
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid && world.gameRules.doMobLoot) drop(deadEntity.dimension, deadEntity.location, "quality_of_life:shulker_cartridge", 1 + Math.floor(Math.random() * 2));
}, { entityTypes: ["minecraft:shulker"] });
