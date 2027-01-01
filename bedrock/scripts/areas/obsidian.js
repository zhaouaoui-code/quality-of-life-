// The Obsidian Chipper, the block that it makes smaller, shuriken and their pouch.
import { ItemStack, system, world } from "@minecraft/server";
import { useUp, worn } from "../lib/items.js";
import { everyPlayer } from "../lib/ticks.js";
import { isStunned } from "../lightning/stun.js";
import { remember, settle } from "../obsidian/bundles.js";
import { CHIP, CHIPPED, CHIPPER, MIN_CHIPS, chip, chipsTaken, forgetChips } from "../obsidian/chipping.js";
import { isPouch, throwFromPouch, tidy } from "../obsidian/pouch.js";
import { PLAIN, throwOne } from "../obsidian/shuriken.js";

/** @typedef {import("@minecraft/server").Player} Player */

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:chipper", {
        // the button on a touch screen doesn't say which block it means
        onUse: ({ source }) => {
            // If they have just left, there is nobody
            const hit = source?.isValid && source.getBlockFromViewDirection({ maxDistance: 5.5 });
            if (hit) chip(source, hit.block, hit.face, hit.faceLocation);
        },
    });
    itemComponentRegistry.registerCustomComponent("quality_of_life:shuriken", {
        onUse: ({ source }) => {
            if (!source?.isValid) return;
            throwOne(source, PLAIN);
            useUp(source);
        },
    });
});

// Every bundle empties itself when it is used. This one throws instead.
world.beforeEvents.itemUse.subscribe((event) => {
    if (!isPouch(event.itemStack.typeId)) return;
    event.cancel = true;
    const { source } = event;
    system.run(() => {
        if (source.isValid && !isStunned(source)) throwFromPouch(source);
    });
});

// comes again and again while the button is held
world.beforeEvents.playerInteractWithBlock.subscribe(({ block, blockFace, faceLocation, itemStack, player }) => {
    if (itemStack?.typeId !== CHIPPER || chipsTaken(block.permutation) < 0) return;
    system.run(() => chip(player, block, blockFace, faceLocation));
});

// Silk Touch would leave a whole block, and not the chips that are still in it.
world.afterEvents.playerBreakBlock.subscribe(({ block, brokenBlockPermutation, dimension, itemStackBeforeBreak }) => {
    if (!itemStackBeforeBreak?.getComponent("minecraft:enchantable")?.getEnchantment("silk_touch")) return;
    const chips = MIN_CHIPS - chipsTaken(brokenBlockPermutation);
    const middle = block.center();
    for (const entity of dimension.getEntities({ type: "minecraft:item", location: middle, maxDistance: 2 })) {
        if (entity.getComponent("minecraft:item")?.itemStack.typeId !== CHIPPED) continue;
        entity.remove();
        if (chips > 0) dimension.spawnItem(new ItemStack(CHIP, chips), middle);
    }
}, { blockTypes: [CHIPPED] });

// A pouch that changes somewhere in the inventory, and the one in the hand, because what goes into a pouch does not count as a change of the pouch everywhere.
/** @param {Player} player @param {number} slot */
function tidyPouch(player, slot) {
    if (!player.isValid) return;
    // a pouch is only new until it is tidy
    settle(player);
    tidy(player, slot);
    remember(player);
}
world.afterEvents.playerInventoryItemChange.subscribe(({ itemStack, player, slot }) => {
    if (isPouch(itemStack?.typeId)) tidyPouch(player, slot);
    else settle(player);
});
everyPlayer(10, (player) => {
    if (isPouch(worn(player)?.typeId)) tidyPouch(player, player.selectedSlotIndex);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => forgetChips(playerId));
