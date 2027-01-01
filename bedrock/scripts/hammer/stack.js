// Thor's Hammer as an item. Its charge is kept in the item, and there is an item of its own for each look: whole, charged and broken.
import { ItemStack, world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{charge: number, damage: number, name?: string}} Hammer Everything that makes one hammer different from another one. damage: how worn it is. */

/** Also the name of the block and of the entity that flies. */
export const WHOLE = "quality_of_life:thors_hammer";
export const CHARGED = `${WHOLE}_charged`;
export const BROKEN = `${WHOLE}_broken`;
const ITEMS = new Set([WHOLE, CHARGED, BROKEN]);
/** How many charges a strike of lightning gives it. It can't hold more. */
export const FULL = 6;
/** One use before the game would destroy it. It is broken then, and waits for an end rod. */
export const WORN = 999;
const CHARGE = "quality_of_life:charge";
const TEXT = "block.quality_of_life.thors_hammer.";

/** @param {ItemStack | undefined} stack @returns {stack is ItemStack} */
export const isHammer = (stack) => stack !== undefined && ITEMS.has(stack.typeId);
/** @param {Hammer} hammer */
export const isBroken = (hammer) => hammer.damage >= WORN;
/** How many charges it can use. While it is broken, its lightning sleeps. @param {Hammer} hammer */
export const chargesIn = (hammer) => (isBroken(hammer) ? 0 : hammer.charge);
/** @param {Hammer} hammer */
const typeOf = (hammer) => (isBroken(hammer) ? BROKEN : hammer.charge > 0 ? CHARGED : WHOLE);

/** @param {ItemStack} stack @returns {Hammer} */
export function read(stack) {
    const charge = stack.getDynamicProperty(CHARGE), durability = stack.getComponent("minecraft:durability");
    // One that somebody got with a command doesn't know its charge yet
    return { charge: typeof charge === "number" ? charge : stack.typeId === CHARGED ? FULL : 0, damage: durability?.damage ?? 0, name: stack.nameTag };
}

/** @param {Hammer} hammer */
export function make(hammer) {
    const stack = new ItemStack(typeOf(hammer));
    const durability = stack.getComponent("minecraft:durability");
    if (durability) durability.damage = Math.min(Math.max(hammer.damage, 0), WORN);
    if (hammer.name) stack.nameTag = hammer.name;
    if (hammer.charge > 0) stack.setDynamicProperty(CHARGE, hammer.charge);
    stack.keepOnDeath = staysAfterDeath();
    stack.setLore(describe(hammer));
    return stack;
}

/** In hardcore nobody comes back, and the friends of whoever died would never see it again. */
export const staysAfterDeath = () => !world.isHardcore;

/** How many charges are left. @param {Hammer} hammer @returns {RawMessage} */
export const describeCharge = (hammer) => ({ rawtext: [{ text: "§b" }, { translate: "tooltip.quality_of_life.ground_slams", with: [String(hammer.charge), String(FULL)] }] });
/** @returns {RawMessage} */
export const describeBroken = () => ({ rawtext: [{ text: "§c" }, { translate: "quality_of_life.thors_hammer.broken" }] });

/** What one can do with it now. @param {Hammer} hammer @returns {RawMessage[]} */
function describe(hammer) {
    /** @param {RawMessage} line @returns {RawMessage} */
    const plain = (line) => ({ rawtext: [{ text: "§r" }, line] });
    if (isBroken(hammer)) return [plain(describeBroken())];
    const hints = hammer.charge > 0 ? ["hint_charged", "hint_leap", "hint_bolt"] : ["hint_coil", "hint_empty"];
    return [...(hammer.charge > 0 ? [plain(describeCharge(hammer))] : []), ...hints.map((hint) => ({ rawtext: [{ text: "§r§7" }, { translate: TEXT + hint }] }))];
}

/** Whether an item looks like what it is. Those that are crafted, repaired or worn down by the game don't. @param {ItemStack} stack */
const isRight = (stack) => stack.typeId === typeOf(read(stack)) && stack.keepOnDeath === staysAfterDeath() && stack.getRawLore().length > 0;

/** Makes the hammer in a slot look like what it is. @param {Player} player @param {number} slot @param {boolean} [anew] whether to replace it even if it does */
export function tidy(player, slot, anew = false) {
    if (!player.isValid) return;
    const container = player.getComponent("minecraft:inventory")?.container, stack = container?.getItem(slot);
    if (isHammer(stack) && (anew || !isRight(stack))) container?.setItem(slot, make(read(stack)));
}

/** @param {Hammer} one @param {Hammer} other */
const isSame = (one, other) => one.charge === other.charge && one.damage === other.damage && one.name === other.name;
/** Whether a player has one that is exactly like this. @param {Player} player @param {Hammer} hammer */
export function hasOneLike(player, hammer) {
    const container = player.getComponent("minecraft:inventory")?.container;
    for (let slot = 0; container && slot < container.size; slot++) {
        const stack = container.getItem(slot);
        if (isHammer(stack) && isSame(read(stack), hammer)) return true;
    }
    return false;
}
