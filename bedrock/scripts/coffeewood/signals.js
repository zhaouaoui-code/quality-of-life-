// The button and the pressure plate, of wood and of stone.
import { Direction, GameMode, Player, system } from "@minecraft/server";
import { blockAt, blockBelow } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { beside, change, isStable, isWhole, OPPOSITE, popOff, sound, stateOf, STEP } from "./blocks.js";
import { BUTTON } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** @typedef {{ticks: number, sound: string, feelsArrows: boolean}} ButtonKind How long it stays in, and whether arrows press it and keep it there. */
/** @type {ButtonKind} */
const WOOD = { ticks: 30, sound: "random.wood_click", feelsArrows: true };
/** @type {ButtonKind} */
const STONE = { ticks: 20, sound: "random.stone_click", feelsArrows: false };
const LET_GO = "quality_of_life:let_go";
const ARROWS = new Set(["minecraft:arrow", "minecraft:thrown_trident"]);
/** A plate also lies on these, although their top is narrow. */
const IS_POST = /(_|:)(fence|wall|glass_pane|bars)$/;

/** Whether a button or a plate is still there. Something else may have taken its place since the game began to tell what happened. @param {Block} block */
const isStill = (block) => stateOf(block, "pressed") !== undefined;

/** @param {Block} block @param {ButtonKind} kind */
function press(block, { sound: click, ticks }) {
    if (!stateOf(block, "pressed")) {
        change(block, { pressed: true });
        sound(block, click, 0.6);
    }
    block.removeScheduledNamedTicks(LET_GO);
    block.scheduleNamedTick(LET_GO, ticks);
}

/** The side of its support that a button is on. @param {Block | import("@minecraft/server").BlockPermutation} from @returns {Direction} */
const sideOf = (from) => /** @type {Direction} */ (Object.values(Direction).find((side) => side.toLowerCase() === stateOf(from, "minecraft:block_face")));

/** @param {ButtonKind} kind @returns {BlockCustomComponent} */
const makeButton = (kind) => ({
    beforeOnPlayerPlace: (event) => {
        const side = sideOf(event.permutationToPlace);
        if (!isWhole(beside(event.block, OPPOSITE[side]), side)) event.cancel = true;
    },
    onNeighborChanged: ({ block }) => {
        if (!isStill(block)) return;
        const side = sideOf(block), support = beside(block, OPPOSITE[side]);
        // It may be on land that isn't loaded
        if (support && !isWhole(support, side)) popOff(block);
    },
    onPlayerInteract: ({ block }) => {
        if (!stateOf(block, "pressed")) press(block, kind);
    },
    onNamedTick: ({ block }) => {
        if (!stateOf(block, "pressed")) return;
        if (kind.feelsArrows && block.dimension.getEntitiesAtBlockLocation(block.location).some(({ typeId }) => ARROWS.has(typeId))) {
            press(block, kind);
            return;
        }
        change(block, { pressed: false });
        sound(block, kind.sound, 0.5);
    },
});
export const button = makeButton(WOOD), stoneButton = makeButton(STONE);

/** An arrow that hits a button flies through it into the block behind. @param {import("@minecraft/server").ProjectileHitBlockAfterEvent} event */
export function pressByArrow(event) {
    if (!ARROWS.has(event.projectile.typeId)) return;
    const { block, face } = event.getBlockHit();
    const hit = blockAt(event.dimension, add(block.location, STEP[face]));
    if (hit?.typeId === BUTTON) system.run(() => hit.typeId === BUTTON && press(hit, WOOD));
}

/** @param {Block} block */
const holdsPlate = (block) => isStable(blockBelow(block)) || IS_POST.test(blockBelow(block)?.typeId ?? "");

/** How far from the edge of its block a plate begins, and how high it feels something. */
const EDGE = 1 / 16, HEIGHT = 1 / 4;

/** Plates of stone only feel who is alive. @param {Entity} entity */
const isAlive = (entity) => entity.hasComponent("minecraft:health");

/** Whether something is on a plate, and not only somewhere in the same block. @param {Block} block @param {(entity: Entity) => boolean} feels */
const isSteppedOn = (block, feels) => block.dimension.getEntitiesAtBlockLocation(block.location).some((entity) => {
    if (entity.typeId === "minecraft:xp_orb" || !feels(entity) || (entity instanceof Player && entity.getGameMode() === GameMode.Spectator)) return false;
    const { center, extent } = entity.getAABB(), middle = block.center();
    return center.y - extent.y < block.y + HEIGHT && Math.abs(center.x - middle.x) < extent.x + 0.5 - EDGE && Math.abs(center.z - middle.z) < extent.z + 0.5 - EDGE;
});

/** @param {string} material as in the names of its sounds @param {(entity: Entity) => boolean} [feels] @returns {BlockCustomComponent} */
const makePlate = (material, feels = () => true) => ({
    beforeOnPlayerPlace: (event) => {
        if (!holdsPlate(event.block)) event.cancel = true;
    },
    onNeighborChanged: ({ block }) => {
        if (isStill(block) && !holdsPlate(block)) popOff(block);
    },
    onTick: ({ block }) => {
        const before = stateOf(block, "pressed");
        if (!isStill(block)) return;
        const pressed = isSteppedOn(block, feels);
        if (pressed === before) return;
        change(block, { pressed });
        sound(block, `click_${pressed ? "on" : "off"}.${material}_pressure_plate`, 1);
    },
});
export const plate = makePlate("wooden"), stonePlate = makePlate("stone", isAlive);
