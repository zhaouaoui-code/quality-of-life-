import { ItemStack, world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { add, floor, key, length, normalize, times } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{from: Vector3, to: Vector3}} Box */

const GLASS = /^minecraft:(glass|glass_pane|tinted_glass|[a-z_]+_stained_glass|[a-z_]+_stained_glass_pane)$/;
/** What each kind of vine leaves, as if somebody had used shears. @type {Record<string, string | undefined>} */
const VINES = {
    "minecraft:vine": "minecraft:vine", "minecraft:weeping_vines": "minecraft:weeping_vines", "minecraft:cave_vines": undefined,
    "minecraft:cave_vines_body_with_berries": "minecraft:glow_berries", "minecraft:cave_vines_head_with_berries": "minecraft:glow_berries",
};
/** It takes another throw to cut off more than this. */
const LONGEST_STRAND = 32;
/** From the middle of a shuriken to its edge. */
const HALF_WIDTH = 0.25;

/** Whether the one who threw it may change blocks. @param {Player | undefined} thrower @param {boolean} known whether somebody threw it, even if gone by now */
export function mayChange(thrower, known) {
    if (!world.gameRules.projectilesCanBreakBlocks) return false;
    return thrower ? mayBuild(thrower) : !known && world.gameRules.mobGriefing;
}

/** Breaks the first thing in the way if it is glass. @param {Dimension} dimension @param {Vector3} from @param {Vector3} way how far to look @returns {boolean} */
export function breakGlass(dimension, from, way) {
    const hit = firstBlock(dimension, from, way);
    if (!hit || !GLASS.test(hit.block.typeId)) return false;
    const { x, y, z } = hit.block.location;
    dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
    return true;
}

/** @param {Dimension} dimension @param {Vector3} from @param {Vector3} way */
function firstBlock(dimension, from, way) {
    try {
        return dimension.getBlockFromRay(from, normalize(way), { maxDistance: length(way), includePassableBlocks: false, includeLiquidBlocks: false });
    } catch {
        return undefined;
    }
}

/** Nothing bumps into vines, so a shuriken has to look for them on its way. @param {Dimension} dimension @param {Vector3} from @param {Vector3} way @param {Player | undefined} thrower */
export function cutVines(dimension, from, way, thrower) {
    const hit = firstBlock(dimension, from, way);
    const end = hit ? add(hit.block.location, hit.faceLocation) : add(from, way);
    const distance = Math.hypot(end.x - from.x, end.y - from.y, end.z - from.z);
    const seen = new Set();
    for (let done = 0; done <= distance; done += 0.125) {
        const place = floor(add(from, times(normalize(way), done)));
        if (seen.has(key(place))) continue;
        seen.add(key(place));
        const block = blockAt(dimension, place);
        if (block && block.typeId in VINES && touches(block, from, end)) cut(block, thrower);
    }
}

/** Vines are only a thin sheet on one side of their block, or on several. @param {Block} block @param {Vector3} from @param {Vector3} to */
function touches(block, from, to) {
    if (block.typeId !== "minecraft:vine") return true;
    const bits = Number(block.permutation.getState("vine_direction_bits"));
    const thick = 1 / 16;
    /** @type {[number, Box][]} */
    const sheets = [
        [1, { from: { x: 0, y: 0, z: 1 - thick }, to: { x: 1, y: 1, z: 1 } }], [2, { from: { x: 0, y: 0, z: 0 }, to: { x: thick, y: 1, z: 1 } }],
        [4, { from: { x: 0, y: 0, z: 0 }, to: { x: 1, y: 1, z: thick } }], [8, { from: { x: 1 - thick, y: 0, z: 0 }, to: { x: 1, y: 1, z: 1 } }],
    ];
    return bits === 0 || sheets.some(([bit, sheet]) => (bits & bit) !== 0 && crosses({ from: add(block.location, sheet.from), to: add(block.location, sheet.to) }, from, to));
}

/** Whether a way goes through a box, as wide as a shuriken is. @param {Box} box @param {Vector3} from @param {Vector3} to */
function crosses(box, from, to) {
    let first = 0;
    let last = 1;
    for (const axis of /** @type {("x" | "y" | "z")[]} */ (["x", "y", "z"])) {
        const way = to[axis] - from[axis];
        const near = box.from[axis] - HALF_WIDTH - from[axis];
        const far = box.to[axis] + HALF_WIDTH - from[axis];
        if (Math.abs(way) < 1e-9) {
            if (near > 0 || far < 0) return false;
            continue;
        }
        first = Math.max(first, Math.min(near / way, far / way));
        last = Math.min(last, Math.max(near / way, far / way));
    }
    return first <= last;
}

/** Cuts off the vine at this place and all that hangs below it. @param {Block} block @param {Player | undefined} thrower */
function cut(block, thrower) {
    /** @type {Block[]} */
    const strand = [];
    for (let i = 0; i < LONGEST_STRAND; i++) {
        const part = blockAt(block.dimension, { ...block.location, y: block.location.y - i });
        if (!part || !(part.typeId in VINES)) break;
        strand.push(part);
    }
    // whoever throws one while climbing should not fall
    if (thrower?.isValid && thrower.isClimbing && !thrower.isOnGround && strand.some((part) => holds(part, thrower))) return;
    // from below, because without the upper ones the lower ones disappear and leave nothing
    for (const part of strand.reverse()) {
        const left = VINES[part.typeId];
        part.setType("minecraft:air");
        if (left) part.dimension.spawnItem(new ItemStack(left), { x: part.location.x + 0.5, y: part.location.y + 0.5, z: part.location.z + 0.5 });
        part.dimension.playSound(part.typeId === "minecraft:vine" ? "dig.vines" : "dig.roots", part.location);
    }
}

/** A burning shuriken lights TNT and candles by itself, but no campfires. @param {Block} block */
export function lightCampfire(block) {
    if (/^minecraft:(soul_)?campfire$/.test(block.typeId) && !block.isWaterlogged) block.setPermutation(block.permutation.withState("extinguished", false));
}

/** @param {Block} part @param {Player} thrower */
function holds(part, thrower) {
    const { x, y, z } = part.location;
    const feet = thrower.location;
    return feet.x + 0.3 > x && feet.x - 0.3 < x + 1 && feet.z + 0.3 > z && feet.z - 0.3 < z + 1 && feet.y < y + 1 && feet.y + 1.8 > y;
}
