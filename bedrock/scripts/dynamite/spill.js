// What an explosive leaves behind, after the explosion, so that it also gets into the crater.
import { MolangVariableMap } from "@minecraft/server";
import { blockAt, playSound, sees, showParticle } from "../lib/places.js";
import { add, floor, middle } from "../lib/vectors.js";
import { release } from "./clouds.js";
import { isFire, isReplaceable, isSturdy, isWet } from "./matter.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./kinds.js").Filling} Filling */

// Flames can land on ledges, and fall into the crater or further
const HIGHEST = 3;
const DEEPEST = 6;
const WHOLE = { reach: 6, patches: 12, radius: 6, duration: 400, splinters: 60 };
const STICK = { reach: 3.5, patches: 4, radius: 3.5, duration: 200, splinters: 20 };

/** @param {Dimension} dimension @param {Vector3} center @param {Filling} filling @param {boolean} whole a whole block of TNT, and not only a stick */
export function spill(dimension, center, filling, whole) {
    const amount = whole ? WHOLE : STICK;
    if (filling === "iron") {
        const count = new MolangVariableMap();
        count.setFloat("variable.count", amount.splinters);
        showParticle(dimension, "quality_of_life:splinters", add(center, { x: 0, y: 0.3, z: 0 }), count);
    } else if (filling === "fire" || filling === "soul_fire") scatter(dimension, center, filling === "soul_fire", amount.reach, amount.patches);
    else if (filling === "smoke" || filling === "sulfur") release(dimension, center, filling, amount.radius, amount.duration);
}

/** Patches of fire in all directions, with gaps between them. Water stops them as it stops the blast. @param {Dimension} dimension @param {Vector3} center @param {boolean} soul @param {number} reach @param {number} patches */
function scatter(dimension, center, soul, reach, patches) {
    const here = blockAt(dimension, center);
    if (!here || isWet(here)) return;
    const burst = new MolangVariableMap();
    burst.setFloat("variable.count", patches * 6);
    burst.setFloat("variable.speed", reach * 0.03);
    showParticle(dimension, soul ? "quality_of_life:flames_soul_fire" : "quality_of_life:flames_fire", add(center, { x: 0, y: 0.5, z: 0 }), burst);
    playSound(dimension, "item.firecharge.use", center, { pitch: 0.8 + Math.random() * 0.3 });

    // A bit higher, or the smallest bump in the ground would stop them
    const higher = add(center, { x: 0, y: 1, z: 0 });
    const above = blockAt(dimension, higher);
    const start = above?.isAir ? higher : center;
    for (let i = 0; i < patches; i++) {
        const angle = ((i + Math.random()) / patches) * 2 * Math.PI;
        const away = reach * Math.sqrt(Math.random());
        const patch = floor(add(center, { x: Math.cos(angle) * away, y: 0, z: Math.sin(angle) * away }));
        for (let x = -1; x <= 1; x++) {
            for (let z = -1; z <= 1; z++) {
                const far = Math.abs(x) + Math.abs(z);
                if (Math.random() < (far === 0 ? 1 : far === 1 ? 0.35 : 0.1)) light(dimension, start, add(patch, { x, y: 0, z }), soul);
            }
        }
    }
}

/** @param {Dimension} dimension @param {Vector3} start @param {Vector3} column @param {boolean} soul */
function light(dimension, start, column, soul) {
    const block = findGround(dimension, column);
    // Not through walls, or a blast in one room would set the next one on fire
    if (!block || !sees(dimension, start, middle(block.location))) return;
    const below = block.below()?.typeId;
    if (soul) block.setType("quality_of_life:fading_soul_fire");
    else block.setType(below === "minecraft:soul_sand" || below === "minecraft:soul_soil" ? "minecraft:soul_fire" : "minecraft:fire");
}

/** The free spot on top of the ground nearest to this height. @param {Dimension} dimension @param {Vector3} column */
function findGround(dimension, column) {
    for (let step = 0; step <= DEEPEST; step++) {
        const lower = blockAt(dimension, add(column, { x: 0, y: -step, z: 0 }));
        if (lower && canBurn(lower)) return lower;
        const upper = step > 0 && step <= HIGHEST ? blockAt(dimension, add(column, { x: 0, y: step, z: 0 })) : undefined;
        if (upper && canBurn(upper)) return upper;
    }
    return undefined;
}

/** @param {import("@minecraft/server").Block} block */
function canBurn(block) {
    const below = isReplaceable(block) && !isFire(block) && !block.isWaterlogged ? blockAt(block.dimension, add(block.location, { x: 0, y: -1, z: 0 })) : undefined;
    return below !== undefined && isSturdy(below);
}
