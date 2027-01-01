import { BlockTypes, system, world } from "@minecraft/server";
import { battery, toggle } from "../lightning/battery.js";
import { coil } from "../lightning/coil.js";
import { BATTERY, COIL, HAMMER } from "../lightning/parts.js";
import { resistor } from "../lightning/resistor.js";
import { chargeAt, isWeapon } from "../lightning/weapons.js";
import { glow, wire } from "../lightning/wire.js";
import "../lightning/ball.js";
import "../lightning/network.js";
import "../lightning/hooks.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    for (const [name, component] of Object.entries({ wire, glow, coil, battery, resistor })) blockComponentRegistry.registerCustomComponent(`quality_of_life:${name}`, component);
});

/** Items that place a block with another name. */
const PLACES = /redstone$|string$|_seeds$|_berries$|_sign$|_door$|skull$|head$|sugar_cane$|kelp$|nether_wart$|carrot$|potato$|cocoa_beans$/;
/** @param {import("@minecraft/server").ItemStack} stack */
const isBlock = (stack) => BlockTypes.get(stack.typeId) !== undefined || PLACES.test(stack.typeId);

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, isFirstEvent, itemStack: stack, player } = event;
    if (event.cancel || (block.typeId !== COIL && block.typeId !== BATTERY) || (player.isSneaking && stack)) return;
    /** @type {() => void} */
    let action;
    if (block.typeId === COIL) {
        // With everything else in hand it is a block like any other
        if (!stack || !isWeapon(stack)) return;
        action = () => chargeAt(player, block);
    } else if (stack?.typeId === HAMMER) {
        // It would fly off, and whoever holds it here wants to charge it
        action = () => player.onScreenDisplay.setActionBar({ translate: "block.quality_of_life.battery.hammer" });
    } else {
        if (stack && isBlock(stack)) return;
        action = () => toggle(block, player);
    }
    event.cancel = true;
    // It comes again and again as long as somebody holds the button
    if (isFirstEvent) system.run(() => player.isValid && block.isValid && action());
});
