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
/** To look at a few blocks takes as long as to count those in a box. With so many or fewer in each column of a box it is faster to go through them than to cut it. */
const FEW = 3;
/** @type {BlockFilter} */
const NO_AIR = { excludeTypes: ["minecraft:air"] };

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
        else if (count > FEW * box.wide * box.deep && box.wide > SMALLEST) for (const part of cut(box)) yield* this.mark(part, filter, kind);
        else if (count) this.set(blocks, kind);
        yield;
    }

    /** Marks where there is air and where there isn't. What nobody knows may be called air too. @param {Box} box @param {number} air @param {number} solid @param {BlockFilter} unknown air, and what nobody knows @returns {Generator<void, void, void>} */
    * markAir(box, air, solid, unknown) {
        const size = box.wide * box.high * box.deep, blocks = this.dimension.getBlocks(this.volume(box), NO_AIR, true), count = blocks.getCapacity();
        if (!count || count === size) this.fill(box, count ? solid : air);
        else if (Math.min(count, size - count) > FEW * box.wide * box.deep && box.wide > SMALLEST) for (const part of cut(box)) yield* this.markAir(part, air, solid, unknown);
        else {
            // Nobody can ask for air: where there is water in some block of a section, the game calls all of its blocks air too
            const isMostlySolid = count > size / 2;
            this.fill(box, isMostlySolid ? solid : air);
            this.set(isMostlySolid ? this.dimension.getBlocks(this.volume(box), unknown, true) : blocks, isMostlySolid ? air : solid);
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
    const ofType = new Map([...rocks.map((type) => /** @type {[string, number]} */ ([type, rock])), ...kinds.flatMap(([kind, types]) => types.map((type) => /** @type {[string, number]} */ ([type, kind]))), ["minecraft:air", air]]);
    const reader = new Reader(dimension, land), plain = { excludeTypes: [...rocks, "minecraft:air"] }, known = [...rocks, ...kinds.flatMap(([, types]) => types)], natural = { excludeTypes: [...known, "minecraft:air"] }, unknown = { excludeTypes: known };
    for (let x = 0; x < land.wide; x += SECTION) {
        for (let z = 0; z < land.deep; z += SECTION) {
            for (let low = 0, next = 0; low < land.high; low = next) {
                // The game has sections of its own, and doesn't look at those that are empty
                next = Math.min(land.high, (Math.floor((land.from.y + low) / SECTION) + 1) * SECTION - land.from.y);
                const box = { x, y: low, z, wide: SECTION, high: next - low, deep: SECTION }, volume = reader.volume(box);
                {
                    const first = dimension.containsBlock(volume, NO_AIR, true), count = dimension.getBlocks(volume, NO_AIR, true).getCapacity(), size = 256 * box.high, kind = dimension.getBlock(volume.from)?.typeId;
                    if (kind !== "minecraft:air" && count < 256) {
                        /** @type {Record<string, number>} */
                        const types = {};
                        for (const at of volume.getBlockLocationIterator()) { const type = dimension.getBlock(at)?.typeId ?? "nothing"; types[type] = (types[type] ?? 0) + 1; }
                        console.info(`[CHECK] ${JSON.stringify({ volume: [volume.from, volume.to], first, count, size, kind, types, plain: dimension.containsBlock(volume, plain, true), stone: dimension.getBlocks(volume, { includeTypes: ["minecraft:stone"] }, true).getCapacity(), air: dimension.getBlocks(volume, { includeTypes: ["minecraft:air"] }, true).getCapacity(), unknown: dimension.getBlocks(volume, unknown, true).getCapacity(), again: [dimension.containsBlock(volume, NO_AIR, true), dimension.getBlocks(volume, NO_AIR, true).getCapacity(), dimension.getBlocks(volume, {}, true).getCapacity()] })}`);
                    }
                }
                // In a section that is the same everywhere the game finds nothing at all, whatever it is made of
                if (!dimension.containsBlock(volume, NO_AIR, true)) {
                    reader.fill(box, ofType.get(dimension.getBlock(volume.from)?.typeId ?? "") ?? strange);
                    yield;
                    continue;
                }
                yield* reader.markAir(box, air, rock, unknown);
                if (!dimension.containsBlock(volume, plain, true)) continue;
                for (const [kind, includeTypes] of kinds) if (dimension.containsBlock(volume, { includeTypes }, true)) yield* reader.mark(box, { includeTypes }, kind);
                if (dimension.containsBlock(volume, natural, true)) yield* reader.mark(box, natural, strange);
            }
        }
    }
}
