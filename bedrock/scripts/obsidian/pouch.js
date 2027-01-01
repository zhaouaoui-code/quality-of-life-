import { EnchantmentType, ItemStack } from "@minecraft/server";
import { copyOnto } from "../armor/copying.js";
import { showMessage } from "../lib/bar.js";
import { isCreative, wear, worn } from "../lib/items.js";
import { COOLDOWN, COOLDOWN_TICKS, PLAIN, throwOne } from "./shuriken.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Container} Container */

// A bundle that only takes shuriken. Whoever uses its container has to hold the item itself as well: the game breaks down if somebody uses the container of an item that is gone.

const EMPTY = "quality_of_life:shuriken_pouch";
const FILLED = "quality_of_life:shuriken_pouch_filled";
/** @param {string | undefined} type */
export const isPouch = (type) => type === EMPTY || type === FILLED;

/** Every pouch that was in a slot once has this, so that it isn't taken for one that was just made. */
const SEEN = "quality_of_life:seen";
/** @param {ItemStack} pouch */
export const isNew = (pouch) => !pouch.getDynamicProperty(SEEN);

/** @param {ItemStack} pouch */
const inside = (pouch) => pouch.getComponent("minecraft:inventory")?.container;

/** The stacks of shuriken in there. @param {Container | undefined} container */
function stacksIn(container) {
    /** @type {ItemStack[]} */
    const stacks = [];
    for (let i = 0; container && i < container.size; i++) {
        const stack = container.getItem(i);
        if (stack) stacks.push(stack);
    }
    return stacks;
}

/** What is in an item that holds others. @param {ItemStack} stack */
export const stacksOf = (stack) => stacksIn(inside(stack));

/** Puts shuriken into the empty pouches in the slots of a player. @param {Player} player @param {ItemStack} shuriken @returns {ItemStack | undefined} what does not fit */
export function fill(player, shuriken) {
    const slots = player.getComponent("minecraft:inventory")?.container;
    /** @type {ItemStack | undefined} */
    let left = shuriken;
    for (let i = 0; slots && left && i < slots.size; i++) {
        const pouch = slots.getItem(i);
        if (pouch?.typeId !== EMPTY) continue;
        left = inside(pouch)?.addItem(left);
        slots.setItem(i, pouch);
    }
    return left;
}

/** Throws one out of the pouch in the hand. @param {Player} player */
export function throwFromPouch(player) {
    const pouch = worn(player);
    if (!pouch || !isPouch(pouch.typeId) || player.getItemCooldown(COOLDOWN) > 0) return;
    const container = inside(pouch);
    const stacks = stacksIn(container);
    const last = stacks[stacks.length - 1];
    if (!last && !isCreative(player)) {
        showMessage(player, { translate: "item.quality_of_life.shuriken_pouch.empty" });
        return;
    }
    const enchantments = pouch.getComponent("minecraft:enchantable");
    const level = (/** @type {string} */ type) => enchantments?.getEnchantment(type)?.level ?? 0;
    const gleams = (enchantments?.getEnchantments().length ?? 0) > 0;
    player.startItemCooldown(COOLDOWN, COOLDOWN_TICKS);
    throwOne(player, gleams ? { power: level("power"), punch: level("punch"), flame: level("flame") > 0, gleams } : PLAIN);
    if (isCreative(player) || !container || !last) return;
    if (last.amount > 1) last.amount--;
    else stacks.pop();
    // a slot of a container that only takes shuriken can't be emptied alone
    container.clearAll();
    for (const stack of stacks) container.addItem(stack);
    wear(player, pouch);
    tidy(player, player.selectedSlotIndex);
}

/** The enchanting table of Bedrock offers everything that fits a bow. What does nothing for shuriken turns into something that does. @type {Record<string, string>} */
const INSTEAD = { unbreaking: "power", infinity: "flame" };

/** The icon of a pouch shows whether there are any in it, so it is one of two items. @param {Player} player @param {number} slot */
export function tidy(player, slot) {
    const slots = player.getComponent("minecraft:inventory")?.container;
    const pouch = slots?.getItem(slot);
    if (!slots || !pouch || !isPouch(pouch.typeId)) return;
    const stacks = stacksIn(inside(pouch));
    const type = stacks.length > 0 ? FILLED : EMPTY;
    const enchantments = pouch.getComponent("minecraft:enchantable");
    const useless = (enchantments?.getEnchantments() ?? []).filter((one) => INSTEAD[one.type.id]);
    if (pouch.typeId === type && useless.length === 0 && !isNew(pouch)) return;
    for (const { type: { id }, level } of useless) {
        enchantments?.removeEnchantment(id);
        if (!enchantments?.hasEnchantment(INSTEAD[id])) enchantments?.addEnchantment({ type: new EnchantmentType(INSTEAD[id]), level: INSTEAD[id] === "flame" ? 1 : level });
    }
    const after = copyOnto(pouch, new ItemStack(type));
    after.setDynamicProperty(SEEN, true);
    const container = inside(after);
    for (const stack of stacks) container?.addItem(stack);
    slots.setItem(slot, after);
}
