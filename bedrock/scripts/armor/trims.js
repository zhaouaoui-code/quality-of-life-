import { ItemStack, world } from "@minecraft/server";

// Scripts can neither read nor make armor trims, but loot tables can make them. For each piece of armor there is a table that gives it with every trim there is,
// always in the same order. So the trim of an item is the one that makes it equal to an item from its table.

/** All trims of a kind of armor. @param {string} type @returns {ItemStack[]} */
function everyTrimOf(type) {
    const loot = world.getLootTableManager();
    const table = loot.getLootTable(`trims/${type.split(":")[1]}`);
    return (table && loot.generateLootFromTable(table)) ?? [];
}

/** @param {ItemStack} stack */
function inside(stack) {
    const box = new ItemStack("minecraft:bundle").getComponent("minecraft:inventory")?.container;
    box?.setItem(0, stack);
    return box;
}

/**
 * Which trim a piece of armor has: a number for other(), "none", or "unknown" if something else about the item can't be read either.
 * @param {ItemStack} armor @returns {number | "none" | "unknown"}
 */
export function trimOf(armor) {
    const bare = armor.clone();
    bare.getComponent("minecraft:enchantable")?.removeAllEnchantments();
    bare.nameTag = undefined;
    bare.setLore();
    bare.clearDynamicProperties();
    const durability = bare.getComponent("minecraft:durability");
    if (durability) durability.damage = 0;
    const box = inside(bare);
    if (!box || box.contains(new ItemStack(armor.typeId))) return "none";
    const found = everyTrimOf(armor.typeId).findIndex((one) => box.contains(one));
    return found === -1 ? "unknown" : found;
}

/** Another kind of armor with the same trim. @param {string} type @param {number | "none" | "unknown"} trim */
export const withTrim = (type, trim) => (typeof trim === "number" ? everyTrimOf(type)[trim] : undefined) ?? new ItemStack(type);
