import { system, world } from "@minecraft/server";
import { TESTING } from "../lib/testing.js";
import { planFor } from "../saplingers/feeding.js";
import { leaveTrunk, resume } from "../saplingers/growing.js";
import { KINDS } from "../saplingers/kinds.js";
import { spawnNear } from "../saplingers/spawner.js";

world.afterEvents.worldLoad.subscribe(resume);
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn) leaveTrunk(player);
});

if (TESTING) {
    /** What the tests can ask for: a saplinger around a place, the same as after a restart, and how long a plan takes. */
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        const { dimension, at } = JSON.parse(message || "{}");
        if (id === "quality_of_life:saplingers_spawn") spawnNear(world.getDimension(dimension), at);
        else if (id === "quality_of_life:saplingers_restart") resume();
        else if (id === "quality_of_life:saplingers_plan") {
            const start = system.currentTick;
            for (const kind of KINDS) planFor(kind, world.getDimension(dimension), at).then((plan) => console.info(`[TEST] note plan: ${kind.id} ${plan?.cells.length} blocks after ${system.currentTick - start} ticks`));
        }
    }, { namespaces: ["quality_of_life"] });
}
