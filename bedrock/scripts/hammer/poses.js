// How a player moves with the hammer. gen/hammer_poses.py makes the animations.
/** @param {import("@minecraft/server").Player} player @param {"slam" | "wait" | "gather" | "shoot" | "leap" | "throw" | "rest"} pose "rest" ends all others */
export const play = (player, pose) => player.playAnimation(`animation.quality_of_life.hammer.${pose}`, { controller: "quality_of_life.hammer", blendOutTime: 0.1 });
