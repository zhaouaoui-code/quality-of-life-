import { ButtonState, InputButton, system } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */

/** What is added to the fall in water each time, in blocks per tick. Together with the water it makes players sink four times as fast as usual. */
const SINKING = 0.03;
const SINKS_EVERY = 2;
/** The speed under water that is as fast as the speed on land, as a part of it: for walking on the ground, and for swimming. */
const WALKING = 0.44;
const SWIMMING = 0.248;
const GOLDFISH = 1.5;
/** Kept on players as long as their speed under water is not the normal one, because the game saves it. */
const CHANGED = "quality_of_life:swims_faster";

/** Called every tick for those who have armor with the alloy of the sea and are in water. @param {Player} player @param {boolean} goldfish */
export function swim(player, goldfish) {
    const onLand = player.getComponent("minecraft:movement")?.currentValue ?? 0.1;
    const speed = onLand * (player.isSwimming ? SWIMMING : WALKING) * (goldfish ? GOLDFISH : 1);
    const movement = player.getComponent("minecraft:underwater_movement");
    if (movement && Math.abs(movement.currentValue - speed) > 1e-5) {
        movement.setCurrentValue(speed);
        player.setDynamicProperty(CHANGED, true);
    }
    if (system.currentTick % SINKS_EVERY === 0 && sinks(player)) player.applyImpulse({ x: 0, y: -SINKING, z: 0 });
}

/** Holding jump swims up at the normal speed. @param {Player} player */
const sinks = (player) => !player.isOnGround && !player.isSwimming && !player.isFlying && !player.hasComponent("minecraft:riding")
    && player.inputInfo.getButtonState(InputButton.Jump) !== ButtonState.Pressed;

/** @param {Player} player */
export function stopSwimming(player) {
    if (!player.getDynamicProperty(CHANGED)) return;
    player.setDynamicProperty(CHANGED, undefined);
    player.getComponent("minecraft:underwater_movement")?.resetToDefaultValue();
}
