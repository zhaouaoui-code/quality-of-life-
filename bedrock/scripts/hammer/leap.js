// The leap: lightning pulls the hammer up, and whoever holds it.
import { system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, eyes } from "../lib/vectors.js";
import { sparks } from "../lightning/looks.js";
import { stopCharging } from "./bolt.js";
import { RISE, stopFall } from "./falls.js";
import { beside, findCharged, held, rest, rests, spend } from "./hand.js";
import { showBolt } from "./looks.js";
import { play } from "./poses.js";
import { findWall } from "./rays.js";
import { isSlamming, stopSlam } from "./slam.js";
import { isBroken } from "./stack.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How high they get, in blocks, and the speed that this takes, in blocks per tick. */
const HEIGHT = 12, SPEED = 1.5;
/** It is over before they are down again, so that they can slam the ground when they land. */
const PAUSE = 20;
/** How much space there has to be over their head, and how tall they are. */
const ROOM = 1, TALL = 1.8;
const STICKY = new Set(["minecraft:web", "minecraft:sweet_berry_bush", "minecraft:powder_snow"]);

/** Who is on their way up, and since when. @type {Map<string, {player: Player, since: number}>} */
const leaping = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => void leaping.delete(playerId));

/** Whether the hammer pulls them up right now. @param {Player} player */
export const isLeaping = (player) => leaping.has(player.id);

/** Pulls the player up if they can do that right now. @param {Player} player */
export function tryLeap(player) {
    // Whoever jumps first and then sneaks has already lifted the hammer for a slam
    const lifted = isSlamming(player), hammer = findCharged(player);
    if (!hammer || (!lifted && rests(player)) || player.isFlying || player.isGliding || player.hasComponent("minecraft:riding")) return;
    const problem = findProblem(player);
    if (problem) {
        // If it can't be a leap, it still is a slam
        if (!lifted) showMessage(player, { translate: `block.quality_of_life.thors_hammer.${problem}` });
        return;
    }
    stopSlam(player);
    stopCharging(player, true);
    showMessage(player, "");
    spend(player, hammer, 1);
    rest(player, PAUSE);
    show(player);
    stopFall(player, true);
    move(player, SPEED);
    play(player, "leap");
    leaping.set(player.id, { player, since: system.currentTick });
}

/** What keeps them on the ground. @param {Player} player @returns {"stuck" | "no_room" | undefined} */
function findProblem(player) {
    const { dimension, location: feet } = player, { extent } = player.getAABB();
    const wide = extent.x - 0.01;
    const corners = [[-wide, -wide], [-wide, wide], [wide, -wide], [wide, wide]].map(([x, z]) => ({ x: feet.x + x, z: feet.z + z }));
    const levels = [0.01, 1, TALL - 0.01];
    if (corners.some(({ x, z }) => levels.some((high) => STICKY.has(blockAt(dimension, { x, y: feet.y + high, z })?.typeId ?? "")))) return "stuck";
    const head = feet.y + TALL;
    return [feet, ...corners].some(({ x, z }) => findWall(dimension, { x, y: head, z }, { x, y: head + ROOM - 0.01, z })) ? "no_room" : undefined;
}

/** They keep running in the same direction. @param {Player} player @param {number} speed */
function move(player, speed) {
    const { x, z } = player.getVelocity();
    // Otherwise a fall would take a part of it
    player.clearVelocity();
    // The game gives 0.4 blocks per tick for each 1 of it
    player.applyKnockback({ x: x / 0.4, z: z / 0.4 }, speed);
}

/** How fast they rise after this many ticks. @param {number} ticks */
function speedAfter(ticks) {
    let speed = SPEED;
    for (let i = 0; i < ticks; i++) speed = (speed - 0.08) * 0.98;
    return speed;
}

/** Lightning comes down to the hammer, and pulls it up. @param {Player} player */
function show(player) {
    const { dimension, location: feet } = player;
    const above = add(add(eyes(player), beside(player, 0.45)), { x: 0, y: 0.3, z: 0 }), sky = { ...above, y: above.y + HEIGHT + 2 };
    showBolt(dimension, above, findWall(dimension, above, sky)?.place ?? sky);
    showParticle(dimension, "minecraft:wind_explosion_emitter", { ...feet, y: feet.y + 0.2 });
    showParticle(dimension, "quality_of_life:leap_cloud", feet);
    sparks(dimension, { ...feet, y: feet.y + 0.3 }, 25, 0.8, 0.5);
    playSound(dimension, "item.trident.riptide_2", feet, { volume: 1, pitch: 1.1 });
    playSound(dimension, "quality_of_life.shock", feet, { volume: 0.8, pitch: 1.5 });
}

every(1, () => {
    for (const [id, { player, since }] of leaping) {
        const ticks = system.currentTick - since, hammer = player.isValid ? held(player) : undefined;
        if (!hammer || ticks >= RISE) {
            leaping.delete(id);
            continue;
        }
        // Whoever holds on to a ladder or a vine would only climb it
        if (ticks > 0 && player.isClimbing) move(player, speedAfter(ticks));
        // If this leap was the last thing it could do, it still pulls them up, but there is no lightning in it any more
        if (!isBroken(hammer)) sparks(player.dimension, add(add(eyes(player), beside(player, 0.4)), { x: 0, y: 0.9, z: 0 }), 3, 0.15, 0.3);
    }
});
