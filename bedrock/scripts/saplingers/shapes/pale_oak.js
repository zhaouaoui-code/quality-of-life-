import { EAST, FULL_TURN, PART, SOUTH, UP, cell, clamp, isWood, round, towards, xOf, yOf, zOf } from "../shape.js";

/** The trunk is two blocks wide, so its middle is between blocks. */
const MIDDLE = 0.5;
/** The furthest anything may be from the sides of the trunk, in x and z. */
const REACH = 12;
const ROOT_REACH = 4;
const CLAW_STEPS = 8;
/** Moss hangs only from what is higher than the roots. */
const HIGHEST_ROOT = 6;
const SHORTEST_MOSS = 2;
const LONGEST_MOSS = 9;
/** How many free blocks there are between moss and the ground. */
const BELOW_MOSS = 2;
const ROUTES_TO_TRY = 8;
/** A limb that found less room than this has no tines, because their leaves would cover the trunk. */
const SHORTEST_LIMB = 2;
/** Tines with leaves end at least this far within the reach of the plant, so the end of the wood stays hidden. */
const LEAFY_EDGE = 2;
const CURTAINS_TO_TRY = 60;
/** Curtains are further apart than this, so there is a view between them. */
const CURTAIN_GAP = 4.5;

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * An eerie old giant of the pale garden. Its gnarled trunk stands on roots like claws, and one can look through below some of them. Heavy limbs rise from
 * it, bend sharply and spread like antlers around an open middle. Their tines end in torn clouds of leaves or stay bare, and long curtains of moss hang
 * below them.
 * @type {import("../shape.js").Artist}
 */
export function* paleOak(plant) {
    const fork = plant.whole(7, 9);
    plant.trunk(0, fork - 1, 2);
    // Bark on its top, because one can look down on it between the limbs.
    for (let i = 0; i < 4; i++) plant.need(cell(i % 2, fork, i >> 1), PART.WOOD);
    drawGirth(plant, fork);
    const turn = plant.between(0, FULL_TURN);
    drawClaws(plant, turn);
    const limbs = plant.whole(5, 7);
    for (let i = 0; i < limbs; i++) {
        const angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / limbs;
        drawLimb(plant, fork - i % 2, angle, i % 2 === 0);
        yield;
    }
    drawMoss(plant);
}

/** Makes the trunk four blocks thick above the claws. Its sides end at different heights, and some corners have knots. @param {Plant} plant @param {number} fork */
function drawGirth(plant, fork) {
    for (const out of [-1, 2]) {
        for (let along = 0; along <= 1; along++) {
            for (const side of [cell(along, 0, out), cell(out, 0, along)]) {
                const bottom = plant.whole(3, 5);
                const top = fork - plant.whole(0, 2);
                for (let y = bottom; y <= top; y++) plant.branch(side + y * UP, y === bottom || y === top ? PART.WOOD : PART.LOG_Y);
            }
        }
        for (const corner of [-1, 2]) {
            // Only as high as the sides always are, so knots have something to hold on to.
            for (let y = plant.whole(5, fork); y <= fork - 2; y++) plant.branch(cell(out, y, corner), PART.WOOD);
        }
    }
}

/** Roots all around the trunk. Most are arches, and the others stand like walls. @param {Plant} plant @param {number} turn */
function drawClaws(plant, turn) {
    const claws = plant.whole(6, 8);
    for (let i = 0; i < claws; i++) drawClaw(plant, turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / claws, i % 3 !== 2);
}

/** An arch falls more and more steeply, and a wall steeply at first. Either ends where something is in its way. @param {Plant} plant @param {number} angle @param {boolean} arch */
function drawClaw(plant, angle, arch) {
    const height = arch ? plant.whole(5, HIGHEST_ROOT) : plant.whole(3, 5);
    const far = plant.between(4.4, 5.4);
    let last = foot(angle, height);
    for (let i = 1; i <= CLAW_STEPS; i++) {
        const part = i / CLAW_STEPS;
        const left = arch ? 1 - Math.pow(part, 3) : Math.pow(1 - part, 2);
        const next = around(angle, 1.4 + (far - 1.4) * part, round(height * left));
        if (outside(next) > ROOT_REACH) break;
        for (const c of plant.path(last, next)) {
            if (!plant.isFree(c)) return;
            if (arch) plant.branch(c, PART.WOOD);
            else plant.root(xOf(c), zOf(c), yOf(c));
        }
        last = next;
    }
    plant.root(xOf(last), zOf(last), yOf(last));
}

