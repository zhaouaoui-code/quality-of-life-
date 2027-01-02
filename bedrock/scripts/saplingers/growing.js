import { Direction, system, world } from "@minecraft/server";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { LOOK, blockFor, hangs, isHeld, isVine, needsHolder, placeOf, soundOf } from "./blocks.js";
import { absentIn, bodiesIn, livingIn, overlaps } from "./bodies.js";
import { canReplace, isDense, isLeafBlock, isStill, isWet, kindOf, standsIn } from "./kinds.js";
import { GROWTH_TICKS, REACH } from "./plan.js";
import { DEEPEST, EAST, HIGHEST, SOUTH, UP, cell, isLeaves, xOf, yOf, zOf } from "./shape.js";
import { FAR_ENOUGH, WAY, WayOut } from "./way_out.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./kinds.js").Kind} Kind */

const MAX_WAIT_TICKS = 20 * 60;
/** Whoever is this close to the middle of a plant could end up inside its foot. */
const FOOT = 7;
/** All plants together change no more blocks than this in a tick. */
const BLOCKS_PER_TICK = 300;
/** Looking for a way out takes long. With more people than this, the blocks around the trunk wait for the next tick. */
const WAYS_PER_TICK = 2;
const SAVE_TICKS = 20;
/** After so many errors a plant is given up, so that it does not stop the others for good. */
const MAX_ERRORS = 5;
/** Players move before the server hears about it, so blocks keep some distance from them. */
const ELBOW_ROOM = 0.25;
/** All of a chorus plant hangs on its lowest block, so that one doesn't wait for somebody who just stands beside it. */
const CLOSE = 0.02;
/** Saved for each plant: what it is made of, and how far it has come. */
const PLAN = "quality_of_life:plant_";
const PROGRESS = "quality_of_life:growth_";
const LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const CLIMBABLE = new Set(["minecraft:vine", "minecraft:weeping_vines", "minecraft:twisting_vines", "minecraft:cave_vines", "minecraft:cave_vines_body_with_berries", "minecraft:cave_vines_head_with_berries", "minecraft:ladder", "minecraft:scaffolding"]);

/** Plants that are growing now. @type {GrowingPlant[]} */
let growing = [];
/** @type {number | undefined} */
let clock;

/**
 * A tree or other plant that appears block by block, from the ground up. Blocks that would close around someone wait until they have moved away, and nobody
 * is shut in, so a growing plant never harms anyone. It waits while nobody is near, and goes on growing after the world was closed.
 */
class GrowingPlant {
    /** @param {number} id @param {Kind} kind @param {Dimension} dimension @param {Vector3} base @param {import("./plan.js").Plan} plan */
    constructor(id, kind, dimension, base, plan) {
        this.id = id;
        this.kind = kind;
        this.dimension = dimension;
        this.base = base;
        this.plan = plan;
        this.age = 0;
        /** How many blocks had their turn. */
        this.next = 0;
        this.errors = 0;
        /** Blocks that had their turn while someone was in the way. @type {number[]} */
        this.waiting = [];
        /** Places that stay empty, because someone needs them to get out. @type {Set<number>} */
        this.leftOut = new Set();
        /** The solid blocks around the trunk that are still to come. @type {Set<number>} */
        this.foot = new Set();
        for (const [i, c] of plan.cells.entries()) if (!hangs(plan.looks[i]) && plan.looks[i] !== LOOK.DIRT && Math.max(Math.abs(xOf(c)), Math.abs(zOf(c))) <= FAR_ENOUGH + 2) this.foot.add(c);
        /** Everyone whose way out is open. @type {Set<string>} */
        this.safe = new Set();
        /** Whether that is everyone who is there now. */
        this.isOpen = false;
        const cells = plan.cells;
        this.low = placeOf(base, cell(-REACH, cells.reduce((low, c) => Math.min(low, yOf(c)), 0), -REACH));
        this.high = placeOf(base, cell(REACH + 1, cells.reduce((high, c) => Math.max(high, yOf(c)), 0) + 1, REACH + 1));
    }

    isLoaded() {
        const { x, y, z } = this.base;
        return [[0, 0], [-REACH, -REACH], [-REACH, REACH], [REACH, -REACH], [REACH, REACH]].every(([dx, dz]) => this.dimension.isChunkLoaded({ x: x + dx, y, z: z + dz }));
    }

