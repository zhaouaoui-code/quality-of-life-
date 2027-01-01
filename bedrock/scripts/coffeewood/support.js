// The game takes blocks that are not its own for full blocks, and would hang torches on half a slab or on a gate.
import { Direction } from "@minecraft/server";
import { beside, isWhole } from "./blocks.js";
import { BUTTON, DOOR, FENCE, GATE, LEAVES, PLATE, SAPLING, SLAB, STAIRS, TRAPDOOR } from "./kinds.js";

const NEEDS_SUPPORT = /(torch|rail|_button|lever|ladder|_pressure_plate|_door|lantern|:redstone|repeater|comparator|flower_pot|hanging_sign|snow_layer|candle|:bell|tripwire_hook|amethyst_(cluster|bud)|pointed_dripstone|leaf_litter|turtle_egg|sea_pickle|spore_blossom|hanging_roots|:vine|glow_lichen|sculk_vein|resin_clump)$/;
const IN_PARTS = new Set([SLAB, STAIRS, GATE, TRAPDOOR, LEAVES, PLATE, BUTTON, DOOR, SAPLING]);
const IS_USED = new Set([GATE, TRAPDOOR, BUTTON, DOOR]);
/** They hold on to leaves as well. */
const CREEPS = /(:vine|glow_lichen|sculk_vein|resin_clump)$/;
/** They don't hold on to stairs and fences. */
const CLIMBED = /(ladder|:vine)$/;
/** If they don't hang on anything, the ground doesn't help them either. */
const ONLY_HANGS = /(_button|lever|ladder|:bell|hanging_sign|amethyst_(cluster|bud)|spore_blossom|hanging_roots)$/;

/** Whether this side of a block doesn't hold what somebody wants to put there. @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function holdsNot({ block, blockFace, itemStack, player }) {
    const thing = itemStack?.typeId ?? "", { typeId } = block;
    if (typeId === SAPLING && /(sign|frame|cake)$/.test(thing)) return true;
    if (!NEEDS_SUPPORT.test(thing)) return false;
    if (typeId === STAIRS && CLIMBED.test(thing)) return true;
    if (typeId === FENCE) return CLIMBED.test(thing) || thing === "minecraft:turtle_egg";
    if (!IN_PARTS.has(typeId) || (IS_USED.has(typeId) && !player.isSneaking)) return false;
    if (typeId === LEAVES && (CREEPS.test(thing) || (blockFace === Direction.Up && thing === "minecraft:snow_layer"))) return false;
    if (blockFace === Direction.Down && !ONLY_HANGS.test(thing) && isWhole(beside(block, blockFace)?.below(), Direction.Up)) return false;
    return typeId === DOOR || !isWhole(block, blockFace);
}
