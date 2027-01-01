import { system } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";

/** Says that the game rule tntExplodes is off. @param {import("@minecraft/server").Player} player */
export const sayDisabled = (player) => system.run(() => player.isValid && showMessage(player, { translate: "item.quality_of_life.dynamite.disabled" }));
