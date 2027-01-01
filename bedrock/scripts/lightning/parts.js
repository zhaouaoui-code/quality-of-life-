import { receiverOf } from "../lib/charge.js";
import { blockAt } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{name: "down" | "up" | "north" | "south" | "west" | "east", face: string, axis: "x" | "y" | "z", x: number, y: number, z: number, back: Way}} Way One of the six ways from a block to the next one. */

export const WIRE = "quality_of_life:copper_wire";
export const COIL = "quality_of_life:tesla_coil";
export const BATTERY = "quality_of_life:battery";
export const RESISTOR = "quality_of_life:resistor";
export const HAMMER = "quality_of_life:thors_hammer";
export const LEVER = "minecraft:lever";

/** @param {Way["name"]} name @param {Way["axis"]} axis @param {number} x @param {number} y @param {number} z */
const makeWay = (name, axis, x, y, z) => /** @type {Way} */ ({ name, axis, x, y, z, face: name[0].toUpperCase() + name.slice(1) });
export const DOWN = makeWay("down", "y", 0, -1, 0);
export const UP = makeWay("up", "y", 0, 1, 0);
const NORTH = makeWay("north", "z", 0, 0, -1);
const SOUTH = makeWay("south", "z", 0, 0, 1);
const WEST = makeWay("west", "x", -1, 0, 0);
const EAST = makeWay("east", "x", 1, 0, 0);
for (const [one, other] of [[DOWN, UP], [NORTH, SOUTH], [WEST, EAST]]) {
    one.back = other;
    other.back = one;
}
/** The ways along the ground. */
export const AROUND = [NORTH, SOUTH, WEST, EAST];
export const ALL_WAYS = [DOWN, UP, ...AROUND];
/** What the numbers of `facing_direction` mean. */
const FACINGS = [DOWN, UP, NORTH, SOUTH, WEST, EAST];

/** Blocks that make a floor lightning can run through: metal that does not rust away, so copper has to be new or waxed. */
export const METALS = [
    "iron_block", "gold_block", "netherite_block", "raw_iron_block", "raw_gold_block", "raw_copper_block", "copper_block", "cut_copper", "chiseled_copper", "copper_grate", "copper_bulb",
    "waxed_copper", "waxed_cut_copper", "waxed_chiseled_copper", "waxed_copper_grate", "waxed_copper_bulb",
].map((name) => `minecraft:${name}`);
const METAL = new Set(METALS);

/** @param {string} type */
export const isMetal = (type) => METAL.has(type);
/** Also old and waxed ones. @param {string} type */
export const isRod = (type) => type.endsWith("lightning_rod");

/** Whether this is something like Thor's Hammer, which takes the charge of a strike. @param {Block} block */
export const isReceiver = (block) => receiverOf(block) !== undefined;

/** The block next to another one, or undefined where nothing is loaded. @param {Block} block @param {Way} way @param {number} [higher] */
export function beside(block, way, higher = 0) {
    const { x, y, z } = block.location;
    return blockAt(block.dimension, { x: x + way.x, y: y + way.y + higher, z: z + way.z });
}

/** @param {Block} block @param {string} name */
export const stateOf = (block, name) => block.permutation.getState(/** @type {any} */ (name));
/** Changes a state of a block, if it isn't like that already. @param {Block} block @param {string} name @param {string | number | boolean} value */
export function setState(block, name, value) {
    if (stateOf(block, name) !== value) block.setPermutation(block.permutation.withState(/** @type {any} */ (name), /** @type {any} */ (value)));
}

/** The side that a lightning rod points to, away from what it is mounted on. @param {Block} rod */
export const facingOf = (rod) => FACINGS[Number(stateOf(rod, "facing_direction"))] ?? UP;
/** @param {Block} lever */
const isOnWall = (lever) => !/^(up|down)/.test(String(stateOf(lever, "lever_direction")));

/** Whether this is something that lightning can go through or go to on that way, or on the opposite one. @param {Block} block @param {Way} way */
export function isPart(block, way) {
    const type = block.typeId;
    if (type === RESISTOR) return stateOf(block, "quality_of_life:axis") === way.axis;
    return type === WIRE || type === LEVER || type === COIL || type === BATTERY || isMetal(type) || isRod(type) || isReceiver(block);
}

/**
 * Whether a wire is connected to this block, which is next to it on that way. A wire that lies on a battery or on a metal floor touches it.
 * Levers are only reached from the side, and resistors only at their two ends.
 * @param {Block} other @param {Way} way
 */
export const connects = (other, way) => isPart(other, way) && !(other.typeId === LEVER && way.axis === "y");

/** Whether lightning goes on from here. Everywhere else it ends. @param {Block} block */
export function letsThrough(block) {
    const type = block.typeId;
    return type === WIRE || (type === LEVER && stateOf(block, "open_bit") === true) || (type === RESISTOR && stateOf(block, "quality_of_life:open") === true);
}

/** Whether there is only something in the middle of the block, away from its edges. @param {Block} block */
export function isThin(block) {
    const type = block.typeId;
    return isReceiver(block) || (type === LEVER && !isOnWall(block)) || (isRod(type) && facingOf(block).axis === "y");
}

/** A name for a place, different in every dimension. @param {Dimension} dimension @param {Vector3} at */
export const placeKey = (dimension, at) => `${dimension.id}|${at.x},${at.y},${at.z}`;
