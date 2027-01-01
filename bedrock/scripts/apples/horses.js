// Horses, donkeys and mules take apples of purest iron like golden ones. Only their own files could teach them that, and then other add-ons couldn't change them any more.
import { EntityInitializationCause, system, world } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { distance, minus, normalize, times } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{horse: Entity, until: number, byGame: boolean, together: number}} Love until: the tick when it is over. byGame: after food that the game knows, so the game also brings such horses together by itself. together: for how many ticks it has been going to another one. */

const HORSE = "minecraft:horse", DONKEY = "minecraft:donkey", MULE = "minecraft:mule";
const KINDS = [HORSE, DONKEY, MULE];
/** What a golden apple does: how much it heals, how much of growing up it saves, and how many percent more likely it is that a wild one lets somebody stay on its back. */
const HEALS = 10, GROWS = 0.2, CALMS = 10;
/** As in the game: how long they are in love and how long they rest after that, in ticks, from how far away they find each other, how near they have to come, and how long they go to each other at least. */
const LOVE = 600, REST = 1200, FAR = 8, NEAR = 3, TOGETHER = 60;
/** How fast they walk to each other, in blocks per tick that are added in each tick. */
const PACE = 0.05;
/** So long somebody has to sit on a wild one before it decides. The game does that after 60 ticks, so this one comes first. */
const PATIENCE = 50;
/** How calm a wild one has become, and how much of growing up is over, counted from its first apple. */
const CALM = "quality_of_life:calm", GROWN = "quality_of_life:grown";
/** The colors of horses, in the order of the game, and the speed that they can have. */
const COLORS = ["white", "creamy", "chestnut", "brown", "black", "gray", "darkbrown"], SPEED = { least: 0.1125, most: 0.3375 };

/** Young and wild ones that had an apple. @type {Map<string, Entity>} */
const fed = new Map();
/** @type {Map<string, Love>} */
const loves = new Map();
/** When those that had a foal can have another one. @type {Map<string, number>} */
const rests = new Map();
/** How long somebody has been sitting on a wild one that had an apple, in ticks. @type {Map<string, number>} */
const rides = new Map();

/** @param {Entity} horse */
const healthOf = (horse) => horse.getComponent("minecraft:health");
/** @param {Entity} horse */
const isHurt = (horse) => (healthOf(horse)?.currentValue ?? 0) < (healthOf(horse)?.effectiveMax ?? 0);
/** @param {Entity} horse */
const isBaby = (horse) => horse.hasComponent("minecraft:is_baby");
/** @param {Entity} horse */
const isTamed = (horse) => horse.hasComponent("minecraft:is_tamed");
/** @param {Entity} horse @param {string} what */
const noteOf = (horse, what) => Number(horse.getDynamicProperty(what) ?? 0);
/** Whether food makes it fall in love. @param {Entity} horse */
export const isReady = (horse) => KINDS.includes(horse.typeId) && horse.typeId !== MULE && isAlive(horse) && !isHurt(horse) && !isBaby(horse) && isTamed(horse)
    && !loves.has(horse.id) && (rests.get(horse.id) ?? 0) <= system.currentTick;

/** Whether a mob is a horse that takes an apple now. @param {Entity} mob */
export const isHungry = (mob) => KINDS.includes(mob.typeId) && isAlive(mob) && (isHurt(mob) || isBaby(mob) || !isTamed(mob) || isReady(mob));

/** An apple only does one of these things, like a golden one. @param {Entity} horse */
export function feed(horse) {
    const { dimension, location } = horse, health = healthOf(horse);
    playSound(dimension, horse.typeId === HORSE && isBaby(horse) ? "mob.baby_horse.eat" : "mob.horse.eat", location);
    if (health && isHurt(horse)) health.setCurrentValue(Math.min(health.currentValue + HEALS, health.effectiveMax));
    else if (isBaby(horse)) {
        showParticle(dimension, "minecraft:crop_growth_emitter", location);
        grow(horse, GROWS);
    } else if (!isTamed(horse)) {
        horse.setDynamicProperty(CALM, Math.min(noteOf(horse, CALM) + CALMS, 100));
        fed.set(horse.id, horse);
    } else fallInLove(horse, false);
}

/** @param {Entity} horse @param {boolean} byGame */
export const fallInLove = (horse, byGame) => void loves.set(horse.id, { horse, until: system.currentTick + LOVE, byGame, together: 0 });

/** @param {Entity} foal @param {number} part how much of growing up is over now */
function grow(foal, part) {
    const grown = noteOf(foal, GROWN) + part;
    foal.setDynamicProperty(GROWN, grown);
    fed.set(foal.id, foal);
    if (grown > 0.999) foal.triggerEvent("minecraft:ageable_grow_up");
}

// What they have eaten still counts after their land was unloaded
/** @param {Entity} entity */
function recall(entity) {
    if (entity.isValid && KINDS.includes(entity.typeId) && (entity.getDynamicProperty(CALM) ?? entity.getDynamicProperty(GROWN)) !== undefined) fed.set(entity.id, entity);
}
world.afterEvents.entityLoad.subscribe(({ entity }) => recall(entity));
world.afterEvents.worldLoad.subscribe(() => {
    for (const id of ["overworld", "nether", "the_end"]) for (const type of KINDS) world.getDimension(id).getEntities({ type }).forEach(recall);
});

