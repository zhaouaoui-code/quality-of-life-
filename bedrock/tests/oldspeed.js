// How fast the game is with this version and with the release that players have. tools/speed.py runs this with both, each time in the same new world, and measures how long the processor works.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// speed: compare
// world: normal
// seed: 4242
import { GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

/** Past four villages, over plains and mountains, to a cherry grove. In blocks. */
const FROM = { x: 320, z: 760 }, TO = { x: 420, z: 3300 }, STEPS = 2400, HIGH = 180;
/** Where ten players stand: in land of all kinds that one of them has come past, far apart from each other. */
const PLACES = [[330, 780], [320, 1100], [330, 1420], [340, 1740], [360, 2060], [370, 2380], [390, 2700], [410, 3020], [420, 3300], [300, 900]];
const mark = (name) => console.info(`[MARK] ${name}`);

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

test("speed", async (t) => {
    const overworld = world.getDimension("overworld"), traveler = t.player(0, 0, 0, { mode: GameMode.Creative });
    const at = (i) => ({ x: FROM.x + (TO.x - FROM.x) * i / STEPS, y: HIGH, z: FROM.z + (TO.z - FROM.z) * i / STEPS });
    traveler.teleport(at(0), { dimension: overworld });
    await t.wait(200);
    mark("travel begins");
    const travel = await measure(STEPS, (i) => traveler.teleport(at(i)));
    // What was asked for on the way still has to come
    const land = (place) => overworld.isChunkLoaded({ x: place.x, y: 64, z: place.z });
    const rest = await t.until(() => [-96, 0, 96].every((x) => [-96, 0, 96].every((z) => land({ x: TO.x + x, z: TO.z + z }))), 1200, "the land is there");
    mark("travel ends");
    t.log("SPEED travel", { ...travel, rest });
    const players = [traveler];
    for (const [i, [x, z]] of PLACES.entries()) {
        players[i] ??= t.player(0, 0, 0);
        players[i].teleport({ x: x + 0.5, y: HIGH, z: z + 0.5 }, { dimension: overworld });
        players[i].addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    }
    await t.wait(600);
    mark("standing begins");
    const standing = await measure(1200);
    mark("standing ends");
    t.log("SPEED standing", standing);
}, { ticks: 9000 });
