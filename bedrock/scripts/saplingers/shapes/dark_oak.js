import { EAST, FULL_TURN, PART, SOUTH, UP, cell, distance, isWood, round, xOf, yOf, zOf } from "../shape.js";

/** The trunk is two blocks wide, so its middle is between blocks. */
const MIDDLE = 0.5;
const FARTHEST_LEAVES = 13;
/** How much further from the middle of a plate the leaves beside a leaf are, at the edge. */
const NEXT_LEAF = 1.25;
const ROUTES_TO_TRY = 8;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * A dark oak like a wide umbrella. Tall buttresses hold up the trunk, and long limbs run out from it nearly level, in two tiers. They carry broad thin
 * plates of leaves that overlap like roof tiles and droop at the edge, so it is dark and sheltered below.
 * @type {import("../shape.js").Artist}
 */
export function* darkOak(plant) {
    const lower = plant.whole(7, 8);
    const upper = lower + 5;
    plant.trunk(0, upper, 2);
    drawFoot(plant);
    const turn = plant.between(0, FULL_TURN);
    const limbs = plant.whole(5, 6);
    // Every second plate lies a bit higher, so its edge covers the one beside it.
    for (let i = 0; i < limbs; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / limbs;
        drawLimb(plant, lower - i % 2, angle, plant.between(6.8, 9.4), plant.between(4.0, 4.8), plant.between(4.8, 5.6));
        yield;
    }
    const upperLimbs = plant.whole(3, 4);
    for (let i = 0; i < upperLimbs; i++) {
        const angle = turn + FULL_TURN * (i + 0.5 + plant.between(-0.15, 0.15)) / upperLimbs;
        drawLimb(plant, upper - i % 2, angle, plant.between(4.0, 5.4), plant.between(3.6, 4.4), plant.between(4.2, 5.2));
        yield;
    }
    // The plate in the middle, which closes the roof.
    const top = plant.bark(cell(0, upper, 0), cell(plant.whole(0, 1), upper + plant.whole(2, 3), plant.whole(0, 1)));
    drawPlate(plant, top, turn, plant.between(3.0, 3.8), plant.between(3.0, 3.8));
}

/** A ring of wood around the trunk, and thin tall buttresses that run out from it. @param {Plant} plant */
function drawFoot(plant) {
    for (let along = 0; along <= 1; along++) {
        plant.root(-1, along, plant.whole(0, 3));
        plant.root(2, along, plant.whole(0, 3));
        plant.root(along, -1, plant.whole(0, 3));
        plant.root(along, 2, plant.whole(0, 3));
    }
    const buttresses = plant.whole(5, 6);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < buttresses; i++) drawButtress(plant, turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / buttresses);
}

/** Falls steeply beside the trunk and gently at its end. @param {Plant} plant @param {number} angle */
function drawButtress(plant, angle) {
    let height = plant.whole(4, 7);
    let x = MIDDLE + Math.cos(angle) * 1.9;
    let z = MIDDLE + Math.sin(angle) * 1.9;
    let way = angle;
    for (let out = 1; out <= 4 && height >= 0; out++) {
        const nextX = round(x);
        const nextZ = round(z);
        plant.root(nextX, nextZ, height);
        height -= Math.max(1, Math.floor(height / 2));
        // Something is in the way of the root, so the next part would have nothing to hold on to.
        if (plant.get(cell(nextX, Math.max(height, 0), nextZ)) === PART.NONE) return;
        way += plant.between(-0.2, 0.2);
        x += Math.cos(way);
        z += Math.sin(way);
    }
}

/**
 * A long crooked limb that is thick at the trunk, with a plate of leaves on its end.
 * @param {Plant} plant @param {number} height @param {number} angle @param {number} reach @param {number} length @param {number} width
 */
function drawLimb(plant, height, angle, reach, length, width) {
    const start = cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
    let bend = start;
    let tip = start;
    // The later routes climb over what stands in the way.
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const way = angle + plant.between(-0.03, 0.03) * i;
        bend = around(way + plant.between(-0.3, 0.3), reach * plant.between(0.45, 0.6), height + plant.whole(0, 1) + Math.floor(i / 3));
        tip = around(way, reach, Math.max(height + 1, yOf(bend)));
        if (plant.isClear(plant.path(start, bend)) && plant.isClear(plant.path(bend, tip))) break;
    }
    // The second row lies across the way the limb goes, and the short one below holds up the thick end like a bracket.
    const across = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle)) ? SOUTH : EAST;
    const middle = plant.bark(start, bend);
    plant.bark(start + across, middle + across);
    plant.bark(start - UP, cell(Math.trunc((xOf(start) + xOf(middle)) / 2), yOf(start) - 1, Math.trunc((zOf(start) + zOf(middle)) / 2)));
    const end = plant.bark(middle, tip);
    if (distance(start, end) >= 3) drawPlate(plant, end, angle, length, width);
}

/**
 * A thin plate of leaves on ribs, highest in the middle and lowest where it is farthest from the trunk. length and width count from its middle.
 * @param {Plant} plant @param {number} middle @param {number} angle @param {number} length @param {number} width
 */
function drawPlate(plant, middle, angle, length, width) {
    for (let side = -1; side <= 1; side++) {
        const reach = (side === 0 ? length : width) * 0.5;
        const way = angle + side * plant.between(0.9, 1.4);
        plant.bark(middle, middle + round(Math.cos(way) * reach) + round(Math.sin(way) * reach) * SOUTH);
    }
    const waves = plant.between(0, FULL_TURN);
    const most = Math.ceil(Math.max(length, width) * 1.2);
    for (let x = -most; x <= most; x++) {
        for (let z = -most; z <= most; z++) {
            const along = (x * Math.cos(angle) + z * Math.sin(angle)) / length;
            const across = (z * Math.cos(angle) - x * Math.sin(angle)) / width;
            const edge = 1 + 0.14 * Math.sin(3 * Math.atan2(across, along) + waves);
            const out = Math.hypot(along, across) / edge;
            const column = middle + x + z * SOUTH;
            if (out > 1 || out > 0.85 && plant.below(3) === 0 || Math.hypot(xOf(column) - MIDDLE, zOf(column) - MIDDLE) > FARTHEST_LEAVES) continue;
            let top = plateHeight(out, along);
            let bottom = Math.min(top, out < 0.6 ? 0 : 1);
            // Goes down as far as the next leaves further out, so there is no hole at a step. Some of the edge hangs down.
            if (out * NEXT_LEAF < 1 || plant.below(3) === 0) bottom = Math.min(bottom, plateHeight(out * NEXT_LEAF, along * NEXT_LEAF));
            // No bare ribs on top of the plate.
            if (isWood(plant.get(column + top * UP))) top++;
            for (let y = top; y >= bottom; y--) plant.fill(column + y * UP, PART.LEAVES);
        }
    }
}

/** How high a plate is above its limb. out is 0 in the middle and 1 at the edge. @param {number} out @param {number} along */
const plateHeight = (out, along) => round(1.2 - 1.6 * out * out - 0.3 * along);

/** A place at a distance from the middle of the trunk. @param {number} angle @param {number} far @param {number} height */
const around = (angle, far, height) => cell(round(MIDDLE + Math.cos(angle) * far), height, round(MIDDLE + Math.sin(angle) * far));
