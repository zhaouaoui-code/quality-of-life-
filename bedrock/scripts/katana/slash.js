// What everybody sees and hears of the katanas: a wide level crescent for a swing, and a bright steep line for each cut, right in front of the one that it hits. Pictures, places and lengths are those of Java (Slashes.java), and gen/katana_looks.py makes the particles.
import { MolangVariableMap, system } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { add, dot, length, minus, normalize, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far below the eyes the crescent has its middle, in blocks, and how much it goes up to where the player looks, in degrees. So it is level if that player looks at somebody beside them, and they also see it when they look up or down. */
const BELOW = 0.6, RISE = 4;
/** The picture knows where ahead is from where it goes up, so it is never quite level. */
const LEAST = 1;
/** The cuts of a click: which way they go, in degrees from straight down, how high they sound, and what one sees of them. The first one comes from the right, the next one from the left, and the last one goes through the middle of both. */
const CUTS = [{ lean: -35, pitch: 1.15, trace: "katana_cut" }, { lean: 35, pitch: 1.3, trace: "katana_cut" }, { lean: -6, pitch: 1.5, trace: "katana_last_cut" }];
/** From the middle of a cut to its end it is this part of the distance, and at least and at most so many blocks. */
const LONG = 0.5, SHORTEST = 0.6, LONGEST = 1.2;
/** The pictures have a line for every 7 degrees, up to 63 to each side. */
const EACH = 7, MOST = 9;
/** From how far one sees a cut, in blocks. */
const SEEN = 48;
/** It is this far in front of somebody, because zombies hold out their arms. In Java it is nearer to them by so much, and that is the distance that counts for how long it is. */
const IN_FRONT = 0.65, NEARER = 0.4;
/** How near to the eyes it is at most, and how far away if it hits nobody. */
const NEAREST = 0.9, IN_THE_AIR = 1.8;
/** It is this far below the eyes, but on the upper half of whoever it hits, and not higher than this part of that. */
const CHEST = 0.3, HIGHEST = 0.6;
/** From here on somebody is straight above or below the player, who has no right and left there. */
const STEEP = 0.95;
const AXES = /** @type {const} */ (["x", "y", "z"]);

/** What stands upright on both. @param {Vector3} a @param {Vector3} b @returns {Vector3} */
const cross = (a, b) => ({ x: a.y * b.z - a.z * b.y, y: a.z * b.x - a.x * b.z, z: a.x * b.y - a.y * b.x });

/** What the eyes of somebody call ahead, right and up. @param {Player} player */
function viewOf(player) {
    const { x, y } = player.getRotation(), pitch = x * Math.PI / 180, yaw = y * Math.PI / 180;
    return {
        ahead: { x: -Math.sin(yaw) * Math.cos(pitch), y: -Math.sin(pitch), z: Math.cos(yaw) * Math.cos(pitch) },
        right: { x: -Math.cos(yaw), y: 0, z: -Math.sin(yaw) },
        up: { x: -Math.sin(yaw) * Math.sin(pitch), y: Math.cos(pitch), z: Math.cos(yaw) * Math.sin(pitch) },
    };
}

/** @param {Player} player */
export function showSwing(player) {
    const { x, y } = player.getRotation(), angle = RISE - x, yaw = y * Math.PI / 180, slope = (Math.abs(angle) < LEAST ? LEAST : angle) * Math.PI / 180, variables = new MolangVariableMap();
    variables.setFloat("variable.downwards", slope < 0 ? 1 : 0);
    variables.setVector3("variable.face", { x: Math.sin(yaw) * Math.sin(slope), y: Math.cos(slope), z: -Math.cos(yaw) * Math.sin(slope) });
    showParticle(player.dimension, "quality_of_life:katana_swing", minus(player.getHeadLocation(), times(viewOf(player).up, BELOW)), variables);
    playSound(player.dimension, "item.trident.throw", player.location, { pitch: 0.85 });
    playSound(player.dimension, "game.player.attack.strong", player.location, { pitch: 0.9 });
}

/** Which way from the eyes of a player the chest of somebody is, and how far the cut is away on that way. @param {Vector3} eyes @param {Entity} target */
function wayTo(eyes, target) {
    const { center, extent } = target.getAABB(), chest = { ...center, y: Math.min(Math.max(eyes.y - CHEST, center.y), center.y + extent.y * HIGHEST) }, way = minus(chest, eyes), far = length(way);
    // Where their body begins. Somebody big can be all around the eyes
    const body = Math.max(...AXES.map((axis) => way[axis] ? (center[axis] - Math.sign(way[axis]) * extent[axis] - eyes[axis]) / way[axis] : 0), 0) * far;
    return { way: normalize(way), away: body ? Math.max(body - IN_FRONT, Math.min(body, NEAREST)) : NEAREST };
}

/** @param {Player} player @param {number} number which cut of the click it is, from 0 @param {Entity} [target] whom it hits */
export function showCut(player, number, target) {
    const { lean, pitch, trace } = CUTS[number], eyes = player.getHeadLocation(), view = viewOf(player), angle = lean * Math.PI / 180;
    const { way, away } = target?.isValid ? wayTo(eyes, target) : { way: view.ahead, away: IN_THE_AIR };
    const right = Math.abs(way.y) < STEEP ? normalize({ x: -way.z, y: 0, z: way.x }) : view.right, down = cross(way, right);
    const at = add(eyes, times(way, away)), line = add(times(right, Math.sin(angle)), times(down, Math.cos(angle))), size = Math.min(Math.max((away + NEARER) * LONG, SHORTEST), LONGEST);
    for (const viewer of player.dimension.getPlayers({ location: at, maxDistance: SEEN })) {
        // The picture always turns to whoever looks at it, so it has to show the line as it looks from there
        const { ahead, right, up } = viewOf(viewer), from = minus(at, viewer.getHeadLocation()), near = dot(line, ahead) / Math.max(dot(from, ahead), 0.1);
        const x = dot(line, right) - dot(from, right) * near, y = dot(line, up) - dot(from, up) * near, variables = new MolangVariableMap();
        variables.setFloat("variable.lean", Math.min(Math.max(Math.round(Math.atan2(x, -y) * 180 / Math.PI / EACH), -MOST), MOST) + MOST);
        // By the own eyes it is as long as in Java, although it is nearer
        variables.setFloat("variable.size", size * Math.min(Math.hypot(x, y), 1) * (viewer.id === player.id ? away / (away + NEARER) : 1));
        viewer.spawnParticle(`quality_of_life:${trace}`, at, variables);
    }
    if (TESTING) system.sendScriptEvent("quality_of_life_test:katana_cut", JSON.stringify({ player: player.name, trace, size, at }));
    playSound(player.dimension, target ? "item.spear.attack_miss" : "game.player.attack.nodamage", player.location, { pitch });
}
