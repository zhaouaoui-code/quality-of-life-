// Reads a piece of the world into plain numbers, one for each block. To ask the game for a single block takes about as long as to ask it how many blocks of some kind are in a box,
// so boxes are cut into smaller ones as long as they have something of everything, and only what is left is looked at block by block.
import { BlockVolume } from "@minecraft/server";

/** @typedef {import("@minecraft/server").BlockFilter} BlockFilter */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** Blocks that are above each other are beside each other in the cells. @typedef {{from: Vector3, wide: number, high: number, deep: number, cells: Uint8Array, at(x: number, y: number, z: number): number}} Land */
/** A part of the land, counted from its corner. @typedef {{x: number, y: number, z: number, wide: number, high: number, deep: number}} Box */

/** In blocks: a section of the game, and boxes that aren't cut any more. */
const SECTION = 16, SMALLEST = 4;
/** With so many blocks or fewer it is faster to go through them than to cut their box. */
const FEW = 40;
/** @type {BlockFilter} */
const AIR = { includeTypes: ["minecraft:air"] }, NO_AIR = { excludeTypes: ["minecraft:air"] };

/** @param {number} length @returns {[start: number, length: number][]} */
const halves = (length) => (length > SMALLEST ? [[0, length >> 1], [length >> 1, length - (length >> 1)]] : [[0, length]]);
/** @param {Box} box @returns {Box[]} */
const cut = ({ x, y, z, wide, high, deep }) => halves(wide).flatMap(([a, wide]) => halves(deep).flatMap(([c, deep]) => halves(high).map(([b, high]) => ({ x: x + a, y: y + b, z: z + c, wide, high, deep }))));

class Reader {
    /** @param {Dimension} dimension @param {Land} land */
    constructor(dimension, land) {
        this.dimension = dimension;
        this.land = land;
    }

    /** @param {Box} box */
    volume({ x, y, z, wide, high, deep }) {
        const { from } = this.land;
        return new BlockVolume({ x: from.x + x, y: from.y + y, z: from.z + z }, { x: from.x + x + wide - 1, y: from.y + y + high - 1, z: from.z + z + deep - 1 });
    }

    /** @param {Box} box @param {number} kind */
    fill({ x, y, z, wide, high, deep }, kind) {
        const { land } = this;
        for (let a = x; a < x + wide; a++) {
            for (let c = z; c < z + deep; c++) {
                const start = land.at(a, y, c);
                land.cells.fill(kind, start, start + high);
            }
        }
    }

    /** @param {import("@minecraft/server").ListBlockVolume} blocks @param {number} kind */
    set(blocks, kind) {
        const { land } = this, { cells, from } = land;
        for (const { x, y, z } of blocks.getBlockLocationIterator()) cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
    }

    /** Marks all blocks of some types. @param {Box} box @param {BlockFilter} filter @param {number} kind @returns {Generator<void, void, void>} */
    * mark(box, filter, kind) {
        const blocks = this.dimension.getBlocks(this.volume(box), filter, true), count = blocks.getCapacity();
        if (count === box.wide * box.high * box.deep) this.fill(box, kind);
        else if (count > FEW && box.wide > SMALLEST) for (const part of cut(box)) yield* this.mark(part, filter, kind);
        else if (count) this.set(blocks, kind);
        yield;
    }

    /** Marks where there is air and where there isn't. @param {Box} box @param {number} air @param {number} solid @returns {Generator<void, void, void>} */
    * markAir(box, air, solid) {
        const size = box.wide * box.high * box.deep, blocks = this.dimension.getBlocks(this.volume(box), NO_AIR, true), count = blocks.getCapacity();
        if (count === 0 || count === size) this.fill(box, count ? solid : air);
        else if (Math.min(count, size - count) > FEW && box.wide > SMALLEST) for (const part of cut(box)) yield* this.markAir(part, air, solid);
        else {
            const open = count > size / 2 ? this.dimension.getBlocks(this.volume(box), AIR, true) : undefined, isReal = open?.getCapacity() === size - count;
            this.fill(box, isReal ? solid : air);
            // Where there is water in some block of a section, the game calls all of its blocks air too
            this.set(open && isReal ? open : blocks, isReal ? air : solid);
        }
        yield;
    }
}

/**
 * Reads a piece of land that begins and ends with whole chunks. All of it has to be loaded.
 * @param {Dimension} dimension @param {Land} land its cells are written
 * @param {{air: number, rock: number, strange: number, rocks: string[], kinds: [kind: number, types: string[]][]}} names what is rock, everything else that is natural, in this order, and how the rest is called
 */
export function* readCells(dimension, land, { air, rock, strange, rocks, kinds }) {
    const reader = new Reader(dimension, land), plain = { excludeTypes: [...rocks, "minecraft:air"] }, natural = { excludeTypes: [...rocks, ...kinds.flatMap(([, types]) => types), "minecraft:air"] };
    const diag = {};
    for (let x = 0; x < land.wide; x += SECTION) {
        for (let z = 0; z < land.deep; z += SECTION) {
            for (let low = 0, next = 0; low < land.high; low = next) {
                // The game has sections of its own, and doesn't look at those that are empty
                next = Math.min(land.high, (Math.floor((land.from.y + low) / SECTION) + 1) * SECTION - land.from.y);
                const box = { x, y: low, z, wide: SECTION, high: next - low, deep: SECTION }, volume = reader.volume(box);
                yield* reader.markAir(box, air, rock);
                if (!dimension.containsBlock(volume, plain, true)) continue;
                for (const [kind, includeTypes] of kinds) if (dimension.containsBlock(volume, { includeTypes }, true)) yield* reader.mark(box, { includeTypes }, kind);
                if (dimension.containsBlock(volume, natural, true)) yield* reader.mark(box, natural, strange);
                if (dimension.containsBlock(volume, natural, true)) {
                    let n = 0;
                    const all = dimension.getBlocks(volume, natural, true), count = all.getCapacity(), every = Math.ceil(count / 20);
                    for (const at of all.getBlockLocationIterator()) if (n++ % every === 0) {
                        const { typeId } = dimension.getBlock(at);
                        diag[typeId] = (diag[typeId] ?? 0) + every;
                    }
                }
            }
        }
    }
    console.info(`[STRANGE] ${land.from.x} ${land.from.z} ${JSON.stringify(Object.entries(diag).sort((a, b) => b[1] - a[1]).slice(0, 30))}`);
}
