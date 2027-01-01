// The ground slam: the hammer goes up, and smashes down on the ground a moment later.
import { world } from "@minecraft/server";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { showArcs } from "../lightning/stun.js";
import { stopFall } from "./falls.js";
import { findCharged, rest, rests, spend } from "./hand.js";
import { showSlam, throwDust } from "./looks.js";
import { play } from "./poses.js";
import { findWall } from "./rays.js";
import { distanceOnGround, findFoes, hurt } from "./strike.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far it reaches. */
const RADIUS = 5, HEIGHT = 3;
/** Five hearts for everyone, no matter how far away. */
const DAMAGE = 10;
/** First the hammer goes up, and after this many ticks it hits the ground. */
const WINDUP = 7;
/** How far above the ground a player can be: a jump, and a little more. */
const DROP = 3;
const PAUSE = 30;
/** This long before the hit, someone in the air is pulled down. */
const PULL_TICKS = 2, PULL_SPEED = 1.5;
/** How much it wears the hammer down. */
const WEAR = 2;
/** For how long lightning runs over those who were hit. */
const ARCS = 30;

/** Who lifts the hammer, and the ticks until it hits. @type {Map<string, {player: Player, left: number}>} */
const lifted = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => void lifted.delete(playerId));

/** @param {Player} player */
export const isSlamming = (player) => lifted.has(player.id);
/** @param {Player} player */
export const stopSlam = (player) => void lifted.delete(player.id);

/** Lifts the hammer for a slam if the player can do that right now. @param {Player} player */
export function trySlam(player) {
    if (rests(player) || lifted.has(player.id) || !findCharged(player) || !findGroundOrTell(player)) return;
    rest(player, PAUSE);
    play(player, "slam");
    stopFall(player);
    playSound(player.dimension, "game.player.attack.strong", player.location, { volume: 0.7, pitch: 0.6 });
    lifted.set(player.id, { player, left: WINDUP });
}

/** One tick further. Returns whether the hammer is still up. @param {{player: Player, left: number}} slam */
function goOn(slam) {
    const { player } = slam;
    // The hammer may not be in the hand any more
    const hammer = player.isValid ? findCharged(player) : undefined;
    if (!hammer) return false;
    slam.left--;
    stopFall(player);
    // They may have jumped off an edge since then. Nobody wants to be pulled into the void, and they may still reach the other side.
    if (slam.left === PULL_TICKS && !player.isOnGround && !player.hasComponent("minecraft:riding") && findGround(player, DROP + PULL_TICKS * PULL_SPEED)) {
        player.applyImpulse({ x: 0, y: -PULL_SPEED - player.getVelocity().y, z: 0 });
    }
    if (slam.left > 0) return true;
    // Only now it loses a charge
    const ground = findGroundOrTell(player);
    if (ground) {
        spend(player, hammer, WEAR);
        smash(player, ground);
    }
    return false;
}
every(1, () => {
    for (const [id, slam] of lifted) if (!goOn(slam)) lifted.delete(id);
});

/** @param {Player} player */
function findGroundOrTell(player) {
    const ground = findGround(player, DROP);
    if (!ground) player.onScreenDisplay.setActionBar({ translate: "block.quality_of_life.thors_hammer.no_ground" });
    return ground;
}

/** The place that a player would hit, or nothing if they are higher up in the air than this. @param {Player} player @param {number} far @returns {Vector3 | undefined} */
function findGround(player, far) {
    /** @type {Entity} */
    let body = player;
    for (let i = 0; i < 5; i++) body = body.getComponent("minecraft:riding")?.entityRidingOn ?? body;
    const feet = body.location;
    return body.isOnGround ? feet : findWall(player.dimension, { ...feet, y: feet.y + 0.1 }, { ...feet, y: feet.y - far })?.place;
}

/** @param {Player} player @param {Vector3} center */
function smash(player, center) {
    const { dimension } = player;
    for (const victim of findFoes(player, center, RADIUS, HEIGHT)) {
        const way = { x: victim.location.x - center.x, z: victim.location.z - center.z };
        const power = 1 - distanceOnGround(center, victim) / RADIUS;
        if (!hurt(player, victim, DAMAGE) || !victim.isValid) continue;
        showArcs(victim, ARCS);
        push(victim, Math.hypot(way.x, way.z) < 0.01 ? player.getViewDirection() : way, power);
    }
    throwDust(dimension, center, 100, 0);
    throwDust(dimension, center, 200, 3.5);
    showSlam(dimension, center);
    playSound(dimension, "mace.heavy_smash_ground", center, { volume: 1, pitch: 1 });
    playSound(dimension, "ambient.weather.lightning.impact", center, { volume: 1.5, pitch: 0.9 });
    playSound(dimension, "ambient.weather.thunder", center, { volume: 1.5, pitch: 1.3 });
}

/** Throws someone away from the middle, and up into the air. @param {Entity} victim @param {{x: number, z: number}} way @param {number} power */
function push(victim, { x, z }, power) {
    const far = Math.max(Math.hypot(x, z), 0.01), speed = (0.7 + 0.8 * power) / 0.4;
    try {
        // The game gives 0.4 blocks per tick for each 1 of it, and looks how heavy somebody is
        victim.clearVelocity();
        victim.applyKnockback({ x: x / far * speed, z: z / far * speed }, 0.35 + 0.25 * power);
    } catch { /* nothing moves it */ }
}
