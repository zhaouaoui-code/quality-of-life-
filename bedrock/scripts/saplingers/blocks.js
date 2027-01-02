import { BlockPermutation } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { isLeafBlock, isOurs, isWet } from "./kinds.js";
import { EAST, PART, SIDES, SOUTH, UP, isHanging, isLeaves, isWood, xOf, yOf, zOf } from "./shape.js";

/** @typedef {import("./kinds.js").Kind} Kind */
/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** One block of a plan. Logs, leaves and light have the numbers of PART, and the others follow here. All are below 64, so each fits into one letter when it is saved. */
export const LOOK = {
    /** What becomes of grass under wood. */
    DIRT: 11,
    MOSS: 12,
    MOSS_TIP: 13,
    ROOT: 14,
    CARPET: 15,
    /** Plus one bit for each side that a vine holds on to. */
    VINE: 16,
    /** Plus an age up to 25. */
    WEEPING_VINES: 32,
    /** Plus an age up to 4. */
    PROPAGULE: 58,
};
/** What only hangs from other blocks or lies on them, and is in nobody's way. @param {number} look */
export const hangs = (look) => look >= LOOK.MOSS && look !== LOOK.ROOT;
/** What one can climb on. @param {number} look */
export const isVine = (look) => look >= LOOK.VINE && look < LOOK.PROPAGULE;
/** What falls apart if what holds it isn't there yet. @param {number} look */
export const needsHolder = (look) => hangs(look) || look === PART.CHORUS || look === PART.FLOWER;
/** Which bit of a vine is which side. */
const VINE_SIDES = [[SOUTH, 1], [-EAST, 2], [-SOUTH, 4], [EAST, 8]];
/** Weeping vines this old grow no longer. */
const OLDEST_VINE = 25;
const OLD_FLOWER = 5;
const OLDEST_PROPAGULE = 4;
/** What the add-on's own logs have instead of an axis: the side that they were put against. @type {Record<string, string>} */
const FACE = { x: "east", y: "up", z: "south" };

/** The place of a cell in the world. @param {Vector3} base @param {number} c */
export const placeOf = (base, c) => ({ x: base.x + xOf(c), y: base.y + yOf(c), z: base.z + zOf(c) });

/** @type {Map<string, BlockPermutation>} */
const permutations = new Map();
/** @param {Kind} kind @param {number} look */
export function blockFor(kind, look) {
    const key = `${kind.id} ${look}`;
    let permutation = permutations.get(key);
    if (!permutation) permutations.set(key, permutation = resolve(kind, look));
    return permutation;
}

/** @param {Kind} kind @param {"x" | "y" | "z"} axis */
const logOf = (kind, axis) => BlockPermutation.resolve(kind.log, isOurs(kind) ? { "minecraft:block_face": FACE[axis] } : { pillar_axis: axis });

/** @param {Kind} kind @param {number} look */
function resolve(kind, look) {
    if (look >= LOOK.PROPAGULE) return BlockPermutation.resolve("minecraft:mangrove_propagule", { hanging: true, propagule_stage: look - LOOK.PROPAGULE });
    if (look >= LOOK.WEEPING_VINES) return BlockPermutation.resolve("minecraft:weeping_vines", { weeping_vines_age: look - LOOK.WEEPING_VINES });
    if (look >= LOOK.VINE) return BlockPermutation.resolve("minecraft:vine", { vine_direction_bits: look - LOOK.VINE });
    switch (look) {
        case PART.LOG_X: return logOf(kind, "x");
        case PART.LOG_Y: return logOf(kind, "y");
        case PART.LOG_Z: return logOf(kind, "z");
        case PART.WOOD: return BlockPermutation.resolve(kind.wood);
        case PART.CHORUS: return BlockPermutation.resolve("minecraft:chorus_plant");
        case PART.FLOWER: return BlockPermutation.resolve("minecraft:chorus_flower", { age: OLD_FLOWER });
        case PART.LIGHT: return BlockPermutation.resolve("minecraft:shroomlight");
        case LOOK.DIRT: return BlockPermutation.resolve("minecraft:dirt");
        case LOOK.MOSS: return BlockPermutation.resolve("minecraft:pale_hanging_moss", { tip: false });
        case LOOK.MOSS_TIP: return BlockPermutation.resolve("minecraft:pale_hanging_moss", { tip: true });
        case LOOK.ROOT: return BlockPermutation.resolve("minecraft:mangrove_roots");
        case LOOK.CARPET: return BlockPermutation.resolve("minecraft:moss_carpet");
        default: return BlockPermutation.resolve(kind.leaves[look - PART.LEAVES] ?? kind.leaves[0], isOurs(kind) ? { "quality_of_life:natural": true } : {});
    }
}

/** The sound of a new block. @param {Kind} kind @param {number} look */
export function soundOf(kind, look) {
    if (look >= LOOK.PROPAGULE) return kind.sounds.leaves;
    if (look >= LOOK.WEEPING_VINES) return "block.weeping_vines.place";
    if (look >= LOOK.VINE) return "place.vines";
    if (look === LOOK.ROOT) return "block.mangrove_roots.place";
    if (look >= LOOK.MOSS) return "place.moss";
    if (look === LOOK.DIRT) return "dig.gravel";
    if (look === PART.LIGHT) return "place.shroomlight";
    return look >= PART.LEAVES ? kind.sounds.leaves : kind.sounds.log;
}

