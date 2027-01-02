// What the tests of how fast the game is have in common: a way through the land, real players, and a clock.
import { GameMode, system, world } from "@minecraft/server";

/** Over plains and mountains to a cherry grove, as fast as a good horse. In blocks. Simulated players get no land, so this is a real one. */
export const FROM = { x: 370, z: 2340 }, TO = { x: 420, z: 3300 }, STEPS = 1600, HIGH = 180;
/** A place on the way. @param {number} i 0 to STEPS */
export const on = (i) => ({ x: FROM.x + (TO.x - FROM.x) * i / STEPS, y: HIGH, z: FROM.z + (TO.z - FROM.z) * i / STEPS });
export const mark = (name) => console.info(`[MARK] ${name}`);

/** On the ground, as soon as it is there. */
export function stand(dimension, x, z) {
    let y = HIGH;
    try { y = dimension.getTopmostBlock({ x, z })?.y ?? HIGH; } catch { /* it isn't loaded */ }
    return { x: x + 0.5, y: y + 1, z: z + 0.5 };
}

/** How long each tick takes that goes by, in milliseconds. @param {number} ticks @param {(i: number) => void} [each] */
export async function measure(ticks, each = () => {}) {
    const times = [];
    for (let i = 0, last = Date.now(); i < ticks; i++) {
        each(i);
        await system.waitTicks(1);
        const now = Date.now();
        times.push(now - last);
        last = now;
    }
    times.sort((a, b) => b - a);
    return { ticks, seconds: Math.round(times.reduce((sum, time) => sum + time, 0) / 100) / 10, over60: times.filter((time) => time > 60).length, over100: times.filter((time) => time > 100).length, over250: times.filter((time) => time > 250).length, longest: times.slice(0, 5) };
}

/** @param {any} t @param {string[]} names */
export async function come(t, names) {
    const find = (name) => world.getAllPlayers().find((player) => player.name === name);
    for (const name of names) console.info(`[PLAYER] ${name}`);
    await t.until(() => names.every(find), 1200, "all players come");
    return names.map((name) => {
        find(name).setGameMode(GameMode.Creative);
        return find(name);
    });
}

/** Adds the chunks around a place to a set that are loaded. @param {Set<string>} land */
export function look(land, { x, z }) {
    for (let a = -10; a <= 10; a++) for (let c = -10; c <= 10; c++) {
        const chunk = [Math.floor(x / 16) + a, Math.floor(z / 16) + c];
        if (world.getDimension("overworld").isChunkLoaded({ x: chunk[0] * 16, y: 64, z: chunk[1] * 16 })) land.add(chunk.join());
    }
}
