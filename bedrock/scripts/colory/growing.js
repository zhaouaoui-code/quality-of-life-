// Builds the Colories: one in every marked piece of new land that has a big cave. That happens as soon as somebody comes near enough, and never where somebody could see it.
// Looking for the cave is done a little in every tick. The dome with everybody in it is then there from one tick to the next, so it can't be half done when the world is closed.
import { BlockVolume, ListBlockVolume, BlockPermutation, system, world } from "@minecraft/server";
import { mix } from "../ferrite/dice.js";
import { visited as visitedFerrite } from "../ferrite/growing.js";
import { isCave, placesAround as ferriteAround, recall as recallFerrite } from "../ferrite/places.js";
import { askFor, isOnTheWay, placesToCome } from "../lib/coming.js";
import { markOfNewLand, sees } from "../lib/places.js";
import { slowly } from "../lib/slowly.js";
import { stayAt } from "../lib/staying.js";
import { every } from "../lib/ticks.js";
import { add, distance, middle } from "../lib/vectors.js";
import { blocksOf, HIGH, lichenOf, nameOf, REACH, shapeOf } from "./dome.js";
import { settle } from "./guests.js";
import { isRock, readLand, replaceable, wet } from "./land.js";
import { APART, domesAround, placesAround, recall, remember, SEED, SEED_HEIGHT, WIDE } from "./places.js";
import { DRY, findSpot, turned } from "./search.js";

/** @typedef {import("./places.js").Place} Place */
/** @typedef {import("./places.js").Dome} Dome */
/** @typedef {import("./dome.js").Place} Block a place in the plan of a dome */
/** @typedef {import("./dome.js").Shape} Shape */
/** @typedef {import("./search.js").Spot} Spot */
/** @typedef {import("../lib/staying.js").Turn} Turn */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How near somebody has to be, in blocks, as seen from above. It takes longer to get there than to build it. */
const NEAR = 256;
/** Nobody gets farther than this in a tick on foot. Who rides or flies over the land has to stop first before he finds a way down, and until then it can wait. */
const ON_FOOT = 0.4;
/** When a place can be tried again that could not be loaded, or that somebody looked at. */
const LATER = 600;
/** If more places than that wait, there are several players in new land, and there isn't time for everything. Then caves and mazes that somebody needs so many ticks later still go first: one sees those from far away, but a dome only when he has found the way down to it. */
const MANY = 4, WAITS = 800;
/** The heights that are looked at: the floor of a dome is never lower than 8 above the first, or higher than 14 below the last. */
const BOTTOM = -58, TOP = 64;
/** Ferrite caves that could reach into the land are made first. A dome can be in one of them, but none of them should go through a dome. */
const FERRITE = 190;
/** Nobody may be nearer than that when it appears, or see it from farther away. */
const TOO_NEAR = 24, SIGHT = 160;
/** From farther away than that, as seen from above, nobody has found a way down to it yet. */
const DOWN = 128;
/** How glow lichen says on which side of it the wall is. @type {Record<string, number>} */
const LICHEN = { "0 -1 0": 1, "0 1 0": 2, "0 0 1": 4, "-1 0 0": 8, "0 0 -1": 16, "1 0 0": 32 };
/** What is used to fill holes below a dome, if it is right there. */
const STONES = new Set(["stone", "deepslate", "tuff", "granite", "diorite", "andesite", "packed_ice", "calcite"].map((name) => `minecraft:${name}`));
/** What falls. Above caves it often hangs in the air until something beside it changes. */
const LOOSE = new Set(["gravel", "sand", "red_sand"].map((name) => `minecraft:${name}`));
const CHUNK = 16;

const overworld = () => world.getDimension("overworld");

/** What was found of the hidden blocks that the game put there, one in every chunk. @param {Place} place */
function findSeeds({ x, z }) {
    const half = WIDE / 2, layer = new BlockVolume({ x: x - half, y: SEED_HEIGHT, z: z - half }, { x: x + half - 1, y: SEED_HEIGHT, z: z + half - 1 });
    return [...overworld().getBlocks(layer, { includeTypes: [SEED] }, true).getBlockLocationIterator()];
}

/** Whether somebody would see it appear. @param {Vector3} at @param {Vector3[]} beside what is right beside its wall */
function isWatched(at, beside) {
    return overworld().getPlayers().some((player) => {
        const away = distance(player.location, at);
        return away < TOO_NEAR || away < SIGHT && beside.some((place) => sees(overworld(), player.getHeadLocation(), middle(place)));
    });
}

