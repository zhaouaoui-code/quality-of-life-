// A piece of land as plain numbers, so that a cave can be thought out without asking the game for every block.

/** The normal ores that a cave can have. */
export const ORES = ["coal", "copper", "iron", "gold", "redstone", "lapis", "diamond", "emerald"];
/** What lies somewhere. */
export const AIR = 0, ROCK = 1, SOIL = 2, WATER = 3, LAVA = 4, PLANT = 5, LEAVES = 6, LOG = 7,
    /** Dripstone, crystals, vines, chests and the like. It hangs on the rock or stands on it, and stays as it is. */
    DECOR = 8,
    /** Anything else. Perhaps somebody built it. */
    STRANGE = 9,
    /** Moss, clay and the like. Up in the grass it is soil, and deep down it belongs to a cave. */
    SOFT = 10,
    /** What caves of the game are made of besides rock: their moss and dripstone, geodes, the planks of mineshafts, the walls of monster rooms. It stays as it is. */
    BUILT = 11,
    /** Rails and the like, which nobody runs into. They stay as well. */
    LAID = 12,
    // And these are only ever put there by a cave
    CAVE = 13, FERRITE = 14, IRON = 15, THERMITE = 16, GRASS = 17, MOSS = 18, PETALS = 19, VINE = 20, POOL = 21, COBBLE = 22, MOSSY = 23,
    /** The first of the ores. The others follow. */
    ORE = 24;

const KINDS = ORE + ORES.length;
export const IS_SOLID = new Uint8Array(KINDS).fill(1, ORE);
for (const kind of [ROCK, SOIL, LOG, SOFT, BUILT, FERRITE, IRON, THERMITE, GRASS, MOSS, COBBLE, MOSSY]) IS_SOLID[kind] = 1;
/** What counts as the ground. On it there are only trees, plants and buildings. */
const IS_GROUND = new Uint8Array(KINDS);
for (const kind of [ROCK, SOIL, SOFT, IRON, THERMITE]) IS_GROUND[kind] = 1;
export const IS_OPEN = new Uint8Array(KINDS);
for (const kind of [AIR, PLANT, LAID, CAVE, PETALS, VINE]) IS_OPEN[kind] = 1;
/** How far one has to stay away when digging. */
const DISTANCES = new Uint8Array(KINDS);
for (const [kind, far] of [[WATER, 2], [LAVA, 2], [DECOR, 1], [STRANGE, 3], [BUILT, 1], [LAID, 1]]) DISTANCES[kind] = far;
/** How many blocks of earth there have to be below a tree. */
export const ROOTS = 4;
/** How far below the grass there is soil. */
const SOIL_DEPTH = 7;

