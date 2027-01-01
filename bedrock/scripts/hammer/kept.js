// Hammers that are away from their owner: in the air, or waiting until whoever died is back. They are written down in the player, so that none gets lost if the world is closed.
import { ItemStack } from "@minecraft/server";
import { inWorld } from "./rays.js";
import { isHammer, isBroken, make, read } from "./stack.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./stack.js").Hammer} Hammer */
/** @typedef {{id: number, hammer: Hammer, slot: number, waits: boolean}} Kept slot: where in the inventory it was. waits: its owner died, and it comes flying when they are back. */

const KEPT = "quality_of_life:hammers";

/** @param {Player} player @returns {Kept[]} */
export function keptBy(player) {
    const saved = player.getDynamicProperty(KEPT);
    return typeof saved === "string" ? JSON.parse(saved) : [];
}
/** @param {Player} player @param {Kept[]} list */
const save = (player, list) => player.setDynamicProperty(KEPT, list.length ? JSON.stringify(list) : undefined);

/** @param {Player} player @param {Hammer} hammer @param {number} slot @param {boolean} waits @returns {number} its id */
export function keep(player, hammer, slot, waits) {
    const list = keptBy(player), id = list.reduce((most, kept) => Math.max(most, kept.id), 0) + 1;
    save(player, [...list, { id, hammer, slot, waits }]);
    return id;
}

/** All of them are on their way now. @param {Player} player */
export const send = (player) => save(player, keptBy(player).map((kept) => ({ ...kept, waits: false })));
/** @param {Player} player @param {number} id */
export const forget = (player, id) => save(player, keptBy(player).filter((kept) => kept.id !== id));

/** Puts a hammer back into the slot that it came from, or anywhere else if there is something that can't make room for it. @param {Player} player @param {Hammer} hammer @param {number} slot */
export function giveBack(player, hammer, slot) {
    const container = player.getComponent("minecraft:inventory")?.container, stack = make(hammer);
    if (!container) {
        drop(player, stack);
        return;
    }
    const inSlot = container.getItem(slot), free = container.firstEmptySlot();
    if (!inSlot) container.setItem(slot, stack);
    else if (isHammer(inSlot) && isBroken(read(inSlot))) {
        // A broken one is of no use in the hand
        container.setItem(slot, stack);
        move(player, inSlot, free);
    } else if (free !== undefined && inSlot.maxAmount > 1) {
        // What the mobs dropped goes into the first empty slot, and that often is the one of the hammer
        container.setItem(slot, stack);
        container.setItem(free, inSlot);
    } else move(player, stack, free);
}

/** @param {Player} player @param {ItemStack} stack @param {number | undefined} free */
function move(player, stack, free) {
    if (free === undefined) drop(player, stack);
    else player.getComponent("minecraft:inventory")?.container?.setItem(free, stack);
}

/** @param {Player} player @param {ItemStack} stack */
export const drop = ({ dimension, location }, stack) => void dimension.spawnItem(stack, inWorld(dimension, location));
