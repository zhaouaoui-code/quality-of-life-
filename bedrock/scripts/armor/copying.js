/** @typedef {import("@minecraft/server").ItemStack} ItemStack */

/** Gives a new item all that scripts can read of another one: enchantments, wear, name, lore and so on. @param {ItemStack} before @param {ItemStack} after @returns {ItemStack} after */
export function copyOnto(before, after) {
    // only what is there, because an empty list of enchantments makes items different
    const enchantments = before.getComponent("minecraft:enchantable")?.getEnchantments() ?? [];
    if (enchantments.length > 0) after.getComponent("minecraft:enchantable")?.addEnchantments(enchantments);
    const wearOfBefore = before.getComponent("minecraft:durability");
    const wearOfAfter = after.getComponent("minecraft:durability");
    if (wearOfBefore && wearOfAfter && wearOfBefore.damage > 0) wearOfAfter.damage = Math.min(wearOfBefore.damage, wearOfAfter.maxDurability);
    if (before.nameTag !== undefined) after.nameTag = before.nameTag;
    const lore = before.getRawLore();
    // lines of plain text come back as messages, and as such they would not be the same
    if (lore.length > 0) after.setLore(lore.map((line) => line.text ?? line));
    if (before.keepOnDeath) after.keepOnDeath = true;
    if (after.lockMode !== before.lockMode) after.lockMode = before.lockMode;
    for (const id of before.getDynamicPropertyIds()) after.setDynamicProperty(id, before.getDynamicProperty(id));
    return after;
}
