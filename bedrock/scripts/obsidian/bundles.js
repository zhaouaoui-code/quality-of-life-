import { world } from "@minecraft/server";
import { give } from "../lib/items.js";
import { fill, isPouch, stacksOf } from "./pouch.js";
import { SHURIKEN } from "./shuriken.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {{type: string, key: string, stacks: ItemStack[]}} Bundle What is in a bundle. Two bundles with the same things in them have the same key. */
/** @typedef {{bundles: Bundle[], pouches: number}} Held All bundles and pouches among some items, also those in other bundles. */
/** @typedef {{before: Held, grid: Bundle[], pouches: number}} Work Somebody at a crafting table: what they had a moment ago, the bundles in the grid, the newest at the end, and how many pouches they have, the grid included. */

// A recipe takes a full bundle as well, and the game throws away what is in it. So whoever makes a pouch gets it all back.
// The game says neither what is in the grid nor what it was used for. But a bundle that leaves the slots and is not dropped must be in the grid, and a pouch that comes out of nowhere was made of it.

/** @type {Map<string, Work>} */
const working = new Map();

/** @param {ItemStack | undefined} stack */
const matters = (stack) => stack !== undefined && (isBundle(stack) || isPouch(stack.typeId));
/** @param {ItemStack} stack */
const isBundle = (stack) => /^minecraft:(\w+_)?bundle$/.test(stack.typeId);

/** @param {(ItemStack | undefined)[]} stacks */
function find(stacks) {
    /** @type {Held} */
    const held = { bundles: [], pouches: 0 };
    /** @param {ItemStack | undefined} stack @returns {string} */
    const look = (stack) => {
        if (!stack) return "";
        const inside = stacksOf(stack);
        const key = `${stack.typeId} ${stack.amount} ${stack.getComponent("minecraft:durability")?.damage ?? 0} (${inside.map(look).join()})`;
        if (isBundle(stack)) held.bundles.push({ type: stack.typeId, key, stacks: inside });
        if (isPouch(stack.typeId)) held.pouches++;
        return key;
    };
    stacks.forEach(look);
    return held;
}

/** In the slots and on the cursor. @param {Player} player */
function findOn(player) {
    const slots = player.getComponent("minecraft:inventory")?.container;
    return find([...Array.from({ length: slots?.size ?? 0 }, (_, i) => slots?.getItem(i)), player.getComponent("minecraft:cursor_inventory")?.item]);
}

/** Takes the newest one of this kind out of a list. @param {Bundle[]} list @param {"key" | "type"} by @param {Bundle} like */
function take(list, by, like) {
    const at = list.findLastIndex((one) => one[by] === like[by]);
    if (at >= 0) list.splice(at, 1);
    return at >= 0;
}

/** @param {Bundle[]} list @param {Bundle[]} others */
function without(list, others) {
    const left = [...others];
    return list.filter((one) => !take(left, "key", one));
}

/** @param {Player} player */
function check(player) {
    const work = working.get(player.id);
    if (!work) return;
    const now = findOn(player);
    const gone = without(work.before.bundles, now.bundles);
    for (const one of without(now.bundles, work.before.bundles)) {
        // it comes back out of the grid, or something was put into it or taken out
        if (!take(work.grid, "key", one)) take(gone, "type", one);
    }
    work.grid.push(...gone);
    work.before = now;
    const made = now.pouches - work.pouches;
    if (made <= 0) return;
    work.pouches = now.pouches;
    const used = work.grid.splice(-made);
    work.grid = [];
    for (const stack of used.flatMap((one) => one.stacks)) {
        const left = stack.typeId === SHURIKEN ? fill(player, stack) : stack;
        if (left) give(player, left);
    }
}

world.afterEvents.playerInteractWithBlock.subscribe(({ block, player }) => {
    working.delete(player.id);
    if (block.typeId !== "minecraft:crafting_table") return;
    const before = findOn(player);
    working.set(player.id, { before, grid: [], pouches: before.pouches });
});
world.afterEvents.playerInteractWithEntity.subscribe(({ player }) => void working.delete(player.id));
world.afterEvents.playerLeave.subscribe(({ playerId }) => void working.delete(playerId));
world.afterEvents.entityDie.subscribe(({ deadEntity }) => void working.delete(deadEntity.id), { entityTypes: ["minecraft:player"] });

// What is dropped or picked up is neither in the grid nor made. The game tells it before it tells what has changed in the slots.
world.afterEvents.entityItemDrop.subscribe(({ entity, items }) => {
    const work = working.get(entity.id);
    if (!work) return;
    const { bundles, pouches } = find(items.map((item) => item.isValid ? item.getComponent("minecraft:item")?.itemStack : undefined));
    for (const one of bundles) if (!take(work.before.bundles, "key", one)) take(work.grid, "key", one);
    work.pouches -= pouches;
});
world.afterEvents.entityItemPickup.subscribe(({ entity, items }) => {
    const work = working.get(entity.id);
    if (!work) return;
    const { bundles, pouches } = find(items);
    work.before.bundles.push(...bundles);
    work.pouches += pouches;
});
world.afterEvents.playerInventoryItemChange.subscribe(({ beforeItemStack, itemStack, player }) => {
    if (matters(beforeItemStack) || matters(itemStack)) check(player);
});
for (const event of [world.afterEvents.playerCursorItemGrab, world.afterEvents.playerCursorItemRelease]) {
    event.subscribe(({ item, player }) => {
        if (matters(item)) check(player);
    });
}
