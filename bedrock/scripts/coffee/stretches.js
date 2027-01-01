// How much is left in a river. It is divided into stretches, and whoever pans there takes from the same one. New sand keeps coming down the river.
import { system, world } from "@minecraft/server";
import { every } from "../lib/ticks.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{left: number, since: number, isEmpty: boolean}} Stretch How many scoops are left, since when more of them come back, and whether it was emptied and isn't worth it yet. */

/** How many scoops there are in a whole stretch. */
const WHOLE = 40;
/** One of them comes back after so many ticks, if nobody takes any meanwhile, because that stirs everything up. After a day all of them are there. */
const COMES_BACK = 600;
/** An emptied stretch works again when so many are back. */
const WORTH_IT = 10;
const SIZE = 16;
/** How often full ones are forgotten and the clock is saved. */
const TIDY = 200;
const STRETCH = "quality_of_life:river ", CLOCK = "quality_of_life:river_clock";

/** All that are not full. @type {Map<string, Stretch> | undefined} */
let stretches;
/** How long rivers have been flowing, and what the tick and the clock of the world were then. */
const flow = { time: 0, tick: 0, clock: 0 };

/** @param {Block} block */
const keyOf = ({ x, z }) => `${Math.floor(x / SIZE)} ${Math.floor(z / SIZE)}`;

/** The world keeps what is not full. */
function all() {
    if (stretches) return stretches;
    stretches = new Map();
    for (const id of world.getDynamicPropertyIds()) {
        if (!id.startsWith(STRETCH)) continue;
        const [left, since, isEmpty] = String(world.getDynamicProperty(id)).split(" ").map(Number);
        stretches.set(id.slice(STRETCH.length), { left, since, isEmpty: isEmpty === 1 });
    }
    const [time, clock] = String(world.getDynamicProperty(CLOCK) ?? `0 ${world.getAbsoluteTime()}`).split(" ").map(Number);
    Object.assign(flow, { time, clock, tick: system.currentTick });
    return stretches;
}

/** The clock of the world also knows when everybody slept. But commands can turn it back, and it can stand still. Then the ticks count. */
function now() {
    const tick = system.currentTick, clock = world.getAbsoluteTime();
    flow.time += Math.max(tick - flow.tick, clock - flow.clock, 0);
    flow.tick = tick;
    flow.clock = clock;
    return flow.time;
}
const saveClock = () => world.setDynamicProperty(CLOCK, `${now()} ${flow.clock}`);

/** @param {string} key @param {Stretch | undefined} stretch nothing if it is full */
function save(key, stretch) {
    if (stretch) all().set(key, stretch);
    else all().delete(key);
    world.setDynamicProperty(STRETCH + key, stretch && `${stretch.left} ${stretch.since} ${Number(stretch.isEmpty)}`);
    if (!all().size) world.setDynamicProperty(CLOCK, undefined);
}

/** How a stretch is by now. Nothing means that it is full. @param {string} key */
function read(key) {
    const stretch = all().get(key), came = stretch ? Math.floor((now() - stretch.since) / COMES_BACK) : 0;
    if (!stretch || came <= 0) return stretch;
    stretch.left += came;
    stretch.since += came * COMES_BACK;
    if (stretch.left >= WORTH_IT) stretch.isEmpty = false;
    if (stretch.left < WHOLE) return stretch;
    save(key, undefined);
    return undefined;
}

/** How many scoops somebody can take here. @param {Block} block */
export function scoopsLeft(block) {
    const stretch = read(keyOf(block));
    return stretch?.isEmpty ? 0 : (stretch?.left ?? WHOLE);
}

/** Takes one scoop out of the river. Returns whether there was one. @param {Block} block */
export function takeScoop(block) {
    const key = keyOf(block), last = read(key);
    if (last?.isEmpty) return false;
    const left = (last?.left ?? WHOLE) - 1;
    save(key, { left, since: now(), isEmpty: left === 0 });
    saveClock();
    return true;
}

/** How many stretches the world remembers. */
export const notFull = () => all().size;

/** Forgets what is full again. */
export function tidy() {
    for (const key of [...all().keys()]) read(key);
    if (all().size) saveClock();
}
every(TIDY, tidy);
