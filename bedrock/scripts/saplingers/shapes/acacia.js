import { EAST, FULL_TURN, PART, SOUTH, UP, cell, round, xOf, yOf, zOf } from "../shape.js";
import { along, blockOf, branchAlong, trunkAlong } from "./crooked.js";

const FARTHEST_LEAVES = 13;
const TRUNK_STEPS = 12;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * The big old tree of a savanna. A slim leaning trunk forks low, and its limbs go apart like the fingers of a hand. Each ends in a flat umbrella of leaves on
 * thin spokes, at a height of its own, with lots of light between them. The widest umbrella is the one on top.
 * @type {import("../shape.js").Artist}
 */
export function* acacia(plant) {
    const lean = plant.between(0, FULL_TURN);
    const fork = plant.whole(5, 6);
    plant.need(cell(0, 0, 0), PART.WOOD);
    drawFoot(plant, lean);
    // The trunk leans to one side, and the limb on top goes back over it.
    const out = plant.between(1.8, 2.6);
    const trunk = (/** @type {number} */ part) => around(lean, out * part * part, fork * part);
    const foot = cell(0, 0, 0);
    const knee = trunkAlong(plant, foot, TRUNK_STEPS, trunk);
    const beside = Math.cos(lean) > 0 ? EAST : -EAST;
    plant.root(xOf(foot + beside), 0, 1);
    for (const c of along(foot, TRUNK_STEPS, trunk)) plant.fill(c + beside, PART.WOOD);
    yield;
    const top = plant.whole(17, 19);
    const side = plant.flip() ? 1 : -1;
    yield* drawLimb(plant, knee, lean + Math.PI + side * plant.between(0.1, 0.5), plant.between(2.5, 4), top, plant.between(8.4, 9.2));
    yield* drawLimb(plant, knee, lean + side * plant.between(-0.2, 0.3), plant.between(7.4, 8.2), top - 5, plant.between(4.6, 5.4));
    // The lower ones leave the trunk further down.
    yield* drawLimb(plant, trunk(8 / TRUNK_STEPS), lean + side * plant.between(2, 2.5), plant.between(7.6, 8.6), top - 9, plant.between(4, 4.8));
    if (plant.below(3) > 0) yield* drawLimb(plant, trunk(10 / TRUNK_STEPS), lean - side * plant.between(1.5, 2.1), plant.between(7.8, 8.8), top - 7, plant.between(3.4, 4.2));
}

/** Short roots that hold on to the ground. @param {Plant} plant @param {number} lean */
function drawFoot(plant, lean) {
    for (let i = 0; i < 4; i++) {
        const root = around(lean + 0.4 + FULL_TURN * i / 4, 1, 0);
        plant.root(xOf(root), zOf(root), plant.whole(0, 1));
    }
}

/**
 * A limb that goes outwards first and then up to its umbrella.
 * @param {Plant} plant @param {number} from @param {number} angle @param {number} reach @param {number} height @param {number} wide
 */
function* drawLimb(plant, from, angle, reach, height, wide) {
    const bend = plant.between(-0.5, 0.5);
    const rise = height - 3 - yOf(from);
    const end = branchAlong(plant, from, 24, (part) => {
        const turned = angle + bend * (1 - part);
        const away = reach * part ** 0.8;
        return cell(round(xOf(from) * (1 - part) + Math.cos(turned) * away), yOf(from) + round(rise * part ** 1.25), round(zOf(from) * (1 - part) + Math.sin(turned) * away));
    });
    yield;
    drawUmbrella(plant, end, height - 3 - yOf(end) > 2 ? yOf(end) + 2 : height - 1, wide);
    yield;
}

/** A thin flat roof of leaves. Spokes run out to it from the end of the limb. @param {Plant} plant @param {number} end @param {number} height @param {number} wide */
function drawUmbrella(plant, end, height, wide) {
    const spokes = round(wide * 0.9);
    const turn = plant.between(0, FULL_TURN);
    const rise = height - yOf(end);
    for (let i = 0; i < spokes; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / spokes;
        const length = (wide - 1.4) * plant.between(0.65, 0.8);
        branchAlong(plant, end, 16, (part) => end + round(Math.cos(angle) * length * part) * EAST + round(rise * Math.min(1, part * 1.7)) * UP + round(Math.sin(angle) * length * part) * SOUTH);
    }
    const waves = plant.between(0, FULL_TURN);
    const most = Math.ceil(wide * 1.2);
    for (let x = -most; x <= most; x++) {
        for (let z = -most; z <= most; z++) {
            const angle = Math.atan2(z, x);
            const edge = wide * (1 + 0.09 * Math.sin(3 * angle + waves) + 0.06 * Math.sin(5 * angle - waves * 2));
            const distance = Math.hypot(x, z) / edge;
            const column = end + x * EAST + rise * UP + z * SOUTH;
            if (distance > 1 || Math.hypot(xOf(column), zOf(column)) > FARTHEST_LEAVES) continue;
            plant.fill(column + UP, PART.LEAVES);
            if (distance * edge < edge - 1.4) plant.fill(column, PART.LEAVES);
            if (distance < 0.55 && wide > 6) plant.fill(column + 2 * UP, PART.LEAVES);
        }
    }
}

/** @param {number} angle @param {number} distance @param {number} height */
const around = (angle, distance, height) => blockOf(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
