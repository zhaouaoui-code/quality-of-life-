import { EquipmentSlot, GameMode, ItemStack, PlayerPermissionLevel } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Entity} Entity */

/** Nothing if somebody has just left, because the game still tells what they did. @param {Entity} entity @param {EquipmentSlot | number} [slot] a number is one of the inventory */
export function worn(entity, slot = EquipmentSlot.Mainhand) {
    if (!entity.isValid) return undefined;
    if (typeof slot === "number") return entity.getComponent("minecraft:inventory")?.container?.getItem(slot);
    return entity.getComponent("minecraft:equippable")?.getEquipment(slot);
}

/** @param {Entity} entity @param {ItemStack | undefined} stack @param {EquipmentSlot | number} [slot] a number is one of the inventory */
export function wear(entity, stack, slot = EquipmentSlot.Mainhand) {
    if (typeof slot === "number") entity.getComponent("minecraft:inventory")?.container?.setItem(slot, stack);
    else entity.getComponent("minecraft:equippable")?.setEquipment(slot, stack);
}

/** @param {Player} player */
export const isCreative = (player) => player.getGameMode() === GameMode.Creative;
/** Nobody may change a block in adventure mode or as a spectator, and neither may visitors of a world. @param {Player} player */
export const mayBuild = (player) => (player.getGameMode() === GameMode.Creative || player.getGameMode() === GameMode.Survival) && player.playerPermissionLevel !== PlayerPermissionLevel.Visitor;

/** Uses up items in a hand, except in creative mode. @param {Player} player */
export function useUp(player, amount = 1, slot = EquipmentSlot.Mainhand) {
    if (isCreative(player)) return;
    const stack = worn(player, slot);
    if (!stack) return;
    if (stack.amount <= amount) wear(player, undefined, slot);
    else {
        stack.amount -= amount;
        wear(player, stack, slot);
    }
}

/**
 * Wears an item in a hand out, like a tool of the game: Unbreaking counts, creative mode doesn't wear it out.
 * @param {Player} player
 * @param {number} [amount]
 * @param {EquipmentSlot | number} [slot] a number is one of the inventory
 * @returns {boolean} whether it broke
 */
export function wearOut(player, amount = 1, slot = EquipmentSlot.Mainhand) {
    const stack = worn(player, slot);
    const durability = stack?.getComponent("minecraft:durability");
    if (!stack || !durability || isCreative(player)) return false;
    const level = stack.getComponent("minecraft:enchantable")?.getEnchantment("unbreaking")?.level ?? 0;
    let damage = durability.damage;
    for (let i = 0; i < amount; i++) if (Math.random() * 100 < durability.getDamageChance(level)) damage++;
    if (damage >= durability.maxDurability) {
        wear(player, undefined, slot);
        player.dimension.playSound("random.break", player.location);
        return true;
    }
    durability.damage = damage;
    wear(player, stack, slot);
    return false;
}

/** Gives an item to a player, and drops what does not fit. @param {Player} player @param {ItemStack} stack */
export function give(player, stack) {
    const left = player.getComponent("minecraft:inventory")?.container?.addItem(stack);
    if (left) player.dimension.spawnItem(left, player.location);
}

/** Drops items, more than a stack if needed. @param {import("@minecraft/server").Dimension} dimension @param {import("@minecraft/server").Vector3} location @param {string} type */
export function drop(dimension, location, type, amount = 1) {
    while (amount > 0) {
        const stack = new ItemStack(type, 1);
        stack.amount = Math.min(amount, stack.maxAmount);
        amount -= stack.amount;
        dimension.spawnItem(stack, location);
    }
}
