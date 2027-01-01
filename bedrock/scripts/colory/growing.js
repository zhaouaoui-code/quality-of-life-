// Builds the Colories: one in every marked piece of new land that has a big cave. That happens as soon as somebody comes near enough, and never where somebody could see it.
// Looking for the cave is done a little in every tick. The dome with everybody in it is then there from one tick to the next, so it can't be half done when the world is closed.
import { BlockVolume, ListBlockVolume, BlockPermutation, system, world } from "@minecraft/server";
import { mix } from "../ferrite/dice.js";
import { slowly, stayAt, visited as visitedFerrite } from "../ferrite/growing.js";
import { isCave, placesAround as ferriteAround, recall as recallFerrite } from "../ferrite/places.js";
import { sees } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, distance, middle } from "../lib/vectors.js";
import { blocksOf, HIGH, lichenOf, nameOf, REACH, shapeOf } from "./dome.js";
import { settle } from "./guests.js";
import { isRock, readLand, replaceable } from "./land.js";
import { APART, domesAround, placesAround, recall, remember, SEED, SEED_HEIGHT, WIDE } from "./places.js";
import { findSpot, turned } from "./search.js";

/** @typedef {import("./places.js").Place} Place */
/** @typedef {import("./places.js").Dome} Dome */
/** @typedef {import("./dome.js").Place} Block a place in the plan of a dome */
/** @typedef {import("./dome.js").Shape} Shape */
/** @typedef {import("./search.js").Spot} Spot */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How near somebody has to be, in blocks, as seen from above. It takes longer to get there than to build it. */
const NEAR = 256;
/** When a place can be tried again that could not be loaded, or that somebody looked at. */
const LATER = 600;
/** The heights that are looked at: the floor of a dome is never lower than 8 above the first, or higher than 14 below the last. */
const BOTTOM = -58, TOP = 64;
/** Ferrite caves that could reach into the land are made first. A dome can be in one of them, but none of them should go through a dome. */
const FERRITE = 190;
/** Nobody may be nearer than that when it appears, or see it from farther away. */
const TOO_NEAR = 24, SIGHT = 160;
/** How glow lichen says on which side of it the wall is. @type {Record<string, number>} */
const LICHEN = { "0 -1 0": 1, "0 1 0": 2, "0 0 1": 4, "-1 0 0": 8, "0 0 -1": 16, "1 0 0": 32 };
/** What is used to fill holes below a dome, if it is right there. */
const STONES = new Set(["stone", "deepslate", "tuff", "granite", "diorite", "andesite"].map((name) => `minecraft:${name}`));
/** What falls. Above caves it often hangs in the air until something beside it changes. */
const LOOSE = new Set(["gravel", "sand", "red_sand"].map((name) => `minecraft:${name}`));

const overworld = () => world.getDimension("overworld");

/** What was found of the hidden blocks that the game put there, one in every chunk. @param {Place} place */
function findSeeds({ x, z }) {
    const half = WIDE / 2, layer = new BlockVolume({ x: x - half, y: SEED_HEIGHT, z: z - half }, { x: x + half - 1, y: SEED_HEIGHT, z: z + half - 1 });
    return [...overworld().getBlocks(layer, { includeTypes: [SEED] }, true).getBlockLocationIterator()];
}

/** Whether somebody would see it appear. @param {Vector3} at @param {Vector3[]} seen */
function isWatched(at, seen) {
    return overworld().getPlayers().some((player) => {
        const away = distance(player.location, at);
        return away < TOO_NEAR || away < SIGHT && seen.some((block) => sees(overworld(), player.getHeadLocation(), middle(block)));
    });
}

