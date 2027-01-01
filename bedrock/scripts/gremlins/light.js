/**
 * The light that follows gremlins and ore jocks. Only blocks can give light, so there is an invisible one where they are. It can't be touched, and everything can be put in its place.
 * It is taken away when they move on or are gone. If that did not happen, such as when the game was closed, the block notices it by itself.
 * Each change of light makes phones build that part of the world again, so it only follows those near a player, and not at every step.
 */
import { BlockPermutation, system, world } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { distance, middle } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const GLOW = "quality_of_life:gremlin_glow";
const SHINING = { families: ["shining"] };
/** Half of the height of everybody who shines. The light is in their middle. */
const MIDDLE = /** @type {const} */ ({ gremlin: 0.425, jock: 1.15 });
/** They only have a light if a player is this close, and keep it until all players are a little further away. */
const NEAR = 32, STILL_NEAR = 40;
/** So far away from its light somebody has to be before it follows. */
const BEHIND = 2;

/** @typedef {{entity: Entity, light?: {dimension: Dimension, place: Vector3, key: string}}} Shining */
/** @type {Map<string, Shining>} everybody who shines and is loaded */
const shining = new Map();
/** @type {Map<string, number>} how many shine at a place */
const lit = new Map();

/** @param {Dimension} dimension @param {Vector3} place */
const keyOf = (dimension, place) => `${dimension.id} ${place.x} ${place.y} ${place.z}`;
/** Whether this is air, or already shines. Anything else stays as it is. @param {Block | undefined} block */
const canShine = (block) => block !== undefined && (block.isAir || block.typeId === GLOW);

/** @param {Entity} entity @returns {Vector3} */
const middleOf = ({ location: { x, y, z }, typeId }) => ({ x, y: y + (typeId.endsWith("jock") ? MIDDLE.jock : MIDDLE.gremlin), z });

/** The place where somebody stands, or the one above if something like a plant is there. @param {Entity} entity */
function glowingBlock(entity) {
    const block = blockAt(entity.dimension, middleOf(entity));
    if (canShine(block)) return block;
    const above = block && blockAt(entity.dimension, { x: block.x, y: block.y + 1, z: block.z });
    return canShine(above) ? above : undefined;
}

/** @param {Shining} one */
function darken(one) {
    if (!one.light) return;
    const { dimension, place, key } = one.light;
    one.light = undefined;
    const others = (lit.get(key) ?? 1) - 1;
    if (others > 0) {
        lit.set(key, others);
        return;
    }
    lit.delete(key);
    const block = blockAt(dimension, place);
    if (block?.typeId === GLOW) block.setType("minecraft:air");
}

/** @param {string} id */
function forget(id) {
    const one = shining.get(id);
    if (one) darken(one);
    shining.delete(id);
}

/** @param {Shining} one @param {{dimension: Dimension, location: Vector3}[]} players */
function shine(one, players) {
    const { entity, light } = one;
    const { dimension, location } = entity;
    if (!players.some((player) => player.dimension.id === dimension.id && distance(player.location, location) <= (light ? STILL_NEAR : NEAR))) {
        darken(one);
        return;
    }
    if (light && light.dimension.id === dimension.id && distance(middle(light.place), middleOf(entity)) < BEHIND && blockAt(dimension, light.place)?.typeId === GLOW) return;
    darken(one);
    const block = glowingBlock(entity);
    if (!block) return;
    const key = keyOf(dimension, block.location);
    one.light = { dimension, place: block.location, key };
    lit.set(key, (lit.get(key) ?? 0) + 1);
    if (block.typeId !== GLOW) block.setPermutation(BlockPermutation.resolve(GLOW));
}

/** The light of those who are dying is out already. @param {Entity} entity */
function notice(entity) {
    if (!shining.has(entity.id) && isAlive(entity)) shining.set(entity.id, { entity });
}

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    /** @param {{block: Block}} event */
    const check = ({ block }) => {
        if (!lit.has(keyOf(block.dimension, block.location))) block.setType("minecraft:air");
    };
    blockComponentRegistry.registerCustomComponent(GLOW, { onTick: check, onRandomTick: check });
});

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (entity.isValid && entity.matches(SHINING)) notice(entity);
});
// Those who were there before, or came back with their part of the world.
every(20, () => {
    for (const id of ["overworld", "nether", "the_end"]) world.getDimension(id).getEntities(SHINING).forEach(notice);
});
world.afterEvents.entityRemove.subscribe(({ removedEntityId }) => forget(removedEntityId));
world.afterEvents.entityDie.subscribe(({ deadEntity }) => forget(deadEntity.id));

every(8, () => {
    if (!shining.size) return;
    const players = world.getAllPlayers().map(({ dimension, location }) => ({ dimension, location }));
    for (const [id, one] of shining) {
        if (one.entity.isValid) shine(one, players);
        else forget(id);
    }
});
