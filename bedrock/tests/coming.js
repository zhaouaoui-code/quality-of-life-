// For the tests of what grows by itself in new land: somebody comes nearer, as fast as one can, and somebody else looks there all the time.
import { GameMode, system } from "@minecraft/server";

/** How far one gets in a tick, in blocks. */
export const WAYS = { "on foot": 0.216, "at a run": 0.281, "on a horse": 0.6, "with elytra and rockets": 1.65 };
/** So much farther away than the add-on looks nobody has asked for the land yet, and the same for somebody who will be much nearer in 75 seconds. */
const MORE = 12, AHEAD = 1500, FAST = 0.35;

/**
 * Somebody comes straight to a place until something is there, and looks at it. Returns what it is, how far away he still was, and how long that took. Less than 0 blocks away means that he had arrived already.
 * @param {any} t @param {{x: number, z: number}} place @param {number} speed @param {() => Promise<any>} find what is there, or undefined @param {{near?: number, stays?: number}} [more] how far away the add-on begins, and how many ticks he waits there for it
 */
export async function comeTo(t, place, speed, find, { near = 448, stays = 0 } = {}) {
    const from = near + MORE + (speed > FAST ? AHEAD * speed : 0), start = system.currentTick, player = t.player(0, 0, 0, { mode: GameMode.Creative }), awayNow = () => from - (system.currentTick - start) * speed;
    const clock = system.runInterval(() => {
        const away = Math.max(0, awayNow());
        if (player.isValid) player.teleport({ x: place.x + 0.6 * away, y: 160, z: place.z + 0.8 * away }, { dimension: player.dimension, facingLocation: { ...place, y: 70 } });
    });
    t.cleanup.push(() => system.clearRun(clock));
    try {
        for (;;) {
            const what = await find(), away = Math.round(awayNow());
            if (what !== undefined) return { what, away, ticks: system.currentTick - start };
            t.ok(away > -stays * speed, `there is still nothing at ${place.x} ${place.z}`);
            await t.wait(5);
        }
    } finally {
        system.clearRun(clock);
        player.disconnect();
        await t.wait(5);
    }
}

/**
 * Several go off from one place, each into another direction. Returns for each kind of thing how many of its places somebody could see after the first half a minute, and how many of those were done by then.
 * @param {any} t @param {{from: {x: number, z: number}, count: number, speed: number, ticks: number}} way @param {Record<string, {sight: number, places: {x: number, z: number}[], isDone: (place: {x: number, z: number}) => Promise<boolean>}>} kinds
 */
export async function goOff(t, { from, count, speed, ticks }, kinds) {
    const start = system.currentTick, far = () => (system.currentTick - start) * speed, ways = Array.from({ length: count }, (_, i) => 2 * Math.PI * (i + 0.3) / count).map((turn) => ({ x: Math.cos(turn), z: Math.sin(turn) }));
    const players = ways.map(() => t.player(0, 0, 0, { mode: GameMode.Creative })), at = (way, away) => ({ x: from.x + way.x * away, y: 160, z: from.z + way.z * away });
    const clock = system.runInterval(() => players.forEach((player, i) => void (player.isValid && player.teleport(at(ways[i], far()), { dimension: player.dimension, facingLocation: at(ways[i], far() + 100) }))));
    t.cleanup.push(() => system.clearRun(clock));
    const seen = Object.fromEntries(Object.keys(kinds).map((name) => [name, { seen: 0, done: 0 }])), met = new Set();
    while (system.currentTick - start < ticks) {
        for (const [name, { sight, places, isDone }] of Object.entries(kinds)) for (const place of places) {
            if (met.has(place) || !ways.some((way) => Math.hypot(at(way, far()).x - place.x, at(way, far()).z - place.z) <= sight)) continue;
            met.add(place);
            const isEarly = system.currentTick - start < 600, isThere = await isDone(place);
            if (isEarly) continue;
            seen[name].seen++;
            if (isThere) seen[name].done++;
        }
        await t.wait(5);
    }
    system.clearRun(clock);
    for (const player of players) player.disconnect();
    await t.wait(5);
    return seen;
}

/** Somebody stays at a place and looks towards another one while he waits for a command to bring him away. Returns where he comes to, and how many ticks that took. @param {any} t @param {import("@minecraft/server").Vector3} at @param {import("@minecraft/server").Vector3} target @param {string} command */
export async function askWhileLooking(t, at, target, command) {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), { dimension } = player, isThere = () => Math.hypot(player.location.x - at.x, player.location.z - at.z) < 8;
    player.teleport(at, { facingLocation: target });
    await t.wait(1);
    const start = system.currentTick, clock = system.runInterval(() => void (player.isValid && isThere() && player.teleport(at, { dimension, facingLocation: target })));
    t.cleanup.push(() => system.clearRun(clock));
    player.runCommand(command);
    await t.until(() => !isThere(), 6000, `brought away by ${command}`);
    system.clearRun(clock);
    const ticks = system.currentTick - start;
    await t.wait(5);
    const { location } = player;
    player.disconnect();
    return { location, ticks };
}

/** Somebody stays at a place and looks where he is told to, until he leaves. @param {any} t @param {import("@minecraft/server").Vector3} at @param {import("@minecraft/server").Vector3} target */
export function watch(t, at, target) {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), look = { target };
    const clock = system.runInterval(() => void (player.isValid && player.teleport(at, { facingLocation: look.target })));
    const leave = () => {
        system.clearRun(clock);
        if (player.isValid) player.disconnect();
    };
    t.cleanup.push(leave);
    return { lookAt: (other) => void (look.target = other), leave };
}
