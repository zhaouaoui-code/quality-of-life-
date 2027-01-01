// What somebody does with an apple of purest iron who uses it on a mob: it heals weak zombie villagers, and horses eat it.
import { GameMode, InputMode, PlayerPermissionLevel, system, world } from "@minecraft/server";
import { isCreative, useUp, worn } from "../lib/items.js";
import { sees } from "../lib/places.js";
import { dot, eyes, minus, normalize } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { fallInLove, feed, isHungry, isReady } from "./horses.js";
import { APPLE, APPLES } from "./kinds.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").Player} Player */

const ZOMBIES = ["minecraft:zombie_villager_v2", "minecraft:zombie_villager"];
/** What the game gives horses so that they fall in love. */
const LOVE_FOOD = ["minecraft:golden_carrot", "minecraft:golden_apple", "minecraft:enchanted_golden_apple"];
/** How far somebody can reach, how near they have to be to a horse, and how far beside the middle of the screen a finger can be, as a cosine. */
const ARM = 5, BESIDE_HORSE = 3, ASIDE = 0.8;
/** The game can tell twice about one click: that somebody uses it on a mob, and that they use it at all. Both come within so many ticks. */
const ONE_CLICK = 4;
/** When somebody gave one away. @type {Map<string, number>} */
const given = new Map();
/** @type {{isTouch: (player: Player) => boolean}} */
export const screens = { isTouch: (player) => player.inputInfo.lastInputModeUsed === InputMode.Touch && !player.inputInfo.touchOnlyAffectsHotbar };

/** Whether a mob takes an apple. The enchanted one heals nobody, like the golden one. @param {Entity} mob @param {string} type */
const takes = (mob, type) => type === APPLE && isCurable(mob) || isHungry(mob);
/** @param {Entity} mob */
const isCurable = (mob) => ZOMBIES.includes(mob.typeId) && isAlive(mob) && mob.getEffect("weakness") !== undefined && !mob.hasComponent("minecraft:is_shaking");
/** @param {Player} player */
const mayFeed = (player) => player.getGameMode() !== GameMode.Spectator && player.playerPermissionLevel !== PlayerPermissionLevel.Visitor;

/** Called before the game does something with an item on a mob. Returns whether it may not do that, because the mob takes an apple. @param {Player} player @param {Entity} mob @param {ItemStack | undefined} stack */
export function click(player, mob, stack) {
    if (stack && LOVE_FOOD.includes(stack.typeId) && isReady(mob)) system.run(() => noteLove(player, mob, stack));
    if (!stack || !APPLES.includes(stack.typeId) || !mayFeed(player)) return false;
    if (wasGiven(player)) return true;
    // Whoever sneaks looks into the bags of a horse
    if (!takes(mob, stack.typeId) || player.isSneaking && !isCurable(mob)) return false;
    given.set(player.id, system.currentTick);
    system.run(() => giveTo(player, mob, stack.typeId));
    return true;
}
/** @param {Player} player */
const wasGiven = (player) => system.currentTick - (given.get(player.id) ?? -Infinity) <= ONE_CLICK;

/** @param {Player} player @param {Entity} mob @param {string} type */
function giveTo(player, mob, type) {
    if (!player.isValid || !mob.isValid || worn(player)?.typeId !== type || !takes(mob, type)) return;
    // The game does the rest, as after a golden apple
    if (isCurable(mob)) mob.triggerEvent("villager_converted");
    else feed(mob);
    useUp(player);
}

/** @param {Player} player @param {Entity} horse @param {ItemStack} before what they held */
function noteLove(player, horse, before) {
    const now = player.isValid && horse.isValid ? worn(player) : before;
    if (now?.amount !== before.amount || player.isValid && isCreative(player)) fallInLove(horse, true);
}

world.beforeEvents.playerInteractWithEntity.subscribe((event) => {
    if (!event.cancel && click(event.player, event.target, event.itemStack)) event.cancel = true;
});

/** On a touch screen the game only says that somebody uses an apple, and with a mouse it can say that as well. They don't eat it then. @param {Player} player @param {ItemStack} stack */
export function use(player, stack) {
    if (!APPLES.includes(stack.typeId) || !mayFeed(player)) return false;
    if (wasGiven(player)) return true;
    const mob = player.hasComponent("minecraft:riding") ? undefined : mobBefore(player, stack.typeId);
    return mob !== undefined && click(player, mob, stack);
}
world.beforeEvents.itemUse.subscribe((event) => {
    if (!event.cancel && use(event.source, event.itemStack)) event.cancel = true;
});

/** The mob that takes an apple and that somebody looks at, or a weak zombie villager that their finger may be on. Whoever has just got off a horse to fight wants to eat beside it. @param {Player} player @param {string} type */
function mobBefore(player, type) {
    const seen = player.getEntitiesFromViewDirection({ maxDistance: ARM }).find(({ entity, distance }) => takes(entity, type) && (isCurable(entity) || distance <= BESIDE_HORSE))?.entity;
    if (seen || type !== APPLE || !screens.isTouch(player)) return seen;
    const from = eyes(player), view = player.getViewDirection();
    return player.dimension.getEntities({ location: player.location, maxDistance: ARM, families: ["zombie"] }).filter(isCurable)
        .find((mob) => dot(normalize(minus(mob.getHeadLocation(), from)), view) > ASIDE && sees(player.dimension, from, mob.getHeadLocation()));
}

world.afterEvents.playerLeave.subscribe(({ playerId }) => void given.delete(playerId));
