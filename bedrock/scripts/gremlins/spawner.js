/**
 * Spawns gremlins underground around players, but not where somebody has placed lights. Which one it is depends on how much of its ore there is at that height, and on the place.
 * On top of mountains and mesas they come out into the open.
 * All of this is done in small steps, each up to a "yield", so that the game never has to wait.
 */
import { Difficulty, GameMode, LocationInUnloadedChunkError, world } from "@minecraft/server";
import { isGuest } from "../colory/guests.js";
import { isInside } from "../colory/places.js";
import { isInCave } from "../ferrite/inside.js";
import { blockAt } from "../lib/places.js";
import { begin } from "../lib/slowly.js";
import { everyPlayer } from "../lib/ticks.js";
import { distance, floor } from "../lib/vectors.js";
import { CAVE_GROUND, FERRITE_CAVE_GROUND, GEODE_GROUND, NETHER_GROUND, STRUCTURE_GROUND, TOP_GROUND, isRock, known } from "./grounds.js";
import { HOMES, between, pickAt, pickOnTop, random } from "./kinds.js";
import { placedLights } from "./placed_lights.js";
import { boxAround, findRooms } from "./structures.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./kinds.js").Home} Home */
/** @typedef {Generator<void, Entity | undefined>} Spawning returns who came, or nothing if there is no place or there are enough */

const INTERVAL = 10 * 20;
const NEARBY = 48;
const MAX_NEARBY = 8;
/** Those around a geode don't count for the others, but there are never more than this. */
const MAX_AROUND_GEODE = 4;
/** Those out in the open don't count for the others either. They only come every sixth time. No more than this walk out of caves. */
const MAX_ON_TOP = 3;
const ON_TOP_RARITY = 6;
/** But on mountains there are lots of them. */
const MAX_IN_CROWD = 10;
/** This many come every time on mountains. */
const CROWD = 3;
const MIN_DISTANCE = 16;
const MAX_DISTANCE = 40;
const MAX_HEIGHT_DIFFERENCE = 24;
/** How far a geode may be away from the player, and an amethyst gremlin from its geode. */
const GEODE_DISTANCE = 32;
const AROUND_GEODE = 9;
const TRIES = 40;
const TRIES_IN_CAVES = 80;
/** One of this many that appear in caves or in the Nether is an ore jock. Diamond gremlins are about as rare where their ore is. */
const JOCK_RARITY = 100;
/** Few places are big enough, so it takes longer to find one. This hardly ever happens. */
const TRIES_FOR_JOCKS = 400;
/** There is never more than one in this distance. */
const JOCK_DISTANCE = 64;

const GLOW = "quality_of_life:gremlin_glow";
const SNOW = "minecraft:snow_layer";
const MESAS = new Set(["mesa", "mesa_bryce", "mesa_plateau", "mesa_plateau_mutated", "mesa_plateau_stone", "mesa_plateau_stone_mutated"].map((name) => `minecraft:${name}`));
const MOUNTAINS = new Set(["extreme_hills", "extreme_hills_edge", "extreme_hills_mutated", "extreme_hills_plus_trees", "extreme_hills_plus_trees_mutated", "meadow", "cherry_grove", "grove", "snowy_slopes",
    "jagged_peaks", "frozen_peaks", "stony_peaks"].map((name) => `minecraft:${name}`));
const LEAVES = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "azalea", "red_poplar", "orange_poplar", "yellow_poplar"].map((tree) => `${tree}_leaves`).concat("azalea_leaves_flowered", "quality_of_life:coffee_leaves");
/** @type {string[] | undefined} what is no roof */
let thin;
const noRoof = () => thin ??= known(...LEAVES, "pointed_dripstone", "snow_layer");

/** @param {Dimension} dimension */
const isNether = (dimension) => dimension.id === "minecraft:nether";
/** @param {Dimension} dimension */
const naturalGround = (dimension) => (isNether(dimension) ? NETHER_GROUND : CAVE_GROUND);

/** The ground under the open sky, without trees and snow. @param {Dimension} dimension @param {{x: number, z: number}} column */
function surface(dimension, column) {
    let block = dimension.getTopmostBlock(column);
    while (block && (block.isAir || noRoof().includes(block.typeId))) block = block.below();
    return block;
}

