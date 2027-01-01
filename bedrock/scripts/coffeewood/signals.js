// The button and the pressure plate.
import { Direction, GameMode, Player, system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { beside, change, isStable, isWhole, OPPOSITE, popOff, sound, stateOf, STEP } from "./blocks.js";
import { BUTTON } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** A button of wood stays in for so many ticks, and longer while an arrow is stuck in it. */
const PRESSED_FOR = 30;
const LET_GO = "quality_of_life:let_go";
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
        const side = sideOf(block), support = beside(block, OPPOSITE[side]);
        // It may be on land that isn't loaded
        if (support && !isWhole(support, side)) popOff(block);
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

/** How far from the edge of its block a plate begins, and how high it feels something. */
const EDGE = 1 / 16, HEIGHT = 1 / 4;

/** Whether something is on a plate, and not only somewhere in the same block. @param {Block} block */
const isSteppedOn = (block) => block.dimension.getEntitiesAtBlockLocation(block.location).some((entity) => {
    if (entity.typeId === "minecraft:xp_orb" || (entity instanceof Player && entity.getGameMode() === GameMode.Spectator)) return false;
    const { center, extent } = entity.getAABB(), middle = block.center();
    return center.y - extent.y < block.y + HEIGHT && Math.abs(center.x - middle.x) < extent.x + 0.5 - EDGE && Math.abs(center.z - middle.z) < extent.z + 0.5 - EDGE;
});

/** @type {BlockCustomComponent} */
export const plate = {
    beforeOnPlayerPlace: (event) => {
        if (!holdsPlate(event.block)) event.cancel = true;
    },
    onNeighborChanged: ({ block }) => {
        if (!holdsPlate(block)) popOff(block);
    },
    onTick: ({ block }) => {
        const before = stateOf(block, "pressed");
        // A piston may have taken its place meanwhile
        if (before === undefined) return;
        const pressed = isSteppedOn(block);
        if (pressed === before) return;
        change(block, { pressed });
        sound(block, `click_${pressed ? "on" : "off"}.wooden_pressure_plate`, 1);
    },
};
