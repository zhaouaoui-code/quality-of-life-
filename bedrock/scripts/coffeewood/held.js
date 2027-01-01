// Somebody who keeps the button down goes on with the next block, and after a moment with the same one.
import { system, world } from "@minecraft/server";
import { key } from "../lib/vectors.js";

const AGAIN_AFTER = 5;

/** @type {Map<string, {at: string, tick: number}>} what each player has done last */
const last = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => last.delete(playerId));

/** Whether somebody has changed this block just now and still keeps the button down. @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event */
export function isStillHeld({ block, isFirstEvent, player }) {
    if (isFirstEvent) last.delete(player.id);
    return last.get(player.id)?.at === key(block.location);
}

/** Whether this is more than what the game says again and again about the same tap. @param {import("@minecraft/server").PlayerInteractWithBlockBeforeEvent} event @param {import("@minecraft/server").Block} [block] the one that will change */
export function isNextUse({ block: tapped, isFirstEvent, player }, block = tapped) {
    const before = last.get(player.id), at = key(block.location), tick = system.currentTick;
    if (!isFirstEvent && before && before.at === at && tick - before.tick < AGAIN_AFTER) return false;
    last.set(player.id, { at, tick });
    return true;
}
