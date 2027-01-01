// Roots of brown and warped spore balls: they slow down whoever walks through them, those with thorns hurt, and all of them wither after a while.
import { BlockPermutation, EntityDamageCause, Player, system } from "@minecraft/server";
import { blockAt, playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { SIDES, add, key, middle } from "../lib/vectors.js";
import { isAlive, isBoss } from "../lib/who.js";
import { Ground, THORNY_ROOTS, isRoots, replace } from "./ground.js";
import { living } from "./plants.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const RADIUS = 2;
/** The name of the scheduled event that lets roots wither. */
const WITHER = "quality_of_life:wither";
/** Roots wither after 20 to 30 seconds, each at its own time. */
const lifetime = () => 400 + Math.floor(Math.random() * 201);
/** Slowness V leaves a quarter of the speed. Each time it only lasts a moment, so it ends with the roots. */
const SLOWNESS = { amplifier: 4, showParticles: false };
const MOMENT = 10;
/** Whoever was just hurt is safe for half a second, so this is a heart per second, like a cactus. */
const HURT_EVERY = 10;
/** Somebody who goes up faster than this has jumped. Flying is slower. */
const JUMP = 0.2;
/** Roots are looked for in cubes of this size, so that a few questions are enough for many of them. */
const CUBE = 8;
/** Every block of roots calls about once a second. One that doesn't is gone, or its land is not loaded. */
const SILENT = 50;

/** All roots on loaded land, and when they last called. @type {Map<string, {isThorny: boolean, heard: number}>} */
const roots = new Map();
/** The cubes of the world that have roots. @type {Map<string, {dimension: Dimension, corner: Vector3, heard: number}>} */
const cubes = new Map();
/** When somebody was last hurt by thorns. @type {Map<string, number>} */
const hurt = new Map();

/** @param {Dimension} dimension @param {Vector3} place */
const nameOf = (dimension, place) => `${dimension.id} ${key(place)}`;

/** @param {Block} block */
function hear({ dimension, location, typeId }) {
    const heard = system.currentTick;
    const corner = { x: Math.floor(location.x / CUBE) * CUBE, y: Math.floor(location.y / CUBE) * CUBE, z: Math.floor(location.z / CUBE) * CUBE };
    roots.set(nameOf(dimension, location), { isThorny: typeId === THORNY_ROOTS, heard });
    cubes.set(nameOf(dimension, corner), { dimension, corner, heard });
}

/** Lets them vanish like a broken block, but without an item. @param {Block} block */
function vanish({ dimension, location }) {
    roots.delete(nameOf(dimension, location));
    dimension.runCommand(`setblock ${location.x} ${location.y} ${location.z} air destroy`);
}

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:spore_roots", {
        onPlace: ({ block }) => {
            if (!isRoots(block.typeId)) return;
            if (!block.hasScheduledNamedTick(WITHER)) block.scheduleNamedTick(WITHER, lifetime());
            hear(block);
        },
        onTick: ({ block }) => {
            // Something else can have taken their place in the same tick.
            if (!isRoots(block.typeId)) return;
            hear(block);
            // commands that copy blocks don't copy their time
            if (!block.hasScheduledNamedTick(WITHER)) block.scheduleNamedTick(WITHER, lifetime());
        },
        onNamedTick: ({ block, name }) => {
            if (name === WITHER && isRoots(block.typeId)) vanish(block);
        },
        onNeighborChanged: ({ block }) => {
            if (!isRoots(block.typeId)) return;
            // Water washes them away by itself, for lava that is up to us.
            const { dimension, location } = block;
            const isLava = [SIDES.up, SIDES.north, SIDES.south, SIDES.east, SIDES.west].some((side) => blockAt(dimension, add(location, side))?.typeId.endsWith("lava"));
            if (isLava || !new Ground(dimension).isGround(add(location, SIDES.down))) vanish(block);
        },
    });
});

/**
 * Covers the ground around a place with roots.
 * @param {Dimension} dimension
 * @param {Vector3} center
 * @param {string} type
 */
export function growRoots(dimension, center, type) {
    playSound(dimension, "place.roots", middle(center));
    const ground = new Ground(dimension);
    for (let x = -RADIUS; x <= RADIUS; x++) {
        for (let z = -RADIUS; z <= RADIUS; z++) {
            const block = x * x + z * z <= RADIUS * RADIUS ? ground.find({ x: center.x + x, y: center.y, z: center.z + z }) : undefined;
            if (!block) continue;
            // Time counts from the last ball, also for roots that were there before.
            block.removeScheduledNamedTicks(WITHER);
            replace(block, BlockPermutation.resolve(type, { "quality_of_life:turn": Math.floor(Math.random() * 4) }));
            block.scheduleNamedTick(WITHER, lifetime());
            hear(block);
        }
    }
}

/** The kind of roots that somebody is in. @param {Entity} entity @returns {"slowing" | "thorny" | undefined} */
function rootsAround(entity) {
    const { center, extent } = entity.getAABB();
    /** @param {"x" | "y" | "z"} axis @returns {number[]} */
    const reach = (axis) => {
        const first = Math.floor(center[axis] - extent[axis] + 0.001);
        return Array.from({ length: Math.floor(center[axis] + extent[axis] - 0.001) - first + 1 }, (_, i) => first + i);
    };
    /** @type {"slowing" | undefined} */
    let found;
    for (const x of reach("x")) {
        for (const y of reach("y")) {
            for (const z of reach("z")) {
                const one = roots.get(nameOf(entity.dimension, { x, y, z }));
                if (one?.isThorny) return "thorny";
                if (one) found = "slowing";
            }
        }
    }
    return found;
}

/** @param {Entity} entity */
function hold(entity) {
    const kind = rootsAround(entity);
    // Whatever comes out of a warped spore ball does nothing to bosses.
    if (!kind || !isAlive(entity) || (kind === "thorny" && isBoss(entity)) || (entity instanceof Player && entity.isFlying)) return;
    const slowness = entity.getEffect("slowness");
    if (!slowness || slowness.amplifier < SLOWNESS.amplifier || (slowness.amplifier === SLOWNESS.amplifier && slowness.duration <= MOMENT / 2)) {
        entity.addEffect("slowness", MOMENT, SLOWNESS);
    }
    // Nobody gets over roots by jumping.
    if (!entity.isOnGround && entity.getVelocity().y > JUMP && !entity.getComponent("minecraft:riding")) entity.applyKnockback({ x: 0, z: 0 }, -0.3);
    const now = system.currentTick;
    if (kind === "thorny" && now - (hurt.get(entity.id) ?? -HURT_EVERY) >= HURT_EVERY) {
        hurt.set(entity.id, now);
        entity.applyDamage(1, { cause: EntityDamageCause.contact });
    }
}

every(2, () => {
    const now = system.currentTick;
    for (const [name, { heard }] of roots) if (now - heard > SILENT) roots.delete(name);
    for (const [name, { heard }] of cubes) if (now - heard > SILENT) cubes.delete(name);
    for (const [id, when] of hurt) if (now - when > HURT_EVERY) hurt.delete(id);
    /** @type {Map<string, Entity>} */
    const near = new Map();
    for (const { dimension, corner } of cubes.values()) {
        const from = { x: corner.x - 2, y: corner.y - 2, z: corner.z - 2 };
        for (const entity of living(dimension, { location: from, volume: { x: CUBE + 4, y: CUBE + 4, z: CUBE + 4 } })) near.set(entity.id, entity);
    }
    near.forEach(hold);
});
