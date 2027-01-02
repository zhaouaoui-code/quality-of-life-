// Gunpowder on the ground. It lies and connects like redstone wire. The flame runs along it, lights the TNT and the thermite that it touches, and leaves nothing behind. It sets nothing else on fire.
import { BlockPermutation, MolangVariableMap, system, world } from "@minecraft/server";
import { takes } from "../coffee/pan.js";
import { PAN } from "../coffee/roasts.js";
import { BURNING_THERMITE, light, THERMITE } from "../ferrite/thermite.js";
import { mayBuild, useUp } from "../lib/items.js";
import { blockAbove, blockAt, blockBelow, mobsMayChangeBlocks, playSound, showParticle, tntExplodes } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, SIDES } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";
import { isFire, isLava, isMassive, isReplaceable, isSturdy, isWall } from "./matter.js";
import { burns, isStruck, onLighter } from "./lighters.js";
import { isTnt, prime } from "./tnt.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {"north" | "east" | "south" | "west"} Way */

const FUSE = "quality_of_life:gunpowder_fuse";
const BURNING = "quality_of_life:burning";
const LAST = 4;
/** In ticks. After the first of them the flame goes on to whatever is beside it, so it runs 4 blocks in a second. */
const STEP = 5;
/** @type {Way[]} */
const WAYS = ["north", "east", "south", "west"];

/** @param {Block | undefined} block @returns {block is Block} */
const isFuse = (block) => block?.typeId === FUSE;
/** @param {Block} block @param {import("@minecraft/server").Vector3} way */
const beside = (block, way) => blockAt(block.dimension, add(block.location, way));
/** @param {Block} block */
const stageOf = (block) => Number(block.permutation.getState(/** @type {any} */ (BURNING)) ?? 0);

// How it lies

/** @param {Block | undefined} block */
const canLieOn = (block) => block !== undefined && (isSturdy(block) || block.typeId === "minecraft:hopper");

/** Whether powder here goes on to some on top of the block beside it. @param {Block} block @param {Way} way @returns {Block | undefined} */
function upper(block, way) {
    const step = beside(block, SIDES[way]);
    const powder = beside(block, add(SIDES[way], SIDES.up));
    const above = isFuse(powder) ? beside(block, SIDES.up) : undefined;
    return above && !isMassive(above) && canLieOn(step) ? powder : undefined;
}

/** The same from the other end: whether powder here goes on to some beside the block that it lies on. @param {Block} block @param {Way} way @returns {Block | undefined} */
function lower(block, way) {
    const powder = beside(block, add(SIDES[way], SIDES.down));
    const above = isFuse(powder) ? beside(block, SIDES[way]) : undefined;
    return above && !isMassive(above) && canLieOn(beside(block, SIDES.down)) ? powder : undefined;
}

/** @param {Block} block @param {Way} way */
function sideOf(block, way) {
    const next = beside(block, SIDES[way]);
    // Nothing is loaded there, so it stays as it is
    if (!next) return block.permutation.getState(/** @type {any} */ (`quality_of_life:${way}`));
    if (upper(block, way)) return isWall(next) ? "up" : "side";
    return next.typeId === FUSE || next.typeId === "minecraft:tnt" || isTnt(next) || next.typeId === THERMITE || lower(block, way) ? "side" : "none";
}

/** Turns it to what lies around it. While it burns it keeps its shape, although what lay beside it is already gone. @param {Block} block */
function connect(block) {
    if (stageOf(block) > 0) return;
    /** @type {any} */
    let permutation = block.permutation;
    for (const way of WAYS) permutation = permutation.withState(`quality_of_life:${way}`, sideOf(block, way));
    if (permutation !== block.permutation) block.setPermutation(permutation);
}

/** Powder a step higher or lower is no neighbor for the game, so it has to be told. @param {Block} block */
function connectSteps(block) {
    for (const way of WAYS) {
        for (const height of [SIDES.up, SIDES.down]) {
            const step = beside(block, add(SIDES[way], height));
            if (isFuse(step)) connect(step);
        }
    }
}

// Burning

/** Lights the powder here, if there is some that does not burn yet. @param {Block | undefined} block */
export function ignite(block) {
    if (!isFuse(block) || stageOf(block) > 0) return false;
    burn(block, 1);
    playSound(block.dimension, "quality_of_life.gunpowder_fuse.burn", block.center(), { volume: 0.6, pitch: 0.9 + Math.random() * 0.3 });
    return true;
}

/** @param {Block} block @param {number} stage */
function burn(block, stage) {
    block.setPermutation(block.permutation.withState(/** @type {any} */ (BURNING), stage));
    block.scheduleNamedTick("burn", STEP);
    const { dimension } = block;
    const ground = block.bottomCenter();
    if (stage < LAST) {
        showParticle(dimension, "quality_of_life:gunpowder_flames", add(ground, { x: 0, y: 0.1, z: 0 }));
        showParticle(dimension, "quality_of_life:gunpowder_sparks", add(ground, { x: 0, y: 0.2, z: 0 }));
    }
    const count = new MolangVariableMap();
    count.setFloat("variable.count", stage);
    showParticle(dimension, "quality_of_life:gunpowder_smoke", add(ground, { x: 0, y: 0.25, z: 0 }), count);
}

