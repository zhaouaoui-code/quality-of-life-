/**
 * Finds the lights that somebody placed. Where they are the place is explored, and gremlins don't appear there. The light of nature, such as lava, glowing plants and the sun, doesn't matter.
 */
import { Direction, system, world } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { SIDES, add, distance, key } from "../lib/vectors.js";
import { known } from "./grounds.js";
import { boxAround, isInStructure } from "./structures.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far away from such a light they stay, also behind a wall. */
export const DISTANCE = 16;

const COLORS = ["", "white_", "orange_", "magenta_", "light_blue_", "yellow_", "lime_", "pink_", "gray_", "light_gray_", "cyan_", "purple_", "blue_", "brown_", "green_", "red_", "black_"];
const AGES = ["", "exposed_", "weathered_", "oxidized_", "waxed_", "waxed_exposed_", "waxed_weathered_", "waxed_oxidized_"];
const CANDLES = COLORS.flatMap((color) => [`${color}candle`, `${color}candle_cake`]);
const BULBS = AGES.map((age) => `${age}copper_bulb`);
const VINES = ["cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries"];

/** @param {string[]} names */
const set = (names) => new Set(names.map((name) => (name.includes(":") ? name : `minecraft:${name}`)));
/** Lights that people make. */
const MADE = set([
    "torch", "soul_torch", "copper_torch", "redstone_torch", "underwater_torch", "colored_torch_red", "colored_torch_green", "colored_torch_blue", "colored_torch_purple",
    "lantern", "soul_lantern", ...AGES.map((age) => `${age}copper_lantern`), "campfire", "soul_campfire", ...CANDLES, "lit_pumpkin", "glowstone", "shroomlight", "sea_lantern",
    "ochre_froglight", "verdant_froglight", "pearlescent_froglight", "redstone_lamp", "lit_redstone_lamp", ...BULBS, "end_rod", "beacon", "conduit", ...Array.from({ length: 15 }, (_, i) => `light_block_${i + 1}`),
    "cauldron", "lit_furnace", "lit_blast_furnace", "lit_smoker", "enchanting_table", "ender_chest", "respawn_anchor", "portal",
    "quality_of_life:copper_wire", "quality_of_life:tesla_coil", "quality_of_life:thors_hammer",
]);
/** This is another block while it shines. */
const DARK_LAMP = "minecraft:redstone_lamp";
/** Of those that people make, the ones that are also found in structures. */
const IN_STRUCTURES = set([...CANDLES, "lantern", "soul_lantern", "redstone_lamp", "lit_redstone_lamp", "redstone_torch", ...BULBS]);
/** Mineshafts have torches on their wooden supports. */
const TORCH = "minecraft:torch";
const SUPPORTS = set(["oak_planks", "dark_oak_planks"]);
/** Of those that people make, the ones that grow in the Nether. */
const IN_NETHER = set(["glowstone", "shroomlight"]);
/** Lights of nature. They only count if somebody placed them. */
const NATURAL = set(["lava", "flowing_lava", "glow_lichen", ...VINES, "sea_pickle", "large_amethyst_bud", "amethyst_cluster", "crying_obsidian", "sculk_catalyst", "trial_spawner", "vault", "ice_crystal", "quality_of_life:spore_heart"]);

/** Everything that can be out has a state that says so. @param {Block} block */
function shines(block) {
    const { lit, extinguished, respawn_anchor_charge, cauldron_liquid, fill_level, dead_bit, "quality_of_life:lit": isLit } = block.permutation.getAllStates();
    if (block.typeId === DARK_LAMP || lit === false || isLit === false || extinguished === true || dead_bit === true || respawn_anchor_charge === 0) return false;
    return cauldron_liquid === undefined || cauldron_liquid === "lava" && fill_level !== 0;
}

/** Whether what somebody placed here shines now. Vines that they planted grow down, and any part of them may get glow berries. @param {Block | undefined} block */
function shinesNow(block) {
    if (!block?.isValid || !canShine(block.typeId)) return false;
    if (!block.typeId.startsWith("minecraft:cave_vines")) return shines(block);
    for (let part = /** @type {Block | undefined} */ (block); part?.typeId.startsWith("minecraft:cave_vines"); part = part.below()) if (part.typeId !== "minecraft:cave_vines") return true;
    return false;
}

/** Candles and lamps may be lit later, and vines may get glow berries. @param {string} type */
export const canShine = (type) => MADE.has(type) || NATURAL.has(type);

/**
 * Whether this is certainly a light that somebody placed, even if nobody has seen it.
 * @param {Block} block @param {(dimension: Dimension, place: Vector3) => boolean} [isThere] whether a place is in a structure
 */
function isMadeByPeople(block, isThere = isInStructure) {
    const { typeId, dimension, location } = block;
    if (!MADE.has(typeId) || IN_NETHER.has(typeId) && dimension.id === "minecraft:nether") return false;
    const isFoundThere = IN_STRUCTURES.has(typeId)
        || typeId === TORCH && [SIDES.north, SIDES.south, SIDES.west, SIDES.east].some((side) => SUPPORTS.has(blockAt(dimension, add(location, side))?.typeId ?? ""));
    return !isFoundThere || !isThere(dimension, location);
}