/** What became of a place. It is built now if it hasn't been yet. Undefined if that isn't possible at the moment. @param {Place} place @param {import("../lib/slowly.js").Need} [need] in which tick somebody gets there. If it is missing he waits for it @param {() => boolean} [isNeeded] whether anybody still comes there when it is its turn @returns {Promise<Dome | null | undefined>} @param {string} [asker] the id of a player who has asked for it with a command. Ferrite caves beside it don't wait until he looks away */
export async function visited(place, need, isNeeded, asker) {
    const before = recall(place);
    if (before !== undefined) return before;
    for (const cave of await slowly(ferriteAround(place, FERRITE))) {
        const known = recallFerrite(cave);
        if (known !== null && !isCave(known) && await visitedFerrite(cave, need, isNeeded, asker) === undefined) return undefined;
    }
    const number = mix(place.x, place.z, Number(BigInt.asIntN(32, BigInt(world.seed)))), shape = shapeOf(number), middle = { ...place, y: 0 }, what = `colory ${place.x} ${place.z}`;
    /** @type {Dome | null | undefined} */
    let result;
    /** @type {Spot | undefined} */
    let spot;
    await stayAt(middle, async (turn) => {
        result = recall(place);
        if (result !== undefined) return;
        spot = await find(place, shape, turn);
        if (!spot) result = finish(place, null);
    }, WIDE / 2, need, isNeeded, what);
    // Water and lava can come from farther away, and some of it is only there when the land around is there too
    if (spot) await stayAt(middle, async (turn) => {
        result = recall(place);
        if (result === undefined && spot) result = await turn.slowly(build(place, spot, number, shape));
    }, WIDE / 2 + CHUNK, need, undefined, what);
    return result;
}

/** What a block is called at that height. @param {string} type @param {number} y */
const madeOf = (type, y) => `minecraft:${y >= 0 ? type : type === "cobblestone" ? "cobbled_deepslate" : type.endsWith("_ore") ? `deepslate_${type}` : type}`;

/** All blocks of a dome, by their places. @param {Spot} spot @param {number} number @param {Shape} shape @param {(block: Block) => Vector3} place @returns {Generator<void, Map<string, Vector3[]>, void>} */
function* plan({ seen, fill }, number, shape, place) {
    const isSeen = new Set(seen.map(nameOf)), types = yield* blocksOf(number, shape, (block) => isSeen.has(nameOf(block)));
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
    yield;
    const isFilled = new Set([...types.keys(), ...fill.map(nameOf)]);
    for (const [x, , z] of shape.ground) {
        let y = -1;
        while (isFilled.has(nameOf([x, y, z]))) y--;
        const hanging = [];
        let block = overworld().getBlock(place([x, y, z]));
        for (; block && LOOSE.has(block.typeId); block = block.below()) hanging.push(block.location);
        if (!isRock(block?.typeId)) hanging.forEach(putRock);
        yield;
    }
    for (const [name, type] of types) {
        const at = place(/** @type {Block} */ (name.split(" ").map(Number)));
        put(madeOf(type, at.y), at);
    }
    all.set("minecraft:air", shape.hollow.map(place));
    return all;
}

/** Everybody who is where a dome will be. @param {Vector3} at */
const thoseAt = (at) => overworld().getEntities({ location: add(at, { x: 0.5, y: HIGH / 2, z: 0.5 }), maxDistance: REACH + 3 });

/** The corner of the land that is looked at. @param {Place} place */
const cornerOf = ({ x, z }) => ({ x: x - WIDE / 2, y: BOTTOM, z: z - WIDE / 2 });

/** Looks for a place where a dome fits in this land. @param {Place} place @param {Shape} shape @param {Turn} turn @returns {Promise<Spot | undefined>} */
async function find(place, shape, turn) {
    const dimension = overworld(), seeds = findSeeds(place), from = cornerOf(place);
    // Land that is older than this add-on has none
    if (!seeds.length) return undefined;
    const land = await turn.think(readLand(dimension, from, { x: WIDE, y: TOP - BOTTOM, z: WIDE })), isNew = new Set(seeds.map(({ x, z }) => `${x >> 4} ${z >> 4}`));
    return turn.think(findSpot(land, shape, ([x, y, z]) => {
        const at = add(from, { x, y, z });
        return [-REACH, REACH].every((a) => [-REACH, REACH].every((c) => isNew.has(`${at.x + a >> 4} ${at.z + c >> 4}`))) && !domesAround(at, APART).length && dimension.getBiome(at).id !== "minecraft:deep_dark";
    }));
}

