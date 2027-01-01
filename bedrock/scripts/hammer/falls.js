// A slam and a leap stop a fall, so the game counts from too high up. Here it is known where the fall began.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { changeDamage } from "../lib/hits.js";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isOut, isPlayer } from "../lib/who.js";
import { isInside } from "./rays.js";
import { throwDust } from "./looks.js";
import { distanceOnGround, findFoes, hurt } from "./strike.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{player: Player, top: number, since: number, leapt: boolean}} Fall top: how high up it began. since: when they left the ground. leapt: whether they can land on somebody. */

/** Blocks that nobody feels. */
const SAFE = 3;
/** The most that a landing does to each of those below. A slam does more than twice as much. */
const MOST_DAMAGE = 4;
const MOST_VICTIMS = 4;
/** How far around the player they can be. */
const RADIUS = 2.5, HEIGHT = 1.5;
/** Someone counts as below the player if they are this close to them. They may have moved since the player aimed at them. */
const ROOM = 0.5;
/** So long after the start nobody is caught: they may not even have taken off yet. */
export const RISE = 17;

/** @type {Map<string, Fall>} */
const falls = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => void falls.delete(playerId));

/** The fall of a player begins here. @param {Player} player @param {boolean} [leaps] */
export function stopFall(player, leaps = false) {
    const now = system.currentTick, known = falls.get(player.id);
    falls.set(player.id, { player, top: player.location.y, since: leaps || !known ? now : known.since, leapt: leaps || known?.leapt === true });
}

/** @param {Fall} fall */
const damageOf = ({ player, top }) => Math.floor(top - player.location.y + 1e-6 - SAFE);

/**
 * Somebody hits the ground. If that was a leap and there is somebody below, those take the damage.
 * @param {Fall} fall
 * @returns {(() => void) | undefined} what happens then, or nothing if the damage stays with the player
 */
function land(fall) {
    const { player } = fall, damage = Math.min(damageOf(fall), MOST_DAMAGE);
    if (!fall.leapt || damage <= 0 || player.getGameMode() === "Spectator") return undefined;
    const feet = player.location, { dimension } = player, body = player.getAABB();
    const foes = findFoes(player, feet, RADIUS, HEIGHT).filter((foe) => !isPlayer(foe) || !isOut(/** @type {Player} */ (foe))).sort((a, b) => distanceOnGround(feet, a) - distanceOnGround(feet, b));
    const isBelow = (/** @type {Entity} */ foe) => {
        const { center, extent } = foe.getAABB();
        return isInside({ center, extent: { x: extent.x + body.extent.x, y: extent.y + body.extent.y, z: extent.z + body.extent.z } }, body.center, ROOM);
    };
    if (!foes.some(isBelow)) return undefined;
    return () => {
        // Unlike the smash of a mace it pushes nobody away
        for (const foe of foes.slice(0, MOST_VICTIMS)) hurt(player, foe, damage);
        throwDust(dimension, feet, 80, 0);
        playSound(dimension, "quality_of_life.smash", feet);
    };
}

world.beforeEvents.entityHurt.subscribe((event) => {
    if (event.damageSource.cause !== EntityDamageCause.fall || !isPlayer(event.hurtEntity)) return;
    const fall = falls.get(event.hurtEntity.id);
    if (!fall) return;
    const landing = land(fall);
    falls.delete(event.hurtEntity.id);
    changeDamage(event, (damage) => Math.min(damage, damageOf(fall)));
    if (landing) system.run(landing);
    if (landing || event.damage <= 0) event.cancel = true;
});

/** Whether they are not falling any more, although they may not have felt the ground. @param {Player} player */
const isCaught = (player) => player.isInWater || player.isClimbing || player.isGliding || player.isFlying || player.hasComponent("minecraft:riding") || (player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0;

every(1, () => {
    for (const [id, fall] of falls) {
        const { player } = fall;
        if (!player.isValid) {
            falls.delete(id);
            continue;
        }
        fall.top = Math.max(fall.top, player.location.y);
        if (system.currentTick - fall.since < (fall.leapt ? RISE : 2)) continue;
        // Where nothing hurts when one falls, such as in creative mode, those below still feel it
        if (player.isOnGround) land(fall)?.();
        if (player.isOnGround || isCaught(player)) falls.delete(id);
    }
});
