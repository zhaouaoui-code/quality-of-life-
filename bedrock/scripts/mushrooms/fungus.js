// The giant crimson fungus that grows from a small one in the Java game, block by block the same.
import { blockAt } from "../lib/places.js";
import { isReplaceable } from "./ground.js";
import { between, moved, under } from "./trees.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./plants.js").Plan} Plan */

const STEM = "minecraft:crimson_stem";
const HAT = "minecraft:nether_wart_block";
const LIGHT = "minecraft:shroomlight";
const VINES = "minecraft:weeping_vines";

/** Plans it, or returns false if its stem has no room. @param {Plan} plan */
export function planFungus(plan) {
    const { foot } = plan;
    const height = between(4, 13) * (under(12) ? 1 : 2);
    // The middle of the hat is on top of the stem. It doesn't grow through a tree.
    for (let y = 0; y <= height; y++) if (!plan.isFree(moved(foot, 0, y)) || plan.typeAt(moved(foot, 0, y)).endsWith("_leaves")) return false;
    for (let y = 0; y < height; y++) plan.put(moved(foot, 0, y), STEM, { pillar_axis: "y" });
    hat(plan, height);
    return true;
}

/** @param {Plan} plan @param {number} height */
function hat(plan, height) {
    const depth = Math.min(under(1 + Math.floor(height / 3)) + 5, height);
    const low = height - depth;
    for (let y = low; y <= height; y++) {
        const radius = depth > 8 && y < low + 4 ? 3 : y < height - under(3) ? 2 : 1;
        for (let x = -radius; x <= radius; x++) {
            for (let z = -radius; z <= radius; z++) {
                const place = moved(plan.foot, x, y, z);
                if (!canReplace(plan, place)) continue;
                const edgeX = Math.abs(x) === radius;
                const edgeZ = Math.abs(z) === radius;
                const isInside = !edgeX && !edgeZ && y !== height;
                if (y < low + 3) {
                    if (!isInside) drop(plan, place);
                } else if (isInside) part(plan, place, 0.1, 0.2, 0.1);
                else if (edgeX && edgeZ) part(plan, place, 0.01, 0.7, 0.083);
                else part(plan, place, 0.0005, 0.98, 0.07);
            }
        }
    }
}

/** @param {Plan} plan @param {Vector3} place */
function canReplace(plan, place) {
    if (plan.parts.has(`${place.x},${place.y},${place.z}`)) return false;
    const block = blockAt(plan.dimension, place);
    return block !== undefined && (isReplaceable(block) || block.typeId.endsWith("water"));
}

/** The hanging edge of the hat. @param {Plan} plan @param {Vector3} place */
function drop(plan, place) {
    if (plan.typeAt(moved(place, 0, -1)) === HAT) plan.put(place, HAT);
    else if (Math.random() < 0.15) {
        plan.put(place, HAT);
        if (!under(11)) vines(plan, place);
    }
}

/** @param {Plan} plan @param {Vector3} place @param {number} light how often it is a light @param {number} full how often it is there at all @param {number} vine how often a vine hangs on it */
function part(plan, place, light, full, vine) {
    if (Math.random() < light) plan.put(place, LIGHT);
    else if (Math.random() < full) {
        plan.put(place, HAT);
        if (Math.random() < vine) vines(plan, place);
    }
}

/** @param {Plan} plan @param {Vector3} place */
function vines(plan, place) {
    const length = between(1, 5) * (under(7) ? 1 : 2);
    for (let down = 1; down <= length + 1; down++) {
        const at = moved(place, 0, -down);
        if (plan.typeAt(at) !== "minecraft:air") return;
        // old ones like these hardly grow any more
        plan.put(at, VINES, { weeping_vines_age: between(23, 25) }, false);
    }
}