/** How many blocks a place is out from the sides of the trunk. @param {number} c */
const outside = (c) => Math.max(-xOf(c), xOf(c) - 1, -zOf(c), zOf(c) - 1);

/**
 * A limb like half an antler. It rises to its shoulder, bends and runs outwards to its elbow, and there it turns up again. Tines grow from both bends.
 * @param {Plant} plant @param {number} height @param {number} angle @param {boolean} high
 */
function drawLimb(plant, height, angle, high) {
    const reach = high ? plant.between(7.8, 9.0) : plant.between(10.0, 10.8);
    const side = plant.flip() ? 1 : -1;
    const start = foot(angle, height);
    let shoulder = start;
    let elbow = start;
    // The later routes climb over what stands in the way.
    for (let i = 0; i < ROUTES_TO_TRY; i++) {
        const way = angle + plant.between(-0.04, 0.04) * i;
        shoulder = around(way, high ? plant.between(3.4, 4.2) : plant.between(4.4, 5.4), height + (high ? 5 : plant.whole(2, 3)) + Math.floor(i / 4));
        elbow = around(way + side * plant.between(0.25, 0.45), reach * plant.between(0.72, 0.82), yOf(shoulder) + (high ? plant.whole(0, 1) : plant.whole(-1, 0)));
        if (plant.isClear(plant.path(start, shoulder)) && plant.isClear(plant.path(shoulder, elbow))) break;
    }
    const first = heavy(plant, start, shoulder);
    const second = plant.bark(first, elbow);
    plant.bark(first - UP, second - UP);
    if (outside(second) < SHORTEST_LIMB) return;
    if (high) {
        // One of the two upper tines is dead, so bare forks stand out between the clouds.
        const deadTip = plant.flip();
        drawTine(plant, second, angle, 2, plant.whole(4, 5), deadTip);
        drawTine(plant, first, angle - side * plant.between(0.7, 1.1), 2, plant.whole(5, 6), !deadTip);
    } else {
        drawTine(plant, second, angle, 2, plant.whole(3, 5), false);
        drawTine(plant, first, angle - side * plant.between(0.7, 1.1), 2, plant.whole(3, 5), plant.below(3) === 0);
    }
    // The lowest tine goes out nearly level. Only some high limbs have it, so there is sky between them and the wide ones.
    if (!high || plant.flip()) drawTine(plant, second, angle + side * plant.between(0.7, 1.1), 3, plant.whole(0, 1), plant.below(3) === 0);
}

/**
 * Goes outwards first and then up, like the tine of an antler. It is either dead or carries leaves.
 * @param {Plant} plant @param {number} from @param {number} angle @param {number} out @param {number} rise @param {boolean} dead
 */
function drawTine(plant, from, angle, out, rise, dead) {
    // Not all of them reach equally far, or the clouds would end in one straight line.
    const edge = dead ? plant.whole(0, 1) : LEAFY_EDGE + plant.whole(0, 2);
    const first = Math.floor(rise / 3);
    const bend = plant.bark(from, within(towards(from, angle, out, first), edge));
    const end = plant.bark(bend, within(towards(bend, angle, 0.7, rise - first), edge));
    if (dead) drawFork(plant, end, angle);
    else drawLeaves(plant, end, angle);
}

/** The bare end of a dead tine. @param {Plant} plant @param {number} from @param {number} angle */
function drawFork(plant, from, angle) {
    const side = plant.flip() ? 1 : -1;
    plant.bark(from, within(towards(from, angle, plant.between(0.6, 1.4), plant.whole(2, 3)), 0));
    const bend = plant.bark(from, within(towards(from, angle + side * plant.between(1.2, 2.2), plant.between(1.8, 2.6), plant.whole(0, 1)), 0));
    plant.bark(bend, within(towards(bend, angle + side * 1.6, 0.7, plant.whole(1, 2)), 0));
}

