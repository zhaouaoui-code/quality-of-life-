// Where there is gold and iron in the water of a river, and how much.
import { system } from "@minecraft/server";
import { biomeAt, blockAt } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { DUST, GOLD, GOLD_INGOT, IRON, IRON_INGOT, PIECES } from "./metal.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BiomeType} BiomeType */
/** @typedef {import("./metal.js").Metal} Metal */
/** @typedef {{biome: string, nugget: number, ingot: number, odds: number, most: number, dust: boolean, reach: number}} Deposit One in so many scoops has up to this many nuggets in it. reach: how far a river can be away from that biome. */

/** If a river is equally far from two of them, the first one counts. @type {Deposit[]} */
export const DEPOSITS = [
    { biome: "mesa", nugget: GOLD, ingot: GOLD_INGOT, odds: 4, most: 2, dust: false, reach: 32 },
    { biome: "desert", nugget: GOLD, ingot: GOLD_INGOT, odds: 8, most: 1, dust: false, reach: 32 },
    // They lie high up in the mountains, so few rivers come nearer
    { biome: "cherry_grove", nugget: IRON, ingot: IRON_INGOT, odds: 4, most: 2, dust: true, reach: 64 },
];
/** One in so many scoops has an ingot in it, or dust besides everything else. */
const INGOT_ODDS = 300, DUST_ODDS = 8;
/** Around a block of a river, these places are looked at. */
const RINGS = Array.from({ length: 8 }, (_, i) => (i + 1) * 8).map((away) => ({
    away, places: Array.from({ length: 16 }, (_, i) => ({ x: Math.round(Math.cos((i * Math.PI) / 8) * away), z: Math.round(Math.sin((i * Math.PI) / 8) * away) })),
}));
/** Within so many blocks a biome hardly ever changes. */
const CUBE = 4;
/** Deserts and mesas can begin in the water already, so far from where the biome of the river ends. It is as high as the sea there, where rivers are. */
const EDGE = 48, SEA = 62;
/** Around such water, these places are looked at, the nearest one first. */
const STEPS = Array.from({ length: (2 * EDGE) / CUBE + 1 }, (_, i) => i * CUBE - EDGE);
const AROUND = STEPS.flatMap((x) => STEPS.map((z) => ({ x, y: 0, z, away: Math.hypot(x, z) }))).filter(({ x, z, away }) => away <= 16 || (away <= EDGE && x % 8 === 0 && z % 8 === 0)).sort((a, b) => a.away - b.away);
const SIDES = [{ x: 1, z: 0 }, { x: -1, z: 0 }, { x: 0, z: 1 }, { x: 0, z: -1 }];
/** Caves can be biomes of their own, so the land above them counts too. */
const ABOVE = [0, 64];

/** @param {BiomeType | undefined} biome */
const depositOf = (biome) => DEPOSITS.find((one) => biome?.hasTags([one.biome]));

/** The tests make rivers of their own. */
export const land = { biomeAt };

/** How long something is believed about a place, in ticks. What looks like nothing can just be land that isn't loaded yet. */
const SURE = 1200, UNSURE = 60;
/** So many places are remembered at most, and so many blocks of water. */
const MOST_KNOWN = 2000, MOST_JOINED = 10000;

/** Remembers what was found out about places, for whoever asks again and again. Nothing means that it isn't sure. @template T @param {(block: Block) => T} find @returns {(block: Block) => T} */
function remembering(find) {
    /** @type {Map<string, {found: T, until: number}>} */
    const known = new Map();
    return (block) => {
        const place = [block.x, block.y, block.z].map((n) => Math.floor(n / CUBE)).join(), now = system.currentTick, last = known.get(place);
        if (last && now < last.until) return last.found;
        if (known.size >= MOST_KNOWN) known.clear();
        const found = find(block);
        known.set(place, { found, until: now + (found === undefined ? UNSURE : SURE) });
        return found;
    };
}

