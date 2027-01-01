import { ButtonState, InputButton, system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { takeFromCoil } from "../lib/charge.js";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { add, eyes, minus, times } from "../lib/vectors.js";
import { sparks } from "../lightning/looks.js";
import { COIL } from "../lightning/parts.js";
import { hammer as block, pickUp, putDown } from "../hammer/block.js";
import { release, startCharging, stopCharging } from "../hammer/bolt.js";
import { throwHammer } from "../hammer/flight.js";
import { hammer as item, held, hold, rests, sayBroken } from "../hammer/hand.js";
import { keep, keptBy } from "../hammer/kept.js";
import { tryLeap } from "../hammer/leap.js";
import { findWall } from "../hammer/rays.js";
import { trySlam } from "../hammer/slam.js";
import { chargesIn, describeCharge, FULL, isBroken, isHammer, make, read, tidy, WHOLE } from "../hammer/stack.js";
import { recall } from "../hammer/lost.js";

/** @typedef {import("@minecraft/server").Player} Player */

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:hammer", item);
    blockComponentRegistry.registerCustomComponent("quality_of_life:hammer", block);
});

/** Whoever just used a hammer on a block doesn't want to throw it. Until when that counts, for each player. @type {Map<string, number>} */
const busy = new Map();
const BUSY = 10;
world.afterEvents.playerLeave.subscribe(({ playerId }) => void busy.delete(playerId));

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, blockFace, isFirstEvent, itemStack: stack, player } = event;
    const holds = isHammer(stack), at = block.location;
    if (event.cancel) {
        // It did something else already, such as telling how a battery works
        if (holds) busy.set(player.id, system.currentTick + BUSY);
        return;
    }
    /** @type {((block: import("@minecraft/server").Block) => void) | undefined} */
    let action;
    if (holds && player.isSneaking) action = (block) => putDown(player, block, blockFace);
    else if (holds && block.typeId === COIL) action = (block) => chargeAt(player, block);
    else if (block.typeId === WHOLE && stack && !player.isSneaking) action = (block) => pickUp(player, block);
    if (!action) return;
    event.cancel = true;
    busy.set(player.id, system.currentTick + BUSY);
    // It comes again and again as long as somebody holds the button
    if (isFirstEvent) system.run(() => {
        // The one from the event doesn't know what its block keeps
        const now = player.isValid ? blockAt(player.dimension, at) : undefined;
        if (now) action?.(now);
    });
});

/** Moves the charge of a tesla coil into the hammer that a player holds, or tells them why that doesn't work. @param {Player} player @param {import("@minecraft/server").Block} coil */
function chargeAt(player, coil) {
    const hammer = held(player);
    /** @param {string} problem */
    const say = (problem) => showMessage(player, { translate: `block.quality_of_life.tesla_coil.${problem}` });
    if (!hammer) return;
    if (isBroken(hammer)) sayBroken(player);
    else if (hammer.charge >= FULL) say("weapon_full");
    else if (!takeFromCoil(coil)) say("empty");
    else {
        const charged = { ...hammer, charge: FULL }, from = coil.center(), way = minus(add(eyes(player), { x: 0, y: -0.4, z: 0 }), from);
        hold(player, charged);
        showMessage(player, describeCharge(charged));
        for (let i = 1; i <= 8; i++) sparks(coil.dimension, add(from, times(way, i / 8)), 1, 0.05);
    }
}

// Throwing, and holding the button for a bolt

/** @param {Player} player */
const waits = (player) => rests(player) || (busy.get(player.id) ?? 0) > system.currentTick;

