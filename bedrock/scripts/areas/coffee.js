// Coffee bushes, the pan, and coffee.
import { system, world } from "@minecraft/server";
import { canSift, isGround, putDown, sift, startSifting, stopSifting } from "../coffee/panning.js";
import { forgetClicks, pan, takes, use } from "../coffee/pan.js";
import { PAN } from "../coffee/roasts.js";
import { countRush, endRush, forgetRush, leave, rush, startRush, welcome } from "../coffee/rush.js";
import { drop, isCreative } from "../lib/items.js";
import { every, everyPlayer } from "../lib/ticks.js";
import "../coffee/hooks.js";

/** @typedef {import("@minecraft/server").Player} Player */

const BUSH = "quality_of_life:coffee_bush", BERRIES = "quality_of_life:coffee_berries";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:pan", pan);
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
    if (block.typeId === PAN && takes(player, block, stack)) {
        event.cancel = true;
        // comes again and again while the button is held
        system.run(() => player.isValid && use(player, block));
    } else if (stack.typeId === PAN && isGround(block) && (player.isSneaking || !canSift(player, block))) {
        event.cancel = true;
        if (isFirstEvent) system.run(() => player.isValid && block.isValid && putDown(player, block, blockFace));
    }
});

// Fortune is no part of what a loot table can count
world.afterEvents.playerBreakBlock.subscribe(({ block, dimension, itemStackBeforeBreak, player }) => {
    const enchantments = itemStackBeforeBreak?.getComponent("minecraft:enchantable"), level = enchantments?.getEnchantment("fortune")?.level ?? 0;
    if (!isCreative(player) && world.gameRules.doTileDrops) drop(dimension, block.center(), BERRIES, Math.floor(Math.random() * (level + 1)));
}, { blockTypes: [BUSH] });

world.afterEvents.itemStartUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === PAN) startSifting(source);
});
world.afterEvents.itemStopUse.subscribe(({ source }) => stopSifting(source.id));
every(1, sift);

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
    stopSifting(playerId);
    forgetClicks(playerId);
});
