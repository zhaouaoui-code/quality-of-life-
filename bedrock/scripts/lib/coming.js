// Who comes near to a place where something should grow, and how soon, and whether somebody would see it grow. So everything is there before anybody gets there, also for those who ride or fly.
import { system, world } from "@minecraft/server";
import { sees } from "./places.js";
import { distance, dot, minus } from "./vectors.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */

/** How far somebody gets in a tick who walks, and from how far on he comes so fast that it looks ahead of him. Who gets farther than the last was brought there. */
const WALK = 0.2, FAST = 0.35, FASTEST = 4;
/** How far ahead it looks for somebody who flies with elytra and rockets, so many blocks in a tick, and how often it looks where somebody is, both in ticks. Who rides needs much less: he comes past less in the same time, and has more time for what is around him already. */
const AHEAD = 1500, FLYING = 1.5, OFTEN = 20;
/** How much longer what is right behind somebody can wait who walks. */
const BEHIND = 3;
/** Somebody who is so near hears or notices it, wherever he looks. */
const TOO_NEAR = 12;
/** What is farther away from the middle of what he sees than this isn't on his screen: about 75 degrees. */
const ASIDE = 0.25;

/** Where everybody was a moment ago, and how far he got in each tick since the time before that, if he was there already. @type {Map<string, Place & {tick: number, way?: Place}>} */
const before = new Map();

/** Everybody in the Overworld, and how far he gets in each tick. Who has just come doesn't count until that is known, because who flies on needs other things than who stays. */
function travelers() {
    const now = system.currentTick, players = world.getDimension("overworld").getPlayers(), ids = new Set(players.map(({ id }) => id));
    for (const id of before.keys()) if (!ids.has(id)) before.delete(id);
    return players.flatMap(({ id, location: { x, z } }) => {
        const last = before.get(id);
        if (last && now - last.tick < OFTEN) return last.way ? { x, z, way: last.way } : [];
        if (!last) {
            before.set(id, { x, z, tick: now });
            return [];
        }
        const way = { x: (x - last.x) / (now - last.tick), z: (z - last.z) / (now - last.tick) };
        const here = { x, z, tick: now, way: Math.hypot(way.x, way.z) < FASTEST ? way : { x: 0, z: 0 } };
        before.set(id, here);
        return here;
    });
}

/** Where somebody is who doesn't get farther than that in a tick, and where he will be soon and later if he is fast. @param {number} [fastest] */
const spots = (fastest = Infinity) => travelers().filter(({ way }) => Math.hypot(way.x, way.z) <= fastest).flatMap(({ x, z, way }) => {
    const speed = Math.hypot(way.x, way.z), ahead = AHEAD * Math.min(1, speed / FLYING) ** 2;
    return (speed > FAST ? [0, ahead / 2, ahead] : [0]).map((ticks) => ({ from: { x: x + way.x * ticks, z: z + way.z * ticks }, x, z, way }));
});

/** In how many ticks somebody sees what is at a place. Less than 0 if he could see it already, and the nearest of those is the first. Who walks may turn round and go there, but what is behind him can wait much longer. Who is fast goes straight on, and never sees what he only passes. @param {Place} place @param {ReturnType<typeof spots>[number]} spot @param {number} sight from how far away one sees it */
function soonAt(place, { x, z, way }, sight) {
    const far = { x: place.x - x, z: place.z - z }, away = Math.hypot(far.x, far.z), speed = Math.hypot(way.x, way.z);
    if (away <= sight) return (away - sight) / WALK;
    const along = far.x * way.x + far.z * way.z;
    if (speed <= FAST) return (away - sight) / Math.max(speed, WALK) * (1 + BEHIND * (1 - along / away / Math.max(speed, WALK)) / 2);
    const ahead = along / speed, beside = Math.sqrt(Math.max(0, away ** 2 - ahead ** 2));
    // What he passes without seeing it can wait until he comes back or stops
    return ahead < 0 || beside >= sight ? Infinity : (ahead - Math.sqrt(sight ** 2 - beside ** 2)) / speed;
}

/** Whether anybody still comes to a place. Who flies has often turned away or passed it until its turn comes. @param {Place} place @param {number} far @param {number} sight @param {number} [fastest] see placesToCome() */
export const isOnTheWay = (place, far, sight, fastest) => spots(fastest).some((spot) => Math.hypot(spot.from.x - place.x, spot.from.z - place.z) <= far && soonAt(place, spot, sight) < Infinity);

/**
 * All places near players, and near to where those will be soon who are fast. The first is the one that somebody sees first, `soon` is in how many ticks.
 * @template {Place} P @param {(from: Place, far: number) => Generator<void, P[], void>} placesAround @param {number} far @param {number} sight from how far away one sees what grows there @param {number} [fastest] who gets farther than that in a tick doesn't count @returns {Generator<void, (P & {soon: number})[], void>}
 */
export function* placesToCome(placesAround, far, sight, fastest) {
    /** @type {Map<string, P & {soon: number}>} */
    const found = new Map();
    for (const spot of spots(fastest)) {
        for (const place of yield* placesAround(spot.from, far)) {
            const key = `${place.x} ${place.z}`, soon = soonAt(place, spot, sight);
            if (soon < (found.get(key)?.soon ?? Infinity)) found.set(key, { ...place, soon });
        }
    }
    return [...found.values()].sort((a, b) => a.soon - b.soon);
}

/**
 * Does something at all these places, unless it is being done there already or still waits. Then it only hears how soon somebody needs it now.
 * @template {Place & {soon: number}} P @param {Map<string, import("./slowly.js").Need>} asked what it does already, by place @param {P[]} places
 * @param {(place: P, need: import("./slowly.js").Need) => Promise<any>} visit what comes out of it is undefined if that isn't possible now @param {(place: P) => void} failed what is done then, or if it goes wrong. Without a pause the next look would try it again
 */
export function askFor(asked, places, visit, failed) {
    for (const place of places) {
        const key = `${place.x} ${place.z}`, when = system.currentTick + place.soon, known = asked.get(key);
        if (known) {
            // What somebody waits for already goes first
            known.when = place.soon > 0 ? when : Math.min(known.when, when);
            continue;
        }
        const need = { when };
        asked.set(key, need);
        visit(place, need).catch((error) => console.error(`${key}: ${error} ${error instanceof Error ? error.stack : ""}`)).then((what) => void (what === undefined && failed(place))).finally(() => asked.delete(key));
    }
}

/** Whether somebody would see it if something changed at one of these places. @param {Vector3[]} places @param {number} far from farther away nobody notices it @param {string} [asker] the id of a player who has asked for it with a command and is brought there right after that. He doesn't count, or else what he looks towards would never come */
export const isSeen = (places, far, asker) => world.getDimension("overworld").getPlayers().some((player) => {
    if (player.id === asker) return false;
    const eyes = player.getHeadLocation(), looks = player.getViewDirection();
    return places.some((place) => {
        const away = distance(place, eyes);
        return away < TOO_NEAR || away < far && dot(minus(place, eyes), looks) > ASIDE * away && sees(player.dimension, eyes, place);
    });
});
