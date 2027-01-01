/** What gremlins appear on, and what natural rock is made of. */
import { BlockTypes } from "@minecraft/server";

/** Only those blocks that this version of the game has, because it doesn't accept any others. @param {string[]} names */
export const known = (...names) => names.map((name) => (name.includes(":") ? name : `minecraft:${name}`)).filter((name) => BlockTypes.get(name));
/** @param {string[]} names */
const set = (...names) => new Set(names.map((name) => (name.includes(":") ? name : `minecraft:${name}`)));

const STONE = ["stone", "granite", "diorite", "andesite", "tuff", "deepslate", "quality_of_life:ferrite"];
const MESA = ["hardened_clay", "white_terracotta", "yellow_terracotta", "orange_terracotta", "red_terracotta", "brown_terracotta", "light_gray_terracotta"];
const ALL_COPPER = ["", "exposed_", "weathered_", "oxidized_"].flatMap((age) => ["copper", "cut_copper", "chiseled_copper"].map((name) => `waxed_${age}${name}`));

export const CAVE_GROUND = set(...STONE, ...MESA, "dripstone_block", "calcite", "smooth_basalt", "sulfur", "cinnabar", "gravel", "clay", "moss_block", "sculk");
export const NETHER_GROUND = set("netherrack", "basalt", "blackstone", "crimson_nylium", "warped_nylium", "soul_sand", "soul_soil", "gravel");
export const GEODE_GROUND = new Set([...CAVE_GROUND, ...set("amethyst_block", "budding_amethyst")]);
/** The ground under the open sky on mountains and mesas. */
export const TOP_GROUND = set(...STONE, ...MESA, "gravel", "calcite", "snow", "packed_ice", "grass_block", "dirt", "coarse_dirt", "podzol", "red_sand", "red_sandstone");
/** The rock of ferrite caves, besides the one of all caves. Anywhere else somebody may have built with it. */
export const FERRITE_CAVE_GROUND = set("quality_of_life:iron_ferrite", "quality_of_life:thermite", "cobblestone", "mossy_cobblestone", "cobbled_deepslate", "pale_moss_block");
/** What the floors of the structures that they love are made of, or the caves around. */
export const STRUCTURE_GROUND = new Set([
    ...CAVE_GROUND, ...NETHER_GROUND,
    ...set("deepslate_tiles", "cracked_deepslate_tiles", "deepslate_bricks", "cracked_deepslate_bricks", "polished_deepslate", "chiseled_deepslate", "cobbled_deepslate", "gray_wool", "polished_basalt",
        "oak_planks", "dark_oak_planks",
        "tuff_bricks", "polished_tuff", "chiseled_tuff", "chiseled_tuff_bricks", ...ALL_COPPER,
        "nether_brick", "cracked_nether_bricks", "chiseled_nether_bricks", "red_nether_brick", "polished_blackstone", "chiseled_polished_blackstone", "polished_blackstone_bricks",
        "cracked_polished_blackstone_bricks", "gilded_blackstone"),
]);
/** @param {string} type */
export const isRock = (type) => CAVE_GROUND.has(type) || TOP_GROUND.has(type);
