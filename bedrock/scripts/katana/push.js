// Two katanas push much less than one sword does, so that nobody flies out of reach of the cuts that are still to come.
import { distanceToBox } from "../elementals/foes.js";
import { isAlive } from "../lib/who.js";
import { REACH } from "./reach.js";
import { HEAVY } from "./shove.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

/** How much of the push of a sword is left. */
const SOFT = 1 / 3;
/** How high it goes, as a part of a block in the first tick. They hardly leave the ground. */
const LOW = 0.13;
/** Nobody is pushed further than until they are so close to the end of the player's reach, or the next click wouldn't get to them. And about how hard a push has to be for one block. */
const EDGE = 0.15, ONE_BLOCK = 0.66;
/** How much further a hit pushes somebody who runs, and for each level of knockback, if it does so by 1 otherwise. Any of the two takes half of the rest away, like in the game. */
const RUNNING = 1, EACH = 1.13, REST = 0.5;
/** How high the game throws somebody for knockback. */
const FLAT = 0.2, LIFT = 0.12, HIGHEST = 0.4;

/** How far a hit of the game pushes. @param {number} more */
const normal = (more) => more ? REST + more : 1;

/**
 * Takes back how the game has just pushed somebody for a hit, and pushes them a little instead. Knockback does as much as ever, and who runs comes after them.
 * @param {Player} player @param {Entity} target @param {{runs?: boolean, level?: number}} [hit] runs: whether the player ran. level: how much knockback the katana has.
 */
export function pushSoftly(player, target, { runs = false, level = 0 } = {}) {
    if (!isAlive(target) || HEAVY.has(target.typeId)) return;
    const turn = player.getRotation().y * Math.PI / 180, x = target.location.x - player.location.x, z = target.location.z - player.location.z, far = Math.hypot(x, z);
    const way = far > 0.01 ? { x: x / far, z: z / far } : { x: -Math.sin(turn), z: Math.cos(turn) };
    const run = runs ? RUNNING : 0, knockback = level * EACH, room = Math.max(REACH - EDGE - distanceToBox(target, player.getHeadLocation()), 0);
    const soft = Math.min(SOFT, ONE_BLOCK * room) + (normal(run) - 1) * SOFT, force = soft + normal(run + knockback) - normal(run);
    try {
        target.clearVelocity();
        target.applyKnockback({ x: way.x * force, z: way.z * force }, level ? Math.min(FLAT + LIFT * (run + knockback), HIGHEST) : LOW * Math.min(soft / SOFT, 1));
    } catch { /* nothing moves it */ }
}
