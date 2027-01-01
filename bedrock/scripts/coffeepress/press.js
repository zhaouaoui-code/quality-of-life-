// The French press: two roasted beans and a water bottle, put in in any order, become one coffee.
import { ItemStack, PlayerPermissionLevel, system } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { drop, give, isCreative, useUp, wear, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { SIDES, add, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").BlockPermutation} Permutation */

export const PRESS = "quality_of_life:french_press";
const BOTTLE = "minecraft:glass_bottle";
/** From the weakest to the strongest, in the same order as in gen/coffeepress.py. */
const ROASTS = ["light", "mid", "dark"];
/** How many beans one coffee needs. */
const ENOUGH = 2;
/** The steps of a press, as in gen/coffeepress.py. Up to PRESSING the water gets darker, and then the plunger goes down a little in each step. */
const NO_WATER = 0, WATER = 1, PRESSING = 5, READY = 9;
/** For how many ticks each step lasts. All of them together take 10 seconds. */
const STEP_TICKS = 25;
/** The name of the scheduled event that makes a press go on. The game keeps it with the block, also while nobody is there. */
const BREW = "quality_of_life:brew";

const BEANS_STATE = /** @type {any} */ ("quality_of_life:beans"), STEP_STATE = /** @type {any} */ ("quality_of_life:step");

/** What lies in a press, the weaker bean first. Nothing takes them away until somebody takes the coffee. @param {Permutation} permutation @returns {string[]} */
const beansIn = (permutation) => String(permutation.getState(BEANS_STATE)).split("_").filter((bean) => bean !== "none");
/** @param {Permutation} permutation */
const stepOf = (permutation) => Number(permutation.getState(STEP_STATE));
/** @param {Permutation} permutation */
const isBrewing = (permutation) => stepOf(permutation) >= WATER && stepOf(permutation) < READY && beansIn(permutation).length === ENOUGH;
/** @param {string} roast */
const beanOf = (roast) => `quality_of_life:${roast}_roast_beans`;
/** @param {string} roast */
const coffeeOf = (roast) => `quality_of_life:${roast}_roast_coffee`;
/** Only water, and no other potion. @param {ItemStack} stack */
const isWater = (stack) => stack.typeId === "minecraft:potion" && stack.getComponent("minecraft:potion")?.potionEffectType.id === "minecraft:water";

/** Whoever has just taken one may still hold the button, or want to drink it. A press leaves it alone. @param {ItemStack | undefined} stack */
export const isCoffee = (stack) => ROASTS.some((roast) => stack?.typeId === coffeeOf(roast));

/** @param {Block} block @param {string[]} beans @param {number} step */
function show(block, beans, step) {
    const inside = [...beans].sort((a, b) => ROASTS.indexOf(a) - ROASTS.indexOf(b)).join("_") || "none";
    block.setPermutation(block.permutation.withState(BEANS_STATE, inside).withState(STEP_STATE, step));
}

/** Goes on with the next step in a moment, if there is one. @param {Block} block */
function goOn(block) {
    if (!isBrewing(block.permutation) || block.hasScheduledNamedTick(BREW)) return;
    block.scheduleNamedTick(BREW, STEP_TICKS);
    const handle = /** @type {keyof typeof SIDES} */ (block.permutation.getState("minecraft:cardinal_direction"));
    // out of the spout, which is across from the handle
    showParticle(block.dimension, "quality_of_life:press_steam", add(add(block.center(), times(SIDES[handle], -0.3)), { x: 0, y: 0.15, z: 0 }));
}

/** @param {Block} block @param {string} sound @param {number} [pitch] */
const sound = (block, sound, pitch = 1 + Math.random() * 0.2) => playSound(block.dimension, sound, block.center(), { volume: 0.8, pitch });

/** @param {Player} player @param {string} what */
function tell(player, what) {
    showMessage(player, { translate: `block.quality_of_life.french_press.${what}` });
    if (TESTING) system.sendScriptEvent("quality_of_life_test:coffeepress", JSON.stringify({ player: player.name, what }));
}

/** What the press needs now. @param {Permutation} permutation */
function needs(permutation) {
    const beans = beansIn(permutation).length, step = stepOf(permutation);
    if (step === READY) return "ready";
    if (isBrewing(permutation)) return "brewing";
    if (beans) return beans < ENOUGH ? "one_bean" : "no_water";
    return step === NO_WATER ? "empty" : "no_beans";
}

/** A click on a press, with whatever somebody holds. @param {Player} player @param {Block} block */
export function use(player, block) {
    const stack = worn(player);
    if (!block.isValid || block.typeId !== PRESS || player.playerPermissionLevel === PlayerPermissionLevel.Visitor || isCoffee(stack)) return;
    const { permutation } = block, beans = beansIn(permutation), step = stepOf(permutation), isReady = step === READY;
    const isOpen = !isReady && !isBrewing(permutation), roast = ROASTS.find((one) => stack?.typeId === beanOf(one));
    if (isOpen && roast && beans.length < ENOUGH) {
        useUp(player);
        show(block, [...beans, roast], step);
        sound(block, "insert.chiseled_bookshelf");
    } else if (isOpen && step === NO_WATER && stack && isWater(stack)) {
        useUp(player);
        if (!isCreative(player)) hand(player, new ItemStack(BOTTLE));
        show(block, beans, WATER);
        sound(block, "bottle.empty");
    } else if (isReady && stack?.typeId === BOTTLE) {
        useUp(player);
        hand(player, new ItemStack(coffeeOf(beans[0] ?? ROASTS[0])));
        show(block, [], NO_WATER);
        sound(block, "bottle.fill");
    } else if (isOpen && !stack && player.isSneaking && beans.length) {
        show(block, [], step);
        beans.forEach((bean) => give(player, new ItemStack(beanOf(bean))));
        sound(block, "pickup.chiseled_bookshelf");
    } else tell(player, isOpen && stack?.typeId === "quality_of_life:coffee_berries" ? "berries" : needs(permutation));
    // also wakes up one that has lost its timer, such as a copy made by a command
    goOn(block);
}

/** Gives something for what was just used up, into the hand if that is empty now. @param {Player} player @param {ItemStack} stack */
function hand(player, stack) {
    if (worn(player)) give(player, stack);
    else wear(player, stack);
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const press = {
    // One that comes from a command can be in the middle of it
    onPlace({ block }) {
        if (block.typeId === PRESS) goOn(block);
    },
    onNamedTick({ block, name }) {
        if (name !== BREW || block.typeId !== PRESS || !isBrewing(block.permutation)) return;
        const step = stepOf(block.permutation) + 1;
        show(block, beansIn(block.permutation), step);
        if (step >= PRESSING) sound(block, "brush.generic", 0.7 + 0.05 * (step - PRESSING));
        if (step === READY) sound(block, "random.potion.brewed", 1.2);
        goOn(block);
    },
    // Items are handled before this, but the game doesn't tell about an empty hand there
    onPlayerInteract({ block, player }) {
        if (player && !worn(player)) use(player, block);
    },
    // However it goes, its beans stay
    onBreak({ block, brokenBlockPermutation, dimension }) {
        beansIn(brokenBlockPermutation).forEach((bean) => drop(dimension, block.center(), beanOf(bean)));
    },
};
