// Apples of purest iron.
import { system, world } from "@minecraft/server";
import "../apples/feeding.js";
import "../apples/loot.js";
import { dropSilver, endSilver, giveSilver, leave, saveSilver, useSilver } from "../apples/silver.js";
import { everyPlayer } from "../lib/ticks.js";
import "../apples/hooks.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{silver: number, effects: {effect: string, seconds: number, level: number}[]}} Gifts */

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:purest_iron_apple", {
        onConsume: ({ source }, { params }) => {
            const { effects, silver } = /** @type {Gifts} */ (params);
            for (const { effect, level, seconds } of effects) source.addEffect(effect, seconds * 20, { amplifier: level });
            const player = world.getAllPlayers().find(({ id }) => id === source.id);
            if (player) giveSilver(player, silver);
        },
    });
});

everyPlayer(1, useSilver);
everyPlayer(20, saveSilver);
world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === "minecraft:milk_bucket") endSilver(source);
});
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid) dropSilver(/** @type {Player} */ (deadEntity));
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => leave(playerId));
