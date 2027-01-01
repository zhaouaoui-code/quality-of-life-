// What everybody sees and hears of a one-two: the path of each katana around the player.
import { MolangVariableMap } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";

/** How far below the eyes the path has its middle, in blocks, and how much it goes up to where the player looks, in degrees. So that player sees all of it and not just its edge. */
const BELOW = 0.8, RISE = 30;
/** How far it is from that middle to the middle of the picture, in blocks. */
const AHEAD = 0.9;
/** The picture knows where ahead is from where it goes up, so it is never quite level. */
const LEAST = 1;
/** How much higher each half of a one-two sounds than the one before. */
const HIGHER = 0.1;

/** @param {import("@minecraft/server").Player} player @param {number} half from 1 to 4. The first one of each one-two comes from the right, and the other one from the left */
export function slash(player, half) {
    const { x, y, z } = player.getHeadLocation(), look = player.getRotation(), angle = RISE - look.x;
    const pitch = look.x * Math.PI / 180, yaw = look.y * Math.PI / 180, slope = (Math.abs(angle) < LEAST ? LEAST : angle) * Math.PI / 180;
    const ahead = AHEAD * Math.cos(slope) - BELOW * Math.sin(pitch), up = AHEAD * Math.sin(slope) - BELOW * Math.cos(pitch), variables = new MolangVariableMap();
    variables.setFloat("variable.from_left", half % 2 ? 0 : 1);
    variables.setFloat("variable.downwards", slope < 0 ? 1 : 0);
    variables.setVector3("variable.face", { x: Math.sin(yaw) * Math.sin(slope), y: Math.cos(slope), z: -Math.cos(yaw) * Math.sin(slope) });
    showParticle(player.dimension, "quality_of_life:katana_slash", { x: x - Math.sin(yaw) * ahead, y: y + up, z: z + Math.cos(yaw) * ahead }, variables);
    playSound(player.dimension, "item.spear.attack_miss", player.location, { pitch: 1 + HIGHER * half });
}
