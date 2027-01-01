// Whenever a block changes, the game joins it to the redstone beside it anew. Until then its power is given as 0, and nobody tells when it becomes something else.
import { system } from "@minecraft/server";
import { blockAt } from "./places.js";
import { key } from "./vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */

const JOINS_IN = 3, WATCH_FOR = 12;

/** @param {Block} block */
const nameOf = ({ dimension, location }) => `${dimension.id} ${key(location)}`;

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

    /** Whether the power that the game gives for the block itself is right. @param {Block} block */
    knows(block) {
        return (this.blocks.get(nameOf(block))?.joined ?? 0) <= system.currentTick;
    }

    lookAtAll() {
        this.isLooking = this.blocks.size > 0;
        if (!this.isLooking) return;
        system.run(() => this.lookAtAll());
        const now = system.currentTick;
        for (const [name, { dimension, location, until }] of [...this.blocks]) {
            const block = blockAt(dimension, location);
            if (block) this.look(block);
            if (!block || until <= now) this.blocks.delete(name);
        }
    }
}
