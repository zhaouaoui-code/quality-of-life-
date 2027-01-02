// For the tests of what grows by itself in new land: somebody comes nearer, as fast as one can, and somebody else looks there all the time.
import { GameMode, system } from "@minecraft/server";

/** How far one gets in a tick, in blocks. */
export const WAYS = { "on foot": 0.216, "at a run": 0.281, "on a horse": 0.6, "with elytra and rockets": 1.65 };
/** From so far away nobody has asked for the land yet, and the same for somebody who will be much nearer in ten seconds. */
const START = 460, AHEAD = 200, FAST = 0.35;

/** Somebody comes straight to a place until something is there, and looks at it. Returns what it is, how far away he still was, and how long that took. @param {any} t @param {{x: number, z: number}} place @param {number} speed @param {() => Promise<any>} find what is there, or undefined */
export async function comeTo(t, place, speed, find) {
    const from = START + (speed > FAST ? AHEAD * speed : 0), start = system.currentTick, player = t.player(0, 0, 0, { mode: GameMode.Creative }), awayNow = () => from - (system.currentTick - start) * speed;
    const clock = system.runInterval(() => {
        if (player.isValid) player.teleport({ x: place.x + 0.6 * awayNow(), y: 160, z: place.z + 0.8 * awayNow() }, { dimension: player.dimension, facingLocation: { ...place, y: 70 } });
    });
    t.cleanup.push(() => system.clearRun(clock));
    try {
        for (;;) {
            const what = await find(), away = Math.round(awayNow());
            if (what !== undefined) return { what, away, ticks: system.currentTick - start };
            t.ok(away > 0, `there is still nothing at ${place.x} ${place.z}`);
            await t.wait(5);
        }
    } finally {
        system.clearRun(clock);
        player.disconnect();
        await t.wait(5);
    }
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
