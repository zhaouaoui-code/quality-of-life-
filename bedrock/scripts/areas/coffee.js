// The pan, and coffee.
import { ItemStack, system, world } from "@minecraft/server";
import { forgetClicks } from "../coffee/clicks.js";
import { METAL_PAN, isPan } from "../coffee/metal.js";
import { carriedPan, metalPan, takeMetal } from "../coffee/metalpan.js";
import { pan, takes, use } from "../coffee/pan.js";
import { canSift, forgetSifting, isLoose, putDown, sift, startSifting, stillHolds, stopSifting } from "../coffee/panning.js";
import { PAN } from "../coffee/roasts.js";
import { countRush, endRush, forgetRush, leave, rush, startRush, welcome } from "../coffee/rush.js";
import { every, everyPlayer } from "../lib/ticks.js";
import "../coffee/hooks.js";

/** @typedef {import("@minecraft/server").Player} Player */

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:pan", pan);
    blockComponentRegistry.registerCustomComponent("quality_of_life:carried_pan", carriedPan);
    blockComponentRegistry.registerCustomComponent("quality_of_life:pan_with_metal", metalPan);
    itemComponentRegistry.registerCustomComponent("quality_of_life:coffee", {
        onConsume: ({ source }, { params }) => {
            const player = world.getAllPlayers().find((one) => one.id === source.id);
            if (player) startRush(player, /** @type {{seconds: number}} */ (params).seconds);
        },
    });
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, blockFace, isFirstEvent, itemStack: stack, player } = event;
    if (event.cancel || !stack) return;
    if (isPan(stack.typeId) && stillHolds(player)) {
        if (!canSift(player, block) || player.isSneaking) event.cancel = true;
    } else if (block.typeId === METAL_PAN ? !player.isSneaking : block.typeId === PAN && takes(player, block, stack)) {
        event.cancel = true;
        // comes again and again while the button is held
        system.run(() => player.isValid && block.isValid && (block.typeId === METAL_PAN ? takeMetal(player, block) : use(player, block)));
    } else if (isPan(stack.typeId) && isLoose(block) && (player.isSneaking || !canSift(player, block))) {
        event.cancel = true;
        if (isFirstEvent) system.run(() => player.isValid && block.isValid && putDown(player, block, blockFace));
    }
});

world.afterEvents.itemStartUse.subscribe(({ itemStack, source }) => {
    if (isPan(itemStack.typeId)) startSifting(source);
});
world.afterEvents.itemStopUse.subscribe(({ source }) => stopSifting(source.id));
every(1, sift);
// Whoever picks the block with metal in creative mode gets a normal pan
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    const inSlot = player.getComponent("minecraft:inventory")?.container?.getSlot(slot);
    if (inSlot?.getItem()?.typeId === METAL_PAN) inSlot.setItem(new ItemStack(PAN));
}, { includeItems: [METAL_PAN] });

everyPlayer(1, rush);
everyPlayer(20, countRush);
world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === "minecraft:milk_bucket") endRush(source);
});
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid) forgetRush(/** @type {Player} */ (deadEntity));
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn) welcome(player);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    leave(playerId);
    forgetSifting(playerId);
    forgetClicks(playerId);
});
