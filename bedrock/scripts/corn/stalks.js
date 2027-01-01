// Corn stalks: what a maze is made of. They stand on each other, and each piece shows the part of the corn that fits there.
import { changed, stateOf } from "../coffeewood/blocks.js";
import { drop, isCreative } from "../lib/items.js";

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

/** With shears or Silk Touch one also gets the pieces that fall down with a lower one. @param {import("@minecraft/server").PlayerBreakBlockAfterEvent} event */
export function takeAbove({ block, dimension, itemStackBeforeBreak: tool, player }) {
    if (isCreative(player) || tool?.typeId !== "minecraft:shears" && !tool?.getComponent("minecraft:enchantable")?.hasEnchantment("silk_touch")) return;
    const above = [];
    for (let piece = block.above(); isStalks(piece); piece = piece.above()) above.unshift(piece);
    for (const piece of above) piece.setType("minecraft:air");
    drop(dimension, block.center(), STALKS, above.length);
}
