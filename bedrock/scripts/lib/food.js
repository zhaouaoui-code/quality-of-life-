// What somebody has to eat besides their own food. Coffee and silver drumsticks lend them enough to sprint with an empty stomach.

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {"exhaustion" | "saturation" | "hunger"} Need */
/** @typedef {{lasts: (player: Player) => boolean, points?: (player: Player) => number}} Help Something that lends food. lasts: whether it does so right now. points: how much can be used up before the own food. */

/** How much hunger somebody has only been lent. */
const LENT = "quality_of_life:coffee_rush_lent";
/** The game only lets people sprint who have more than 6 points of food. */
const ENOUGH = 7;
/** @type {Help[]} */
const helps = [];
/** @param {Help} help */
export const addHelp = (help) => void helps.push(help);

/** @param {Player} player @param {Need} need */
export const needOf = (player, need) => player.getComponent(`minecraft:player.${need}`);
/** @param {Player} player @param {Need} need @param {number} value */
export function setNeed(player, need, value) {
    const attribute = needOf(player, need);
    attribute?.setCurrentValue(Math.max(attribute.effectiveMin, Math.min(value, attribute.effectiveMax)));
}

/** @param {Player} player */
export function lentTo(player) {
    const lent = player.getDynamicProperty(LENT);
    return typeof lent === "number" ? lent : 0;
}

/** What somebody has eaten, without what they were lent. @param {Player} player */
export const ownFood = (player) => (needOf(player, "hunger")?.currentValue ?? 0) - lentTo(player);
/** All that somebody can use up. @param {Player} player */
export const foodOf = (player) => ownFood(player) + helps.reduce((sum, { points }) => sum + (points?.(player) ?? 0), 0);

/** Whoever is too hungry to sprint is lent enough food for it, until they eat. @param {Player} player */
export function lend(player) {
    const shown = needOf(player, "hunger")?.currentValue ?? 0, lent = lentTo(player), own = Math.max(shown - lent, 0);
    if (!lent && shown >= ENOUGH) return;
    const wanted = Math.max(own, ENOUGH);
    if (wanted !== shown) setNeed(player, "hunger", wanted);
    if (wanted - own !== lent) player.setDynamicProperty(LENT, wanted - own || undefined);
}

/** Called when something that lends food is over. @param {Player} player */
export function takeBack(player) {
    const lent = lentTo(player);
    if (!lent || helps.some(({ lasts }) => lasts(player))) return;
    setNeed(player, "hunger", ownFood(player));
    forgetLent(player);
}

/** Whoever starts anew gets a full stomach from the game. @param {Player} player */
export const forgetLent = (player) => player.setDynamicProperty(LENT, undefined);
