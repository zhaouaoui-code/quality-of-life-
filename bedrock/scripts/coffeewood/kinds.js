// The names of the blocks that the scripts ask for.
export const LOG = "quality_of_life:coffee_log", LEAVES = "quality_of_life:coffee_leaves", SAPLING = "quality_of_life:coffee_sapling", SLAB = "quality_of_life:coffee_slab", STAIRS = "quality_of_life:coffee_stairs";
export const FENCE = "quality_of_life:coffee_fence", GATE = "quality_of_life:coffee_fence_gate", TRAPDOOR = "quality_of_life:coffee_trapdoor", DOOR = "quality_of_life:coffee_door";
export const BUTTON = "quality_of_life:coffee_button", PLATE = "quality_of_life:coffee_pressure_plate";
/** Also those of ferrite. @param {string} type */
export const isSlab = (type) => /^quality_of_life:.*_slab$/.test(type);
/** @param {string} type */
export const isStairs = (type) => /^quality_of_life:.*_stairs$/.test(type);
/** The trunks of all trees, whatever they are made into. */
export const IS_LOG = /_(log|wood)$|(crimson|warped)_(stem|hyphae)$/;
/** What an axe makes of them. @type {Record<string, string>} */
export const STRIPPED = { [LOG]: "quality_of_life:stripped_coffee_log", "quality_of_life:coffee_wood": "quality_of_life:stripped_coffee_wood" };
