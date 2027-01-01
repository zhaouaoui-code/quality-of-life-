// The Spore Chestplate: it helps whoever has little health left, and breaks without disappearing.
import { EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { copyOnto } from "../armor/copying.js";
import { trimOf, withTrim } from "../armor/trims.js";
import { showMessage } from "../lib/bar.js";
import { give, isCreative, wear, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { everyPlayer } from "../lib/ticks.js";
import { isAlive, isPlayer } from "../lib/who.js";
import { swirl } from "./clouds.js";

/** @typedef {import("@minecraft/server").Player} Player */

const CHESTPLATE = "quality_of_life:spore_chestplate";
const BROKEN = "quality_of_life:spore_chestplate_broken";
const STATE = "quality_of_life:spore_chestplate_help";
/** Which trim it has, written on it before an anvil gets it. */
const TRIM = "quality_of_life:trim";
/** What stands below the name. @type {Record<string, string>} */
const LORE = { [CHESTPLATE]: "quality_of_life.spore_chestplate.lore", [BROKEN]: "quality_of_life.spore_chestplate.lore.broken" };
/** How often it looks at each player, in ticks. */
const EVERY = 2;
/** How long it takes at least until a step can help again: a minute. */
const RECOVERY_TICKS = 1200;
/** Below how much health each step helps. A heart is 2. */
const STEPS = [4, 2];
/** How many percent of the time it is instant health. */
const INSTANT_HEALTH_CHANCE = 2;
/** How long the spores fly around the wearer. */
const SWIRL_TICKS = 24;
/** How often this state is saved, in ticks. */
const SAVE_EVERY = 100;

/**
 * The effects, for how long, and how often one of them is chosen, out of a hundred. All of them are of the first level, and short, because armor
 * of diamond and netherite has to stay worth having.
 * @type {{effect: string, ticks: number, weight: number, color: number}[]}
 */
const HELPS = [
    { effect: "speed", ticks: 120, weight: 28, color: 0x33ebff },
    { effect: "regeneration", ticks: 100, weight: 27, color: 0xcd5cab },
    { effect: "resistance", ticks: 80, weight: 20, color: 0x9146f0 },
    { effect: "strength", ticks: 100, weight: 14, color: 0xffc700 },
    { effect: "absorption", ticks: 160, weight: 9, color: 0x2552a5 },
];
/** Not one of the others, because it has to stay rare even when there is little else to choose from. */
const INSTANT_HEALTH = { effect: "instant_health", ticks: 1, weight: 0, color: 0xf82423 };

/**
 * What a step gave, how many ticks ago, and whether the wearer has got above its health since then. Both the time and the health are needed for the
 * step to help again. It stays with them, whatever they wear, until they die.
 * @typedef {{effect: string, age: number, better: boolean}} Given
 */
/** @type {Map<string, (Given | null)[]>} */
const given = new Map();

/** @param {Player} player */
function load(player) {
    const known = given.get(player.id);
    if (known) return known;
    const text = player.getDynamicProperty(STATE);
    /** @type {(Given | null)[]} */
    const steps = typeof text === "string" ? JSON.parse(text) : [null, null];
    given.set(player.id, steps);
    return steps;
}

/** @param {Player} player @param {(Given | null)[]} steps */
const save = (player, steps) => player.setDynamicProperty(STATE, steps.some(Boolean) ? JSON.stringify(steps) : undefined);

everyPlayer(EVERY, (player) => {
    const steps = load(player);
    const health = player.getComponent("minecraft:health")?.currentValue ?? 0;
    // That is all for almost everybody.
    if (health <= 0 || health >= STEPS[0] && !steps[0] && !steps[1]) return;
    let changed = false;
    steps.forEach((last, i) => {
        if (!last) return;
        if (last.age < SWIRL_TICKS) swirl(player, i, colorOf(last.effect), last.age);
        last.age += EVERY;
        last.better ||= health >= STEPS[i];
        if (last.better && last.age >= RECOVERY_TICKS) steps[i] = null;
        changed ||= !steps[i] || last.age % SAVE_EVERY < EVERY;
    });
    // Without it the steps wait. What it gave before goes on.
    if (health < STEPS[0] && !isCreative(player) && worn(player, EquipmentSlot.Chest)?.typeId === CHESTPLATE) {
        // The health was looked at once, so that the help of the first step doesn't keep the second one from helping.
        STEPS.forEach((limit, i) => {
            if (health >= limit || steps[i]) return;
            steps[i] = { effect: help(player, i, steps[1 - i]?.effect), age: 0, better: false };
            changed = true;
        });
    }
    if (changed) save(player, steps);
});

/** @param {string} effect */
const colorOf = (effect) => [...HELPS, INSTANT_HEALTH].find((one) => one.effect === effect)?.color ?? 0xffffff;

/** @param {Player} player @param {number} step @param {string} [other] what the other step gave */
function help(player, step, other) {
    const { effect, ticks } = choose(player, other);
    player.addEffect(effect, ticks);
    // Both at once make a chord.
    playSound(player.dimension, "quality_of_life.spore_chestplate.help", player.location, { volume: 1, pitch: step ? 1.2 : 1 });
    return effect;
}

/** Never what the other step gave, and nothing that the player already has, if there is anything else. @param {Player} player @param {string} [other] */
function choose(player, other) {
    if (other !== INSTANT_HEALTH.effect && Math.random() * 100 < INSTANT_HEALTH_CHANCE) return INSTANT_HEALTH;
    let choices = HELPS.filter(({ effect }) => effect !== other);
    const useful = choices.filter(({ effect, ticks }) => (player.getEffect(effect)?.duration ?? 0) < ticks);
    if (useful.length) choices = useful;
    let number = Math.random() * choices.reduce((sum, { weight }) => sum + weight, 0);
    return choices.find(({ weight }) => (number -= weight) < 0) ?? choices[choices.length - 1];
}

world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    given.delete(deadEntity.id);
    if (deadEntity.isValid) deadEntity.setDynamicProperty(STATE, undefined);
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => given.delete(playerId));

// It breaks when its durability runs out. One hit can wear it out by more than what is left, and then the game throws it away, so this remembers what it was.
world.beforeEvents.entityHurt.subscribe(({ hurtEntity }) => {
    if (!isPlayer(hurtEntity)) return;
    const player = /** @type {Player} */ (hurtEntity);
    const before = worn(player, EquipmentSlot.Chest);
    if (before?.typeId !== CHESTPLATE) return;
    const { dimension, location } = player;
    system.run(() => {
        if (!player.isValid) return;
        const now = worn(player, EquipmentSlot.Chest);
        if (now && (now.typeId !== CHESTPLATE || !isWornOut(now))) return;
        if (now || isAlive(player)) {
            if (!now && carries(player, before)) return;
            wear(player, undefined, EquipmentSlot.Chest);
            give(player, breakApart(now ?? before));
            showMessage(player, { translate: "quality_of_life.spore_chestplate.broken" });
            return;
        }
        // Whoever died of the hit has dropped it, unless it broke.
        for (const item of dimension.getEntities({ type: "minecraft:item", location, maxDistance: 3 })) {
            const stack = item.getComponent("minecraft:item")?.itemStack;
            if (stack?.typeId !== CHESTPLATE) continue;
            if (!isWornOut(stack)) return;
            item.remove();
            break;
        }
        dimension.spawnItem(breakApart(before), location);
    });
});

/** Whether somebody has it in the inventory, because it was taken off at the same time. @param {Player} player @param {ItemStack} chestplate */
function carries(player, chestplate) {
    const container = player.getComponent("minecraft:inventory")?.container;
    for (let i = 0; container && i < container.size; i++) {
        const stack = container.getItem(i);
        if (stack?.typeId === CHESTPLATE && left(stack) === left(chestplate)) return true;
    }
    return false;
}

/** How much durability is left. @param {ItemStack} stack */
function left(stack) {
    const durability = stack.getComponent("minecraft:durability");
    return durability ? durability.maxDurability - durability.damage : Infinity;
}
/** @param {ItemStack} stack */
const isWornOut = (stack) => left(stack) <= 1;

/** Writes below the name what it does, or how to repair it. @param {ItemStack} stack @returns {boolean} whether that was missing */
function describe(stack) {
    const translate = LORE[stack.typeId], lore = stack.getRawLore();
    if (!translate || lore.some((line) => JSON.stringify(line).includes(translate))) return false;
    stack.setLore([{ translate }, ...lore]);
    return true;
}

// Those of the Shroomlord, from the creative inventory or from a command don't say it yet.
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    if (!player.isValid) return;
    const container = player.getComponent("minecraft:inventory")?.container;
    // It may be somewhere else by now.
    const stack = container?.getItem(slot);
    if (stack && describe(stack)) container?.setItem(slot, stack);
}, { includeItems: [CHESTPLATE, BROKEN] });

