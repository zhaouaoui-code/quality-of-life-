// Sticks of dynamite and bombs: throwing them, and what happens where they land.
import { ItemStack, system, world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { blockAt, placeOfHit, playSound, tntExplodes } from "../lib/places.js";
import { add, middle, times } from "../lib/vectors.js";
import { explode, mayExplode } from "./blast.js";
import { release } from "./clouds.js";
import { BOMBS, STICKS } from "./kinds.js";
import { resistanceOf } from "./matter.js";
import { digs, spares } from "./mining.js";
import { sayDisabled } from "./rules.js";
import { spill } from "./spill.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** Small, because TNT has 4. A direct hit takes up to 9 hearts without armor. */
const POWER = 1.25;
/** Stone is so soft for mining sticks that they break about 3 times as much of it. */
const MINING = 0.3;
/** From the block it hit, which would shield those around it. */
const AWAY = 0.1;
/** Blocks weaker than this, like ladders and carpets, hardly shield what is behind them. */
const SHIELDING = 0.5;

world.beforeEvents.itemUse.subscribe((event) => {
    if (!STICKS.has(event.itemStack.typeId)) return;
    const allowed = tntExplodes();
    if (!allowed) sayDisabled(event.source);
    if (!allowed || !mayBuild(event.source)) event.cancel = true;
});

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid) return;
    const stick = STICKS.has(entity.typeId);
    if (!stick && !BOMBS.has(entity.typeId)) return;
    playSound(entity.dimension, "entity.snowball.throw", entity.location, { volume: 0.5, pitch: 0.4 / (Math.random() * 0.4 + 0.8) });
    if (stick) playSound(entity.dimension, "random.fuse", entity.location, { volume: 0.7, pitch: 1.3 });
});

world.afterEvents.projectileHitBlock.subscribe((event) => {
    const type = event.projectile.typeId;
    if (!STICKS.has(type) && !BOMBS.has(type)) return;
    const { block, face } = event.getBlockHit();
    const side = SIDES[face];
    let spot = add(event.location, times(side, AWAY));
    if (STICKS.has(type)) spot = inFrontOf(block, side, spot);
    land(event.dimension, spot, type, event.projectile);
});
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const type = event.projectile.typeId;
    if (STICKS.has(type) || BOMBS.has(type)) land(event.dimension, placeOfHit(event), type, event.projectile);
});

/** @type {Record<import("@minecraft/server").Direction, Vector3>} */
const SIDES = {
    Up: { x: 0, y: 1, z: 0 }, Down: { x: 0, y: -1, z: 0 }, North: { x: 0, y: 0, z: -1 }, South: { x: 0, y: 0, z: 1 }, East: { x: 1, y: 0, z: 0 }, West: { x: -1, y: 0, z: 0 },
};

/** Explosions treat slabs, stairs and fences like full blocks, so the spot should be outside of the whole block. @param {import("@minecraft/server").Block} block @param {Vector3} side @param {Vector3} spot */
function inFrontOf(block, side, spot) {
    const own = block.location;
    const inside = Math.floor(spot.x) === own.x && Math.floor(spot.y) === own.y && Math.floor(spot.z) === own.z;
    if (!inside || (resistanceOf(block) ?? 0) < SHIELDING) return spot;
    const next = blockAt(block.dimension, add(own, side));
    if (!next?.isAir) return spot;
    const outside = add(middle(own), times(side, 0.5 + AWAY));
    return { x: side.x ? outside.x : spot.x, y: side.y ? outside.y : spot.y, z: side.z ? outside.z : spot.z };
}

/** @param {Dimension} dimension @param {Vector3} spot @param {string} type @param {import("@minecraft/server").Entity} projectile */
function land(dimension, spot, type, projectile) {
    const bomb = BOMBS.get(type);
    const filling = STICKS.get(type);
    if (bomb) release(dimension, spot, bomb, 4.5, 300);
    else if (filling && !tntExplodes()) dimension.spawnItem(new ItemStack(type), spot);
    else if (filling && !mayExplode()) system.run(() => blockAt(dimension, spot) && land(dimension, spot, type, projectile));
    else if (filling) {
        const mining = filling === "iron";
        explode(dimension, spot, { power: POWER, source: projectile.isValid ? projectile : undefined, resists: mining ? resistsMining : resists, spares: mining ? spares : undefined, keepItems: true });
        spill(dimension, spot, filling, false);
    }
}

/** Blocks resist sticks only half as much, or they couldn't break stone at all. @param {import("@minecraft/server").Block} block */
function resists(block) {
    const resistance = resistanceOf(block);
    return resistance === undefined ? undefined : resistance / 2;
}
/** @param {import("@minecraft/server").Block} block */
function resistsMining(block) {
    const resistance = resists(block);
    return resistance !== undefined && (digs(block) || spares(block)) ? Math.min(resistance, MINING) : resistance;
}
