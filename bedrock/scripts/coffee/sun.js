// Whether the sun shines on a pan, and for how long it did.
import { system, world } from "@minecraft/server";
import { TESTING } from "../lib/testing.js";
import { DAY_OF_SUN } from "./roasts.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{clock: number, tick: number, rained: boolean}} Look When a pan looked at the sun: the time of the world, the tick, and whether it rained. */

const DAY = 24000;
/** How often a pan looks at the sun, in ticks. */
export const LOOK_EVERY = 20;
/** How light the sky is as long as the sun dries something, unless it rains. */
const CLEAR = 15;

/** Whether it rains. The weather can't be asked for, only its changes are told, so nobody knows until the first one. @type {boolean | undefined} */
let rains;
world.afterEvents.weatherChange.subscribe(({ dimension, newWeather }) => {
    if (dimension === "overworld" || dimension === "minecraft:overworld") rains = newWeather !== "Clear";
});
if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id }) => { if (id === "quality_of_life:forget_weather") rains = undefined; });

/** Whether there is a sun at all. @param {Block} block */
export const hasSun = (block) => block.dimension.id === "minecraft:overworld";
/** Whether as much light comes from the sky as at the top of the world. At night and in the rain that is less than by day. Glass lets all of it through, leaves don't. @param {Block} block */
export const hasSky = ({ dimension, location }) => dimension.getSkyLightLevel(location) === skyAbove(dimension, location);
/** @param {import("@minecraft/server").Dimension} dimension @param {import("@minecraft/server").Vector3} location */
const skyAbove = (dimension, { x, z }) => dimension.getSkyLightLevel({ x, y: dimension.heightRange.max - 1, z });

/** Whether rain or snow falls on it. In dry land it does not. @param {Block} block */
function isRainedOn(block) {
    // Clouds also make the sky darker. In the evening it gets dark by itself, but then nothing dries any more
    if (!(rains ?? (world.getTimeOfDay() < DAY_OF_SUN && skyAbove(block.dimension, block.location) < CLEAR))) return false;
    const biome = block.dimension.getBiome(block.location);
    const isDry = ["desert", "mesa", "savanna"].some((tag) => biome.hasTags([tag])) && biome.id !== "minecraft:savanna_plateau_mutated";
    return !isDry && (block.dimension.getTopmostBlock(block.location)?.y ?? block.y) <= block.y;
}

/** How long the sun had shone on all days until the clock showed this. @param {number} clock */
const sunUntil = (clock) => Math.floor(clock / DAY) * DAY_OF_SUN + Math.min(clock % DAY, DAY_OF_SUN);

/**
 * For how many ticks the sun shone on a pan since it looked the last time. It goes by the clock, so sleeping or leaving doesn't change anything.
 * @param {Block} block
 * @param {Look} [before]
 * @returns {{sun: number, now: Look}}
 */
export function lookAtSun(block, before) {
    const now = { clock: world.getAbsoluteTime(), tick: system.currentTick, rained: isRainedOn(block) };
    if (!before || !hasSun(block) || !hasSky(block)) return { sun: 0, now };
    const passed = now.tick - before.tick;
    // Nobody knows whether it rained while the pan was not loaded
    const wasHere = passed >= 0 && passed <= 2 * LOOK_EVERY;
    if (wasHere && (now.rained || before.rained)) return { sun: 0, now };
    if (now.clock === before.clock) return { sun: now.clock % DAY < DAY_OF_SUN ? Math.max(passed, 0) : 0, now };
    return { sun: Math.max(sunUntil(now.clock) - sunUntil(before.clock), 0), now };
}