/** The mountain or mesa that is above this place, if there is one. Caves have biomes of their own, so only the surface counts. @param {Dimension} dimension @param {Vector3} place @returns {Home | undefined} */
function landscape(dimension, place) {
    if (dimension.id !== "minecraft:overworld") return undefined;
    const top = surface(dimension, place);
    const biome = top && dimension.getBiome(top.location).id;
    return !biome ? undefined : MESAS.has(biome) ? HOMES.mesa : MOUNTAINS.has(biome) ? HOMES.mountain : undefined;
}

/** The sun may shine into a cave, but then there has to be rock above. A roof that somebody built makes no cave. @param {Dimension} dimension @param {Vector3} place */
function isUnderground(dimension, place) {
    const { min, max } = dimension.heightRange;
    if (place.y < min || place.y + 2 >= max) return false;
    if (isNether(dimension) || dimension.getSkyLightLevel(place) === 0) return true;
    const roof = dimension.getBlockAbove({ ...place, y: place.y + 2 }, { includePassableBlocks: false, includeLiquidBlocks: false, excludeTypes: noRoof() });
    return roof !== undefined && isRock(roof.typeId);
}

/** Nobody should see one appear in front of them. @param {Dimension} dimension @param {Vector3} place */
const isAwayFromPlayers = (dimension, { x, y, z }) => dimension.getPlayers({ location: { x: x + 0.5, y, z: z + 0.5 }, maxDistance: MIN_DISTANCE - 4, excludeGameModes: [GameMode.Spectator] }).length === 0;

/** A place at the same height, neither close nor far away. @param {Vector3} center */
function somewhereAround(center) {
    const angle = Math.random() * 2 * Math.PI;
    const far = between(MIN_DISTANCE, MAX_DISTANCE);
    return { x: center.x + Math.round(Math.cos(angle) * far), y: center.y, z: center.z + Math.round(Math.sin(angle) * far) };
}
/** @param {Vector3} center */
const somewhereAbout = (center) => ({ ...somewhereAround(center), y: center.y + between(-MAX_HEIGHT_DIFFERENCE, MAX_HEIGHT_DIFFERENCE) });

/**
 * The first place to stand from here down that is underground, on such ground or the rock of a ferrite cave, and where nobody has placed a light, if there is one.
 * @param {Dimension} dimension @param {Vector3} from @param {Set<string>} ground @param {ReturnType<typeof placedLights>} isLightAround @returns {Generator<void, Vector3 | undefined>}
 */
function* findFloor(dimension, from, ground, isLightAround) {
    let block = blockAt(dimension, from);
    for (let i = 0; i < 12 && block?.isAir; i++) {
        const below = blockAt(dimension, { ...from, y: block.y - 1 });
        if (below && !below.isAir) {
            const place = block.location;
            const isGround = ground.has(below.typeId) || FERRITE_CAVE_GROUND.has(below.typeId) && (yield* isInCave(dimension, place));
            const isGood = isGround && !isInside(dimension, place) && blockAt(dimension, { ...place, y: place.y + 1 })?.isAir && isUnderground(dimension, place) && isAwayFromPlayers(dimension, place) && !(yield* isLightAround(place));
            return isGood ? place : undefined;
        }
        block = below;
    }
    return undefined;
}

/** Those around here that nobody keeps and that don't live in a Colory. The others don't count, so new ones still come. @param {Dimension} dimension @param {Vector3} center @param {string} family @param {number} far */
function wildOnes(dimension, { x, y, z }, family, far) {
    return dimension.getEntities({ families: [family], location: { x: x - far, y: y - far, z: z - far }, volume: { x: far * 2 + 1, y: far * 2 + 1, z: far * 2 + 1 } })
        .filter((entity) => entity.nameTag === "" && !isGuest(entity) && !entity.getComponent("minecraft:leashable")?.isLeashed);
}

