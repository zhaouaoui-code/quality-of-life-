// Whoever uses a katana while there is one of the same kind in the other hand crosses them: two Slash Katanas to block, and two Dash Katanas to dash.
import { system, world } from "@minecraft/server";
import { screens } from "../coffee/panning.js";
import { worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { ownerOf } from "../lib/who.js";
import { cross, lookAt, resting, say } from "../katana/guard.js";
import { dash } from "../katana/dash.js";
import { isGuarding } from "../katana/guarding.js";
import { DASH_KATANA, hasPair, hasTwo, isKatana, KATANA } from "../katana/pattern.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{cancel: boolean, player: Player, itemStack?: import("@minecraft/server").ItemStack, target?: Entity}} Click */

/** Whoever just used a katana on a door, a chest or a villager doesn't want to cross them. Until when that counts, for each player. @type {Map<string, number>} */
const busy = new Map();
/** How long it counts, and how long a tap on something does on a touch screen, in ticks. */
const BUSY = 10, TAP = 3;
/** @param {Player} player */
const isBusy = (player) => (busy.get(player.id) ?? 0) > system.currentTick;
/** @param {Player} player @param {number} [ticks] */
const keepBusy = (player, ticks = BUSY) => void busy.set(player.id, system.currentTick + ticks);
world.afterEvents.playerLeave.subscribe(({ playerId }) => void busy.delete(playerId));

/** @param {Player} player */
function use(player) {
    if (!player.isValid || isBusy(player)) return;
    if (hasPair(player, KATANA)) cross(player);
    else if (hasPair(player, DASH_KATANA)) dash(player);
    // On a touch screen there is a button for it, no matter what the other hand holds
    else if (hasTwo(player) || screens.isTouch(player)) say(player, "same");
}

/** They trade, open, or take what somebody holds. */
const TAKERS = new Set([...["villager", "villager_v2", "wandering_trader", "npc", "allay", "armor_stand", "chest_minecart", "hopper_minecart", "command_block_minecart"].map((name) => `minecraft:${name}`), "quality_of_life:barista"]);
/** Whether a click on somebody does something by itself: one can also ride them, untie them, or they are somebody's pet. @param {Entity} target */
function takesClicks(target) {
    // Husks and spiders have seats too, but not for players
    const riders = target.getComponent("minecraft:rideable")?.getFamilyTypes();
    return TAKERS.has(target.typeId) || ownerOf(target) !== undefined || target.hasComponent("minecraft:is_tamed") || target.getComponent("minecraft:leashable")?.isLeashed === true
        || riders !== undefined && (!riders.length || riders.includes("player"));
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

/** @param {Click} event */
function touch(event) {
    if (isGuarding(event.player)) event.cancel = true;
    // Until it is clear that nothing else wants it
    else if (isKatana(event.itemStack)) keepBusy(event.player);
}
/** After everybody else. Whoever did something else with it has said no to the game, and then nobody is asked any more. @param {Click} event @param {boolean} isFirst */
function leave(event, isFirst) {
    const { cancel, itemStack, player, target } = event;
    if (cancel || !isKatana(itemStack) || target && takesClicks(target)) return;
    // A finger that misses an enemy taps on the ground. So only the button counts there, which comes without a block
    if (screens.isTouch(player)) return keepBusy(player, TAP);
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

// A test can't see what is above the hotbar, and asks how somebody is. It can also say how long somebody has to rest, make the add-on forget it as if they had left, or use a katana.
// The game doesn't tell about the clicks of simulated players on somebody, so a test does that too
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
