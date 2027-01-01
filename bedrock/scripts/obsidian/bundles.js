import { world } from "@minecraft/server";
import { give } from "../lib/items.js";
import { fill, isNew, isPouch, stacksOf } from "./pouch.js";
import { SHURIKEN } from "./shuriken.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {{kind: string, all: number, packed: number, stacks: {place: string, stack: ItemStack}[]}} Count How many there are of a kind, how many of them are in bundles and pouches, and where those are. */
/** @typedef {Map<string, Count>} Counts */
/** @typedef {{before: Counts, grid: Counts}} Work What somebody at a crafting table had a moment ago, and what lies in the grid now: bundles, what is in them, and what is made of them. */

// A recipe can't tell a full bundle from an empty one, and the game throws away what is in it. So whoever makes a pouch or a popcorn bag gets it all back.
// No script can look into the grid, and the game doesn't tell what somebody makes. But a bundle that is gone must lie in the grid, and a pouch or a bag that is new was made of it.
// Somebody can also take things out of a bundle in the grid. So this counts what they have, and what turns up again doesn't come back a second time.

const NEW_POUCH = "new pouch";
const POUCH = "pouch";
const POPCORN = "quality_of_life:unpopped_popcorn_bag";
/** Made of a popcorn bag and butter, so afterwards there is no popcorn bag in the grid any more. */
const BUTTERED = "quality_of_life:unpopped_buttered_popcorn_bag";

/** @type {Map<string, Work>} */
const working = new Map();

/** @param {string} kind */
const isBundle = (kind) => /^minecraft:(\w+_)?bundle$/.test(kind);
/** @param {string} kind */
const isMadeOfBundle = (kind) => kind === NEW_POUCH || kind === POPCORN;
/** What can lie in the grid and come back without being new. @param {string} kind */
const comesBack = (kind) => isMadeOfBundle(kind) || kind === BUTTERED;

/** @param {ItemStack} stack */
const kindOf = (stack) => !isPouch(stack.typeId) ? stack.typeId : isNew(stack) ? NEW_POUCH : POUCH;

/** Counts an item and all that is in it. @param {Counts} counts @param {ItemStack | undefined} stack @param {string} place */
function count(counts, stack, place, packed = false) {
    if (!stack) return;
    const kind = kindOf(stack);
    const enchantments = stack.getComponent("minecraft:enchantable")?.getEnchantments().map(({ type, level }) => `${type.id} ${level}`);
    const key = JSON.stringify([kind, stack.nameTag, stack.getComponent("minecraft:durability")?.damage, enchantments]);
    const known = counts.get(key) ?? { kind, all: 0, packed: 0, stacks: [] };
    counts.set(key, known);
    known.all += stack.amount;
    if (packed) {
        known.packed += stack.amount;
        known.stacks.push({ place, stack });
    }
    stacksOf(stack).forEach((one, i) => count(counts, one, `${place} ${i}`, true));
}

/** Everything in the slots and on the cursor. @param {Player} player */
function countAll(player) {
    /** @type {Counts} */
    const counts = new Map();
    const slots = player.getComponent("minecraft:inventory")?.container;
    for (let i = 0; slots && i < slots.size; i++) count(counts, slots.getItem(i), `${i}`);
    count(counts, player.getComponent("minecraft:cursor_inventory")?.item, "cursor");
    return counts;
}

/** Adds some of a kind. @param {Counts} counts @param {string} key @param {Count} more @param {1 | -1} [sign] */
function add(counts, key, more, sign = 1) {
    const { kind, all, packed, stacks } = counts.get(key) ?? { kind: more.kind, all: 0, packed: 0, stacks: [] };
    counts.set(key, { kind, all: all + sign * more.all, packed: packed + sign * more.packed, stacks: [...stacks, ...more.stacks] });
}

/** How many bundles are in there that are not in another one. @param {Counts} counts */
const bundlesIn = (counts) => [...counts.values()].reduce((sum, { kind, all, packed }) => sum + (isBundle(kind) ? all - packed : 0), 0);

/** On a touch screen a bundle goes straight out of another one into the grid, and lies there by itself. @param {Counts} grid */
function unpack(grid) {
    const inner = [...grid.values()].filter(({ kind, packed }) => isBundle(kind) && packed > 0).flatMap((known) => known.stacks.map((one) => ({ known, one })));
    if (inner.length === 0) return;
    const { known, one } = inner.reduce((a, b) => (b.one.place.length < a.one.place.length ? b : a));
    known.packed--;
    known.stacks = known.stacks.filter((other) => other !== one);
}

