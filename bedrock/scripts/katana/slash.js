// What everybody sees and hears of the katanas: a wide level crescent for a swing, and a thin steep line for each cut, right in front of the one that it hits. gen/katana_looks.py draws them.
import { MolangVariableMap } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { add, dot, minus, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How far below the eyes the crescent has its middle, in blocks, and how much it goes up to where the player looks, in degrees. So that player sees all of it and not just its edge. */
const BELOW = 0.5, RISE = 12;
/** How far it is from that middle to the middle of the picture, in blocks. */
const AHEAD = 1;
/** The picture knows where ahead is from where it goes up, so it is never quite level. */
const LEAST = 1;
/** The cuts of a click: which way they go, in degrees from straight down, how long they are, how bright they are, and how high they sound. The first one comes from the right, the next one from the left, and the last one goes through the middle of both. */
const CUTS = [{ lean: -35, size: 0.85, light: 0.85, pitch: 1.15 }, { lean: 35, size: 0.85, light: 0.85, pitch: 1.3 }, { lean: -7, size: 1.1, light: 1, pitch: 1.5 }];
/** A line that is so near looks no longer than this part of its distance. */
const NEAR = 0.42;
/** The pictures have a line for every 7 degrees, up to 63 to each side. */
const EACH = 7, MOST = 9;
/** From how far one sees a cut, in blocks. */
const SEEN = 48;
/** How far in front of somebody it is, because zombies hold out their arms, how near to the eyes at most, and how far in front of the player if it hits nobody. */
const IN_FRONT = 0.65, NEAREST = 0.9, IN_THE_AIR = 1.7;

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
    const { x, y, z } = player.getHeadLocation(), look = player.getRotation(), angle = RISE - look.x;
    const pitch = look.x * Math.PI / 180, yaw = look.y * Math.PI / 180, slope = (Math.abs(angle) < LEAST ? LEAST : angle) * Math.PI / 180;
    const ahead = AHEAD * Math.cos(slope) - BELOW * Math.sin(pitch), up = AHEAD * Math.sin(slope) - BELOW * Math.cos(pitch), variables = new MolangVariableMap();
    variables.setFloat("variable.downwards", slope < 0 ? 1 : 0);
    variables.setVector3("variable.face", { x: Math.sin(yaw) * Math.sin(slope), y: Math.cos(slope), z: -Math.cos(yaw) * Math.sin(slope) });
    showParticle(player.dimension, "quality_of_life:katana_swing", { x: x - Math.sin(yaw) * ahead, y: y + up, z: z + Math.cos(yaw) * ahead }, variables);
    playSound(player.dimension, "item.trident.throw", player.location, { pitch: 0.85 });
    playSound(player.dimension, "game.player.attack.strong", player.location, { pitch: 0.9 });
}

/** Where a line of sight from the eyes of a player to the middle of somebody meets their body. @param {Vector3} eyes @param {Entity} target */
function inFrontOf(eyes, target) {
    const { center, extent } = target.getAABB(), way = minus(center, eyes), far = Math.hypot(way.x, way.y, way.z) || 1;
    const part = Math.max(...[[way.x, extent.x], [way.y, extent.y], [way.z, extent.z]].map(([a, b]) => a ? 1 - b / Math.abs(a) : 0), 0);
    return add(eyes, times(way, Math.max(part - IN_FRONT / far, Math.min(part, NEAREST / far))));
}

/**
 * Shows a cut to somebody. The picture always turns to whoever looks at it, so it has to show the line as it looks from there.
 * @param {Player} viewer @param {"katana_cut" | "katana_dash_cut"} particle @param {Vector3} at @param {Vector3} line which way the cut goes @param {{size: number, light: number}} look @param {MolangVariableMap} [variables]
 */
export function drawLine(viewer, particle, at, line, { size, light }, variables = new MolangVariableMap()) {
    const view = viewOf(viewer), way = minus(at, viewer.getHeadLocation()), near = dot(line, view.ahead) / Math.max(dot(way, view.ahead), 0.1);
    const x = dot(line, view.right) - dot(way, view.right) * near, y = dot(line, view.up) - dot(way, view.up) * near;
    variables.setFloat("variable.lean", Math.min(Math.max(Math.round(Math.atan2(x, -y) * 180 / Math.PI / EACH), -MOST), MOST) + MOST);
    variables.setFloat("variable.size", size);
    variables.setFloat("variable.light", light);
    viewer.spawnParticle(`quality_of_life:${particle}`, at, variables);
}

/** @param {Player} player @param {number} number which cut of the click it is, from 0 @param {Entity} [target] whom it hits */
export function showCut(player, number, target) {
    const { lean, size, light, pitch } = CUTS[number], eyes = player.getHeadLocation(), { ahead, right, up } = viewOf(player), angle = lean * Math.PI / 180;
    const at = target?.isValid ? inFrontOf(eyes, target) : add(eyes, times(ahead, IN_THE_AIR)), line = minus(times(right, Math.sin(angle)), times(up, Math.cos(angle)));
    for (const viewer of player.dimension.getPlayers({ location: at, maxDistance: SEEN })) {
        const far = Math.max(dot(minus(at, eyes), ahead), 0.1);
        drawLine(viewer, "katana_cut", at, line, { size: viewer.id === player.id ? Math.min(size, far * NEAR * size / CUTS[0].size) : size, light });
    }
    playSound(player.dimension, target ? "item.spear.attack_miss" : "game.player.attack.nodamage", player.location, { pitch });
}
