// The pan: up to nine coffee berries lie in it and dry in the sun, each on its own.
import { BlockTypes, ItemStack, PlayerPermissionLevel, system } from "@minecraft/server";
import { drop, give, useUp, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { BERRY, DARK, DAY_OF_SUN, LIGHT, LONGEST, PAN, PLACES, STAGES, fillingOf, showFilling, stageOf } from "./roasts.js";
import { LOOK_EVERY, hasSky, hasSun, lookAtSun } from "./sun.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").ItemStack} Stack */
/** @typedef {import("./sun.js").Look} Look */
/** @typedef {{beans: number[], look?: Look}} Content For how long each bean was in the sun, the longest first, and when the pan looked at it. */

const CONTENT = "content";
/** The name of the scheduled event that makes a pan look at the sun. Only one with something to dry does. */
const DRY = "quality_of_life:dry";
/** While somebody holds the button, a click comes at least this often. */
const HELD = 6;
/** What else does something to a block, or is thrown at it. */
const USEFUL = /bucket$|_egg$|boat$|raft$|minecart$|sign$|door$|seeds$|_rocket$|potion$|_hoe$|_shovel$|_axe$|^minecraft:(egg|painting|frame|glow_frame|flint_and_steel|fire_charge|bone_meal|redstone|string|armor_stand|end_crystal|lead|ender_pearl|ender_eye|snowball|wind_charge|experience_bottle|sweet_berries|glow_berries|carrot|potato|cocoa_beans|nether_wart|pitcher_pod|bow|crossbow|trident)$/;

/** When somebody clicked on a pan the last time, and whether that put something in. @type {Map<string, {tick: number, putsIn: boolean}>} */
const clicks = new Map();
/** @param {string} playerId */
export const forgetClicks = (playerId) => void clicks.delete(playerId);

/** Holding the button goes on putting in. It never takes out, or the beans would go in and out. @param {Player} player @param {boolean} putsIn */
function isNewClick(player, putsIn) {
    const last = clicks.get(player.id), isHeld = last !== undefined && system.currentTick - last.tick <= HELD;
    const counts = !isHeld || (putsIn && last.putsIn);
    clicks.set(player.id, { tick: system.currentTick, putsIn: counts ? putsIn : last.putsIn });
    return counts;
}

/** @param {number[]} beans */
const count = (beans) => STAGES.map((_, stage) => beans.filter((sun) => stageOf(sun) === stage).length);
/** @param {Block} block */
const isEmpty = (block) => fillingOf(block.permutation).every((amount) => amount === 0);

/** @param {Block} block @returns {Content} */
function read(block) {
    const filling = fillingOf(block.permutation), saved = block.getComponent("minecraft:dynamic_properties")?.get(CONTENT);
    /** @type {Content | undefined} */
    const content = typeof saved === "string" ? JSON.parse(saved) : undefined;
    // A command can put down a pan that shows something else
    return content && count(content.beans).join() === filling.join() ? content : { beans: filling.flatMap((amount, stage) => Array(amount).fill(STAGES[stage].sun)) };
}

/** @param {Block} block @param {Content} content */
function write(block, content) {
    content.beans.sort((a, b) => b - a);
    const filling = count(content.beans);
    if (filling.join() !== fillingOf(block.permutation).join()) showFilling(block, filling);
    block.getComponent("minecraft:dynamic_properties")?.set(CONTENT, JSON.stringify(content));
    if (content.beans.some((sun) => sun < LONGEST) && !block.hasScheduledNamedTick(DRY)) block.scheduleNamedTick(DRY, LOOK_EVERY);
}

/** Dries everything for as long as the sun shone since the last time. @param {Block} block @returns {Content} */
function look(block) {
    const { beans, look: before } = read(block), { sun, now } = lookAtSun(block, before);
    const content = { beans: beans.map((bean) => Math.min(bean + sun, LONGEST)), look: now };
    write(block, content);
    return content;
}

/** Which bean can go into a pan, as a place in STAGES, or -1. @param {Stack} stack */
function fits(stack) {
    const stage = STAGES.findIndex(({ item }) => item === stack.typeId);
    return stage === DARK ? -1 : stage;
}

