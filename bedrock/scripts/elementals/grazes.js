import { EntityInitializationCause, system, world } from "@minecraft/server";
import { blockAt, playSound } from "../lib/places.js";
import { isStunned } from "../lightning/stun.js";
import { between, canSee, keep } from "./mobs.js";
import { LARGE, quake } from "./quake.js";

/**
 * What a blaze is to fire and a breeze to wind, a graze is to the forest floor. It jumps at its enemies, and where it lands the ground shakes in a ring around it.
 * The game itself lets it walk, look around and come closer. This is how it jumps.
 */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./mobs.js").Mob & {next: number, crouch: number, air: number}} Graze next: when it may jump again. crouch, air: for how many ticks it has crouched or flown, or -1. */

const TYPE = "quality_of_life:graze";
const REACH = 9;
/** From this close it hears its enemy behind a wall or a tree. */
const HEARING = 4;
const CROUCH_TICKS = 14;
const MIN_REST = 35, MAX_REST = 60;
/** It never flies longer, but it can get stuck in something. */
const MOST_AIR_TICKS = 60;
/** Blocks per tick. That gets it almost four blocks up. */
const JUMP = 0.78;
/** Below a low ceiling it jumps less high, but at least like this, almost a block. That fits into rooms 3 blocks high. */
const LOW_JUMP = 0.36;
/** The ring starts beside its enemy, and not below. */
const SHORT_BY = 1.3;
const GRAVITY = 0.08, DRAG = 0.98, AIR_DRAG = 0.91;
/** In the tick after it has left the ground, the ground still slows it down. */
const GROUND_DRAG = 0.546;

world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
    if (!entity.isValid || entity.typeId !== TYPE || cause === EntityInitializationCause.Loaded) return;
    matchForest(entity, 20);
    // Now and then that is lost again in the moment when somebody appears
    system.runTimeout(() => matchForest(entity, 0), 5);
});

/** Grazes of a pale garden are pale. @param {Entity} entity @param {number} tries */
function matchForest(entity, tries) {
    if (!entity.isValid) return;
    try {
        if (entity.dimension.getBiome(entity.location).id === "minecraft:pale_garden") entity.setProperty("quality_of_life:pale", true);
    } catch {
        // In the first moments of a part of the world nobody knows what biome it is.
        if (tries > 0) system.run(() => matchForest(entity, tries - 1));
    }
}

/** Whether its head is under water. @param {Entity} entity */
const isUnderWater = (entity) => entity.isInWater && (blockAt(entity.dimension, { ...entity.location, y: entity.location.y + 1.45 })?.typeId.endsWith("water") ?? false);
/** Shallow water does not stop it. @param {Entity} entity */
const canLeap = (entity) => (entity.isOnGround || entity.isInWater) && !isUnderWater(entity);

/** @param {Entity} entity @param {"stand" | "crouch" | "leap"} stance */
function setStance(entity, stance) {
    entity.setProperty("quality_of_life:stance", stance);
    const movement = entity.getComponent("minecraft:movement");
    movement?.setCurrentValue(stance === "stand" ? movement.defaultValue * pace(entity) : 0);
}

/** What effects make of its speed, because the game forgets them when a script sets it. @param {Entity} entity */
function pace(entity) {
    /** @param {string} effect */
    const level = (effect) => (entity.getEffect(effect)?.amplifier ?? -1) + 1;
    return (1 + 0.2 * level("speed")) * Math.max(0, 1 - 0.15 * level("slowness"));
}

