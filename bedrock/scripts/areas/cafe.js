// The cafe and its barista.
import { system, world } from "@minecraft/server";
import { BARISTA, LOOK_EVERY, lookAfterAll } from "../cafe/barista.js";
import { EMPTY, forgetBucket, pickUp, putDown } from "../cafe/bucket.js";
import { open } from "../cafe/opening.js";
import { every } from "../lib/ticks.js";
import { userOn } from "../lib/who.js";
import "../cafe/way.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:barista_post", { onTick: ({ block }) => open(block) });
    itemComponentRegistry.registerCustomComponent("quality_of_life:barista_bucket", {
        onUseOn: ({ block, blockFace, source }) => {
            const player = world.getAllPlayers().find((one) => one.id === source?.id);
            if (player) putDown(player, block, blockFace);
        },
    });
});

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity }) => {
    const player = userOn(entity, [EMPTY]);
    if (player) pickUp(player, entity);
}, { entityTypes: [BARISTA], eventTypes: ["quality_of_life:into_bucket"] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => forgetBucket(playerId));
every(LOOK_EVERY, lookAfterAll);
