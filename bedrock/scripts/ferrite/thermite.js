// Thermite: burning gunpowder, lava and burning thermite light it, and nothing else does. It burns for two seconds, lights all thermite that it touches, and then it is lava.
import { BlockPermutation, EntityDamageCause, system, world } from "@minecraft/server";
import { isLava, isMassive } from "../dynamite/matter.js";
import { showMessage } from "../lib/bar.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { shuffled } from "../lib/room.js";
import { add, SIDES, times } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */

export const THERMITE = "quality_of_life:thermite", BURNING_THERMITE = "quality_of_life:burning_thermite";
const AGE = /** @type {any} */ ("quality_of_life:age"), LAST = 3;
/** In ticks. After the first of them the fire goes on to whatever is beside it. */
const STEP = 10;
const DAMAGE = 2, BURNING_SECONDS = 3;
/** How far somebody can be from it and still touch it, and how far away the feet of something big can be then. */
const TOUCH = 0.1, FEET = 5;
const LIGHTERS = new Set(["minecraft:flint_and_steel", "minecraft:fire_charge"]);
const ROUND = Object.values(SIDES);

// A whole wall can burn at the same moment. So many of them show sparks in one tick, and so many hiss.
const SHOWN = 12, HEARD = 2;
let tick = -1, shown = 0, heard = 0;

/** @param {Block} block */
const ageOf = (block) => Number(block.permutation.getState(AGE) ?? 0);

/** Lights the thermite here, if there is some. @param {Block | undefined} block */
export function light(block) {
    if (block?.typeId !== THERMITE) return;
    block.setPermutation(BlockPermutation.resolve(BURNING_THERMITE));
    goOnLater(block);
    glow(block, true);
}

/** What burns right now, and when it should go on. @type {Map<string, {block: Block, tick: number}>} */
const burning = new Map();
/** @param {Block} block */
const nameOf = ({ dimension, location: { x, y, z } }) => `${dimension.id} ${x} ${y} ${z}`;

/** @param {Block} block */
function goOnLater(block) {
    block.removeScheduledNamedTicks("burn");
    block.scheduleNamedTick("burn", STEP);
    burning.set(nameOf(block), { block, tick: system.currentTick + STEP });
}

/** Nothing may burn for ever, even if the game loses a tick. */
function goOnNow() {
    for (const [name, { block, tick }] of burning) {
        if (system.currentTick <= tick + STEP) continue;
        burning.delete(name);
        // What isn't loaded keeps its tick until it is
        if (block.dimension.isChunkLoaded(block.location) && block.typeId === BURNING_THERMITE) burn(block);
    }
}

/** @param {Block} block */
function lightBesideLava(block) {
    if (ROUND.some((side) => {
        const next = blockAt(block.dimension, add(block.location, side));
        return next !== undefined && isLava(next);
    })) light(block);
}

/** One more step. @param {Block} block */
function burn(block) {
    const { dimension } = block, age = ageOf(block);
    // Later also what was only just put beside it
    for (const side of ROUND) {
        const place = add(block.location, side);
        if (dimension.isChunkLoaded(place)) light(blockAt(dimension, place));
        else lightLater(dimension, place);
    }
    if (age === LAST) {
        burning.delete(nameOf(block));
        return block.setType("minecraft:flowing_lava");
    }
    block.setPermutation(block.permutation.withState(AGE, age + 1));
    goOnLater(block);
    glow(block, false);
    scorch(block);
}

/** Sparks and smoke, where there is room for them. @param {Block} block @param {boolean} isNew */
function glow(block, isNew) {
    if (tick !== system.currentTick) [tick, shown, heard] = [system.currentTick, 0, 0];
    if (shown >= SHOWN) return;
    const { dimension } = block, middle = block.center();
    const open = ROUND.filter((side) => {
        const next = blockAt(dimension, add(block.location, side));
        return next !== undefined && !isMassive(next);
    });
    if (!open.length) return;
    shown++;
    for (const side of shuffled(open).slice(0, 2)) {
        const spot = add(middle, times(side, 0.55));
        showParticle(dimension, "quality_of_life:thermite_sparks", spot);
        showParticle(dimension, "quality_of_life:thermite_smoke", spot);
    }
    if (!isNew || heard >= HEARD) return;
    heard++;
    playSound(dimension, "quality_of_life.thermite.burn", middle, { volume: 0.8, pitch: 0.9 + Math.random() * 0.3 });
}

