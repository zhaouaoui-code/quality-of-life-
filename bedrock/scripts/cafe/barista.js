// What a barista can't do by itself: knowing where it works, and getting new supplies without a workplace like those of villagers.
import { BlockVolume, EntityComponentTypes, system, world } from "@minecraft/server";
import { PRESS } from "../coffeepress/press.js";
import { playSound } from "../lib/places.js";
import { add, distance, floor } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const BARISTA = "quality_of_life:barista";
/** Where it stood when it came here. */
const HOME = "quality_of_life:home";
const AT_WORK = "quality_of_life:at_work";
/** Ticks until the next supplies, and the time of the world when somebody looked at that the last time. */
const SUPPLIES = "quality_of_life:supplies", CLOCK = "quality_of_life:clock";
/** Villagers get new supplies twice a day. */
const HALF_A_DAY = 12000;
/** How far away the French press can be that it works at. */
const NEAR = 3;
/** At a French press it is never this far away from home by itself. And further away than the second number nobody goes without being brought there. */
const STRAYED = 5, MOVED = 20;
const DIMENSIONS = ["overworld", "nether", "the_end"];
/** How often it is looked after, in ticks. */
export const LOOK_EVERY = 100;

/** Whether a French press is near a place, or undefined where not everything is loaded. @param {Entity} barista @param {Vector3} place */
function hasPress({ dimension }, place) {
    const from = floor(place);
    try {
        return dimension.containsBlock(new BlockVolume(add(from, { x: -NEAR, y: -1, z: -NEAR }), add(from, { x: NEAR, y: 2, z: NEAR })), { includeTypes: [PRESS] });
    } catch {
        return undefined;
    }
}

/** A barista that came to a new place: this is its home from now on. @param {Entity} barista */
export function settle(barista) {
    barista.setDynamicProperty(HOME, barista.location);
    barista.triggerEvent("quality_of_life:settle");
    work(barista, hasPress(barista, barista.location) ?? false);
}

/** At a French press it stays behind the counter, and anywhere else it strolls around its home. @param {Entity} barista @param {boolean} works */
function work(barista, works) {
    if (barista.getDynamicProperty(AT_WORK) === works) return;
    barista.setDynamicProperty(AT_WORK, works);
    barista.triggerEvent(works ? "quality_of_life:work" : "quality_of_life:stroll");
}

/** @param {Entity} barista */
function lookWhereItIs(barista) {
    const home = /** @type {Vector3 | undefined} */ (barista.getDynamicProperty(HOME));
    if (!home) return settle(barista);
    if (barista.hasComponent(EntityComponentTypes.Riding)) return;
    const works = hasPress(barista, home), isHere = hasPress(barista, barista.location), away = distance(barista.location, home);
    if (works === undefined || isHere === undefined) return;
    if (away > MOVED || isHere && (!works || away > STRAYED)) settle(barista);
    else if (works && away > STRAYED) barista.tryTeleport(home, { checkForBlocks: true });
    else work(barista, works);
}

/** @param {Entity} barista */
function countSupplies(barista) {
    const now = world.getAbsoluteTime(), before = Number(barista.getDynamicProperty(CLOCK) ?? now);
    // Counts also while nobody is here or while everybody sleeps, and where the sun stands still
    const left = Number(barista.getDynamicProperty(SUPPLIES) ?? HALF_A_DAY) - Math.max(now - before, LOOK_EVERY);
    barista.setDynamicProperty(CLOCK, now);
    barista.setDynamicProperty(SUPPLIES, left > 0 ? left : HALF_A_DAY);
    if (left <= 0) getSupplies(barista);
}

/** @param {Entity} barista */
function getSupplies(barista) {
    barista.triggerEvent("quality_of_life:get_supplies");
    playSound(barista.dimension, "random.potion.brewed", barista.location, { volume: 0.5, pitch: 1.2 });
    system.runTimeout(() => barista.isValid && barista.triggerEvent("quality_of_life:got_supplies"), 20);
}

export function lookAfterAll() {
    for (const dimension of DIMENSIONS) {
        for (const barista of world.getDimension(dimension).getEntities({ type: BARISTA })) {
            lookWhereItIs(barista);
            countSupplies(barista);
        }
    }
}
