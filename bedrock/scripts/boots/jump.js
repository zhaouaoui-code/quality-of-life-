// Two jumps on water, as if it was firm for a moment.
import { EquipmentSlot, InputPermissionCategory, system, world } from "@minecraft/server";
import { stopFall } from "../hammer/falls.js";
import { findCharged } from "../hammer/hand.js";
import { isLeaping } from "../hammer/leap.js";
import { isCreative, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { findSurface, isCloseAbove } from "./water.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector2} Vector2 */
/** @typedef {{player: Player, used: number, wet: number}} Tired used: how many jumps they have done. wet: for how many ticks they have been in water since the last one. */

export const BOOTS = "quality_of_life:purest_iron_boots";
const ARMOR = [EquipmentSlot.Head, EquipmentSlot.Chest, EquipmentSlot.Legs];
const JUMPS = 2;
/** How far below the feet the water can be, in blocks. */
const REACH = 8;
/** After so many ticks in water they can jump on it again. */
const REST = 60;
/** The speed of a jump of the game, in blocks per tick, and what each level of Jump Boost adds to it. */
const UP = 0.42, BOOST = 0.1;
/** Who rises with more than this part of it has just left the ground. */
const JUST_JUMPED = 0.7;
/** A jump that has just begun is not further away from the ground than its speed and this. */
const ROOM = 0.08;
/** Who is this close to the ground in water stands on it. */
const STANDS = 0.1;
/** Water slows down whoever is deeper in it than this. */
const SHALLOW = 0.4;
/** How much faster one gets in the direction that one steers, while running and otherwise. Who touches the water stops sprinting, but is still that fast. */
const RUN = 0.12, WALK = 0.05, RUNNING = 0.24;
/** What one piece of the netherite armor of the game takes from a push, and what the game adds to one upwards then. */
const HEAVY = 0.1, LIGHTER = 1.2;
/** How hungry a jump makes, while sprinting and otherwise. */
const SPRINT_COST = 0.2, COST = 0.05;
/** In creative mode two quick presses start or end flying. So many ticks can be between them. */
const QUICK = 10;

/** Who has jumped on water and hasn't got that back yet. @type {Map<string, Tired>} */
const tired = new Map();
/** When somebody pressed the button while flying. @type {Map<string, number>} */
const flew = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    tired.delete(playerId);
    flew.delete(playerId);
});

/** Somebody has pressed the button for jumping. @param {Player} player @param {Vector2} [steer] to the left and ahead */
export function press(player, steer = player.inputInfo.getMovementVector()) {
    if (worn(player, EquipmentSlot.Feet)?.typeId !== BOOTS) return;
    if (player.isFlying) flew.set(player.id, system.currentTick);
    const isClose = player.isOnGround || isCloseAbove(player, jumpSpeed(player) + ROOM);
    // Who has the head out of water two blocks deep is close to the ground too
    const floats = isClose && !player.isOnGround && player.isInWater && !isCloseAbove(player, STANDS);
    if (isClose && !floats) return jumpOff(player);
    if (!isFree(player)) return;
    if (!floats && !isCreative(player)) return tryJump(player, steer);
    // A tick later one can see whether they have jumped off the ground, or started flying
    if (!isCreative(player) || system.currentTick - (flew.get(player.id) ?? -Infinity) > QUICK) system.run(() => player.isValid && !player.isFlying && !rises(player) && tryJump(player, steer));
}

/** They can land and jump again before anybody has seen them on the ground. Then they get their jumps back too. @param {Player} player */
function jumpOff(player) {
    const { y } = player.location;
    if (tired.has(player.id)) system.runTimeout(() => player.isValid && player.location.y > y && tired.delete(player.id), 2);
}

