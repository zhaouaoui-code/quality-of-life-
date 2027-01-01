// Walls. The game has nothing that joins the walls of an add-on, so each one looks for itself at what is beside and above it.
import { Direction } from "@minecraft/server";
import { AROUND, beside, changed, facing, stateOf } from "../coffeewood/blocks.js";
import { isSturdy } from "../lightning/faces.js";
import { AROUND as WAYS, UP } from "../lightning/parts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

const IS_WALL = /_wall$/, IS_OURS = /^quality_of_life:.*_wall$/, IS_GATE = /(^|_|:)fence_gate$/, IS_THIN = /(glass_pane|_bars)$/;
/** Whole blocks that nothing holds on to. */
const HOLDS_NOTHING = /_leaves(_flowered)?$|shulker_box$|pumpkin$|melon_block$|barrier$/;
/** What stands on the post of a wall, so that the wall needs one below it. */
const STANDS_ON_POST = /torch$|lantern$|(_|:)(fence|wall|sign|banner|pressure_plate)$/;

/** @param {Direction} side */
const nameOf = (side) => side.toLowerCase();
/** The way from a block on this side back to the wall. @param {Direction} side */
const wayBack = (side) => /** @type {import("../lightning/parts.js").Way} */ (WAYS.find(({ face }) => face === side)).back;

/** How a wall is connected to one side: "none", "low" or "tall". @param {Block | BlockPermutation} wall @param {Direction} side */
const sideOf = (wall, side) => `${stateOf(wall, nameOf(side)) ?? stateOf(wall, `wall_connection_type_${nameOf(side)}`) ?? "none"}`;
/** @param {Block} wall */
const hasPost = (wall) => !!(IS_OURS.test(wall.typeId) ? stateOf(wall, "post") : stateOf(wall, "wall_post_bit"));

/** Whether a wall holds on to the block on that side of it. @param {Block | undefined} other @param {Direction} side */
function holdsOnTo(other, side) {
    if (!other || other.isAir || other.isLiquid) return false;
    const type = other.typeId;
    if (IS_WALL.test(type) || IS_THIN.test(type)) return true;
    // Its posts are to the left and the right of the way that it looks
    if (IS_GATE.test(type)) return AROUND.indexOf(facing(other)) % 2 !== AROUND.indexOf(side) % 2;
    return !HOLDS_NOTHING.test(type) && isSturdy(other, wayBack(side));
}

/** What a wall looks like at this place. @param {Block} block @param {BlockPermutation} permutation */
function shaped(block, permutation) {
    const above = beside(block, Direction.Up), isBelowWall = !!above && IS_WALL.test(above.typeId);
    const isCovered = !!above && !isBelowWall && isSturdy(above, UP.back);
    /** @type {Record<string, string>} */
    const sides = {};
    for (const side of AROUND) {
        const isHigh = isCovered || (isBelowWall && sideOf(above, side) !== "none");
        sides[nameOf(side)] = !holdsOnTo(beside(block, side), side) ? "none" : isHigh ? "tall" : "low";
    }
    const { north, east, south, west } = sides, isStraight = (north === "none") === (south === "none") && (east === "none") === (west === "none");
    const post = (isBelowWall && hasPost(above)) || !isStraight || (north === "none" && east === "none")
        || (!(north === "tall" && south === "tall") && !(east === "tall" && west === "tall") && !!above && (isCovered || STANDS_ON_POST.test(above.typeId)));
    return changed(permutation, { ...sides, post });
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