/** Leaves like a shred of fog: a cloud with a smaller one on each side. @param {Plant} plant @param {number} end @param {number} angle */
function drawLeaves(plant, end, angle) {
    const wide = plant.between(2.3, 3.0);
    plant.cloud(within(end, wide), wide, 1.2, 0.8, 0.55);
    for (let side = -1; side <= 1; side += 2) {
        const small = plant.between(1.4, 2.0);
        const way = angle + side * plant.between(1.1, 1.9);
        const middle = within(towards(end, way, wide + 0.8, plant.whole(-1, 1)), small + plant.whole(0, 2));
        plant.bark(end, cell(Math.trunc((xOf(end) + xOf(middle)) / 2), yOf(end), Math.trunc((zOf(end) + zOf(middle)) / 2)));
        plant.cloud(middle, small, 1, 0.7, 0.55);
    }
}

/** Curtains of moss below limbs and leaves, with gaps between them. @param {Plant} plant */
function drawMoss(plant) {
    // Leaves that are too far from a log to stay hold no moss.
    const { distances } = plant.leafDistances();
    const holders = plant.all().filter((c) => (isWood(plant.get(c)) || distances[c] > 0) && yOf(c) > HIGHEST_ROOT && plant.get(c - UP) === PART.NONE);
    /** @type {number[]} */
    const curtains = [];
    for (let i = 0; i < CURTAINS_TO_TRY && holders.length > 0; i++) {
        const middle = holders[plant.below(holders.length)];
        if (curtains.every((other) => Math.hypot(xOf(other) - xOf(middle), zOf(other) - zOf(middle)) > CURTAIN_GAP)) {
            curtains.push(middle);
            drawCurtain(plant, holders, middle);
        }
    }
}

/** Strands side by side, the longest in the middle. @param {Plant} plant @param {number[]} holders @param {number} middle */
function drawCurtain(plant, holders, middle) {
    const angle = plant.between(0, FULL_TURN);
    const wide = plant.whole(1, 3);
    const longest = plant.whole(4, LONGEST_MOSS);
    for (let i = -wide; i <= wide; i++) {
        const column = towards(middle, angle, i, 0);
        const length = longest - Math.floor(Math.abs(i) * longest / (wide + 1)) + plant.whole(-1, 1);
        /** @type {number | undefined} */
        let nearest;
        for (const holder of holders) {
            if (xOf(holder) !== xOf(column) || zOf(holder) !== zOf(column)) continue;
            if (nearest === undefined || Math.abs(yOf(holder) - yOf(middle)) < Math.abs(yOf(nearest) - yOf(middle))) nearest = holder;
        }
        if (nearest !== undefined) drawStrand(plant, nearest, clamp(length, SHORTEST_MOSS, LONGEST_MOSS));
    }
}

/** @param {Plant} plant @param {number} holder @param {number} length */
function drawStrand(plant, holder, length) {
    let room = 0;
    while (room < length + BELOW_MOSS && plant.isFree(holder - (room + 1) * UP) && plant.get(holder - (room + 1) * UP) === PART.NONE) room++;
    const fits = room - BELOW_MOSS;
    if (fits >= SHORTEST_MOSS) for (let down = 1; down <= fits; down++) plant.fill(holder - down * UP, PART.MOSS);
}

/** The block of the trunk that a limb starts from. @param {number} angle @param {number} height */
const foot = (angle, height) => cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);

/** A branch of two by two blocks. Returns where it ended. @param {Plant} plant @param {number} from @param {number} to */
function heavy(plant, from, to) {
    const x = Math.abs(xOf(to) - xOf(from));
    const y = Math.abs(yOf(to) - yOf(from));
    const z = Math.abs(zOf(to) - zOf(from));
    const one = x >= Math.max(y, z) ? UP : EAST;
    const other = z > Math.max(x, y) ? UP : SOUTH;
    const end = plant.bark(from, to);
    for (const row of [one, other, one + other]) plant.bark(from + row, end + row);
    return end;
}

/** A place at a distance from the middle of the trunk. @param {number} angle @param {number} far @param {number} height */
const around = (angle, far, height) => cell(round(MIDDLE + Math.cos(angle) * far), height, round(MIDDLE + Math.sin(angle) * far));

/** The same place, or closer to the trunk if it isn't at least some blocks within the reach of the plant. @param {number} c @param {number} edge */
function within(c, edge) {
    const most = REACH - Math.ceil(edge);
    return cell(clamp(xOf(c), -most, most + 1), yOf(c), clamp(zOf(c), -most, most + 1));
}
