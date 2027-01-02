// Where ferrite caves are. The game puts a hidden block into the ground of new cherry groves and pale gardens (gen/ferrite.py), and each one of them becomes a cave. What became of it is remembered here.
import { world } from "@minecraft/server";
import { isNearLand, startIn } from "../lib/buildings.js";
import { MOSS, PETALS } from "./land.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */
/** What one can see of a cave from above. Without a sign it is the ground right above its biggest room. @typedef {{sign?: "opening" | "spike", at: Vector3, ahead?: Place, room: Vector3, middle: Place, size: number}} Cave */
/** A cave that is only half done, so that it goes on in the same way. As long as it isn't begun it is only known how it will be, and nothing has changed there. @typedef {{number: number, plan: import("./plan.js").Plan, isBegun?: boolean}} Half */

/** What a cave lies below, and what grows there where light falls in. @typedef {{biomes: string[], placement: {spacing: number, separation: number, salt: bigint}, hasEmeralds: boolean, greens: Record<number, string>}} Kind */
/** As in gen/ferrite.py. Lengths in chunks. Pale gardens have fewer of them. @type {Kind[]} */
export const KINDS = [
    { biomes: ["minecraft:cherry_grove"], placement: { spacing: 9, separation: 4, salt: 73190462n }, hasEmeralds: true, greens: {} },
    { biomes: ["minecraft:pale_garden"], placement: { spacing: 10, separation: 4, salt: 51873206n }, hasEmeralds: false, greens: { [MOSS]: "minecraft:pale_moss_block", [PETALS]: "minecraft:pale_moss_carpet" } },
];
export const SEED = "quality_of_life:ferrite_cave_seed";
/** No two middles of caves are nearer to each other, in blocks. */
export const APART = 160;
/** How near such a biome has to be, as far as one can tell without the land. */
const NEAR = 32;
/** How long the side of the square is in which there is one place. @param {Kind} kind */
const sideOf = ({ placement }) => placement.spacing * 16;

/** @param {Place} place */
const nameOf = ({ x, z }) => `quality_of_life:ferrite_cave_${x}_${z}`;
/** What was worked out already for each kind: the place in every square, if the right land is there. @type {Map<Kind, Map<string, Place | undefined>>} */
const places = new Map(KINDS.map((kind) => [kind, new Map()]));

/** The place for a cave in a square, or nothing if other land is there. @param {Kind} kind @param {number} x @param {number} z */
function placeIn(kind, x, z) {
    const key = `${x} ${z}`, known = /** @type {Map<string, Place | undefined>} */ (places.get(kind));
    if (!known.has(key)) {
        const chunk = startIn(kind, x, z, BigInt(world.seed)), place = { x: chunk.x * 16, z: chunk.z * 16 };
        known.set(key, isNearLand(kind, world.getDimension("overworld"), place, 128, NEAR) ? place : undefined);
    }
    return known.get(key);
}

/** What a place lies in. @param {Place} place */
export const kindOf = ({ x, z }) => KINDS.find((kind) => {
    const place = placeIn(kind, Math.floor(x / sideOf(kind)), Math.floor(z / sideOf(kind)));
    return place?.x === x && place.z === z;
}) ?? KINDS[0];

/** All places for caves that are at most so many blocks away, the nearest first. @param {Place} from @param {number} far @param {number} [notNearer] */
export function* placesAround(from, far, notNearer = 0) {
    const found = [];
    for (const kind of KINDS) {
        const side = sideOf(kind);
        for (let x = Math.floor((from.x - far) / side); x <= Math.floor((from.x + far) / side); x++) {
            for (let z = Math.floor((from.z - far) / side); z <= Math.floor((from.z + far) / side); z++) {
                // No need to ask for squares that were seen before
                if (Math.max(Math.abs((x + 0.5) * side - from.x), Math.abs((z + 0.5) * side - from.z)) < notNearer - side) continue;
                const place = placeIn(kind, x, z);
                if (place) found.push({ ...place, away: Math.hypot(place.x - from.x, place.z - from.z) });
                yield;
            }
        }
    }
    return found.filter(({ away }) => away <= far && away >= notNearer).sort((a, b) => a.away - b.away);
}

/** How many letters a property can hold. */
export const LONGEST = 32767;
/** A plan has hundreds of balls, so they are remembered as numbers only, in this order, and then whether it is a way in. @type {("x" | "y" | "z" | "wide" | "deep" | "high" | "low")[]} */
const BALL = ["x", "y", "z", "wide", "deep", "high", "low"];

/** @param {Half} half */
const packed = ({ plan, ...more }) => ({ ...more, plan: { ...plan, balls: plan.balls.map((ball) => [...BALL.map((name) => ball[name]), ball.isWayIn ? 1 : 0]) } });
/** @param {ReturnType<typeof packed>} half @returns {Half} */
const unpacked = ({ plan, ...more }) => ({ ...more, plan: { ...plan, balls: plan.balls.map(([x, y, z, wide, deep, high, low, isWayIn]) => ({ x, y, z, wide, deep, high, low, ...(isWayIn && { isWayIn: true }) })) } });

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

/** As if nobody had been there yet. Only for tests. @param {Place} place */
export const forget = (place) => world.setDynamicProperty(nameOf(place));

/** All caves that were begun, but not finished when the world was closed. @returns {Place[]} */
export const unfinished = () => world.getDynamicPropertyIds().filter((id) => id.startsWith("quality_of_life:ferrite_cave_") && String(world.getDynamicProperty(id)).includes('"isBegun":true')).map((id) => {
    const [x, z] = id.slice("quality_of_life:ferrite_cave_".length).split("_").map(Number);
    return { x, z };
});

/** The middles of all caves that may be too near to a new one. They are there already, or it is known how they will be. @param {Place} place */
export function cavesAround(place) {
    const found = [];
    for (const kind of KINDS) {
        const side = sideOf(kind), x = Math.floor(place.x / side), z = Math.floor(place.z / side);
        for (let a = x - 2; a <= x + 2; a++) {
            for (let c = z - 2; c <= z + 2; c++) {
                const other = placeIn(kind, a, c), known = other && recall(other);
                if (isCave(known)) found.push(known.middle);
                else if (other && isHalf(known)) found.push({ x: other.x - (known.plan.half ?? 0) + known.plan.middle.x, z: other.z - (known.plan.half ?? 0) + known.plan.middle.z });
            }
        }
    }
    return found;
}