    /** Returns true once the plant is complete. @param {number} blocks how many it may change */
    tick(blocks) {
        this.isOpen = this.keepWaysOpen();
        const bodies = bodiesIn(this.dimension, this.low, this.high, this.kind.ground === "chorus" ? CLOSE : ELBOW_ROOM);
        this.waiting = this.waiting.filter((i) => !this.place(i, bodies));
        const last = Math.min(this.plan.due[Math.min(this.age, this.plan.due.length - 1)], this.next + blocks);
        let newest = -1;
        for (; this.next < last; this.next++) {
            if (this.place(this.next, bodies)) newest = this.next;
            else this.waiting.push(this.next);
        }
        if (newest >= 0 && this.age % 3 === 0) this.show(newest);
        this.age++;
        return this.next === this.plan.cells.length && (this.waiting.length === 0 || this.age > MAX_WAIT_TICKS);
    }

    /** @param {number} newest */
    show(newest) {
        const age = Math.min(1, this.age / GROWTH_TICKS);
        const { x, y, z } = placeOf(this.base, this.plan.cells[newest]);
        playSound(this.dimension, soundOf(this.kind, this.plan.looks[newest]), this.base, { volume: 0.8, pitch: 0.7 + 0.7 * age });
        const near = () => 0.5 + (Math.random() + Math.random() + Math.random() - 1.5) * 1.2;
        for (let i = 0; i < 6; i++) showParticle(this.dimension, "minecraft:villager_happy", { x: x + near(), y: y + near(), z: z + near() });
    }

    /** Returns false if the block has to wait. @param {number} i @param {import("./bodies.js").Box[]} bodies */
    place(i, bodies) {
        const c = this.plan.cells[i];
        const look = this.plan.looks[i];
        const at = placeOf(this.base, c);
        const block = blockAt(this.dimension, at);
        if (!block) return false;
        if (this.leftOut.has(c)) return true;
        if (!this.isOpen && this.foot.has(c)) return false;
        if (look === LOOK.DIRT) {
            if (block.typeId === "minecraft:grass_block") block.setPermutation(blockFor(this.kind, look));
            return true;
        }
        // Someone built here in the meantime.
        if (!canReplace(this.kind, block)) return true;
        const isClimbable = CLIMBABLE.has(block.typeId);
        if (hangs(look)) {
            // Someone may be standing on these leaves, or climbing on these vines.
            if (isLeafBlock(block) || isWet(block) || isClimbable && !isVine(look)) return true;
        } else if (bodies.some((body) => overlaps(body, at, above(at, 1))) || isClimbable && this.isSomeoneBelow(at, bodies)) return false;
        if (needsHolder(look) && !isHeld(block, look)) return false;
        const hasWater = isLeaves(look) ? isWet(block) : look === LOOK.ROOT && isStill(block);
        block.setPermutation(blockFor(this.kind, look));
        if (hasWater) block.setWaterlogged(true);
        this.foot.delete(c);
        return true;
    }

    /** Whether someone is on the vines below a place, which would fall. @param {Vector3} at @param {import("./bodies.js").Box[]} bodies */
    isSomeoneBelow(at, bodies) {
        let low = at.y;
        while (CLIMBABLE.has(blockAt(this.dimension, { ...at, y: low - 1 })?.typeId ?? "")) low--;
        return bodies.some((body) => overlaps(body, { ...at, y: low }, above(at, 1)));
    }

    /** People walk on while the plant grows, so their way out is looked for again from wherever they are. Returns whether everybody has one. */
    keepWaysOpen() {
        if (this.foot.size === 0) return true;
        const moved = this.walkers().filter((walker) => !this.safe.has(walker.join()));
        if (moved.length === 0) return true;
        const wayOut = new WayOut((c) => wayAt(this.dimension, placeOf(this.base, c)), this.foot);
        for (const walker of moved.slice(0, WAYS_PER_TICK)) {
            const [start, height, width] = walker;
            for (const c of wayOut.find(start, height, width)) {
                this.leftOut.add(c);
                this.foot.delete(c);
            }
            this.safe.add(walker.join());
        }
        return moved.length <= WAYS_PER_TICK;
    }

