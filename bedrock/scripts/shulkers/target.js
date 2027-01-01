import { system, world } from "@minecraft/server";
import { sees } from "../lib/places.js";
import { distance, dot, minus, normalize } from "../lib/vectors.js";
import { isCreative } from "../lib/items.js";
import { isPlayer } from "../lib/who.js";
import { isEnemy, isFoe } from "../elementals/foes.js";

/** Whom a shulker bullet follows: whoever is at the crosshair, or else the monster that is closest to it. */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far away somebody can be when it is thrown at them. */
const REACH = 32;
/** It also follows monsters that are only just beside the crosshair, up to this many degrees. */
const MOST_ASIDE = 12;
/** It counts as aimed at somebody if they are only just missed. */
const MARGIN = 0.3;
/** These are only angry when somebody hits them, so it isn't thrown at them by mistake. */
const PEACEFUL = new Set(["enderman", "zombie_pigman", "piglin", "piglin_brute"].map((name) => `minecraft:${name}`));
/** And these fight back when a player hits them. */
const FIGHTS_BACK = new Set([...PEACEFUL, ...["wolf", "bee", "iron_golem", "polar_bear", "llama", "trader_llama", "panda", "dolphin", "goat"].map((name) => `minecraft:${name}`)]);
/** For how many ticks somebody counts as an enemy after the last hit. */
const ANGRY = 400;

/** For each player: who fights with them, and when the last hit was. @type {Map<string, Map<string, number>>} */
const fights = new Map();
/** @param {Entity} player @param {Entity} other */
function remember(player, other) {
    const now = system.currentTick;
    const list = fights.get(player.id) ?? new Map();
    for (const [id, time] of list) if (now - time > ANGRY) list.delete(id);
    list.set(other.id, now);
    fights.set(player.id, list);
}
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity } }) => {
    if (!damagingEntity?.isValid || damagingEntity.id === hurtEntity.id) return;
    if (isPlayer(hurtEntity)) remember(hurtEntity, damagingEntity);
    else if (isPlayer(damagingEntity) && hurtEntity.isValid && FIGHTS_BACK.has(hurtEntity.typeId)) remember(damagingEntity, hurtEntity);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void fights.delete(playerId));

/** It never picks animals, villagers, peaceful players or those who are only angry when somebody hits them, unless it is thrown right at them. @param {Player} thrower @param {Entity} entity */
function isThreat(thrower, entity) {
    if (entity.getEffect("invisibility")) return false;
    if (system.currentTick - (fights.get(thrower.id)?.get(entity.id) ?? -Infinity) <= ANGRY) return !isPlayer(entity) || !isCreative(/** @type {Player} */ (entity));
    return isEnemy(entity) && !PEACEFUL.has(entity.typeId);
}

/** Whether a straight line runs through a box. @param {Vector3} from @param {Vector3} way @param {number} length @param {Vector3} center @param {Vector3} extent */
function runsThrough(from, way, length, center, extent) {
    let first = 0, last = length;
    for (const axis of /** @type {const} */ (["x", "y", "z"])) {
        const low = center[axis] - extent[axis] - MARGIN - from[axis], high = center[axis] + extent[axis] + MARGIN - from[axis];
        if (Math.abs(way[axis]) < 1e-9) {
            if (low > 0 || high < 0) return false;
            continue;
        }
        first = Math.max(first, Math.min(low / way[axis], high / way[axis]));
        last = Math.min(last, Math.max(low / way[axis], high / way[axis]));
    }
    return first <= last;
}

/** @param {Player} thrower @returns {Entity | undefined} */
export function findTarget(thrower) {
    const eye = thrower.getHeadLocation(), look = thrower.getViewDirection();
    const found = [];
    for (const entity of thrower.dimension.getEntities({ location: eye, maxDistance: REACH + 2 })) {
        if (!isFoe(thrower, entity)) continue;
        const { center, extent } = entity.getAABB();
        const far = distance(center, eye);
        if (far > REACH) continue;
        const aside = Math.acos(Math.min(Math.max(dot(normalize(minus(center, eye)), look), -1), 1)) * 180 / Math.PI;
        // The closest one at the crosshair comes before all those beside it.
        if (runsThrough(eye, look, REACH, center, extent)) found.push({ entity, score: far - REACH });
        else if (aside <= MOST_ASIDE && isThreat(thrower, entity)) found.push({ entity, score: aside });
    }
    return found.sort((a, b) => a.score - b.score).find(({ entity }) => sees(thrower.dimension, eye, entity.getHeadLocation()))?.entity;
}
