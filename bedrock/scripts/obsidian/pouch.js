import { ItemStack } from "@minecraft/server";
import { isCreative, wear, worn } from "../lib/items.js";
import { PLAIN, SHURIKEN, throwOne } from "./shuriken.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Container} Container */

const EMPTY = "quality_of_life:shuriken_pouch";
const FILLED = "quality_of_life:shuriken_pouch_filled";
/** @param {string | undefined} type */
export const isPouch = (type) => type === EMPTY || type === FILLED;

/** @param {ItemStack} pouch */
const inside = (pouch) => pouch.getComponent("minecraft:inventory")?.container;

/** How many shuriken are in there. @param {Container | undefined} container */
function countIn(container) {
    let count = 0;
    for (let i = 0; container && i < container.size; i++) count += container.getItem(i)?.amount ?? 0;
    return count;
}

/** Throws one out of the pouch in the hand. @param {Player} player */
export function throwFromPouch(player) {
    const pouch = worn(player);
    if (!pouch || !isPouch(pouch.typeId)) return;
    const container = inside(pouch);
    const count = countIn(container);
    if (count === 0 && !isCreative(player)) {
        player.onScreenDisplay.setActionBar({ translate: "item.quality_of_life.shuriken_pouch.empty" });
        return;
    }
    const enchantments = pouch.getComponent("minecraft:enchantable");
    const level = (/** @type {string} */ type) => enchantments?.getEnchantment(type)?.level ?? 0;
    const gleams = (enchantments?.getEnchantments().length ?? 0) > 0;
    throwOne(player, gleams ? { power: level("power"), punch: level("punch"), flame: level("flame") > 0, gleams } : PLAIN);
    if (isCreative(player) || !container) return;
    for (let i = container.size - 1; i >= 0; i--) {
        const stack = container.getItem(i);
        if (stack?.typeId !== SHURIKEN) continue;
        if (stack.amount === 1) container.setItem(i);
        else {
            stack.amount--;
            container.setItem(i, stack);
        }
        break;
    }
    wear(player, pouch);
    showFilling(player);
}

/** The icon shows whether there are any in it, so it is one of two items. @param {Player} player */
export function showFilling(player) {
    const pouch = worn(player);
    if (!pouch || !isPouch(pouch.typeId)) return;
    const before = inside(pouch);
    const type = countIn(before) > 0 ? FILLED : EMPTY;
    if (!before || pouch.typeId === type) return;
    const after = new ItemStack(type);
    const container = inside(after);
    for (let i = 0; container && i < before.size; i++) container.setItem(i, before.getItem(i));
    const enchantments = pouch.getComponent("minecraft:enchantable")?.getEnchantments() ?? [];
    if (enchantments.length > 0) after.getComponent("minecraft:enchantable")?.addEnchantments(enchantments);
    after.nameTag = pouch.nameTag;
    after.setLore(pouch.getRawLore());
    after.keepOnDeath = pouch.keepOnDeath;
    after.lockMode = pouch.lockMode;
    wear(player, after);
}
