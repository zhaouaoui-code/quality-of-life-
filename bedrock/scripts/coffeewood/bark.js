// An axe takes the bark off a log.
import { BlockPermutation } from "@minecraft/server";
import { wearOut } from "../lib/items.js";
import { sound } from "./blocks.js";
import { STRIPPED } from "./kinds.js";

/** @param {import("@minecraft/server").Player} player @param {import("@minecraft/server").Block} block */
export function stripLog(player, block) {
    const into = STRIPPED[block.typeId];
    if (!into) return;
    block.setPermutation(BlockPermutation.resolve(into, block.permutation.getAllStates()));
    sound(block, "use.wood", 0.8);
    wearOut(player);
}
