// The mushroom stems that the Shroomlord lets shoot up around people. He remembers each of them until it withers, and takes away only these:
// the stems of his hut and those that somebody put down are none of his business.
import { BlockPermutation, system } from "@minecraft/server";
import { blockAt, playSound } from "../lib/places.js";
import { findGround } from "../lib/room.js";
import { middle } from "../lib/vectors.js";
import { bits, groundOf } from "./clouds.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, y: number, z: number, end: number}} Stem end: the tick in which it withers */

/** In ticks: each column withers after 6 to 9 seconds, at its own time. */
const MIN_LIFETIME = 130;
const MAX_LIFETIME = 180;
/** Ticks until the next block of a column grows. */
const GROWTH_TICKS = 2;
/** A column withers from its top to the ground, one block after so many ticks. */
const WITHER_TICKS = 3;
/** So many at once at most. */
const MAX = 96;
/** Once around somebody, without the corners. Only every second one of these grows, or nobody could see through. */
const RING = [[-1, -2], [0, -2], [1, -2], [2, -1], [2, 0], [2, 1], [1, 2], [0, 2], [-1, 2], [-2, 1], [-2, 0], [-2, -1]];
/** How far up and down it looks for ground on slopes. */
const MAX_STEP = 2;
/** In blocks: this much room is left around the line on which he sees somebody. */
const GAP = 0.3;
const STEM = "minecraft:mushroom_stem";

/** Whether a line goes through a box. @param {Vector3} from @param {Vector3} to @param {Vector3} low @param {Vector3} high */
export function crosses(from, to, low, high) {
    let start = 0, end = 1;
    for (const axis of /** @type {("x" | "y" | "z")[]} */ (["x", "y", "z"])) {
        const way = to[axis] - from[axis];
        if (Math.abs(way) < 1e-6) {
            if (from[axis] < low[axis] || from[axis] > high[axis]) return false;
            continue;
        }
        const a = (low[axis] - from[axis]) / way, b = (high[axis] - from[axis]) / way;
        start = Math.max(start, Math.min(a, b));
        end = Math.min(end, Math.max(a, b));
    }
    return start <= end;
}

export class GrownStems {
    /** @param {[x: number, y: number, z: number, left: number][]} [saved] */
    constructor(saved = []) {
        /** @type {Stem[]} */
        this.stems = saved.map(([x, y, z, left]) => ({ x, y, z, end: system.currentTick + left }));
        /** The tops of columns that still grow. These are not saved: the columns just end where they are then. @type {{stem: Stem, left: number, next: number}[]} */
        this.tips = [];
    }

    /** For saving: the time of the game begins anew every time that a world is opened, so this is how long each of them has left. */
    save() {
        return this.stems.map(({ x, y, z, end }) => [x, y, z, end - system.currentTick]);
    }

    /**
     * Lets columns shoot up in a ring around somebody, as far as there is ground and room.
     * @param {Dimension} dimension @param {Entity} victim
     * @param {Vector3} eyes those of the Shroomlord. No column grows between them and his victim, or he couldn't go on with his attacks
     */
    growAround(dimension, victim, eyes) {
        const feet = { x: Math.floor(victim.location.x), y: Math.floor(victim.location.y + 0.01), z: Math.floor(victim.location.z) };
        const head = victim.getHeadLocation();
        const start = Math.floor(Math.random() * RING.length);
        for (let i = 0; i < RING.length; i++) {
            const [x, z] = RING[(start + i) % RING.length];
            const place = findGround(dimension, { x: feet.x + x, y: feet.y, z: feet.z + z }, MAX_STEP);
            if (!place || this.isNextToAnother(place)) continue;
            if (crosses(eyes, head, { x: place.x - GAP, y: place.y - GAP, z: place.z - GAP }, { x: place.x + 1 + GAP, y: place.y + 3 + GAP, z: place.z + 1 + GAP })) continue;
            const stem = { ...place, end: system.currentTick + MIN_LIFETIME + Math.floor(Math.random() * (MAX_LIFETIME - MIN_LIFETIME + 1)) };
            if (!this.grow(dimension, stem)) continue;
            bits(dimension, { x: place.x + 0.5, y: place.y + 0.1, z: place.z + 0.5 }, groundOf(dimension, place), { amount: 12, wide: 0.45, high: 0.1 });
            this.tips.push({ stem, left: 1 + Math.floor(Math.random() * 2), next: system.currentTick + GROWTH_TICKS });
        }
    }

    /** So that there is always a gap between two of them, no matter how many spores hit someone. @param {Vector3} place */
    isNextToAnother(place) {
        return this.stems.some((stem) => Math.abs(stem.x - place.x) <= 1 && Math.abs(stem.z - place.z) <= 1);
    }

    /** @param {Dimension} dimension @param {Stem} stem */
    grow(dimension, stem) {
        const block = blockAt(dimension, stem);
        if (this.stems.length >= MAX || !block?.isAir || isOccupied(dimension, stem)) return false;
        block.setPermutation(BlockPermutation.resolve(STEM, { huge_mushroom_bits: 15 }));
        this.stems.push(stem);
        playSound(dimension, "dig.wood", middle(stem), { volume: 0.5, pitch: 0.7 + 0.3 * Math.random() });
        return true;
    }

    /** Every tick, for as long as he lives. @param {Dimension} dimension @returns {boolean} whether there are others now than before */
    tick(dimension) {
        if (!this.stems.length) return false;
        const now = system.currentTick, before = this.stems.length;
        let changed = false;
        this.stems = this.stems.filter((stem) => {
            const block = now >= stem.end || (now + stem.x + stem.z) % 10 === 0 ? blockAt(dimension, stem) : undefined;
            // He does it as soon as he can get there again.
            if (!block) return true;
            // Forgotten at once if somebody cut it down, because something could be built with stems of their own here.
            if (block.typeId === STEM && now < stem.end) return true;
            if (block.typeId === STEM) wither(block);
            return false;
        });
        for (const tip of [...this.tips]) {
            if (now < tip.next) continue;
            this.tips.splice(this.tips.indexOf(tip), 1);
            const above = { ...tip.stem, y: tip.stem.y + 1, end: tip.stem.end - WITHER_TICKS };
            // Unless it was cut down meanwhile.
            if (!this.stems.includes(tip.stem) || !this.grow(dimension, above)) continue;
            changed = true;
            if (tip.left > 1) this.tips.push({ stem: above, left: tip.left - 1, next: now + GROWTH_TICKS });
        }
        return changed || this.stems.length !== before;
    }

    /** When he is gone nobody else would do it. @param {Dimension} dimension */
    takeAll(dimension) {
        for (const stem of this.stems) {
            const block = blockAt(dimension, stem);
            if (block?.typeId === STEM) wither(block);
        }
        this.stems = [];
        this.tips = [];
    }
}

/** It falls apart, and nothing is left of it. @param {import("@minecraft/server").Block} block */
function wither(block) {
    const place = middle(block.location);
    bits(block.dimension, place, "stem", { amount: 20, wide: 0.5, high: 0.5, up: 2 });
    playSound(block.dimension, "dig.wood", place, { volume: 0.5, pitch: 0.8 });
    block.setType("minecraft:air");
}

/** Whether somebody is there. Items and arrows don't mind. @param {Dimension} dimension @param {Vector3} place */
function isOccupied(dimension, place) {
    return dimension.getEntities({ location: place, volume: { x: 1, y: 1, z: 1 }, excludeTypes: ["minecraft:item", "minecraft:xp_orb"] }).some((entity) => !entity.hasComponent("minecraft:projectile"));
}
