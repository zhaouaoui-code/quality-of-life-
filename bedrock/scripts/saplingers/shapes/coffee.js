import { EAST, FULL_TURN, PART, SOUTH, UP, cell, round, xOf, yOf, zOf } from "../shape.js";
import { blockOf, branchAlong, trunkAlong } from "./crooked.js";

const FARTHEST_LEAVES = 9.9;
const STEMS = 3;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A coffee bush as big as a house. Several stems grow out of one foot and bend outwards, each to a height of its own, and on each of them long branches hang
 * down on all sides under their leaves and berries, like the water of a fountain.
 * @type {import("../shape.js").Artist}
 */
export function* coffee(plant) {
    plant.trunk(0, 1, 1);
    for (const side of [-1, 1]) {
        plant.root(side, 0, plant.whole(0, 1));
        plant.root(0, side, plant.whole(0, 1));
    }
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < STEMS; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.1, 0.1)) / STEMS;
        const foot = cell(0, 1, 0);
        const bend = stem(foot, around(angle, plant.between(2.5, 3), plant.whole(4, 5)));
        const fork = i === 0 ? trunkAlong(plant, foot, 24, bend) : branchAlong(plant, foot, 24, bend);
        const low = branchAlong(plant, fork, 24, stem(fork, around(angle - 0.3, plant.between(5.6, 6.4), plant.whole(6, 7))));
        drawFountain(plant, low, plant.between(3.7, 4.2));
        yield;
        const high = branchAlong(plant, fork, 24, stem(fork, around(angle + 0.8, plant.between(4.6, 5.4), plant.whole(10, 11))));
        drawFountain(plant, high, plant.between(3.8, 4.3));
        yield;
        if (i > 0) continue;
        // One of them goes on up over the middle. It can't do without that one.
        const top = trunkAlong(plant, fork, 24, stem(fork, around(angle, plant.between(0.5, 1.4), plant.whole(13, 14))));
        drawFountain(plant, top, plant.between(4.3, 4.8));
        yield;
    }
}

/** Goes out first and then up. @param {number} from @param {number} to @returns {import("./crooked.js").Curve} */
const stem = (from, to) => (part) => {
    const out = part ** 0.75;
    return blockOf(xOf(from) + (xOf(to) - xOf(from)) * out, yOf(from) + (yOf(to) - yOf(from)) * part ** 1.2, zOf(from) + (zOf(to) - zOf(from)) * out);
};

/** @param {number} angle @param {number} distance @param {number} height */
const around = (angle, distance, height) => blockOf(Math.cos(angle) * distance, height, Math.sin(angle) * distance);

/** A bell of leaves on thin branches, whose ends hang down further than what is between them. @param {Plant} plant @param {number} end @param {number} wide */
function drawFountain(plant, end, wide) {
    const branches = plant.whole(5, 7);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < branches; i++) {
        const angle = turn + FULL_TURN * i / branches;
        branchAlong(plant, end, 8, (part) => end + round(Math.cos(angle) * wide * 0.6 * part) * EAST + Math.floor(-2.4 * part * part * 0.36) * UP + round(Math.sin(angle) * wide * 0.6 * part) * SOUTH);
    }
    const most = Math.ceil(wide);
    for (let x = -most; x <= most; x++) {
        for (let z = -most; z <= most; z++) {
            const ray = Math.cos(branches * (Math.atan2(z, x) - turn));
            const part = Math.hypot(x, z) / (wide * (0.87 + 0.13 * ray));
            const column = end + x * EAST + z * SOUTH;
            if (part > 1 || Math.hypot(xOf(column), zOf(column)) > FARTHEST_LEAVES) continue;
            const down = round(2.4 * part * part);
            const hang = part > 0.75 && ray > 0.3 ? plant.whole(1, 2) : 0;
            for (let y = -down; y >= -down - hang; y--) plant.fill(column + (y + 1) * UP, PART.LEAVES);
        }
    }
}
