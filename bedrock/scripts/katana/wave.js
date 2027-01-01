// The low wave of water that bursts out of two crossed katanas when they are let down. It hurts nobody and leaves no water behind, but whoever attacks has to come back first.
import { distanceToBox, isEnemy } from "../elementals/foes.js";
import { attacks } from "../hammer/targets.js";
import { isAlive, isFriend, isPlayer } from "../lib/who.js";
import { showWave } from "./guard_looks.js";
import { canBeHurt, isAhead, isOpen, isSpared } from "./reach.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

/** How far it gets, in blocks, and how much further away than any place on them the feet of somebody big can be. */
const REACH = 4, BIG = 7;
/** How high above the feet of the player it begins, and how high the eyes are above that. */
const WAIST = 0.9, EYES = 1;
/** How hard it pushes, and how high. That makes about 4 blocks on flat ground. */
const PUSH = 1.3, LIFT = 0.35;
/** The game doesn't know by itself that nothing moves these. */
const HEAVY = new Set(["minecraft:ender_dragon", "minecraft:wither"]);
/** What lies around in great numbers. */
const LITTER = ["minecraft:item", "minecraft:xp_orb"];

/** Monsters, whoever is after the player, and other players. @param {Player} player @param {Entity} other */
function isMeant(player, other) {
    if (other.id === player.id || HEAVY.has(other.typeId) || !canBeHurt(other)) return false;
    if (attacks(player, other)) return !isFriend(player, other) && !other.getComponent("minecraft:leashable")?.isLeashed;
    return (isEnemy(other) || isPlayer(other)) && !isSpared(player, other);
}

/** @param {Player} player */
export function wave(player) {
    const { dimension, location } = player, eyes = player.getHeadLocation(), waist = { ...location, y: location.y + WAIST };
    showWave(player);
    const met = dimension.getEntities({ location: waist, maxDistance: REACH + BIG, excludeTypes: LITTER })
        .filter((other) => isMeant(player, other) && distanceToBox(other, waist) <= REACH && isAhead(player, eyes, other) && isOpen(eyes, other, REACH + EYES));
    // Whoever rides flies back together with what carries them
    const moved = met.map((other) => other.getComponent("minecraft:riding")?.entityRidingOn ?? other);
    for (const other of new Map(moved.map((entity) => [entity.id, entity])).values()) push(player, other);
}

/** @param {Player} player @param {Entity} other */
function push(player, other) {
    if (!isAlive(other)) return;
    const turn = player.getRotation().y * Math.PI / 180, x = other.location.x - player.location.x, z = other.location.z - player.location.z, far = Math.hypot(x, z);
    const way = far > 0.01 ? { x: x / far, z: z / far } : { x: -Math.sin(turn), z: Math.cos(turn) };
    try {
        other.clearVelocity();
        other.applyKnockback({ x: way.x * PUSH, z: way.z * PUSH }, LIFT);
    } catch { /* nothing moves it */ }
}