/** Who is around here already. Some walk out of their cave, so there is also a limit for all of them, which keeps them from becoming more and more. @param {Dimension} dimension @param {Vector3} center */
function count(dimension, center) {
    const all = wildOnes(dimension, center, "gremlin", NEARBY).map((entity) => {
        const place = floor(entity.location);
        const isOnTop = !isUnderground(dimension, place);
        const kind = entity.typeId.slice("quality_of_life:".length, -"_gremlin".length);
        return { kind, isOnTop, isInCrowd: isOnTop && (kind === HOMES.mountain.onTop || kind === HOMES.mountain.favorite) && landscape(dimension, place) === HOMES.mountain };
    });
    const others = all.filter(({ kind }) => kind !== "amethyst");
    const hasTooMany = others.filter(({ isInCrowd }) => !isInCrowd).length >= MAX_NEARBY + MAX_ON_TOP;
    return {
        aroundGeode: all.length - others.length,
        hasTooMany,
        /** Whether there are enough in the caves around here. */
        isFull: hasTooMany || others.filter(({ isOnTop }) => !isOnTop).length >= MAX_NEARBY,
        /** @param {Home} home those that are already out in the open. Others that walk out of caves or down from a mountain don't keep them away. */
        onTop: (home) => all.filter(({ kind, isOnTop }) => isOnTop && (kind === home.onTop || kind === home.favorite)).length,
    };
}

/** @param {Dimension} dimension @param {string} name @param {Vector3} place */
const spawn = (dimension, name, { x, y, z }) => dimension.spawnEntity(`quality_of_life:${name}`, { x: x + 0.5, y, z: z + 0.5 }, { initialPersistence: false, initialRotation: random(360) - 180 });

/** One of the kinds that live in the dark here. @param {Dimension} dimension @param {Vector3} place @param {Home} [home] the structure that this is in @returns {Generator<void, import("./kinds.js").Kind>} */
export function* kindAt(dimension, place, home) {
    const cave = (yield* isInCave(dimension, place)) ? HOMES.ferrite_cave : undefined;
    return pickAt(place.y, isNether(dimension) ? "nether" : "caves", cave, home, landscape(dimension, place));
}

/** One gremlin in a cave around here, or anywhere in the Nether. @param {Dimension} dimension @param {Vector3} center @returns {Spawning} */
export function* spawnNear(dimension, center) {
    if (count(dimension, center).isFull) return undefined;
    const isLightAround = placedLights(dimension);
    for (let i = 0; i < TRIES_IN_CAVES; i++) {
        const place = yield* findFloor(dimension, somewhereAbout(center), naturalGround(dimension), isLightAround);
        if (place) return spawn(dimension, `${yield* kindAt(dimension, place)}_gremlin`, place);
        yield;
    }
    return undefined;
}

/** An ore jock where a gremlin could be, if it is big enough for one. There are none in a peaceful world. @param {Dimension} dimension @param {Vector3} center @returns {Spawning} */
export function* spawnJock(dimension, center) {
    if (world.getDifficulty() === Difficulty.Peaceful || count(dimension, center).isFull || wildOnes(dimension, center, "ore_jock", JOCK_DISTANCE).length > 0) return undefined;
    const isLightAround = placedLights(dimension);
    for (let i = 0; i < TRIES_FOR_JOCKS; i++) {
        const place = yield* findFloor(dimension, somewhereAbout(center), naturalGround(dimension), isLightAround);
        // It is almost three blocks wide and high.
        if (place && !dimension.containsBlock(boxAround(dimension, { ...place, y: place.y + 1 }, 1), { excludeTypes: ["minecraft:air", GLOW] }, true)) return spawn(dimension, isNether(dimension) ? "nether_ore_jock" : "ore_jock", place);
        yield;
    }
    return undefined;
}

/** One gremlin inside of an ancient city or another structure that they love, if there is one around here. @param {Dimension} dimension @param {Vector3} center @returns {Spawning} */
export function* spawnInStructure(dimension, center) {
    const around = boxAround(dimension, center, MAX_DISTANCE, MAX_HEIGHT_DIFFERENCE);
    const rooms = yield* findRooms(dimension, around);
    if (rooms.length === 0 || count(dimension, center).isFull) return undefined;
    const isLightAround = placedLights(dimension);
    for (let i = 0; i < TRIES; i++) {
        const { from, to, home, holds } = rooms[random(rooms.length)];
        const place = yield* findFloor(dimension, { x: between(from.x, to.x), y: between(from.y, to.y), z: between(from.z, to.z) }, STRUCTURE_GROUND, isLightAround);
        if (place && around.isInside(place) && holds(place)) return spawn(dimension, `${yield* kindAt(dimension, place, home)}_gremlin`, place);
        yield;
    }
    return undefined;
}