/** Hurts whoever touches it or stands on it. @param {Block} block */
function scorch({ dimension, location: { x, y, z } }) {
    for (const entity of dimension.getEntities({ location: { x: x + 0.5, y, z: z + 0.5 }, maxDistance: FEET })) {
        if (!isAlive(entity)) continue;
        const { center, extent } = entity.getAABB();
        const isNear = Math.abs(center.x - x - 0.5) < extent.x + 0.5 + TOUCH && Math.abs(center.y - y - 0.5) < extent.y + 0.5 + TOUCH && Math.abs(center.z - z - 0.5) < extent.z + 0.5 + TOUCH;
        if (isNear && entity.applyDamage(DAMAGE, { cause: EntityDamageCause.magma })) entity.setOnFire(BURNING_SECONDS, true);
    }
}

// Where the loaded land ends, the fire goes on as soon as somebody comes there

const LATER = "quality_of_life:thermite_to_light";
/** @type {Map<string, {dimension: string, x: number, y: number, z: number}>} */
const later = new Map();

const remember = () => world.setDynamicProperty(LATER, later.size ? JSON.stringify([...later.values()].map(({ dimension, x, y, z }) => [dimension, x, y, z])) : undefined);

/** @param {Dimension} dimension @param {import("@minecraft/server").Vector3} place */
function lightLater({ id }, { x, y, z }) {
    const key = [id, x, y, z].join();
    if (later.has(key) || later.size >= MOST) return;
    later.set(key, { dimension: id, x, y, z });
    remember();
}
/** More than the edge of any vein can have. What is beyond that is lit by the lava beside it as soon as anything changes there. */
const MOST = 500;

/** Lights what is loaded by now. */
export function goOn() {
    goOnNow();
    if (!later.size) return;
    const before = later.size;
    for (const [key, { dimension: id, ...place }] of later) {
        const dimension = world.getDimension(id);
        if (!dimension.isChunkLoaded(place)) continue;
        later.delete(key);
        light(blockAt(dimension, place));
    }
    if (later.size !== before) remember();
}

world.afterEvents.worldLoad.subscribe(() => {
    const saved = world.getDynamicProperty(LATER);
    if (typeof saved !== "string") return;
    for (const [dimension, x, y, z] of JSON.parse(saved)) later.set([dimension, x, y, z].join(), { dimension, x, y, z });
});

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:thermite", {
        onPlace: ({ block }) => lightBesideLava(block),
        onNeighborChanged: ({ block }) => lightBesideLava(block),
        // For lava that got there while the land wasn't loaded
        onRandomTick: ({ block }) => lightBesideLava(block),
    });
    blockComponentRegistry.registerCustomComponent("quality_of_life:burning_thermite", {
        // One that a command or a structure put there burns away too
        onPlace: ({ block, previousBlock }) => {
            if (previousBlock.type.id !== BURNING_THERMITE) goOnLater(block);
        },
        onNamedTick: ({ block }) => {
            if (block.typeId === BURNING_THERMITE) burn(block);
        },
        // Should a tick ever get lost
        onRandomTick: ({ block }) => {
            if (block.typeId === BURNING_THERMITE) goOnLater(block);
        },
    });
});

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, player, itemStack } = event;
    if (!itemStack || !LIGHTERS.has(itemStack.typeId) || (block.typeId !== THERMITE && block.typeId !== BURNING_THERMITE)) return;
    event.cancel = true;
    if (block.typeId === THERMITE) system.run(() => {
        if (player.isValid) showMessage(player, { translate: "block.quality_of_life.thermite.lit_by" });
    });
});
