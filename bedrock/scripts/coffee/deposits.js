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
/** Within so many blocks a biome hardly ever changes. */
const CUBE = 4;
/** Deserts and mesas can begin in the water already. There it belongs to a river that is so near, if it is as high as the sea, where rivers are. */
const EDGE = 16, SEA = 62, STEPS = [-4, -3, -2, -1, 0, 1, 2, 3, 4].map((step) => step * CUBE);
const AROUND = STEPS.flatMap((x) => STEPS.map((z) => ({ x, y: 0, z }))).filter(({ x, z }) => Math.hypot(x, z) <= EDGE).sort((a, b) => Math.hypot(a.x, a.z) - Math.hypot(b.x, b.z));
/** Caves can be biomes of their own, so the land above them counts too. */
const ABOVE = [0, 64];

/** @param {BiomeType | undefined} biome */
const depositOf = (biome) => DEPOSITS.find((one) => biome?.hasTags([one.biome]));

/** The tests make rivers of their own. */
export const land = { biomeAt };

/** How long something is believed about a place, in ticks. What looks like nothing can just be land that isn't loaded yet. */
const SURE = 1200, UNSURE = 60;
/** So many places are remembered at most. */
const MOST_KNOWN = 2000;

/** Remembers what was found out about places, for whoever asks again and again. @template T @param {(block: Block) => T} find @returns {(block: Block) => T} */
function remembering(find) {
    /** @type {Map<string, {found: T, until: number}>} */
    const known = new Map();
    return (block) => {
        const place = [block.x, block.y, block.z].map((n) => Math.floor(n / CUBE)).join(), now = system.currentTick, last = known.get(place);
        if (last && now < last.until) return last.found;
        if (known.size >= MOST_KNOWN) known.clear();
        const found = find(block);
        known.set(place, { found, until: now + (found ? SURE : UNSURE) });
        return found;
    };
}

/** @param {BiomeType | undefined} biome */
const isOfRiver = (biome) => biome?.hasTags(["river"]) ?? false;
const isBesideRiver = remembering(({ dimension, location }) => AROUND.some((way) => isOfRiver(land.biomeAt(dimension, add(location, way)))));
/** Whether the water here is that of a river. @param {Block} block */
export function isRiver(block) {
    const biome = land.biomeAt(block.dimension, block.location);
    return isOfRiver(biome) || (block.y === SEA && depositOf(biome)?.nugget === GOLD && isBesideRiver(block));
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
