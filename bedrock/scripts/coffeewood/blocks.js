// What all blocks of coffee wood have in common, and what other blocks with the same shapes use as well.
import { Direction, world } from "@minecraft/server";
import { drop } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { isStairs } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */

/** @type {Record<Direction, Vector3>} */
export const STEP = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.West]: { x: -1, y: 0, z: 0 }, [Direction.East]: { x: 1, y: 0, z: 0 },
};
/** @type {Record<Direction, Direction>} */
export const OPPOSITE = {
    [Direction.Up]: Direction.Down, [Direction.Down]: Direction.Up, [Direction.North]: Direction.South,
    [Direction.South]: Direction.North, [Direction.West]: Direction.East, [Direction.East]: Direction.West,
};

/** The block beside another one, or undefined where nothing is loaded. @param {Block} block @param {Direction} side */
export function beside(block, side) {
    try {
        return block.offset(STEP[side]);
    } catch {
        return undefined;
    }
}

/** @param {Block | BlockPermutation} from @param {string} name without the namespace */
export function stateOf(from, name) {
    const permutation = "permutation" in from ? from.permutation : from;
    return permutation.getState(/** @type {any} */ (name.includes(":") ? name : `quality_of_life:${name}`));
}

/** The same permutation with other states. @param {BlockPermutation} permutation @param {Record<string, string | boolean | number>} states without the namespace */
export function changed(permutation, states) {
    for (const [name, value] of Object.entries(states)) permutation = permutation.withState(/** @type {any} */ (name.includes(":") ? name : `quality_of_life:${name}`), /** @type {any} */ (value));
    return permutation;
}

/** @param {Block} block @param {Record<string, string | boolean>} states */
export const change = (block, states) => block.setPermutation(changed(block.permutation, states));

/** @param {Block} block @param {string} sound @param {number} [pitch] */
export const sound = (block, sound, pitch = 0.9 + Math.random() * 0.1) => playSound(block.dimension, sound, block.center(), { pitch });

/** In the order in which somebody turns to the right. */
export const AROUND = [Direction.North, Direction.East, Direction.South, Direction.West];
/** @param {Direction} way */
export const toRight = (way) => /** @type {Direction} */ (AROUND[(AROUND.indexOf(way) + 1) % 4]);
/** @param {Direction} way */
export const toLeft = (way) => /** @type {Direction} */ (AROUND[(AROUND.indexOf(way) + 3) % 4]);
/** The way that a block looks. @param {Block | BlockPermutation} from */
export function facing(from) {
    const name = stateOf(from, "minecraft:cardinal_direction");
    return /** @type {Direction} */ (AROUND.find((way) => way.toLowerCase() === name));
}

/** A ray takes our own stairs for a full block. @param {Block} stairs @param {Direction} side */
export function isWholeStairs(stairs, side) {
    if (!AROUND.includes(side)) return side === (stateOf(stairs, "minecraft:vertical_half") === "top" ? Direction.Up : Direction.Down);
    const corner = stateOf(stairs, "minecraft:corner"), back = facing(stairs);
    return !/^outer/.test(`${corner}`) && (side === back || (corner === "inner_left" && side === toLeft(back)) || (corner === "inner_right" && side === toRight(back)));
}

/** How near to the middle a side is looked at, so that a door or a button on it is not in the way. */
const NEAR_MIDDLE = 0.2;

/** Nothing holds on to these, although they are as high or wide as a full block. */
const HOLDS_NOTHING = /_wall$|_leaves(_flowered)?$/;
/** A little lower than a full block or open on top, but things stand on them all the same. */
const HOLDS_ANYTHING = new Set(["minecraft:soul_sand", "minecraft:mud", "minecraft:scaffolding"]), HOLDS_PLATES = new Set(["minecraft:cauldron", "minecraft:composter"]);

/** Whether a door or a plate can stand on it. @param {Block | undefined} ground */
export const isStable = (ground) => isWhole(ground, Direction.Up) || HOLDS_PLATES.has(ground?.typeId ?? "");

/** Whether a side of a block is whole, so that something can be attached to it. @param {Block | undefined} block @param {Direction} side */
export function isWhole(block, side) {
    if (!block || block.isAir || block.isLiquid) return false;
    if (isStairs(block.typeId)) return isWholeStairs(block, side);
    if (HOLDS_NOTHING.test(block.typeId)) return false;
    if (side === Direction.Up && (HOLDS_ANYTHING.has(block.typeId) || (block.typeId === "minecraft:snow_layer" && block.permutation.getState("height") === 7))) return true;
    const step = STEP[side], middle = block.center(), axis = step.x ? "x" : step.y ? "y" : "z";
    const end = Math.floor(middle[axis]) + (step[axis] > 0 ? 1 : 0);
    const [across, along] = /** @type {("x" | "y" | "z")[]} */ (["x", "y", "z"]).filter((one) => one !== axis);
    for (const a of [-NEAR_MIDDLE, NEAR_MIDDLE]) {
        for (const b of [-NEAR_MIDDLE, NEAR_MIDDLE]) {
            const from = { ...middle, [axis]: end + step[axis] * 0.05, [across]: middle[across] + a, [along]: middle[along] + b };
            const hit = block.dimension.getBlockFromRay(from, { x: -step.x, y: -step.y, z: -step.z }, { maxDistance: 1, includePassableBlocks: false, includeLiquidBlocks: false });
            if (!hit || hit.block[axis] !== block[axis]) return false;
            // The far side of a block is given as 0 or as 1
            const depth = hit.faceLocation[axis];
            if (Math.min(depth, 1 - depth) > 0.01) return false;
        }
    }
    return true;
}

/** Takes a block away, but not the water in it. @param {Block} block */
export const clear = (block) => block.setType(block.isWaterlogged ? "minecraft:water" : "minecraft:air");

/** Takes a block away that has lost what it was attached to, and leaves it there as an item. @param {Block} block */
export function popOff(block) {
    const { dimension, typeId } = block, middle = block.center();
    clear(block);
    if (world.gameRules.doTileDrops) drop(dimension, middle, typeId);
}
