// Lets the tests see and do what they can't from outside.
import { system, world } from "@minecraft/server";
import { lentTo } from "../lib/food.js";
import { worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { click, screens } from "./feeding.js";
import { open } from "./loot.js";
import { giveSilver, leave, lookAt, shorten } from "./silver.js";

if (TESTING) {
    /** Players who count as somebody with a touch screen. @type {Set<string>} */
    const touching = new Set();
    screens.isTouch = (player) => touching.has(player.name);
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:apples_")) return;
        const { amount, number, player: name, points, left, mob } = JSON.parse(message), player = world.getAllPlayers().find((one) => one.name === name), target = /** @type {any} */ (mob && world.getEntity(mob));
        if (id.endsWith("_open")) open(target, target.id);
        if (!player) return;
        if (id.endsWith("_give")) giveSilver(player, points);
        if (id.endsWith("_shorten")) shorten(player, left);
        // As if they had left and come back
        if (id.endsWith("_forget")) leave(player.id);
        if (id.endsWith("_touch")) touching.add(name);
        // The game doesn't tell about the clicks of simulated players on somebody, nor that they open a minecart. amount: how many they held before that
        const stack = worn(player);
        if (stack && amount) stack.amount = amount;
        const isTaken = id.endsWith("_click") && target ? click(player, target, stack) : undefined;
        if (number !== undefined) system.sendScriptEvent("quality_of_life_test:apples", JSON.stringify({ number, isTaken, lent: lentTo(player), ...lookAt(player) }));
    });
}
