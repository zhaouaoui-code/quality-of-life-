// The Spore Heart. With mushroom stems below and on two opposite sides, a mushroom cap on top brings the Shroomlord to life.
import { Difficulty, system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { mayBuild, useUp, worn } from "../lib/items.js";
import { blockAbove, blockAt, playSound, showParticle } from "../lib/places.js";
import { SIDES, add, middle } from "../lib/vectors.js";
import { KINDS, bits } from "./clouds.js";
import { awaken, hasRoomForLord } from "./lord.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const HEART = "quality_of_life:spore_heart";
const STEM = "minecraft:mushroom_stem";
/** The cap of any mushling does. */
const CAPS = new Set(KINDS.map((kind) => `quality_of_life:${kind}_mushroom_cap`));
const REACH = 7;

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent(HEART, {
        // Spores of all kinds come out of its open top, and a few out of its sides.
        onTick: ({ block, dimension }) => {
            const place = middle(block.location);
            if (blockAbove(block)?.isAir) showParticle(dimension, "quality_of_life:spore_heart_dust", { ...place, y: place.y + 0.55 });
            if (Math.random() < 0.75) showParticle(dimension, "quality_of_life:spore_heart_mote", add(place, { x: 0, y: 0.5, z: 0 }));
        },
    });
});

// A cap never gets through to the head, even if nothing else happens.
world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, itemStack, player } = event;
    if (!itemStack || block.typeId !== HEART || !CAPS.has(itemStack.typeId)) return;
    event.cancel = true;
    if (event.isFirstEvent) system.run(() => useCap(player, block.dimension, block.location));
});
world.beforeEvents.itemUse.subscribe((event) => {
    if (CAPS.has(event.itemStack.typeId) && event.source.getBlockFromViewDirection({ maxDistance: REACH })?.block.typeId === HEART) event.cancel = true;
});

/** @param {Player} player @param {Dimension} dimension @param {Vector3} heart */
function useCap(player, dimension, heart) {
    if (!player.isValid || !mayBuild(player) || blockAt(dimension, heart)?.typeId !== HEART || !CAPS.has(worn(player)?.typeId ?? "")) return;
    const problem = bringToLife(dimension, heart, player);
    if (problem) showMessage(player, { translate: `block.quality_of_life.spore_heart.${problem}` });
    else useUp(player);
}

/** Turns the four blocks into the Shroomlord, or tells what is missing and changes nothing. @param {Dimension} dimension @param {Vector3} heart @param {Player} player */
function bringToLife(dimension, heart, player) {
    const body = findBody(dimension, heart);
    if (!body) return "incomplete";
    if (world.getDifficulty() === Difficulty.Peaceful) return "peaceful";
    const feet = body[0];
    if (!hasRoomForLord(dimension, feet, body)) return "no_room";
    for (const place of body) {
        const isHeart = place === heart;
        bits(dimension, middle(place), isHeart ? "red" : "stem", { amount: 40, wide: 0.5, high: 0.5, up: 2 });
        playSound(dimension, isHeart ? "dig.shroomlight" : "dig.wood", middle(place), { pitch: 0.8 });
        dimension.setBlockType(place, "minecraft:air");
    }
    const yaw = Math.atan2(player.location.z - feet.z - 0.5, player.location.x - feet.x - 0.5) * 180 / Math.PI - 90;
    awaken(dimension, feet, yaw);
    return undefined;
}

/** The stem below, the heart and the two stems beside it, or undefined if one of them is missing. @param {Dimension} dimension @param {Vector3} heart */
function findBody(dimension, heart) {
    /** @param {Vector3} place */
    const isStem = (place) => blockAt(dimension, place)?.typeId === STEM;
    const feet = add(heart, SIDES.down);
    if (!isStem(feet)) return undefined;
    const arms = [[SIDES.east, SIDES.west], [SIDES.south, SIDES.north]].map((sides) => sides.map((side) => add(heart, side))).find((places) => places.every(isStem));
    return arms && [feet, heart, ...arms];
}