/** Also to what was only just put beside it. @param {Block} block @param {number} stage */
function spread(block, stage) {
    for (const way of WAYS) {
        ignite(upper(block, way));
        ignite(lower(block, way));
        ignite(beside(block, SIDES[way]));
    }
    for (const side of Object.values(SIDES)) {
        const next = beside(block, side);
        light(next);
        if (!next || (!isTnt(next) && next.typeId !== "minecraft:tnt")) continue;
        // If the line goes on over the TNT, the powder on top must not lose its ground before the flame got there and went on. It lights the TNT itself then.
        const over = side === SIDES.down ? undefined : blockAbove(next);
        if (isFuse(over) && (stage === 1 || stageOf(over) > 0)) continue;
        primeAny(next);
    }
}

/** @param {Block} block */
function primeAny(block) {
    if (isTnt(block)) return void prime(block);
    if (!tntExplodes()) return;
    const { dimension } = block;
    const place = block.bottomCenter();
    block.setType("minecraft:air");
    dimension.spawnEntity("minecraft:tnt", place);
    playSound(dimension, "random.fuse", place);
}

/** @param {Block} block */
function isFireBeside(block) {
    return Object.values(SIDES).some((side) => {
        const next = beside(block, side);
        return next !== undefined && (isFire(next) || isLava(next) || next.typeId === BURNING_THERMITE);
    });
}

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:gunpowder_fuse", {
        onPlace({ block, previousBlock }) {
            if (!isFuse(block)) return;
            // One that was placed burning, by a command for example, burns away too
            if (stageOf(block) > 0) return void block.scheduleNamedTick("burn", STEP);
            connect(block);
            connectSteps(block);
            if (previousBlock.type.id === "minecraft:fire" || previousBlock.type.id === "minecraft:soul_fire" || isFireBeside(block)) ignite(block);
        },
        onNeighborChanged(event) {
            const { block } = event;
            if (!isFuse(block)) return;
            if (!canLieOn(blockBelow(block))) return void fall(block);
            connect(block);
            if (stageOf(block) === 0 && (isFireBeside(block) || isStruck(block, event.getChanges()))) ignite(block);
        },
        onNamedTick({ block }) {
            const stage = isFuse(block) ? stageOf(block) : 0;
            if (stage === 0) return;
            spread(block, stage);
            // The TNT that it lay on could have been the last thing under it
            if (!isFuse(block) || stageOf(block) !== stage) return;
            if (stage < LAST) burn(block, stage + 1);
            else {
                block.setType("minecraft:air");
                connectSteps(block);
            }
        },
        onBreak({ block }) {
            connectSteps(block);
        },
    });
});

/** Nothing is under it any more. What burns already leaves nothing behind. @param {Block} block */
const fall = ({ dimension, x, y, z }) => dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);

onLighter(isFuse, ignite);

// Burning arrows, players and mobs light it
world.afterEvents.projectileHitBlock.subscribe((event) => {
    if (burns(event.projectile)) ignite(blockAt(event.dimension, event.location));
});

/** Everybody who was burning a moment ago. @type {Map<string, import("@minecraft/server").Entity>} */
const torches = new Map();
const FLAMES = new Set(["fire", "fireTick", "lava", "campfire", "soulCampfire"]);
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource }) => {
    if (FLAMES.has(damageSource.cause) && hurtEntity.isValid) torches.set(hurtEntity.id, hurtEntity);
});
every(2, () => {
    for (const [id, entity] of torches) {
        if (!entity.isValid || !entity.hasComponent("minecraft:onfire")) torches.delete(id);
        else if (isPlayer(entity) || mobsMayChangeBlocks()) ignite(blockAt(entity.dimension, entity.location));
    }
});

// Pouring it out

const FACES = { Up: SIDES.up, Down: SIDES.down, North: SIDES.north, South: SIDES.south, East: SIDES.east, West: SIDES.west };
/** These do something else when somebody taps them. */
const BUSY = /chest|barrel|shulker_box|furnace|smoker|crafter|(?<!fletching)_table$|anvil|enchanting|brewing|beacon|hopper|dispenser|dropper|(?<!iron_|iron_trap)door|fence_gate|button|lever|repeater|comparator|daylight|noteblock|jukebox|bed$|bell|lectern|loom|stonecutter|grindstone|composter|cauldron|cake|sign|frame|respawn_anchor|command_block|structure_block|jigsaw|campfire|candle|flower_pot|decorated_pot|_shelf$|chiseled_bookshelf|sweet_berry_bush|cave_vines|dragon_egg|vault|tesla_coil|battery|resistor|thors_hammer|french_press|pan_with_metal/;

world.beforeEvents.playerInteractWithBlock.subscribe((event) => {
    const { block, player, itemStack } = event;
    if (itemStack?.typeId !== "minecraft:gunpowder" || !mayBuild(player)) return;
    if ((!player.isSneaking && BUSY.test(block.typeId)) || (block.typeId === PAN && takes(player, block, itemStack))) return;
    const side = FACES[event.blockFace];
    system.run(() => {
        if (!player.isValid || !block.isValid) return;
        const free = (/** @type {Block} */ place) => isReplaceable(place) || isFire(place);
        const place = free(block) ? block : blockAt(block.dimension, add(block.location, side));
        if (!place || !free(place) || place.isWaterlogged || !canLieOn(blockBelow(place))) return;
        place.setPermutation(BlockPermutation.resolve(FUSE));
        playSound(place.dimension, "use.sand", place.center(), { pitch: 0.64, volume: 1 });
        useUp(player);
    });
});
