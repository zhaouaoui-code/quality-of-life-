// Lets corn mazes grow beside villages. That happens as soon as somebody comes near enough, long before he sees the place, and a little in every tick.
import { BlockVolume, system, world } from "@minecraft/server";
import { Dice, mix } from "../ferrite/dice.js";
import { known as existing } from "../gremlins/grounds.js";
import { askFor, isOnTheWay, isSeen, placesToCome } from "../lib/coming.js";
import { biomeAt } from "../lib/places.js";
import { slowly } from "../lib/slowly.js";
import { stayAt } from "../lib/staying.js";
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
/** @typedef {import("../lib/staying.js").Turn} Turn */

/** How near somebody has to be, in blocks. Farther than most see, and on a horse it takes longer to get there than most mazes need. */
const NEAR = 576;
/** How far from the start of a village the land is looked at. A village can't be wider. */
const HALF = 96;
/** When a village can be tried again after its land didn't come, or after somebody looked at it all the time. */
const LATER = 1200;
/** No maze appears where somebody sees it. What is farther away than that nobody notices. */
const SIGHT = 256;
/** A maze can be so much nearer than the start of its village. */
const WIDE = 64;
/** A maze should not appear in front of somebody, or around him, so nobody is so near to its middle then. */
const TOO_NEAR = 40;
/** How far the leaves of trees reach that stand in the maze. */
const CROWN = 8, TALLEST = 34;
/** Huts of earth look like hills, and rooms below the grass like land. Who lives in one has some of these there, and no maze comes so near to them, in blocks: beside, below the lowest ground and above the highest. */
const HOME = [
    "chest", "barrel", "bed", "crafting_table", "furnace", "lit_furnace", "torch", "lantern", "campfire", "ladder",
    ...["wooden", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar"].map((wood) => `${wood}_door`),
], BESIDE = 5, BELOW = 5, ABOVE = 6;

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
    const around = new BlockVolume({ x: west - BESIDE, y: low - BELOW, z: north - BESIDE }, { x: east + BESIDE, y: high + ABOVE, z: south + BESIDE });
    if (ground.dimension.containsBlock(around, { includeTypes: existing(...HOME) }, true)) return undefined;
    /** @type {Plan} */
    const plan = { ...place, number, ...packed(heights.after) };
    return { plan, felled };
}

/** Whether somebody is too near to where the middle of a maze will be. @param {Place} middle */
const isBeside = (middle) => overworld().getPlayers().some(({ location: { x, z } }) => Math.hypot(x - middle.x, z - middle.z) < TOO_NEAR);

/** Looks for a place beside a village. Null if it has no room for a maze, and undefined if it has some, but somebody is there. @param {Ground} ground @param {Dice} dice */
function* makePlan(ground, dice) {
    const number = Math.floor(dice.between(1, 2 ** 31));
    /** @type {null | undefined} */
    let none = null;
    for (const { middle, turn } of yield* candidates(ground, dice)) {
        if (isBeside(middle)) {
            none = undefined;
            continue;
        }
        const found = yield* planAt(ground, { middle, turn }, number);
        if (found) return found;
    }
    return none;
}

/** Whether the land where a maze will be still is as it was when it was read. @param {Ground} ground @param {Plan} plan */
function* isAsBefore(ground, plan) {
    const { high, kind } = ground;
    for (let x = AREA.west; x <= AREA.east; x++) {
        for (let z = AREA.north; z <= AREA.south; z++) {
            const place = inWorld(plan, x, z), column = ground.at(place.x, place.z), before = [high[column], kind[column]];
            // There is no water, or else no maze would fit there
            ground.readColumn(place.x, place.z, column, true);
            if (high[column] !== before[0] || kind[column] !== before[1]) return false;
        }
        yield;
    }
    return true;
}

/** What one sees of a maze from far away: the tops of its corn, or of the trees that stood there. @param {Plan} plan @param {import("@minecraft/server").Vector3[]} felled */
function visible({ middle, heights, low }, felled) {
    const high = low + Math.max(...[...heights].map((letter) => parseInt(letter, 36))) + 3.5, tops = [...felled].sort((a, b) => b.y - a.y).slice(0, 4);
    return [-12, -6, 0, 6, 12].flatMap((x) => [-12, -6, 0, 6, 12].map((z) => ({ x: middle.x + x, y: high, z: middle.z + z }))).concat(tops);
}

