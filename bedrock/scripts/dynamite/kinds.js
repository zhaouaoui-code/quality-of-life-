// What is mixed into an explosive, and gets out when it goes off.

/** @typedef {"nothing" | "iron" | "fire" | "soul_fire" | "smoke" | "sulfur"} Filling */

/** @type {Map<string, Filling>} */
export const STICKS = new Map([
    ["quality_of_life:dynamite", "nothing"], ["quality_of_life:mining_dynamite", "iron"], ["quality_of_life:fire_dynamite", "fire"],
    ["quality_of_life:soul_fire_dynamite", "soul_fire"], ["quality_of_life:smoke_dynamite", "smoke"], ["quality_of_life:nausea_dynamite", "sulfur"],
]);
/** @type {Map<string, "smoke" | "sulfur">} */
export const BOMBS = new Map([["quality_of_life:smoke_bomb", "smoke"], ["quality_of_life:nausea_bomb", "sulfur"]]);
/** @type {Map<string, Filling>} */
export const TNT = new Map([
    ["quality_of_life:mining_tnt", "iron"], ["quality_of_life:fire_tnt", "fire"], ["quality_of_life:soul_fire_tnt", "soul_fire"],
    ["quality_of_life:smoke_tnt", "smoke"], ["quality_of_life:nausea_tnt", "sulfur"],
]);
/** What a block of TNT becomes when it is lit. @param {string} block */
export const primedOf = (block) => block.replace(":", ":primed_");
/** The opposite. @param {string} entity */
export const blockOf = (entity) => entity.replace(":primed_", ":");
