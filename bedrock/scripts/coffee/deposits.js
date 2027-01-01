// Where there is gold and iron in the water of a river, and how much.
import { system } from "@minecraft/server";
import { biomeAt } from "../lib/places.js";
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
/** Caves can be biomes of their own, so the land above them counts too. */
const ABOVE = [0, 64];

/** @param {BiomeType | undefined} biome */
const depositOf = (biome) => DEPOSITS.find((one) => biome?.hasTags([one.biome]));

/** The tests make rivers of their own. */
export const land = { biomeAt };
/** @param {Block} block */
export const isRiver = ({ dimension, location }) => land.biomeAt(dimension, location)?.hasTags(["river"]) ?? false;

/** What is in a river at this place, if anything. Land that isn't loaded counts as nothing. @param {Block} block @returns {Deposit | undefined} */
export function depositAt(block) {
    if (!isRiver(block)) return undefined;
    for (const { away, places } of RINGS) {
        const near = places.flatMap(({ x, z }) => ABOVE.map((y) => depositOf(land.biomeAt(block.dimension, add(block.location, { x, y, z })))));
        const nearest = DEPOSITS.find((one) => away <= one.reach && near.includes(one));
        if (nearest) return nearest;
    }
    return undefined;
}

/** What was found out about places, and until when that is believed. @type {Map<string, {deposit?: Deposit, until: number}>} */
const known = new Map();
/** Biomes are made of cubes of this size. */
const CUBE = 4;
/** How long it is believed, in ticks. What looks like nothing can just be land that isn't loaded yet. */
const SURE = 1200, UNSURE = 60;
/** So many places are remembered at most. */
const MOST_KNOWN = 2000;

/** The same as depositAt(), for whoever asks again and again. @param {Block} block */
export function depositNear(block) {
    const place = [block.x, block.y, block.z].map((n) => Math.floor(n / CUBE)).join(), now = system.currentTick, last = known.get(place);
    if (last && now < last.until) return last.deposit;
    if (known.size >= MOST_KNOWN) known.clear();
    const deposit = depositAt(block);
    known.set(place, { deposit, until: now + (deposit ? SURE : UNSURE) });
    return deposit;
}

/** What is in one scoop, which is nothing most of the time. @param {Deposit} deposit @returns {Metal} */
export function findIn({ nugget, ingot, odds, most, dust }) {
    const found = PIECES.map(() => 0);
    if (Math.random() * INGOT_ODDS < 1) found[ingot] = 1;
    else if (Math.random() * odds < 1) found[nugget] = 1 + Math.floor(Math.random() * most);
    if (dust && Math.random() * DUST_ODDS < 1) found[DUST] = 1;
    return found;
}
