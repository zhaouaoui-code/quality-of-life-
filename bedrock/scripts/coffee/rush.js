// Coffee Rush: whoever drank coffee sprints without getting hungry from it, and also with an empty stomach.
import { playSound } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {"exhaustion" | "saturation" | "hunger"} Need */
/** @typedef {{exhaustion: number, saturation: number, hunger: number, sprints: boolean, isOnGround: boolean, at: import("@minecraft/server").Vector3}} State */

/** How many seconds are left, and how much hunger somebody has only been lent. */
const LEFT = "quality_of_life:coffee_rush", LENT = "quality_of_life:coffee_rush_lent";
/** What moving a block further costs while somebody sprints, with a little more because the game rounds. What a jump costs then. */
const PER_BLOCK = 0.105, JUMP = 0.2;
/** Nobody moves further in one tick without teleporting. */
const FASTEST = 2;
/** The game takes a point of food when somebody is this exhausted. */
const POINT = 4;
/** The game only lets people sprint who have more than 6 points of food. */
const ENOUGH = 7;
/** When to say how much is left: for so many seconds after drinking or joining, and for the last ones. */
const SHOWN = 3, LAST = 10;

/** What everybody with a rush was like in the last tick. @type {Map<string, State>} */
const states = new Map();
/** For how many more seconds somebody sees the time that is left. @type {Map<string, number>} */
const showing = new Map();

/** @param {Player} player */
export function secondsLeft(player) {
    const left = player.getDynamicProperty(LEFT);
    return typeof left === "number" ? left : 0;
}

/** @param {Player} player @param {Need} need */
const needOf = (player, need) => player.getComponent(`minecraft:player.${need}`);
/** @param {Player} player @param {Need} need @param {number} value */
function setNeed(player, need, value) {
    const attribute = needOf(player, need);
    attribute?.setCurrentValue(Math.max(attribute.effectiveMin, Math.min(value, attribute.effectiveMax)));
}

/** A longer one is never made shorter. @param {Player} player @param {number} seconds */
export function startRush(player, seconds) {
    player.setDynamicProperty(LEFT, Math.max(secondsLeft(player), seconds));
    showing.set(player.id, SHOWN);
    show(player);
}

/** @param {Player} player */
export function endRush(player) {
    if (!secondsLeft(player)) return;
    const lent = lentTo(player);
    if (lent) setNeed(player, "hunger", (needOf(player, "hunger")?.currentValue ?? 0) - lent);
    forgetRush(player);
}

/** Whoever starts anew gets a full stomach from the game. @param {Player} player */
export function forgetRush(player) {
    player.setDynamicProperty(LEFT, undefined);
    player.setDynamicProperty(LENT, undefined);
    leave(player.id);
}

/** It only counts down while the player is here. @param {string} playerId */
export function leave(playerId) {
    states.delete(playerId);
    showing.delete(playerId);
}

/** @param {Player} player */
export function welcome(player) {
    if (secondsLeft(player)) showing.set(player.id, SHOWN);
}

/** @param {Player} player */
function show(player) {
    const left = secondsLeft(player);
    player.onScreenDisplay.setActionBar({ translate: "quality_of_life.coffee_rush", with: [`${Math.floor(left / 60)}:${String(left % 60).padStart(2, "0")}`] });
}

/** Called every second. @param {Player} player */
export function countRush(player) {
    const left = secondsLeft(player);
    if (!left) return;
    if (left === 1) {
        endRush(player);
        player.onScreenDisplay.setActionBar({ translate: "quality_of_life.coffee_rush.over" });
        return playSound(player.dimension, "random.fizz", player.location, { volume: 0.2 });
    }
    player.setDynamicProperty(LEFT, left - 1);
    const shown = showing.get(player.id) ?? 0;
    if (shown || left - 1 <= LAST) show(player);
    if (shown > 1) showing.set(player.id, shown - 1);
    else showing.delete(player.id);
}

/** Called in every tick. @param {Player} player */
export function rush(player) {
    if (!secondsLeft(player) || (player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0) return;
    giveBack(player, states.get(player.id));
    lend(player);
    states.set(player.id, look(player));
}

/** @param {Player} player @returns {State} */
function look(player) {
    const [exhaustion, saturation, hunger] = /** @type {Need[]} */ (["exhaustion", "saturation", "hunger"]).map((need) => needOf(player, need)?.currentValue ?? 0);
    return { exhaustion, saturation, hunger, sprints: player.isSprinting || player.isSwimming, isOnGround: player.isOnGround, at: player.location };
}

/** Undoes what sprinting cost in the last tick, but nothing else. @param {Player} player @param {State | undefined} before */
function giveBack(player, before) {
    const now = look(player);
    if (!before || !(before.sprints || now.sprints)) return;
    // Too much of it turns into a point of food
    const turned = now.exhaustion < before.exhaustion, cost = now.exhaustion - before.exhaustion + (turned ? POINT : 0);
    const way = Math.hypot(now.at.x - before.at.x, now.at.y - before.at.y, now.at.z - before.at.z);
    const hasJumped = before.isOnGround && !now.isOnGround && now.at.y > before.at.y;
    const mine = Math.min(cost, Math.min(way, FASTEST) * PER_BLOCK + (hasJumped ? JUMP : 0));
    if (mine <= 0) return;
    const left = now.exhaustion - mine;
    setNeed(player, "exhaustion", left < 0 && turned ? left + POINT : left);
    if (left >= 0 || !turned) return;
    if (now.saturation < before.saturation) setNeed(player, "saturation", before.saturation);
    else if (now.hunger < before.hunger) setNeed(player, "hunger", before.hunger);
}

/** @param {Player} player */
export function lentTo(player) {
    const lent = player.getDynamicProperty(LENT);
    return typeof lent === "number" ? lent : 0;
}

/** Whoever is too hungry to sprint is lent enough food for it. It is taken back as soon as they eat, or when the rush ends. @param {Player} player */
function lend(player) {
    const shown = needOf(player, "hunger")?.currentValue ?? 0, lent = lentTo(player), own = Math.max(shown - lent, 0);
    if (!lent && shown >= ENOUGH) return;
    const wanted = Math.max(own, ENOUGH);
    if (wanted !== shown) setNeed(player, "hunger", wanted);
    if (wanted - own !== lent) player.setDynamicProperty(LENT, wanted - own || undefined);
}
