import { EntityInitializationCause, world } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import "../gremlins/hooks.js";
import "../gremlins/jocks.js";
import "../gremlins/light.js";
import "../gremlins/spawner.js";

const DEEPSLATE = "quality_of_life:deepslate";
const DARK = new Set(["minecraft:deepslate", "minecraft:tuff", "quality_of_life:ferrite", "quality_of_life:iron_ferrite", "quality_of_life:thermite"]);

// Those from the Overworld are made of what they came out of, and stay like that.
world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
    if (cause === EntityInitializationCause.Loaded || !entity.isValid || !entity.typeId.startsWith("quality_of_life:") || entity.getProperty(DEEPSLATE) === undefined) return;
    const { x, y, z } = entity.location;
    const below = blockAt(entity.dimension, { x, y: y - 0.5, z });
    if (below && DARK.has(below.typeId)) entity.setProperty(DEEPSLATE, true);
});
