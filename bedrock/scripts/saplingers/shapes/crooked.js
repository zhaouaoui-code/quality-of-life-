import { EAST, PART, SOUTH, UP, cell, isTrunk, round, xOf, yOf, zOf } from "../shape.js";

/** @typedef {import("../shape.js").Plant} Plant */
/** Where a curve is after this part of it, from 0 to 1. @typedef {(part: number) => number} Curve */

/** A trunk along a curve, which needs every block of its way. Returns its last block. @param {Plant} plant @param {number} from @param {number} steps @param {Curve} curve */
export function trunkAlong(plant, from, steps, curve) {
    const way = along(from, steps, curve);
    for (let i = 0; i < way.length; i++) plant.need(way[i], barkOf(from, way, i));
    return way[way.length - 1];
}

/**
 * Wood that ends where something is in its way. Returns its last block, which is the first if there was no room at all.
 * @param {Plant} plant @param {number} from @param {number} steps @param {Curve} curve
 */
export function branchAlong(plant, from, steps, curve) {
    const way = along(from, steps, curve);
    // What it should grow out of may itself have had no room.
    if (!isTrunk(plant.get(from))) {
        plant.lose(way.length);
        return from;
    }
    let end = from;
    for (let i = 0; i < way.length; i++) {
        if (!plant.branch(way[i], barkOf(from, way, i))) {
            plant.lose(way.length - i - 1);
            break;
        }
        end = way[i];
    }
    return end;
}

/** Where wood goes straight on, its bark runs the same way. At a bend there is bark on every side, or a cut end would show. @param {number} from @param {number[]} way @param {number} i */
function barkOf(from, way, i) {
    const step = way[i] - (i === 0 ? from : way[i - 1]);
    if (way[i + 1] !== way[i] + step) return PART.WOOD;
    return Math.abs(step) === EAST ? PART.LOG_X : Math.abs(step) === UP ? PART.LOG_Y : PART.LOG_Z;
}

/** The way of a curve in steps that touch each other with a whole side, without the block it starts from. @param {number} from @param {number} steps @param {Curve} curve */
export function along(from, steps, curve) {
    /** @type {number[]} */
    const way = [];
    let last = from;
    for (let i = 1; i <= steps; i++) {
        const to = curve(i / steps);
        while (last !== to) {
            const x = Math.sign(xOf(to) - xOf(last));
            const z = Math.sign(zOf(to) - zOf(last));
            last += x !== 0 ? x * EAST : z !== 0 ? z * SOUTH : Math.sign(yOf(to) - yOf(last)) * UP;
            way.push(last);
        }
    }
    return way;
}

/** The block at any point. @param {number} x @param {number} y @param {number} z */
export const blockOf = (x, y, z) => cell(round(x), round(y), round(z));