    /** Everyone close to the plant, and the players who left the game there: where they are, and how many blocks high and wide their way out has to be. */
    walkers() {
        const { x, y, z } = this.base;
        const low = { x: x - FOOT, y: y - FOOT, z: z - FOOT };
        const high = { x: x + FOOT + 1, y: y + FOOT + 1, z: z + FOOT + 1 };
        /** @type {[number, number, number][]} */
        const walkers = absentIn(this.dimension, low, high).map((feet) => [this.startFor(feet, 1), 2, 1]);
        for (const someone of livingIn(this.dimension, low, high)) {
            const { extent } = someone.getAABB();
            const isTall = someone.typeId === "minecraft:player" || someone.hasComponent("minecraft:is_baby") || extent.y > 0.5;
            const width = extent.x > 0.5 ? 2 : 1;
            let start = this.startFor(someone.location, width);
            // Whoever jumps is about to land.
            for (let drop = 0; drop < 2 && !someone.isOnGround && !this.isOnGround(start, width); drop++) start -= UP;
            walkers.push([start, isTall ? 2 : 1, width]);
        }
        return walkers;
    }

    /** @param {Vector3} feet @param {number} width */
    startFor(feet, width) {
        const corner = (width - 1) / 2;
        const { x, y, z } = standsIn({ x: feet.x - corner, y: feet.y, z: feet.z - corner });
        const height = Math.min(HIGHEST - 4, Math.max(DEEPEST + 4, y - this.base.y));
        return cell(x - this.base.x, height, z - this.base.z);
    }

    /** @param {number} start @param {number} width */
    isOnGround(start, width) {
        for (let x = 0; x < width; x++) for (let z = 0; z < width; z++) if (wayAt(this.dimension, placeOf(this.base, start - UP + x * EAST + z * SOUTH)) !== WAY.OPEN) return true;
        return false;
    }

    savePlan() {
        const { cells, looks, due } = this.plan;
        let blocks = "";
        for (const [i, c] of cells.entries()) {
            const number = c * 64 + looks[i];
            for (let shift = 18; shift >= 0; shift -= 6) blocks += LETTERS[(number >> shift) & 63];
        }
        world.setDynamicProperty(PLAN + this.id, JSON.stringify({ kind: this.kind.id, dimension: this.dimension.id, base: this.base, due, blocks }));
    }

    saveProgress() {
        world.setDynamicProperty(PROGRESS + this.id, JSON.stringify({ age: this.age, next: this.next, waiting: this.waiting, leftOut: [...this.leftOut] }));
    }

    forget() {
        world.setDynamicProperty(PLAN + this.id);
        world.setDynamicProperty(PROGRESS + this.id);
    }

    /** What was saved of a plant, or undefined if it makes no sense. @param {number} id */
    static load(id) {
        try {
            const { kind: name, dimension, base, due, blocks } = JSON.parse(String(world.getDynamicProperty(PLAN + id)));
            const kind = kindOf(name);
            if (!kind) return undefined;
            const cells = [];
            const looks = [];
            for (let i = 0; i < blocks.length; i += 4) {
                let number = 0;
                for (let k = 0; k < 4; k++) number = number * 64 + LETTERS.indexOf(blocks[i + k]);
                cells.push(number >> 6);
                looks.push(number & 63);
            }
            const plant = new GrowingPlant(id, kind, world.getDimension(dimension), base, { cells, looks, due });
            const progress = world.getDynamicProperty(PROGRESS + id);
            if (typeof progress === "string") {
                const { age, next, waiting, leftOut } = JSON.parse(progress);
                plant.age = age;
                plant.next = next;
                plant.waiting = waiting;
                plant.leftOut = new Set(leftOut);
                for (const c of plant.leftOut) plant.foot.delete(c);
            }
            return plant;
        } catch {
            return undefined;
        }
    }
}

/** @param {Vector3} at @param {number} up */
const above = (at, up) => ({ x: at.x + 1, y: at.y + up, z: at.z + 1 });

const COFFEE_GATE_OPEN = /** @type {any} */ ("quality_of_life:open");

