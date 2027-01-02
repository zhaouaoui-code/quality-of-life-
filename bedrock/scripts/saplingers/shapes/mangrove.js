import { EAST, FULL_TURN, PART, SOUTH, UP, cell, xOf, yOf, zOf } from "../shape.js";
import { along, blockOf, branchAlong } from "./crooked.js";

/** The furthest leaves may be from the lowest trunk block, in x and z. */
const REACH = 13;
/** The ground may be this much deeper than below the trunk. */
const DEEPEST_ROOT = -5;
/** Vines and propagules end here, so players can walk below them. */
const LOWEST_HANGING = 4;
const ROUTES_TO_TRY = 6;
const ROOT_STEPS = 30;
const LIMB_STEPS = 24;
const AROUND = [EAST, -EAST, SOUTH, -SOUTH];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * An old mangrove that stands on stilts. Roots arch out of its trunk high above the ground and come down all around it, far enough from each other to walk or
 * to paddle between them. Above, its limbs spread the same way and hold up a wide dome, from which propagules and vines hang.
 * @type {import("../shape.js").Artist}
 */
export function* mangrove(plant) {
    const waist = plant.whole(8, 9);
    const fork = waist + 3;
    for (let y = 0; y <= fork; y++) plant.need(cell(0, y, 0), y < waist - 1 ? PART.ROOT : PART.LOG_Y);
    drawWaist(plant, waist, fork);
    drawRoots(plant, waist);
    yield;
    yield* drawCrown(plant, fork);
    drawVines(plant);
    drawPropagules(plant);
}

/** The trunk is thickest where the roots leave it. @param {Plant} plant @param {number} waist @param {number} fork */
function drawWaist(plant, waist, fork) {
    for (const side of AROUND) {
        const low = waist - plant.whole(0, 1);
        const high = fork - plant.whole(0, 1);
        for (let y = low; y <= high; y++) plant.branch(cell(0, y, 0) + side, y === low || y === high ? PART.WOOD : PART.LOG_Y);
    }
}

/** Long and short ones in turns. @param {Plant} plant @param {number} waist */
function drawRoots(plant, waist) {
    const roots = 2 * plant.whole(3, 4);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < roots; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / roots;
        const isLong = i % 2 === 0;
        const from = cell(0, isLong ? waist : waist - 2, 0);
        const reach = isLong ? plant.between(7, 8.4) : plant.between(4, 5);
        drawRoot(plant, from, angle, reach);
        // Another one leaves it halfway.
        const half = arch(from, angle, reach)(12 / ROOT_STEPS);
        if (isLong && roots === 6 && plant.get(half) === PART.ROOT) drawRoot(plant, half, angle + plant.between(0.6, 0.9), plant.between(3, 4.2));
    }
}

/**
 * An arch that leaves the trunk level and comes down steeply, until it stands on firm ground. It gets narrower where there is none in reach, or where
 * something like a torch or a fence is in the way.
 * @param {Plant} plant @param {number} from @param {number} angle @param {number} reach
 */
function drawRoot(plant, from, angle, reach) {
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const way = along(from, ROOT_STEPS, arch(from, angle, reach * (1 - 0.12 * i)));
        for (let c = way[way.length - 1] - UP; yOf(c) >= DEEPEST_ROOT; c -= UP) way.push(c);
        const length = way.findIndex((c) => !plant.isFree(c));
        if (length < 0 || !plant.isFirm(way[length])) continue;
        for (const c of way.slice(0, length)) drawRootBlock(plant, c);
        return;
    }
}

/** @param {Plant} plant @param {number} c */
function drawRootBlock(plant, c) {
    plant.branch(c, PART.ROOT);
    // Moss, as on those of the game. Where the root goes on upwards it is replaced again.
    if (plant.below(4) === 0) plant.fill(c + UP, PART.CARPET);
}

/** @param {number} from @param {number} angle @param {number} reach @returns {import("./crooked.js").Curve} */
const arch = (from, angle, reach) => (part) => {
    const turned = part * Math.PI / 2;
    const out = reach * Math.sin(turned);
    return blockOf(xOf(from) + Math.cos(angle) * out, yOf(from) * Math.cos(turned), zOf(from) + Math.sin(angle) * out);
};

/** Limbs that rise outwards, each with a cloud of leaves on its end and one on a bough halfway. @param {Plant} plant @param {number} fork */
function* drawCrown(plant, fork) {
    const limbs = plant.whole(6, 7);
    const turn = plant.between(0, FULL_TURN);
    for (let i = 0; i < limbs; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / limbs;
        const reach = plant.between(7.6, 8.8);
        const rise = plant.whole(2, 3) + i % 2 * 2;
        const limb = (/** @type {number} */ part) => blockOf(Math.cos(angle) * reach * part, fork - 1 + rise * Math.sqrt(part), Math.sin(angle) * reach * part);
        drawLeaves(plant, branchAlong(plant, cell(0, fork - 1, 0), LIMB_STEPS, limb), plant.between(3.4, 4.2));
        const half = limb(11 / LIMB_STEPS);
        const side = angle + (plant.flip() ? 1 : -1) * plant.between(0.6, 1);
        const bough = branchAlong(plant, half, 12, (part) => blockOf(xOf(half) + Math.cos(side) * 2.5 * part, yOf(half) + 3.4 * part, zOf(half) + Math.sin(side) * 2.5 * part));
        drawLeaves(plant, bough, plant.between(2.8, 3.4));
        yield;
    }
    const lean = plant.between(0, FULL_TURN);
    const top = branchAlong(plant, cell(0, fork, 0), 12, (part) => blockOf(Math.cos(lean) * 1.6 * part, fork + 6.5 * part, Math.sin(lean) * 1.6 * part));
    drawLeaves(plant, top, plant.between(3.4, 4));
    yield;
}

/** @param {Plant} plant @param {number} end @param {number} wide */
const drawLeaves = (plant, end, wide) => plant.cloud(end, wide, 1.6, 0.6, 0.45);

/** Strands that hang beside the outermost leaves, because right below a leaf a vine has nothing to cling to. @param {Plant} plant */
function drawVines(plant) {
    const edges = [...plant.leafDistances().keys()].flatMap((leaf) => AROUND.map((side) => leaf + side))
        .filter((c) => plant.get(c) === PART.NONE && plant.get(c - UP) === PART.NONE && Math.max(Math.abs(xOf(c)), Math.abs(zOf(c))) <= REACH);
    for (let i = plant.whole(9, 13); i > 0 && edges.length > 0; i--) {
        let vine = edges[plant.below(edges.length)];
        for (let length = plant.whole(2, 7); length > 0 && yOf(vine) >= LOWEST_HANGING && plant.get(vine) === PART.NONE && plant.isFree(vine); length--) {
            plant.fill(vine, PART.VINE);
            vine -= UP;
        }
    }
}

/** @param {Plant} plant */
function drawPropagules(plant) {
    const below = [...plant.leafDistances().keys()].map((leaf) => leaf - UP).filter((c) => yOf(c) >= LOWEST_HANGING && plant.get(c) === PART.NONE);
    for (let i = plant.whole(22, 30); i > 0 && below.length > 0; i--) plant.fill(below[plant.below(below.length)], PART.PROPAGULE);
}
