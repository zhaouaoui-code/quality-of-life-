// What everybody sees and hears of a dash with two katanas. gen/katanadash.py makes the movements, and gen/katana_looks.py draws the cuts.
import { MolangVariableMap, system, world } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { add, minus, normalize, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How long the player stands there with the blades torn apart, in ticks, until the hands are back. */
const OPENING = 12;
/** Both cuts through whoever is in the way: which line of the picture it is, 42 degrees to one side and to the other one, and how high they sound. So they cross each other, from wherever somebody looks at them. */
const CROSS = [{ lean: 3, pitch: 1.3 }, { lean: 15, pitch: 1.5 }];
/** How long these are, in blocks, how high above the feet, how far in front of somebody, and how much later the second one sounds, in ticks. */
const SIZE = 1.15, HEIGHT = 1.15, IN_FRONT = 0.65, APART = 2;
/** From how far one sees them, in blocks. */
const SEEN = 48;
/** For how many ticks one sees them. */
const SHOWN = 4;
/** For the player's own eyes they are this far ahead and this much higher: in front of whoever is cut, and above the blades. So near they are only this long, or they would fill the view. */
const AHEAD = 0.6, ABOVE = 0.08, NEAR = 0.34;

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

/** Both blades cut somebody who is in the way. @param {Player} player @param {Entity} target @param {Vector3} way @param {number[]} steps how far the player gets in this tick and in those after it */
export function showHit(player, target, way, steps) {
    const { dimension } = player, { center, extent } = target.getAABB();
    const at = { ...center, y: center.y - extent.y + Math.min(HEIGHT, extent.y * 1.2) }, own = add(player.getHeadLocation(), { ...times(way, AHEAD), y: ABOVE });
    for (const viewer of dimension.getPlayers({ location: at, maxDistance: SEEN })) for (const { lean } of CROSS) {
        const isOwn = viewer.id === player.id, place = isOwn ? own : add(at, times(normalize(minus(viewer.getHeadLocation(), at)), IN_FRONT)), variables = new MolangVariableMap();
        variables.setVector3("variable.way", way);
        for (let i = 0; i < SHOWN; i++) variables.setFloat(`variable.step_${i}`, isOwn && steps[i] || 0);
        variables.setFloat("variable.lean", lean);
        variables.setFloat("variable.size", isOwn ? NEAR : SIZE);
        viewer.spawnParticle("quality_of_life:katana_dash_cut", place, variables);
    }
    CROSS.forEach(({ pitch }, i) => void system.runTimeout(() => playSound(dimension, "item.spear.attack_miss", at, { pitch }), i * APART));
    // A test can't see or hear it
    if (TESTING) system.sendScriptEvent("quality_of_life_test:dash_cut", JSON.stringify({ player: player.id, target: target.id }));
}

// Whoever clicks again at once moves like with any other click
world.afterEvents.playerSwingStart.subscribe(({ player }) => {
    if (system.currentTick - (opened.get(player.id) ?? -OPENING) < OPENING) showEnd(player);
    opened.delete(player.id);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void opened.delete(playerId));
