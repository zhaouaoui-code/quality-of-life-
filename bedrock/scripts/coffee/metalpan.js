// A pan with metal in it that stands somewhere. Whoever uses it takes everything out, and then it is a normal pan again.
import { BlockPermutation, PlayerPermissionLevel, system, world } from "@minecraft/server";
import { isCreative, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { key } from "../lib/vectors.js";
import { isNewClick, wasPutDown } from "./clicks.js";
import { METAL_PAN, blockWith, isNothing, metalIn, panWith, seenIn, shownOf, stackOf } from "./metal.js";
import { store } from "./pan.js";
import { PAN } from "./roasts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./metal.js").Metal} Metal */

/** The world remembers how much is in a block, because one that breaks can't be asked any more. @param {{dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3}} place */
const memory = ({ dimension, location }) => `quality_of_life:pan ${dimension.id} ${key(location)}`;

/** @param {Block} block @param {BlockPermutation} [permutation] what it was before it broke @returns {Metal} */
export function read(block, permutation = block.permutation) {
    const saved = world.getDynamicProperty(memory(block)), seen = seenIn(permutation);
    const metal = typeof saved === "string" ? JSON.parse(saved) : seen;
    // A command can put down a pan that shows something else
    return shownOf(metal).join() === seen.join() ? metal : seen;
}

/** @param {Block} block @param {Metal} metal */
function write(block, metal) {
    world.setDynamicProperty(memory(block), isNothing(metal) ? undefined : JSON.stringify(metal));
    block.setPermutation(blockWith(metal));
}

/** In creative mode the item stays, but it must not have the same metal once more. @param {Player} player @param {number} slot */
function emptyCarried(player, slot) {
    const inSlot = player.getComponent("minecraft:inventory")?.container?.getSlot(slot), stack = inSlot?.getItem();
    if (isCreative(player) && !isNothing(metalIn(stack))) inSlot?.setItem(panWith(metalIn(undefined), stack?.nameTag));
}

/** Puts a pan down with everything that is in the one in the hand. Whoever calls this takes the item away. @param {Player} player @param {Block} block */
export function putDownFilled(player, block) {
    write(block, metalIn(worn(player)));
    emptyCarried(player, player.selectedSlotIndex);
    wasPutDown(player);
}

/** @param {Player} player @param {Block} block */
export function takeMetal(player, block) {
    if (!block.isValid || block.typeId !== METAL_PAN || player.playerPermissionLevel === PlayerPermissionLevel.Visitor || !isNewClick(player, false)) return;
    const metal = read(block);
    // Empty first: whatever a block of this kind has in it falls out when something else takes its place
    write(block, metalIn(undefined));
    block.setType(PAN);
    metal.forEach((amount, kind) => amount && store(player, stackOf(kind, amount)));
    playSound(block.dimension, "pickup.chiseled_bookshelf", block.center(), { volume: 0.7, pitch: 1.2 + Math.random() * 0.2 });
}

/** The block that an item with metal in it would put down, if it wasn't replaced by the real one. @type {import("@minecraft/server").BlockCustomComponent} */
export const carriedPan = {
    beforeOnPlayerPlace(event) {
        const { block, player } = event, metal = metalIn(player && worn(player));
        if (!player || isNothing(metal)) {
            event.permutationToPlace = BlockPermutation.resolve(PAN);
            return;
        }
        event.permutationToPlace = blockWith(metal);
        const slot = player.selectedSlotIndex;
        system.run(() => {
            if (!block.isValid || block.typeId !== METAL_PAN) return;
            write(block, metal);
            if (!player.isValid) return;
            emptyCarried(player, slot);
            wasPutDown(player);
        });
    },
};

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const metalPan = {
    // Whoever picks one in creative mode gets an item without anything in it
    onPlace({ block }) {
        if (block.typeId === METAL_PAN && isNothing(seenIn(block.permutation))) block.setType(PAN);
    },
    onPlayerInteract({ block, player }) {
        if (player && !worn(player)) takeMetal(player, block);
    },
    // However it goes, its metal stays
    onBreak({ block, brokenBlockPermutation, dimension }) {
        const metal = read(block, brokenBlockPermutation);
        world.setDynamicProperty(memory(block), undefined);
        metal.forEach((amount, kind) => amount && dimension.spawnItem(stackOf(kind, amount), block.center()));
    },
};
