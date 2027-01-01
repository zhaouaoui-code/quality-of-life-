/** @typedef {{silver: number, effects: {effect: string, seconds: number, level: number}[]}} Gifts silver: two points for each drumstick. level: 0 is I. */

/** What the apples are called, and the golden ones that they are like. */
export const APPLE = "quality_of_life:purest_iron_apple", ENCHANTED = "quality_of_life:enchanted_purest_iron_apple";
/** @type {Map<string | undefined, string>} */
export const COUNTERPARTS = new Map([["minecraft:golden_apple", APPLE], ["minecraft:enchanted_golden_apple", ENCHANTED]]);
export const APPLES = [APPLE, ENCHANTED];
/** What somebody gets who eats one, as in Java. @type {Map<string, Gifts>} */
export const GIFTS = new Map([
    [APPLE, { silver: 4, effects: [{ effect: "strength", seconds: 120, level: 0 }, { effect: "speed", seconds: 120, level: 0 }] }],
    [ENCHANTED, { silver: 16, effects: [{ effect: "strength", seconds: 120, level: 1 }, { effect: "speed", seconds: 120, level: 1 }, { effect: "haste", seconds: 300, level: 0 }, { effect: "jump_boost", seconds: 300, level: 0 }] }],
]);
