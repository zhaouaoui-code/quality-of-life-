// Corn, butter and popcorn, and the corn mazes beside villages.
import { system, world } from "@minecraft/server";
import { isNextUse } from "../coffeewood/held.js";
import { comeToCrafter, leaveCrafter, takeBundle, warn } from "../corn/bags.js";
import { begin } from "../corn/growing.js";
import { CROP, LOOK_AT_BEES, canUseBoneMeal, crop, giveBoneMeal, harvest, pollinate, swapPicked, trample } from "../corn/plant.js";
import { STALKS, stalks, takeAbove } from "../corn/stalks.js";
import { mayBuild } from "../lib/items.js";
import { every } from "../lib/ticks.js";
import "../corn/hooks.js";
import "../corn/way.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:corn_crop", crop);
    blockComponentRegistry.registerCustomComponent("quality_of_life:corn_stalks", stalks);
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, itemStack: stack, player } = event;
    if (event.cancel || block.typeId !== CROP || stack?.typeId !== "minecraft:bone_meal" || !mayBuild(player)) return;
    event.cancel = true;
    if (canUseBoneMeal(block) && isNextUse(event)) system.run(() => player.isValid && block.isValid && giveBoneMeal(player, block));
});
world.afterEvents.playerBreakBlock.subscribe(harvest, { blockTypes: [CROP] });
world.afterEvents.playerInventoryItemChange.subscribe(swapPicked, { includeItems: [CROP] });
world.afterEvents.playerBreakBlock.subscribe(takeAbove, { blockTypes: [STALKS] });
world.afterEvents.itemCompleteUse.subscribe(takeBundle);
world.beforeEvents.playerInteractWithBlock.subscribe(comeToCrafter);
world.afterEvents.playerInventoryItemChange.subscribe(({ player }) => warn(player));
world.afterEvents.playerCursorItemRelease.subscribe(({ player }) => warn(player));
world.afterEvents.playerLeave.subscribe(({ playerId }) => leaveCrafter(playerId));
every(10, trample);
every(LOOK_AT_BEES, pollinate);
begin();