/** Writes down what became of a place. Its hidden blocks aren't needed any more, but others still ask whether the land is new. @template {Dome | null} T @param {Place} place @param {T} dome @returns {T} */
function finish(place, dome) {
    const dimension = overworld(), seeds = findSeeds(place), from = cornerOf(place), to = { x: from.x + WIDE - 1, y: TOP - 1, z: from.z + WIDE - 1 };
    if (seeds.length) dimension.fillBlocks(new ListBlockVolume(seeds), markOfNewLand());
    remember(place, dome ?? (dimension.containsBlock(new BlockVolume(from, to), { excludeTypes: ["minecraft:air"] }, true) ? null : false));
    return dome;
}

/** Builds a dome, all of it in the last step. Undefined if that isn't possible at the moment. @param {Place} place @param {Spot} spot @param {number} number @param {Shape} shape @returns {Generator<void, Dome | null | undefined, void>} */
function* build(place, spot, number, shape) {
    const dimension = overworld(), from = cornerOf(place), [x, y, z] = spot.at, at = add(from, { x, y, z }), toWorld = turned(spot.turn, [at.x, at.y, at.z]);
    /** @param {Block} block */
    const placeOf = (block) => {
        const [x, y, z] = toWorld(block);
        return { x, y, z };
    };
    const beside = spot.beside.map(placeOf);
    if (isWatched(at, beside)) return undefined;
    yield;
    const blocks = yield* plan(spot, number, shape, placeOf), lichen = yield* lichenOf(number, shape);
    if (isWatched(at, beside)) return undefined;
    // Another one may have been built meanwhile
    if (domesAround(at, APART).length || dimension.containsBlock(new BlockVolume(placeOf(DRY[0]), placeOf(DRY[1])), { includeTypes: wet() }, true)) return finish(place, null);
    const strangers = thoseAt(at);
    // Somebody was faster
    if (dimension.containsBlock(new ListBlockVolume([...blocks.values()].flat()), { excludeTypes: replaceable() }) || strangers.some((one) => one.nameTag || !one.matches({ families: ["mob"] }) && one.typeId !== "minecraft:item")) return undefined;
    for (const one of strangers) one.remove();
    for (const [type, places] of blocks) dimension.fillBlocks(new ListBlockVolume(places), type);
    for (const { place: block, side } of lichen) {
        const way = turned(spot.turn, [0, 0, 0])(side).join(" ");
        dimension.setBlockPermutation(placeOf(block), BlockPermutation.resolve("minecraft:glow_lichen", { multi_face_direction_bits: LICHEN[way] }));
    }
    /** @type {Dome} */
    const dome = { at, turn: spot.turn, number, feet: placeOf(spot.feet), state: "closed" };
    settle(dimension, place, dome, shape);
    return finish(place, dome);
}

/** Places that could not be built, and when that was. @type {Map<string, number>} */
const failed = new Map();
/** What is asked for, and when somebody needs it. @type {Map<string, import("../lib/slowly.js").Need>} */
const asked = new Map();
let isBusy = false;

/** Looks for places near players where nobody was yet, and goes to those first that somebody reaches first. */
async function look() {
    /** @param {Place} place */
    const keyOf = ({ x, z }) => `${x} ${z}`, places = await slowly(placesToCome(placesAround, NEAR, DOWN, ON_FOOT));
    /** @param {Place} place */
    const isNeeded = (place) => isOnTheWay(place, NEAR, DOWN, ON_FOOT);
    const left = places.filter((place) => recall(place) === undefined), waits = left.length > MANY ? WAITS : 0;
    askFor(asked, left.filter((place) => system.currentTick - (failed.get(keyOf(place)) ?? -Infinity) >= LATER).map((place) => ({ ...place, soon: place.soon + waits })),
        (place, need) => visited(place, need, () => isNeeded(place)), (place) => void (isNeeded(place) && failed.set(keyOf(place), system.currentTick)));
}

/** Starts to look after them. */
export function begin() {
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().catch((error) => console.error(`colories: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}
