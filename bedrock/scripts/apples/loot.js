// Wherever the loot of the game has golden apples, it has as many of purest iron. The tables of the game stay as they are, so this also works with those of other add-ons and of later versions.
// A chest with loot is empty until somebody opens or breaks it, and only then the game decides what is in it. So whatever was empty a moment ago and has golden apples now is loot.
import { Entity, ItemStack, system, world } from "@minecraft/server";
import { onBlast } from "../dynamite/blast.js";
import { blockAt } from "../lib/places.js";
import { add, distance, key, middle, SIDES, times } from "../lib/vectors.js";
import { APPLES, COUNTERPARTS } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Container} Container */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const ITEM = "minecraft:item", CART = "minecraft:chest_minecart", VAULT = "minecraft:vault";
/** What can have loot in it, and is broken by explosions. */
const CHESTS = new Set(["minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel"]);
/** What puts things into the chest beside it. */
const FEEDERS = new Set(["minecraft:hopper", "minecraft:dropper", "minecraft:crafter"]);
/** More stacks than this never come from there in one moment. */
const FED = 10;
/** So far above the middle of a vault its loot appears. */
const ABOVE_VAULT = 0.575;
/** In the middle of some ancient cities the game puts a golden apple into a chest without any loot table, always into this slot. The chest stands so far in front of the big frame and so far below it, and there is only one in a city. */
const CITY = { slot: 13, before: 4, below: 9, size: 64 }, FRAME = "minecraft:reinforced_deepslate";
/** Where such chests were that somebody has opened, so that nobody gets more apples by putting another golden one there. */
const OPENED = "quality_of_life:city_chests";
/** What is being opened or broken right now, so that it only counts once. @type {Set<string>} */
const looking = new Set();

/** @param {Block | Entity} place */
const boxOf = (place) => place.getComponent("minecraft:inventory")?.container;
/** @param {Container | undefined} box */
const isEmpty = (box) => box !== undefined && box.emptySlotsCount === box.size;
/** @param {Entity} item */
const stackOf = (item) => item.getComponent(ITEM)?.itemStack;

/** Does something after the game has done what is about to happen. @param {string} place @param {() => void} action */
function afterwards(place, action) {
    if (looking.has(place)) return;
    looking.add(place);
    system.run(() => {
        looking.delete(place);
        action();
    });
}

/** Puts the apples into a chest that was opened for the first time. @param {Block | Entity} chest */
export function fill(chest) {
    const box = chest.isValid ? boxOf(chest) : undefined;
    if (!box) return;
    const stacks = Array.from({ length: box.size }, (_, slot) => box.getItem(slot)), found = stacks.filter((stack) => stack);
    // A hopper may have put a golden apple into an empty chest in this moment. It uses the first slots, and loot lies anywhere, or in nearly all of them
    const isFilledInOrder = found.length <= FED && stacks.slice(0, found.length).every((stack) => stack);
    if (isFilledInOrder && mayBeFed(chest, box) || found.some((stack) => APPLES.includes(stack?.typeId ?? ""))) return;
    for (const stack of found) {
        const type = COUNTERPARTS.get(stack?.typeId), slot = type ? freeSlot(box) : undefined;
        if (type && slot !== undefined) box.setItem(slot, new ItemStack(type, stack?.amount));
    }
}

/** @param {Block | Entity} chest @param {Container} box */
const mayBeFed = (chest, box) => chest instanceof Entity || box.size > 27 || Object.values(SIDES).some((side) => FEEDERS.has(blockAt(chest.dimension, add(chest.location, side))?.typeId ?? ""));

/** Any empty slot. The game likes to fill all of them with many small stacks of the same thing, and then two of these become one. @param {Container} box */
function freeSlot(box) {
    const stacks = Array.from({ length: box.size }, (_, slot) => box.getItem(slot)), free = stacks.flatMap((stack, slot) => stack ? [] : [slot]);
    if (free.length) return free[Math.floor(Math.random() * free.length)];
    for (const [slot, stack] of stacks.entries()) for (const [other, more] of stacks.slice(0, slot).entries()) {
        if (!stack || !more?.isStackableWith(stack) || stack.amount + more.amount > stack.maxAmount) continue;
        more.amount += stack.amount;
        box.setItem(other, more);
        box.setItem(slot, undefined);
        return slot;
    }
}

