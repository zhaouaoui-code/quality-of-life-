// Where somebody can stand, and what can be torn down.
import { BlockVolume } from "@minecraft/server";
import { blockAt, sees } from "./places.js";
import { add } from "./vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @param {string} names */
const blocks = (names) => names.trim().split(/\s+/).map((name) => (name.includes(":") ? name : `minecraft:${name}`));

const LIQUIDS = blocks("water flowing_water lava flowing_lava");
/** Plants and webs that the Shroomlord can't be kept from by. */
const WEAK = new Set(blocks(`
    quality_of_life:slowing_roots quality_of_life:thorny_roots red_mushroom_block brown_mushroom_block mushroom_stem red_mushroom brown_mushroom
    dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley wither_rose torchflower
    open_eyeblossom closed_eyeblossom short_grass tall_grass fern large_fern bush short_dry_grass tall_dry_grass deadbush firefly_bush sweet_berry_bush vine web
    crimson_fungus warped_fungus crimson_roots warped_roots nether_sprouts`));
/** @param {string} type */
export const isWeak = (type) => WEAK.has(type) || type.endsWith("_leaves") || type.endsWith("_leaves_flowered");

/** Nothing that anybody would mind standing in. */
const HARMLESS = blocks(`
    air light_block_0 short_grass tall_grass fern large_fern bush short_dry_grass tall_dry_grass deadbush firefly_bush vine glow_lichen leaf_litter hanging_roots crimson_roots warped_roots nether_sprouts
    dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley torchflower open_eyeblossom closed_eyeblossom
    red_mushroom brown_mushroom crimson_fungus warped_fungus snow_layer pink_petals wildflowers`);
/** @param {string} type */
export const isHarmless = (type) => HARMLESS.includes(type);
const DANGEROUS = new Set(blocks("magma cactus campfire soul_campfire wither_rose sweet_berry_bush web powder_snow fire soul_fire"));

/** The blocks that somebody of this size who stands here is in. @param {Vector3} feet a block @param {number} side how many blocks he is in each way @param {number} high */
function body(feet, side, high) {
    const around = side >> 1;
    return new BlockVolume({ x: feet.x - around, y: feet.y, z: feet.z - around }, { x: feet.x + around, y: feet.y + high - 1, z: feet.z + around });
}

/** How high the solid part of a block is that one comes upon from above, from 0 to 1. 0 if there is none. @param {Dimension} dimension @param {Vector3} place @param {number} [from] */
export function topOf(dimension, place, from = 1.01) {
    const hit = dimension.getBlockFromRay({ x: place.x + 0.5, y: place.y + from, z: place.z + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: false, includeLiquidBlocks: false });
    if (hit?.block.y !== place.y) return 0;
    // At the top of a whole block the game says 0.
    return hit.faceLocation.y < 0.001 ? 1 : hit.faceLocation.y;
}

/** Whether somebody would bump into a block. What only covers the ground, like a carpet, doesn't count. @param {Dimension} dimension @param {Vector3} place */
const isInTheWay = (dimension, place) => topOf(dimension, place, 0.999) > 0.1;

/** Whether the top of a block carries somebody. @param {Dimension} dimension @param {Vector3} place */
export function isGround(dimension, place) {
    const block = blockAt(dimension, place);
    if (!block || block.isAir || block.isLiquid || block.typeId.endsWith("_leaves") || DANGEROUS.has(block.typeId)) return false;
    return topOf(dimension, place) > 0.86;
}

/**
 * Whether somebody has room to stand here. It says no where nothing is loaded.
 * @param {Dimension} dimension @param {Vector3} feet a block @param {number} side how many blocks wide, an odd number @param {number} high
 * @param {(type: string, place: Vector3) => boolean} [ignored] blocks that don't count
 */
export function hasRoom(dimension, feet, side, high, ignored = () => false) {
    try {
        const all = body(feet, side, high);
        if (!dimension.containsBlock(all, { excludeTypes: ["minecraft:air"] })) return true;
        for (const place of dimension.getBlocks(all, { excludeTypes: ["minecraft:air"] }).getBlockLocationIterator()) {
            if (isInTheWay(dimension, place) && !ignored(blockAt(dimension, place)?.typeId ?? "", place)) return false;
        }
        return true;
    } catch {
        return false;
    }
}

/** Solid ground, room, and no water or lava. @param {Dimension} dimension @param {Vector3} feet @param {number} side @param {number} high */
export function canStandAt(dimension, feet, side, high) {
    return isGround(dimension, add(feet, { x: 0, y: -1, z: 0 })) && hasRoom(dimension, feet, side, high) && !dimension.containsBlock(body(feet, side, high), { includeTypes: LIQUIDS });
}

/** Whether somebody who is put here stays unhurt: nothing that he would burn, drown or get stuck in, and solid ground at most so many blocks below him. @param {Dimension} dimension @param {Vector3} feet @param {number} drop */
export function landsWell(dimension, feet, drop) {
    for (let down = -1; down <= drop; down++) {
        const place = add(feet, { x: 0, y: -down, z: 0 }), block = blockAt(dimension, place);
        if (!block || block.isLiquid || DANGEROUS.has(block.typeId)) return false;
        if (down >= 0 && topOf(dimension, place) > 0) return true;
    }
    return false;
}

/** Solid ground, and nothing around him but air and harmless plants. @param {Dimension} dimension @param {Vector3} feet @param {number} [side] @param {number} [high] */
export function isSafe(dimension, feet, side = 1, high = 2) {
    try {
        return isGround(dimension, add(feet, { x: 0, y: -1, z: 0 })) && !dimension.containsBlock(body(feet, side, high), { excludeTypes: HARMLESS });
    } catch {
        return false;
    }
}

/** The air above solid ground that is nearest to this height, or undefined. @param {Dimension} dimension @param {Vector3} start @param {number} steps */
export function findGround(dimension, start, steps) {
    for (let step = 0; step <= steps; step++) {
        for (const y of step ? [start.y - step, start.y + step] : [start.y]) {
            const feet = { x: start.x, y, z: start.z };
            if (blockAt(dimension, feet)?.isAir && isGround(dimension, { ...feet, y: y - 1 })) return feet;
        }
    }
    return undefined;
}

/** Whether nothing is between a place and any part of somebody: his eyes, his middle or his feet. @param {Dimension} dimension @param {Vector3} from @param {import("@minecraft/server").Entity} entity */
export function isOpen(dimension, from, entity) {
    return [entity.getHeadLocation(), entity.getAABB().center, add(entity.location, { x: 0, y: 0.1, z: 0 })].some((to) => sees(dimension, from, to));
}

/** In the middle of a block, on its ground. @param {Vector3} block */
export const standing = (block) => ({ x: block.x + 0.5, y: block.y, z: block.z + 0.5 });

/** @template T @param {T[]} list @returns {T[]} the same list in any order */
export function shuffled(list) {
    for (let i = list.length - 1; i > 0; i--) {
        const other = Math.floor(Math.random() * (i + 1));
        [list[i], list[other]] = [list[other], list[i]];
    }
    return list;
}
