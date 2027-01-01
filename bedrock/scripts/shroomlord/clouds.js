// Spores and bits that fly around. The particles are made in gen/shroomlord_particles.py.
import { MolangVariableMap } from "@minecraft/server";
import { blockAt, showParticle } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** The four kinds of mushrooms, in the order of the property quality_of_life:kind. */
export const KINDS = ["brown", "red", "warped", "crimson"];
/** The color that each kind glows in, so that everybody can see what is coming. */
export const GLOW = [0xffc48a, 0xff5548, 0x3effe6, 0xff7a1c];
/** Those of the spore items are darker. */
export const SPORE_COLORS = [0xa8836a, 0xd84840, 0x269c94, 0xb02c32];
export const GREEN = 0x7cc83a;
export const DARK_GREEN = 0x4c9a2e;

/** @param {number} color */
export const rgb = (color) => ({ red: (color >> 16 & 255) / 255, green: (color >> 8 & 255) / 255, blue: (color & 255) / 255 });

/** @param {Record<string, number>} numbers @param {number} [color] */
function variables(numbers, color) {
    const map = new MolangVariableMap();
    for (const [name, value] of Object.entries(numbers)) map.setFloat(`variable.${name}`, value);
    if (color !== undefined) map.setColorRGB("variable.color", rgb(color));
    return map;
}

/**
 * Spores in a color.
 * @param {Dimension} dimension @param {Vector3} place @param {number} color
 * @param {{amount: number, size: number, wide: number, high: number}} how how many, how big, and how far apart
 */
export const cloud = (dimension, place, color, how) => showParticle(dimension, "quality_of_life:shroomlord_cloud", place, variables(how, color));
/** Spores in a ring around a place. @param {Dimension} dimension @param {Vector3} place @param {number} color @param {{amount: number, size: number, radius: number, high: number}} how */
export const ring = (dimension, place, color, how) => showParticle(dimension, "quality_of_life:shroomlord_ring", place, variables(how, color));
/** White smoke. @param {Dimension} dimension @param {Vector3} place @param {{amount: number, wide: number, high: number, speed: number}} how */
export const poof = (dimension, place, how) => showParticle(dimension, "quality_of_life:shroomlord_poof", place, variables(how));
/** Smoke that the wind drives in a direction. @param {Dimension} dimension @param {Vector3} place @param {{x: number, z: number}} way one block long */
export const gust = (dimension, place, way) => showParticle(dimension, "quality_of_life:shroomlord_gust", place, variables({ x: way.x, z: way.z }));

/** @type {[bits: string, pattern: RegExp][]} */
const MATERIALS = [
    ["stem", /mushroom_stem|mushroom_block$/], ["leaves", /leaves|moss|azalea|vine|roots|grass$|fern|bush|flower/], ["netherrack", /netherrack|nylium|nether_brick|magma/],
    ["end_stone", /end_stone|end_brick/], ["snow", /snow|ice|quartz|calcite/], ["sand", /sand|glowstone/], ["gravel", /gravel|clay/], ["planks", /plank|log|wood|hyphae|_slab|_stairs|stem/],
    ["stone", /stone|deepslate|tuff|andesite|diorite|granite|basalt|brick|ore$|concrete|terracotta|obsidian|bedrock|copper|iron|gold|ferrite|thermite/],
];

/** What the bits of a block look like. @param {string} [type] */
export function materialOf(type = "minecraft:dirt") {
    if (type === "minecraft:red_mushroom_block" || type === "minecraft:red_mushroom") return "red";
    if (type === "minecraft:brown_mushroom_block" || type === "minecraft:brown_mushroom") return "brown";
    if (type === "minecraft:grass_block" || type === "minecraft:grass_path") return "dirt";
    return MATERIALS.find(([, pattern]) => pattern.test(type))?.[0] ?? "dirt";
}

/** Bits of a block. @param {Dimension} dimension @param {Vector3} place @param {string} material @param {{amount: number, wide: number, high: number, up?: number}} how */
export const bits = (dimension, place, material, how) => showParticle(dimension, `quality_of_life:shroomlord_bits_${material}`, place, variables({ up: 3, ...how }));

/** What the ground below somebody is made of. @param {Dimension} dimension @param {Vector3} feet */
export const groundOf = (dimension, feet) => materialOf(blockAt(dimension, { ...feet, y: feet.y - 0.2 })?.typeId.replace("minecraft:air", "minecraft:dirt"));

/** In blocks. */
const SWIRL_RADIUS = 0.85;
/** Of the way around somebody, in each tick. */
const SWIRL_SPEED = 1 / 14;

/** Glowing spores that fly around somebody from the feet to the head. @param {import("@minecraft/server").Entity} entity @param {number} step those of the second one fly between the others @param {number} color @param {number} age in ticks */
export function swirl(entity, step, color, age) {
    const { dimension, location } = entity;
    for (let arm = 0; arm < 2; arm++) {
        const turn = 2 * Math.PI * (age * SWIRL_SPEED + step / 4 + arm / 2);
        const map = variables({}, color);
        map.setVector3("variable.way", { x: -Math.sin(turn) * 1.6, y: 0.8, z: Math.cos(turn) * 1.6 });
        showParticle(dimension, "quality_of_life:spore_chestplate_swirl", { x: location.x + Math.cos(turn) * SWIRL_RADIUS, y: location.y + 1.8 * age / 24, z: location.z + Math.sin(turn) * SWIRL_RADIUS }, map);
    }
}