/** The items that already have their apples in this tick, because things can also break beside each other. @type {Set<string>} */
const accompanied = new Set();
/** Drops the apples of a chest that was broken before anybody opened it. @param {Entity[]} items @param {Set<string>} known the items that were there before */
function scatter(items, known) {
    if (!accompanied.size) system.run(() => accompanied.clear());
    for (const item of items) {
        if (known.has(item.id) || accompanied.has(item.id)) continue;
        accompanied.add(item.id);
        accompany(item);
    }
}
/** @param {Dimension} dimension @param {Vector3} block */
const itemsIn = (dimension, block) => dimension.getEntities({ type: ITEM, location: block, volume: { x: 1, y: 1, z: 1 } });
/** @param {Dimension} dimension @param {Vector3} location */
const itemsAround = (dimension, location) => dimension.getEntities({ type: ITEM, location, maxDistance: 2 });
/** @param {Entity[]} items */
const idsOf = (items) => new Set(items.map(({ id }) => id));

/** @param {Entity} item */
function accompany(item) {
    const stack = stackOf(item), type = COUNTERPARTS.get(stack?.typeId);
    if (type) item.dimension.spawnItem(new ItemStack(type, stack?.amount), item.location).applyImpulse(item.getVelocity());
}

/** @returns {Vector3[]} */
const openedCities = () => JSON.parse(String(world.getDynamicProperty(OPENED) ?? "[]"));
/** Whether this is the chest of an ancient city, as the game has made it. @param {Block | Entity} place */
function isFromCity(place) {
    const box = boxOf(place);
    if (!box || place instanceof Entity || place.typeId !== "minecraft:chest" || box.emptySlotsCount !== box.size - 1) return false;
    const apple = box.getItem(CITY.slot), looks = SIDES[/** @type {"north"} */ (place.permutation.getState("minecraft:cardinal_direction"))];
    return apple?.typeId === "minecraft:golden_apple" && apple.amount === 1 && blockAt(place.dimension, add(place.location, { ...times(looks, -CITY.before), y: CITY.below }))?.typeId === FRAME
        && openedCities().every((other) => distance(other, place.location) > CITY.size);
}

/** What has to be done with a chest as soon as somebody has opened or broken it for the first time. @param {Block | Entity} place @param {string} id @param {() => void} action */
function atFirst(place, id, action) {
    const isCity = isFromCity(place), { location } = place;
    if (!isCity && !isEmpty(boxOf(place))) return;
    afterwards(id, () => {
        action();
        // Not if they weren't allowed to break it
        if (isCity && !(place.isValid && isFromCity(place))) world.setDynamicProperty(OPENED, JSON.stringify([...openedCities(), location]));
    });
}
/** @param {Block} block */
const idOf = ({ dimension, location }) => `${dimension.id} ${key(location)}`;
world.beforeEvents.playerInteractWithBlock.subscribe(({ block }) => atFirst(block, idOf(block), () => fill(block)));
world.beforeEvents.playerInteractWithEntity.subscribe(({ target }) => {
    if (target.typeId === CART) atFirst(target, target.id, () => fill(target));
});

/** @param {Block} block */
function beforeBreaking(block) {
    if (!boxOf(block)) return;
    const { dimension, location } = block, known = idsOf(itemsIn(dimension, location));
    atFirst(block, idOf(block), () => scatter(itemsIn(dimension, location), known));
}
world.beforeEvents.playerBreakBlock.subscribe(({ block }) => beforeBreaking(block));
// Our own explosions break most blocks by themselves, and the game doesn't tell about those
onBlast((blocks) => {
    blocks.filter(({ typeId }) => CHESTS.has(typeId)).forEach(beforeBreaking);
    return blocks;
});
// Also when its land is unloaded, but then there is nothing around it
world.beforeEvents.entityRemove.subscribe(({ removedEntity: cart }) => {
    if (cart.typeId !== CART || !isEmpty(boxOf(cart))) return;
    const { dimension, location } = cart, around = () => itemsAround(dimension, location), known = idsOf(around());
    afterwards(cart.id, () => scatter(around(), known));
});

// A vault throws its loot out, one stack after the other
world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (entity.isValid && entity.typeId === ITEM && COUNTERPARTS.has(stackOf(entity)?.typeId) && isFromVault(entity)) accompany(entity);
});

/** Nothing else appears exactly there. @param {Entity} item */
function isFromVault({ dimension, location }) {
    const vault = { ...middle(location), y: location.y - ABOVE_VAULT }, block = blockAt(dimension, vault);
    return block?.typeId === VAULT && block.permutation.getState("vault_state") === "ejecting" && distance(block.center(), { ...location, y: vault.y }) < 0.01;
}
