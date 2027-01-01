import { ButtonState, InputButton } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */

/** In blocks per tick, what is added to the fall of each tick in water. */
const SINKING = 0.045;
/** The speed under water that makes walking on the ground as fast as on land, and the one for swimming, which is faster than usual. */
const WALKING = 0.044;
const SWIMMING = 0.0286;
const GOLDFISH = 1.5;

/** Called every tick for those who have armor with the alloy of the sea and are in water. @param {Player} player @param {boolean} goldfish */
export function swim(player, goldfish) {
    const speed = (player.isSwimming ? SWIMMING : WALKING) * (goldfish ? GOLDFISH : 1);
    const movement = player.getComponent("minecraft:underwater_movement");
    if (movement && Math.abs(movement.currentValue - speed) > 1e-5) movement.setCurrentValue(speed);
    const rises = player.inputInfo.getButtonState(InputButton.Jump) === ButtonState.Pressed;
    if (!rises && !player.isOnGround && !player.isSwimming && !player.isFlying && !player.getComponent("minecraft:riding")) player.applyImpulse({ x: 0, y: -SINKING, z: 0 });
}

/** @param {Player} player */
export const stopSwimming = (player) => player.getComponent("minecraft:underwater_movement")?.resetToDefaultValue();
