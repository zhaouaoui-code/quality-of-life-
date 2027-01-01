import { system } from "@minecraft/server";

/** Says that the game rule tntExplodes is off. @param {import("@minecraft/server").Player} player */
export const sayDisabled = (player) => system.run(() => player.isValid && player.onScreenDisplay.setActionBar({ translate: "item.quality_of_life.dynamite.disabled" }));
