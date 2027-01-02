import { system, world } from "@minecraft/server";
import { TESTING } from "../lib/testing.js";
import "../saplingers/feeding.js";
import { leaveTrunk, resume, wayAt } from "../saplingers/growing.js";
import { KINDS, isFirm } from "../saplingers/kinds.js";
import { planPlant } from "../saplingers/plan.js";
import { spawnNear } from "../saplingers/spawner.js";

world.afterEvents.worldLoad.subscribe(resume);
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn && player.isValid) leaveTrunk(player);
});

if (TESTING) {
    /** What the tests can ask for: a saplinger around a place, how long it takes to look for one, the same as after a restart or when a player joins, whether a block is in the way and whether a root can stand on it, and how long plans take. */
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:saplingers_")) return;
        const { dimension, at, name, expected, firm } = JSON.parse(message || "{}");
        if (id === "quality_of_life:saplingers_spawn") spawnNear(world.getDimension(dimension), at);
        else if (id === "quality_of_life:saplingers_search") {
            const start = Date.now();
            for (let i = 0; i < 100; i++) spawnNear(world.getDimension(dimension), at);
            console.info(`[TEST] note search: 100 times in ${name}, ${Date.now() - start} ms`);
        } else if (id === "quality_of_life:saplingers_restart") resume();
        else if (id === "quality_of_life:saplingers_join") for (const player of world.getPlayers({ name })) leaveTrunk(player);
        else if (id === "quality_of_life:saplingers_way") {
            const land = world.getDimension(dimension);
            const way = wayAt(land, at);
            if (way !== expected) console.info(`[TEST] FAIL way: ${land.getBlock(at)?.typeId} is ${way} instead of ${expected}`);
            if (isFirm(land, at) !== firm) console.info(`[TEST] FAIL way: ${land.getBlock(at)?.typeId} is ${firm ? "no" : "a"} place for a root`);
        } else if (id === "quality_of_life:saplingers_plan") {
            for (const kind of KINDS) {
                const work = planPlant(kind, world.getDimension(dimension), at);
                const times = [];
                for (let done = false; !done;) {
                    const start = Date.now();
                    done = work.next().done ?? true;
                    times.push(Date.now() - start);
                }
                console.info(`[TEST] note plan: ${kind.id} took ${times.reduce((sum, time) => sum + time, 0)} ms in ${times.length} steps, the longest ${Math.max(...times)} (step ${times.indexOf(Math.max(...times))})`);
            }
        }
    }, { namespaces: ["quality_of_life"] });
}
