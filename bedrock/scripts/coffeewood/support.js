// The game takes blocks that are not its own for full blocks, and would hang torches on half a slab or on a gate.
import { Direction } from "@minecraft/server";
import { METAL_PAN } from "../coffee/metal.js";
import { PAN } from "../coffee/roasts.js";
import { PRESS } from "../coffeepress/press.js";
import { blockAt } from "../lib/places.js";
import { beside, isWhole } from "./blocks.js";
import { BUTTON, DOOR, FENCE, GATE, isSlab, isStairs, LEAVES, PLATE, SAPLING, TRAPDOOR } from "./kinds.js";

const NEEDS_SUPPORT = /(torch|rail|_button|lever|ladder|_pressure_plate|_door|lantern|:redstone|repeater|comparator|flower_pot|hanging_sign|snow_layer|candle|:bell|tripwire_hook|amethyst_(cluster|bud)|pointed_dripstone|leaf_litter|turtle_egg|sea_pickle|coral_fan|spore_blossom|hanging_roots|glow_berries|:vine|weeping_vines|twisting_vines|glow_lichen|sculk_vein|resin_clump)$/;
const IN_PARTS = new Set([FENCE, GATE, TRAPDOOR, LEAVES, PLATE, BUTTON, DOOR, SAPLING, PRESS, PAN, METAL_PAN]), OF_FERRITE = /^quality_of_life:.*ferrite.*_(wall|button|pressure_plate)$/;
const IS_USED = new Set([GATE, TRAPDOOR, BUTTON, DOOR, "quality_of_life:polished_ferrite_button"]);
/** These hold on to leaves as well. */
const CREEPS = /(:vine|glow_lichen|sculk_vein|resin_clump)$/, GROWS_ON_LEAVES = /(snow_layer|twisting_vines)$/;
/** These don't hold on to any stairs and fences. */
const CLIMBS = /(ladder|:vine|twisting_vines)$/;
/** Put against a block from below, these stand on the ground. */
const STANDS = /(torch|rail|_pressure_plate|:redstone|repeater|comparator|flower_pot|snow_layer|candle|leaf_litter|turtle_egg|sea_pickle|coral_fan|twisting_vines)$/;

/** Whether this side of a block doesn't hold what somebody wants to put there. @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function holdsNot({ block, blockFace, itemStack, player }) {
    const thing = itemStack?.typeId ?? "", { typeId } = block, isOnTop = blockFace === Direction.Up;
    if (!IN_PARTS.has(typeId) && !isSlab(typeId) && !isStairs(typeId) && !OF_FERRITE.test(typeId)) return false;
    if (typeId === SAPLING && /(sign|frame|cake|banner)$/.test(thing)) return true;
    if (!NEEDS_SUPPORT.test(thing)) return false;
    if (blockFace === Direction.Down && STANDS.test(thing) && isWhole(blockAt(block.dimension, { ...block.location, y: block.location.y - 2 }), Direction.Up)) return false;
    if (isStairs(typeId) && CLIMBS.test(thing)) return true;
    if (typeId === FENCE || typeId.endsWith("_wall")) return CLIMBS.test(thing) || (typeId === FENCE && thing === "minecraft:turtle_egg");
    if (IS_USED.has(typeId) && !player.isSneaking) return false;
    if (typeId === LEAVES && (CREEPS.test(thing) || (isOnTop && GROWS_ON_LEAVES.test(thing)))) return false;
    return typeId === DOOR || !isWhole(block, blockFace);
}
