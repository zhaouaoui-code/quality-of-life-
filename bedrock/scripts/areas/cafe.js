// The cafe and its barista.
import { system, world } from "@minecraft/server";
import { LOOK_EVERY, lookAfterAll } from "../cafe/barista.js";
import { forgetBucket, pickUp, picksUp, putDown } from "../cafe/bucket.js";
import { every } from "../lib/ticks.js";
import "../cafe/way.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:barista_post", {
        onTick: ({ block }) => {
            const { dimension, location } = block;
            block.setType("minecraft:air");
            const barista = dimension.spawnEntity("quality_of_life:barista", block.bottomCenter());
            console.info(`[TEST] note POST ${JSON.stringify(location)} ${JSON.stringify(barista.location)}`);
        },
    });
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
world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity, eventId }) => {
    if (eventId === "quality_of_life:into_bucket") console.info(`[TEST] note EVENT into bucket ${entity.typeId}`);
});
