// A lightning ball calls down lightning where it lands, whatever the weather is like.
import { world } from "@minecraft/server";
import { blockAt, placeOfHit } from "../lib/places.js";
import { add, distance, floor, middle, SIDES } from "../lib/vectors.js";
import { BATTERY, COIL, isReceiver, isRod, WIRE } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Dimension} Dimension */
/** @typedef {import("./parts.js").Vector3} Vector3 */

const BALL = "quality_of_life:lightning_ball";
/** Lightning rods are thin and hard to hit, so they catch what comes down this many blocks away. */
const ROD_REACH = 2;

/** @param {Block | undefined} block */
const takesLightning = (block) => block !== undefined && ([COIL, BATTERY, WIRE].includes(block.typeId) || isReceiver(block));

/** The nearest lightning rod, if there is one. @param {Dimension} dimension @param {Vector3} landed */
function findRod(dimension, landed) {
    const { x, y, z } = floor(landed);
    let best, nearest = Infinity;
    for (let dx = -ROD_REACH; dx <= ROD_REACH; dx++) {
        for (let dy = -ROD_REACH; dy <= ROD_REACH; dy++) {
            for (let dz = -ROD_REACH; dz <= ROD_REACH; dz++) {
                const block = blockAt(dimension, { x: x + dx, y: y + dy, z: z + dz });
                if (!block || !isRod(block.typeId)) continue;
                const away = distance(middle(block.location), landed);
                if (away < nearest) {
                    best = block;
                    nearest = away;
                }
            }
        }
    }
    return best;
}

/** Lightning strikes the block right below where it stands, so it has to stand exactly on top of this one. @param {Block} block @returns {Vector3} */
function topOf(block) {
    const { x, y, z } = block.location;
    if (block.typeId === WIRE) return { x: x + 0.5, y: y + 0.1, z: z + 0.5 };
    const hit = block.dimension.getBlockFromRay({ x: x + 0.5, y: y + 1.01, z: z + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includeTypes: [block.typeId], includePassableBlocks: false });
    const height = hit?.face === "Up" && hit.block.y === y ? hit.faceLocation.y : 1;
    return { x: x + 0.5, y: y + (height > 0 && height < 1 ? height : 1), z: z + 0.5 };
}

/** @param {Dimension} dimension @param {Vector3} at */
const callDown = (dimension, at) => void dimension.spawnEntity("minecraft:lightning_bolt", at);

world.afterEvents.projectileHitBlock.subscribe((event) => {
    const { dimension, location, projectile } = event;
    if (!projectile.isValid || projectile.typeId !== BALL) return;
    projectile.remove();
    const { block: landed, face } = event.getBlockHit();
    // At the edge of what is loaded
    if (!landed.isValid) return;
    // Balls fly right through a wire, and hit what is behind it
    const inFront = blockAt(dimension, add(landed.location, SIDES[/** @type {keyof typeof SIDES} */ (face.toLowerCase())]));
    if (takesLightning(landed) || isRod(landed.typeId)) callDown(dimension, topOf(landed));
    else if (inFront && takesLightning(inFront)) callDown(dimension, topOf(inFront));
    else callDown(dimension, topOf(findRod(dimension, location) ?? landed));
});
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const { dimension, projectile } = event;
    if (!projectile.isValid || projectile.typeId !== BALL) return;
    projectile.remove();
    const location = placeOfHit(event), rod = findRod(dimension, location), struck = event.getEntityHit()?.entity;
    callDown(dimension, rod ? topOf(rod) : struck?.isValid ? struck.location : location);
});
