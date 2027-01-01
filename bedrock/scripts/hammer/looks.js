// Lightning that comes out of the hammer, and the dust that it throws up.
import { MolangVariableMap } from "@minecraft/server";
import { blockAt, showParticle } from "../lib/places.js";
import { add, length, minus, times } from "../lib/vectors.js";
import { dustOf } from "../elementals/quake.js";
import { show } from "../lightning/looks.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How long the pieces of a bolt are, in blocks. */
const PIECE = 5;
/** How far it is off the straight line. */
const SWAY = 0.35;
/** The farther away it is from the hammer, the thicker, or nobody could see where it hits. */
const THICKNESS = 0.09, THICKER_PER_BLOCK = 0.0025, JUMP_THICKNESS = 0.045;
/** The bolt fills only a small part of its picture. */
const PICTURE = 6.94;
const RAYS = 11, RING = 16;

const noise = () => Math.random() * 2 - 1;

/** @param {Dimension} dimension @param {string} particle @param {Vector3} from @param {Vector3} to @param {number} wide */
function piece(dimension, particle, from, to, wide) {
    const way = minus(to, from), far = length(way);
    if (far > 0.01) show(dimension, particle, times(add(from, to), 0.5), { x: way.x / far, y: way.y / far, z: way.z / far, long: far / 2, wide });
}

/** Lightning from the hammer to somewhere else. @param {Dimension} dimension @param {Vector3} from @param {Vector3} to */
export function showBolt(dimension, from, to) {
    const way = minus(to, from), far = length(way), pieces = Math.max(Math.round(far / PIECE), 1);
    let start = from;
    for (let i = 1; i <= pieces; i++) {
        const end = add(from, times(way, i / pieces));
        // Close to the hammer it stays in front of the hand
        const sway = i < pieces ? SWAY * Math.min(i / 3, 1) : 0;
        const next = add(end, { x: sway * noise(), y: sway * noise(), z: sway * noise() });
        piece(dimension, "hammer_bolt", start, next, (THICKNESS + THICKER_PER_BLOCK * far * i / pieces) * PICTURE);
        start = next;
    }
}

/** Lightning that jumps from one to the other. @param {Dimension} dimension @param {Vector3} from @param {Vector3} to @param {number} far how far away the hammer is */
export const showJump = (dimension, from, to, far) => piece(dimension, "hammer_arc", from, to, Math.max(length(minus(to, from)) * 0.2, (JUMP_THICKNESS + THICKER_PER_BLOCK * far / 2) * PICTURE));

/** Lightning that runs over the ground. @param {Dimension} dimension @param {Vector3} center */
export function showSlam(dimension, center) {
    const turn = Math.random() * 2 * Math.PI;
    for (let i = 0; i < RAYS; i++) {
        const way = turn + (i + 0.35 * noise()) / RAYS * 2 * Math.PI, bend = way + 0.25 * noise();
        const ray = { c: Math.cos(way), s: Math.sin(way), bc: Math.cos(bend), bs: Math.sin(bend), h: 0.2 + 0.12 * noise(), far: 0.85 + 0.15 * noise() };
        show(dimension, "slam_ray_near", center, ray);
        show(dimension, "slam_ray_far", center, ray);
    }
    for (let i = 0; i < RING; i++) {
        const way = (i + 0.5) / RING * 2 * Math.PI;
        show(dimension, "slam_ring", center, { c: Math.cos(way), s: Math.sin(way) });
    }
}

/** What a smash throws up, in the color of the ground. @param {Dimension} dimension @param {Vector3} center @param {number} count @param {number} radius of the circle that it comes from, or 0 for the middle */
export function throwDust(dimension, center, count, radius) {
    const ground = blockAt(dimension, { x: center.x, y: center.y - 0.2, z: center.z });
    if (!ground || ground.isAir) return;
    const [red, green, blue] = dustOf(ground.typeId), variables = new MolangVariableMap();
    variables.setColorRGB("variable.color", { red, green, blue });
    variables.setFloat("variable.count", count);
    variables.setFloat("variable.radius", radius);
    showParticle(dimension, "quality_of_life:slam_dust", center, variables);
}
