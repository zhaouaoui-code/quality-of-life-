// What one scoop looks and sounds like: the pan dips into the river, comes up full of wet sand, and is swirled until only metal is left in it. gen/coffee_pan.py makes the movement.
import { MolangVariableMap, world } from "@minecraft/server";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { add, distance, times } from "../lib/vectors.js";
import { LEVEL, isSurface } from "./rivers.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./rivers.js").Water} Water */

/** In ticks: how long a scoop takes, and when what was found lies in the pan. */
export const SCOOP = 50, FIND = 45;
/** When the pan is in the water, when it comes up again, when it begins to drip, and until when sand falls out of it. */
const DIPS = 5, COMES_UP = 9, LAST_GRAIN = 43;
/** When rings spread over the water. */
const RINGS = [5, 9, 14];
const DRIPS_EVERY = 3;
/** What is heard at which tick. Three and a half times round in 28 ticks: once in a round the water sloshes, and twice the sand grates. @type {Record<number, [sound: string, pitch: number, volume: number][]>} */
const SOUNDS = {
    4: [["random.splash", 1.3, 0.25]],
    10: [["cauldron.takewater", 1.1, 0.5]],
    17: [["brush.suspicious_gravel", 0.9, 0.5], ["random.swim", 1.2, 0.3]],
    25: [["brush.suspicious_sand", 0.9, 0.6], ["random.swim", 1.35, 0.3]],
    33: [["brush.suspicious_sand", 1.05, 0.6], ["random.swim", 1.5, 0.3]],
    40: [["brush.suspicious_sand", 1.2, 0.5]],
};
/** The attachables of the pan know by this how far a scoop is, and when something shines in it. */
const TURNS = "quality_of_life.scoop", SHINES = "quality_of_life.scoop_find";
const SHINE = 10;
/** Who is so near sees the drops. */
const SEEN = 32;
/** How far in front of somebody the water can begin, in blocks. */
const IN_FRONT = [0.8, 1.2, 1.6, 2, 2.5, 3];

/** How somebody holds the pan depends on how high the water stands around them, in blocks above the feet. high: where the pan is then. */
const WAYS = [{ upTo: 0.35, name: "", high: 0.75 }, { upTo: 1.15, name: "_wading", high: 1.15 }, { upTo: Infinity, name: "_swimming", high: 1.4 }];

/** @param {Player} player @param {Water} water */
const wayOf = (player, { point }) => WAYS.find(({ upTo }) => point.y - player.location.y < upTo) ?? WAYS[0];
/** @param {Player} player @param {string} pose */
const play = (player, pose) => player.playAnimation(`animation.quality_of_life.pan.${pose}`, { controller: "quality_of_life.pan", blendOutTime: 0.15 });

/** One step to the front, as somebody looks. @param {Player} player @returns {Vector3} */
function front(player) {
    const { x, z } = player.getViewDirection(), far = Math.hypot(x, z) || 1;
    return { x: x / far, y: 0, z: z / far };
}
/** Where a pan is that somebody holds over the water, as others see it. @param {Player} player @param {Water} water */
export const panPlace = (player, water) => add(add(player.location, times(front(player), 0.7)), { x: 0, y: wayOf(player, water).high, z: 0 });
/** The same in front of their own eyes. @param {Player} player */
function panInView(player) {
    const view = player.getViewDirection(), ahead = front(player), flat = Math.hypot(view.x, view.z);
    return add(add(player.getHeadLocation(), times(view, 0.76)), times({ x: -ahead.x * view.y, y: flat, z: -ahead.z * view.y }, -0.25));
}
/** Where the pan goes into the water: near somebody, in the direction in which they look. @param {Player} player @param {Water} water */
function dipPlace(player, { point }) {
    const ahead = front(player), feet = player.location;
    for (const far of IN_FRONT) {
        const at = { x: feet.x + ahead.x * far, y: point.y, z: feet.z + ahead.z * far }, block = blockAt(player.dimension, at);
        if (block && isSurface(block) && far < Math.hypot(point.x - feet.x, point.z - feet.z)) return { ...at, y: block.y + LEVEL };
    }
    return point;
}

/** Drops of water, and grains of sand between them. @param {Player} player @param {Water} water @param {number} sand how many of them are sand, from 0 to 1 */
function drip(player, water, sand) {
    const variables = new MolangVariableMap(), at = panPlace(player, water);
    variables.setFloat("variable.sand", sand);
    for (const one of world.getAllPlayers()) {
        if (one.dimension.id !== player.dimension.id || distance(one.location, player.location) > SEEN) continue;
        one.spawnParticle("quality_of_life:pan_drips", one.id === player.id ? panInView(player) : at, variables);
    }
}

/** Starts the movement. @param {Player} player @param {Water} water @param {boolean} isFirst whether the pan comes from where it is held otherwise */
export function startScoop(player, water, isFirst) {
    play(player, (isFirst ? "first_scoop" : "scoop") + wayOf(player, water).name);
    player.startItemCooldown(TURNS, SCOOP);
}
/** Ends it, also in the middle. @param {Player} player */
export function endScoop(player) {
    play(player, "rest");
    player.startItemCooldown(TURNS, 0);
}

/** Everything around the movement. Called in every tick of it. @param {Player} player @param {Water} water @param {number} tick */
export function showScoop(player, water, tick) {
    const { dimension } = player;
    for (const [sound, pitch, volume] of SOUNDS[tick] ?? []) playSound(dimension, sound, panPlace(player, water), { pitch: pitch * (0.95 + Math.random() * 0.1), volume });
    if (tick === DIPS || RINGS.includes(tick)) {
        const at = dipPlace(player, water);
        if (tick === DIPS) showParticle(dimension, "quality_of_life:pan_splash", at);
        showParticle(dimension, "quality_of_life:pan_ring", { ...at, y: at.y + 0.02 });
    }
    if (tick >= COMES_UP && tick <= LAST_GRAIN && (tick - COMES_UP) % DRIPS_EVERY === 0) drip(player, water, tick < 15 ? 0 : 0.45);
}

/** What was found glints. @param {Player} player @param {Water} water */
export function shine(player, water) {
    player.startItemCooldown(SHINES, SHINE);
    const at = add(panPlace(player, water), { x: 0, y: 0.12, z: 0 });
    // They see it in the pan itself
    for (const one of world.getAllPlayers()) if (one.id !== player.id && one.dimension.id === player.dimension.id && distance(one.location, player.location) < SEEN) one.spawnParticle("quality_of_life:pan_shine", at);
}