/** What became of a place. It is built now if it hasn't been yet. Undefined if that isn't possible at the moment. @param {Place} place @returns {Promise<Dome | null | undefined>} */
export async function visited(place) {
    const before = recall(place);
    if (before !== undefined) return before;
    for (const cave of await slowly(ferriteAround(place, FERRITE))) {
        const known = recallFerrite(cave);
        if (known !== null && !isCave(known) && await visitedFerrite(cave) === undefined) { console.info(`[PROBE] ${place.x} ${place.z} ferrite ${JSON.stringify(cave)}`); return undefined; }
    }
    /** @type {Dome | null | undefined} */
    let result;
    let isLoaded = false;
    await stayAt({ ...place, y: 0 }, async () => {
        isLoaded = true;
        result = recall(place);
        if (result === undefined) result = await build(place);
    }, WIDE / 2);
    if (!isLoaded) console.info(`[PROBE] ${place.x} ${place.z} not loaded, areas ${world.tickingAreaManager.chunkCount} of ${world.tickingAreaManager.maxChunkCount}`);
    return result;
}

/** What a block is called at that height. @param {string} type @param {number} y */
const madeOf = (type, y) => `minecraft:${y >= 0 ? type : type === "cobblestone" ? "cobbled_deepslate" : type.endsWith("_ore") ? `deepslate_${type}` : type}`;

/** All blocks of a dome, by their places. @param {Spot} spot @param {number} number @param {Shape} shape @param {(block: Block) => Vector3} place */
function plan({ seen, fill }, number, shape, place) {
    const isSeen = new Set(seen.map(nameOf)), types = blocksOf(number, shape, (block) => isSeen.has(nameOf(block)));
    /** What goes where, all blocks of a kind together. @type {Map<string, Vector3[]>} */
    const all = new Map();
    /** @param {string} type @param {Vector3} at */
    const put = (type, at) => void (all.get(type)?.push(at) ?? all.set(type, [at]));
    /** @param {Vector3} at */
    const putRock = (at) => {
        let below = overworld().getBlock(at);
        while (below && !STONES.has(below.typeId) && at.y - below.y < 5) below = below.below();
        put(below && STONES.has(below.typeId) ? below.typeId : at.y < 0 ? "minecraft:deepslate" : "minecraft:stone", at);
    };
    for (const block of fill) if (!types.has(nameOf(block))) putRock(place(block));
    const isFilled = new Set([...types.keys(), ...fill.map(nameOf)]), /** @type {Set<string>} */ isHollowBelow = new Set();
    for (const [x, , z] of shape.ground) {
        let y = -1;
        while (isFilled.has(nameOf([x, y, z]))) y--;
        const hanging = [];
        let block = overworld().getBlock(place([x, y, z]));
        for (; block && LOOSE.has(block.typeId); block = block.below()) hanging.push(block.location);
        if (isRock(block?.typeId)) continue;
        hanging.forEach(putRock);
        if (!hanging.length) isHollowBelow.add(nameOf([x, -1, z]));
    }
    for (const [name, type] of types) {
        const at = place(/** @type {Block} */ (name.split(" ").map(Number)));
        // Gravel would fall into a cave below
        put(madeOf(type === "gravel" && isHollowBelow.has(name) ? "cobblestone" : type, at.y), at);
    }
    all.set("minecraft:air", shape.hollow.map(place));
    return all;
}

/** Everybody who is where a dome will be. @param {Vector3} at */
const thoseAt = (at) => overworld().getEntities({ location: add(at, { x: 0.5, y: HIGH / 2, z: 0.5 }), maxDistance: REACH + 3 });

