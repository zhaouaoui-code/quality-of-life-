// The barista in a bucket. While it is in there, the game keeps it as a structure without blocks, so nothing about it is lost: its name, its health, its level and its trades.
import { EntityComponentTypes, ItemStack, StructureSaveMode, system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { give, mayBuild, useUp, wear, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { hasRoom, isHarmless, landsWell, standing } from "../lib/room.js";
import { SIDES, add, floor } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { BARISTA, DROP, settle } from "./barista.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const EMPTY = "minecraft:bucket";
const FULL = "quality_of_life:barista_bucket";
/** Which structure is the barista in a bucket. */
const WHO = "quality_of_life:barista";
/** Holding the button must not pick it up again right after it was put down, or the other way round. */
const PAUSE = 8;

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

/** @param {Player} player @param {Entity} barista */
export function pickUp(player, barista) {
    if (!isNewClick(player) || !isAlive(barista)) return;
    const { dimension, location, nameTag } = barista;
    const id = keep(barista);
    if (!id) return;
    const bucket = new ItemStack(FULL);
    bucket.setDynamicProperty(WHO, id);
    if (nameTag) bucket.setLore([`§r§7${nameTag}`]);
    useUp(player);
    if (worn(player)) give(player, bucket);
    else wear(player, bucket);
    playSound(dimension, "bucket.fill_fish", location);
}

/** A place above or below somebody where nobody and nothing else is. @param {Entity} entity */
function findLonely({ id, dimension, location }) {
    const { min, max } = dimension.heightRange;
    for (let y = max - 4; y >= min; y -= 4) {
        const corner = { ...floor(location), y };
        // With some room around it, for those who reach into it
        if (dimension.getEntities({ location: add(corner, { x: -2, y: -2, z: -2 }), volume: { x: 5, y: 7, z: 5 } }).every((other) => other.id === id)) return corner;
    }
    return undefined;
}

/** Takes a barista out of the world, and returns the name of the structure that it is now. @param {Entity} barista */
function keep(barista) {
    const { dimension, location } = barista;
    // Whoever else is there would get into the structure as well
    const corner = findLonely(barista);
    if (!corner) return undefined;
    barista.getComponent(EntityComponentTypes.Riding)?.entityRidingOn.getComponent(EntityComponentTypes.Rideable)?.ejectRider(barista);
    const id = `${BARISTA}_${Date.now().toString(36)}${Math.floor(Math.random() * 1e6).toString(36)}`;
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
    if (!hasRoom(dimension, feet, 1, 2) || !landsWell(dimension, feet, DROP)) {
        showMessage(player, { translate: "item.quality_of_life.barista_bucket.no_room" });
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
