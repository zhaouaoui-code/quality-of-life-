import { BlockPermutation, Direction } from "@minecraft/server";
import { floor } from "../lib/vectors.js";
import { blockAt } from "../lib/places.js";
import { acacia } from "./shapes/acacia.js";
import { birch } from "./shapes/birch.js";
import { cherry } from "./shapes/cherry.js";
import { chorus } from "./shapes/chorus.js";
import { coffee } from "./shapes/coffee.js";
import { crimson } from "./shapes/crimson.js";
import { darkOak } from "./shapes/dark_oak.js";
import { jungle } from "./shapes/jungle.js";
import { mangrove } from "./shapes/mangrove.js";
import { oak } from "./shapes/oak.js";
import { paleOak } from "./shapes/pale_oak.js";
import { poplar } from "./shapes/poplar.js";
import { spruce } from "./shapes/spruce.js";
import { warped } from "./shapes/warped.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/**
 * One kind of saplinger.
 * @typedef {object} Kind
 * @property {string} id such as "oak" in "oak_saplinger"
 * @property {import("./shape.js").Artist} artist draws its plant
 * @property {number} trunk how many blocks wide the trunk is
 * @property {"sapling" | "mangrove" | "crimson" | "warped" | "chorus"} ground what it stands on, also the end of the message that asks for it
 * @property {string[]} treats what it eats
 * @property {string} log
 * @property {string} wood
 * @property {string[]} leaves one for each colour
 * @property {{log: string, leaves: string}} sounds
 * @property {string[]} biomes where it lives
 */

/** @param {string} id @param {import("./shape.js").Artist} artist @param {number} trunk @param {string[]} biomes @param {Partial<Kind>} [other] @returns {Kind} */
const tree = (id, artist, trunk, biomes, other) => ({
    id, artist, trunk, ground: "sapling", treats: ["minecraft:carrot"], log: `minecraft:${id}_log`, wood: `minecraft:${id}_wood`, leaves: [`minecraft:${id}_leaves`],
    sounds: { log: "place.wood", leaves: "place.grass" }, biomes: biomes.map((biome) => `minecraft:${biome}`), ...other,
});
/** @param {"crimson" | "warped"} id @param {import("./shape.js").Artist} artist @param {string} wart */
const fungus = (id, artist, wart) => tree(id, artist, 1, [`${id}_forest`], {
    ground: id, treats: ["minecraft:crimson_fungus", "minecraft:warped_fungus"], log: `minecraft:${id}_stem`, wood: `minecraft:${id}_hyphae`, leaves: [wart], sounds: { log: "place.stem", leaves: "place.nether_wart" },
});

const BIRCHES = ["birch_forest", "birch_forest_hills", "birch_forest_mutated", "birch_forest_hills_mutated"];
const WINDSWEPT = ["extreme_hills_plus_trees", "extreme_hills_plus_trees_mutated"];
const TAIGAS = ["taiga", "taiga_hills", "taiga_mutated", "cold_taiga", "cold_taiga_hills", "cold_taiga_mutated", "mega_taiga", "mega_taiga_hills", "redwood_taiga_mutated", "redwood_taiga_hills_mutated"];
const JUNGLES = ["jungle", "jungle_hills", "jungle_mutated", "jungle_edge", "jungle_edge_mutated", "bamboo_jungle", "bamboo_jungle_hills"];
const SAVANNAS = ["savanna", "savanna_mutated", "savanna_plateau", "savanna_plateau_mutated"];

const COFFEE_LEAVES = "quality_of_life:coffee_leaves";

