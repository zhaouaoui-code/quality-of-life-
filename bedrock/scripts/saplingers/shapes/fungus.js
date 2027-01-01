import { PART, SIDES, cell } from "../shape.js";

/** @typedef {import("../shape.js").Plant} Plant */

/** As high as a fungus likes to be, or lower if the ceiling of the Nether is. @param {Plant} plant @param {number} lowest @param {number} wanted */
export function roomFor(plant, lowest, wanted) {
    let room = lowest;
    while (room < wanted && plant.isFree(cell(0, room, 0))) room++;
    return room;
}

/** Lets a cap grow outwards from the wood that holds it, so nothing of it floats behind a wall it can't pass. @param {Plant} plant @param {Map<number, number>} cap */
export function spread(plant, cap) {
    const edge = [...cap.keys()].filter((c) => plant.get(c) !== PART.NONE);
    for (let i = 0; i < edge.length; i++) {
        for (const side of SIDES) {
            const near = edge[i] + side;
            const part = cap.get(near);
            if (part !== undefined && plant.get(near) === PART.NONE && plant.isFree(near)) {
                plant.fill(near, part);
                edge.push(near);
            }
        }
    }
}
