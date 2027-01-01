// The hammer in the hand of a player: what it can do right now, and what that costs.
import { system, world } from "@minecraft/server";
import { isCreative, wear, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { add, eyes, times } from "../lib/vectors.js";
import { isStunned } from "../lightning/stun.js";
import { BROKEN, chargesIn, describeBroken, isBroken, isHammer, make, read, tidy, WORN } from "./stack.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./stack.js").Hammer} Hammer */

/** The items have the same, so that everyone sees how long it still rests. */
const COOLDOWN = "quality_of_life_thors_hammer";

/** Until when nothing can be done with the hammer of a player, because something was just done with it. @type {Map<string, number>} */
const resting = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => void resting.delete(playerId));

/** @param {Player} player */
export const rests = (player) => (resting.get(player.id) ?? 0) > system.currentTick;
/** @param {Player} player @param {number} ticks */
export function rest(player, ticks) {
    resting.set(player.id, system.currentTick + ticks);
    player.startItemCooldown(COOLDOWN, ticks);
}

/** @param {Player} player @returns {Hammer | undefined} */
export function held(player) {
    const stack = worn(player);
    return isHammer(stack) ? read(stack) : undefined;
}
/** @param {Player} player @param {Hammer | undefined} hammer */
export const hold = (player, hammer) => wear(player, hammer && make(hammer));

/** The hammer in the hand of somebody who can use its lightning. @param {Player} player @returns {Hammer | undefined} */
export function findCharged(player) {
    const hammer = held(player);
    return hammer && chargesIn(hammer) > 0 && isUp(player) ? hammer : undefined;
}
/** @param {Player} player */
const isUp = (player) => (player.getComponent("minecraft:health")?.currentValue ?? 0) > 0 && player.getGameMode() !== "Spectator" && !player.isSleeping && !isStunned(player);

/** What is left of a hammer after it was used. It doesn't wear down in creative mode. @param {Player} player @param {Hammer} hammer @param {number} amount @returns {Hammer} */
export function wearDown(player, hammer, amount) {
    if (isCreative(player)) return hammer;
    const after = { ...hammer, damage: hammer.damage + amount };
    if (isBroken(after)) showBreaking(player);
    return after;
}

/** Takes a charge out of the hammer in the hand. @param {Player} player @param {Hammer} hammer @param {number} wears how much that wears it down */
export const spend = (player, hammer, wears) => hold(player, wearDown(player, { ...hammer, charge: hammer.charge - 1 }, wears));

/** Everybody can see and hear that it broke. @param {Player} player */
function showBreaking(player) {
    const place = add(add(eyes(player), times(player.getViewDirection(), 0.6)), { x: 0, y: -0.3, z: 0 });
    playSound(player.dimension, "random.break", place, { volume: 0.8, pitch: 0.8 + Math.random() * 0.4 });
    showParticle(player.dimension, "quality_of_life:hammer_chips", place);
}

/** @param {Player} player */
export const sayBroken = (player) => player.onScreenDisplay.setActionBar(describeBroken());

/** To the right side of a player, or to the left one if the number is negative. @param {Player} player @param {number} far @returns {Vector3} */
export function beside(player, far) {
    const way = player.getRotation().y * Math.PI / 180;
    return { x: -Math.cos(way) * far, y: 0, z: -Math.sin(way) * far };
}

/**
 * Blows wear it down, and the game would destroy it in the end. It breaks before that, and then nothing wears it down any more.
 * @type {import("@minecraft/server").ItemCustomComponent}
 */
export const hammer = {
    onBeforeDurabilityDamage(event) {
        const { attackingEntity, itemStack } = event;
        if (!itemStack) return;
        const now = read(itemStack);
        if (itemStack.typeId === BROKEN || isBroken(now)) event.durabilityDamage = 0;
        else if (isBroken({ ...now, damage: now.damage + event.durabilityDamage })) {
            event.durabilityDamage = WORN - now.damage;
            const player = /** @type {Player} */ (attackingEntity);
            system.run(() => {
                if (!player.isValid) return;
                showBreaking(player);
                tidy(player, player.selectedSlotIndex);
            });
        }
    },
};
