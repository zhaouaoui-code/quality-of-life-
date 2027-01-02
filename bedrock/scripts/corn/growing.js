// Lets corn mazes grow beside villages. That happens as soon as somebody comes near enough, long before he sees the place, and a little in every tick.
import { system, world } from "@minecraft/server";
import { Dice, mix } from "../ferrite/dice.js";
import { slowly, stayAt } from "../ferrite/growing.js";
import { biomeAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { build, clear, packed } from "./building.js";
import { Ground } from "./ground.js";
import { findLost } from "./lost.js";
import { AREA, DEEP, candidates, inWorld, isVillage, leveled } from "./site.js";
import { treesIn } from "./trees.js";
import { STARTS, isHalf, isMaze, recall, remember, unfinished, villagesAround } from "./villages.js";

/** @typedef {import("./villages.js").Place} Place */
/** @typedef {import("./villages.js").Plan} Plan */
/** @typedef {import("./villages.js").Maze} Maze */

/** How near somebody has to be, in blocks. Farther than most see, and on a horse it takes longer to get there than most mazes need. */
const NEAR = 448;
/** How far from the start of a village the land is looked at. A village can't be wider. */
const HALF = 96;
/** When a village can be tried again after its land didn't come. */
const LATER = 1200;
/** A maze should not appear in front of somebody, so it stays so far away from all players. */
const TOO_NEAR = 40;
/** How far the leaves of trees reach that stand in the maze. */
const CROWN = 8, TALLEST = 34;

const overworld = () => world.getDimension("overworld");

/** How everything will stand at a place, and the trees that have to go. Nothing if it doesn't fit there. @param {Ground} ground @param {{middle: Place, turn: number}} place @param {number} number */
export function* planAt(ground, place, number) {
    const heights = leveled(ground, place);
    yield;
    if (!heights) return undefined;
    const a = inWorld(place, AREA.west, AREA.north), b = inWorld(place, AREA.east, AREA.south);
    const [west, east, north, south] = [Math.min(a.x, b.x), Math.max(a.x, b.x), Math.min(a.z, b.z), Math.max(a.z, b.z)];
    const low = Math.min(...heights.after, ...heights.before), high = Math.max(...heights.after, ...heights.before);
    const felled = yield* treesIn(ground.dimension, { x: west - CROWN, y: low, z: north - CROWN }, { x: east + CROWN, y: high + TALLEST, z: south + CROWN }, ({ x, z }) => x >= west && x <= east && z >= north && z <= south);
    if (!felled) return undefined;
    /** @type {Plan} */
    const plan = { ...place, number, ...packed(heights.after) };
    return { plan, felled };
}

/** Looks for a place beside a village. Nothing if it has no room for a maze. @param {Ground} ground @param {Dice} dice */
function* makePlan(ground, dice) {
    const number = Math.floor(dice.between(1, 2 ** 31));
    for (const { middle, turn } of yield* candidates(ground, dice)) {
        if (world.getAllPlayers().some(({ location: { x, z } }) => Math.hypot(x - middle.x, z - middle.z) < TOO_NEAR)) continue;
        const found = yield* planAt(ground, { middle, turn }, number);
        if (found) return found;
    }
    return undefined;
}

/** What becomes of a village whose land is there. @param {Place} village @returns {Promise<Maze | null>} */
async function grow(village) {
    const dimension = overworld(), before = recall(village);
    let plan = isHalf(before) ? before.plan : undefined;
    if (!plan) {
        const middle = { x: village.x + 8, z: village.z + 8 };
        if (!STARTS.includes(biomeAt(dimension, { ...middle, y: dimension.getTopmostBlock(middle)?.y ?? 64 })?.id ?? "")) return null;
        const ground = new Ground(dimension, { x: village.x - HALF, z: village.z - HALF }, 2 * HALF);
        await slowly(ground.read());
        const dice = new Dice(mix(village.x, village.z, Number(BigInt.asIntN(32, BigInt(world.seed)))));
        if (!isVillage(ground)) return null;
        const found = await slowly(makePlan(ground, dice));
        if (!found) return null;
        plan = found.plan;
        remember(village, { plan });
        clear(dimension, found.felled);
    }
    return slowly(build(dimension, plan));
}

/** What became of a village. Its maze grows now if it hasn't yet. Undefined if the land can't be loaded. @param {Place} village @returns {Promise<Maze | null | undefined>} */
export async function visited(village) {
    /** @type {Maze | null | undefined} */
    let result;
    await stayAt({ ...village, y: 0 }, async () => {
        const known = recall(village);
        // Somebody else may have asked for it in the meantime
        if (known === undefined || isHalf(known)) remember(village, await grow(village));
        const now = recall(village);
        result = isHalf(now) ? undefined : now;
    }, HALF);
    return result;
}

/** Villages whose land could not be loaded, and when that was. @type {Map<string, number>} */
const failed = new Map();
/** Mazes that were half done when the world was closed. @type {Place[] | undefined} */
let waiting;
let isBusy = false;

/** Looks for villages near players where a maze should grow. */
async function look() {
    waiting ??= unfinished();
    for (const village of waiting) if (await visited(village) !== undefined) waiting = waiting.filter((other) => other !== village);
    for (const player of world.getAllPlayers()) {
        if (!player.isValid || player.dimension.id !== "minecraft:overworld") continue;
        for (const village of await slowly(villagesAround(player.location, NEAR))) {
            const key = `${village.x} ${village.z}`, known = recall(village);
            if (known === null || isMaze(known) || system.currentTick - (failed.get(key) ?? -Infinity) < LATER) continue;
            const start = system.currentTick, result = await visited(village);
            console.info(`[LOST] village ${key} took ${system.currentTick - start} until ${system.currentTick}: ${result && "maze"} ${result === undefined}`);
            if (result === undefined) failed.set(key, system.currentTick);
        }
    }
}

/** Starts to look after the villages. */
export function begin() {
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().then(() => slowly(findLost())).catch((error) => console.error(`corn mazes: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}
