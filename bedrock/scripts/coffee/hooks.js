// Lets the tests see what can't be seen from outside.
import { system, world } from "@minecraft/server";
import { worn } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { DEPOSITS, depositAt, findIn } from "./deposits.js";
import { METAL_PAN, metalIn } from "./metal.js";
import { read } from "./metalpan.js";
import { examine } from "./pan.js";
import { keep } from "./panning.js";
import { lentTo, secondsLeft, startRush } from "./rush.js";

/** What only the add-on knows about a block. @param {import("@minecraft/server").Block} block */
const lookAt = (block) => ({ deposit: depositAt(block)?.biome, ...(block.typeId === METAL_PAN ? { metal: read(block) } : examine(block)) });

/** Sifts many blocks at once, and counts the ones in which the same was found. @param {string} biome @param {number} times */
function tryOften(biome, times) {
    const deposit = DEPOSITS.find((one) => one.biome === biome), /** @type {Record<string, number>} */ counts = {};
    for (let i = 0; deposit && i < times; i++) {
        const found = findIn(deposit).join();
        counts[found] = (counts[found] ?? 0) + 1;
    }
    return counts;
}

if (TESTING) {
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:coffee_")) return;
        const { number, player: name, seconds, dimension, x, y, z, found, biome, times } = JSON.parse(message);
        const player = world.getAllPlayers().find((one) => one.name === name), block = dimension && blockAt(world.getDimension(dimension), { x, y, z });
        if (id.endsWith("_start") && player) startRush(player, seconds);
        if (id.endsWith("_find") && player) keep(player, found, player.location);
        if (!id.endsWith("_ask")) return;
        system.sendScriptEvent("quality_of_life_test:coffee", JSON.stringify({
            number, ...(block ? lookAt(block) : {}), ...(player ? { left: secondsLeft(player), lent: lentTo(player), carried: metalIn(worn(player)) } : {}), ...(biome ? { counts: tryOften(biome, times) } : {}),
        }));
    });
}
