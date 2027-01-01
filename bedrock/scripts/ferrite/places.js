// Where ferrite caves are. The game puts a hidden block into the ground of new cherry groves (gen/ferrite.py), and each one of them becomes a cave. What became of it is remembered here.
import { world } from "@minecraft/server";
import { isNearLand, startIn } from "../lib/buildings.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */
/** What one can see of a cave from above. Without a sign it is the ground right above its biggest room. @typedef {{sign?: "opening" | "spike", at: Vector3, ahead?: Place, room: Vector3, size: number}} Cave */
/** A cave that is only half done, so that it goes on in the same way. @typedef {{number: number, plan: import("./plan.js").Plan}} Half */

/** As in gen/ferrite.py. Lengths in chunks. */
export const KIND = { name: "ferritecave", biomes: ["minecraft:cherry_grove"], placement: { spacing: 10, separation: 4, salt: 73190462n } };
export const SEED = "quality_of_life:ferrite_cave_seed";
/** No two caves are nearer to each other, in blocks. */
export const APART = 160;
const SQUARE = KIND.placement.spacing * 16;
/** How near a cherry grove has to be, as far as one can tell without the land. */
const NEAR = 32;

/** @param {Place} place */
const nameOf = ({ x, z }) => `quality_of_life:ferrite_cave_${x}_${z}`;
/** What was worked out already: the place in every square, if it is in a grove. @type {Map<string, Place | undefined>} */
const places = new Map();

/** The place for a cave in a square, or nothing if there is no grove. @param {number} x @param {number} z */
function placeIn(x, z) {
    const key = `${x} ${z}`;
    if (!places.has(key)) {
        const chunk = startIn(KIND, x, z, BigInt(world.seed)), place = { x: chunk.x * 16, z: chunk.z * 16 };
        places.set(key, isNearLand(KIND, world.getDimension("overworld"), place, 128, NEAR) ? place : undefined);
    }
    return places.get(key);
}

/** All places for caves that are at most so many blocks away, the nearest first. @param {Place} from @param {number} far @param {number} [notNearer] */
export function* placesAround(from, far, notNearer = 0) {
    const found = [];
    for (let x = Math.floor((from.x - far) / SQUARE); x <= Math.floor((from.x + far) / SQUARE); x++) {
        for (let z = Math.floor((from.z - far) / SQUARE); z <= Math.floor((from.z + far) / SQUARE); z++) {
            // No need to ask for squares that were seen before
            if (Math.max(Math.abs((x + 0.5) * SQUARE - from.x), Math.abs((z + 0.5) * SQUARE - from.z)) < notNearer - SQUARE) continue;
            const place = placeIn(x, z);
            if (place) found.push({ ...place, away: Math.hypot(place.x - from.x, place.z - from.z) });
            yield;
        }
    }
    return found.filter(({ away }) => away <= far && away >= notNearer).sort((a, b) => a.away - b.away);
}

/** How many letters a property can hold. */
const LONGEST = 32767;
/** A plan has hundreds of balls, so they are remembered as numbers only, in this order, and then whether it is a way in. @type {("x" | "y" | "z" | "wide" | "deep" | "high" | "low")[]} */
const BALL = ["x", "y", "z", "wide", "deep", "high", "low"];

/** @param {Half} half */
const packed = ({ number, plan }) => ({ number, plan: { ...plan, balls: plan.balls.map((ball) => [...BALL.map((name) => ball[name]), ball.isWayIn ? 1 : 0]) } });
/** @param {ReturnType<typeof packed>} half @returns {Half} */
const unpacked = ({ number, plan }) => ({ number, plan: { ...plan, balls: plan.balls.map(([x, y, z, wide, deep, high, low, isWayIn]) => ({ x, y, z, wide, deep, high, low, ...(isWayIn && { isWayIn: true }) })) } });

/** What is known about a place: a cave, one that is half done, or null if there is none. Undefined if nobody was there yet. @param {Place} place @returns {Cave | Half | null | undefined} */
export function recall(place) {
    const saved = world.getDynamicProperty(nameOf(place));
    if (typeof saved !== "string") return undefined;
    const what = JSON.parse(saved);
    return what && "plan" in what ? unpacked(what) : what;
}

/** @param {Place} place @param {Cave | Half | null} what */
export function remember(place, what) {
    const text = JSON.stringify(isHalf(what) ? packed(what) : what);
    // A plan that is too long isn't worth it. Such a cave only starts anew if the world is closed in the second in which it is put there.
    if (text.length <= LONGEST) world.setDynamicProperty(nameOf(place), text);
}

/** @param {Cave | Half | null | undefined} what @returns {what is Cave} */
export const isCave = (what) => Boolean(what && "room" in what);
/** @param {Cave | Half | null | undefined} what @returns {what is Half} */
export const isHalf = (what) => Boolean(what && "plan" in what);

/** All caves that were not finished when the world was closed. @returns {Place[]} */
export const unfinished = () => world.getDynamicPropertyIds().filter((id) => id.startsWith("quality_of_life:ferrite_cave_") && String(world.getDynamicProperty(id)).includes('"plan"')).map((id) => {
    const [x, z] = id.slice("quality_of_life:ferrite_cave_".length).split("_").map(Number);
    return { x, z };
});

/** Whether another cave is too near. @param {Place} place */
export function isCrowded(place) {
    const reach = Math.ceil(APART / SQUARE), [x, z] = [Math.floor(place.x / SQUARE), Math.floor(place.z / SQUARE)];
    for (let a = x - reach; a <= x + reach; a++) {
        for (let c = z - reach; c <= z + reach; c++) {
            const other = placeIn(a, c);
            if (other && (other.x !== place.x || other.z !== place.z) && Math.hypot(other.x - place.x, other.z - place.z) < APART && recall(other)) return true;
        }
    }
    return false;
}
