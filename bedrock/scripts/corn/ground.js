// What the land around a village is like: how high its ground is, and where houses, water and trees are.
import { BlockTypes, BlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { isNewChunk } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */

/** @param {string} names */
const words = (names) => new Set(names.trim().split(/\s+/).map((name) => `minecraft:${name}`));
/** What the game covers the land with. A maze can take its place. */
export const GROUND = words("grass_block dirt coarse_dirt podzol mycelium dirt_with_roots moss_block mud clay stone granite diorite andesite tuff gravel sand sandstone infested_stone coal_ore iron_ore copper_ore");
/** But it only stands where grass and trees grow, and not on a beach or on rock. */
const SOIL = words("grass_block dirt coarse_dirt podzol mycelium dirt_with_roots moss_block");
const WATER = words("water flowing_water ice seagrass kelp waterlily lava flowing_lava packed_ice powder_snow snow_layer snow");
const PLANTS = words(`
    short_grass tall_grass fern large_fern bush firefly_bush short_dry_grass tall_dry_grass deadbush leaf_litter pink_petals wildflowers moss_carpet red_mushroom brown_mushroom sweet_berry_bush pumpkin vine bee_nest
    dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony open_eyeblossom closed_eyeblossom shelf_mushroom`);
/** @param {string} type */
export const isGround = (type) => GROUND.has(type);
/** @param {string} type */
export const isSoil = (type) => SOIL.has(type);
/** @param {string} type */
export const isPlant = (type) => PLANTS.has(type);
/** Coffee trees have crops and data of their own, so they count as something that somebody built. @param {string} type */
export const isLog = (type) => type.startsWith("minecraft:") && type.endsWith("_log") && !type.includes("stripped");
/** @param {string} type */
export const isLeaves = (type) => type.endsWith("_leaves") || type.endsWith("_leaves_flowered");
/** @type {string[] | undefined} */
let natural;
/** What the land is made of, and what grows on it. Whatever else is there somebody has put there. */
export const ofLand = () => (natural ??= BlockTypes.getAll().map(({ id }) => id).filter((type) => isGround(type) || isPlant(type) || isLeaves(type) || isLog(type)));
/** What houses are made of, and how many columns of it are around one at least. There are fewer at lamps and wells. Mossy cobblestone doesn't count, because boulders in old growth taigas are made of it. */
const HOUSE = /:(oak|spruce|birch|cobblestone)_(planks|stairs)$|:cobblestone$|stripped_|terracotta$|glass|_door$|:bed$/, MANY = 4;
/** So far below the other houses is none. In ravines lava and water make cobblestone. */
const DEEP = 20;

/** What is in a column. Snow, sand and rock count as water, because there is no maze either. */
export const FREE = 0, WET = 1, BUILT = 2, TREE = 3;
const CHUNK = 16;
/** Between these heights water matters. No village is lower. */
const LOW = 50, TOP = 319;
/** How near the houses are, for columns that are farther than this. */
export const FAR = 999;

export class Ground {
    /** @param {Dimension} dimension @param {Place} from a corner, and whole chunks from there on @param {number} size */
    constructor(dimension, from, size) {
        this.dimension = dimension;
        this.from = from;
        this.size = size;
        const count = size * size;
        this.high = new Int16Array(count);
        this.kind = new Uint8Array(count);
        /** 1 in land that was made with this add-on. */
        this.isNew = new Uint8Array(count);
        /** How far the nearest house is, and which column that is. */
        this.far = new Int16Array(count).fill(FAR);
        this.house = new Int32Array(count).fill(-1);
        /** How many columns belong to houses. */
        this.houses = 0;
    }

    /** @param {number} x @param {number} z both in the world */
    at(x, z) {
        return (x - this.from.x) * this.size + z - this.from.z;
    }

    /** @param {number} column @returns {Place} */
    placeOf(column) {
        return { x: this.from.x + Math.floor(column / this.size), z: this.from.z + column % this.size };
    }

    /** The eight columns around one. @param {number} column */
    around(column) {
        const { size } = this, x = Math.floor(column / size), z = column % size, found = [];
        for (let a = Math.max(0, x - 1); a <= Math.min(size - 1, x + 1); a++) for (let c = Math.max(0, z - 1); c <= Math.min(size - 1, z + 1); c++) if (a !== x || c !== z) found.push(a * size + c);
        return found;
    }

    /** Reads all of it. Its land has to be loaded. */
    * read() {
        const { dimension, from, size } = this, houses = [], wet = { includeTypes: known(...WATER) };
        for (let x = from.x; x < from.x + size; x += CHUNK) {
            for (let z = from.z; z < from.z + size; z += CHUNK) {
                const isNew = isNewChunk(dimension, x, z) ? 1 : 0, isDry = !dimension.containsBlock(new BlockVolume({ x, y: LOW, z }, { x: x + CHUNK - 1, y: TOP, z: z + CHUNK - 1 }), wet, true);
                for (let a = x; a < x + CHUNK; a++) {
                    for (let c = z; c < z + CHUNK; c++) {
                        const column = this.at(a, c);
                        this.isNew[column] = isNew;
                        if (this.readColumn(a, c, column, isDry)) houses.push(column);
                    }
                    yield;
                }
            }
        }
        const all = new Set(houses), low = houses.map((column) => this.high[column]).sort((a, b) => a - b)[houses.length >> 1] - DEEP, real = [];
        for (const [i, column] of houses.entries()) {
            if (this.high[column] > low && this.around(column).filter((other) => all.has(other)).length >= MANY) real.push(column);
            if (i % 128 === 127) yield;
        }
        this.houses = real.length;
        yield* this.spread(real);
    }

    /** Returns whether there is a house. @param {number} x @param {number} z @param {number} column @param {boolean} isDry whether there is no water anywhere near. To look for it takes longer than everything else */
    readColumn(x, z, column, isDry) {
        let block = this.dimension.getTopmostBlock({ x, z }), kind = FREE;
        // The game looks through water and snow
        const above = isDry ? undefined : block?.above();
        if (above && (WATER.has(above.typeId) || above.isWaterlogged)) kind = WET;
        for (; block; block = block.below()) {
            const type = block.typeId;
            if (GROUND.has(type)) break;
            if (!isDry && (WATER.has(type) || block.isWaterlogged)) kind = WET;
            else if (isLog(type)) kind = TREE;
            else if (!block.isAir && !isPlant(type) && !isLeaves(type)) {
                this.kind[column] = BUILT;
                this.high[column] = block.y;
                return HOUSE.test(type);
            }
            if (kind === WET) break;
        }
        this.kind[column] = block && SOIL.has(block.typeId) ? kind : WET;
        this.high[column] = block?.y ?? 0;
        return false;
    }

    /** Works out for every column how far the nearest house is, in steps to all eight sides. @param {number[]} houses */
    * spread(houses) {
        const { far, house, size } = this;
        for (const column of houses) [far[column], house[column]] = [0, column];
        for (const [i, column] of houses.entries()) {
            // Without around(), because this is done for every column of the land
            const z = column % size, x = (column - z) / size, left = Math.max(0, z - 1), right = Math.min(size - 1, z + 1);
            for (let row = Math.max(0, x - 1) * size; row <= Math.min(size - 1, x + 1) * size; row += size) {
                for (let next = row + left; next <= row + right; next++) {
                    if (far[next] !== FAR) continue;
                    far[next] = far[column] + 1;
                    house[next] = house[column];
                    houses.push(next);
                }
            }
            if (i % 128 === 0) yield;
        }
    }
}
