// What everybody sees and hears of two katanas that are crossed. gen/katanaguard.py makes the movements.
import { MolangVariableMap } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { add, eyes, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{seen: Set<string>, trembles: number, heard: number}} Look seen: who has been told that the blades are crossed. trembles: when they start to. heard: when it last rang. */

/** When the blades begin to tremble, so that one knows that it ends, and how long a hit pushes them back. */
const TREMBLES = 40, PUSHED = 8;
/** From how far others see players, in blocks, and how often somebody who comes near is told. */
const NEAR = 80, OFTEN = 10;
/** Where the blades meet, in front of the eyes and below them: for the player, and for everybody else. */
const OWN = { ahead: 0.6, up: -0.2 }, OTHERS = { ahead: 0.68, up: -0.33 };

/** @type {Map<string, Look>} */
const looks = new Map();

/** One follows the other without a break, because they fit together. @param {Player} player @param {"cross" | "block" | "tremble" | "uncross" | "sweep"} move @param {Player[]} [players] who sees it, or everybody */
const play = (player, move, players) => player.playAnimation(`animation.quality_of_life.katanas.${move}`, { controller: "quality_of_life.katanas", blendOutTime: 0, players });

/** @param {Player} player */
const others = (player) => player.dimension.getPlayers({ location: player.location, maxDistance: NEAR });

/** @param {Player} player */
export function show(player) {
    play(player, "cross");
    looks.set(player.id, { seen: new Set(others(player).map(({ id }) => id)), trembles: TREMBLES, heard: -1 });
}

/** @param {Player} player @param {boolean} sweeps whether the blades go down with a swing, as they do when the time is over */
export function endShow(player, sweeps) {
    looks.delete(player.id);
    play(player, sweeps ? "sweep" : "uncross");
}

/** Called in every tick meanwhile. @param {Player} player @param {number} age */
export function showToOthers(player, age) {
    const look = looks.get(player.id);
    if (!look) return;
    if (age === look.trembles) play(player, "tremble");
    if (age % OFTEN) return;
    const near = others(player), late = near.filter(({ id }) => !look.seen.has(id));
    look.seen = new Set(near.map(({ id }) => id));
    if (late.length) play(player, "cross", late);
}

/** @param {Player} player @param {number} age how long they have them crossed */
export function showHit(player, age) {
    const look = looks.get(player.id);
    // Several at once are one for the eyes and the ears
    if (!look || look.heard === age) return;
    look.heard = age;
    play(player, "block");
    look.trembles = Math.max(TREMBLES, age + PUSHED);
    playSound(player.dimension, "quality_of_life.katanas.block", eyes(player), { pitch: 0.97 + 0.1 * Math.random() });
    const turn = player.getRotation().y * Math.PI / 180, level = { x: -Math.sin(turn), y: 0, z: Math.cos(turn) };
    for (const other of others(player)) {
        if (other.id === player.id) sparks(other, eyes(player), player.getViewDirection(), OWN, 1);
        else sparks(other, eyes(player), level, OTHERS, 0);
    }
}

/** Where the blades meet. @param {Player} viewer @param {Vector3} head @param {Vector3} ahead @param {{ahead: number, up: number}} place @param {number} near 1 for the player's own eyes */
function sparks(viewer, head, ahead, place, near) {
    const flat = Math.hypot(ahead.x, ahead.z) || 1, side = { x: ahead.z / flat, y: 0, z: -ahead.x / flat };
    const up = { x: -ahead.x * ahead.y / flat, y: flat, z: -ahead.z * ahead.y / flat };
    const variables = new MolangVariableMap();
    variables.setVector3("variable.side", side);
    variables.setVector3("variable.up", up);
    variables.setVector3("variable.ahead", ahead);
    variables.setFloat("variable.near", near);
    viewer.spawnParticle("quality_of_life:katana_sparks", add(head, add(times(ahead, place.ahead), times(up, place.up))), variables);
}

/** The water that bursts out of the blades when they go down. @param {Player} player */
export function showWave(player) {
    const { dimension, location } = player, turn = player.getRotation().y * Math.PI / 180, variables = new MolangVariableMap();
    variables.setVector3("variable.ahead", { x: -Math.sin(turn), y: 0, z: Math.cos(turn) });
    for (const kind of ["front", "spray"]) showParticle(dimension, `quality_of_life:katana_wave_${kind}`, location, variables);
    playSound(dimension, "quality_of_life.katanas.wave", location, { pitch: 0.95 + 0.1 * Math.random() });
    playSound(dimension, "item.trident.throw", location, { pitch: 0.8, volume: 0.6 });
}