export class Land {
    /** @param {{x: number, y: number, z: number}} from @param {{x: number, y: number, z: number}} size */
    constructor(from, size) {
        this.from = from;
        this.wide = size.x;
        this.high = size.y;
        this.deep = size.z;
        /** What is there. Blocks that are above each other are beside each other here. */
        this.cells = new Uint8Array(size.x * size.y * size.z).fill(ROCK);
        /** The same as it was read. The survey gives some of it another name. */
        this.found = this.cells;
        /** What a cave makes of it, or 0 where it changes nothing. */
        this.changes = new Uint8Array(this.cells.length);
        /** 1 where nothing may be dug out, because of water, lava and the like. 2 where nothing may be changed at all, because somebody may have built there. */
        this.taboo = new Uint8Array(this.cells.length);
        /** How high the topmost rock or soil of every column is. */
        this.ground = new Int16Array(size.x * size.z);
        /** Whether a tree stands on a column or right beside it. What holds it up has to stay. */
        this.rooted = new Uint8Array(size.x * size.z);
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

    /** Whether a tree needs it. @param {number} i */
    isRoot(i) {
        const y = i % this.high, column = (i - y) / this.high;
        return this.rooted[column] === 1 && y > this.ground[column] - ROOTS;
    }

    /** Whether somebody can stand there, with the feet in this block. @param {number} i */
    isPlace(i) {
        return IS_SOLID[this.kind(i - 1)] === 1 && IS_OPEN[this.kind(i)] === 1 && IS_OPEN[this.kind(i + 1)] === 1;
    }

    /** Whether a cave takes away ground or puts something in the way so near to a place. @param {{x: number, y: number, z: number}} place @param {number} far */
    turnsNear({ x, y, z }, far) {
        for (let a = x - far; a <= x + far; a++) for (let c = z - far; c <= z + far; c++) for (let b = y - far; b <= y + far; b++) {
            const i = this.at(a, b, c);
            if (this.has(a, b, c) && this.changes[i] && IS_SOLID[this.changes[i]] !== IS_SOLID[this.cells[i]]) return true;
        }
        return false;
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
        const { high, deep } = this, y = i % high, column = (i - y) / high, z = column % deep;
        return y === 0 || y === high - 1 || z === 0 || z === deep - 1 || column < deep || column >= this.ground.length - deep;
    }

    /** Works out where the ground is, and where a cave must not go. */
    * survey() {
        const { cells, ground, high } = this;
        for (let column = 0; column < ground.length; column++) {
            let y = high - 1;
            const start = column * high;
            while (y > 0 && !IS_GROUND[cells[start + y]]) y--;
            ground[column] = y;
            if (column % 512 === 511) yield;
        }
        /** @param {number} i */
        const isDeep = (i) => i % high <= ground[Math.floor(i / high)] - SOIL_DEPTH;
        // To look for the next one of a kind takes the game no time, but a loop over all blocks takes long
        for (let i = cells.indexOf(SOIL), n = 0; i >= 0; i = cells.indexOf(SOIL, i + 1)) {
            // Lumps of dirt in the rock are as good as rock
            if (isDeep(i)) cells[i] = ROCK;
            if (++n % 2048 === 0) yield;
        }
        yield;
        for (let i = cells.indexOf(SOFT), n = 0; i >= 0; i = cells.indexOf(SOFT, i + 1)) {
            cells[i] = isDeep(i) ? BUILT : SOIL;
            if (++n % 2048 === 0) yield;
        }
        yield;
        for (let x = 1; x < this.wide - 1; x++) {
            for (let z = 1; z < this.deep - 1; z++) {
                const column = x * this.deep + z;
                if (cells[column * high + this.ground[column] + 1] !== LOG) continue;
                for (let a = -1; a <= 1; a++) this.rooted.fill(1, column + a * this.deep - 1, column + a * this.deep + 2);
            }
            if (x % 16 === 15) yield;
        }
        const [west, east, north, south, down, up] = this.steps;
        for (const [kind, far] of DISTANCES.entries()) {
            if (!far) continue;
            for (let i = cells.indexOf(kind), n = 0; i >= 0; i = cells.indexOf(kind, i + 1)) {
                if (cells[i + up] !== kind || cells[i + down] !== kind || cells[i + west] !== kind || cells[i + east] !== kind || cells[i + north] !== kind || cells[i + south] !== kind) this.forbid(i, kind);
                if (++n % 256 === 0) yield;
            }
            yield;
        }
    }

    /** @param {number} i @param {number} kind */
    forbid(i, kind) {
        const { taboo, wide, high, deep } = this, { x, y, z } = this.place(i), far = DISTANCES[kind];
        // Nothing runs upwards, so a cave may lie above a lake
        const lowest = Math.max(0, y - far), highest = Math.min(high - 1, kind === WATER ? y : y + far);
        const north = Math.max(0, z - far), south = Math.min(deep - 1, z + far), east = Math.min(wide - 1, x + far);
        for (let a = Math.max(0, x - far); a <= east; a++) {
            for (let c = north; c <= south; c++) {
                const from = (a * deep + c) * high;
                for (let b = lowest; b <= highest; b++) {
                    if (kind !== STRANGE) taboo[from + b] ||= 1;
                    // A box of old rock in the wall of a cave would catch the eye
                    else if ((a - x) ** 2 + (b - y) ** 2 + (c - z) ** 2 <= far * far + 2) taboo[from + b] = 2;
                }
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
