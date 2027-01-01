// A piece of land as plain numbers, so that a cave can be thought out without asking the game for every block.

/** What lies somewhere. Everything from FERRITE on is only ever put there by a cave. */
export const AIR = 0, ROCK = 1, SOIL = 2, WATER = 3, LAVA = 4, PLANT = 5, LEAVES = 6, LOG = 7,
    /** Dripstone, geodes, vines and the like. It hangs on the rock and stays as it is. */
    DECOR = 8,
    /** Anything else. Perhaps somebody built it. */
    STRANGE = 9,
    FERRITE = 10, IRON = 11, THERMITE = 12, GRASS = 13, MOSS = 14, PETALS = 15, VINE = 16, POOL = 17, CAVE = 18;

const IS_SOLID = new Uint8Array(19);
for (const kind of [ROCK, SOIL, LOG, FERRITE, IRON, THERMITE, GRASS, MOSS]) IS_SOLID[kind] = 1;
const IS_OPEN = new Uint8Array(19);
for (const kind of [AIR, PLANT, PETALS, VINE, CAVE]) IS_OPEN[kind] = 1;

export class Land {
    /** @param {{x: number, y: number, z: number}} from @param {{x: number, y: number, z: number}} size */
    constructor(from, size) {
        this.from = from;
        this.wide = size.x;
        this.high = size.y;
        this.deep = size.z;
        /** What is there. Blocks that are above each other are beside each other here. */
        this.cells = new Uint8Array(size.x * size.y * size.z).fill(ROCK);
        /** What a cave makes of it, or 0 where it changes nothing. */
        this.changes = new Uint8Array(this.cells.length);
        /** 1 where nothing may be dug out, because of water, lava and the like. 2 where nothing may be changed at all, because somebody may have built there. */
        this.taboo = new Uint8Array(this.cells.length);
        /** How high the topmost rock or soil of every column is. */
        this.ground = new Int16Array(size.x * size.z);
        /** Whether a column belongs to the grove. */
        this.grove = new Uint8Array(size.x * size.z).fill(1);
    }

    /** @param {number} x @param {number} y @param {number} z */
    at(x, y, z) {
        return (x * this.deep + z) * this.high + y;
    }

    /** @param {number} x @param {number} y @param {number} z */
    has(x, y, z) {
        return x >= 0 && y >= 0 && z >= 0 && x < this.wide && y < this.high && z < this.deep;
    }

    /** What is there in the end. @param {number} i */
    kind(i) {
        return this.changes[i] || this.cells[i];
    }

    /** @param {number} i */
    isSolid(i) {
        return IS_SOLID[this.kind(i)] === 1;
    }

    /** @param {number} i */
    isOpen(i) {
        return IS_OPEN[this.kind(i)] === 1;
    }

    /** Whether somebody can stand there, with the feet in this block. @param {number} i */
    isPlace(i) {
        return IS_SOLID[this.kind(i - 1)] === 1 && IS_OPEN[this.kind(i)] === 1 && IS_OPEN[this.kind(i + 1)] === 1;
    }

    /** The steps to the blocks beside one: west, east, north, south, down, up. */
    get steps() {
        return [-this.deep * this.high, this.deep * this.high, -this.high, this.high, -1, 1];
    }

    /** @param {number} i */
    place(i) {
        const y = i % this.high, column = (i - y) / this.high, z = column % this.deep;
        return { x: (column - z) / this.deep, y, z };
    }

    /** Whether a block is at the edge of this piece of land. @param {number} i */
    isEdge(i) {
        const { x, y, z } = this.place(i);
        return x === 0 || y === 0 || z === 0 || x === this.wide - 1 || y === this.high - 1 || z === this.deep - 1;
    }

    /** Works out where the ground is, and where a cave must not go. */
    * survey() {
        const { cells, high } = this;
        for (let column = 0; column < this.ground.length; column++) {
            let y = high - 1;
            const start = column * high;
            while (y > 0 && cells[start + y] !== ROCK && cells[start + y] !== SOIL) y--;
            this.ground[column] = y;
            // Lumps of dirt in the rock are as good as rock
            for (let low = y - 7; low >= 0; low--) if (cells[start + low] === SOIL) cells[start + low] = ROCK;
            if (column % 512 === 511) yield;
        }
        const steps = this.steps;
        for (let i = 0; i < cells.length; i++) {
            const kind = cells[i];
            if (kind === WATER || kind === LAVA || kind === DECOR || kind === STRANGE) {
                if (steps.some((step) => cells[i + step] !== kind)) this.forbid(i, kind);
            }
            if (i % 8192 === 8191) yield;
        }
    }

    /** @param {number} i @param {number} kind */
    forbid(i, kind) {
        const { x, y, z } = this.place(i);
        const far = kind === STRANGE ? 3 : kind === DECOR ? 1 : 2;
        // Nothing runs upwards, so a cave may lie above a lake
        const over = kind === WATER ? 0 : far;
        for (let a = Math.max(0, x - far); a <= Math.min(this.wide - 1, x + far); a++) {
            for (let c = Math.max(0, z - far); c <= Math.min(this.deep - 1, z + far); c++) {
                const from = this.at(a, 0, c);
                for (let b = Math.max(0, y - far); b <= Math.min(this.high - 1, y + over); b++) this.taboo[from + b] = Math.max(this.taboo[from + b], kind === STRANGE ? 2 : 1);
            }
        }
    }

    /** For every column the lowest ground so near to it. @param {number} far */
    * lowest(far) {
        const { wide, deep, ground } = this, rows = new Int16Array(ground.length), low = new Int16Array(ground.length);
        for (let x = 0; x < wide; x++) {
            for (let z = 0; z < deep; z++) {
                let least = Infinity;
                for (let c = Math.max(0, z - far); c <= Math.min(deep - 1, z + far); c++) least = Math.min(least, ground[x * deep + c]);
                rows[x * deep + z] = least;
            }
            if (x % 8 === 7) yield;
        }
        for (let x = 0; x < wide; x++) {
            for (let z = 0; z < deep; z++) {
                let least = Infinity;
                for (let a = Math.max(0, x - far); a <= Math.min(wide - 1, x + far); a++) least = Math.min(least, rows[a * deep + z]);
                low[x * deep + z] = least;
            }
            if (x % 8 === 7) yield;
        }
        return low;
    }
}
