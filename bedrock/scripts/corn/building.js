// Puts a corn maze into the land: fells the trees, levels the ground, and builds it from the bottom up.
import { BlockPermutation, ListBlockVolume, world } from "@minecraft/server";
import { Dice, mix } from "../ferrite/dice.js";
import { TURNS } from "../lib/buildings.js";
import { blockAt } from "../lib/places.js";
import { isGround, isLeaves, isPlant, ofLand } from "./ground.js";
import { MIDDLE, SIZE, makeMaze } from "./maze.js";
import { AREA, DEEP, WIDE, inWorld } from "./site.js";
import { STALKS } from "./stalks.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./villages.js").Plan} Plan */
/** @typedef {{x: number, z: number}} Place */

/** One of so many stalks in the middle has ears, so that a maze gives about 40 corn. */
const EARS = 6;
/** One of so many blocks of the ground is dirt. On coarse dirt no grass grows, so that it has to be below the outer corn. */
const DIRT = 3;
/** How high the ground is cleared, and how deep it is made solid. */
const CLEAR = 6, SOLID = 3;
/** How high the corn is. */
const HIGH = 3;
const AIR = "minecraft:air", LIQUIDS = ["water", "flowing_water", "lava", "flowing_lava"].map((name) => `minecraft:${name}`);
/** The numbers of the sides of a barrel. @type {Record<string, number>} */
const FACES = { north: 2, south: 3, west: 4, east: 5 };
const LOOT = "quality_of_life/chests/corn_maze";

/** The heights of the ground as a text, a letter for each column. @param {Int16Array} heights */
export function packed(heights) {
    const low = Math.min(...heights);
    return { low, heights: [...heights].map((y) => (y - low).toString(36)).join("") };
}

/** @param {Place} way */
const sideOf = ({ x, z }) => (x > 0 ? "east" : x < 0 ? "west" : z > 0 ? "south" : "north");

/** Everything that is put there, by kind. */
class Blocks {
    constructor() {
        /** @type {Map<string, {permutation: BlockPermutation, places: Vector3[]}>} */
        this.kinds = new Map();
    }

    /** @param {Vector3} place @param {string} type @param {Record<string, string | boolean | number>} [states] */
    put(place, type, states = {}) {
        const key = `${type} ${JSON.stringify(states)}`;
        const kind = this.kinds.get(key) ?? { permutation: BlockPermutation.resolve(type, /** @type {any} */ (states)), places: [] };
        this.kinds.set(key, kind);
        kind.places.push(place);
    }

    /** Nothing that somebody has put there is replaced. @param {Dimension} dimension @param {string[]} [others] what else can be */
    write(dimension, others = []) {
        const blockFilter = { includeTypes: [AIR, ...ofLand(), ...others] };
        for (const { permutation, places } of this.kinds.values()) dimension.fillBlocks(new ListBlockVolume(places), permutation, { blockFilter });
    }
}

/** Takes away what grows there. @param {Dimension} dimension @param {Vector3[]} places */
export function clear(dimension, places) {
    if (places.length) dimension.fillBlocks(new ListBlockVolume(places), AIR, { blockFilter: { includeTypes: ofLand() } });
}

