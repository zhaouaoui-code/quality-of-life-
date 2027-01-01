// Silver hunger: whoever eats an apple of purest iron gets silver drumsticks, which are to hunger what the yellow hearts of a golden apple are to health.
// Whatever makes them hungry takes the silver ones first. Until these are gone, their saturation and their food stay as they are, and they can sprint and use katanas with an empty stomach.
import { Difficulty, GameMode, world } from "@minecraft/server";
import { addRow, showAgain } from "../lib/bar.js";
import { addHelp, forgetLent, lend, needOf, ownFood, setNeed, takeBack } from "../lib/food.js";
import { isAlive } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{most: number, left: number}} Meal An apple that somebody ate. most: how many points it can give, two for each drumstick. left: for how many more ticks. */
/** @typedef {{points: number, meals: Meal[]}} Silver */

/** So long it lasts, in ticks. */
const LASTS = 2400;
const SILVER = "quality_of_life:silver_hunger";
/** What the signs in the font are (gen/apples.py): a whole drumstick, and half of one. */
const WHOLE = "\uF600", HALF = "\uF601";

/** What everybody has who is here. @type {Map<string, Silver | undefined>} */
const silvers = new Map();
/** How much food of their own they had a tick ago. @type {Map<string, {saturation: number, food: number}>} */
const before = new Map();

/** @param {Player} player */
function silverOf(player) {
    if (!silvers.has(player.id)) {
        const saved = player.getDynamicProperty(SILVER);
        silvers.set(player.id, typeof saved === "string" ? JSON.parse(saved) : undefined);
    }
    return silvers.get(player.id);
}
/** @param {Player} player */
export const pointsOf = (player) => silverOf(player)?.points ?? 0;
addHelp({ lasts: (player) => pointsOf(player) > 0, points: pointsOf });

/** @param {Player} player @param {Silver | undefined} silver */
function keep(player, silver) {
    silvers.set(player.id, silver);
    player.setDynamicProperty(SILVER, silver && JSON.stringify(silver));
}

/** It doesn't add up. Whoever has more than that already keeps it for as long as it lasts, and this apple counts after that. @param {Player} player @param {number} points */
export function giveSilver(player, points) {
    const silver = silverOf(player) ?? { points: 0, meals: [] };
    keep(player, { points: Math.max(silver.points, points), meals: [...silver.meals.filter(({ most }) => most > points), { most: points, left: LASTS }] });
    before.delete(player.id);
    lend(player);
    showAgain(player);
}

/** @param {Player} player */
export function endSilver(player) {
    if (!silverOf(player)) return;
    forgetSilver(player);
    takeBack(player);
    showAgain(player);
}

/** Whoever starts anew gets a full stomach from the game. @param {Player} player */
export function dropSilver(player) {
    if (!silverOf(player)) return;
    forgetSilver(player);
    forgetLent(player);
}

/** @param {Player} player */
function forgetSilver(player) {
    keep(player, undefined);
    before.delete(player.id);
}

/** How somebody is, for tests. @param {Player} player */
export const lookAt = (player) => ({ ...silverOf(player), row: rowOf(player) });
/** Lets less time be left, for tests. @param {Player} player @param {number} left */
export function shorten(player, left) {
    for (const meal of silverOf(player)?.meals ?? []) meal.left = Math.min(meal.left, left);
}

/** It only counts down while the player is here. @param {string} playerId */
export function leave(playerId) {
    silvers.delete(playerId);
    before.delete(playerId);
}

/** Called in every tick. @param {Player} player */
export function useSilver(player) {
    const silver = silverOf(player);
    if (!silver || !isAlive(player)) return;
    for (const meal of silver.meals) meal.left--;
    const meals = silver.meals.filter(({ left }) => left > 0), lost = takeFirst(player, silver.points);
    const points = Math.min(silver.points - lost, Math.max(...meals.map(({ most }) => most)));
    if (points <= 0) return endSilver(player);
    if (points !== silver.points || meals.length !== silver.meals.length) {
        keep(player, { points, meals });
        showAgain(player);
    }
    lend(player);
    before.set(player.id, { saturation: needOf(player, "saturation")?.currentValue ?? 0, food: ownFood(player) });
}

/** Gives back what the last tick took of saturation and food, as far as there is silver for it. Returns how much silver that costs. @param {Player} player @param {number} points */
function takeFirst(player, points) {
    const was = before.get(player.id), saturation = needOf(player, "saturation")?.currentValue ?? 0, food = ownFood(player);
    if (!was) return 0;
    // The game takes a point of saturation at a time, or what is left of it
    const saturated = was.saturation > saturation ? Math.max(Math.round(was.saturation - saturation), 1) : 0, eaten = Math.max(was.food - food, 0);
    const first = Math.min(saturated, points), second = Math.min(eaten, points - first);
    if (first) setNeed(player, "saturation", first === saturated ? was.saturation : saturation + first);
    if (second) setNeed(player, "hunger", (needOf(player, "hunger")?.currentValue ?? 0) + second);
    return world.getDifficulty() === Difficulty.Peaceful ? 0 : first + second;
}

/** Called every second, before the row fades away. @param {Player} player */
export function saveSilver(player) {
    const silver = silverOf(player);
    if (!silver) return;
    keep(player, silver);
    if (showsHunger(player)) showAgain(player);
}

/** @param {Player} player */
const showsHunger = (player) => player.getGameMode() !== GameMode.Creative && player.getGameMode() !== GameMode.Spectator;

/** As the game draws the normal ones: filled from the right. @param {Player} player */
export function rowOf(player) {
    const points = showsHunger(player) ? Math.ceil(pointsOf(player)) : 0;
    return HALF.repeat(points % 2) + WHOLE.repeat(Math.floor(points / 2));
}
addRow(rowOf);