export const KINDS = [
    tree("oak", oak, 1, ["forest", "forest_hills", "flower_forest", ...WINDSWEPT]),
    tree("birch", birch, 1, ["forest", "forest_hills", "flower_forest", ...BIRCHES]),
    tree("spruce", spruce, 2, [...TAIGAS, ...WINDSWEPT]),
    tree("jungle", jungle, 2, JUNGLES),
    tree("dark_oak", darkOak, 2, ["roofed_forest", "roofed_forest_mutated"]),
    tree("cherry", cherry, 1, ["cherry_grove"], { sounds: { log: "place.cherry_wood", leaves: "place.cherry_leaves" } }),
    tree("pale_oak", paleOak, 2, ["pale_garden"]),
    tree("poplar", poplar, 1, ["dappled_forest"], {
        leaves: ["minecraft:red_poplar_leaves", "minecraft:orange_poplar_leaves", "minecraft:yellow_poplar_leaves"], sounds: { log: "place.wood", leaves: "block.poplar_leaves.place" },
    }),
    tree("mangrove", mangrove, 1, ["mangrove_swamp"], { ground: "mangrove" }),
    tree("acacia", acacia, 1, SAVANNAS),
    // Where its own small trees grow
    tree("coffee", coffee, 1, [...SAVANNAS, ...JUNGLES], { log: "quality_of_life:coffee_log", wood: "quality_of_life:coffee_wood", leaves: [COFFEE_LEAVES] }),
    fungus("crimson", crimson, "minecraft:nether_wart_block"),
    fungus("warped", warped, "minecraft:warped_wart_block"),
    tree("chorus", chorus, 1, ["the_end"], { ground: "chorus", treats: ["minecraft:chorus_fruit"], sounds: { log: "place.stone", leaves: "place.stone" } }),
];
const BY_ID = new Map(KINDS.map((kind) => [kind.id, kind]));
/** @param {string} id */
export const kindOf = (id) => BY_ID.get(id);
/** @param {Kind} kind */
export const entityOf = (kind) => `quality_of_life:${kind.id}_saplinger`;
const BY_ENTITY = new Map(KINDS.map((kind) => [entityOf(kind), kind]));
/** @param {import("@minecraft/server").Entity} entity */
export const kindOfEntity = (entity) => BY_ENTITY.get(entity.typeId);
export const SAPLINGERS = [...BY_ENTITY.keys()];
/** Only trees have leaves that decay. @param {Kind} kind */
export const hasLeaves = (kind) => kind.ground === "sapling" || kind.ground === "mangrove";
/** Whether its wood and its leaves are blocks of this add-on. @param {Kind} kind */
export const isOurs = (kind) => kind.log.startsWith("quality_of_life:");

const LEAVES = [...[
    "oak_leaves", "birch_leaves", "spruce_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "cherry_leaves", "pale_oak_leaves", "azalea_leaves", "azalea_leaves_flowered",
    "red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves",
].map((id) => `minecraft:${id}`), COFFEE_LEAVES];
/** The weak plants that saplings push aside. */
const WEAK = [
    "dandelion", "golden_dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose",
    "torchflower", "open_eyeblossom", "closed_eyeblossom", "pale_moss_carpet", "short_grass", "fern", "deadbush", "vine", "glow_lichen", "sunflower", "lilac", "rose_bush", "peony", "tall_grass", "large_fern",
    "hanging_roots", "pitcher_plant", "seagrass", "bush", "firefly_bush", "warped_roots", "nether_sprouts", "crimson_roots", "leaf_litter", "short_dry_grass", "tall_dry_grass", "red_shrub",
].map((id) => `minecraft:${id}`);
const REPLACEABLE = ["minecraft:air", "minecraft:water", "minecraft:flowing_water", ...LEAVES, ...WEAK];
const IS_REPLACEABLE = new Set(REPLACEABLE);
const IS_LEAVES = new Set(LEAVES);
const SNOW = "minecraft:snow_layer";
const PROPAGULE = "minecraft:mangrove_propagule";
/** Mangroves grow through the moss on other roots, as in the normal game, and through the lily pads on the water that they stand in. */
const IN_SWAMPS = ["minecraft:moss_carpet", "minecraft:waterlily"];

/** Air, leaves and what hangs from them, water, thin snow and weak plants. @param {Kind} kind @param {Block} block */
export const canReplace = (kind, block) => IS_REPLACEABLE.has(block.typeId) || block.typeId === SNOW && block.permutation.getState("height") === 0
    || block.typeId === PROPAGULE && block.permutation.getState("hanging") === true || kind.ground === "mangrove" && IN_SWAMPS.includes(block.typeId);
/** The same as a question to the game: all that a plant may not replace. @param {Kind} kind @returns {import("@minecraft/server").BlockFilter} */
export const inTheWay = (kind) => ({
    excludeTypes: kind.ground === "mangrove" ? [...REPLACEABLE, ...IN_SWAMPS] : REPLACEABLE,
    excludePermutations: [
        ...[false, true].map((covered) => BlockPermutation.resolve(SNOW, { height: 0, covered_bit: covered })),
        ...[0, 1, 2, 3, 4].map((age) => BlockPermutation.resolve(PROPAGULE, { hanging: true, propagule_stage: age })),
    ],
});
/** @param {Block} block */
export const isLeafBlock = (block) => IS_LEAVES.has(block.typeId);
/** @param {Block} block */
export const isWet = (block) => block.isLiquid || block.isWaterlogged;
/** Water that doesn't flow anywhere. It is called flowing for a moment whenever something changes beside it. @param {Block} block */
export const isStill = (block) => block.isWaterlogged || /:(flowing_)?water$/.test(block.typeId) && block.permutation.getState("liquid_depth") === 0;
/** Trunks, branches, roots and the blocks of huge fungi and chorus plants, inside which nobody can move. @param {Block} block */
export const isDense = (block) => /(_log|_wood|_roots|_stem|_hyphae|wart_block|:shroomlight|:chorus_plant|:chorus_flower)$/.test(block.typeId);

