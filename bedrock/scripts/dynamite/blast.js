// Explosions. The game decides who gets hurt, and this decides what breaks, because blocks resist sticks only half as much, and mining explosives dig deep into stone.
import { ItemStack, system, world } from "@minecraft/server";
import { explodeAt } from "../lib/blasts.js";
import { blockAt } from "../lib/places.js";
import { isWall, resistanceOf } from "./matter.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

// Like the game: rays from the middle to everywhere on the surface of a cube, in steps of 0.3
const STEP = 0.3;
const EDGE = 15;
const RAYS = makeRays();
function makeRays() {
    const rays = [];
    for (let x = 0; x <= EDGE; x++) {
        for (let y = 0; y <= EDGE; y++) {
            for (let z = 0; z <= EDGE; z++) {
                if (x % EDGE !== 0 && y % EDGE !== 0 && z % EDGE !== 0) continue;
                const way = { x: (x / EDGE) * 2 - 1, y: (y / EDGE) * 2 - 1, z: (z / EDGE) * 2 - 1 };
                const length = Math.hypot(way.x, way.y, way.z) / STEP;
                rays.push(way.x / length, way.y / length, way.z / length);
            }
        }
    }
    return Float64Array.from(rays);
}

/**
 * The blocks that an explosion breaks.
 * @param {Dimension} dimension @param {Vector3} center @param {number} power TNT has 4
 * @param {(block: Block) => number | undefined} resists undefined for air
 * @param {(block: Block) => boolean} [spares] what never breaks
 */
export function findBroken(dimension, center, power, resists, spares) {
    const reach = Math.ceil((power * 1.3 * STEP) / 0.225) + 1;
    const wide = reach * 2 + 1;
    const first = { x: Math.floor(center.x) - reach, y: Math.floor(center.y) - reach, z: Math.floor(center.z) - reach };
    /** What each block takes away from a ray: 0 for air, -1 if it was not looked at yet */
    const weakens = new Float32Array(wide ** 3).fill(-1);
    /** @type {Map<number, Block>} */
    const blocks = new Map();
    /** @type {Set<number>} */
    const broken = new Set();
    for (let ray = 0; ray < RAYS.length; ray += 3) {
        let left = power * (0.7 + Math.random() * 0.6);
        let { x, y, z } = center;
        for (; left > 0; left -= 0.225) {
            const at = ((Math.floor(x) - first.x) * wide + Math.floor(y) - first.y) * wide + Math.floor(z) - first.z;
            let loss = weakens[at] ?? 0;
            if (loss < 0) {
                const block = blockAt(dimension, { x, y, z });
                const resistance = block && resists(block);
                loss = resistance === undefined ? 0 : (resistance + 0.3) * 0.3;
                weakens[at] = loss;
                if (block && resistance !== undefined && !spares?.(block)) blocks.set(at, block);
            }
            left -= loss;
            if (left > 0 && loss > 0) broken.add(at);
            x += RAYS[ray] ?? 0;
            y += RAYS[ray + 1] ?? 0;
            z += RAYS[ray + 2] ?? 0;
        }
    }
    return [...broken].map((at) => blocks.get(at)).filter((block) => block !== undefined);
}

/** @type {((blocks: Block[], dimension: Dimension) => Block[])[]} */
const listeners = [];
/** Lets somebody take blocks out of the list of what any explosion breaks. @param {(blocks: Block[], dimension: Dimension) => Block[]} change gets the blocks and returns those that still break */
export const onBlast = (change) => listeners.push(change);

/** So many in one tick, or everything would stand still for a moment when a whole field of TNT goes off. */
const AT_ONCE = 2;
let lastTick = -1;
let inThisTick = 0;
/** Whether another explosion may go off in this tick. If not, it has to wait for one of the next. */
export const mayExplode = () => system.currentTick !== lastTick || inThisTick < AT_ONCE;

/** What is left to the game in an explosion of this add-on. @type {Block[] | undefined} */
let chosen;
world.beforeEvents.explosion.subscribe((event) => {
    if (chosen) return event.setImpactedBlocks(chosen);
    const before = event.getImpactedBlocks();
    const blocks = listeners.reduce((left, change) => change(left, event.dimension), before);
    if (blocks.length !== before.length) event.setImpactedBlocks(blocks);
});

/**
 * An explosion that hurts like those of the game, but breaks what we want. Everything that breaks is dropped, as from normal TNT.
 * @param {Dimension} dimension @param {Vector3} center
 * @param {{power: number, source: import("@minecraft/server").Entity | undefined, resists?: (block: Block) => number | undefined, spares?: (block: Block) => boolean, keepItems?: boolean}} options power: TNT has 4, source: what explodes, keepItems: whether items on the ground stay whole
 */
export function explode(dimension, center, { power, source, resists = resistanceOf, spares, keepItems = false }) {
    inThisTick = system.currentTick === lastTick ? inThisTick + 1 : 1;
    lastTick = system.currentTick;
    const blocks = listeners.reduce((left, change) => change(left, dimension), findBroken(dimension, center, power, resists, spares));
    // The game lights its own TNT
    const ours = world.gameRules.tntExplosionDropDecay ? [] : blocks.filter((block) => block.typeId !== "minecraft:tnt");
    const items = keepItems ? dimension.getEntities({ type: "minecraft:item", location: center, maxDistance: power * 2 + 1 }) : [];
    const places = items.map((item) => ({ item, location: item.location, speed: item.getVelocity() }));
    // Out of its reach, for no time at all
    for (const { item, location } of places) item.teleport({ ...location, y: location.y + 200 });
    chosen = ours.length > 0 ? blocks.filter((block) => block.typeId === "minecraft:tnt") : blocks;
    try {
        explodeAt(dimension, center, power, { breaksBlocks: true, source });
    } finally {
        chosen = undefined;
        for (const { item, location, speed } of places) {
            if (!item.isValid) continue;
            item.teleport(location);
            item.clearVelocity();
            item.applyImpulse(speed);
        }
    }
    breakAll(dimension, ours);
}

/** Like the game, this drops up to 16 of a kind together, or there would be very many items. @param {Dimension} dimension @param {Block[]} blocks */
function breakAll(dimension, blocks) {
    /** @type {{stack: ItemStack, place: Vector3}[]} */
    const drops = [];
    for (const block of blocks) {
        if (!block.isValid || block.isAir) continue;
        // Chests, doors, plants and what belongs to add-ons can have more to them than one block
        if (!isWall(block) || !block.typeId.startsWith("minecraft:") || block.getComponent("minecraft:inventory")) {
            dimension.runCommand(`setblock ${block.x} ${block.y} ${block.z} air destroy`);
            continue;
        }
        const place = block.center();
        for (const stack of lootOf(block)) {
            const pile = drops.find((drop) => drop.stack.isStackableWith(stack) && drop.stack.amount + stack.amount <= 16);
            if (pile) pile.stack.amount += stack.amount;
            else drops.push({ stack, place });
        }
        block.setType("minecraft:air");
    }
    for (const { stack, place } of drops) dimension.spawnItem(stack, place);
}

/** @param {Block} block */
function lootOf(block) {
    const loot = world.getLootTableManager();
    for (const tool of ["minecraft:netherite_pickaxe", "minecraft:netherite_shovel"]) {
        const stacks = loot.generateLootFromBlock(block, new ItemStack(tool));
        if (stacks) return stacks;
    }
    return [];
}
