// Which of the normal ores a cave has at which height. Each is as common, compared to the others, as in the rock around.
import { ORES } from "./land.js";

/** @typedef {[number, number]} Range */
/** How many of 1000 blocks of rock are each ore in cherry groves that the game made, for every 16 blocks of height from 0 up. The last number also counts above that. And how many blocks a vein has in a cave, at least and at most. @type {Record<string, {amounts: number[], vein: Range}>} */
const COMMON = {
    coal: { amounts: [2, 4.3, 7, 9.7, 13.5, 16.2, 16.3, 14.1, 28.1, 33.3, 27.9, 24.3, 11], vein: [3, 7] },
    copper: { amounts: [4.6, 8.9, 13.7, 11.5, 6.6, 3.4, 1.3, 0], vein: [3, 7] },
    iron: { amounts: [8.1, 6.1, 3.3, 0.9, 0.3, 1.2, 3.1, 5.1, 7.5, 8.8, 11.4, 15.2], vein: [2, 6] },
    gold: { amounts: [0.7, 0.2, 0], vein: [2, 5] },
    redstone: { amounts: [0.7, 0], vein: [3, 6] },
    lapis: { amounts: [1.1, 0.7, 0.5, 0.5, 0], vein: [2, 5] },
    diamond: { amounts: [0.04, 0], vein: [1, 3] },
    emerald: { amounts: [0.02, 0.02, 0.03, 0.05, 0.12, 0.18, 0.24, 0.28, 0.35, 0.42, 0.37, 0.57, 0.84], vein: [1, 3] },
};
const BAND = 16;

/** An ore for this height, as its number in the list, and how many blocks of it. @param {import("./dice.js").Dice} dice @param {number} y @param {boolean} hasEmeralds they are only in mountains */
export function pickOre(dice, y, hasEmeralds) {
    const band = Math.max(0, Math.floor(y / BAND));
    // The more blocks a vein has, the fewer veins there are
    const chances = ORES.map((ore) => {
        const { amounts, vein } = COMMON[ore];
        return ore === "emerald" && !hasEmeralds ? 0 : (amounts[band] ?? amounts[amounts.length - 1]) / (vein[0] + vein[1]);
    });
    let rest = dice.roll() * chances.reduce((sum, chance) => sum + chance);
    const ore = Math.max(0, chances.findIndex((chance) => (rest -= chance) < 0));
    return { ore, count: dice.whole(...COMMON[ORES[ore]].vein) };
}