/** Builds it, or goes on with it: what is there already stays the same, and so does what somebody has put there. @param {Dimension} dimension @param {Plan} plan */
export function* build(dimension, plan) {
    const { heights, low, number } = plan, maze = makeMaze(number), dice = new Dice(mix(number, 1));
    /** How high the ground is, by a place counted from the corner of the maze. @param {number} x @param {number} z */
    const highAt = (x, z) => low + parseInt(heights[(x - AREA.west) * DEEP + z - AREA.north], 36);
    /** @param {number} x @param {number} up @param {number} z @returns {Vector3} */
    const at = (x, up, z) => ({ ...inWorld(plan, x, z), y: highAt(x, z) + up });
    /** The name of a side as it is after the turn. @param {Place} way */
    const turned = (way) => sideOf(TURNS[plan.turn](way));
    /** @param {number} x @param {number} z */
    const isInside = (x, z) => x >= 0 && z >= 0 && x < SIZE && z < SIZE;
    /** @param {number} x @param {number} z */
    const isPath = (x, z) => (isInside(x, z) ? !maze.walls[x * SIZE + z] : z >= SIZE && (x === maze.entrance || x === maze.entrance + 1));

    const ground = new Blocks(), air = [], taken = new Set();
    for (let i = 0; i < WIDE * DEEP; i++) {
        const x = Math.floor(i / DEEP) + AREA.west, z = i % DEEP + AREA.north, isMaze = isInside(x, z), isWay = isPath(x, z);
        // In front of the maze and beside it the grass stays, unless the ground there becomes higher or lower
        const isLower = isGround(blockAt(dimension, at(x, 1, z))?.typeId ?? ""), isHigher = !isGround(blockAt(dimension, at(x, 0, z))?.typeId ?? "");
        if (isMaze || isWay || isLower || isHigher) {
            for (let up = CLEAR; up > 0; up--) {
                const place = at(x, up, z), type = blockAt(dimension, place)?.typeId ?? "";
                if (isGround(type) || isPlant(type) || isLeaves(type)) air.push(place);
                else if (up <= HIGH && type !== AIR && type !== STALKS) taken.add(`${x} ${z}`);
            }
            const isInner = x > 0 && z > 0 && x < SIZE - 1 && z < SIZE - 1;
            ground.put(at(x, 0, z), isInner && dice.chance(1 / DIRT) ? "minecraft:dirt" : isMaze || isWay ? "minecraft:coarse_dirt" : "minecraft:grass_block");
            for (let down = 1; down <= SOLID; down++) {
                const place = at(x, -down, z);
                if (!isGround(blockAt(dimension, place)?.typeId ?? "")) ground.put(place, "minecraft:dirt");
            }
        }
        if (i % 32 === 31) yield;
    }
    clear(dimension, air);
    ground.write(dimension, LIQUIDS);
    yield;

    const corn = Array.from({ length: HIGH }, () => new Blocks());
    for (let x = 0; x < SIZE; x++) for (let z = 0; z < SIZE; z++) {
        // Corn doesn't float above anything
        if (isPath(x, z) || taken.has(`${x} ${z}`)) continue;
        for (const [up, layer] of corn.entries()) layer.put(at(x, up + 1, z), STALKS, { "quality_of_life:height": up + 1, "quality_of_life:covered": up < HIGH - 1, "quality_of_life:ears": up === 1 && dice.chance(1 / EARS) });
    }
    for (const layer of corn) {
        layer.write(dimension, [STALKS]);
        yield;
    }

    const things = new Blocks();
    /** @param {Vector3} place */
    const hay = (place) => things.put(place, "minecraft:hay_block", { pillar_axis: "y" });
    /** @param {Vector3} place @param {Place} way where its face looks */
    const lantern = (place, way) => things.put(place, "minecraft:lit_pumpkin", { "minecraft:cardinal_direction": turned(way) });
    for (const x of [maze.entrance - 2, maze.entrance + 3]) {
        hay(at(x, 1, SIZE));
        lantern(at(x, 2, SIZE), { x: 0, z: 1 });
    }
    for (const { x, z, to } of maze.lanterns) lantern(at(x, 1, z), to);
    const [stack, light, chest] = maze.corners;
    for (const { x, z } of maze.corners) hay(at(x, 1, z));
    hay(at(stack.x, 2, stack.z));
    lantern(at(light.x, 2, light.z), maze.door);
    // On a bale no villager takes the barrel for a place to work at
    const barrel = at(chest.x, 2, chest.z);
    if (blockAt(dimension, barrel)?.typeId !== "minecraft:barrel") things.put(barrel, "minecraft:barrel", { facing_direction: FACES[turned({ x: MIDDLE - chest.x, z: 0 })] });
    // A scarecrow
    const body = at(MIDDLE, 2, MIDDLE);
    things.put(at(MIDDLE, 1, MIDDLE), "minecraft:oak_fence");
    hay(body);
    things.put({ ...body, y: body.y + 1 }, "minecraft:carved_pumpkin", { "minecraft:cardinal_direction": turned(maze.door) });
    for (const side of [1, -1]) {
        const arm = { ...at(MIDDLE + side * Math.abs(maze.door.z), 2, MIDDLE + side * Math.abs(maze.door.x)), y: body.y };
        things.put(arm, "minecraft:oak_fence", { [`minecraft:connection_${sideOf({ x: body.x - arm.x, z: body.z - arm.z })}`]: true });
    }
    things.write(dimension);
    fill(dimension, barrel, dice);
    const feet = at(maze.entrance, 1, SIZE + 3), beside = at(maze.entrance + 1, 1, SIZE + 3), sight = at(maze.entrance, 2, SIZE - 4), other = at(maze.entrance + 1, 2, SIZE - 4);
    /** Between two blocks, or on the higher one. @param {Vector3} a @param {Vector3} b @param {number} up */
    const between = (a, b, up) => {
        const [c, d] = a.y === b.y ? [a, b] : a.y > b.y ? [a, a] : [b, b];
        return { x: (c.x + d.x + 1) / 2, y: c.y + up, z: (c.z + d.z + 1) / 2 };
    };
    return { feet: between(feet, beside, 0), sight: between(sight, other, 0.5), middle: at(MIDDLE, 1, MIDDLE) };
}

/** Puts something into the barrel in the middle. @param {Dimension} dimension @param {Vector3} place @param {Dice} dice */
function fill(dimension, place, dice) {
    const slots = blockAt(dimension, place)?.getComponent("minecraft:inventory")?.container, loot = world.getLootTableManager(), table = loot.getLootTable(LOOT);
    if (!slots || !table || slots.emptySlotsCount < slots.size) return;
    const free = Array.from({ length: slots.size }, (_, i) => i);
    for (const stack of loot.generateLootFromTable(table) ?? []) slots.setItem(free.splice(dice.whole(0, free.length - 1), 1)[0], stack);
}
