// Corn, butter and popcorn, and the corn mazes beside villages.
import { system, world } from "@minecraft/server";
import { isNextUse } from "../coffeewood/held.js";
import { CROP, canUseBoneMeal, crop, giveBoneMeal, harvest, swapPicked, trample } from "../corn/plant.js";
import { stalks } from "../corn/stalks.js";
import { mayBuild } from "../lib/items.js";
import { every } from "../lib/ticks.js";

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
every(10, trample);