/** @param {ItemStack} stack */
function breakApart(stack) {
    const broken = new ItemStack(BROKEN);
    describe(broken);
    if (stack.nameTag) broken.nameTag = stack.nameTag;
    setDamage(broken, stack);
    setDamage(stack, stack);
    broken.getComponent("minecraft:inventory")?.container.setItem(0, stack);
    return broken;
}

/** Leaves only the last bit of durability. @param {ItemStack} stack @param {ItemStack} like */
function setDamage(stack, like) {
    const durability = stack.getComponent("minecraft:durability");
    const max = like.getComponent("minecraft:durability")?.maxDurability;
    if (durability && max) durability.damage = max - 1;
}

// A repaired one is as good as before. The anvil doesn't know that it is another item, so this happens as soon as somebody has it.
world.afterEvents.playerInventoryItemChange.subscribe(({ player, itemStack, slot }) => {
    if (!player.isValid || itemStack?.typeId !== BROKEN || isWornOut(itemStack)) return;
    const container = player.getComponent("minecraft:inventory")?.container;
    const stack = container?.getItem(slot);
    const durability = stack?.getComponent("minecraft:durability");
    if (!container || !stack || !durability || stack.typeId !== BROKEN) return;
    const whole = stack.getComponent("minecraft:inventory")?.container.getItem(0) ?? new ItemStack(CHESTPLATE);
    const mended = whole.getComponent("minecraft:durability");
    if (mended) mended.damage = durability.damage;
    whole.nameTag = stack.nameTag;
    container.setItem(slot, whole);
});

