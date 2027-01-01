// Corn stalks: what a maze is made of. They stand on each other, and each piece shows the part of the corn that fits there.
import { changed, stateOf } from "../coffeewood/blocks.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */

export const STALKS = "quality_of_life:corn_stalks";
const HIGHEST = 3;

/** @param {Block | undefined} block @returns {block is Block} */
const isStalks = (block) => block?.typeId === STALKS;

/** How high a piece would stand here, counted from the ground. @param {Block | undefined} below */
const heightOn = (below) => (isStalks(below) ? Number(stateOf(below, "height")) + 1 : 1);

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const stalks = {
    beforeOnPlayerPlace: (event) => {
        const height = heightOn(event.block.below());
        if (height > HIGHEST) event.cancel = true;
        else event.permutationToPlace = changed(event.permutationToPlace, { height, covered: isStalks(event.block.above()) });
    },
    onNeighborChanged: ({ block }) => {
        if (!isStalks(block)) return;
        const covered = isStalks(block.above()), height = Math.min(heightOn(block.below()), HIGHEST);
        if (stateOf(block, "covered") !== covered || stateOf(block, "height") !== height) block.setPermutation(changed(block.permutation, { covered, height }));
    },
};
