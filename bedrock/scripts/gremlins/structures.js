/**
 * The structures that gremlins love. Scripts can't ask where structures are, but each one has blocks that nature doesn't have.
 */
import { BlockVolume } from "@minecraft/server";
import { isRock, known } from "./grounds.js";
import { HOMES } from "./kinds.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./kinds.js").Home} Home */

/**
 * marks: what it is built of. biome: where it always is. without: what is close if it is something else. isInRock: houses have such things too, but no rock above.
 * @typedef {{home: Home, marks: string[], biome?: string, without?: string[], isInRock?: boolean}} Structure
 */

const SUPPORTS = ["oak_planks", "dark_oak_planks"];
/** @type {Structure[] | undefined} */
let overworld;
/** @type {Structure[] | undefined} */
let nether;

/** @param {Dimension} dimension @returns {Structure[]} */
function structuresOf(dimension) {
    if (dimension.id === "minecraft:overworld") return overworld ??= [
        { home: HOMES.ancient_city, biome: "minecraft:deep_dark", marks: known("deepslate_tiles", "cracked_deepslate_tiles", "deepslate_bricks", "cracked_deepslate_bricks", "chiseled_deepslate", "polished_deepslate", "reinforced_deepslate", "gray_wool") },
        { home: HOMES.trial_chambers, marks: known("tuff_bricks", "chiseled_tuff_bricks", "chiseled_tuff", "polished_tuff", "trial_spawner", "vault") },
        // Trial chambers have cobwebs too.
        { home: HOMES.mineshaft, isInRock: true, without: known("tuff_bricks"), marks: known("oak_fence", "dark_oak_fence", "rail", "web") },
    ];
    if (dimension.id === "minecraft:nether") return nether ??= [
        { home: HOMES.fortress, marks: known("nether_brick", "nether_brick_fence", "nether_brick_stairs") },
        // Ruined portals are built of the same.
        { home: HOMES.bastion, without: known("obsidian", "crying_obsidian"), marks: known("polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "chiseled_polished_blackstone", "gilded_blackstone") },
    ];
    return [];
}

/** Everything that is not further away than this, without what is above or below the world. @param {Dimension} dimension @param {Vector3} place @param {number} distance @param {number} [height] */
export function boxAround(dimension, { x, y, z }, distance, height = distance) {
    const { min, max } = dimension.heightRange;
    const inside = (/** @type {number} */ y) => Math.min(Math.max(y, min), max - 1);
    return new BlockVolume({ x: x - distance, y: inside(y - height), z: z - distance }, { x: x + distance, y: inside(y + height), z: z + distance });
}

/** @param {Dimension} dimension @param {Vector3} place @param {number} distance @param {string[]} includeTypes */
const isAround = (dimension, place, distance, includeTypes) => dimension.containsBlock(boxAround(dimension, place, distance), { includeTypes }, true);

/** Whether a place where somebody can stand is in such a structure. @param {Dimension} dimension @param {Vector3} place @param {Structure} structure */
function isIn(dimension, place, { marks, biome, without, isInRock }) {
    if (!isAround(dimension, place, 3, marks) || biome && dimension.getBiome(place).id !== biome || without && isAround(dimension, place, 10, without)) return false;
    return !isInRock || isRock(dimension.getBlockAbove({ ...place, y: place.y + 2 }, { includePassableBlocks: false, includeLiquidBlocks: false, excludeTypes: [...marks, ...known(...SUPPORTS)] })?.typeId ?? "");
}

/** Whether this is a part of any of them. @param {Dimension} dimension @param {Vector3} place */
export const isInStructure = (dimension, place) => structuresOf(dimension).some((structure) => isAround(dimension, place, 10, structure.marks));

/**
 * All parts of such structures in a box: whole pieces of the world of 16 blocks each way, which is a question that costs next to nothing.
 * @param {Dimension} dimension @param {BlockVolume} box
 * @returns {Generator<void, {from: Vector3, to: Vector3, home: Home, holds: (place: Vector3) => boolean}[]>}
 */
export function* findRooms(dimension, box) {
    const rooms = [];
    const from = box.getMin();
    const to = box.getMax();
    for (const structure of structuresOf(dimension)) {
        const marks = { includeTypes: structure.marks };
        if (!dimension.containsBlock(box, marks, true)) continue;
        for (let x = from.x & ~15; x <= to.x; x += 16) for (let z = from.z & ~15; z <= to.z; z += 16) {
            for (let y = from.y & ~15; y <= to.y; y += 16) {
                const room = { from: { x, y, z }, to: { x: x + 15, y: y + 15, z: z + 15 } };
                if (dimension.containsBlock(new BlockVolume(room.from, room.to), marks, true)) rooms.push({ ...room, home: structure.home, holds: (/** @type {Vector3} */ place) => isIn(dimension, place, structure) });
            }
            yield;
        }
    }
    return rooms;
}
