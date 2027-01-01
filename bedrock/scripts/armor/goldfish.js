import { showMessage } from "../lib/bar.js";

/** @typedef {import("@minecraft/server").Player} Player */

const LEFT = "quality_of_life:goldfish_speed";
const SECONDS = 60;

/** The effect of a goldfish. It only counts down while its player is here. @param {Player} player @param {boolean} hasArmor */
export function eatGoldfish(player, hasArmor) {
    player.setDynamicProperty(LEFT, SECONDS);
    showMessage(player, { translate: `quality_of_life.goldfish.${hasArmor ? "works" : "needs_armor"}` });
}

/** @param {Player} player */
export const endGoldfish = (player) => player.setDynamicProperty(LEFT, undefined);

/** @param {Player} player */
export const hasGoldfish = (player) => player.getDynamicProperty(LEFT) !== undefined;

/** Called every second. @param {Player} player */
export function countGoldfish(player) {
    const left = player.getDynamicProperty(LEFT);
    if (typeof left !== "number") return;
    player.setDynamicProperty(LEFT, left > 1 ? left - 1 : undefined);
}