const SECOND = 20, OFTEN = 10;
every(SECOND, () => {
    for (const [id, horse] of fed) {
        const age = horse.isValid ? horse.getComponent("minecraft:ageable") : undefined;
        if (age && noteOf(horse, GROWN)) grow(horse, SECOND / 20 / age.duration);
        else if (!horse.isValid || !forget(horse)) fed.delete(id);
    }
});

/** Forgets what doesn't count any more. Returns whether anything is left. @param {Entity} horse */
function forget(horse) {
    if (!isBaby(horse)) horse.setDynamicProperty(GROWN, undefined);
    if (isTamed(horse)) horse.setDynamicProperty(CALM, undefined);
    return noteOf(horse, GROWN) + noteOf(horse, CALM) > 0;
}

/** Whoever sits on a wild one that had apples may stay there. The game doesn't know about these apples, and asks it for itself a moment later. */
every(OFTEN, () => {
    for (const [id, horse] of fed) {
        const rider = horse.isValid ? horse.getComponent("minecraft:rideable")?.getRiders()[0] : undefined, calm = rider?.typeId === "minecraft:player" ? noteOf(horse, CALM) : 0;
        if (!calm) {
            rides.delete(id);
            continue;
        }
        const time = (rides.get(id) ?? 0) + OFTEN;
        rides.set(id, time);
        if (time === PATIENCE && Math.random() * 100 < calm) horse.getComponent("minecraft:tamemount")?.tameToPlayer(true, /** @type {Player} */ (rider));
    }
});

every(1, () => {
    const now = system.currentTick;
    for (const [id, tick] of rests) if (tick <= now) rests.delete(id);
    for (const [id, love] of loves) {
        if (!love.horse.isValid || love.until <= now || isHurt(love.horse)) loves.delete(id);
        else if (!love.byGame) court(love, now);
    }
});

/** Looks for another one and goes there. @param {Love} love @param {number} now */
function court(love, now) {
    const { horse } = love, { dimension, location: at } = horse;
    if (now % OFTEN === 0) showParticle(dimension, "minecraft:heart_particle", { x: at.x + Math.random() * 1.4 - 0.7, y: at.y + 1 + Math.random() * 0.8, z: at.z + Math.random() * 1.4 - 0.7 });
    const others = [...loves.values()].filter(({ horse: other }) => other !== horse && other.isValid && other.dimension.id === dimension.id && distance(other.location, at) <= FAR && !isRidden(other));
    const [other] = others.sort((a, b) => distance(a.horse.location, at) - distance(b.horse.location, at));
    if (!other || isRidden(horse)) {
        love.together = 0;
        return;
    }
    love.together++;
    if (distance(other.horse.location, at) > NEAR) {
        if (horse.isOnGround) horse.applyImpulse(times(normalize({ ...minus(other.horse.location, at), y: 0 }), PACE));
    } else if (love.together >= TOGETHER) bear(horse, other.horse);
}
/** @param {Entity} horse */
const isRidden = (horse) => (horse.getComponent("minecraft:rideable")?.getRiders().length ?? 0) > 0;

/** @param {Entity} a @param {Entity} b */
function bear(a, b) {
    for (const { id } of [a, b]) {
        loves.delete(id);
        rests.set(id, system.currentTick + REST);
    }
    const { dimension, location } = a, foal = dimension.spawnEntity(a.typeId === b.typeId ? a.typeId : MULE, location, { spawnEvent: "minecraft:entity_born" });
    for (let i = 1 + Math.floor(Math.random() * 7); i > 0; i--) dimension.spawnEntity("minecraft:xp_orb", location);
    if (foal.typeId !== HORSE) return;
    // As the game does it: nearly always the color of one of them, and something between what they both can do
    const colors = [a, b].map((one) => one.getComponent("minecraft:variant")?.value).filter((color) => color !== undefined), any = Math.floor(Math.random() * COLORS.length);
    foal.triggerEvent(`minecraft:make_${COLORS[colors[Math.floor(Math.random() * 9 / 4)] ?? any]}`);
    const speeds = [a, b].map((one) => one.getComponent("minecraft:movement")?.defaultValue ?? SPEED.least);
    foal.getComponent("minecraft:movement")?.setCurrentValue((speeds[0] + speeds[1] + SPEED.least + Math.random() * (SPEED.most - SPEED.least)) / 3);
}

// Those that the game has brought together rest as well
world.afterEvents.entitySpawn.subscribe(({ cause, entity }) => {
    if (cause !== EntityInitializationCause.Born || !entity.isValid || !KINDS.includes(entity.typeId)) return;
    for (const [id, { byGame, horse }] of loves) {
        if (!byGame || !horse.isValid || distance(horse.location, entity.location) > NEAR * 2) continue;
        loves.delete(id);
        rests.set(id, system.currentTick + REST);
    }
});
