import { ItemStack, MolangVariableMap, system, world } from "@minecraft/server";
import { give, isCreative, mayBuild, useUp, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";
import { livingIn } from "./bodies.js";
import { grow } from "./growing.js";
import { SAPLINGERS, canGrowAt, kindOfEntity, standsIn, trunkSpots } from "./kinds.js";
import { planPlant } from "./plan.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./kinds.js").Kind} Kind */

/** What the entity calls when somebody offers it a treat. */
const FED = "quality_of_life:fed";
/** How far away somebody can be who feeds it. */
const ARM = 8;
/** Holding the button down is one wish only. */
const PAUSE = 10;

/** Those who are thinking about a treat, or just have. @type {Set<string>} */
const busy = new Set();
/** The last plan that was asked for. Only one can be made at a time. @type {Promise<unknown>} */
let planning = Promise.resolve();

/** Does long work in the time that the game has left. @template T @param {Generator<void, T, void>} work @returns {Promise<T>} */
const whenever = (work) => new Promise((resolve, reject) => {
    system.runJob((function* () {
        try {
            resolve(yield* work);
        } catch (error) {
            reject(error);
        }
    })());
});

/** @param {Kind} kind @param {import("@minecraft/server").Dimension} dimension @param {import("@minecraft/server").Vector3} base */
export function planFor(kind, dimension, base) {
    const plan = planning.then(() => whenever(planPlant(kind, dimension, base)));
    planning = plan.catch(() => undefined);
    return plan;
}

/** @param {Player} player @param {Kind} kind */
const hasTreat = (player, kind) => kind.treats.includes(worn(player)?.typeId ?? "");

/** Who feeds it. The game doesn't tell, so this looks for somebody near with a treat who looks at it. @param {Entity} saplinger @param {Kind} kind */
function feederOf(saplinger, kind) {
    const near = saplinger.dimension.getPlayers({ location: saplinger.location, maxDistance: ARM, closest: 20 }).filter((player) => mayBuild(player) && hasTreat(player, kind));
    return near.find((player) => player.getEntitiesFromViewDirection({ maxDistance: ARM }).some(({ entity }) => entity.id === saplinger.id)) ?? near[0];
}

/** It turns into a plant that takes its place, or says why it can't. @param {Player} player @param {Entity} saplinger @param {Kind} kind */
async function feed(player, saplinger, kind) {
    const { dimension } = saplinger;
    const spot = standsIn(saplinger.location);
    if (!canGrowAt(kind, dimension, spot)) return refuse(player, saplinger, `ground.${kind.ground}`);
    // Prefers a place where nobody is standing.
    const others = (/** @type {import("@minecraft/server").Vector3} */ { x, y, z }) => livingIn(dimension, { x: x - 0.3, y, z: z - 0.3 }, { x: x + kind.trunk + 0.3, y: y + 2, z: z + kind.trunk + 0.3 })
        .filter(({ id }) => id !== saplinger.id).length;
    const trunks = trunkSpots(kind, dimension, spot).map((trunk) => ({ trunk, others: others(trunk) })).sort((one, other) => one.others - other.others);
    if (trunks.length === 0) return refuse(player, saplinger, "needs_square");
    for (const { trunk } of trunks) {
        const plan = await planFor(kind, dimension, trunk);
        if (!player.isValid || !saplinger.isValid || saplinger.dimension.id !== dimension.id) return;
        if (!plan) continue;
        if (!takeTreat(player, kind)) return;
        disappear(player, saplinger);
        grow(kind, dimension, trunk, plan);
        return;
    }
    refuse(player, saplinger, "no_room");
}

/** Returns whether the player still has one, maybe no longer in the hand. @param {Player} player @param {Kind} kind */
function takeTreat(player, kind) {
    if (isCreative(player)) return true;
    if (hasTreat(player, kind)) {
        useUp(player);
        return true;
    }
    const container = player.getComponent("minecraft:inventory")?.container;
    for (let slot = 0; container && slot < container.size; slot++) {
        const stack = container.getItem(slot);
        if (!stack || !kind.treats.includes(stack.typeId)) continue;
        const isLast = stack.amount === 1;
        if (!isLast) stack.amount--;
        container.setItem(slot, isLast ? undefined : stack);
        return true;
    }
    return false;
}

/** @param {Player} player @param {Entity} saplinger @param {string} problem */
function refuse(player, saplinger, problem) {
    const { x, y, z } = saplinger.location;
    player.onScreenDisplay.setActionBar({ translate: `saplinger.quality_of_life.${problem}` });
    playSound(saplinger.dimension, "hit.azalea_leaves", saplinger.location, { pitch: 0.6 });
    for (let i = 0; i < 8; i++) showParticle(saplinger.dimension, "minecraft:basic_smoke_particle", { x: x + (Math.random() - 0.5) * 0.8, y: y + 1 + Math.random() * 0.3, z: z + (Math.random() - 0.5) * 0.8 });
}

/** Its lead goes to whoever fed it, because it would end up inside the trunk. @param {Player} player @param {Entity} saplinger */
function disappear(player, saplinger) {
    const { dimension, location } = saplinger;
    const isLeashed = saplinger.getComponent("minecraft:leashable")?.isLeashed;
    saplinger.remove();
    if (isLeashed && !isCreative(player)) give(player, new ItemStack("minecraft:lead"));
    const size = new MolangVariableMap();
    size.setVector3("variable.aabb", { x: 0.4, y: 1.2, z: 0.4 });
    showParticle(dimension, "minecraft:death_explosion_emitter", location, size);
    playSound(dimension, "item.bone_meal.use", location);
}

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity }) => {
    const kind = kindOfEntity(entity);
    if (!kind || busy.has(entity.id)) return;
    const player = feederOf(entity, kind);
    if (!player) return;
    const { id } = entity;
    busy.add(id);
    feed(player, entity, kind).catch((error) => console.error(`Armors, Mushrooms, and Conveniences: ${error} ${error instanceof Error ? error.stack : ""}`))
        .finally(() => system.runTimeout(() => busy.delete(id), PAUSE));
}, { entityTypes: SAPLINGERS, eventTypes: [FED] });
