// The game takes blocks that are not its own for full blocks, and would hang torches on half a slab or on a gate.
import { Direction } from "@minecraft/server";
import { isWhole } from "./blocks.js";
import { FENCE, GATE, LEAVES, SLAB, STAIRS, TRAPDOOR } from "./kinds.js";

const NEEDS_SUPPORT = /(torch|rail|_button|lever|ladder|_pressure_plate|_door|lantern|:redstone|repeater|comparator|flower_pot|hanging_sign|snow_layer)$/;
const IN_PARTS = new Set([SLAB, STAIRS, GATE, TRAPDOOR, LEAVES]);
const OPENS = new Set([GATE, TRAPDOOR]);

/** Whether this side of a block doesn't hold what somebody wants to put there. @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function holdsNot({ block, blockFace, itemStack, player }) {
    const thing = itemStack?.typeId ?? "", { typeId } = block;
    if (!NEEDS_SUPPORT.test(thing)) return false;
    if (thing === "minecraft:ladder" && typeId === STAIRS) return true;
    if (typeId === FENCE) return thing === "minecraft:ladder";
    if (!IN_PARTS.has(typeId) || (OPENS.has(typeId) && !player.isSneaking)) return false;
    // Snow lies on leaves
    return !isWhole(block, blockFace) && !(typeId === LEAVES && blockFace === Direction.Up && thing === "minecraft:snow_layer");
}
