import { LEAF_REACH, PART, PLACES, SIDES, UP, xOf, yOf, zOf } from "./shape.js";

/** Leaves further than this from a log decay in this edition of the game. In the other one they may be LEAF_REACH away. */
const REACH = 4;
/** A new twig changes nothing for the leaves that are further away from it. */
const TOUCHED = 2 * LEAF_REACH;

/** How much it would help if a leaf were wood. Only one plant is planned at a time, so there is only one of this. */
const votes = new Uint16Array(PLACES);

/** The leaves right beside a log through which the shortest ways from a leaf to a log go. @param {number} leaf @param {Uint8Array} distances */
function lastOnWays(leaf, distances) {
    let steps = [leaf];
    for (let closer = distances[leaf] - 1; closer > 0; closer--) {
        /** @type {number[]} */
        const next = [];
        for (const c of steps) {
            for (const side of SIDES) {
                if (distances[c + side] !== closer) continue;
                next.push(c + side);
                // So that none is found twice
                distances[c + side] = 0;
            }
        }
        for (const c of next) distances[c] = closer;
        steps = next;
    }
    return steps;
}

/** @param {number} one @param {number} other */
const stepsBetween = (one, other) => Math.abs(xOf(one) - xOf(other)) + Math.abs(yOf(one) - yOf(other)) + Math.abs(zOf(one) - zOf(other));

/**
 * Lets short twigs grow into the clouds of leaves, so that no leaf of a whole plant ever decays, and all of them still do once somebody has chopped it. Wood
 * goes where leaves hide it, if there is such a place.
 * @param {import("./shape.js").Plant} plant
 * @param {boolean} hiddenOnly rather lets a few leaves go than that wood shows, for wood that looks very different from the leaves
 * @returns {Generator<void, void, void>}
 */
export function* growTwigs(plant, hiddenOnly) {
    /** What lastOnWays() said about a leaf, as long as that is right. @type {Map<number, number[]>} */
    const known = new Map();
    for (;;) {
        const { distances, leaves } = plant.leafDistances();
        const far = leaves.filter((leaf) => distances[leaf] > REACH);
        if (far.length === 0) return;
        /** @type {number[]} */
        const voted = [];
        for (const leaf of far) {
            let steps = known.get(leaf);
            if (!steps) known.set(leaf, steps = lastOnWays(leaf, distances));
            // The furthest leaves need two blocks of wood, and the first one of them comes first.
            for (const c of steps) {
                if (votes[c] === 0) voted.push(c);
                votes[c] += 1 + (distances[leaf] - REACH) * LEAF_REACH;
            }
        }
        let best = -1;
        let most = 0;
        for (const c of voted) {
            const number = votes[c];
            votes[c] = 0;
            // From below it hardly shows.
            const open = SIDES.filter((side) => side !== -UP && plant.get(c + side) === PART.NONE).length;
            if (hiddenOnly && open > 0) continue;
            const worth = number / (1 + 12 * open + (plant.get(c - UP) === PART.NONE ? 1 : 0));
            if (worth > most) {
                best = c;
                most = worth;
            }
        }
        if (best === -1) {
            for (const c of far) plant.put(c, PART.NONE);
            return;
        }
        plant.put(best, PART.WOOD);
        for (const leaf of [...known.keys()]) if (stepsBetween(leaf, best) <= TOUCHED) known.delete(leaf);
        yield;
    }
}
