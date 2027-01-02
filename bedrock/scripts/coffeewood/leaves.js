// Leaves of a tree fall when no log holds them any more, and leave berries behind. Those that somebody put there stay.
// Nobody asks about them before a log or a leaf beside them is gone, so trees that are left alone cost nothing.
import { system, world } from "@minecraft/server";
import { drop, isCreative } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { key } from "../lib/vectors.js";
import { change, clear, stateOf } from "./blocks.js";
import { IS_LOG, LEAVES } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** A log holds leaves that are so many steps away. */
const REACH = 6;
const IS_OURS = /coffee_(log|wood)$/;
/** Blocks that are gone at the same time and this near to each other are looked at together. */
const TOGETHER = 24;
/** For the tests: how long everything here took, in milliseconds. */
const cost = { searches: 0, blocks: 0, millis: 0, longest: 0 };

/**
 * Goes from leaf to leaf, those that are nearest first.
 * @param {Dimension} dimension
 * @param {Vector3[]} starts places that are not far from each other
 * @param {(block: Block | undefined) => boolean} visit gets every block that is met. It can end the search.
 */
function search(dimension, starts, visit) {
    const before = TESTING ? Date.now() : 0;
    // Every place that can be reached is a number, because that is much quicker than three. A tree has hundreds of leaves, and each of them asks for itself.
    const low = { ...starts[0] }, high = { ...starts[0] };
    for (const { x, y, z } of starts) {
        low.x = Math.min(low.x, x), low.y = Math.min(low.y, y), low.z = Math.min(low.z, z);
        high.x = Math.max(high.x, x), high.y = Math.max(high.y, y), high.z = Math.max(high.z, z);
    }
    const row = high.x - low.x + 2 * REACH + 1, layer = row * (high.z - low.z + 2 * REACH + 1);
    const seen = new Uint8Array(layer * (high.y - low.y + 2 * REACH + 1)), sides = [1, -1, row, -row, layer, -layer];
    let edge = starts.map(({ x, y, z }) => x - low.x + REACH + (z - low.z + REACH) * row + (y - low.y + REACH) * layer);
    for (const at of edge) seen[at] = 1;
    let ended = false;
    for (let steps = 0; edge.length && steps < REACH && !ended; steps++) {
        const next = [];
        for (const at of edge) {
            for (const side of sides) {
                const place = at + side;
                if (ended || seen[place]) continue;
                seen[place] = 1;
                const block = blockAt(dimension, { x: low.x - REACH + place % row, y: low.y - REACH + Math.floor(place / layer), z: low.z - REACH + Math.floor(place % layer / row) });
                cost.blocks++;
                ended = visit(block);
                if (block?.typeId === LEAVES) next.push(place);
            }
        }
        edge = next;
    }
    if (TESTING) {
        const took = Date.now() - before;
        cost.searches++;
        cost.millis += took;
        cost.longest = Math.max(cost.longest, took);
    }
    return ended;
}

/** Where logs and leaves have gone since the last tick. @type {{dimension: Dimension, at: Vector3}[]} */
let gone = [];

/** Each leaf around here will look for a log soon, all at a different time. @param {{block: Block, dimension: Dimension}} event */
export function loosen({ block, dimension }) {
    if (gone.push({ dimension, at: block.location }) === 1) system.run(loosenAll);
}

/** An explosion or a fire takes many blocks at once, and around all of them are the same leaves. */
function loosenAll() {
    for (let left = gone.splice(0); left.length;) {
        const [{ dimension, at }] = left;
        const isNear = (/** @type {typeof left[0]} */ other) => other.dimension.id === dimension.id && Math.max(Math.abs(other.at.x - at.x), Math.abs(other.at.y - at.y), Math.abs(other.at.z - at.z)) <= TOGETHER;
        search(dimension, left.filter(isNear).map((other) => other.at), (found) => {
            if (found?.typeId === LEAVES && stateOf(found, "natural") && !stateOf(found, "loose")) change(found, { loose: true });
            return false;
        });
        left = left.filter((other) => !isNear(other));
    }
}

/** Leaves that are falling now. @type {Set<string>} */
const falling = new Set();

/** @param {Block} block */
function fall(block) {
    const { dimension, permutation } = block, middle = block.center(), place = key(block.location);
    const left = world.gameRules.doTileDrops ? world.getLootTableManager().generateLootFromBlockPermutation(permutation) ?? [] : [];
    falling.add(place);
    clear(block);
    falling.delete(place);
    for (const stack of left) dimension.spawnItem(stack, middle);
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const leaves = {
    // No other leaf holds on to a log through one that has lost its own
    onBreak: (event) => {
        if (!falling.has(key(event.block.location))) loosen(event);
    },
};

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const looseLeaves = {
    onTick: ({ block, dimension }) => {
        // Something else may have taken their place
        if (block.typeId !== LEAVES) return;
        let unknown = false, hangs = false;
        const isHeld = search(dimension, [block.location], (found) => {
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

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:coffeewood_cost") return;
    if (message) console.info(`[TEST] note ${message}: ${JSON.stringify(cost)}`);
    Object.assign(cost, { searches: 0, blocks: 0, millis: 0, longest: 0 });
}, { namespaces: ["quality_of_life"] });