/** What a place is for somebody who wants to walk there. @param {Dimension} dimension @param {Vector3} at */
export function wayAt(dimension, at) {
    const block = blockAt(dimension, at);
    if (!block) return WAY.BLOCKED;
    if (block.isAir) return WAY.OPEN;
    const { typeId } = block;
    // Gates and doors can be opened, but nobody walks on a closed gate.
    if (typeId.endsWith("fence_gate")) return block.permutation.getState("open_bit") ?? block.permutation.getState(COFFEE_GATE_OPEN) ? WAY.OPEN : WAY.TOO_HIGH;
    if (typeId.endsWith("fence") || typeId.endsWith("_wall")) return WAY.BLOCKED | WAY.TOO_HIGH;
    return isSolid(block) ? WAY.BLOCKED : WAY.OPEN;
}

/** Whether a block is in the way of somebody, unlike a flower, a carpet or anything else that one simply walks over. Doors and trapdoors are not. @param {Block} block */
function isSolid(block) {
    if (block.isAir) return false;
    const { dimension, x, y, z } = block;
    // From right below its top to its bottom, so that the blocks above and below play no role.
    const hit = dimension.getBlockFromRay({ x: x + 0.5, y: y + 0.999, z: z + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: false });
    return hit !== undefined && hit.block.y === y && (hit.face !== Direction.Up || hit.faceLocation.y === 0 || hit.faceLocation.y >= 0.5);
}

/** Grows a plan over a few seconds. @param {Kind} kind @param {Dimension} dimension @param {Vector3} base @param {import("./plan.js").Plan} plan */
export function grow(kind, dimension, base, plan) {
    const id = 1 + Math.max(0, ...savedPlants(), ...growing.map((plant) => plant.id));
    const plant = new GrowingPlant(id, kind, dimension, base, plan);
    plant.savePlan();
    growing.push(plant);
    wake();
    // The foot of the plant takes the place of the saplinger at once.
    tick();
}

const savedPlants = () => world.getDynamicPropertyIds().filter((id) => id.startsWith(PLAN)).map((id) => Number(id.slice(PLAN.length)));

function wake() {
    clock ??= system.runInterval(tick, 1);
}

function tick() {
    const blocks = Math.ceil(BLOCKS_PER_TICK / Math.max(1, growing.length));
    growing = growing.filter((plant) => {
        try {
            if (!plant.isLoaded()) return true;
            if (!plant.tick(blocks)) {
                if (plant.age % SAVE_TICKS === 0) plant.saveProgress();
                return true;
            }
        } catch (error) {
            console.error(`Armors, Mushrooms, and Conveniences: ${error} ${error instanceof Error ? error.stack : ""}`);
            if (++plant.errors < MAX_ERRORS) return true;
        }
        plant.forget();
        return false;
    });
    if (growing.length === 0 && clock !== undefined) {
        system.clearRun(clock);
        clock = undefined;
    }
}

/** Goes on with the plants that were growing when the world was closed. */
export function resume() {
    growing = savedPlants().flatMap((id) => GrowingPlant.load(id) ?? []);
    if (growing.length > 0) wake();
}

/** Moves a player who came back inside a trunk to the nearest place beside it. After a restart nobody knew of that spot. @param {Player} player */
export function leaveTrunk(player) {
    const { dimension } = player;
    const head = blockAt(dimension, player.getHeadLocation());
    if (player.getGameMode() === "Spectator" || !head || !isDense(head)) return;
    const { x, y, z } = standsIn(player.location);
    const places = [];
    for (let dx = -FOOT; dx <= FOOT; dx++) for (let dy = -FOOT; dy <= FOOT; dy++) for (let dz = -FOOT; dz <= FOOT; dz++) places.push({ x: x + dx, y: y + dy, z: z + dz, far: Math.abs(dx) + Math.abs(dy) + Math.abs(dz) });
    places.sort((one, other) => one.far - other.far);
    const isFree = (/** @type {Vector3} */ at) => {
        const block = blockAt(dimension, at);
        return block !== undefined && !isWet(block) && !isSolid(block);
    };
    const place = places.find((at) => isFree(at) && isFree({ ...at, y: at.y + 1 }) && (wayAt(dimension, { ...at, y: at.y - 1 }) & WAY.BLOCKED) !== 0);
    if (place) player.teleport({ x: place.x + 0.5, y: place.y, z: place.z + 0.5 });
}
