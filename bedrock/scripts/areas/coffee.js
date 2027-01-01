// The pan, and coffee.
import { Direction, EntitySwingSource, ItemStack, system, world } from "@minecraft/server";
import { forgetClicks } from "../coffee/clicks.js";
import { GLINT_EVERY, glint } from "../coffee/glints.js";
import { METAL_PAN, isPan } from "../coffee/metal.js";
import { carriedPan, metalPan, takeMetal } from "../coffee/metalpan.js";
import { pan, takes, use } from "../coffee/pan.js";
import { clickAt, digsAt, forgetPanning, goesOnDigging, isLoose, pan as goOnPanning, putDown, riverBefore, startPanning, stillHolds, stopPanning } from "../coffee/panning.js";
import { isBetweenWaves } from "../coffee/rivers.js";
import { PAN } from "../coffee/roasts.js";
import { countRush, endRush, forgetRush, leave, rush, startRush, welcome } from "../coffee/rush.js";
import { worn } from "../lib/items.js";
import { every, everyPlayer } from "../lib/ticks.js";
import "../coffee/hooks.js";

/** @typedef {import("@minecraft/server").Player} Player */

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:pan", pan);
    blockComponentRegistry.registerCustomComponent("quality_of_life:carried_pan", carriedPan);
    blockComponentRegistry.registerCustomComponent("quality_of_life:pan_with_metal", metalPan);
    itemComponentRegistry.registerCustomComponent("quality_of_life:coffee", {
        onConsume: ({ source }, { params }) => {
            const player = world.getAllPlayers().find((one) => one.id === source?.id);
            if (player) startRush(player, /** @type {{seconds: number}} */ (params).seconds);
        },
    });
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, blockFace, faceLocation, isFirstEvent, itemStack: stack, player } = event;
    if (event.cancel || !stack) return;
    const goesOn = isPan(stack.typeId) && stillHolds(player, isFirstEvent);
    if (!goesOn && (block.typeId === METAL_PAN ? !player.isSneaking : block.typeId === PAN && takes(player, block, stack))) {
        event.cancel = true;
        // comes again and again while the button is held
        system.run(() => player.isValid && block.isValid && (block.typeId === METAL_PAN ? takeMetal(player, block) : use(player, block)));
        return;
    }
    if (!isPan(stack.typeId)) return;
    const river = riverBefore(player, block, blockFace, faceLocation), isPutDown = !goesOn && !river && (player.isSneaking || !isBetweenWaves(player));
    if (river || !(goesOn || isPutDown)) system.run(() => clickAt(player, river));
    // The game leaves these blocks alone, and cancelling could stop the use of the pan that begins with the same click
    if (!isLoose(block)) event.cancel = !isPutDown;
    else if (isPutDown) system.run(() => player.isValid && block.isValid && putDown(player, block, blockFace, isFirstEvent));
});

world.afterEvents.itemStartUse.subscribe(({ itemStack, source }) => {
    if (source.isValid && isPan(itemStack.typeId)) startPanning(source);
});
world.afterEvents.itemStopUse.subscribe(({ source }) => source.isValid && stopPanning(source));
every(1, goOnPanning);
everyPlayer(GLINT_EVERY, glint);
// On a touch screen
world.beforeEvents.playerBreakBlock.subscribe((event) => {
    if (isPan(event.itemStack?.typeId) && digsAt(event.player, event.block, Direction.Up)) event.cancel = true;
});
world.afterEvents.playerSwingStart.subscribe(({ heldItemStack, player, swingSource }) => {
    if (player.isValid && swingSource === EntitySwingSource.Mine && isPan(heldItemStack?.typeId)) goesOnDigging(player);
});
world.afterEvents.entityHitBlock.subscribe(({ blockFace, damagingEntity, hitBlock }) => {
    const player = /** @type {Player} */ (damagingEntity);
    if (isPan(worn(player)?.typeId)) digsAt(player, hitBlock, blockFace);
}, { entityTypes: ["minecraft:player"] });
// The block with metal is no item that anybody should have. Whoever picks it in creative mode gets a normal pan
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    if (!player.isValid) return;
    const inSlot = player.getComponent("minecraft:inventory")?.container?.getSlot(slot), stack = inSlot?.getItem();
    if (stack?.typeId === METAL_PAN) inSlot?.setItem(new ItemStack(PAN, stack.amount));
}, { includeItems: [METAL_PAN] });
// and with Silk Touch the game drops the block itself instead of what its loot table says
world.afterEvents.playerBreakBlock.subscribe(({ block, dimension }) => {
    for (const item of dimension.getEntities({ type: "minecraft:item", location: block.center(), maxDistance: 2 })) {
        const stack = item.getComponent("minecraft:item")?.itemStack;
        if (stack?.typeId !== METAL_PAN) continue;
        item.remove();
        dimension.spawnItem(new ItemStack(PAN, stack.amount), block.center());
    }
}, { blockTypes: [METAL_PAN] });

everyPlayer(1, rush);
everyPlayer(20, countRush);
world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (source.isValid && itemStack.typeId === "minecraft:milk_bucket") endRush(source);
});
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid) forgetRush(/** @type {Player} */ (deadEntity));
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn && player.isValid) welcome(player);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    leave(playerId);
    forgetPanning(playerId);
    forgetClicks(playerId);
});
