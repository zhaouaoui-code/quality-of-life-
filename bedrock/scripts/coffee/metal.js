// The gold, iron and ferrite dust that somebody found with a pan. In the hand it is a part of the item, because only an item that doesn't stack can remember something.
import { BlockPermutation, ItemStack } from "@minecraft/server";
import { PAN, PLACES } from "./roasts.js";

/** @typedef {number[]} Metal How much there is of each of PIECES. */

/** What can be found. A pan shows it in this order, as in gen/coffee_metal.py. */
export const PIECES = ["gold_ingot", "iron_ingot", "gold_nugget", "iron_nugget", "ferrite_dust"];
export const GOLD_INGOT = 0, IRON_INGOT = 1, GOLD = 2, IRON = 3, DUST = 4;
const ITEMS = PIECES.map((piece, kind) => (kind === DUST ? `quality_of_life:${piece}` : `minecraft:${piece}`));
/** A pan holds this many of each. */
export const MOST = 64;
/** A block with metal in it. The items have other names, see lookOf(). */
export const METAL_PAN = "quality_of_life:pan_with_metal";

const CARRIED = /^quality_of_life:pan_with_(little|much)_/;
const METAL = "metal";
/** From this many pieces on that are no ingots, an item shows much. */
const MUCH = 6;
/** With gold and iron in it at once, a block shows no more than this of everything but ingots, for up to so many pieces. */
const ROUGHLY = [0, 1, 5, Infinity];

/** Whether this item is a pan, with metal or without. @param {string | undefined} type */
export const isPan = (type) => type !== undefined && (type === PAN || CARRIED.test(type));
/** @param {number} kind @param {number} amount */
export const stackOf = (kind, amount) => new ItemStack(ITEMS[kind], amount);

/** What is in a pan that somebody carries. @param {ItemStack | undefined} stack @returns {Metal} */
export function metalIn(stack) {
    const saved = stack && CARRIED.test(stack.typeId) ? stack.getDynamicProperty(METAL) : undefined;
    return typeof saved === "string" ? JSON.parse(saved) : PIECES.map(() => 0);
}
/** @param {Metal} metal */
export const isNothing = (metal) => metal.every((amount) => amount === 0);

/** The item for a pan with this in it. They look different, and there is one for every look: the same names as in gen/coffee_metal.py. @param {Metal} metal */
function lookOf(metal) {
    const kinds = [metal[GOLD_INGOT] ? "gold_ingot" : metal[GOLD] ? "gold" : "", metal[IRON_INGOT] ? "iron_ingot" : metal[IRON] ? "iron" : "", metal[DUST] ? "dust" : ""];
    return `quality_of_life:pan_with_${metal[GOLD] + metal[IRON] + metal[DUST] < MUCH ? "little" : "much"}_${kinds.filter((kind) => kind).join("_and_")}`;
}

/** A pan with this in it, for the hand. @param {Metal} metal @param {string} [name] what somebody called it @returns {ItemStack} */
export function panWith(metal, name) {
    const stack = new ItemStack(isNothing(metal) ? PAN : lookOf(metal), 1);
    stack.nameTag = name;
    if (isNothing(metal)) return stack;
    stack.setDynamicProperty(METAL, JSON.stringify(metal));
    stack.setLore([...metal.flatMap((amount, kind) => (amount ? [{ translate: `quality_of_life.pan.holds.${PIECES[kind]}`, with: [String(amount)] }] : [])), { translate: "quality_of_life.pan.take" }]);
    return stack;
}

// how a block shows it

/** @param {Metal} metal */
const isMixed = (metal) => metal[GOLD_INGOT] + metal[GOLD] > 0 && metal[IRON_INGOT] + metal[IRON] + metal[DUST] > 0;
/** No state can have as many values as there are fillings, so three of them together say which one it is. */
const DIGITS = ["quality_of_life:metal_a", "quality_of_life:metal_b", "quality_of_life:metal_c"];
const BASE = 8;

/** Everything that the block can show, in the same order as in gen/coffee_metal.py. @type {Metal[]} */
const FILLINGS = [];
/** @param {Metal} begun */
function addFillings(begun) {
    if (begun.length < PIECES.length) {
        const left = PLACES - begun.reduce((sum, amount) => sum + amount, 0);
        for (let amount = 0; amount <= left; amount++) addFillings([...begun, amount]);
    } else if (!isMixed(begun) || (Math.max(begun[GOLD_INGOT], begun[IRON_INGOT]) <= 1 && Math.max(begun[GOLD], begun[IRON], begun[DUST]) < ROUGHLY.length)) FILLINGS.push(begun);
}
addFillings([]);
/** @type {Map<string, number>} */
const NUMBERS = new Map(FILLINGS.map((filling, number) => [filling.join(), number]));

/** What can be seen of it: up to nine pieces, ingots first, and at least one of each kind. @param {Metal} metal @returns {Metal} */
export function shownOf(metal) {
    const seen = isMixed(metal) ? metal.map((amount, kind) => (kind < GOLD ? Math.min(amount, 1) : ROUGHLY.findIndex((most) => amount <= most))) : metal;
    let spare = PLACES - seen.filter((amount) => amount > 0).length;
    return seen.map((amount) => {
        const more = Math.min(Math.max(amount - 1, 0), spare);
        spare -= more;
        return Math.min(amount, 1) + more;
    });
}

/** What a block shows. @param {BlockPermutation} permutation @returns {Metal} */
export function seenIn(permutation) {
    const number = DIGITS.reduce((sum, digit) => sum * BASE + Number(permutation.getState(/** @type {any} */ (digit))), 0);
    // Only a command can set the last few numbers, which mean nothing
    return FILLINGS[number] ?? FILLINGS[0];
}

/** A block with this in it. @param {Metal} metal */
export function blockWith(metal) {
    const number = /** @type {number} */ (NUMBERS.get(shownOf(metal).join()));
    return BlockPermutation.resolve(METAL_PAN, { [DIGITS[0]]: Math.floor(number / BASE ** 2), [DIGITS[1]]: Math.floor(number / BASE) % BASE, [DIGITS[2]]: number % BASE });
}
