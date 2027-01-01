import { system, world } from "@minecraft/server";
import { describeBroken, isBroken, isHammer, read } from "../hammer/stack.js";
import { showMessage } from "../lib/bar.js";
import { battery, toggle } from "../lightning/battery.js";
import { coil } from "../lightning/coil.js";
import { BATTERY, COIL } from "../lightning/parts.js";
import { resistor } from "../lightning/resistor.js";
import { chargeAt, isWeapon } from "../lightning/weapons.js";
import { glow, wire } from "../lightning/wire.js";
import "../lightning/ball.js";
import "../lightning/network.js";
import "../lightning/hooks.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    for (const [name, component] of Object.entries({ wire, glow, coil, battery, resistor })) blockComponentRegistry.registerCustomComponent(`quality_of_life:${name}`, component);
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, isFirstEvent, itemStack: stack, player } = event;
    // Whoever sneaks wants to place something, like with every block that can be used
    if (event.cancel || (block.typeId !== COIL && block.typeId !== BATTERY) || (player.isSneaking && stack)) return;
    /** @type {() => void} */
    let action;
    if (block.typeId === COIL) {
        // With everything else in hand it is a block like any other
        if (!stack || !isWeapon(stack)) return;
        action = () => chargeAt(player, block);
    } else if (isHammer(stack)) {
        // It would fly off, and whoever holds it here wants to charge it
        action = () => showMessage(player, isBroken(read(stack)) ? describeBroken() : { translate: "block.quality_of_life.battery.hammer" });
    } else {
        action = () => toggle(block, player);
    }
    event.cancel = true;
    // It comes again and again as long as somebody holds the button
    if (isFirstEvent) system.run(() => player.isValid && block.isValid && action());
});
