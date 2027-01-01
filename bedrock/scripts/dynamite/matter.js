// What blocks are made of: how much they withstand an explosion, and where gas, gunpowder and flames find room.
import { TABLE } from "./table.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {"solid" | "clear" | "leaves" | "sturdy" | "open"} Kind */

/** @type {Map<string, Kind>} */
const kinds = new Map();
/** @type {Map<string, number>} */
const resistances = new Map();
for (const [kind, resistance, names] of TABLE) {
    for (const name of names.split(" ")) {
        kinds.set(`minecraft:${name}`, kind);
        resistances.set(`minecraft:${name}`, resistance);
    }
}
// The blocks of this add-on that are not as solid as stone
/** @type {[kind: Kind, resistance: number, names: string][]} */
const OWN = [
    ["clear", 0, "mining_tnt fire_tnt soul_fire_tnt smoke_tnt nausea_tnt"],
    ["open", 0, "gunpowder_fuse fading_soul_fire copper_wire gremlin_glow slowing_roots thorny_roots"],
    ["leaves", 0.2, "coffee_leaves"],
    ["open", 0, "coffee_sapling"],
    ["open", 0.3, "french_press"],
    ["open", 0.5, "resistor coffee_button coffee_pressure_plate polished_ferrite_button polished_ferrite_pressure_plate pan pan_with_metal"],
    ["solid", 2, "coffee_log coffee_wood stripped_coffee_log stripped_coffee_wood"],
    ["open", 3, "coffee_stairs coffee_slab coffee_fence coffee_fence_gate coffee_door coffee_trapdoor"],
    ["open", 6, "tesla_coil"],
    ["solid", 3, "iron_ferrite"],
    ["solid", 6, "ferrite thermite polished_ferrite ferrite_bricks cracked_ferrite_bricks ferrite_tiles chiseled_ferrite ferrite_pillar ironbound_ferrite"],
    ["open", 6, ["ferrite", "polished_ferrite", "ferrite_brick", "ferrite_tile"].flatMap((name) => ["stairs", "slab", "wall"].map((shape) => `${name}_${shape}`)).join(" ")],
    ["solid", 1200, "burning_thermite"],
    ["clear", 6, "battery spore_heart"],
    ["open", 1200, "thors_hammer"],
    ["clear", 1200, "chipped_obsidian"],
];
for (const [kind, resistance, names] of OWN) {
    for (const name of names.split(" ")) {
        kinds.set(`quality_of_life:${name}`, kind);
        resistances.set(`quality_of_life:${name}`, resistance);
    }
}
const WET = 100;
const DOUBLE = /** @type {any} */ ("quality_of_life:double"), OPEN = "quality_of_life:open";

/** Blocks of other add-ons count as full blocks like planks, and so do two slabs in one place. @param {Block} block @returns {Kind} */
const kindOf = (block) => (block.permutation.getState(DOUBLE) ? "solid" : kinds.get(block.typeId) ?? "solid");

/** How much a block withstands an explosion, or undefined for air. @param {Block} block */
export function resistanceOf(block) {
    if (block.isAir) return undefined;
    const resistance = resistances.get(block.typeId) ?? 3;
    return resistance < WET && kindOf(block) === "open" && block.isWaterlogged ? WET : resistance;
}

/** Whether gas gets through: past leaves, fences, slabs and doors, but not through whole blocks or into water. @param {Block} block */
export function isOpen(block) {
    if (block.isAir) return true;
    const kind = kindOf(block);
    return (kind === "open" || kind === "leaves") && !block.isLiquid && !block.isWaterlogged;
}

/** Whether redstone goes through this block. Gunpowder can't climb past it. @param {Block} block */
export const isMassive = (block) => !block.isAir && kindOf(block) === "solid";

/** Whether a side of the block, other than its top, is a whole wall. @param {Block} block */
export function isWall(block) {
    if (block.isAir) return false;
    const kind = kindOf(block);
    return kind === "solid" || kind === "clear" || kind === "sturdy";
}

/** Whether something can stand on the whole top of the block. @param {Block} block */
export function isSturdy(block) {
    if (isWall(block)) return true;
    if (block.isAir || kindOf(block) !== "open") return false;
    const states = block.permutation.getAllStates();
    return (states["minecraft:vertical_half"] === "top" && !states[OPEN]) || (states["upside_down_bit"] === true && states["open_bit"] !== true) || states["height"] === 7;
}

const FIRE = new Set(["minecraft:fire", "minecraft:soul_fire", "quality_of_life:fading_soul_fire"]);
/** @param {Block} block */
export const isFire = (block) => FIRE.has(block.typeId);
/** @param {Block} block */
export const isLava = (block) => block.typeId === "minecraft:lava" || block.typeId === "minecraft:flowing_lava";
/** @param {Block} block */
export const isWet = (block) => block.isLiquid || block.isWaterlogged;

const REPLACEABLE = new Set(["short_grass", "tall_grass", "fern", "large_fern", "deadbush", "seagrass", "vine", "glow_lichen", "sculk_vein", "snow_layer", "structure_void", "light_block", "short_dry_grass", "tall_dry_grass", "bush",
    "leaf_litter", "crimson_roots", "warped_roots", "nether_sprouts", "hanging_roots", "double_plant"].map((name) => `minecraft:${name}`));
/** Whether something else can simply take the place of the block: air, grass and the like. @param {Block} block */
export const isReplaceable = (block) => block.isAir || (REPLACEABLE.has(block.typeId) && !(block.typeId === "minecraft:snow_layer" && Number(block.permutation.getState("height") ?? 0) > 0));
