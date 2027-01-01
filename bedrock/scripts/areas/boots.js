// Purest iron boots: two jumps on water.
import { ButtonState, InputButton, system, world } from "@minecraft/server";
import { BOOTS, press } from "../boots/jump.js";
import { TESTING } from "../lib/testing.js";

// Only a new press comes here, not that somebody holds the button
world.afterEvents.playerButtonInput.subscribe(({ player }) => press(player), { buttons: [InputButton.Jump], state: ButtonState.Pressed });

// The line below the name that says what they do
const LORE = "quality_of_life.purest_iron_boots.lore";
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    if (!player.isValid) return;
    const container = player.getComponent("minecraft:inventory")?.container;
    // They may be somewhere else by now
    const boots = container?.getItem(slot), lore = boots?.typeId === BOOTS ? boots.getRawLore() : undefined;
    if (!boots || !lore || lore.some((line) => JSON.stringify(line).includes(LORE))) return;
    boots.setLore([{ translate: LORE }, ...lore]);
    container?.setItem(slot, boots);
}, { includeItems: [BOOTS] });

if (TESTING) {
    // Simulated players have no buttons, and the game doesn't tell where they steer
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== "quality_of_life:boots_press") return;
        const { player: wanted, steer } = JSON.parse(message), player = world.getAllPlayers().find(({ name }) => name === wanted);
        if (player) press(player, steer);
    });
}
