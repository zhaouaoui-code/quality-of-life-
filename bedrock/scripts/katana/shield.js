// What a shield stops, and where it comes from. The game only tells who did it.
import { EntityDamageCause as Cause, system, world } from "@minecraft/server";
import { placeOfBlast } from "../lib/blasts.js";
import { isHarming } from "../lib/harm.js";
import { worn } from "../lib/items.js";
import { minus, times } from "../lib/vectors.js";
import { isGuarding } from "./guarding.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("@minecraft/server").EntityDamageSource} Source */

const EXPLOSIONS = new Set([Cause.entityExplosion, Cause.blockExplosion, Cause.fireworks]);
/** Everything else gets past a shield, such as poison, falls, fire, lightning and the scream of a warden. */
const STOPPED = new Set([Cause.entityAttack, Cause.ramAttack, Cause.maceSmash, Cause.projectile, ...EXPLOSIONS]);
const BLOWS = new Set([Cause.entityAttack, Cause.ramAttack, Cause.maceSmash]);
/** They have an axe, or hit as hard as one. The game doesn't tell what a mob holds. */
const AXES = new Set(["minecraft:vindicator", "minecraft:piglin_brute", "minecraft:warden"]);
/** A shot that is slower than this, in blocks per tick, doesn't come from where it flies. One that explodes does that where it was so many ticks before. */
const FLIES = 0.05, BEFORE = 2;
/** How far the body of a player goes to any side, with a little room around it, in blocks. */
const SIDE = 0.45;

/** The last explosion: when and where it was. There can be several in a tick, and each one hurts everybody before the next one begins. @type {{tick: number, center: Vector3 | undefined, number: number}} */
const blast = { tick: -1, center: undefined, number: 0 };
world.beforeEvents.explosion.subscribe((event) => {
    if (!world.getAllPlayers().some(isGuarding)) return;
    const { source } = event;
    blast.tick = system.currentTick;
    blast.number++;
    blast.center = placeOfBlast() ?? (source?.isValid ? minus(source.location, times(source.getVelocity(), BEFORE)) : middleOf(event.getImpactedBlocks()));
});

/** @param {import("@minecraft/server").Block[]} blocks */
function middleOf(blocks) {
    if (!blocks.length) return undefined;
    const sum = { x: 0, y: 0, z: 0 };
    for (const { x, y, z } of blocks) {
        sum.x += x + 0.5;
        sum.y += y + 0.5;
        sum.z += z + 0.5;
    }
    return { x: sum.x / blocks.length, y: sum.y / blocks.length, z: sum.z / blocks.length };
}

/** Whether this is an explosion that has just begun. @param {Source} source */
const isBlast = ({ cause }) => EXPLOSIONS.has(cause) && blast.tick === system.currentTick;

/** From a player to where something comes from. @param {Player} player @param {Source} source @returns {Vector3 | undefined} nothing if nobody knows */
export function wayTo(player, source) {
    const { damagingEntity: by, damagingProjectile: shot } = source;
    if (isBlast(source)) return blast.center && minus(blast.center, player.location);
    if (shot?.isValid) {
        // It can be past the player already
        const { x, y, z } = shot.getVelocity();
        return Math.hypot(x, z) > FLIES ? { x: -x, y: -y, z: -z } : minus(shot.location, player.location);
    }
    return by?.isValid ? minus(by.location, player.location) : undefined;
}

/** Whether a shield that the player holds up would stop it. @param {Player} player @param {Source} source */
export function meetsShield(player, source) {
    if (!STOPPED.has(source.cause)) return false;
    const way = wayTo(player, source), turn = player.getRotation().y * Math.PI / 180;
    /** @param {Vector3} place */
    const ahead = ({ x, z }) => z * Math.cos(turn) - x * Math.sin(turn);
    if (!way) return true;
    const far = Math.hypot(way.x, way.z), shot = source.damagingProjectile;
    if (ahead(way) > -0.001 * far) return true;
    // Whoever shoots from close by, almost beside the player, can hit the front of them from a little behind. So it also counts where the shot was a block before that
    return !isBlast(source) && shot?.isValid === true && Math.min(ahead(minus(shot.location, player.location)), SIDE) + ahead(way) / far > 0;
}

/** The same for everything that one attacker or one explosion does, and another one for everybody else. @param {Source} source */
export const attackerOf = (source) => isBlast(source) ? `blast ${blast.number}` : (source.damagingProjectile ?? source.damagingEntity)?.id ?? "";

/** Whether somebody hits with what is in their hand, or with their body. What they threw can do the rest far away from them, such as the quake of a graze ball. Only the event before the damage can ask. @param {Source} source */
export const isBlow = ({ cause, damagingProjectile: shot }) => BLOWS.has(cause) && !shot && !isHarming();

/** Whether a hit keeps others from using their shield for a while. @param {Source} source */
export function breaksShields(source) {
    const { damagingEntity: by } = source;
    return isBlow(source) && by?.isValid === true && (AXES.has(by.typeId) || worn(by)?.hasTag("minecraft:is_axe") === true);
}
