// What explosives for mining dig through, and what they leave in the wall. The same lists as the tags mining_tnt_digs_through and mining_tnt_spares of the Java mod.

/** @param {string} names @param {string} [end] */
const list = (names, end = "") => names.split(" ").map((name) => `minecraft:${name}${end}`);

const STONE = new Set([
    ...list("stone granite diorite andesite tuff deepslate cobblestone mossy_cobblestone cobbled_deepslate netherrack basalt smooth_basalt blackstone sandstone red_sandstone calcite dripstone_block sulfur cinnabar end_stone hardened_clay"),
    ...list("white yellow orange red brown light_gray", "_terracotta"),
    "quality_of_life:ferrite", "quality_of_life:thermite",
]);
const ORES = new Set([
    ...list("ancient_debris gilded_blackstone raw_iron_block raw_copper_block raw_gold_block amethyst_block budding_amethyst small_amethyst_bud medium_amethyst_bud large_amethyst_bud amethyst_cluster"),
    "quality_of_life:iron_ferrite",
]);

/** Stone as it lies in the ground. @param {import("@minecraft/server").Block} block */
export const digs = (block) => STONE.has(block.typeId);
/** Ores, also those of other add-ons, and crystals. @param {import("@minecraft/server").Block} block */
export const spares = (block) => ORES.has(block.typeId) || block.typeId.endsWith("_ore");