// Where somebody placed a light that looks as if it was always there. Saved for each chunk, such as "3,-20,14;5,-20,14". If there are too many, the oldest are forgotten.
const SAVED = "quality_of_life:placed_lights";
const MAX_IN_CHUNK = 64;
const MAX_CHUNKS = 2000;
/** @type {Set<string> | undefined} */
let chunks;

/** @param {Dimension} dimension @param {number} x @param {number} z the chunk that this is in */
const chunkKey = (dimension, x, z) => `${SAVED}:${dimension.id.slice("minecraft:".length)}:${x >> 4}:${z >> 4}`;

/** @param {string} chunk @returns {Vector3[]} */
function load(chunk) {
    const saved = world.getDynamicProperty(chunk);
    return typeof saved === "string" && saved !== "" ? saved.split(";").map((place) => place.split(",").map(Number)).map(([x, y, z]) => ({ x, y, z })) : [];
}

/** Somebody placed this. If it is a light that could also have been there before, only this knows that it was not. @param {Block | undefined} block */
function remember(block) {
    if (!block?.isValid || !canShine(block.typeId) || isMadeByPeople(block)) return;
    const chunk = chunkKey(block.dimension, block.x, block.z);
    // The others may be gone by now.
    const places = load(chunk).filter((place) => key(place) !== key(block.location) && canShine(blockAt(block.dimension, place)?.typeId ?? ""));
    places.push(block.location);
    world.setDynamicProperty(chunk, places.slice(-MAX_IN_CHUNK).map(key).join(";"));
    chunks ??= new Set(world.getDynamicPropertyIds().filter((id) => id.startsWith(SAVED)));
    chunks.delete(chunk);
    chunks.add(chunk);
    for (const oldest of chunks) {
        if (chunks.size <= MAX_CHUNKS) break;
        chunks.delete(oldest);
        world.setDynamicProperty(oldest, undefined);
    }
}

world.afterEvents.playerPlaceBlock.subscribe(({ block }) => remember(block));

/** @type {Record<Direction, Vector3>} */
const TOWARDS = { [Direction.Up]: SIDES.up, [Direction.Down]: SIDES.down, [Direction.North]: SIDES.north, [Direction.South]: SIDES.south, [Direction.East]: SIDES.east, [Direction.West]: SIDES.west };
// Lava that somebody poured out is a light that they placed.
world.afterEvents.playerInteractWithBlock.subscribe(({ block, blockFace, beforeItemStack }) => {
    if (beforeItemStack?.typeId !== "minecraft:lava_bucket") return;
    const { dimension, location } = block;
    system.run(() => {
        // It is poured onto the side that was clicked, or into the place itself if there was only something like grass.
        const poured = [add(location, TOWARDS[blockFace]), location].map((place) => blockAt(dimension, place)).find((place) => place?.typeId === "minecraft:lava" || place?.typeId === "minecraft:flowing_lava");
        remember(poured);
    });
});

/** @type {Map<string, string[]>} */
const searched = new Map();
/** What to look for in a dimension. @param {Dimension} dimension */
function searchedIn({ id }) {
    let types = searched.get(id);
    if (!types) searched.set(id, types = known(...[...MADE].filter((type) => type !== DARK_LAMP && !(id === "minecraft:nether" && IN_NETHER.has(type)))));
    return types;
}

/**
 * A question for one moment: whether somebody has placed a light around a place. There can be hundreds of lights, so this takes breaks and remembers what it found.
 * @param {Dimension} dimension @returns {(place: Vector3) => Generator<void, boolean>}
 */
export function placedLights(dimension) {
    /** @type {Map<string, boolean>} whether a light counts */
    const lights = new Map();
    /** @type {Map<string, boolean>} whether a part of the world of 8 blocks each way is in a structure */
    const parts = new Map();
    /** @param {Dimension} dimension @param {Vector3} place */
    const isThere = (dimension, { x, y, z }) => {
        const part = { x: x & ~7, y: y & ~7, z: z & ~7 };
        let answer = parts.get(key(part));
        if (answer === undefined) parts.set(key(part), answer = isInStructure(dimension, { x: part.x + 4, y: part.y + 4, z: part.z + 4 }));
        return answer;
    };

    return function* (place) {
        const { x, z } = place;
        for (let cx = x - DISTANCE; cx >> 4 <= x + DISTANCE >> 4; cx += 16) for (let cz = z - DISTANCE; cz >> 4 <= z + DISTANCE >> 4; cz += 16) {
            if (load(chunkKey(dimension, cx, cz)).some((light) => distance(light, place) <= DISTANCE && shinesNow(blockAt(dimension, light)))) return true;
        }
        for (const light of dimension.getBlocks(boxAround(dimension, place, DISTANCE), { includeTypes: searchedIn(dimension) }, true).getBlockLocationIterator()) {
            if (distance(light, place) > DISTANCE) continue;
            let counts = lights.get(key(light));
            if (counts === undefined) {
                const block = blockAt(dimension, light);
                lights.set(key(light), counts = block !== undefined && shines(block) && isMadeByPeople(block, isThere));
                if (lights.size % 16 === 0) yield;
            }
            if (counts) return true;
        }
        return false;
    };
}