/** Looks what somebody at a crafting table has put into the grid, taken out or made. @param {Player} player */
export function settle(player) {
    const work = working.get(player.id);
    if (!work || !player.isValid) return;
    const { before, grid } = work, now = countAll(player);
    /** @type {Counts} */
    const gone = new Map();
    let made = 0, buttered = 0;
    for (const key of new Set([...before.keys(), ...now.keys()])) {
        const had = before.get(key), has = now.get(key);
        const { kind } = /** @type {Count} */ (had ?? has);
        const less = (had?.all ?? 0) - (has?.all ?? 0);
        if (less > 0) {
            const packed = Math.min(less, Math.max(0, (had?.packed ?? 0) - (has?.packed ?? 0)));
            const all = isBundle(kind) || comesBack(kind) ? less : packed;
            const stacks = had?.stacks.filter(({ place }) => !has?.stacks.some((one) => one.place === place)) ?? [];
            if (all > 0) gone.set(key, { kind, all, packed, stacks });
        } else if (less < 0) {
            // Iron ingots may come out of the bundle or from next to it, and nobody can tell. They count as from the bundle, or there could be more than before
            const lies = grid.get(key);
            const back = Math.min(-less, lies?.all ?? 0);
            if (lies) grid.set(key, { ...lies, all: lies.all - back, packed: Math.max(0, lies.packed - back) });
            if (isMadeOfBundle(kind)) made += -less - back;
            else if (kind === BUTTERED) buttered += -less - back;
        }
    }
    work.before = now;
    // The recipe book takes a bundle out of the slots, while another one may lie in the grid
    const used = made > 0 && bundlesIn(gone) > 0 && bundlesIn(grid) > 0 ? gone : grid;
    if (used === grid) for (const [key, more] of gone) add(grid, key, more);
    if (bundlesIn(grid) === 0) unpack(grid);
    for (const known of grid.values()) {
        if (known.kind !== POPCORN) continue;
        const used = Math.min(buttered, known.all);
        known.all -= used;
        buttered -= used;
    }
    if (made > 0 && bundlesIn(used) > 0) {
        giveBack(player, used);
        remember(player);
    }
    // What was made before may still lie there, and doesn't count again when it comes back
    if ((made > 0 && used === grid) || bundlesIn(grid) === 0) for (const [key, { kind }] of grid) if (!comesBack(kind)) grid.delete(key);
}

/** For whoever has changed the slots of a player in a way that has nothing to do with the grid. @param {Player} player */
export function remember(player) {
    const work = working.get(player.id);
    if (work) work.before = countAll(player);
}

/** Takes away what is in a bundle or a pouch, if nobody has taken any of it out. @param {Counts} counts @param {ItemStack} stack */
function takeContents(counts, stack) {
    /** @type {Counts} */
    const contents = new Map();
    for (const one of stacksOf(stack)) count(contents, one, "", true);
    const pairs = [...contents].map(([key, { packed }]) => ({ known: counts.get(key), packed }));
    if (pairs.some(({ known, packed }) => (known?.packed ?? 0) < packed)) return false;
    for (const { known, packed } of pairs) if (known) known.packed -= packed;
    return true;
}

/** Gives somebody what was in a bundle. @param {Player} player @param {Counts} counts */
function giveBack(player, counts) {
    const all = [...counts.values()].flatMap((known) => known.stacks.map(({ stack }) => ({ known, stack, isFull: stacksOf(stack).length > 0 })));
    // Another bundle that was in there stays full, so these come first
    for (const { known, stack, isFull } of [...all.filter((one) => one.isFull), ...all.filter((one) => !one.isFull)]) {
        if (known.packed <= 0) continue;
        stack.amount = Math.min(known.packed, stack.amount);
        known.packed -= stack.amount;
        if (isFull && !takeContents(counts, stack)) stack.getComponent("minecraft:inventory")?.container.clearAll();
        const rest = stack.typeId === SHURIKEN ? fill(player, stack) : stack;
        if (rest) give(player, rest);
    }
}

// Whoever uses something has left the table, and has got back what was in the grid
world.beforeEvents.playerInteractWithBlock.subscribe(({ block, player }) => {
    if (block.typeId === "minecraft:crafting_table") working.set(player.id, { before: countAll(player), grid: new Map() });
    else working.delete(player.id);
});
world.beforeEvents.playerInteractWithEntity.subscribe(({ player }) => void working.delete(player.id));
world.afterEvents.playerLeave.subscribe(({ playerId }) => void working.delete(playerId));
world.afterEvents.entityDie.subscribe(({ deadEntity }) => void working.delete(deadEntity.id), { entityTypes: ["minecraft:player"] });

// What somebody drops or picks up doesn't go into the grid or come out of it. The game tells this before it tells what has changed in the slots.

/** @param {string} id @param {(ItemStack | undefined)[]} stacks @param {1 | -1} sign */
function correct(id, stacks, sign) {
    const work = working.get(id);
    if (!work) return;
    /** @type {Counts} */
    const counts = new Map();
    // "for of" doesn't work with the lists of these events
    stacks.forEach((stack) => count(counts, stack, ""));
    for (const [key, { kind, all, packed }] of counts) add(work.before, key, { kind, all, packed, stacks: [] }, sign);
}
world.afterEvents.entityItemDrop.subscribe(({ entity, items }) => {
    correct(entity.id, items.map((item) => item.isValid ? item.getComponent("minecraft:item")?.itemStack : undefined), -1);
});
world.afterEvents.entityItemPickup.subscribe(({ entity, items }) => correct(entity.id, items, 1));
world.afterEvents.playerCursorItemGrab.subscribe(({ player }) => settle(player));
world.afterEvents.playerCursorItemRelease.subscribe(({ player }) => settle(player));
