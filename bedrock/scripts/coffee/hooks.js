// Lets the tests see what can't be seen from outside.
import { system, world } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { examine } from "./pan.js";
import { lentTo, secondsLeft, startRush } from "./rush.js";

if (TESTING) {
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:coffee_")) return;
        const { number, player: name, seconds, dimension, x, y, z } = JSON.parse(message);
        const player = world.getAllPlayers().find((one) => one.name === name), block = dimension && blockAt(world.getDimension(dimension), { x, y, z });
        if (id.endsWith("_start") && player) startRush(player, seconds);
        if (id.endsWith("_ask")) system.sendScriptEvent("quality_of_life_test:coffee", JSON.stringify({ number, ...(block ? examine(block) : {}), ...(player ? { left: secondsLeft(player), lent: lentTo(player) } : {}) }));
    });
}