/** What becomes of a village whose land is there. Undefined if somebody would see it, or is in the way. @param {Place} village @param {Turn} turn @param {string} [asker] see isSeen() @returns {Promise<Maze | null | undefined>} */
async function grow(village, turn, asker) {
    const dimension = overworld(), before = recall(village);
    /** @param {Plan} plan @param {import("@minecraft/server").Vector3[]} [felled] */
    const watched = (plan, felled = []) => {
        const places = visible(plan, felled);
        return () => isBeside(plan.middle) || isSeen(places, SIGHT, asker);
    };
    if (isHalf(before)) return await turn.untilUnseen(watched(before.plan)) ? turn.slowly(build(dimension, before.plan)) : undefined;
    const middle = { x: village.x + 8, z: village.z + 8 };
    if (!STARTS.includes(biomeAt(dimension, { ...middle, y: dimension.getTopmostBlock(middle)?.y ?? 64 })?.id ?? "")) return null;
    const ground = new Ground(dimension, { x: village.x - HALF, z: village.z - HALF }, 2 * HALF);
    await turn.think(ground.read());
    const dice = new Dice(mix(village.x, village.z, Number(BigInt.asIntN(32, BigInt(world.seed)))));
    if (!isVillage(ground)) return null;
    const found = await turn.think(makePlan(ground, dice));
    if (!found) return found;
    const { plan, felled } = found, isWatched = watched(plan, felled);
    // Somebody may have built something there until nobody looks any more. Then another place is looked for later.
    if (!await turn.untilUnseen(isWatched) || !await turn.think(isAsBefore(ground, plan)) || isWatched()) return undefined;
    remember(village, { plan });
    clear(dimension, felled);
    return turn.slowly(build(dimension, plan));
}

/** What became of a village. Its maze grows now if it hasn't yet. Undefined if the land can't be loaded, or if somebody would see it. @param {Place} village @param {import("../lib/slowly.js").Need} [need] in which tick somebody gets there. If it is missing he waits for it @param {() => boolean} [isNeeded] whether anybody still comes there when it is its turn @returns {Promise<Maze | null | undefined>} @param {string} [asker] see isSeen() */
export async function visited(village, need, isNeeded, asker) {
    /** @type {Maze | null | undefined} */
    let result;
    await stayAt({ ...village, y: 0 }, async (turn) => {
        const known = recall(village);
        // Somebody else may have asked for it in the meantime
        const grown = known === undefined || isHalf(known) ? await grow(village, turn, asker) : undefined;
        if (grown !== undefined) remember(village, grown);
        const now = recall(village);
        result = isHalf(now) ? undefined : now;
    }, HALF, need, isNeeded, `maze ${village.x} ${village.z}`);
    return result;
}

/** Villages whose land could not be loaded, and when that was. @type {Map<string, number>} */
const failed = new Map();
/** Mazes that were half done when the world was closed. @type {Place[] | undefined} */
let waiting;
/** What is asked for, and when somebody needs it. @type {Map<string, import("../lib/slowly.js").Need>} */
const asked = new Map();
let isBusy = false;

/** @param {Place} village */
const keyOf = ({ x, z }) => `${x} ${z}`;
/** Whether a maze should grow there, and not again right after that went wrong. @param {Place} village */
function isLeft(village) {
    const known = recall(village);
    return known !== null && !isMaze(known) && system.currentTick - (failed.get(keyOf(village)) ?? -Infinity) >= LATER;
}

/** Lets the mazes grow that are still missing near players, those first that somebody reaches first. */
async function look() {
    // Those that were half done don't wait for anybody
    waiting = (waiting ?? unfinished()).filter((village) => isHalf(recall(village)));
    const halfDone = new Set(waiting.map(keyOf)), villages = [...waiting.map((village) => ({ ...village, soon: 0 })), ...(await slowly(placesToCome(villagesAround, NEAR, SIGHT + WIDE))).filter((village) => !halfDone.has(keyOf(village)))];
    /** @param {Place} village */
    const isNeeded = (village) => halfDone.has(keyOf(village)) || isOnTheWay(village, NEAR, SIGHT + WIDE);
    askFor(asked, villages.filter(isLeft), (village, need) => visited(village, need, () => isNeeded(village)), (village) => void (isNeeded(village) && failed.set(keyOf(village), system.currentTick)));
}

/** Starts to look after the villages. */
export function begin() {
    every(40, () => {
        if (isBusy) return;
        isBusy = true;
        look().then(() => slowly(findLost())).catch((error) => console.error(`corn mazes: ${error} ${error instanceof Error ? error.stack : ""}`)).finally(() => void (isBusy = false));
    });
}
