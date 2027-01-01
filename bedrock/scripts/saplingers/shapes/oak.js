import { FULL_TURN, PART, SOUTH, UP, cell, distance, round, towards, xOf, yOf, zOf } from "../shape.js";

/** How far boughs, and the middle of small clouds, may be from the trunk. Leaves reach further by themselves. */
const FARTHEST_BOUGH = 9.2;
const FARTHEST_LEAVES = 10.2;
/** How much lower the dome gets with the square of the distance from the trunk. */
const DOME_SLOPE = 0.055;
/** Leaves room to walk under the limbs. */
const LOWEST_LIMB = 4;
const SMALL_CLOUD = 1.7;
const ROUTES_TO_TRY = 8;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * An ancient great oak. A short massive trunk stands on thick roots and splits low into heavy crooked limbs, which go outwards first and then turn up.
 * Every bough carries its own cloud of leaves, and together they make a wide dome with sky in between.
 * @type {import("../shape.js").Artist}
 */
export function* oak(plant) {
    const fork = plant.whole(5, 7);
    plant.trunk(0, fork, 1);
    drawFoot(plant, fork);
    const top = plant.whole(16, 18);
    const limbs = plant.whole(5, 7);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < limbs; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.22, 0.22)) / limbs;
        drawLimb(plant, cell(0, Math.max(LOWEST_LIMB, fork - i % 3), 0), angle, top);
        yield;
    }
    drawLeader(plant, cell(0, fork, 0), turn + plant.between(-0.5, 0.5), top);
}

/** Makes the trunk three blocks thick, and lets roots run out from it. @param {Plant} plant @param {number} fork */
function drawFoot(plant, fork) {
    for (let side = -1; side <= 1; side += 2) {
        plant.root(side, 0, fork);
        plant.root(0, side, fork);
        plant.root(side, side, plant.whole(fork - 3, fork));
        plant.root(side, -side, plant.whole(fork - 3, fork));
    }
    const roots = plant.whole(4, 6);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < roots; i++) drawRoot(plant, turn + FULL_TURN * (i + plant.between(-0.25, 0.25)) / roots);
}

/** A crooked root that gets lower with every step. @param {Plant} plant @param {number} angle */
function drawRoot(plant, angle) {
    let height = plant.whole(2, 3);
    let x = Math.cos(angle) * 2;
    let z = Math.sin(angle) * 2;
    let way = angle;
    for (let out = 2; out <= 4 && height >= 0; out++) {
        const nextX = round(x);
        const nextZ = round(z);
        plant.root(nextX, nextZ, height);
        height -= out === 2 ? plant.whole(1, 2) : 1;
        // Something is in the way of the root, so the next part would have nothing to hold on to.
        if (plant.get(cell(nextX, Math.max(height, 0), nextZ)) === PART.NONE) return;
        way += plant.between(-0.3, 0.3);
        x += Math.cos(way);
        z += Math.sin(way);
    }
}

/** A heavy limb: outwards to the knee, up to the elbow, and there it divides. @param {Plant} plant @param {number} start @param {number} angle @param {number} top */
function drawLimb(plant, start, angle, top) {
    let knee = start;
    let elbow = start;
    // The first routes run low. The later ones climb over what stands in the way.
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const way = angle + plant.between(-0.04, 0.04) * i;
        knee = towards(start, way, plant.between(3.4, 4.8), plant.whole(0, 2) + Math.floor(i / 3));
        elbow = towards(knee, way + plant.between(-0.7, 0.7), plant.between(2.0, 3.2), plant.whole(2, 4));
        if (plant.isClear(plant.path(start, knee)) && plant.isClear(plant.path(knee, elbow))) break;
    }
    const bend = heavyBranch(plant, start, knee, angle);
    if (distance(start, bend) < 2) return;
    const end = plant.bark(bend, elbow);
    // One bough goes on outwards, one rises and fills the shoulder of the dome, and some limbs have a third.
    drawBough(plant, end, angle + plant.between(-0.35, 0.35), plant.between(2.6, 4.2), plant.whole(0, 2), plant.between(2.4, 3.0), top);
    drawBough(plant, end, angle + plant.between(1.8, 4.4), plant.between(1.0, 2.6), plant.whole(4, 6), plant.between(2.0, 2.7), top);
    if (plant.below(5) < 2) {
        const side = plant.flip() ? 1 : -1;
        drawBough(plant, bend, angle + side * plant.between(0.7, 1.1), plant.between(3.4, 4.6), plant.whole(2, 4), plant.between(1.8, 2.3), top);
    }
}

