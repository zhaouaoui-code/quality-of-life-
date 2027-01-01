// Walls. The game has nothing that joins the walls of an add-on, so each one looks for itself at what is beside and above it.
import { Direction } from "@minecraft/server";
import { AROUND, beside, changed, facing, isWholeStairs, stateOf, STEP } from "../coffeewood/blocks.js";
import { isStairs } from "../coffeewood/kinds.js";
import { isSturdy } from "../lightning/faces.js";
import { AROUND as WAYS, UP } from "../lightning/parts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

const IS_WALL = /_wall$/, IS_OURS = /^quality_of_life:.*_wall$/, IS_GATE = /(^|_|:)fence_gate$/, IS_THIN = /(glass_pane|_bars)$/;
/** Whole blocks that no wall of the game holds on to, and the other way around. */
const HOLDS_NOTHING = /_leaves(_flowered)?$|shulker_box$|pumpkin$|melon_block$|barrier$|cauldron$|end_gateway$/, HOLDS = new Set(["minecraft:mud", "minecraft:soul_sand", "minecraft:honey_block"]);

/** @param {Direction} side */
const nameOf = (side) => side.toLowerCase();
/** A state of a block of the game. @param {Block} block @param {string} name */
const theirs = (block, name) => block.permutation.getState(/** @type {any} */ (name));
/** The way from a block on this side back to the wall. @param {Direction} side */
const wayBack = (side) => /** @type {import("../lightning/parts.js").Way} */ (WAYS.find(({ face }) => face === side)).back;

/** Whether a wall holds on to the block on that side of it. @param {Block | undefined} other @param {Direction} side */
function holdsOnTo(other, side) {
    if (!other || other.isAir || other.isLiquid) return false;
    const type = other.typeId;
    if (IS_WALL.test(type) || IS_THIN.test(type) || HOLDS.has(type)) return true;
    // Its posts are to the left and the right of the way that it looks
    if (IS_GATE.test(type)) return AROUND.indexOf(facing(other)) % 2 !== AROUND.indexOf(side) % 2;
    return !HOLDS_NOTHING.test(type) && isSturdy(other, wayBack(side));
}

/** Whether this block is right above that spot of the one below it. @param {Block} above @param {number} x @param {number} z */
function touches(above, x, z) {
    const { dimension, typeId } = above;
    const hit = dimension.getBlockFromRay({ x: above.x + x, y: above.y - 0.5, z: above.z + z }, { x: 0, y: 1, z: 0 }, { maxDistance: 1, includeTypes: [typeId], includePassableBlocks: true });
    return hit !== undefined && hit.block.y === above.y && hit.faceLocation.y < 0.001;
}
/** How far from the edge something above a side still makes it tall. */
const EDGE = 0.22;

/** What a block covers of the wall below it: its sides, and its post. @param {Block | undefined} above @returns {(side: Direction | "post") => boolean} */
function coverOf(above) {
    if (!above || above.isAir || above.isLiquid) return () => false;
    const type = above.typeId;
    if (IS_OURS.test(type)) return (side) => (side === "post" ? stateOf(above, side) === true : stateOf(above, nameOf(side)) !== "none");
    if (IS_WALL.test(type)) return (side) => (side === "post" ? theirs(above, "wall_post_bit") === true : theirs(above, `wall_connection_type_${nameOf(side)}`) !== "none");
    // Fences, panes and bars
    if (theirs(above, "minecraft:connection_north") !== undefined) return (side) => side === "post" || theirs(above, `minecraft:connection_${nameOf(side)}`) === true;
    if (isSturdy(above, UP.back)) return () => true;
    if (isStairs(type)) return (side) => side === "post" || isWholeStairs(above, side);
    return (side) => (side === "post" ? touches(above, 0.5, 0.5) : touches(above, 0.5 + STEP[side].x * (0.5 - EDGE), 0.5 + STEP[side].z * (0.5 - EDGE)));
}

/** What a wall looks like at this place. @param {Block} block @param {BlockPermutation} permutation */
function shaped(block, permutation) {
    const above = beside(block, Direction.Up), covers = coverOf(above);
    const [north, east, south, west] = AROUND.map((side) => (!holdsOnTo(beside(block, side), side) ? "none" : covers(side) ? "tall" : "low"));
    const isStraight = (north === "none") === (south === "none") && (east === "none") === (west === "none") && (north === "none") !== (east === "none");
    // A straight wall only has a post where one stands on it
    const isCovered = (north === "tall" && south === "tall") || (east === "tall" && west === "tall");
    const post = !isStraight || (covers("post") && (!isCovered || IS_WALL.test(above?.typeId ?? "")));
    return changed(permutation, { north, east, south, west, post });
}

/** @param {{block: Block}} event */
function follow({ block }) {
    if (!IS_OURS.test(block.typeId)) return;
    const now = shaped(block, block.permutation);
    if (now !== block.permutation) block.setPermutation(now);
}

/** @type {BlockCustomComponent} */
export const wall = {
    beforeOnPlayerPlace: (event) => {
        event.permutationToPlace = shaped(event.block, event.permutationToPlace);
    },
    onPlace: follow,
    onNeighborChanged: follow,
};
