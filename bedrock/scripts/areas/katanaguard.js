// Whoever uses a katana while there is another one in the other hand crosses them: a Slash Katana to block, and a Dash Katana to dash.
import { system, world } from "@minecraft/server";
import { screens } from "../coffee/panning.js";
import { worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { cross, lookAt, resting, say } from "../katana/guard.js";
import { dash } from "../katana/dash.js";
import { isGuarding } from "../katana/guarding.js";
import { DASH_KATANA, hasTwo, isKatana, KATANA } from "../katana/pattern.js";

/** @typedef {import("@minecraft/server").Player} Player */

/** Whoever just used a katana on a door, a chest or a villager doesn't want to cross them. Until when that counts, for each player. @type {Map<string, number>} */
const busy = new Map();
const BUSY = 10;
/** @param {Player} player */
const isBusy = (player) => (busy.get(player.id) ?? 0) > system.currentTick;
/** @param {Player} player */
const keepBusy = (player) => void busy.set(player.id, system.currentTick + BUSY);
world.afterEvents.playerLeave.subscribe(({ playerId }) => void busy.delete(playerId));

/** @param {Player} player */
function use(player) {
    if (!player.isValid || isBusy(player)) return;
    // The one in the main hand decides
    if (hasTwo(player)) (worn(player)?.typeId === DASH_KATANA ? dash : cross)(player);
    // On a touch screen there is a button for it, no matter what the other hand holds
    else if (screens.isTouch(player)) say(player, "one");
}

// Whoever blocks or dashes can't do anything else. This comes before everything else that looks at it
world.beforeEvents.itemUse.subscribe((event) => {
    const { itemStack, source: player } = event;
    if (isGuarding(player)) event.cancel = true;
    else if (isKatana(itemStack)) system.run(() => use(player));
});
world.beforeEvents.playerBreakBlock.subscribe((event) => {
    if (isGuarding(event.player)) event.cancel = true;
});

/** @param {{cancel: boolean, player: Player, itemStack?: import("@minecraft/server").ItemStack}} event */
function touch(event) {
    if (isGuarding(event.player)) event.cancel = true;
    // Until it is clear that nothing else wants it
    else if (isKatana(event.itemStack)) keepBusy(event.player);
}
/** After everybody else. Whoever did something else with it has said no to the game, and then nobody is asked any more. @param {{cancel: boolean, player: Player, itemStack?: import("@minecraft/server").ItemStack}} event @param {boolean} isFirst */
function leave(event, isFirst) {
    const { cancel, itemStack, player } = event;
    if (cancel || !isKatana(itemStack)) return;
    busy.delete(player.id);
    // The game only tells afterwards whether a door or a villager used it
    if (isFirst) system.runTimeout(() => use(player), 1);
}
world.beforeEvents.playerInteractWithBlock.subscribe(touch);
world.beforeEvents.playerInteractWithEntity.subscribe(touch);
system.run(() => {
    world.beforeEvents.playerInteractWithBlock.subscribe((event) => leave(event, event.isFirstEvent));
    world.beforeEvents.playerInteractWithEntity.subscribe((event) => leave(event, true));
});
world.afterEvents.playerInteractWithBlock.subscribe(({ player }) => keepBusy(player));
world.afterEvents.playerInteractWithEntity.subscribe(({ player }) => keepBusy(player));

// A test can't see what is above the hotbar, and asks how somebody is. It can also say how long somebody has to rest, make the add-on forget it as if they had left, or use a katana
if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message, sourceEntity }) => {
    const player = /** @type {Player | undefined} */ (sourceEntity);
    if (id === "quality_of_life:guard_look" && player) system.sendScriptEvent("quality_of_life_test:guard", JSON.stringify({ player: player.id, ...lookAt(player) }));
    if (id === "quality_of_life:guard_rest" && player) resting.begin(player, Number(message));
    if (id === "quality_of_life:guard_forget" && player) resting.forget(player);
    if (id === "quality_of_life:guard_use" && player) use(player);
    if (id === "quality_of_life:guard_click" && player) {
        const click = { cancel: false, player, itemStack: worn(player), target: world.getEntity(message) };
        touch(click);
        leave(click, true);
    }
});