/** The limb in the middle, which carries the top of the dome. @param {Plant} plant @param {number} start @param {number} angle @param {number} top */
function drawLeader(plant, start, angle, top) {
    const bend = heavyBranch(plant, start, towards(start, angle, plant.between(0.8, 1.8), 4), angle);
    const end = plant.bark(bend, towards(bend, angle + plant.between(1.8, 3.6), plant.between(1.0, 2.0), 3));
    const boughs = plant.whole(3, 4);
    for (let i = 0; i < boughs; i++) {
        const way = angle + FULL_TURN * (i + plant.between(-0.2, 0.2)) / boughs;
        drawBough(plant, end, way, plant.between(2.0, 3.6), plant.whole(3, 6) - i, plant.between(2.1, 2.7), top);
    }
}

/** A thin crooked branch with leaves on its end. @param {Plant} plant @param {number} start @param {number} angle @param {number} reach @param {number} rise @param {number} leaves @param {number} top */
function drawBough(plant, start, angle, reach, rise, leaves, top) {
    const tip = underDome(within(towards(start, angle, reach, rise), FARTHEST_BOUGH), top);
    const middle = plant.bark(start, towards(start, angle + plant.between(-0.4, 0.4), reach / 2, Math.trunc((yOf(tip) - yOf(start)) / 2)));
    const end = plant.bark(middle, tip);
    // Even without room for the bough, the limb it starts from needs some leaves on its end.
    drawLeaves(plant, end, distance(start, end) >= 2 ? leaves : SMALL_CLOUD);
}

/** A large cloud with one or two small ones at its side, so none of them is a ball. @param {Plant} plant @param {number} end @param {number} wide */
function drawLeaves(plant, end, wide) {
    plant.cloud(end + UP, wide, 1.5, 1, 0.45);
    let angle = plant.between(0, FULL_TURN);
    for (let i = plant.whole(1, 2); i > 0; i--) {
        const side = within(towards(end, angle, plant.between(1.8, 2.6), plant.whole(0, 1)), FARTHEST_LEAVES);
        plant.cloud(side, plant.between(1.4, 2.0), 1, 1, 0.5);
        angle += plant.between(1.8, 3.6);
    }
    // A few tips hang down, so the crown isn't flat from below.
    for (let i = 0; i < 4; i++) {
        let tip = towards(end, plant.between(0, FULL_TURN), plant.between(0.8, wide * 0.7), -1);
        for (let down = plant.whole(1, 2); down > 0 && yOf(tip) >= LOWEST_LIMB; down--) {
            plant.fill(tip, PART.LEAVES);
            tip -= UP;
        }
    }
}

/** A branch of two by two blocks. Returns where it ended. @param {Plant} plant @param {number} from @param {number} to @param {number} angle */
function heavyBranch(plant, from, to, angle) {
    // The second row lies across the way the branch goes.
    const across = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle)) ? SOUTH : 1;
    const end = plant.bark(from, to);
    plant.bark(from + UP, end + UP);
    plant.bark(from + across, end + across);
    plant.bark(from + across + UP, end + across + UP);
    return end;
}

/** Pulls a place back towards the trunk if it is too far out. @param {number} c @param {number} farthest */
function within(c, farthest) {
    const out = Math.hypot(xOf(c), zOf(c));
    return out <= farthest ? c : cell(round(xOf(c) * (farthest / out)), yOf(c), round(zOf(c) * (farthest / out)));
}

/** Lowers a place that would stick out of the dome. @param {number} c @param {number} top */
function underDome(c, top) {
    const roof = top - DOME_SLOPE * (xOf(c) * xOf(c) + zOf(c) * zOf(c));
    return cell(xOf(c), Math.min(yOf(c), round(roof)), zOf(c));
}
