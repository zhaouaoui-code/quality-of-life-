import { LEAF_REACH, PART, SIDES, UP } from "./shape.js";

/** Leaves further than this from a log decay in this edition of the game. In the other one they may be LEAF_REACH away. */
const REACH = 4;

/**
 * Lets short twigs grow into the clouds of leaves, so that no leaf of a whole plant ever decays, and all of them still do once somebody has chopped it. Wood
 * goes where leaves hide it, if there is such a place.
 * @param {import("./shape.js").Plant} plant
 * @param {boolean} hiddenOnly rather lets a few leaves go than that wood shows, for wood that looks very different from the leaves
 * @returns {Generator<void, void, void>}
 */
export function* growTwigs(plant, hiddenOnly) {
    for (;;) {
        const distances = plant.leafDistances();
        /** How much it would help if a leaf were wood. @type {Map<number, number>} */
        const votes = new Map();
        const far = [...distances].filter(([, distance]) => distance > REACH);
        if (far.length === 0) return;
        for (const [leaf, distance] of far) {
            let steps = [leaf];
            for (let closer = distance - 1; closer > 0; closer--) {
                steps = [...new Set(steps.flatMap((c) => SIDES.map((side) => c + side).filter((near) => distances.get(near) === closer)))];
            }
            // The furthest leaves need two blocks of wood, and the first one of them comes first.
            for (const c of steps) votes.set(c, (votes.get(c) ?? 0) + 1 + (distance - REACH) * LEAF_REACH);
        }
        let best = -1;
        let most = 0;
        for (const [c, number] of votes) {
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
            for (const [c] of far) plant.put(c, PART.NONE);
            return;
        }
        plant.put(best, PART.WOOD);
        yield;
    }
}
