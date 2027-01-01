/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @param {Vector3} a @param {Vector3} b @returns {Vector3} */
export const add = (a, b) => ({ x: a.x + b.x, y: a.y + b.y, z: a.z + b.z });
/** @param {Vector3} a @param {Vector3} b @returns {Vector3} a - b */
export const minus = (a, b) => ({ x: a.x - b.x, y: a.y - b.y, z: a.z - b.z });
/** @param {Vector3} a @param {number} n @returns {Vector3} */
export const times = (a, n) => ({ x: a.x * n, y: a.y * n, z: a.z * n });
/** @param {Vector3} a */
export const length = (a) => Math.hypot(a.x, a.y, a.z);
/** @param {Vector3} a @param {Vector3} b */
export const distance = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);
/** @param {Vector3} a @param {Vector3} b */
export const dot = (a, b) => a.x * b.x + a.y * b.y + a.z * b.z;
/** @param {Vector3} a @returns {Vector3} */
export function normalize(a) {
    const n = length(a);
    return n < 1e-6 ? { x: 0, y: 0, z: 0 } : times(a, 1 / n);
}
/** The block that a place is in. @param {Vector3} a @returns {Vector3} */
export const floor = (a) => ({ x: Math.floor(a.x), y: Math.floor(a.y), z: Math.floor(a.z) });
/** The middle of a block. @param {Vector3} a @returns {Vector3} */
export const middle = (a) => ({ x: Math.floor(a.x) + 0.5, y: Math.floor(a.y) + 0.5, z: Math.floor(a.z) + 0.5 });
/** @param {Vector3} a */
export const key = (a) => `${a.x},${a.y},${a.z}`;
/** @type {Record<"up" | "down" | "north" | "south" | "east" | "west", Vector3>} */
export const SIDES = {
    up: { x: 0, y: 1, z: 0 }, down: { x: 0, y: -1, z: 0 }, north: { x: 0, y: 0, z: -1 }, south: { x: 0, y: 0, z: 1 }, east: { x: 1, y: 0, z: 0 }, west: { x: -1, y: 0, z: 0 },
};
/** The way that somebody looks. @param {import("@minecraft/server").Entity} entity */
export const eyes = (entity) => entity.getHeadLocation();
