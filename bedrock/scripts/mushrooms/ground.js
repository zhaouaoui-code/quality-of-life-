// Where roots and plants can go: the free places on top of the ground.
import { BlockPermutation, Direction } from "@minecraft/server";
import { isWholeStairs } from "../coffeewood/blocks.js";
import { isStairs } from "../coffeewood/kinds.js";
import { blockAbove, blockAt, blockBelow } from "../lib/places.js";
import { key } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const SLOWING_ROOTS = "quality_of_life:slowing_roots";
export const THORNY_ROOTS = "quality_of_life:thorny_roots";
/** @param {string} type */
export const isRoots = (type) => type === SLOWING_ROOTS || type === THORNY_ROOTS;

/** @param {string} names */
export const blocks = (names) => new Set(names.trim().split(/\s+/).map((name) => `minecraft:${name}`));

/** Natural ground that red and crimson spore balls grow plants on. Built floors are left alone. */
const NATURAL = blocks(`
    dirt grass_block podzol coarse_dirt mycelium dirt_with_roots moss_block pale_moss_block mud muddy_mangrove_roots
    sand red_sand suspicious_sand stone granite diorite andesite tuff deepslate netherrack basalt blackstone crimson_nylium warped_nylium
    farmland grass_path gravel clay cobblestone mossy_cobblestone cobbled_deepslate sandstone red_sandstone calcite dripstone_block snow
    soul_sand soul_soil end_stone hardened_clay white_terracotta orange_terracotta yellow_terracotta brown_terracotta red_terracotta light_gray_terracotta`);
/** @param {string} type */
export const isNatural = (type) => NATURAL.has(type) || type === "quality_of_life:ferrite";

/** Weak plants and the like, which make way for whatever is put there. */
const WEAK = blocks(`
    air short_grass fern tall_grass large_fern deadbush bush short_dry_grass tall_dry_grass vine glow_lichen resin_clump leaf_litter hanging_roots
    crimson_roots warped_roots nether_sprouts fire soul_fire structure_void`);

/** Whether something else can be put here without breaking anything. @param {Block} block */
export function isReplaceable(block) {
    const type = block.typeId;
    if (type === "minecraft:snow_layer") return block.permutation.getState("height") === 0;
    return (WEAK.has(type) || type.startsWith("minecraft:light_block")) && !block.isWaterlogged;
}

/** These don't hold anything on top, and for a ray some of them look like whole blocks. */
const NOT_GROUND = /(_leaves|_fence|_wall|glass_pane|_bars|hopper)$/;

/** Puts something else into the place of a block. Nothing stays behind of plants that are two blocks high. @param {Block} block @param {BlockPermutation} permutation */
export function replace(block, permutation) {
    const upper = block.permutation.getState("upper_block_bit");
    if (upper !== undefined) {
        const other = upper ? blockBelow(block) : blockAbove(block);
        if (other?.typeId === block.typeId) other.setType("minecraft:air");
    }
    block.setPermutation(permutation);
}

/** The ground around one place. It remembers what it has looked at, so it is only good for a moment. */
export class Ground {
    /** @param {Dimension} dimension */
    constructor(dimension) {
        this.dimension = dimension;
        /** @type {Map<string, boolean>} */
        this.known = new Map();
    }

    /** Whether roots and plants can sit on the block at this place: its whole top has to be there. Farmland and paths are a little lower than that. @param {Vector3} place */
    isGround(place) {
        const name = key(place);
        let is = this.known.get(name);
        if (is === undefined) {
            is = this.look(place);
            this.known.set(name, is);
        }
        return is;
    }

    /** @param {Vector3} place */
    look(place) {
        const block = blockAt(this.dimension, place);
        if (!block || block.isAir || block.isLiquid || NOT_GROUND.test(block.typeId)) return false;
        if (isNatural(block.typeId)) return true;
        if (isStairs(block.typeId)) return isWholeStairs(block, Direction.Up);
        return [[0.5, 0.5], [0.02, 0.02], [0.98, 0.02], [0.02, 0.98], [0.98, 0.98]].every(([x, z]) => {
            const hit = this.dimension.getBlockFromRay({ x: place.x + x, y: place.y + 1.01, z: place.z + z }, { x: 0, y: -1, z: 0 },
                { maxDistance: 1, includePassableBlocks: false, includeLiquidBlocks: false });
            // the top of a whole block is at 1, which is the 0 of the block above
            return hit?.face === Direction.Up && hit.block.location.y === place.y && hit.faceLocation.y % 1 < 0.001;
        });
    }

    /** A ball can hit a wall, a tree or something that flies, so this looks for the ground below. @param {Vector3} place */
    drop(place) {
        for (let down = 0; down <= 24; down++) if (this.isGround({ ...place, y: place.y - down - 1 })) return { ...place, y: place.y - down };
        return place;
    }

    /**
     * The free block on top of the ground nearest to this height, or undefined if there is none.
     * @param {Vector3} start
     */
    find(start) {
        for (let step = 0; step <= 3; step++) {
            for (const y of step ? [start.y - step, start.y + step] : [start.y]) {
                const block = blockAt(this.dimension, { ...start, y });
                // roots make way for whatever comes next, or a second ball would do nothing
                if (block && (isReplaceable(block) || isRoots(block.typeId)) && this.isGround({ ...start, y: y - 1 })) return block;
            }
        }
        return undefined;
    }
}
