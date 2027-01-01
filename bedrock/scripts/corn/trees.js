// Fells the trees that stand where a maze will be, with all of their leaves, and leaves those of the trees beside them alone.
import { BlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { add } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry", "mangrove", "pale_oak", "poplar"];
/** The game doesn't say which blocks it has before the world is there. @type {{logs: string[], leaves: string[]} | undefined} */
let types;
const SIDES = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]].map(([x, y, z]) => ({ x, y, z }));
const AROUND = [-1, 0, 1].flatMap((x) => [-1, 0, 1].flatMap((y) => [-1, 0, 1].map((z) => ({ x, y, z })))).filter(({ x, y, z }) => x || y || z);
/** How far leaves are from their log at most, and how many of them a real tree has at least. */
const REACH = 7, LEAST = 5;

/**
 * All blocks of the trees that have a log in some columns. Nothing if a log there belongs to no tree, because then somebody has put it there.
 * @param {Dimension} dimension @param {Vector3} from @param {Vector3} to the box in which they are, with the trees beside them @param {(place: Vector3) => boolean} isInTheWay
 * @returns {Generator<void, Vector3[] | undefined, void>}
 */
export function* treesIn(dimension, from, to, isInTheWay) {
    types ??= { logs: known(...WOODS.map((wood) => `${wood}_log`)), leaves: known(...WOODS.map((wood) => `${wood}_leaves`), "azalea_leaves", "azalea_leaves_flowered", "orange_poplar_leaves", "red_poplar_leaves", "yellow_poplar_leaves") };
    const box = new BlockVolume(from, to), deep = to.z - from.z + 1, high = to.y - from.y + 1;
    /** @param {Vector3} place */
    const at = ({ x, y, z }) => ((x - from.x) * deep + z - from.z) * high + y - from.y;
    /** @param {string[]} includeTypes @returns {Map<number, Vector3>} */
    const find = (includeTypes) => new Map([...dimension.getBlocks(box, { includeTypes }, true).getBlockLocationIterator()].map((place) => [at(place), place]));
    const logs = find(types.logs);
    yield;
    const leaves = find(types.leaves);
    yield;
    /** The tree that a block belongs to. @type {Map<number, Vector3[]>} */
    const owners = new Map();
    /** @type {{tree: Vector3[], place: Vector3}[]} */
    let edge = [];
    const felled = new Set();
    for (const [first, root] of logs) {
        if (owners.has(first)) continue;
        /** @type {Vector3[]} */
        const tree = [root];
        owners.set(first, tree);
        for (const place of tree) for (const step of AROUND) {
            const next = add(place, step), key = at(next);
            if (!logs.has(key) || owners.has(key)) continue;
            owners.set(key, tree);
            tree.push(next);
        }
        for (const place of tree) edge.push({ tree, place });
        if (tree.some(isInTheWay)) felled.add(tree);
    }
    yield;
    const trunks = new Map([...felled].map((tree) => [tree, tree.length]));
    // Every leaf belongs to the nearest log
    for (let n = 0; n < REACH && edge.length; n++) {
        const next = [];
        for (const { tree, place } of edge) for (const step of SIDES) {
            const beside = add(place, step), key = at(beside);
            if (!leaves.has(key) || owners.has(key)) continue;
            owners.set(key, tree);
            tree.push(beside);
            next.push({ tree, place: beside });
        }
        edge = next;
        yield;
    }
    for (const [tree, logs] of trunks) if (tree.length < logs + LEAST) return undefined;
    return [...felled].flat();
}
