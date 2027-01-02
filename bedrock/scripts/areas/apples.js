// Apples of purest iron.
import { system, world } from "@minecraft/server";
import "../apples/feeding.js";
import { GIFTS } from "../apples/kinds.js";
import "../apples/loot.js";
import { dropSilver, endSilver, giveSilver, leave, saveSilver, useSilver } from "../apples/silver.js";
import { everyPlayer } from "../lib/ticks.js";
import "../apples/hooks.js";

/** @typedef {import("@minecraft/server").Player} Player */

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:purest_iron_apple", {
        onConsume: ({ itemStack, source }) => {
            // Somebody can be gone in the moment in which the apple is eaten
            if (!source?.isValid) return;
            const gifts = GIFTS.get(itemStack.typeId), player = world.getAllPlayers().find(({ id }) => id === source.id);
            for (const { effect, level, seconds } of gifts?.effects ?? []) source.addEffect(effect, seconds * 20, { amplifier: level });
            if (gifts && player) giveSilver(player, gifts.silver);
        },
    });
});

everyPlayer(1, useSilver);
everyPlayer(20, saveSilver);
world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === "minecraft:milk_bucket" && source?.isValid) endSilver(source);
});
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid) dropSilver(/** @type {Player} */ (deadEntity));
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => leave(playerId));