/**
 * How high a block is at one place in it, from 0 to 1. What one simply walks through is not high at all.
 * @param {Block} block @param {number} [dx] @param {number} [dz]
 */
export function heightOf(block, dx = 0.5, dz = 0.5) {
    if (block.isAir) return 0;
    const { dimension, x, y, z } = block;
    // From right below its top to its bottom, so that the blocks above and below play no role.
    const hit = dimension.getBlockFromRay({ x: x + dx, y: y + 0.999, z: z + dz }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: false });
    if (!hit || hit.block.y !== y) return 0;
    return hit.face === Direction.Up && hit.faceLocation.y > 0 ? hit.faceLocation.y : 1;
}

/** Just inside the corners of a block. A chest is a little smaller. */
const CORNERS = [[0.01, 0.01], [0.99, 0.01], [0.01, 0.99], [0.99, 0.99]];
/** Farmland, paths and mud are a little lower than a whole block. */
const ALMOST_WHOLE = 0.85;
/** Whether a root can stand on what is at a place, unlike on a torch, a fence or a slab. @param {Dimension} dimension @param {Vector3} at */
export function isFirm(dimension, at) {
    const block = blockAt(dimension, at);
    return block !== undefined && CORNERS.every(([dx, dz]) => heightOf(block, dx, dz) >= ALMOST_WHOLE);
}

const SOIL = ["grass_block", "dirt", "coarse_dirt", "dirt_with_roots", "podzol", "mycelium", "farmland", "moss_block", "pale_moss_block", "mud", "muddy_mangrove_roots"].map((id) => `minecraft:${id}`);
/** The same ground that the plant needs in the normal game. */
export const GROUND = {
    sapling: new Set(SOIL),
    mangrove: new Set([...SOIL, "minecraft:clay"]),
    crimson: new Set(["minecraft:crimson_nylium"]),
    warped: new Set(["minecraft:warped_nylium"]),
    chorus: new Set(["minecraft:end_stone"]),
};

/** The swamps of mangroves are half water. */
const DEEPEST_WATER = 2;

/** @param {Kind} kind @param {Dimension} dimension @param {Vector3} spot */
export function canGrowAt(kind, dimension, spot) {
    const block = blockAt(dimension, spot);
    const ground = blockAt(dimension, { ...spot, y: spot.y - 1 });
    return block !== undefined && ground !== undefined && GROUND[kind.ground].has(ground.typeId) && canReplace(kind, block) && isShallow(kind, block);
}

/** Dry for most of them, while mangroves may also stand in some still water. @param {Kind} kind @param {Block} block */
function isShallow(kind, block) {
    const deepest = kind.ground === "mangrove" ? DEEPEST_WATER : 0;
    for (let depth = 0; depth <= deepest; depth++) {
        const water = blockAt(block.dimension, { x: block.x, y: block.y + depth, z: block.z });
        if (!water || !isWet(water)) return water !== undefined;
        if (!isStill(water)) return false;
    }
    return false;
}

/** Every place the trunk can stand so that it covers this spot and has the right ground all the way under it. @param {Kind} kind @param {Dimension} dimension @param {Vector3} spot */
export function trunkSpots(kind, dimension, spot) {
    const spots = [];
    const first = 1 - kind.trunk;
    for (let x = first; x <= 0; x++) {
        for (let z = first; z <= 0; z++) {
            const corner = { x: spot.x + x, y: spot.y, z: spot.z + z };
            let fits = true;
            for (let i = 0; i < kind.trunk * kind.trunk; i++) fits &&= canGrowAt(kind, dimension, { x: corner.x + i % kind.trunk, y: corner.y, z: corner.z + Math.floor(i / kind.trunk) });
            if (fits) spots.push(corner);
        }
    }
    return spots;
}

/** The block that somebody stands in. Half a block up, because one sinks into ground such as farmland. @param {Vector3} feet */
export const standsIn = (feet) => floor({ x: feet.x, y: feet.y + 0.5, z: feet.z });

/** Where the plant of a saplinger would stand. Only a mangrove grows on the ground below the water that it floats on. @param {Kind} kind @param {Dimension} dimension @param {Vector3} feet */
export function spotOf(kind, dimension, feet) {
    const spot = standsIn(feet);
    for (let down = 0; kind.ground === "mangrove" && down <= DEEPEST_WATER; down++) {
        const below = blockAt(dimension, { ...spot, y: spot.y - 1 });
        if (!below || !isStill(below)) break;
        spot.y--;
    }
    return spot;
}
