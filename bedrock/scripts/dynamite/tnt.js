// TNT with something inside: what lights it, and what happens then.
import { system, world } from "@minecraft/server";
import { useUp, wearOut } from "../lib/items.js";
import { blockAt, playSound, tntExplodes } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { explode, findBroken, onBlast } from "./blast.js";
import { blockOf, primedOf, TNT } from "./kinds.js";
import { isWet, resistanceOf } from "./matter.js";
import { digs, spares } from "./mining.js";
import { mayChange, sayDisabled } from "./rules.js";
import { spill } from "./spill.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Entity} Entity */

const POWER = 4;
/** Stone has 6. With this, mining TNT breaks about 3 times as much of it. */
const MINING = 1.5;
const FUSE = 80;
const LEFT = "quality_of_life:fuse_left";

/** All TNT that burns, and how many ticks it has left. @type {Map<string, {entity: Entity, left: number}>} */
const burning = new Map();

/** @param {Block} block */
export const isTnt = (block) => TNT.has(block.typeId);

/** Lights a block of TNT, if that is allowed in this world. @param {Block} block @param {number} [fuse] in ticks */
export function prime(block, fuse = FUSE) {
    if (!isTnt(block) || !tntExplodes()) return false;
    const { dimension, typeId } = block;
    const place = block.bottomCenter();
    block.setType("minecraft:air");
    light(dimension, place, typeId, fuse);
    return true;
}

/** @param {import("@minecraft/server").Dimension} dimension @param {import("@minecraft/server").Vector3} place @param {string} type @param {number} [fuse] */
export function light(dimension, place, type, fuse = FUSE) {
    const entity = dimension.spawnEntity(primedOf(type), place);
    entity.setProperty("quality_of_life:fuse", fuse);
    const way = Math.random() * 2 * Math.PI;
    entity.applyImpulse({ x: -Math.sin(way) * 0.02, y: 0.2, z: -Math.cos(way) * 0.02 });
    burning.set(entity.id, { entity, left: fuse });
    entity.setDynamicProperty(LEFT, fuse);
    playSound(dimension, "random.fuse", place);
}

/** @param {Entity} entity */
function remember(entity) {
    if (!entity.isValid || burning.has(entity.id) || !TNT.has(blockOf(entity.typeId))) return;
    burning.set(entity.id, { entity, left: Number(entity.getDynamicProperty(LEFT) ?? FUSE) });
}
world.afterEvents.entityLoad.subscribe(({ entity }) => remember(entity));
world.afterEvents.entitySpawn.subscribe(({ entity }) => remember(entity));

every(1, () => {
    for (const [id, lit] of burning) {
        if (!lit.entity.isValid) {
            // It can come back with the land that it is on
            burning.delete(id);
            continue;
        }
        lit.left--;
        if (lit.left > 0) {
            if (lit.left % 10 === 0) lit.entity.setDynamicProperty(LEFT, lit.left);
            continue;
        }
        burning.delete(id);
        goOff(lit.entity);
    }
});

/** @param {Entity} entity */
function goOff(entity) {
    const { dimension, typeId } = entity;
    const filling = TNT.get(blockOf(typeId)) ?? "nothing";
    const center = { ...entity.location, y: entity.location.y + 0.06 };
    if (tntExplodes()) {
        const mining = filling === "iron";
        explode(dimension, center, { power: POWER, source: entity, blocks: mining ? brokenBy(dimension, center) : undefined, keepItems: mining });
        spill(dimension, center, filling, true);
    }
    entity.remove();
}

/** @param {import("@minecraft/server").Dimension} dimension @param {import("@minecraft/server").Vector3} center */
function brokenBy(dimension, center) {
    const here = blockAt(dimension, center);
    if (!here || isWet(here)) return [];
    return findBroken(dimension, center, POWER, (block) => {
        const resistance = resistanceOf(block);
        return resistance !== undefined && (digs(block) || spares(block)) ? Math.min(resistance, MINING) : resistance;
    }, spares);
}

// Another explosion lights it, and then it goes off sooner
onBlast((blocks) => {
    if (!blocks.some(isTnt) || !tntExplodes()) return blocks;
    const hit = blocks.filter(isTnt);
    system.run(() => hit.forEach((block) => block.isValid && prime(block, 10 + Math.floor(Math.random() * 20))));
    return blocks.filter((block) => !hit.includes(block));
});

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:tnt", {
        onRedstoneUpdate({ block, powerLevel }) {
            if (powerLevel > 0) prime(block);
        },
        onNeighborChanged(event) {
            console.warn(`[dyn] tnt neighbor ${JSON.stringify(event.getChanges())}`);
            for (const change of event.getChanges()) console.warn(Object.entries(change).map(([k, v]) => `${k}=${typeof v === "object" ? JSON.stringify(v.getAllStates?.() ?? v) + (v.type?.id ?? "") : v}`).join(" "));
        },
        onBreak({ block, blockDestructionSource, brokenBlockPermutation }) {
            console.warn(`[dyn] onBreak ${brokenBlockPermutation.type.id} now ${block.typeId} by ${blockDestructionSource?.typeId}`);
        },
    });
});

const LIGHTERS = new Set(["minecraft:flint_and_steel", "minecraft:fire_charge"]);

/**
 * Lets flint and steel and fire charges do something with a block. The game would put fire beside it.
 * @param {(block: Block) => boolean} test @param {(block: Block, player: import("@minecraft/server").Player) => boolean} ignite says whether it could be lit
 */
export function onLighter(test, ignite) {
    world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
        const { block, itemStack, player } = event;
        if (!itemStack || !LIGHTERS.has(itemStack.typeId) || !test(block) || !mayChange(player)) return;
        event.cancel = true;
        if (!event.isFirstEvent) return;
        const charge = itemStack.typeId === "minecraft:fire_charge";
        system.run(() => {
            if (!player.isValid || !block.isValid || !ignite(block, player)) return;
            playSound(player.dimension, charge ? "item.firecharge.use" : "fire.ignite", block.center(), { pitch: Math.random() * 0.4 + 0.8 });
            if (charge) useUp(player);
            else wearOut(player);
        });
    });
}
onLighter(isTnt, (block, player) => {
    if (tntExplodes()) return prime(block);
    sayDisabled(player);
    return false;
});

// Burning arrows and the fireballs of blazes light it
world.afterEvents.projectileHitBlock.subscribe((event) => {
    const { block } = event.getBlockHit();
    if (isTnt(block) && burns(event.projectile)) prime(block);
});
/** @param {Entity} projectile */
export const burns = (projectile) => projectile.isValid && (projectile.hasComponent("minecraft:onfire") || projectile.typeId === "minecraft:small_fireball" || projectile.typeId === "minecraft:fireball");
