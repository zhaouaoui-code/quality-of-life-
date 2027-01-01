import { playSound } from "../lib/places.js";
import { normalize } from "../lib/vectors.js";
import { isStunned } from "../lightning/stun.js";
import { between, canSee, keep } from "./mobs.js";
import { shootBall } from "./wave_ball.js";

/**
 * A blaze of the ocean monuments. It floats in the water and shoots three wave balls at a time. Blazes can't stand water, and this one can't do without.
 * The game itself lets it swim, look around, come closer and dry out. This is how it shoots and keeps away.
 */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./mobs.js").Mob & {step: number, time: number, near: boolean}} Wave step: 0 while it rests, 1 while it charges, and then one more after each ball. time: when the next step comes. near: whether its enemy is too close. */

const TYPE = "quality_of_life:wave";
const REACH = 16;
/** It keeps this far away. */
const NEAR = 6;
const CHARGE_TICKS = 30, BETWEEN_TICKS = 6, REST_TICKS = 80;
const BALLS = 3;
/** Slower than those that players throw, so there is time to get out of their way. */
const BALL_SPEED = 0.9;
const SPREAD = 0.069;
/** Blocks per tick */
const SWIM = 0.17;
const INTERVAL = 10;

/** @param {Wave} wave @param {boolean} charged */
const setCharged = ({ entity }, charged) => entity.setProperty("quality_of_life:charged", charged);

/** @param {Wave} wave */
function rest(wave) {
    wave.step = 0;
    wave.time = REST_TICKS;
    setCharged(wave, false);
}

keep(TYPE, (entity) => {
    entity.setProperty("quality_of_life:charged", false);
    return /** @type {Wave} */ ({ entity, eye: 1.5, age: 0, unseen: 0, step: 0, time: BETWEEN_TICKS, near: false });
}, (wave) => {
    const { entity, target } = wave;
    if (isStunned(entity)) return;
    // Like a fish, it jumps around until it is back in the water.
    if (!entity.isInWater && entity.isOnGround) entity.applyImpulse({ x: (Math.random() * 2 - 1) * 0.3, y: 0.4, z: (Math.random() * 2 - 1) * 0.3 });
    if (!target) {
        if (wave.step) setCharged(wave, false);
        wave.step = 0;
        wave.time = BETWEEN_TICKS;
        wave.near = false;
        return;
    }
    if (wave.age % INTERVAL === 1) wave.near = between(entity, target) < NEAR && canSee(wave, target);
    if (wave.near && entity.isInWater) {
        const away = normalize({ x: entity.location.x - target.location.x, y: entity.location.y - target.location.y, z: entity.location.z - target.location.z });
        entity.clearVelocity();
        entity.applyImpulse({ x: away.x * SWIM, y: away.y * SWIM, z: away.z * SWIM });
    }
    if (--wave.time > 0) return;
    if (entity.isInWater && between(entity, target) <= REACH && canSee(wave, target)) next(wave, target);
    else if (wave.step) rest(wave);
}, (player) => player.isInWater);

/** @param {Wave} wave @param {Entity} target */
function next(wave, target) {
    const { entity } = wave;
    wave.step++;
    if (wave.step === 1) {
        wave.time = CHARGE_TICKS;
        setCharged(wave, true);
        playSound(entity.dimension, "quality_of_life.wave.charge", entity.location);
    } else if (wave.step <= BALLS + 1) {
        wave.time = BETWEEN_TICKS;
        shoot(wave, target);
    } else rest(wave);
}

/** @param {Wave} wave @param {Entity} target */
function shoot({ entity, eye }, target) {
    const from = { x: entity.location.x, y: entity.location.y + eye - 0.1, z: entity.location.z }, to = target.getAABB().center;
    const way = normalize({ x: to.x - from.x, y: to.y - from.y, z: to.z - from.z });
    const aside = () => (Math.random() - Math.random()) * SPREAD;
    shootBall(entity, target, from, { x: (way.x + aside()) * BALL_SPEED, y: (way.y + aside()) * BALL_SPEED, z: (way.z + aside()) * BALL_SPEED });
    playSound(entity.dimension, "quality_of_life.wave.shoot", entity.location, { pitch: 0.9 + 0.2 * Math.random() });
}
