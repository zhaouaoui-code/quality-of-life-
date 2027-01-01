// What everybody sees and hears of a dash with two katanas. gen/katanadash.py makes the movements, and gen/katana_looks.py draws the cuts.
import { MolangVariableMap, system, world } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { add, times } from "../lib/vectors.js";
import { drawLine } from "./slash.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How long the player stands there with the blades torn apart, in ticks, until the hands are back. */
const OPENING = 12;
/** Both cuts through whoever is in the way: to which side they lean, in degrees from straight down, and how high they sound. They cross each other. */
const CROSS = [{ lean: -42, pitch: 1.3 }, { lean: 42, pitch: 1.5 }];
/** How long these are, in blocks, how high above the feet, and how much later the second one sounds, in ticks. */
const SIZE = 1.15, HEIGHT = 1.15, APART = 2;
/** From how far one sees them, in blocks. */
const SEEN = 48;
/** For the player's own eyes they are this far ahead and come along this fast, in blocks per second. Otherwise they would be behind them at once. And they fill no more than this part of the view. */
const AHEAD = 1.5, ALONG = 14, NEAR = 0.3;

/** Who just tore the blades apart, and when. @type {Map<string, number>} */
const opened = new Map();

/** One follows the other without a break, because they fit together. @param {Player} player @param {"dash" | "tear" | "still"} move */
const play = (player, move) => player.playAnimation(`animation.quality_of_life.katanas.${move}`, { controller: "quality_of_life.katanas", blendOutTime: 0 });

/** The blades cross. @param {Player} player */
export function showCross(player) {
    opened.delete(player.id);
    play(player, "dash");
    playSound(player.dimension, "quality_of_life.katanas.cross", player.location);
}

/** The player shoots forward. @param {Player} player */
export const showRush = (player) => playSound(player.dimension, "quality_of_life.katanas.dash", player.location);

/** Called in every tick on the way. @param {Player} player @param {Vector3} way */
export function showWay(player, way) {
    const variables = new MolangVariableMap();
    variables.setVector3("variable.way", way);
    variables.setVector3("variable.side", { x: -way.z, y: 0, z: way.x });
    showParticle(player.dimension, "quality_of_life:katana_streak", player.location, variables);
}

/** The blades are torn apart. @param {Player} player */
export function showOpening(player) {
    opened.set(player.id, system.currentTick);
    play(player, "tear");
}

/** Something ended it on the way. @param {Player} player */
export const showEnd = (player) => play(player, "still");

/** Both blades cut somebody who is in the way. @param {Player} player @param {Entity} target @param {Vector3} way */
export function showHit(player, target, way) {
    const { dimension } = player, { center, extent } = target.getAABB(), side = { x: -way.z, y: 0, z: way.x };
    const at = { ...center, y: center.y - extent.y + Math.min(HEIGHT, extent.y * 1.2) }, own = add(player.getHeadLocation(), { ...times(way, AHEAD), y: HEIGHT - 1.62 });
    for (const viewer of dimension.getPlayers({ location: at, maxDistance: SEEN })) for (const { lean } of CROSS) {
        const angle = lean * Math.PI / 180, line = { ...times(side, Math.sin(angle)), y: -Math.cos(angle) }, isOwn = viewer.id === player.id, variables = new MolangVariableMap();
        variables.setVector3("variable.way", way);
        variables.setFloat("variable.speed", isOwn ? ALONG : 0);
        drawLine(viewer, "katana_dash_cut", isOwn ? own : at, line, isOwn ? { size: AHEAD * NEAR * 2, light: 0.9 } : { size: SIZE, light: 1 }, variables);
    }
    CROSS.forEach(({ pitch }, i) => void system.runTimeout(() => playSound(dimension, "item.spear.attack_miss", at, { pitch }), i * APART));
}

// Whoever clicks again at once moves like with any other click
world.afterEvents.playerSwingStart.subscribe(({ player }) => {
    if (system.currentTick - (opened.get(player.id) ?? -OPENING) < OPENING) showEnd(player);
    opened.delete(player.id);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void opened.delete(playerId));
