// What a barista can't do by itself: knowing where it works, and getting new supplies without a workplace like those of villagers.
import { BlockVolume, system, world } from "@minecraft/server";
import { wake } from "../coffee/pan.js";
import { PAN } from "../coffee/roasts.js";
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
/** Somebody who is this far away from home was brought to another place. At a French press it never goes further than the second number by itself. */
const MOVED = 20, STRAYED = 5;
/** How far the pans of a cafe are away from its barista. */
const PANS = 8;
const DIMENSIONS = ["overworld", "nether", "the_end"];
/** How often it is looked after, in ticks. */
export const LOOK_EVERY = 100;

/** Whether a French press is near its home. Where nothing is loaded, everything stays as it was. @param {Entity} barista @param {Vector3} home */
function hasPress(barista, home) {
    const { dimension } = barista, from = floor(home);
    const around = new BlockVolume(add(from, { x: -NEAR, y: -1, z: -NEAR }), add(from, { x: NEAR, y: 2, z: NEAR }));
    return dimension.containsBlock(around, { includeTypes: [PRESS] }, true);
}

/** A barista that came to a new place: this is its home from now on. @param {Entity} barista */
export function settle(barista) {
    barista.setDynamicProperty(HOME, barista.location);
    barista.setDynamicProperty(AT_WORK, undefined);
    // The game only forgets the old one together with everything that belongs to it
    barista.triggerEvent("quality_of_life:move_out");
    choosePlace(barista);
}

/** The first time that somebody sees the barista of a cafe. @param {Entity} barista */
function open(barista) {
    settle(barista);
    const { dimension, location } = barista, from = floor(location);
    const around = new BlockVolume(add(from, { x: -PANS, y: -2, z: -PANS }), add(from, { x: PANS, y: 4, z: PANS }));
    for (const place of dimension.getBlocks(around, { includeTypes: [PAN] }, true).getBlockLocationIterator()) {
        const block = dimension.getBlock(place);
        if (block) wake(block);
    }
}

/** @param {Entity} barista */
function stayHome(barista) {
    const home = /** @type {Vector3} */ (barista.getDynamicProperty(HOME)), away = distance(barista.location, home);
    if (away > MOVED) settle(barista);
    else if (away > STRAYED && barista.getDynamicProperty(AT_WORK)) barista.tryTeleport(home, { checkForBlocks: true });
}

/** At a French press it stays behind the counter, and anywhere else it strolls around its home. @param {Entity} barista */
function choosePlace(barista) {
    const home = /** @type {Vector3} */ (barista.getDynamicProperty(HOME)), works = hasPress(barista, home);
    if (barista.getDynamicProperty(AT_WORK) === works) return;
    barista.setDynamicProperty(AT_WORK, works);
    barista.triggerEvent(works ? "quality_of_life:work" : "quality_of_life:stroll");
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
            if (barista.getDynamicProperty(HOME) === undefined) open(barista);
            stayHome(barista);
            choosePlace(barista);
            countSupplies(barista);
        }
    }
}