// Each time in an anvil makes the next one more expensive, until the game says no. So whatever comes out of one is exchanged for a new one that is just the same.
// The trim is the only thing that can't be read any more afterwards.

/** Who used an anvil lately, and until when that counts. Those who leave are forgotten. @type {Map<string, number>} */
const atAnvil = new Map();
const AT_ANVIL = 6000;
/** @param {ItemStack | undefined} stack @returns {ItemStack | undefined} what to put there instead, or nothing if it can stay */
function renew(stack) {
    if (stack?.typeId !== CHESTPLATE) return undefined;
    const known = /** @type {number | "none" | undefined} */ (stack.getDynamicProperty(TRIM));
    const trim = trimOf(stack);
    if (trim === "unknown") return known === undefined ? undefined : copyOnto(stack, withTrim(CHESTPLATE, known));
    if (trim === known) return undefined;
    stack.setDynamicProperty(TRIM, trim);
    return stack;
}
world.beforeEvents.playerInteractWithBlock.subscribe(({ block, player }) => {
    if (!block.typeId.endsWith("anvil")) return;
    atAnvil.set(player.id, system.currentTick + AT_ANVIL);
    system.run(() => {
        if (!player.isValid) return;
        const container = player.getComponent("minecraft:inventory")?.container;
        for (let i = 0; container && i < container.size; i++) {
            const stack = renew(container.getItem(i));
            if (stack) container.setItem(i, stack);
        }
        const stack = renew(worn(player, EquipmentSlot.Chest));
        if (stack) wear(player, stack, EquipmentSlot.Chest);
    });
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void atAnvil.delete(playerId));
world.afterEvents.playerInventoryItemChange.subscribe(({ beforeItemStack, itemStack, player, slot }) => {
    if (!player.isValid || itemStack?.typeId !== CHESTPLATE || beforeItemStack?.typeId === CHESTPLATE || (atAnvil.get(player.id) ?? 0) < system.currentTick) return;
    const container = player.getComponent("minecraft:inventory")?.container;
    const stack = renew(container?.getItem(slot));
    if (stack) container?.setItem(slot, stack);
});

// Tells whoever tries to use a broken one why nothing happens.
world.afterEvents.itemUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === BROKEN) showMessage(source, { translate: "quality_of_life.spore_chestplate.broken" });
});

if (TESTING) {
    // Simulated players can't put anything into an anvil. This writes on one chestplate what is written on another one, as if it was the same, or takes it away.
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== "quality_of_life:spore_chestplate_same") return;
        const { player: name, from, to } = JSON.parse(message);
        const container = world.getAllPlayers().find((player) => player.name === name)?.getComponent("minecraft:inventory")?.container;
        const stack = container?.getItem(to);
        stack?.setDynamicProperty(TRIM, from === undefined ? undefined : container?.getItem(from)?.getDynamicProperty(TRIM));
        container?.setItem(to, stack);
    });
}
