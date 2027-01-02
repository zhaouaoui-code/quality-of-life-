// How fast the game is with this version and with the release that players have. tools/speed.py runs this with both, each time in the same new world, and measures how long the processor works.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// speed: compare
// real: players
// world: normal
// seed: 4242
import { GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

/** Over plains and mountains to a cherry grove, as fast as a good horse. In blocks. Simulated players get no land, so this is a real one. */
const FROM = { x: 370, z: 2340 }, TO = { x: 420, z: 3300 }, STEPS = 1600, HIGH = 180;
/** Where ten players stand: in land of all kinds that one of them has come past, far apart from each other. */
const PLACES = Array.from({ length: 10 }, (_, i) => [FROM.x + i * 5, FROM.z + i * 105]);
/** And then all ten ride away from one place, each of them in a direction of his own: for so many ticks, and so many blocks in each. */
const CENTER = { x: -2400, z: 2800 }, DIRECTIONS = 1200, FAST = 0.6;
const mark = (name) => console.info(`[MARK] ${name}`);

/** On the ground, as soon as it is there. */
function stand(dimension, x, z) {
    let y = HIGH;
    try { y = dimension.getTopmostBlock({ x, z })?.y ?? HIGH; } catch { /* it isn't loaded */ }
    return { x: x + 0.5, y: y + 1, z: z + 0.5 };
}

/** How long each tick takes that goes by, in milliseconds. */
async function measure(ticks, each = () => {}) {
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
async function come(t, names) {
    const find = (name) => world.getAllPlayers().find((player) => player.name === name);
    for (const name of names) console.info(`[PLAYER] ${name}`);
    await t.until(() => names.every(find), 1200, "all players come");
    return names.map((name) => {
        find(name).setGameMode(GameMode.Creative);
        return find(name);
    });
}

test("speed", async (t) => {
    const overworld = world.getDimension("overworld"), [traveler] = await come(t, ["Traveler"]);
    const at = (i) => ({ x: FROM.x + (TO.x - FROM.x) * i / STEPS, y: HIGH, z: FROM.z + (TO.z - FROM.z) * i / STEPS });
    traveler.teleport(at(0), { dimension: overworld });
    await t.wait(200);
    mark("travel begins");
    // Both versions have to make the same land
    const land = new Set(), look = ({ x, z }) => {
        for (let a = -8; a <= 8; a++) for (let c = -8; c <= 8; c++) {
            const chunk = [Math.floor(x / 16) + a, Math.floor(z / 16) + c];
            if (overworld.isChunkLoaded({ x: chunk[0] * 16, y: 64, z: chunk[1] * 16 })) land.add(chunk.join());
        }
    };
    const travel = await measure(STEPS, (i) => {
        traveler.teleport(at(i));
        if (i % 16 === 0) look(at(i));
    });
    // What was asked for on the way still has to come
    const rest = await measure(200);
    look(TO);
    mark("travel ends");
    t.log("SPEED travel", { ...travel, chunks: land.size, rest });
    const players = [traveler, ...await come(t, PLACES.slice(1).map((_, i) => `Stander${i}`))];
    for (const [i, [x, z]] of PLACES.entries()) players[i].teleport(stand(overworld, x, z), { dimension: overworld });
    // Caves, mazes and Colories around them are made first
    await t.wait(900);
    mark("standing begins");
    const standing = await measure(1000);
    mark("standing ends");
    t.log("SPEED standing", standing);
    // Everybody gets land of his own all the time, and the caves, mazes and Colories in it
    mark("ten directions begins");
    const all = await measure(DIRECTIONS, (i) => {
        for (const [n, player] of players.entries()) {
            const turn = n * Math.PI / 5;
            player.teleport({ x: CENTER.x + Math.cos(turn) * i * FAST, y: HIGH, z: CENTER.z + Math.sin(turn) * i * FAST }, { dimension: overworld });
        }
    });
    mark("ten directions ends");
    t.log("SPEED ten directions", all);
}, { ticks: 12000 });
