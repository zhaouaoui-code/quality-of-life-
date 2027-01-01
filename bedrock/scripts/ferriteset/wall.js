// Walls. The game has nothing that joins the walls of an add-on, so each one looks for itself at what is beside and above it.
import { Direction } from "@minecraft/server";
import { AROUND, beside, change, changed, facing, OPPOSITE, stateOf, STEP } from "../coffeewood/blocks.js";
import { isStairs } from "../coffeewood/kinds.js";
import { isSturdy } from "../lightning/faces.js";
import { AROUND as WAYS, UP } from "../lightning/parts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

const IS_WALL = /_wall$/, IS_OURS = /^quality_of_life:.*_wall$/, IS_GATE = /(^|_|:)fence_gate$/, IS_THIN = /(glass_pane|_bars)$/;
/** Whole blocks, or what rays take for one, that no wall of the game holds on to, and the other way around. */
const HOLDS_NOTHING = /_leaves(_flowered)?$|corn_stalks$|shulker_box$|pumpkin$|melon_block$|barrier$|cauldron$|end_gateway$|tesla_coil$/, HOLDS = new Set(["minecraft:mud", "minecraft:soul_sand", "minecraft:honey_block"]);

/** @param {Direction} side */
const nameOf = (side) => side.toLowerCase();
/** A state of a block of the game. @param {Block} block @param {string} name */
const theirs = (block, name) => block.permutation.getState(/** @type {any} */ (name));
/** The way from a block on this side back to the wall. @param {Direction} side */
const wayBack = (side) => /** @type {import("../lightning/parts.js").Way} */ (WAYS.find(({ face }) => face === side)).back;

/** A gate has its posts to the left and the right of the way that it looks. @param {Block} gate @param {Direction} side */
const hasPostAt = (gate, side) => AROUND.indexOf(facing(gate)) % 2 !== AROUND.indexOf(side) % 2;

/** Whether a wall holds on to the block on that side of it. @param {Block} other @param {Direction} side */
function holdsOnTo(other, side) {
    if (other.isAir || other.isLiquid) return false;
    const type = other.typeId;
    if (IS_WALL.test(type) || IS_THIN.test(type) || HOLDS.has(type) || (type === "minecraft:snow_layer" && theirs(other, "height") === 7)) return true;
    if (IS_GATE.test(type)) return hasPostAt(other, side);
    // Nothing of the game holds on to the other side that is whole where stairs go around a corner
    if (isStairs(type)) return facing(other) === OPPOSITE[side];
    return !HOLDS_NOTHING.test(type) && isSturdy(other, wayBack(side));
}

/** Whether this block is right above that spot of the one below it. @param {Block} above @param {number} x @param {number} z */
function touches(above, x, z) {
    const { dimension, typeId } = above;
    const hit = dimension.getBlockFromRay({ x: above.x + x, y: above.y - 0.5, z: above.z + z }, { x: 0, y: 1, z: 0 }, { maxDistance: 1, includeTypes: [typeId], includePassableBlocks: true });
    return hit !== undefined && hit.block.y === above.y && hit.faceLocation.y < 0.001;
}
/** How far from the edge something above a side makes it tall: as thin as an open trapdoor, or nearly as small as the post. */
const EDGES = [0.1, 0.22];
/** The walls of the game take these for whole blocks that lie on them. */
const COVERS = /(stairs|hopper|scaffolding|trip_wire)$/;

/** Whether the block above is a wall with a post. @param {Block | undefined} above */
const hasPost = (above) => !!above && (IS_OURS.test(above.typeId) ? stateOf(above, "post") === true : theirs(above, "wall_post_bit") === true);

/** What a block covers of the wall below it: its sides, and its middle. @param {Block | undefined} above @returns {(side: Direction | "middle") => boolean} */
function coverOf(above) {
    if (!above || above.isAir || above.isLiquid) return () => false;
    const type = above.typeId;
    if (IS_WALL.test(type)) return (side) => side === "middle" || (IS_OURS.test(type) ? stateOf(above, nameOf(side)) : theirs(above, `wall_connection_type_${nameOf(side)}`)) !== "none";
    if (COVERS.test(type)) return () => true;
    // Fences, panes and bars
    if (theirs(above, "minecraft:connection_north") !== undefined) return (side) => side === "middle" || theirs(above, `minecraft:connection_${nameOf(side)}`) === true;
    if (isSturdy(above, UP.back)) return () => true;
    return (side) => (side === "middle" ? touches(above, 0.5, 0.5) : EDGES.some((edge) => touches(above, 0.5 + STEP[side].x * (0.5 - edge), 0.5 + STEP[side].z * (0.5 - edge))));
}

/** What a wall looks like at this place, as states. @param {Block} block @param {BlockPermutation} now */
function shapeAt(block, now) {
    const above = beside(block, Direction.Up), covers = coverOf(above);
    const [north, east, south, west] = AROUND.map((side) => {
        const other = beside(block, side);
        // Nobody can tell what is on land that isn't loaded
        if (!other) return `${stateOf(now, nameOf(side))}`;
        return !holdsOnTo(other, side) ? "none" : covers(side) ? "tall" : "low";
    });
    // Only a straight wall can do without a post, if nothing small stands on it
    const isStraight = north === south && east === west && (north === "none") !== (east === "none");
    const post = !isStraight || (north === "tall" || east === "tall" ? hasPost(above) : covers("middle"));
    return { north, east, south, west, post };
}

/** Gates of the game hang lower beside a wall, but they only know those of the game. @param {Block} block */
function lowerGates(block) {
    for (const side of AROUND) {
        const gate = beside(block, side);
        if (gate && theirs(gate, "in_wall_bit") === false && hasPostAt(gate, side)) gate.setPermutation(gate.permutation.withState("in_wall_bit", true));
    }
}

/** @param {{block: Block}} event */
function follow({ block }) {
    if (!IS_OURS.test(block.typeId)) return;
    lowerGates(block);
    const shape = shapeAt(block, block.permutation);
    if (Object.entries(shape).some(([name, value]) => stateOf(block, name) !== value)) change(block, shape);
}

/** @type {BlockCustomComponent} */
export const wall = {
    beforeOnPlayerPlace: (event) => {
        event.permutationToPlace = changed(event.permutationToPlace, shapeAt(event.block, event.permutationToPlace));
    },
    onPlace: follow,
    onNeighborChanged: follow,
};
