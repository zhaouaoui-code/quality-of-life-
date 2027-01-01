// What lights gunpowder and TNT.
import { system, world } from "@minecraft/server";
import { useUp, wearOut } from "../lib/items.js";
import { blockAt, playSound } from "../lib/places.js";
import { SIDES } from "../lib/vectors.js";
import { mayChange } from "./rules.js";

/** @typedef {import("@minecraft/server").Block} Block */

const FLINT = "minecraft:flint_and_steel";
const CHARGE = "minecraft:fire_charge";

/**
 * Lets players light a block with flint and steel or a fire charge. The game would put fire beside it.
 * @param {(block: Block) => boolean} test @param {(block: Block, player: import("@minecraft/server").Player) => boolean} ignite says whether it could be lit
 */
export function onLighter(test, ignite) {
    world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
        const { block, itemStack, player } = event;
        if ((itemStack?.typeId !== FLINT && itemStack?.typeId !== CHARGE) || !test(block) || !mayChange(player)) return;
        event.cancel = true;
        const charge = itemStack.typeId === CHARGE;
        system.run(() => {
            if (!player.isValid || !block.isValid || !test(block) || !ignite(block, player)) return;
            playSound(player.dimension, charge ? "item.firecharge.use" : "fire.ignite", block.center(), { pitch: Math.random() * 0.4 + 0.8 });
            if (charge) useUp(player);
            else wearOut(player);
        });
    });
}

/** Burning arrows, and what blazes and ghasts throw. @param {import("@minecraft/server").Entity} projectile */
export const burns = (projectile) => projectile.isValid && (projectile.hasComponent("minecraft:onfire") || projectile.typeId === "minecraft:small_fireball" || projectile.typeId === "minecraft:fireball");

/** The ways that a dispenser can point, in the order of its state facing_direction. */
export const FACING = [SIDES.down, SIDES.up, SIDES.north, SIDES.south, SIDES.west, SIDES.east];

/** Whether a dispenser with flint and steel that points at this block was just set off. It wears the flint and steel out. @param {Block} block @param {import("@minecraft/server").NeighborChange[]} changes */
export function isStruck(block, changes) {
    for (const { blockPermutation, previousPermutation } of changes) {
        if (blockPermutation.type.id !== "minecraft:dispenser" || previousPermutation.type.id !== "minecraft:dispenser") continue;
        if (!blockPermutation.getState("triggered_bit") || previousPermutation.getState("triggered_bit")) continue;
        const way = FACING[Number(blockPermutation.getState("facing_direction"))];
        const container = way && blockAt(block.dimension, { x: block.x - way.x, y: block.y - way.y, z: block.z - way.z })?.getComponent("minecraft:inventory")?.container;
        if (container && wearOutIn(container)) {
            playSound(block.dimension, "fire.ignite", block.center());
            return true;
        }
    }
    return false;
}

/** @param {import("@minecraft/server").Container} container @returns {boolean} whether there was any */
function wearOutIn(container) {
    for (let slot = 0; slot < container.size; slot++) {
        const stack = container.getItem(slot);
        const durability = stack?.typeId === FLINT ? stack.getComponent("minecraft:durability") : undefined;
        if (!stack || !durability) continue;
        if (durability.damage + 1 >= durability.maxDurability) container.setItem(slot, undefined);
        else {
            durability.damage++;
            container.setItem(slot, stack);
        }
        return true;
    }
    return false;
}
