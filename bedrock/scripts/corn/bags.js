// What the game can't do with bundles: keep them out of a crafter when they are full, and keep them for itself in creative mode.
import { system } from "@minecraft/server";
import { isCreative } from "../lib/items.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */

const BAGS = ["quality_of_life:popcorn_bag", "quality_of_life:buttered_popcorn_bag"];

/** How many things are in a bundle, or undefined if it is none. @param {ItemStack | undefined} stack */
function countIn(stack) {
    const inside = stack && /^minecraft:(\w+_)?bundle$/.test(stack.typeId) ? stack.getComponent("minecraft:inventory")?.container : undefined;
    return inside && inside.size - inside.emptySlotsCount;
}

/** The bag stays in creative mode, and the game gives a bundle all the same. That one goes away again. @param {import("@minecraft/server").ItemCompleteUseAfterEvent} event */
export function takeBundle({ itemStack, source }) {
    // Somebody can be gone in the moment in which the bag is empty
    if (!source?.isValid) return;
    const slots = source.getComponent("minecraft:inventory")?.container;
    if (!slots || !BAGS.includes(itemStack.typeId) || !isCreative(source)) return;
    for (let i = slots.size - 1; i >= 0; i--) {
        const stack = slots.getItem(i);
        if (stack?.typeId !== "minecraft:bundle" || stack.nameTag || countIn(stack)) continue;
        slots.setItem(i);
        return;
    }
}

/** How many full bundles everybody had who uses a crafter, and where he stands. @type {Map<string, {count: number, at: import("@minecraft/server").Vector3}>} */
const atCrafter = new Map();

/** @param {Player} player */
function fullBundles(player) {
    const slots = player.getComponent("minecraft:inventory")?.container, stacks = [player.getComponent("minecraft:cursor_inventory")?.item];
    for (let i = 0; slots && i < slots.size; i++) stacks.push(slots.getItem(i));
    return stacks.filter(countIn).length;
}

/** @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function comeToCrafter({ block, player }) {
    const count = block.typeId === "minecraft:crafter" ? fullBundles(player) : 0;
    if (count) atCrafter.set(player.id, { count, at: player.location });
    else atCrafter.delete(player.id);
}
/** @param {string} id */
export const leaveCrafter = (id) => void atCrafter.delete(id);

/** A crafter throws away what is in a bundle, and no script can look into it. So whoever puts a full one in there is told at least. @param {Player} player */
export function warn(player) {
    const before = atCrafter.get(player.id);
    if (!before || !player.isValid) return;
    // Nobody moves as long as he looks into it
    if (Math.hypot(player.location.x - before.at.x, player.location.z - before.at.z) > 0.6) return leaveCrafter(player.id);
    system.run(() => {
        if (!player.isValid || !atCrafter.has(player.id) || fullBundles(player) >= before.count) return;
        leaveCrafter(player.id);
        player.sendMessage({ translate: "quality_of_life.full_bundle_in_crafter" });
    });
}
