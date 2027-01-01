// Two crossed katanas that are let down shove enemies back. That hurts nobody, but whoever attacks has to come back first.
import { system } from "@minecraft/server";
import { distanceToBox, isEnemy, isVictim } from "../elementals/foes.js";
import { attacks } from "../hammer/targets.js";
import { playSound } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { dot, minus } from "../lib/vectors.js";
import { isFriend, isPlayer } from "../lib/who.js";
import { canBeHurt, isAhead, isOpen, isSpared } from "./reach.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far it gets, in blocks, and how much further away than any place on them the feet of somebody big can be. */
const REACH = 4, BIG = 7;
/** How high above the feet of the player the blades are, and how high the eyes are above that. */
const WAIST = 0.9, EYES = 1;
/** How hard it pushes, and how high. That makes about 4 blocks on flat ground. Who is in the air already needs less to fly as far. */
const PUSH = 2.15, LIFT = 0.3, IN_AIR = 0.55;
/** Whoever gets so far in a tick was moved by it, in blocks. */
const MOVED = 0.05;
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
    const bodies = new Map(met.map(bodyOf).flatMap((body) => body ? [[body.id, body]] : []));
    const pushed = [...bodies.values()].map((body) => ({ body, from: body.location, way: push(player, body) }));
    // Some are too heavy for it, which shows a tick later
    system.run(() => {
        const moved = pushed.filter(({ body, from, way }) => body.isValid && (isPlayer(body) || dot(minus(body.location, from), way) > MOVED)).length;
        if (moved) playSound(dimension, "game.player.attack.strong", location);
        // A test can't hear it
        if (TESTING) system.sendScriptEvent("quality_of_life_test:shove", JSON.stringify({ player: player.id, moved }));
    });
}

/** Whoever rides flies back together with the mob that carries them. Nobody gets pushed out of a boat or a minecart or along with it, and no player off a horse. @param {Entity} other @returns {Entity | undefined} */
export function bodyOf(other) {
    /** @param {Entity} one */
    const mountOf = (one) => one.getComponent("minecraft:riding")?.entityRidingOn;
    let body = other;
    for (let mount = mountOf(other); mount; mount = mountOf(mount)) body = mount;
    return body === other || !isPlayer(other) && isVictim(body) ? body : undefined;
}

/** @param {Player} player @param {Entity} other @returns {Vector3} to where */
function push(player, other) {
    const turn = player.getRotation().y * Math.PI / 180, x = other.location.x - player.location.x, z = other.location.z - player.location.z, far = Math.hypot(x, z);
    const way = far > 0.01 ? { x: x / far, y: 0, z: z / far } : { x: -Math.sin(turn), y: 0, z: Math.cos(turn) };
    const force = PUSH * (other.isOnGround || other.isInWater ? 1 : IN_AIR);
    try {
        other.clearVelocity();
        other.applyKnockback({ x: way.x * force, z: way.z * force }, LIFT);
    } catch { /* nothing moves it */ }
    return way;
}
