// For the tests of what grows by itself in new land: somebody comes nearer, as fast as one can, and somebody else looks there all the time.
import { GameMode, system } from "@minecraft/server";

/** How far one gets in a tick, in blocks. */
export const WAYS = { "on foot": 0.216, "at a run": 0.281, "on a horse": 0.6, "with elytra and rockets": 1.65 };
/** After so many ticks without any work nothing is missing any more where somebody is. */
const QUIET = 100;
/** When the add-on last worked on land, as far as it was asked. */
let busy = 0;
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id === "quality_of_life:land_answer" && message) busy = system.currentTick;
}, { namespaces: ["quality_of_life"] });

/** From so far away nobody has asked for the land yet, and the same for somebody who will be much nearer in 15 seconds. */
const START = 460, AHEAD = 450, FAST = 0.35;

/**
 * Somebody comes straight to a place, from where all around him is done like for everybody who came there on his own, until something is there, and looks at it. Returns what it is, how far away he still was, and how long that took. Less than 0 blocks away means that he had arrived already.
 * @param {any} t @param {{x: number, z: number}} place @param {number} speed @param {() => Promise<any>} find what is there, or undefined @param {number} [stays] how many ticks he waits there for it
 */
export async function comeTo(t, place, speed, find, stays = 0) {
    const from = START + (speed > FAST ? AHEAD * speed : 0), player = t.player(0, 0, 0, { mode: GameMode.Creative }), awayNow = () => from - (start && system.currentTick - start) * speed;
    let start = 0;
    const clock = system.runInterval(() => {
        const away = Math.max(0, awayNow());
        if (player.isValid) player.teleport({ x: place.x + 0.6 * away, y: 160, z: place.z + 0.8 * away }, { dimension: player.dimension, facingLocation: { ...place, y: 70 } });
    });
    t.cleanup.push(() => system.clearRun(clock));
    try {
        system.sendScriptEvent("quality_of_life:slowly_budget", "40");
        busy = system.currentTick;
        await t.until(() => {
            system.sendScriptEvent("quality_of_life:land_ask", "");
            return system.currentTick - busy >= QUIET;
        }, 6000, "nothing that is missing around him");
        system.sendScriptEvent("quality_of_life:slowly_budget", "");
        start = system.currentTick;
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
