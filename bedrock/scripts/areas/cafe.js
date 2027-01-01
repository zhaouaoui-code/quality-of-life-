// The cafe and its barista.
import { system, world } from "@minecraft/server";
import { LOOK_EVERY, lookAfterAll } from "../cafe/barista.js";
import { forgetBucket, pickUp, picksUp, putDown } from "../cafe/bucket.js";
import { every } from "../lib/ticks.js";
import "../cafe/way.js";

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:barista_bucket", {
        onUseOn: ({ block, blockFace, source }) => {
            const player = world.getAllPlayers().find((one) => one.id === source.id);
            if (player) putDown(player, block, blockFace);
        },
    });
});

// Before the game opens the trades
world.beforeEvents.playerInteractWithEntity.subscribe((event) => {
    const { itemStack, player, target } = event;
    if (event.cancel || !picksUp(player, target, itemStack)) return;
    event.cancel = true;
    system.run(() => player.isValid && target.isValid && pickUp(player, target));
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => forgetBucket(playerId));
every(LOOK_EVERY, lookAfterAll);
