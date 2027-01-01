// The French press, which brews coffee.
import { system, world } from "@minecraft/server";
import { PRESS, isCoffee, press, use } from "../coffeepress/press.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => blockComponentRegistry.registerCustomComponent("quality_of_life:french_press", press));

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, itemStack: stack, player } = event;
    // Whoever sneaks wants to place something, like with every block that can be used
    if (event.cancel || !stack || block.typeId !== PRESS || player.isSneaking || isCoffee(stack)) return;
    event.cancel = true;
    // comes again and again while the button is held
    system.run(() => player.isValid && use(player, block));
});