/** @param {BiomeType | undefined} biome */
const isOfRiver = (biome) => biome?.hasTags(["river"]) ?? false;
/** Plants and other things can stand in the water. @param {Block | undefined} block */
export const hasWater = (block) => block !== undefined && (["minecraft:water", "minecraft:flowing_water"].includes(block.typeId) || block.isWaterlogged);
/** @param {BiomeType | undefined} biome */
const isOfSea = (biome) => biome?.hasTags(["ocean"]) ?? false;
/** Whether a river is near, and the sea isn't nearer. @returns {boolean | undefined} nothing if some of the land isn't loaded */
const isNearRiver = remembering(({ dimension, location }) => {
    let isSure = true;
    for (const way of AROUND) {
        const biome = land.biomeAt(dimension, add(location, way));
        if (isOfRiver(biome)) return true;
        if (isOfSea(biome)) return false;
        isSure &&= biome !== undefined;
    }
    return isSure ? false : undefined;
});

/** Blocks of water, and whether they are joined to a river. @type {Map<string, {isJoined: boolean, until: number}>} */
const joined = new Map();
/** Whether one comes to a river from here over nothing but water, and not through the sea. Wells and pools are joined to nothing. @param {Block} block */
function isJoined({ dimension, location: { x, y, z } }) {
    const now = system.currentTick, todo = [{ x, z }], seen = new Set([`${x} ${z}`]), /** @type {string[]} */ waters = [];
    let isRiver = false, isSure = true;
    for (const at of todo) {
        const place = `${at.x} ${at.z}`, last = joined.get(place);
        if (last && now < last.until) {
            // It is the same water
            isRiver = last.isJoined;
            break;
        }
        const block = blockAt(dimension, { ...at, y });
        isSure &&= block !== undefined;
        if (!hasWater(block)) continue;
        const biome = land.biomeAt(dimension, { ...at, y });
        isRiver = isOfRiver(biome);
        if (isRiver) break;
        if (isOfSea(biome)) continue;
        waters.push(place);
        for (const side of SIDES) {
            const next = { x: at.x + side.x, z: at.z + side.z }, key = `${next.x} ${next.z}`;
            if (seen.has(key) || Math.hypot(next.x - x, next.z - z) > EDGE) continue;
            seen.add(key);
            todo.push(next);
        }
    }
    if (joined.size + waters.length > MOST_JOINED) joined.clear();
    const found = { isJoined: isRiver, until: now + (isRiver || isSure ? SURE : UNSURE) };
    for (const place of waters) joined.set(place, found);
    return isRiver;
}

/** Whether the water here is that of a river. @param {Block} block */
export function isRiver(block) {
    const biome = land.biomeAt(block.dimension, block.location);
    return isOfRiver(biome) || (block.y === SEA && depositOf(biome)?.nugget === GOLD && isNearRiver(block) === true && isJoined(block));
}

/** What is in a river at this place, if anything. Land that isn't loaded counts as nothing. @param {Block} block @returns {Deposit | undefined} */
export function depositAt(block) {
    if (!isRiver(block)) return undefined;
    const here = depositOf(land.biomeAt(block.dimension, block.location));
    if (here) return here;
    for (const { away, places } of RINGS) {
        const near = places.flatMap(({ x, z }) => ABOVE.map((y) => depositOf(land.biomeAt(block.dimension, add(block.location, { x, y, z })))));
        const nearest = DEPOSITS.find((one) => away <= one.reach && near.includes(one));
        if (nearest) return nearest;
    }
    return undefined;
}

/** The same, but it doesn't look again each time. */
export const depositNear = remembering(depositAt);

/** What is in one scoop, which is nothing most of the time. @param {Deposit} deposit @returns {Metal} */
export function findIn({ nugget, ingot, odds, most, dust }) {
    const found = PIECES.map(() => 0);
    if (Math.random() * INGOT_ODDS < 1) found[ingot] = 1;
    else if (Math.random() * odds < 1) found[nugget] = 1 + Math.floor(Math.random() * most);
    if (dust && Math.random() * DUST_ODDS < 1) found[DUST] = 1;
    return found;
}
