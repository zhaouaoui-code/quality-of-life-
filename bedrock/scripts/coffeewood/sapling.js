// A coffee sapling grows into a mini tree, by itself when it is light enough, or with bone meal.
import { BlockPermutation } from "@minecraft/server";
import { isCreative, useUp } from "../lib/items.js";
import { blockAbove, blockAt, playSound, showParticle } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { blocks, replace } from "../mushrooms/ground.js";
import { change, stateOf } from "./blocks.js";
import { IS_LOG, LEAVES, LOG, SAPLING } from "./kinds.js";
import { draw, SIZES } from "./shapes.js";

/** @typedef {import("@minecraft/server").Block} Block */

/** Plants that give way to a tree, as in the Java mod. */
const GIVES_WAY = blocks(`
    short_grass tall_grass fern large_fern short_dry_grass tall_dry_grass deadbush bush firefly_bush leaf_litter snow_layer glow_lichen hanging_roots crimson_roots warped_roots nether_sprouts pale_moss_carpet shelf_mushroom vine
    dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley wither_rose torchflower closed_eyeblossom open_eyeblossom
    sunflower lilac rose_bush peony pitcher_plant`);
const IS_LEAVES = /_leaves(_flowered)?$/;
/** In a tight place it may still fit when it is drawn again. */
const ATTEMPTS = 4;
const LIGHT = 9;
const GROWS = 1 / 7;
const BONE_MEAL_HELPS = 0.45;

/** @param {Block | undefined} block @returns {block is Block} */
const hasRoom = (block) => block !== undefined && !block.isWaterlogged && (block.isAir || GIVES_WAY.has(block.typeId) || IS_LEAVES.test(block.typeId));
/** @param {Block} block */
const isTree = ({ typeId }) => IS_LEAVES.test(typeId) || IS_LOG.test(typeId);

/** Grows a smaller tree if there is no room for a bigger one, or none at all. It never grows into something else. Only beside other trees and hedges it does without some of its leaves. @param {Block} sapling */
function grow(sapling) {
    const { dimension, location } = sapling, log = BlockPermutation.resolve(LOG), leaf = BlockPermutation.resolve(LEAVES, { "quality_of_life:natural": true });
    for (let size = Math.floor(Math.random() * SIZES); size >= 0; size--) {
        for (let i = 0; i < ATTEMPTS; i++) {
            const { logs, leaves } = draw(size), trunk = logs.slice(1).map((place) => blockAt(dimension, add(location, place)));
            const crown = leaves.map((place) => blockAt(dimension, add(location, place))).filter((block) => !block || !isTree(block));
            if (!trunk.every(hasRoom) || !crown.every(hasRoom)) continue;
            for (const block of [sapling, ...trunk]) replace(block, log);
            for (const block of crown) replace(block, leaf);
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
        if (Math.random() < GROWS && (blockAbove(block)?.getLightLevel() ?? 0) >= LIGHT) advance(block);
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
