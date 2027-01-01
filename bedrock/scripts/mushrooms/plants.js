// A plan of everything that a tree or a giant fungus changes, so that it can look for room before anything grows.
import { BlockPermutation, Player, system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { key } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";
import { blocks, isReplaceable, replace } from "./ground.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{place: Vector3, type: string, permutation: BlockPermutation, solid: boolean}} Part */

/** What trees push aside, besides leaves and the weak plants that anything replaces. */
const PUSHED_ASIDE = blocks(`
    dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley wither_rose
    torchflower closed_eyeblossom open_eyeblossom sunflower lilac rose_bush peony pitcher_plant firefly_bush seagrass water flowing_water`);
/** Players move before the server hears about it, so blocks keep some distance from them. */
const ELBOW_ROOM = 0.25;
/** How often blocks try again that somebody is in the way of, and after how many ticks they give up. */
const TRY_EVERY = 5;
const PATIENCE = 20 * 60;
/** How far from its foot a plant can reach. */
const REACH = 40;

/** Whether trees grow through this block. @param {Block} block */
export const givesWay = (block) => isReplaceable(block) || PUSHED_ASIDE.has(block.typeId) || block.typeId.endsWith("_leaves");

/** The space that somebody needs. @param {Entity} entity */
export function roomOf(entity) {
    const { center, extent } = entity.getAABB();
    const more = isPlayer(entity) ? ELBOW_ROOM : 0;
    const feet = center.y - extent.y;
    return {
        low: { x: center.x - extent.x - more, y: feet - more, z: center.z - extent.z - more },
        // enough for a player to stand up
        high: { x: center.x + extent.x + more, y: Math.max(feet + extent.y * 2, more ? feet + 1.8 : 0) + more, z: center.z + extent.z + more },
    };
}

/** Everybody alive in a part of the world. @param {Dimension} dimension @param {import("@minecraft/server").EntityQueryOptions} where */
export const living = (dimension, where) => dimension.getEntities({ ...where, excludeTypes: ["minecraft:item", "minecraft:xp_orb"] })
    .filter((entity) => (entity.getComponent("minecraft:health")?.currentValue ?? 0) > 0 && !(entity instanceof Player && entity.getGameMode() === "Spectator"));
/** @param {Dimension} dimension @param {Vector3} location @param {number} maxDistance */
export const livingNear = (dimension, location, maxDistance) => living(dimension, { location, maxDistance });

/** Whether somebody is in a block, or closer to it than a distance. @param {{low: Vector3, high: Vector3}} room @param {Vector3} place */
export const isIn = ({ low, high }, place, distance = 0) => low.x < place.x + 1 + distance && high.x > place.x - distance
    && low.y < place.y + 1 + distance && high.y > place.y - distance && low.z < place.z + 1 + distance && high.z > place.z - distance;

export class Plan {
    /** @param {Dimension} dimension @param {Vector3} foot */
    constructor(dimension, foot) {
        this.dimension = dimension;
        this.foot = foot;
        /** @type {Map<string, Part>} */
        this.parts = new Map();
        /** What was there before, as far as it has been looked at. Nothing is known about land that isn't loaded. @type {Map<string, {type: string, isFree: boolean}>} */
        this.world = new Map();
    }

    /** @param {Vector3} place */
    before(place) {
        const name = key(place);
        let known = this.world.get(name);
        if (!known) {
            const block = blockAt(this.dimension, place);
            known = block ? { type: block.typeId, isFree: givesWay(block) } : { type: "", isFree: false };
            this.world.set(name, known);
        }
        return known;
    }

    /** What will be there, if the plan changes it, or what is there now. @param {Vector3} place */
    typeAt(place) {
        return this.parts.get(key(place))?.type ?? this.before(place).type;
    }

    /** Whether the plant can grow into this place. Its own leaves give way, its wood doesn't. @param {Vector3} place */
    isFree(place) {
        const part = this.parts.get(key(place));
        if (part) return part.type.endsWith("_leaves");
        return this.before(place).isFree;
    }

    /** @param {Vector3} place @param {string} type @param {Record<string, string | number | boolean>} [states] @param {boolean} [solid] */
    put(place, type, states, solid = true) {
        this.parts.set(key(place), { place, type, permutation: BlockPermutation.resolve(type, states), solid });
    }

    /** Lets everything grow at once. Blocks that would close around somebody wait until they have moved away. */
    grow() {
        // from the ground up
        this.place([...this.parts.values()].sort((a, b) => a.place.y - b.place.y), system.currentTick + PATIENCE);
    }

    /** @param {Part[]} parts @param {number} end */
    place(parts, end) {
        const rooms = livingNear(this.dimension, this.foot, REACH).map(roomOf);
        const waiting = parts.filter((part) => {
            const block = blockAt(this.dimension, part.place);
            // somebody built here in the meantime
            if (!block || (!givesWay(block) && block.typeId !== this.before(part.place).type)) return false;
            if (part.solid && givesWay(block) && rooms.some((room) => isIn(room, part.place))) return true;
            replace(block, part.permutation);
            return false;
        });
        if (waiting.length && system.currentTick < end) system.runTimeout(() => this.place(waiting, end), TRY_EVERY);
    }
}
