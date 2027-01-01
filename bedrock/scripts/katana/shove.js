// Two crossed katanas that are let down shove enemies back. That hurts nobody, but whoever attacks has to come back first.
import { system } from "@minecraft/server";
import { distanceToBox, isEnemy } from "../elementals/foes.js";
import { attacks } from "../hammer/targets.js";
import { playSound } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { isAlive, isFriend, isPlayer } from "../lib/who.js";
import { canBeHurt, isAhead, isOpen, isSpared } from "./reach.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

/** How far it gets, in blocks, and how much further away than any place on them the feet of somebody big can be. */
const REACH = 4, BIG = 7;
/** How high above the feet of the player the blades are, and how high the eyes are above that. */
const WAIST = 0.9, EYES = 1;
/** How hard it pushes, and how high. That makes about 4 blocks on flat ground. Who is in the air already needs less to fly as far. */
const PUSH = 2.05, LIFT = 0.35, IN_AIR = 0.55;
/** The game doesn't know by itself that nothing moves these. */
export const HEAVY = new Set(["minecraft:ender_dragon", "minecraft:wither"]);
/** What lies around in great numbers. */
const LITTER = ["minecraft:item", "minecraft:xp_orb"];

/** Monsters, whoever is after the player, and other players. @param {Player} player @param {Entity} other */
export function isMeant(player, other) {
    if (other.id === player.id || !canBeHurt(other)) return false;
    if (attacks(player, other)) return !isFriend(player, other) && !other.getComponent("minecraft:leashable")?.isLeashed;
    return (isEnemy(other) || isPlayer(other)) && !isSpared(player, other);
}

/** @param {Player} player */
export function shove(player) {
    const { dimension, location } = player, eyes = player.getHeadLocation(), waist = { ...location, y: location.y + WAIST };
    const met = dimension.getEntities({ location: waist, maxDistance: REACH + BIG, excludeTypes: LITTER })
        .filter((other) => !HEAVY.has(other.typeId) && isMeant(player, other) && distanceToBox(other, waist) <= REACH && isAhead(player, eyes, other) && isOpen(eyes, other, REACH + EYES));
    // Whoever rides flies back together with what carries them
    const moved = met.map((other) => other.getComponent("minecraft:riding")?.entityRidingOn ?? other);
    for (const other of new Map(moved.map((entity) => [entity.id, entity])).values()) push(player, other);
    if (moved.length) playSound(dimension, "game.player.attack.strong", location);
    // A test can't hear it
    if (TESTING) system.sendScriptEvent("quality_of_life_test:shove", JSON.stringify({ player: player.id, moved: moved.length }));
}

/** @param {Player} player @param {Entity} other */
function push(player, other) {
    if (!isAlive(other)) return;
    const turn = player.getRotation().y * Math.PI / 180, x = other.location.x - player.location.x, z = other.location.z - player.location.z, far = Math.hypot(x, z);
    const way = far > 0.01 ? { x: x / far, z: z / far } : { x: -Math.sin(turn), z: Math.cos(turn) };
    const force = PUSH * (other.isOnGround || other.isInWater ? 1 : IN_AIR);
    try {
        other.clearVelocity();
        other.applyKnockback({ x: way.x * force, z: way.z * force }, LIFT);
    } catch { /* nothing moves it */ }
}