/** A gremlin under the open sky, if there is such a mountain or mesa around here. @param {Dimension} dimension @param {Vector3} center @param {(home: Home) => boolean} which @returns {Spawning} */
export function* spawnOnTop(dimension, center, which) {
    if (dimension.id !== "minecraft:overworld") return undefined;
    const isLightAround = placedLights(dimension);
    for (let i = 0; i < TRIES; i++, yield) {
        const column = somewhereAround(center);
        if (!dimension.isChunkLoaded(column)) continue;
        const ground = surface(dimension, column);
        const there = ground?.above();
        if (!ground || !there || Math.abs(there.y - center.y) > MAX_HEIGHT_DIFFERENCE || !TOP_GROUND.has(ground.typeId) || !there.isAir && there.typeId !== SNOW) continue;
        const home = landscape(dimension, ground.location);
        if (!home?.onTop || !which(home) || there.y < (home.lowest ?? there.y) || !isAwayFromPlayers(dimension, there.location) || (yield* isLightAround(there.location))) continue;
        const already = count(dimension, center);
        return already.hasTooMany || already.onTop(home) >= (home.isCrowded ? MAX_IN_CROWD : MAX_ON_TOP) ? undefined : spawn(dimension, `${pickOnTop(home)}_gremlin`, there.location);
    }
    return undefined;
}

/** An amethyst gremlin beside or inside a geode, if there is one around here. @param {Dimension} dimension @param {Vector3} center @returns {Spawning} */
export function* spawnAroundGeode(dimension, center) {
    const buds = [...dimension.getBlocks(boxAround(dimension, center, GEODE_DISTANCE), { includeTypes: ["minecraft:budding_amethyst"] }, true).getBlockLocationIterator()];
    if (buds.length === 0 || count(dimension, center).aroundGeode >= MAX_AROUND_GEODE) return undefined;
    const geode = buds[random(buds.length)];
    const near = () => between(-AROUND_GEODE, AROUND_GEODE);
    const isLightAround = placedLights(dimension);
    for (let i = 0; i < TRIES; i++, yield) {
        const place = yield* findFloor(dimension, { x: geode.x + near(), y: geode.y + near(), z: geode.z + near() }, GEODE_GROUND, isLightAround);
        if (place && distance(place, geode) < AROUND_GEODE * 2) return spawn(dimension, "amethyst_gremlin", place);
    }
    return undefined;
}

/** Tries to add gremlins to all kinds of places around here. @param {Dimension} dimension @param {Vector3} center @returns {Generator<void, void>} */
export function* spawnAround(dimension, center) {
    const isJock = random(JOCK_RARITY) === 0 && (yield* spawnJock(dimension, center));
    if (!isJock && !(yield* spawnInStructure(dimension, center))) yield* spawnNear(dimension, center);
    for (let i = 0; i < CROWD; i++) yield* spawnOnTop(dimension, center, (home) => home.isCrowded === true);
    if (random(ON_TOP_RARITY) === 0) yield* spawnOnTop(dimension, center, (home) => !home.isCrowded);
    yield* spawnAroundGeode(dimension, center);
}

/** @type {Set<string>} the players around whom something is still being done */
const busy = new Set();
/** @param {string} id @param {Dimension} dimension @param {Vector3} center @returns {Generator<void, void>} */
function* spawnFor(id, dimension, center) {
    busy.add(id);
    try {
        yield* spawnAround(dimension, center);
    } catch (error) {
        // The player may have left while this was going on.
        if (!(error instanceof LocationInUnloadedChunkError)) console.error(`Armors, Mushrooms, and Conveniences: gremlins: ${error} ${error instanceof Error ? error.stack : ""}`);
    } finally {
        busy.delete(id);
    }
}

everyPlayer(INTERVAL, (player) => {
    if (world.gameRules.doMobSpawning && player.getGameMode() !== GameMode.Spectator && !busy.has(player.id)) begin(spawnFor(player.id, player.dimension, floor(player.location)));
});
