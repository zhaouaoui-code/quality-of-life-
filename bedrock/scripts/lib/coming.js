// Who comes near to a place where something should grow, and how soon, and whether somebody would see it grow. So everything is there before anybody gets there, also for those who ride or fly.
import { system, world } from "@minecraft/server";
import { sees } from "./places.js";
import { distance, dot, minus } from "./vectors.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */

/** How far somebody gets in a tick who walks, and from how far on he comes so fast that it looks ahead of him. Who gets farther than the last was brought there. */
const WALK = 0.2, FAST = 0.35, FASTEST = 4;
/** How far ahead it looks then, and how often it looks where somebody is, both in ticks. */
const AHEAD = 750, OFTEN = 20;
/** Somebody who is so near hears or notices it, wherever he looks. */
const TOO_NEAR = 12;
/** What is farther away from the middle of what he sees than this isn't on his screen: about 75 degrees. */
const ASIDE = 0.25;

/** Where everybody was a moment ago, and how far he got in each tick since the time before that. @type {Map<string, Place & {tick: number, way: Place}>} */
const before = new Map();

/** Everybody in the Overworld, and how far he gets in each tick. */
function travelers() {
    const now = system.currentTick, players = world.getDimension("overworld").getPlayers(), ids = new Set(players.map(({ id }) => id));
    for (const id of before.keys()) if (!ids.has(id)) before.delete(id);
    return players.map(({ id, location: { x, z } }) => {
        const last = before.get(id);
        if (last && now - last.tick < OFTEN) return { x, z, way: last.way };
        const way = last ? { x: (x - last.x) / (now - last.tick), z: (z - last.z) / (now - last.tick) } : { x: 0, z: 0 }, far = Math.hypot(way.x, way.z);
        const here = { x, z, tick: now, way: far < FASTEST ? way : { x: 0, z: 0 } };
        before.set(id, here);
        return here;
    });
}

/** Where somebody is who doesn't get farther than that in a tick, and where he will be soon and later if he is fast. @param {number} [fastest] */
const spots = (fastest = Infinity) => travelers().filter(({ way }) => Math.hypot(way.x, way.z) <= fastest).flatMap(({ x, z, way }) =>
    (Math.hypot(way.x, way.z) > FAST ? [0, AHEAD / 2, AHEAD] : [0]).map((ticks) => ({ from: { x: x + way.x * ticks, z: z + way.z * ticks }, x, z, way })));

/** Whether anybody still comes to a place. Who flies has often turned away or passed it until its turn comes. @param {Place} place @param {number} far @param {number} [fastest] */
export const isOnTheWay = ({ x, z }, far, fastest) => spots(fastest).some(({ from }) => Math.hypot(from.x - x, from.z - z) <= far);

/**
 * All places near players, and near to where those will be soon who are fast. The first is the one that somebody sees first, `soon` is in how many ticks.
 * @template {Place} P @param {(from: Place, far: number) => Generator<void, P[], void>} placesAround @param {number} far @param {number} sight from how far away one sees what grows there @param {number} [fastest] who gets farther than that in a tick doesn't count @returns {Generator<void, (P & {soon: number})[], void>}
 */
export function* placesToCome(placesAround, far, sight, fastest) {
    /** @type {Map<string, P & {soon: number}>} */
    const found = new Map();
    for (const { from, x, z, way } of spots(fastest)) {
        for (const place of yield* placesAround(from, far)) {
            const key = `${place.x} ${place.z}`, away = Math.hypot(place.x - x, place.z - z);
            const soon = Math.max(0, away - sight) / Math.max(WALK, ((place.x - x) * way.x + (place.z - z) * way.z) / (away || 1)), known = found.get(key);
            if (!known || soon < known.soon) found.set(key, { ...place, soon });
        }
    }
    return [...found.values()].sort((a, b) => a.soon - b.soon);
}

/** Whether somebody would see it if something changed at one of these places. @param {Vector3[]} places @param {number} far from farther away nobody notices it */
export const isSeen = (places, far) => world.getDimension("overworld").getPlayers().some((player) => {
    const eyes = player.getHeadLocation(), looks = player.getViewDirection();
    return places.some((place) => {
        const away = distance(place, eyes);
        return away < TOO_NEAR || away < far && dot(minus(place, eyes), looks) > ASIDE * away && sees(player.dimension, eyes, place);
    });
});
