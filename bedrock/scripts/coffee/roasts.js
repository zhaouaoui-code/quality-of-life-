// What coffee berries turn into in the sun, and how a pan shows what is in it.
import { BlockPermutation } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Block} Block */

export const PAN = "quality_of_life:pan";
export const PLACES = 9;
/** For how long the sun shines on one day, in ticks. */
export const DAY_OF_SUN = 12000;
/** Everything that can lie in a pan, and how much sun it needs. The strongest come first, as in gen/coffee.py. */
export const STAGES = [["dark_roast_beans", 9], ["mid_roast_beans", 6], ["light_roast_beans", 3], ["coffee_berries", 0]].map(([name, days]) => ({ item: `quality_of_life:${name}`, sun: Number(days) * DAY_OF_SUN }));
export const DARK = 0, LIGHT = 2, BERRY = 3;
/** Nothing changes after this. */
export const LONGEST = STAGES[DARK].sun;

/** What a berry is after so much sun. @param {number} sun @returns {number} a place in STAGES */
export const stageOf = (sun) => STAGES.findIndex((stage) => sun >= stage.sun);

/** No state can have as many values as there are fillings, so three of them together say which one it is. */
const DIGITS = ["quality_of_life:filling_a", "quality_of_life:filling_b", "quality_of_life:filling_c"];
const BASE = 9;
/** How many there are of each stage in every possible pan. In the same order as in gen/coffee.py. @type {number[][]} */
const FILLINGS = [];
for (let dark = 0; dark <= PLACES; dark++) {
    for (let mid = 0; mid <= PLACES - dark; mid++) {
        for (let light = 0; light <= PLACES - dark - mid; light++) {
            for (let berries = 0; berries <= PLACES - dark - mid - light; berries++) FILLINGS.push([dark, mid, light, berries]);
        }
    }
}
/** @type {Map<string, number>} */
const NUMBERS = new Map(FILLINGS.map((filling, number) => [filling.join(), number]));

/** How many there are of each stage in a pan. @param {BlockPermutation} permutation @returns {number[]} */
export function fillingOf(permutation) {
    const number = DIGITS.reduce((sum, digit) => sum * BASE + Number(permutation.getState(/** @type {any} */ (digit))), 0);
    // Only a command can set the last few numbers, which mean nothing
    return FILLINGS[number] ?? FILLINGS[0];
}

/** @param {Block} block @param {number[]} filling */
export function showFilling(block, filling) {
    const number = /** @type {number} */ (NUMBERS.get(filling.join()));
    const states = { [DIGITS[0]]: Math.floor(number / BASE ** 2), [DIGITS[1]]: Math.floor(number / BASE) % BASE, [DIGITS[2]]: number % BASE };
    block.setPermutation(BlockPermutation.resolve(PAN, states));
}
