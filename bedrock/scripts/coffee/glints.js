// Whoever holds a pan sees small glints on the rivers where there is something to pan for.
import { MolangVariableMap } from "@minecraft/server";
import { mayBuild, worn } from "../lib/items.js";
import { depositNear } from "./deposits.js";
import { IRON, isPan } from "./metal.js";
import { LEVEL, isSurface } from "./rivers.js";
import { scoopsLeft } from "./stretches.js";

/** @typedef {import("@minecraft/server").Player} Player */

/** So far away, and so far to each side of where somebody looks, in radians. */
const NEAREST = 1.5, FURTHEST = 16, BESIDE = Math.PI / 3;
/** How often there can be one for everybody, in ticks, and how many places are looked at to find some water for it. */
export const GLINT_EVERY = 12;
const TRIES = 5;
/** Water is looked for from so high above the feet, and so far down. */
const ABOVE = 3, DOWN = 16;
const GOLD_COLOR = { red: 1, green: 0.84, blue: 0.35 }, SILVER = { red: 0.88, green: 0.93, blue: 1 };

/** A place on a river nearby, if something is left there. @param {Player} player @returns {{at: import("@minecraft/server").Vector3, isIron: boolean} | undefined} */
export function findGlint(player) {
    if (!isPan(worn(player)?.typeId) || !mayBuild(player)) return undefined;
    const { dimension, location: { x, y, z } } = player, view = player.getViewDirection(), ahead = Math.atan2(view.z, view.x);
    for (let i = 0; i < TRIES; i++) {
        const way = ahead + (Math.random() * 2 - 1) * BESIDE, far = NEAREST + Math.random() * (FURTHEST - NEAREST), at = { x: x + Math.cos(way) * far, y: y + ABOVE, z: z + Math.sin(way) * far };
        let block;
        try {
            block = dimension.getBlockBelow(at, { maxDistance: DOWN, includeLiquidBlocks: true, includePassableBlocks: true });
        } catch { /* nothing is loaded there */ }
        if (!block || !isSurface(block)) continue;
        const deposit = depositNear(block);
        return deposit && scoopsLeft(block) ? { at: { ...at, y: block.y + LEVEL + 0.03 }, isIron: deposit.nugget === IRON } : undefined;
    }
    return undefined;
}
/** Nobody else sees it. @param {Player} player */
export function glint(player) {
    const found = findGlint(player);
    if (!found) return;
    const variables = new MolangVariableMap();
    variables.setColorRGB("variable.color", found.isIron ? SILVER : GOLD_COLOR);
    player.spawnParticle("quality_of_life:river_glint", found.at, variables);
}
