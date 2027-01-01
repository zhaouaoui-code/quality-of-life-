// The wood of coffee trees, and the mini trees themselves.
import { system, world } from "@minecraft/server";
import { stripLog } from "../coffeewood/bark.js";
import { isNextUse } from "../coffeewood/held.js";
import { LEAVES, SAPLING, SLAB, STRIPPED } from "../coffeewood/kinds.js";
import { addFortune, leaves, looseLeaves, loosen } from "../coffeewood/leaves.js";
import { door, gate, trapdoor } from "../coffeewood/opening.js";
import { giveBoneMeal, sapling } from "../coffeewood/sapling.js";
import { button, plate, pressByArrow } from "../coffeewood/signals.js";
import { addSlab, dropSecond, slab } from "../coffeewood/slab.js";
import { holdsNot } from "../coffeewood/support.js";
import { mayBuild } from "../lib/items.js";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    const components = {
        coffee_log: { onBreak: loosen }, coffee_leaves: leaves, loose_coffee_leaves: looseLeaves, coffee_sapling: sapling, coffee_slab: slab, coffee_door: door, coffee_trapdoor: trapdoor,
        coffee_fence_gate: gate, coffee_button: button, coffee_pressure_plate: plate,
    };
    for (const [name, component] of Object.entries(components)) blockComponentRegistry.registerCustomComponent(`quality_of_life:${name}`, component);
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, itemStack: stack, player } = event;
    if (player.name.startsWith("hold")) { const { x, y, z } = block.location, h = event.faceLocation; const c = player.location; console.warn(`[TEST] note HOLD ${system.currentTick} ${player.name} ${stack?.typeId}x${stack?.amount} ${x},${y},${z} ${block.typeId} ${event.blockFace} first ${event.isFirstEvent} at ${h.x.toFixed(2)},${h.y.toFixed(2)},${h.z.toFixed(2)} player ${c.x.toFixed(1)},${c.z.toFixed(1)} cancel ${event.cancel}`); }
    if (event.cancel || !stack) return;
    if (stack.typeId === SLAB) addSlab(event);
    else if (STRIPPED[block.typeId] && stack.hasTag("minecraft:is_axe") && mayBuild(player)) {
        event.cancel = true;
        if (isNextUse(event)) system.run(() => player.isValid && stripLog(player, block));
    } else if (block.typeId === SAPLING && stack.typeId === "minecraft:bone_meal" && mayBuild(player)) {
        event.cancel = true;
        if (isNextUse(event)) system.run(() => player.isValid && giveBoneMeal(player, block));
    } else if (holdsNot(event)) event.cancel = true;
});
world.afterEvents.playerBreakBlock.subscribe(addFortune, { blockTypes: [LEAVES] });
world.afterEvents.playerBreakBlock.subscribe(dropSecond, { blockTypes: [SLAB] });
world.afterEvents.projectileHitBlock.subscribe(pressByArrow);
