// Purest iron boots: two jumps on water.
import { ButtonState, InputButton, system, world } from "@minecraft/server";
import { press } from "../boots/jump.js";
import { TESTING } from "../lib/testing.js";

// Only a new press comes here, not that somebody holds the button
world.afterEvents.playerButtonInput.subscribe(({ player }) => press(player), { buttons: [InputButton.Jump], state: ButtonState.Pressed });

if (TESTING) {
    // Simulated players have no buttons
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        const player = id === "quality_of_life:boots_press" ? world.getAllPlayers().find(({ name }) => name === message) : undefined;
        if (player) press(player);
    });
}
