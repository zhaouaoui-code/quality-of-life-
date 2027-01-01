// Two jumps on water, as if it was firm for a moment.
import { EquipmentSlot, InputPermissionCategory, system, world } from "@minecraft/server";
import { stopFall } from "../hammer/falls.js";
import { findCharged } from "../hammer/hand.js";
import { isCreative, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { findSurface, isNearGround } from "./water.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector2} Vector2 */
/** @typedef {{player: Player, used: number, wet: number}} Tired used: how many jumps they have done. wet: for how many ticks they have been in water since the last one. */

export const BOOTS = "quality_of_life:purest_iron_boots";
const JUMPS = 2;
/** How far below the feet the water can be, in blocks. */
const REACH = 8;
/** After so many ticks in water they can jump on it again. */
const REST = 60;
/** The speed of a jump of the game, in blocks per tick, and what each level of Jump Boost adds to it. */
const UP = 0.42, BOOST = 0.1;
/** Who rises with more than this part of it has just left the ground. */
const JUST_JUMPED = 0.7;
/** Who swims needs a little more to get out of the water. */
const OUT_OF_WATER = 0.1;
/** How much faster one gets in the direction that one steers, while sprinting and otherwise. */
const SPRINT = 0.1, WALK = 0.05;
/** How hungry a jump makes, while sprinting and otherwise. */
const SPRINT_COST = 0.2, COST = 0.05;
/** In creative mode two quick presses start or end flying. The game needs a moment for that, and so many ticks can be between them. */
const SWITCHES = 2, QUICK = 10;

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
    if (isNearGround(player)) return void tired.delete(player.id);
    if (!isFree(player)) return;
    if (!isCreative(player)) return tryJump(player, steer);
    if (system.currentTick - (flew.get(player.id) ?? -Infinity) > QUICK) system.runTimeout(() => player.isValid && !player.isFlying && tryJump(player, steer), SWITCHES);
}

/** Whether the button does nothing else for them. @param {Player} player */
function isFree(player) {
    if ((player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0 || player.getGameMode() === "Spectator") return false;
    if (player.isFlying || player.isGliding || player.isClimbing || player.isSleeping || player.hasComponent("minecraft:riding")) return false;
    const { inputPermissions: may } = player;
    if (!may.isPermissionCategoryEnabled(InputPermissionCategory.Movement) || !may.isPermissionCategoryEnabled(InputPermissionCategory.Jump)) return false;
    // The leap of Thor's Hammer
    if (player.isSneaking && findCharged(player)) return false;
    return (player.isInWater || !canGlide(player)) && player.getVelocity().y < jumpSpeed(player) * JUST_JUMPED;
}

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

/** @param {Player} player @param {Vector2} steer */
function tryJump(player, steer) {
    const surface = findSurface(player, REACH);
    const used = (tired.get(player.id)?.used ?? 0) + 1;
    if (surface === undefined || used > JUMPS) return;
    tired.set(player.id, { player, used, wet: 0 });
    const { x, z } = push(player, steer);
    splash(player, surface, used);
    stopFall(player);
    // Otherwise a fall would take a part of it
    player.clearVelocity();
    // The game gives 0.4 blocks per tick for each 1 of it
    player.applyKnockback({ x: x / 0.4, z: z / 0.4 }, jumpSpeed(player) + (player.isInWater ? OUT_OF_WATER : 0));
    if (!isCreative(player)) exhaust(player);
}

/** How fast they go on: as fast as they are, and a little faster to where they steer. @param {Player} player @param {Vector2} steer */
function push(player, { x: left, y: ahead }) {
    const { x, z } = player.getVelocity();
    const far = Math.hypot(left, ahead), way = player.getRotation().y * Math.PI / 180;
    if (far < 0.1) return { x, z };
    const more = (player.isSprinting ? SPRINT : WALK) / far;
    return { x: x + (left * Math.cos(way) - ahead * Math.sin(way)) * more, z: z + (left * Math.sin(way) + ahead * Math.cos(way)) * more };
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
    playSound(dimension, "entity.generic.splash", place, { volume: 0.5, pitch: used === 1 ? 1.1 : 1.4 });
}

every(1, () => {
    for (const [id, one] of tired) {
        const { player } = one;
        if (!player.isValid || player.isOnGround || player.isFlying || player.hasComponent("minecraft:riding") || (player.isInWater && ++one.wet >= REST)) tired.delete(id);
    }
});
