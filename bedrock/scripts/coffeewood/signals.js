// The button and the pressure plate.
import { Direction, system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { beside, change, isStable, isWhole, OPPOSITE, popOff, sound, stateOf, STEP } from "./blocks.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** A button of wood stays in for so many ticks, and longer while an arrow is stuck in it. */
const PRESSED_FOR = 30;
const LET_GO = "quality_of_life:let_go";
const BUTTON = "quality_of_life:coffee_button";
const ARROWS = new Set(["minecraft:arrow", "minecraft:thrown_trident"]);
/** A plate also lies on these, although their top is narrow. */
const IS_POST = /(_|:)(fence|wall|glass_pane|bars)$/;

/** @param {Block} block */
function press(block) {
    if (!stateOf(block, "pressed")) {
        change(block, { pressed: true });
        sound(block, "random.wood_click", 0.6);
    }
    block.removeScheduledNamedTicks(LET_GO);
    block.scheduleNamedTick(LET_GO, PRESSED_FOR);
}

/** The side of its support that a button is on. @param {Block | import("@minecraft/server").BlockPermutation} from @returns {Direction} */
const sideOf = (from) => /** @type {Direction} */ (Object.values(Direction).find((side) => side.toLowerCase() === stateOf(from, "minecraft:block_face")));

/** @type {BlockCustomComponent} */
export const button = {
    beforeOnPlayerPlace: (event) => {
        const side = sideOf(event.permutationToPlace);
        if (!isWhole(beside(event.block, OPPOSITE[side]), side)) event.cancel = true;
    },
    onNeighborChanged: ({ block }) => {
        const side = sideOf(block);
        if (!isWhole(beside(block, OPPOSITE[side]), side)) popOff(block);
    },
    onPlayerInteract: ({ block }) => {
        if (!stateOf(block, "pressed")) press(block);
    },
    onNamedTick: ({ block }) => {
        // A piston may have taken its place meanwhile
        if (!stateOf(block, "pressed")) return;
        if (block.dimension.getEntitiesAtBlockLocation(block.location).some(({ typeId }) => ARROWS.has(typeId))) {
            press(block);
            return;
        }
        change(block, { pressed: false });
        sound(block, "random.wood_click", 0.5);
    },
};

/** An arrow that hits a button flies through it into the block behind. @param {import("@minecraft/server").ProjectileHitBlockAfterEvent} event */
export function pressByArrow(event) {
    if (!ARROWS.has(event.projectile.typeId)) return;
    const { block, face } = event.getBlockHit();
    const hit = blockAt(event.dimension, add(block.location, STEP[face]));
    if (hit?.typeId === BUTTON) system.run(() => hit.typeId === BUTTON && press(hit));
}

/** @param {Block} block */
const holdsPlate = (block) => isStable(block.below()) || IS_POST.test(block.below()?.typeId ?? "");

/** @type {BlockCustomComponent} */
export const plate = {
    beforeOnPlayerPlace: (event) => {
        if (!holdsPlate(event.block)) event.cancel = true;
    },
    onNeighborChanged: ({ block }) => {
        if (!holdsPlate(block)) popOff(block);
    },
    onTick: ({ block }) => {
        const before = stateOf(block, "pressed"), pressed = block.dimension.getEntitiesAtBlockLocation(block.location).length > 0;
        // A piston may have taken its place meanwhile
        if (before === undefined || pressed === before) return;
        change(block, { pressed });
        sound(block, `click_${pressed ? "on" : "off"}.wooden_pressure_plate`, 1);
    },
};
