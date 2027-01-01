// Which of the normal ores a cave has at which height. Each is about as common as in the rock of the normal game there.
import { ORES } from "./land.js";

/** How often the game puts an ore into a chunk, from which height to which, whether most of it lies in the middle between them, and about how many blocks it is each time. @type {[ore: string, times: number, from: number, to: number, isPeaked: boolean, blocks: number][]} */
const RULES = [
    ["coal", 30, 136, 320, false, 17], ["coal", 20, 0, 192, true, 17], ["copper", 16, -16, 112, true, 10],
    ["iron", 90, 80, 384, true, 9], ["iron", 10, -24, 56, true, 9], ["iron", 10, -64, 72, false, 4],
    ["gold", 4, -64, 32, true, 9], ["redstone", 4, -64, 15, false, 8], ["redstone", 8, -96, -32, true, 8],
    ["lapis", 2, -32, 32, true, 7], ["lapis", 4, -64, 64, false, 7], ["diamond", 7, -144, 16, true, 4], ["emerald", 100, -16, 480, true, 1.2],
];
/** How many blocks a vein has in a cave, at least and at most. @type {Record<string, [number, number]>} */
const VEINS = { coal: [3, 7], copper: [3, 7], iron: [2, 6], gold: [2, 5], redstone: [3, 6], lapis: [2, 5], diamond: [1, 3], emerald: [1, 3] };

/** How much of each ore there is at a height, in blocks. @param {number} y */
function amountsAt(y) {
    /** @type {Record<string, number>} */
    const amounts = {};
    for (const [ore, times, from, to, isPeaked, blocks] of RULES) {
        if (y < from || y > to) continue;
        const share = isPeaked ? 2 * (1 - Math.abs(2 * y - from - to) / (to - from)) : 1;
        amounts[ore] = (amounts[ore] ?? 0) + times * blocks * share / (to - from);
    }
    return amounts;
}

/** An ore for this height, as its number in the list, and how many blocks of it. @param {import("./dice.js").Dice} dice @param {number} y @param {boolean} hasEmeralds they are only in mountains */
export function pickOre(dice, y, hasEmeralds) {
    // Where much of an ore lies together there are fewer veins of it
    const chances = Object.entries(amountsAt(y)).filter(([ore]) => ore !== "emerald" || hasEmeralds).map(([ore, amount]) => /** @type {const} */ ([ore, 2 * amount / (VEINS[ore][0] + VEINS[ore][1])]));
    let rest = dice.roll() * chances.reduce((sum, [, chance]) => sum + chance, 0);
    const [ore] = chances.find(([, chance]) => (rest -= chance) < 0) ?? chances[0];
    return { ore: ORES.indexOf(ore), count: dice.whole(...VEINS[ore]) };
}