/** Whether the button does nothing else for them. @param {Player} player */
function isFree(player) {
    if ((player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0 || player.getGameMode() === "Spectator") return false;
    if (player.isFlying || player.isGliding || player.isClimbing || player.isSleeping || player.hasComponent("minecraft:riding")) return false;
    const { inputPermissions: may } = player;
    if (!may.isPermissionCategoryEnabled(InputPermissionCategory.Movement) || !may.isPermissionCategoryEnabled(InputPermissionCategory.Jump)) return false;
    // The leap of Thor's Hammer. The same press may have begun it a moment ago, with the last charge
    if (isLeaping(player) || (player.isSneaking && findCharged(player))) return false;
    return (player.isInWater || !canGlide(player)) && !rises(player);
}

/** Whether they are jumping already. @param {Player} player */
const rises = (player) => player.getVelocity().y >= jumpSpeed(player) * JUST_JUMPED;

/** @param {Player} player */
function canGlide(player) {
    const chest = worn(player, EquipmentSlot.Chest), durability = chest?.typeId === "minecraft:elytra" ? chest.getComponent("minecraft:durability") : undefined;
    return durability !== undefined && durability.damage < durability.maxDurability - 1;
}

/** @param {Player} player */
function jumpSpeed(player) {
    const boost = player.getEffect("jump_boost");
    return UP + (boost ? (boost.amplifier + 1) * BOOST : 0);
}

/** How high somebody gets who starts with this speed so deep in the water. @param {number} speed @param {number} deep */
function heightOf(speed, deep) {
    let height = 0;
    while (speed > 0) {
        const isSlowed = deep - height > SHALLOW;
        height += speed;
        speed = isSlowed ? speed * 0.8 - 0.005 : (speed - 0.08) * 0.98;
    }
    return height;
}

/** Every jump begins at the surface. Who is deeper than that has to be faster to get as high. @param {number} speed @param {number} deep */
function speedFrom(speed, deep) {
    const height = heightOf(speed, 0) + deep;
    while (heightOf(speed, deep) < height) speed += 0.01;
    return speed;
}

/** @param {Player} player @param {Vector2} steer */
function tryJump(player, steer) {
    const surface = findSurface(player, REACH), used = (tired.get(player.id)?.used ?? 0) + 1;
    if (surface === undefined || used > JUMPS) return;
    tired.set(player.id, { player, used, wet: 0 });
    splash(player, surface, used);
    stopFall(player);
    move(player, steer, speedFrom(jumpSpeed(player), Math.max(surface - player.location.y, 0)));
    if (!isCreative(player)) exhaust(player);
}

/** They go on as fast as they are, and a little faster to where they steer. @param {Player} player @param {Vector2} steer @param {number} up */
function move(player, { x: left, y: ahead }, up) {
    const { x, z } = player.getVelocity(), way = player.getRotation().y * Math.PI / 180, steers = Math.hypot(left, ahead);
    const more = steers < 0.1 ? 0 : (player.isSprinting || Math.hypot(x, z) > RUNNING ? RUN : WALK) / steers;
    // The game gives 0.4 blocks per tick for each 1 of it
    const force = 0.4 * (1 - HEAVY * ARMOR.filter((slot) => worn(player, slot)?.typeId.startsWith("minecraft:netherite_")).length);
    // Otherwise a fall would take a part of it
    player.clearVelocity();
    player.applyKnockback({ x: (x + (left * Math.cos(way) - ahead * Math.sin(way)) * more) / force, z: (z + (left * Math.sin(way) + ahead * Math.cos(way)) * more) / force }, up / Math.min(force / 0.4 * LIGHTER, 1));
}

/** @param {Player} player */
function exhaust(player) {
    const exhaustion = player.getComponent("minecraft:player.exhaustion");
    exhaustion?.setCurrentValue(Math.min(exhaustion.currentValue + (player.isSprinting ? SPRINT_COST : COST), exhaustion.effectiveMax));
}

/** Everybody sees and hears how the water carries them. @param {Player} player @param {number} surface @param {number} used */
function splash({ dimension, location: feet }, surface, used) {
    const place = { ...feet, y: surface };
    showParticle(dimension, "quality_of_life:water_ring", place);
    if (feet.y - surface > 1) showParticle(dimension, "quality_of_life:water_step", feet);
    playSound(dimension, "entity.generic.splash", place, { volume: 0.5, pitch: used === 1 ? 1.2 : 1.5 });
}

every(1, () => {
    for (const [id, one] of tired) {
        const { player } = one;
        if (!player.isValid || player.isOnGround || player.isFlying || player.hasComponent("minecraft:riding") || (player.isInWater && ++one.wet >= REST)) tired.delete(id);
    }
});
