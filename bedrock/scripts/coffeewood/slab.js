// Two slabs in one place become one whole block.
import { Direction, system, world } from "@minecraft/server";
import { drop, isCreative, mayBuild, useUp } from "../lib/items.js";
import { beside, change, sound, stateOf } from "./blocks.js";
import { isNextUse, isStillHeld } from "./held.js";
import { isSlab, SLAB } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */

/** Blocks that are opened or used by a tap, so that nothing is put down beside them without sneaking. */
const IS_USED = /chest$|barrel$|furnace$|smoker$|table$|crafter$|anvil$|stonecutter|loom$|hopper$|dropper$|dispenser$|shulker_box$|brewing_stand|beacon$|lectern$|lever$|button$|(^|_|:)(door|trapdoor|gate|fence_gate)$|repeater$|comparator$|noteblock$|jukebox$|bell$|bed$|cake|sign$|daylight_detector|frame$|composter$|cauldron$|campfire$|shelf$|pan$|french_press$/;
const LIES_AROUND = new Set(["minecraft:item", "minecraft:xp_orb", "minecraft:arrow", "minecraft:painting", "minecraft:leash_knot"]);

/** @param {Block | undefined} block @param {string} type the slab that it has to be @returns {block is Block} */
const isHalf = (block, type) => block?.typeId === type && !stateOf(block, "double");

/** The slab that another one would be added to, if somebody puts one against this side of a block. @param {Block} block @param {Direction} side @param {boolean} sneaks @param {string} type */
function findHalf(block, side, sneaks, type) {
    if (isHalf(block, type) && side === (stateOf(block, "minecraft:vertical_half") === "top" ? Direction.Down : Direction.Up)) return block;
    const other = beside(block, side);
    return isHalf(other, type) && (sneaks || !IS_USED.test(block.typeId)) ? other : undefined;
}

/** Whether somebody is where the other half would be. @param {Block} slab */
function isInTheWay(slab) {
    const low = slab.location.y + (stateOf(slab, "minecraft:vertical_half") === "top" ? 0 : 0.5);
    return slab.dimension.getEntitiesAtBlockLocation(slab.location).some((entity) => {
        if (LIES_AROUND.has(entity.typeId)) return false;
        const { center, extent } = entity.getAABB();
        return center.y - extent.y < low + 0.499 && center.y + extent.y > low + 0.001;
    });
}

/** @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function addSlab(event) {
    const { block, blockFace, itemStack, player } = event, type = itemStack?.typeId ?? "";
    const slab = findHalf(block, blockFace, player.isSneaking, type), isHeld = isStillHeld(event);
    // One more would stand in front of the slab that has just become whole
    if (slab || isHeld) event.cancel = true;
    if (!slab) return;
    if (!mayBuild(player) || !isNextUse(event, slab)) return;
    system.run(() => {
        if (!player.isValid || !isHalf(slab, type) || isInTheWay(slab)) return;
        if (slab.isWaterlogged) slab.setWaterlogged(false);
        change(slab, { double: true });
        sound(slab, type === SLAB ? "place.wood" : "place.tuff", 0.8);
        useUp(player);
    });
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const slab = {
    // Without this a player would see the slab in the wrong place for a moment
    beforeOnPlayerPlace: () => {},
};

/** With Silk Touch the game only drops one of the two. @param {import("@minecraft/server").PlayerBreakBlockAfterEvent} event */
export function dropSecond({ block, brokenBlockPermutation, dimension, itemStackBeforeBreak, player }) {
    const type = brokenBlockPermutation.type.id;
    if (isSlab(type) && stateOf(brokenBlockPermutation, "double") && !isCreative(player) && world.gameRules.doTileDrops && itemStackBeforeBreak?.getComponent("minecraft:enchantable")?.hasEnchantment("silk_touch")) drop(dimension, block.center(), type);
}