/**
 * Turns the drawing of a plant into the blocks that have to change.
 * @param {Kind} kind @param {Dimension} dimension @param {Vector3} base @param {import("./shape.js").Plant} plant
 * @returns {Generator<void, Map<number, number>, void>} the look of each cell
 */
export function* blocksOf(kind, dimension, base, plant) {
    /** @type {Map<number, number>} */
    const looks = new Map();
    for (const c of plant.cells) {
        const part = plant.get(c);
        if (part === PART.NONE || isHanging(part)) continue;
        looks.set(c, part);
        // As under any tree
        if (isWood(part) && plant.get(c - UP) === PART.NONE && blockAt(dimension, placeOf(base, c - UP))?.typeId === "minecraft:grass_block") looks.set(c - UP, LOOK.DIRT);
    }
    yield;
    yield* hangingParts(kind, dimension, base, plant, looks);
    return looks;
}

/**
 * The vines and moss that have room. They end above water, because it would wash them away, and above the leaves of other trees, because someone may be
 * standing on those.
 * @param {Kind} kind @param {Dimension} dimension @param {Vector3} base @param {import("./shape.js").Plant} plant @param {Map<number, number>} looks
 * @returns {Generator<void, void, void>}
 */
function* hangingParts(kind, dimension, base, plant, looks) {
    /** @type {Set<number>} */
    const fits = new Set();
    const cells = plant.fromTheTop(isHanging);
    for (const [i, c] of cells.entries()) {
        if (i % 100 === 99) yield;
        const block = blockAt(dimension, placeOf(base, c));
        // Moss only hangs from above, while vines may also cling to the side of something. Old vines stay where they are, because someone may be climbing on them.
        const isMoss = plant.get(c) === PART.MOSS;
        const isHeld = !isMoss || plant.get(c + UP) !== PART.MOSS || fits.has(c + UP);
        if (block && isHeld && !(isMoss && block.typeId === "minecraft:vine") && !isWet(block) && !isLeafBlock(block)) fits.add(c);
    }
    // Again from the top down, because they hang from each other.
    for (const c of cells) {
        if (!fits.has(c)) continue;
        const isTip = !fits.has(c - UP);
        const part = plant.get(c);
        if (part === PART.MOSS) looks.set(c, isTip ? LOOK.MOSS_TIP : LOOK.MOSS);
        else if (part === PART.PROPAGULE) {
            // Some of the leaves have become twigs, from which none can hang.
            if (isLeaves(plant.get(c + UP))) looks.set(c, LOOK.PROPAGULE + Math.floor(Math.random() * (OLDEST_PROPAGULE + 1)));
        } else if (part === PART.CARPET) looks.set(c, LOOK.CARPET);
        else if (kind.id === "crimson") {
            if (looks.has(c + UP)) looks.set(c, LOOK.WEEPING_VINES + (isTip ? 17 + Math.floor(Math.random() * (OLDEST_VINE - 16)) : OLDEST_VINE));
        } else {
            const upper = looks.get(c + UP) ?? 0;
            let bits = isVine(upper) ? upper - LOOK.VINE : 0;
            for (const [side, bit] of VINE_SIDES) if (plant.get(c + side) !== PART.NONE && !isHanging(plant.get(c + side))) bits |= bit;
            if (bits > 0) looks.set(c, LOOK.VINE + bits);
        }
    }
}

/** Whether a block that needs something to hold on to would stay. @param {Block} block @param {number} look */
export function isHeld(block, look) {
    /** @param {number} side */
    const near = (side) => blockAt(block.dimension, { x: block.x + SIDE_X[side], y: block.y + SIDE_Y[side], z: block.z + SIDE_Z[side] });
    if (look === PART.CHORUS || look === PART.FLOWER) {
        return near(DOWN)?.typeId === "minecraft:end_stone" || SIDES.some((_, side) => near(side)?.typeId === "minecraft:chorus_plant");
    }
    if (look === LOOK.CARPET) return holds(near(DOWN));
    const above = near(ABOVE);
    if (look >= LOOK.PROPAGULE) return above?.typeId === "minecraft:mangrove_leaves";
    if (look < LOOK.VINE || look >= LOOK.WEEPING_VINES) return above !== undefined && holds(above);
    return above?.typeId === "minecraft:vine" || VINE_SIDES.some(([side, bit]) => ((look - LOOK.VINE) & bit) !== 0 && holds(near(SIDES.indexOf(side))));
}
const ABOVE = SIDES.indexOf(UP);
const DOWN = SIDES.indexOf(-UP);
const SIDE_X = [1, -1, 0, 0, 0, 0];
const SIDE_Y = [0, 0, 1, -1, 0, 0];
const SIDE_Z = [0, 0, 0, 0, 1, -1];
/** Whether something can hang from a block. @param {Block | undefined} block */
const holds = (block) => block !== undefined && /(_leaves|_log|_wood|_roots|_stem|_hyphae|wart_block|:shroomlight|:pale_hanging_moss|:weeping_vines|leaves_flowered)$/.test(block.typeId);
