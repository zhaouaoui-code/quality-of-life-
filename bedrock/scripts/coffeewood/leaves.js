// Leaves of a tree fall when no log holds them any more, and leave berries behind. Those that somebody put there stay.
// Nobody asks about them before a log or a leaf beside them is gone, so trees that are left alone cost nothing.
import { world } from "@minecraft/server";
import { drop, isCreative } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { add, key, SIDES } from "../lib/vectors.js";
import { change, clear, stateOf } from "./blocks.js";
import { IS_LOG, LEAVES } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */

/** A log holds leaves that are so many steps away. */
const REACH = 6;
/** A hedge can be endless. */
const MOST = 300;
const IS_OURS = /coffee_(log|wood)$/;

/**
 * Goes from leaf to leaf, those that are nearest first.
 * @param {import("@minecraft/server").Dimension} dimension
 * @param {import("@minecraft/server").Vector3} from
 * @param {(block: Block | undefined) => boolean} visit gets every block that is met. It can end the search.
 */
function search(dimension, from, visit) {
    const seen = new Set([key(from)]);
    for (let edge = [from], steps = 0; edge.length && steps < REACH && seen.size < MOST; steps++) {
        const next = [];
        for (const at of edge) {
            for (const side of Object.values(SIDES)) {
                const place = add(at, side);
                if (seen.has(key(place))) continue;
                seen.add(key(place));
                const block = blockAt(dimension, place);
                if (visit(block)) return true;
                if (block?.typeId === LEAVES) next.push(place);
            }
        }
        edge = next;
    }
    return false;
}

/** Each leaf around here will look for a log soon, all at a different time. @param {{block: Block, dimension: import("@minecraft/server").Dimension}} event */
export function loosen({ block, dimension }) {
    search(dimension, block.location, (found) => {
        if (found?.typeId === LEAVES && stateOf(found, "natural") && !stateOf(found, "loose")) change(found, { loose: true });
        return false;
    });
}

/** @param {Block} block */
function fall(block) {
    const { dimension, permutation } = block, middle = block.center();
    const left = world.gameRules.doTileDrops ? world.getLootTableManager().generateLootFromBlockPermutation(permutation) ?? [] : [];
    clear(block);
    for (const stack of left) dimension.spawnItem(stack, middle);
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const leaves = { onBreak: loosen };

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const looseLeaves = {
    onTick: ({ block, dimension }) => {
        // Something else may have taken their place
        if (block.typeId !== LEAVES) return;
        let unknown = false, hangs = false;
        const isHeld = search(dimension, block.location, (found) => {
            unknown ||= !found;
            hangs ||= IS_LOG.test(found?.typeId ?? "");
            return IS_OURS.test(found?.typeId ?? "");
        });
        if (isHeld) change(block, { loose: false });
        // Nobody tells when the log of another tree is gone, so a leaf that hangs on one goes on looking
        else if (!unknown && !hangs) fall(block);
    },
};

/** Fortune is no part of what a loot table can count. @param {import("@minecraft/server").PlayerBreakBlockAfterEvent} event */
export function addFortune({ block, dimension, itemStackBeforeBreak: tool, player }) {
    const enchantments = tool?.getComponent("minecraft:enchantable"), level = enchantments?.getEnchantment("fortune")?.level ?? 0;
    if (!level || isCreative(player) || !world.gameRules.doTileDrops || tool?.hasTag("minecraft:is_shears") || enchantments?.hasEnchantment("silk_touch")) return;
    const more = Array.from({ length: level }).filter(() => Math.random() < 1 / 3).length;
    drop(dimension, block.center(), "quality_of_life:coffee_berries", more);
}
