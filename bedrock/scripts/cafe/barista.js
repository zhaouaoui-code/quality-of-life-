// What a barista can't do by itself: knowing where it works, and getting new supplies without a workplace like those of villagers.
import { BlockVolume, EntityComponentTypes, system, world } from "@minecraft/server";
import { PRESS } from "../coffeepress/press.js";
import { playSound } from "../lib/places.js";
import { hasRoom, landsWell } from "../lib/room.js";
import { SIDES, add, distance, floor, key } from "../lib/vectors.js";
import { isOf } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const BARISTA = "quality_of_life:barista";
/** Where it stood when it came here, and in which dimension. */
const HOME = "quality_of_life:home", HOME_DIMENSION = "quality_of_life:home_dimension";
/** Ticks until the next supplies, and the time of the world when somebody looked at that the last time. */
const SUPPLIES = "quality_of_life:supplies", CLOCK = "quality_of_life:clock";
/** Villagers get new supplies twice a day. */
const HALF_A_DAY = 12000;
/** How far away the French press can be that it works at. */
const NEAR = 3;
/** At a French press it is never this far away from home by itself. And further away than the second number nobody goes without being brought there. */
const STRAYED = 3, MOVED = 20;
/** How far below it there has to be ground where somebody puts it. So far it can fall without getting hurt. */
export const DROP = 3;
const DIMENSIONS = ["overworld", "nether", "the_end"];
/** How often it is looked after, in ticks. Often enough that it doesn't stroll past a new press. */
export const LOOK_EVERY = 20;

/** The French presses near a place, or undefined where not everything is loaded. @param {Entity} barista @param {Vector3} place */
function pressesAt({ dimension }, place) {
    const from = floor(place), around = new BlockVolume(add(from, { x: -NEAR, y: -1, z: -NEAR }), add(from, { x: NEAR, y: 2, z: NEAR }));
    try {
        return [...dimension.getBlocks(around, { includeTypes: [PRESS] }).getBlockLocationIterator()].map(key);
    } catch {
        return undefined;
    }
}

/** A barista that came to a new place: this is its home from now on. @param {Entity} barista */
export function settle(barista) {
    barista.setDynamicProperty(HOME, barista.location);
    barista.setDynamicProperty(HOME_DIMENSION, barista.dimension.id);
    barista.triggerEvent("quality_of_life:settle");
}

/** Whether it can walk to its home, or is on another floor. Also right beside its home it can be on the wrong side of the counter. @param {Entity} barista @param {Vector3} home */
function canWalkHome({ dimension, location }, home) {
    // Half a block higher, for those who stand on slabs and the like
    const [start, end] = [home, location].map((place) => floor(add(place, { x: 0, y: 0.5, z: 0 })));
    if (start.y !== end.y || key(start) === key(end)) return true;
    const open = [start], seen = new Set([key(start)]);
    for (const place of open) {
        for (const side of [SIDES.north, SIDES.south, SIDES.west, SIDES.east]) {
            const next = add(place, side);
            if (key(next) === key(end)) return true;
            if (seen.has(key(next)) || Math.max(Math.abs(next.x - start.x), Math.abs(next.z - start.z)) > STRAYED) continue;
            seen.add(key(next));
            if (hasRoom(dimension, next, 1, 2)) open.push(next);
        }
    }
    return false;
}

/** At a French press it stays behind the counter, and anywhere else it strolls around its home. @param {Entity} barista */
function lookWhereItIs(barista) {
    if (barista.hasComponent(EntityComponentTypes.Riding)) return;
    const home = /** @type {Vector3 | undefined} */ (barista.getDynamicProperty(HOME)), { dimension, location } = barista;
    // The land of its old home is perhaps not loaded any more, so this comes before the look at the presses
    if (!home || barista.getDynamicProperty(HOME_DIMENSION) !== dimension.id || distance(location, home) > MOVED) return settle(barista);
    const atHome = pressesAt(barista, home), here = pressesAt(barista, location);
    if (!atHome || !here) return;
    const works = atHome.length > 0, hasStrayed = works && (distance(location, home) > STRAYED || !canWalkHome(barista, home));
    if ((!works || hasStrayed) && here.some((press) => !atHome.includes(press))) return settle(barista);
    // Only then it counts as a villager
    const isFree = isOf(barista, "villager");
    if (!works) return isFree ? undefined : barista.triggerEvent("quality_of_life:stroll");
    if (isFree) barista.triggerEvent("quality_of_life:work");
    // Something may stand there by now, or the floor is gone
    if ((isFree || hasStrayed) && !(landsWell(dimension, floor(home), DROP) && barista.tryTeleport(home, { checkForBlocks: true }))) settle(barista);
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
