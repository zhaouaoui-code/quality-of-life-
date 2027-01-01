import { MolangVariableMap } from "@minecraft/server";
import { playSound, showParticle } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** Shows particles that need to know some numbers. @param {Dimension} dimension @param {string} particle @param {Vector3} at @param {Record<string, number>} numbers */
export function show(dimension, particle, at, numbers) {
    const variables = new MolangVariableMap();
    for (const [name, number] of Object.entries(numbers)) variables.setFloat(`variable.${name}`, number);
    showParticle(dimension, `quality_of_life:${particle}`, at, variables);
}

/** Electric sparks. @param {Dimension} dimension @param {Vector3} at @param {number} count @param {number} spread how far they are from there at most @param {number} [rise] the same up and down */
export const sparks = (dimension, at, count, spread, rise = spread) => show(dimension, "sparks", at, { count, spread, rise });

/** @param {Dimension} dimension @param {Vector3} at @param {number} volume */
export const playCrackle = (dimension, at, volume) => playSound(dimension, "firework.twinkle", at, { volume, pitch: 1.5 + Math.random() * 0.4 });

/** A crackle and a few sparks in a block. @param {Dimension} dimension @param {Vector3} block */
export function crackle(dimension, block) {
    const at = { x: block.x + 0.5, y: block.y + 0.5, z: block.z + 0.5 };
    sparks(dimension, at, 12, 0.5);
    playCrackle(dimension, at, 0.8);
}
