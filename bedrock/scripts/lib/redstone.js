// What blocks of our own hear of redstone. Whenever such a block changes, the game joins it to the redstone beside it anew. Until then its power is given as 0, and nobody tells when it becomes something else.
// And if land with redstone on it is unloaded just then, its power stays as it was until the block changes again. So everything here also looks at what is beside a block.
import { system } from "@minecraft/server";
import { blockAt } from "./places.js";
import { key } from "./vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{other: Block, way: string}} Neighbor A block and on which side it is. */

/** These only give power to what is in front of them. */
const GIVES_AHEAD = /(repeater|comparator|observer)$/;
/** These use power or lead it past, and only the game knows whether the block beside them gets some of it. */
const IS_UNSURE = /(redstone_wire|door|gate|lamp|piston|dispenser|dropper|hopper|golden_rail|activator_rail|tnt|noteblock|bell|bulb|crafter|command_block|structure_block|_shelf|head|skull|lightning_rod|dripleaf)$|^(?!minecraft:)/;

/** @param {Block} block */
export const hasPower = (block) => (block.getRedstonePower() ?? 0) > 0;

/** Whether the power of a neighbor reaches us for sure. Most things give it to all sides, and so does a stone with a lever on its back. @param {Neighbor} neighbor */
function gives({ other: { typeId, permutation }, way }) {
    if (GIVES_AHEAD.test(typeId)) return (permutation.getState("minecraft:cardinal_direction") ?? permutation.getState("minecraft:facing_direction")) === way;
    // A torch gives nothing to what it stands on
    return !IS_UNSURE.test(typeId) && !(way === "up" && typeId.endsWith("redstone_torch"));
}

const JOINS_IN = 3, WATCH_FOR = 12;

/** A name for the place of a block. @param {Block} block */
export const nameOf = ({ dimension, location }) => `${dimension.id} ${key(location)}`;

/** Looks at the signal of blocks in every tick for a moment after they have changed or something beside them has, so that they don't miss a quick one. */
export class Watch {
    /** @param {(block: Block) => void} look Something else may have taken the place of the block meanwhile. */
    constructor(look) {
        this.look = look;
        /** @type {Map<string, {dimension: import("@minecraft/server").Dimension, location: import("@minecraft/server").Vector3, joined: number, until: number}>} */
        this.blocks = new Map();
        this.isLooking = false;
    }

    /** @param {Block} block @param {boolean} [hasChanged] whether the block itself has changed just now */
    start(block, hasChanged = false) {
        const { dimension, location } = block, name = nameOf(block), now = system.currentTick;
        this.blocks.set(name, { dimension, location, joined: hasChanged ? now + JOINS_IN : this.blocks.get(name)?.joined ?? now, until: now + WATCH_FOR });
        if (!hasChanged) this.look(block);
        if (!this.isLooking) system.run(() => this.lookAtAll());
        this.isLooking = true;
    }

    /** Whether a block gets power from its neighbors, or undefined as long as nobody can tell. @param {Block[]} parts all blocks that belong to it, the one that is watched first @param {Neighbor[]} neighbors */
    isPowered(parts, neighbors) {
        const powered = neighbors.filter(({ other }) => hasPower(other));
        if (!powered.length) return false;
        if (powered.some(gives) || parts.some(hasPower)) return true;
        return (this.blocks.get(nameOf(parts[0]))?.joined ?? 0) <= system.currentTick ? false : undefined;
    }

    lookAtAll() {
        this.isLooking = this.blocks.size > 0;
        if (!this.isLooking) return;
        system.run(() => this.lookAtAll());
        const now = system.currentTick;
        for (const [name, { dimension, location, until }] of [...this.blocks]) {
            const block = blockAt(dimension, location);
            if (!block || until <= now) this.blocks.delete(name);
            if (block) this.look(block);
        }
    }
}
