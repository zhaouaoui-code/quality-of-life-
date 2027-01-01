// A coffee sapling grows into a mini tree, by itself when it is light enough, or with bone meal.
import { BlockPermutation } from "@minecraft/server";
import { isCreative, useUp } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { change, stateOf } from "./blocks.js";
import { LEAVES, LOG, SAPLING } from "./kinds.js";
import { draw, SIZES } from "./shapes.js";

/** @typedef {import("@minecraft/server").Block} Block */

/** Small plants that give way to a tree. */
const GIVES_WAY = new Set(["minecraft:short_grass", "minecraft:fern", "minecraft:snow_layer", "minecraft:short_dry_grass", "minecraft:leaf_litter", LEAVES]);
/** In a tight place it may still fit when it is drawn again. */
const ATTEMPTS = 4;
const LIGHT = 9;
const GROWS = 1 / 7;
const BONE_MEAL_HELPS = 0.45;

/** Grows a smaller tree if there is no room for a bigger one, or none at all. It never grows into something else. @param {Block} sapling */
function grow(sapling) {
    const { dimension, location } = sapling, { max } = dimension.heightRange;
    /** @param {import("@minecraft/server").Vector3} place */
    const hasRoom = (place) => {
        const at = add(location, place);
        if (at.y >= max) return false;
        const block = dimension.getBlock(at);
        return block !== undefined && (block.isAir || GIVES_WAY.has(block.typeId));
    };
    for (let size = Math.floor(Math.random() * SIZES); size >= 0; size--) {
        for (let i = 0; i < ATTEMPTS; i++) {
            const { logs, leaves } = draw(size);
            if (![...logs.slice(1), ...leaves].every(hasRoom)) continue;
            for (const place of logs) dimension.setBlockType(add(location, place), LOG);
            for (const place of leaves) dimension.setBlockPermutation(add(location, place), BlockPermutation.resolve(LEAVES, { "quality_of_life:natural": true }));
            return;
        }
    }
}

/** The first time it only gets ready, like other saplings. @param {Block} sapling */
function advance(sapling) {
    if (stateOf(sapling, "ready")) grow(sapling);
    else change(sapling, { ready: true });
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const sapling = {
    onRandomTick: ({ block }) => {
        if (Math.random() < GROWS && (block.above()?.getLightLevel() ?? 0) >= LIGHT) advance(block);
    },
};

/** @param {import("@minecraft/server").Player} player @param {Block} block */
export function giveBoneMeal(player, block) {
    if (block.typeId !== SAPLING) return;
    useUp(player);
    showParticle(block.dimension, "minecraft:crop_growth_emitter", block.center());
    playSound(block.dimension, "item.bone_meal.use", block.center());
    if (isCreative(player)) grow(block);
    else if (Math.random() < BONE_MEAL_HELPS) advance(block);
}
