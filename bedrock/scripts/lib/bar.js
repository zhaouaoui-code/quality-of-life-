// What is above the hotbar. The game only has room for one message there, so everything that says something goes through here, and what somebody can see all the time stays below it.
import { system, world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {string | import("@minecraft/server").RawMessage} Message */

/** So long the game shows a message, in ticks. */
const SHOWN = 60;
/** What somebody was told last. @type {Map<string, {message: Message, tick: number}>} */
const told = new Map();
/** @type {((player: Player) => string)[]} */
const rows = [];
/** Adds something that somebody can see all the time. It is asked for a row of signs, or nothing. @param {(player: Player) => string} row */
export const addRow = (row) => void rows.push(row);

/** Tells somebody something, unless they have just left. @param {Player} player @param {Message} message */
export function showMessage(player, message) {
    if (!player.isValid) return;
    told.set(player.id, { message, tick: system.currentTick });
    showAgain(player);
}

/** Shows everything once more, because a row has changed or would fade away. @param {Player} player */
export function showAgain(player) {
    const last = told.get(player.id), message = last && system.currentTick - last.tick < SHOWN ? last.message : "";
    const below = rows.map((row) => row(player)).filter((row) => row).join("\n");
    if (!below) player.onScreenDisplay.setActionBar(message);
    else if (!message) player.onScreenDisplay.setActionBar(below);
    // Without the color of the message
    else player.onScreenDisplay.setActionBar({ rawtext: [typeof message === "string" ? { text: message } : message, { text: `§r\n${below}` }] });
}

world.afterEvents.playerLeave.subscribe(({ playerId }) => void told.delete(playerId));
