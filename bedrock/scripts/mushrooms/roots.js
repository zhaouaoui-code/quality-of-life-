// Roots of brown and warped spore balls: they slow down whoever walks through them, those with thorns hurt, and all of them wither after a while.
import { BlockPermutation, EntityDamageCause, system, world } from "@minecraft/server";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { key } from "../lib/vectors.js";
import { isBoss, isPlayer } from "../lib/who.js";
import { Ground, THORNY_ROOTS, clear, isRoots } from "./ground.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const RADIUS = 2;
/** The name of the scheduled event that lets roots wither. */
const WITHER = "quality_of_life:wither";
/** Roots wither after 20 to 30 seconds, each at its own time. */
const lifetime = () => 400 + Math.floor(Math.random() * 201);
/** Whoever was just hurt is safe for half a second, so this is a heart per second, like a cactus. */
const HURT_EVERY = 10;
/** Roots are looked for in cubes of this size, so that a few questions are enough for many of them. */
const CUBE = 8;
/** Every block of roots calls about once a second. One that doesn't is gone, or its land is not loaded. */
const SILENT = 50;

/** All roots on loaded land, by dimension and cube. @type {Map<string, {dimension: Dimension, corner: Vector3, roots: Map<string, {thorny: boolean, heard: number}>}>} */
const cubes = new Map();
/** When somebody was last hurt by thorns. @type {Map<string, number>} */
const hurt = new Map();

/** @param {Block} block */
function hear(block) {
    const { dimension, location } = block;
    const corner = { x: Math.floor(location.x / CUBE) * CUBE, y: Math.floor(location.y / CUBE) * CUBE, z: Math.floor(location.z / CUBE) * CUBE };
    const name = `${dimension.id} ${key(corner)}`;
    const cube = cubes.get(name) ?? { dimension, corner, roots: new Map() };
    cubes.set(name, cube);
    cube.roots.set(key(location), { thorny: block.typeId === THORNY_ROOTS, heard: system.currentTick });
}

/** Lets them vanish like a broken block, but without an item. @param {Block} block */
function vanish({ dimension, location }) {
    dimension.runCommand(`setblock ${location.x} ${location.y} ${location.z} air destroy`);
}

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:spore_roots", {
        onPlace: ({ block }) => {
            if (!isRoots(block.typeId)) return;
            if (!block.hasScheduledNamedTick(WITHER)) block.scheduleNamedTick(WITHER, lifetime());
            hear(block);
        },
        onTick: ({ block }) => hear(block),
        onNamedTick: ({ block, name }) => {
            if (name === WITHER) vanish(block);
        },
        onNeighborChanged: ({ block }) => {
            if (!isRoots(block.typeId)) return;
            const isLava = ["above", "north", "south", "east", "west"].some((side) => block[/** @type {"above"} */ (side)]()?.typeId.endsWith("lava"));
            if (isLava || !new Ground(block.dimension).isGround({ ...block.location, y: block.location.y - 1 })) vanish(block);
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
    playSound(dimension, "place.roots", center);
    const ground = new Ground(dimension);
    for (let x = -RADIUS; x <= RADIUS; x++) {
        for (let z = -RADIUS; z <= RADIUS; z++) {
            const block = x * x + z * z <= RADIUS * RADIUS ? ground.find({ x: center.x + x, y: center.y, z: center.z + z }) : undefined;
            if (!block) continue;
            // Time counts from the last ball, also for roots that were there before.
            block.removeScheduledNamedTicks(WITHER);
            clear(block);
            block.setPermutation(BlockPermutation.resolve(type, { "quality_of_life:turn": Math.floor(Math.random() * 4) }));
            block.scheduleNamedTick(WITHER, lifetime());
            hear(block);
        }
    }
}

/** @param {Entity} entity @returns {"slowing" | "thorny" | undefined} what somebody is in */
function rootsAround(entity, roots) {
    const { center, extent } = entity.getAABB();
    let found;
    for (let x = Math.floor(center.x - extent.x); x <= Math.floor(center.x + extent.x); x++) {
        for (let y = Math.floor(center.y - extent.y); y <= Math.floor(center.y + extent.y); y++) {
            for (let z = Math.floor(center.z - extent.z); z <= Math.floor(center.z + extent.z); z++) {
                const one = roots.get(key({ x, y, z }));
                if (one?.thorny) return "thorny";
                if (one) found = "slowing";
            }
        }
    }
    return found;
}

every(2, () => {
    const now = system.currentTick;
    for (const [name, cube] of cubes) {
        for (const [place, { heard }] of cube.roots) if (now - heard > SILENT) cube.roots.delete(place);
        if (!cube.roots.size) cubes.delete(name);
    }
});