/** Finds out whether a dome fits somewhere in this land, and builds it. @param {Place} place @returns {Promise<Dome | null | undefined>} */
async function build(place) {
    const dimension = overworld(), seeds = findSeeds(place), from = { x: place.x - WIDE / 2, y: BOTTOM, z: place.z - WIDE / 2 };
    const number = mix(place.x, place.z, Number(BigInt.asIntN(32, BigInt(world.seed)))), shape = shapeOf(number);
    /** @type {Spot | undefined} */
    let spot;
    // Land that is older than this add-on has no seeds
    if (seeds.length) {
        const land = await slowly(readLand(dimension, from, { x: WIDE, y: TOP - BOTTOM, z: WIDE }));
        const isNew = new Set(seeds.map(({ x, z }) => `${x >> 4} ${z >> 4}`)), others = domesAround(place, APART + WIDE);
        spot = await slowly(findSpot(land, shape, ([x, y, z]) => {
            const at = add(from, { x, y, z });
            return [-REACH, REACH].every((a) => [-REACH, REACH].every((c) => isNew.has(`${at.x + a >> 4} ${at.z + c >> 4}`)))
                && others.every((other) => Math.hypot(other.at.x - at.x, other.at.z - at.z) >= APART) && dimension.getBiome(at).id !== "minecraft:deep_dark";
        }));
    }
    /** @type {Dome | null} */
    let dome = null;
    if (spot) {
        const [x, y, z] = spot.at, at = add(from, { x, y, z }), toWorld = turned(spot.turn, [at.x, at.y, at.z]);
        /** @param {Block} block */
        const placeOf = (block) => {
            const [x, y, z] = toWorld(block);
            return { x, y, z };
        };
        if (isWatched(at, spot.seen.map(placeOf))) {
            for (const player of dimension.getPlayers()) console.info(`[PROBE] ${place.x} ${place.z} watched: ${player.name} ${JSON.stringify(player.location)} away ${distance(player.location, at)} sees ${JSON.stringify(spot.seen.map(placeOf).filter((block) => sees(dimension, player.getHeadLocation(), middle(block))).slice(0, 3))}`);
            return undefined;
        }
        const blocks = plan(spot, number, shape, placeOf), strangers = thoseAt(at);
        for (const one of strangers) console.info(`[PROBE] ${place.x} ${place.z} stranger ${one.typeId} name ${one.nameTag} mob ${one.matches({ families: ["mob"] })}`);
        console.info(`[PROBE] ${place.x} ${place.z} other blocks ${JSON.stringify([...dimension.getBlocks(new ListBlockVolume([...blocks.values()].flat()), { excludeTypes: replaceable() }, true).getBlockLocationIterator()].map((one) => dimension.getBlock(one)?.typeId).slice(0, 5))}`);
        // Somebody was faster
        if (dimension.containsBlock(new ListBlockVolume([...blocks.values()].flat()), { excludeTypes: replaceable() }) || strangers.some((one) => one.nameTag || !one.matches({ families: ["mob"] }) && one.typeId !== "minecraft:item")) return undefined;
        for (const one of strangers) one.remove();
        for (const [type, places] of blocks) dimension.fillBlocks(new ListBlockVolume(places), type);
        for (const { place: block, side } of lichenOf(number, shape)) {
            const way = turned(spot.turn, [0, 0, 0])(side).join(" ");
            dimension.setBlockPermutation(placeOf(block), BlockPermutation.resolve("minecraft:glow_lichen", { multi_face_direction_bits: LICHEN[way] }));
        }
        dome = { at, turn: spot.turn, number, feet: placeOf(spot.feet), state: "closed" };
        settle(dimension, dome, shape);
    }
    if (!dome) console.info(`[PROBE] ${place.x} ${place.z} none, seeds ${seeds.length}`);
    if (seeds.length) dimension.fillBlocks(new ListBlockVolume(seeds), "minecraft:bedrock");
    remember(place, dome);
    return dome;
}

/** Places that could not be built, and when that was. @type {Map<string, number>} */
const failed = new Map();
let isBusy = false;

/** Looks for places near players where nobody was yet. */
async function look() {
    for (const player of world.getAllPlayers()) {
        if (!player.isValid || player.dimension.id !== "minecraft:overworld") continue;
        for (const place of placesAround(player.location, NEAR)) {
            const key = `${place.x} ${place.z}`;
            if (recall(place) !== undefined || system.currentTick - (failed.get(key) ?? -Infinity) < LATER) continue;
            if (await visited(place) === undefined) failed.set(key, system.currentTick);
        }
    }
}

/** Starts to look after them. */
export function begin() {
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().catch((error) => console.error(`colories: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}