/** Whether a click with this does something to the pan. Otherwise the item does what it always does. @param {Player} player @param {Block} block @param {Stack} stack */
export function takes(player, block, stack) {
    // Whoever sneaks wants to place something, like with every block that can be used
    if (player.isSneaking || isEmpty(block) && fits(stack) < 0) return false;
    return fits(stack) >= 0 || !(BlockTypes.get(stack.typeId) || USEFUL.test(stack.typeId));
}

/** @param {Player} player @param {Block} block */
export function use(player, block) {
    if (!block.isValid || block.typeId !== PAN || player.playerPermissionLevel === PlayerPermissionLevel.Visitor) return;
    const stack = worn(player), stage = stack ? fits(stack) : -1;
    const putsIn = stage >= 0 && fillingOf(block.permutation).reduce((sum, amount) => sum + amount) < PLACES;
    if ((!putsIn && isEmpty(block)) || !isNewClick(player, putsIn)) return;
    const { beans, look: now } = look(block);
    if (putsIn) {
        write(block, { beans: [...beans, STAGES[stage].sun], look: now });
        useUp(player);
        playSound(block.dimension, "insert.chiseled_bookshelf", block.center(), { volume: 0.7, pitch: 1.2 + Math.random() * 0.2 });
        return;
    }
    const strongest = stageOf(beans[0]), takesAll = !stack && player.isSneaking, weakest = takesAll ? BERRY : strongest;
    if (strongest === BERRY && !takesAll) return player.onScreenDisplay.setActionBar(explain(block, beans[0]));
    write(block, { beans: beans.filter((sun) => stageOf(sun) > weakest), look: now });
    count(beans).forEach((amount, one) => amount && one <= weakest && store(player, new ItemStack(STAGES[one].item, amount)));
    playSound(block.dimension, "pickup.chiseled_bookshelf", block.center(), { volume: 0.7, pitch: 1.2 + Math.random() * 0.2 });
}

/** Puts something into the inventory, but into the empty hand only if there is no other place. Otherwise the next click would put it back. @param {Player} player @param {Stack} stack */
function store(player, stack) {
    const container = player.getComponent("minecraft:inventory")?.container;
    const slots = Array.from({ length: container?.size ?? 0 }, (_, slot) => slot).filter((slot) => slot !== player.selectedSlotIndex);
    const isThere = slots.some((slot) => container?.getItem(slot)?.typeId === stack.typeId), free = slots.find((slot) => !container?.getItem(slot));
    if (isThere || free === undefined) give(player, stack);
    else container?.setItem(free, stack);
}

/** Why there is nothing to take out yet. @param {Block} block @param {number} longest how long the best berry was in the sun @returns {import("@minecraft/server").RawMessage} */
function explain(block, longest) {
    const left = STAGES[LIGHT].sun - longest, days = Math.ceil(left / DAY_OF_SUN);
    const why = !hasSun(block) ? "no_sun" : !hasSky(block) ? "no_sky" : left < DAY_OF_SUN ? "soon" : days === 1 ? "day" : "days";
    return { translate: `block.quality_of_life.pan.${why}`, with: why === "days" ? [String(days)] : [] };
}

/** What tests want to know about a pan. @param {Block} block */
export function examine(block) {
    const { beans } = read(block);
    return { beans, says: beans.length ? explain(block, beans[0]) : undefined };
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const pan = {
    // One that comes from a command can have something in it already
    onPlace({ block }) {
        if (block.typeId === PAN && !isEmpty(block)) write(block, read(block));
    },
    onNamedTick({ block, name }) {
        if (name === DRY && block.typeId === PAN && !isEmpty(block)) look(block);
    },
    // Items are handled before this, but the game doesn't tell about an empty hand there
    onPlayerInteract({ block, player }) {
        if (player && !worn(player)) use(player, block);
    },
    // However it goes, its beans stay
    onBreak({ block, brokenBlockPermutation, dimension }) {
        fillingOf(brokenBlockPermutation).forEach((amount, stage) => drop(dimension, block.center(), STAGES[stage].item, amount));
    },
};
