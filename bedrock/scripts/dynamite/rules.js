// Who may use explosives.
import { PlayerPermissionLevel, system } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";

/** Whether somebody may change blocks: nobody in adventure mode, and no visitors of a world. @param {import("@minecraft/server").Player} player */
export const mayChange = (player) => mayBuild(player) && player.playerPermissionLevel !== PlayerPermissionLevel.Visitor;
/** Says that the game rule tntExplodes is off. @param {import("@minecraft/server").Player} player */
export const sayDisabled = (player) => system.run(() => player.isValid && player.onScreenDisplay.setActionBar({ translate: "item.quality_of_life.dynamite.disabled" }));