world.beforeEvents.itemUse.subscribe((event) => {
    const { itemStack, source: player } = event;
    if (event.cancel || !isHammer(itemStack)) return;
    const hammer = read(itemStack);
    // With a charge it is thrown when they let go
    if (chargesIn(hammer) > 0 && !waits(player)) return;
    event.cancel = true;
    if (!waits(player)) system.run(() => {
        const now = player.isValid ? held(player) : undefined;
        if (now && isBroken(now)) sayBroken(player);
        else if (now) throwHammer(player, now);
    });
});
world.afterEvents.itemStartUse.subscribe(({ itemStack, source }) => {
    if (source.isValid && isHammer(itemStack) && !waits(source)) startCharging(source);
});
// The game still has the item in its own hands then, and would put it back
world.afterEvents.itemReleaseUse.subscribe(({ source }) => {
    const now = system.currentTick;
    system.run(() => source.isValid && release(source, now));
});
// Also comes after that one, and alone if they take something else into the hand
world.afterEvents.itemStopUse.subscribe(({ source }) => system.run(() => source.isValid && stopCharging(source)));

// Slam and leap

/** So high above the ground it isn't just a step any more. */
const IN_THE_AIR = 0.3;
/** @param {Player} player */
function sneak(player) {
    if (player.isOnGround || player.isFlying || player.isGliding || isDiving(player) || player.hasComponent("minecraft:riding")) return;
    const feet = player.location;
    // In water and on a ladder this button also does something else, and then nobody wants to hear about the ground
    if (!findWall(player.dimension, feet, { ...feet, y: feet.y - IN_THE_AIR })) trySlam(player, player.isInWater || player.isClimbing);
}
/** Whoever swims or has water over the head sneaks to get deeper. @param {Player} player */
function isDiving(player) {
    const head = player.isInWater ? blockAt(player.dimension, eyes(player)) : undefined;
    return player.isSwimming || head?.isLiquid === true || head?.isWaterlogged === true;
}
world.afterEvents.entityStartSneaking.subscribe(({ entity }) => entity.isValid && sneak(/** @type {Player} */ (entity)));
world.afterEvents.playerButtonInput.subscribe(({ button, newButtonState, player }) => {
    if (player.isValid && button === InputButton.Jump && newButtonState === ButtonState.Pressed && player.isSneaking) tryLeap(player);
});

// The item always looks like what it is

/** Who used an anvil lately, and until when that counts. Those who leave are forgotten. @type {Map<string, number>} */
const repairs = new Map();
const AT_ANVIL = 6000;
const ANVILS = new Set(["minecraft:anvil", "minecraft:chipped_anvil", "minecraft:damaged_anvil"]);
world.beforeEvents.playerInteractWithBlock.subscribe(({ block, player }) => {
    if (ANVILS.has(block.typeId)) repairs.set(player.id, system.currentTick + AT_ANVIL);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void repairs.delete(playerId));

world.afterEvents.playerInventoryItemChange.subscribe(({ beforeItemStack, itemStack, player, slot }) => {
    if (!isHammer(itemStack)) return;
    // Each repair makes the next one more expensive. A new hammer doesn't remember any
    const isBack = !isHammer(beforeItemStack) && (repairs.get(player.id) ?? 0) > system.currentTick;
    tidy(player, slot, isBack);
});
world.afterEvents.playerHotbarSelectedSlotChange.subscribe(({ itemStack, player }) => {
    const hammer = isHammer(itemStack) ? read(itemStack) : undefined;
    if (hammer && chargesIn(hammer) > 0) showMessage(player, describeCharge(hammer));
});

if (TESTING) {
    // Simulated players have no buttons, and the tests can't know what an item of another add-on keeps
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life:hammer_leap") {
            const player = world.getAllPlayers().find(({ name }) => name === message);
            if (player?.isSneaking) tryLeap(player);
        } else if (id === "quality_of_life:hammer_recall") {
            // They are somebody else when they come back into the world, so one gets what another one left behind
            const [from, to] = JSON.parse(message).map((/** @type {string} */ wanted) => world.getAllPlayers().find(({ name }) => name === wanted));
            for (const { hammer, slot, waits } of keptBy(from)) keep(to, hammer, slot, waits);
            recall(to);
        } else if (id === "quality_of_life:hammer_give") {
            const { player: name, slot, ...hammer } = JSON.parse(message);
            world.getAllPlayers().find((player) => player.name === name)?.getComponent("minecraft:inventory")?.container?.setItem(slot, make(hammer));
        }
    });
}
