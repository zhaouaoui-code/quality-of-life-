// TNT with something inside: what lights it, and what happens then.
import { system, world } from "@minecraft/server";
import { blockAt, playSound, tntExplodes } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, SIDES } from "../lib/vectors.js";
import { explode, mayExplode, onBlast } from "./blast.js";
import { blockOf, primedOf, TNT } from "./kinds.js";
import { burns, isStruck, onLighter } from "./lighters.js";
import { resistanceOf } from "./matter.js";
import { digs, spares } from "./mining.js";
import { sayDisabled } from "./rules.js";
import { spill } from "./spill.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Entity} Entity */

const POWER = 4;
/** Stone has 6. With this, mining TNT breaks about 3 times as much of it. */
const MINING = 1.5;
const FUSE = 80;
const LEFT = "quality_of_life:fuse_left";
/** The chance that it catches the fire beside it, each time that the fire burns on a bit. */
const BURNS = 1 / 3;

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
    /** @type {Entity[]} */
    const waiting = [];
    for (const [id, lit] of burning) {
        if (!lit.entity.isValid) {
            // It can come back with the land that it is on
            burning.delete(id);
            continue;
        }
        const { entity } = lit;
        const { dimension, location } = entity;
        if (lit.left > 1) {
            lit.left--;
            if (lit.left % 10 === 0) entity.setDynamicProperty(LEFT, lit.left);
        } else if (blockAt(dimension, location)) {
            if (mayExplode()) {
                burning.delete(id);
                goOff(entity);
            } else waiting.push(entity);
        } else if (location.y < dimension.heightRange.min) {
            // It fell out of the world. At the edge of what is loaded, or above the world, it waits.
            burning.delete(id);
            entity.remove();
        }
    }
    // The explosions before them must not throw them away from where they should go off
    for (const entity of waiting) if (entity.isValid) entity.clearVelocity();
});

/** @param {Entity} entity */
function goOff(entity) {
    const { dimension, typeId } = entity;
    const filling = TNT.get(blockOf(typeId)) ?? "nothing";
    const center = { ...entity.location, y: entity.location.y + 0.06 };
    if (tntExplodes()) {
        const mining = filling === "iron";
        explode(dimension, center, { power: POWER, source: entity, resists: mining ? resistsMining : undefined, spares: mining ? spares : undefined, keepItems: mining });
        spill(dimension, center, filling, true);
    }
    entity.remove();
}

/** @param {Block} block */
function resistsMining(block) {
    const resistance = resistanceOf(block);
    return resistance !== undefined && (digs(block) || spares(block)) ? Math.min(resistance, MINING) : resistance;
}

/** Only normal fire spreads. @param {Block} block */
const firesAround = (block) => Object.values(SIDES).filter((side) => blockAt(block.dimension, add(block.location, side))?.typeId === "minecraft:fire");

/** Fire beside it burns on every 30 to 40 ticks, like all fire. @param {Block} block */
function watchFire(block) {
    if (firesAround(block).length > 0 && !block.hasScheduledNamedTick("burn")) block.scheduleNamedTick("burn", 30 + Math.floor(Math.random() * 10));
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
        onPlace({ block }) {
            if (isTnt(block)) watchFire(block);
        },
        onNeighborChanged(event) {
            if (!isTnt(event.block)) return;
            if (tntExplodes() && isStruck(event.block, event.getChanges())) prime(event.block);
            else watchFire(event.block);
        },
        onNamedTick({ block }) {
            if (!isTnt(block)) return;
            if (!world.gameRules.doFireTick || !firesAround(block).some(() => Math.random() < BURNS)) watchFire(block);
            else if (!prime(block)) block.setType("minecraft:air");
        },
    });
});

onLighter(isTnt, (block, player) => {
    if (tntExplodes()) return prime(block);
    sayDisabled(player);
    return false;
});
world.afterEvents.projectileHitBlock.subscribe((event) => {
    const { block } = event.getBlockHit();
    if (isTnt(block) && burns(event.projectile)) prime(block);
});
