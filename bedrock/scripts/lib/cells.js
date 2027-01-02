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
/** So many blocks of a list are written in one step. */
const SOME = 64;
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

    /** Whether a box is a section with the same block everywhere. Of all its blocks the game lists only one then. @param {Box} box */
    isSame(box) {
        return box.wide === SECTION && this.dimension.getBlocks(this.volume(box), {}, true).getCapacity() === 1;
    }

    /** @param {import("@minecraft/server").ListBlockVolume} blocks @param {number} kind @returns {Generator<void, void, void>} */
    * set(blocks, kind) {
        const { land } = this, { cells, from } = land, places = blocks.getBlockLocationIterator();
        // To ask the game after each of them whether it was the last one takes long
        for (let left = blocks.getCapacity(); left > 0; left--) {
            const { x, y, z } = places.next().value;
            cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
            if (left % SOME === 0) yield;
        }
    }

    /** Marks all blocks of some types. @param {Box} box @param {BlockFilter} filter @param {number} kind @returns {Generator<void, void, void>} */
    * mark(box, filter, kind) {
        const blocks = this.dimension.getBlocks(this.volume(box), filter, true), count = blocks.getCapacity();
        if (count === box.wide * box.high * box.deep || count === 1 && this.isSame(box)) this.fill(box, kind);
        else if (count > FEW * box.wide * box.deep && box.wide > SMALLEST) for (const part of cut(box)) yield* this.mark(part, filter, kind);
        else if (count) yield* this.set(blocks, kind);
        yield;
    }

    /** Marks where there is air and where there isn't. What nobody knows may be called air too. @param {Box} box @param {number} air @param {number} solid @param {BlockFilter} unknown air, and what nobody knows @returns {Generator<void, void, void>} */
    * markAir(box, air, solid, unknown) {
        const size = box.wide * box.high * box.deep, blocks = this.dimension.getBlocks(this.volume(box), NO_AIR, true), count = blocks.getCapacity();
        if (!count || count === size || count === 1 && this.isSame(box)) this.fill(box, count ? solid : air);
        else if (Math.min(count, size - count) > FEW * box.wide * box.deep && box.wide > SMALLEST) for (const part of cut(box)) yield* this.markAir(part, air, solid, unknown);
        else {
            // Nobody can ask for air: where there is water in some block of a section, the game calls all of its blocks air too
            const isMostlySolid = count > size / 2;
            this.fill(box, isMostlySolid ? solid : air);
            yield* this.set(isMostlySolid ? this.dimension.getBlocks(this.volume(box), unknown, true) : blocks, isMostlySolid ? air : solid);
        }
        yield;
    }
}

/** A layer of the land that is as high as a section of the game. The game doesn't look at sections that are empty. @typedef {{low: number, high: number}} Layer */
/** @param {Land} land */
function layersOf({ from, high }) {
    /** @type {Layer[]} */
    const layers = [];
    for (let low = 0, next = 0; low < high; low = next) {
        next = Math.min(high, (Math.floor((from.y + low) / SECTION) + 1) * SECTION - from.y);
        layers.push({ low, high: next - low });
    }
    return layers;
}

/** Which layers of the land have a cave with so much air where four chunks and two layers meet, and what is right above and below those. To ask that takes much less time than to read them. @param {Dimension} dimension @param {Land} land @param {number} least @returns {Generator<void, Layer[], void>} */
export function* layersWithRoom(dimension, land, least) {
    const reader = new Reader(dimension, land), layers = layersOf(land), wide = land.wide / SECTION, deep = land.deep / SECTION;
    /** How much air is in each section. @type {number[][]} */
    const air = [];
    for (const { low, high } of layers) {
        const counts = [];
        for (let i = 0; i < wide * deep; i++) {
            const box = { x: Math.floor(i / deep) * SECTION, y: low, z: i % deep * SECTION, wide: SECTION, high, deep: SECTION }, count = dimension.getBlocks(reader.volume(box), NO_AIR, true).getCapacity();
            counts.push(count === 1 && reader.isSame(box) ? 0 : SECTION * SECTION * high - count);
            yield;
        }
        air.push(counts);
    }
    const hasRoom = layers.slice(1).map((_, n) => air[n].some((_, i) => i % deep < deep - 1 && i < (wide - 1) * deep && [n, n + 1].reduce((sum, k) => sum + air[k][i] + air[k][i + 1] + air[k][i + deep] + air[k][i + deep + 1], 0) >= least));
    return layers.filter((_, n) => hasRoom.slice(Math.max(0, n - 2), n + 2).includes(true));
}

/**
 * Reads a piece of land that begins and ends with whole chunks. All of it has to be loaded.
 * @param {Dimension} dimension @param {Land} land its cells are written
 * @param {{air: number, rock: number, strange: number, rocks: string[], kinds: [kind: number, types: string[]][]}} names what is rock, everything else that is natural, in this order, and how the rest is called
 * @param {Layer[]} [layers] only those are read
 */
export function* readCells(dimension, land, { air, rock, strange, rocks, kinds }, layers = layersOf(land)) {
    const reader = new Reader(dimension, land), plain = { excludeTypes: [...rocks, "minecraft:air"] }, known = [...rocks, ...kinds.flatMap(([, types]) => types)], natural = { excludeTypes: [...known, "minecraft:air"] }, unknown = { excludeTypes: known };
    for (let x = 0; x < land.wide; x += SECTION) {
        for (let z = 0; z < land.deep; z += SECTION) {
            for (const { low, high } of layers) {
                const box = { x, y: low, z, wide: SECTION, high, deep: SECTION }, volume = reader.volume(box);
                yield* reader.markAir(box, air, rock, unknown);
                if (!dimension.containsBlock(volume, plain, true)) continue;
                for (const [kind, includeTypes] of kinds) if (dimension.containsBlock(volume, { includeTypes }, true)) yield* reader.mark(box, { includeTypes }, kind);
                if (dimension.containsBlock(volume, natural, true)) yield* reader.mark(box, natural, strange);
            }
        }
    }
}