keep(TYPE, (entity) => {
    setStance(entity, "stand");
    return /** @type {Graze} */ ({ entity, eye: 1.45, age: 0, unseen: 0, next: 0, crouch: -1, air: -1 });
}, (graze) => {
    const { entity, target } = graze;
    if (isStunned(entity)) {
        // It starts anew afterwards, or the ground would shake long after it has come down.
        if (graze.air >= 0 || graze.crouch >= 0) rest(graze);
    } else if (graze.air >= 0) fly(graze);
    else if (graze.crouch >= 0) {
        if (!target || isUnderWater(entity)) rest(graze);
        else {
            entity.lookAt(target.getHeadLocation());
            if (++graze.crouch >= CROUCH_TICKS && canLeap(entity)) leap(graze, target);
        }
    } else if (target && system.currentTick >= graze.next && canLeap(entity)) {
        const distance = between(entity, target);
        if (distance <= REACH && (distance <= HEARING || canSee(graze, target))) {
            graze.crouch = 0;
            setStance(entity, "crouch");
            playSound(entity.dimension, "quality_of_life.graze.crouch", entity.location);
        }
    }
}, () => true);

/** @param {Graze} graze */
function rest(graze) {
    graze.crouch = graze.air = -1;
    graze.next = system.currentTick + MIN_REST + Math.floor(Math.random() * (MAX_REST - MIN_REST + 1));
    setStance(graze.entity, "stand");
}

/** @param {Graze} graze @param {Entity} target */
function leap(graze, target) {
    const { entity } = graze;
    const x = target.location.x - entity.location.x, z = target.location.z - entity.location.z;
    const far = Math.hypot(x, z), distance = Math.min(Math.max(far - SHORT_BY, 0), REACH);
    const jump = jumpBelowCeiling(entity);
    const speed = distance ? distance / flightLength(jump, target.location.y - entity.location.y) : 0;
    setStance(entity, "leap");
    graze.crouch = -1;
    graze.air = 0;
    // Without the first line, what pulls it down would take some of its jump away.
    entity.clearVelocity();
    entity.applyImpulse({ x: far ? x / far * speed : 0, y: jump, z: far ? z / far * speed : 0 });
    playSound(entity.dimension, "quality_of_life.graze.leap", entity.location, { volume: 1.2, pitch: 0.9 + 0.2 * Math.random() });
}

/** @param {Graze} graze */
function fly(graze) {
    const { entity } = graze;
    if (++graze.air <= 2 || !(entity.isOnGround || isUnderWater(entity) || graze.air > MOST_AIR_TICKS)) return;
    if (entity.isOnGround) quake(entity.dimension, entity.location, LARGE, entity, graze.target?.id);
    rest(graze);
}

/** The strongest jump that does not end at the ceiling. @param {Entity} entity */
function jumpBelowCeiling(entity) {
    const { center, extent } = entity.getAABB();
    const head = { ...center, y: center.y + extent.y };
    let room = height(JUMP);
    for (const [x, z] of [[0, 0], [1, 1], [1, -1], [-1, 1], [-1, -1]]) {
        const from = { x: head.x + x * extent.x, y: head.y, z: head.z + z * extent.z };
        const hit = entity.dimension.getBlockFromRay(from, { x: 0, y: 1, z: 0 }, { maxDistance: Math.ceil(room) + 1, includePassableBlocks: false, includeLiquidBlocks: false });
        if (hit) room = Math.min(room, Math.max(hit.block.y + hit.faceLocation.y - head.y, 0));
    }
    let jump = JUMP;
    while (jump > LOW_JUMP && height(jump) > room) jump -= 0.06;
    return Math.max(jump, LOW_JUMP);
}

/** How high such a jump gets. @param {number} speed */
function height(speed) {
    let y = 0;
    for (; speed > 0; speed = (speed - GRAVITY) * DRAG) y += speed;
    return y;
}

/** How far it flies for each block per tick that it starts with, if it comes down this much higher or lower. @param {number} jump @param {number} up */
function flightLength(jump, up) {
    let y = 0, speed = jump, length = 0, forward = 1;
    for (let i = 0; i < MOST_AIR_TICKS && (speed > 0 || y > up); i++) {
        y += speed;
        speed = (speed - GRAVITY) * DRAG;
        length += forward;
        forward *= i ? AIR_DRAG : GROUND_DRAG;
    }
    return length;
}
