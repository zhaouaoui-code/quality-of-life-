// The barista in a bucket. While it is in there, the game keeps it as a structure without blocks, so nothing about it is lost: its name, its health, its level and its trades.
import { EntityComponentTypes, ItemStack, StructureSaveMode, system, world } from "@minecraft/server";
import { give, mayBuild, useUp, wear, worn } from "../lib/items.js";
import { blockAt, playSound } from "../lib/places.js";
import { hasRoom, isHarmless, standing } from "../lib/room.js";
import { SIDES, add, floor } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { BARISTA, settle } from "./barista.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const EMPTY = "minecraft:bucket", FULL = "quality_of_life:barista_bucket";
/** Which structure is the barista in a bucket. */
const WHO = "quality_of_life:barista";
/** Holding the button must not pick it up again right after it was put down, or the other way round. */
const PAUSE = 8;
/** How far below it there has to be ground. */
const DROP = 3;

/** @type {Map<string, number>} */
const lately = new Map();
/** @param {string} playerId */
export const forgetBucket = (playerId) => void lately.delete(playerId);

/** @param {Player} player */
function isNewClick(player) {
    const isNew = system.currentTick - (lately.get(player.id) ?? -PAUSE) >= PAUSE;
    lately.set(player.id, system.currentTick);
    return isNew;
}

/** Whether a click on somebody with this picks up a barista. @param {Player} player @param {Entity} target @param {ItemStack | undefined} stack */
export const picksUp = (player, target, stack) => target.typeId === BARISTA && stack?.typeId === EMPTY && mayBuild(player);

/** @param {Player} player @param {Entity} barista */
export function pickUp(player, barista) {
    if (!isNewClick(player) || !isAlive(barista) || worn(player)?.typeId !== EMPTY) return;
    const { dimension, location, nameTag } = barista;
    const id = keep(barista);
    const bucket = new ItemStack(FULL);
    bucket.setDynamicProperty(WHO, id);
    if (nameTag) bucket.setLore([`§r§7${nameTag}`]);
    useUp(player);
    if (worn(player)) give(player, bucket);
    else wear(player, bucket);
    playSound(dimension, "bucket.fill_fish", location);
}

/** Takes a barista out of the world, and returns the name of the structure that it is now. @param {Entity} barista */
function keep(barista) {
    const { dimension, location } = barista;
    barista.getComponent(EntityComponentTypes.Riding)?.entityRidingOn.getComponent(EntityComponentTypes.Rideable)?.ejectRider(barista);
    const id = `${BARISTA}_${Date.now().toString(36)}${Math.floor(Math.random() * 1e6).toString(36)}`;
    // Nothing else is up there that could get into the structure
    const corner = { ...floor(location), y: dimension.heightRange.max - 4 };
    barista.teleport(standing(corner));
    try {
        world.structureManager.createFromWorld(id, dimension, corner, add(corner, { x: 0, y: 2, z: 0 }), { includeBlocks: false, includeEntities: true, saveMode: StructureSaveMode.World });
    } catch (error) {
        barista.teleport(location);
        throw error;
    }
    barista.remove();
    return id;
}

/** @param {Player} player @param {Block} block @param {import("@minecraft/server").Direction} face */
export function putDown(player, block, face) {
    const stack = worn(player);
    if (!isNewClick(player) || stack?.typeId !== FULL || !mayBuild(player) || !block.isValid) return;
    const { dimension } = block;
    const feet = isHarmless(block.typeId) ? block.location : add(block.location, SIDES[/** @type {keyof typeof SIDES} */ (face.toLowerCase())]);
    if (!canStay(block.dimension, feet)) {
        player.onScreenDisplay.setActionBar({ translate: "item.quality_of_life.barista_bucket.no_room" });
        return;
    }
    const barista = letOut(dimension, feet, stack.getDynamicProperty(WHO));
    barista.setRotation({ x: 0, y: player.getRotation().y + 180 });
    // Even in creative, or the same one could be put down twice
    wear(player, new ItemStack(EMPTY));
    playSound(dimension, "bucket.empty_fish", barista.location);
}

/** @param {import("@minecraft/server").Dimension} dimension @param {Vector3} feet @param {unknown} id */
function letOut(dimension, feet, id) {
    const { structureManager } = world, before = new Set(around(dimension, feet).map((barista) => barista.id));
    if (typeof id === "string" && structureManager.get(id)) structureManager.place(id, dimension, feet, { includeBlocks: false, includeEntities: true });
    // A bucket from the creative menu has nobody in it yet
    const barista = around(dimension, feet).find((one) => !before.has(one.id)) ?? dimension.spawnEntity(BARISTA, standing(feet));
    if (typeof id === "string") structureManager.delete(id);
    settle(barista);
    return barista;
}

/** @param {import("@minecraft/server").Dimension} dimension @param {Vector3} feet */
const around = (dimension, feet) => dimension.getEntities({ type: BARISTA, location: standing(feet), maxDistance: 2 });

/** Room to stand, no liquid, and ground not far below. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} feet */
function canStay(dimension, feet) {
    if (!hasRoom(dimension, feet, 1, 2) || blockAt(dimension, feet)?.isLiquid) return false;
    return Array.from({ length: DROP }, (_, down) => blockAt(dimension, add(feet, { x: 0, y: -1 - down, z: 0 }))).some((block) => block && !isHarmless(block.typeId) && !block.isLiquid);
}
