// Chance that always comes out the same for the same start, and noise made of it.

/** Mixes whole numbers to one that looks like chance. @param {number[]} numbers */
export function mix(...numbers) {
    let h = 0x9E3779B9;
    for (const n of numbers) {
        h = Math.imul(h ^ n, 0x85EBCA6B);
        h = Math.imul(h ^ h >>> 13, 0xC2B2AE35);
        h ^= h >>> 16;
    }
    return h >>> 0;
}

export class Dice {
    /** @param {number} start */
    constructor(start) {
        this.state = start >>> 0;
    }

    /** From 0 to just below 1. */
    roll() {
        this.state = this.state + 0x6D2B79F5 >>> 0;
        let t = this.state;
        t = Math.imul(t ^ t >>> 15, t | 1);
        t ^= t + Math.imul(t ^ t >>> 7, t | 61);
        return ((t ^ t >>> 14) >>> 0) / 2 ** 32;
    }

    /** @param {number} a @param {number} b */
    between(a, b) {
        return a + (b - a) * this.roll();
    }

    /** A whole number, both ends included. @param {number} a @param {number} b */
    whole(a, b) {
        return Math.floor(this.between(a, b + 1));
    }

    /** @param {number} share */
    chance(share) {
        return this.roll() < share;
    }

    /** @template T @param {T[]} list */
    pick(list) {
        return list[Math.floor(this.roll() * list.length)];
    }
}

/** How often the noise repeats, in blocks. Nobody sees that, because nothing but the edges of caves is made of it. */
const SIDE = 32;

/** Soft noise from -1 to 1, with lumps of so many blocks. They have to be 2, 4, 8 or 16. @param {Dice} dice @param {number} lump */
export function* makeNoise(dice, lump) {
    const n = SIDE / lump, corners = Float32Array.from({ length: n * n * n }, () => dice.between(-1, 1));
    const noise = new Float32Array(SIDE * SIDE * SIDE);
    /** @param {number} x @param {number} y @param {number} z */
    const corner = (x, y, z) => corners[((x % n) * n + z % n) * n + y % n];
    const soft = Array.from({ length: lump }, (_, i) => (i / lump) ** 2 * (3 - 2 * i / lump));
    for (let x = 0; x < n; x++) {
        for (let z = 0; z < n; z++) {
            for (let y = 0; y < n; y++) {
                const c = [corner(x, y, z), corner(x, y + 1, z), corner(x, y, z + 1), corner(x, y + 1, z + 1), corner(x + 1, y, z), corner(x + 1, y + 1, z), corner(x + 1, y, z + 1), corner(x + 1, y + 1, z + 1)];
                for (let i = 0; i < lump; i++) {
                    const a = c.slice(0, 4).map((from, k) => from + (c[k + 4] - from) * soft[i]);
                    for (let k = 0; k < lump; k++) {
                        const low = a[0] + (a[2] - a[0]) * soft[k], high = a[1] + (a[3] - a[1]) * soft[k];
                        const at = ((x * lump + i) * SIDE + z * lump + k) * SIDE + y * lump;
                        for (let j = 0; j < lump; j++) noise[at + j] = low + (high - low) * soft[j];
                    }
                }
            }
            yield;
        }
    }
    return noise;
}

/** Where the noise for a block stands in it. @param {number} x @param {number} y @param {number} z */
export const noiseAt = (x, y, z) => ((x & SIDE - 1) * SIDE + (z & SIDE - 1)) * SIDE + (y & SIDE - 1);
