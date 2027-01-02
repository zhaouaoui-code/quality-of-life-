// How fast the game is with this version and with the release that players have. tools/speed.py runs this with both, each time in the same new world, and measures how long the processor works.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// speed: compare
// real: players
// world: normal
// seed: 4242
import { world } from "@minecraft/server";
import { test } from "./harness.js";
import { FROM, HIGH, STEPS, TO, come, look, mark, measure, on, stand } from "./riding.js";

/** Where ten players stand: in land of all kinds that one of them has come past, far apart from each other. */
const PLACES = Array.from({ length: 10 }, (_, i) => [FROM.x + i * 5, FROM.z + i * 105]);
/** And then all ten ride away from one place, each of them in a direction of his own: for so many ticks, and so many blocks in each. */
const CENTER = { x: -2400, z: 2800 }, DIRECTIONS = 1200, FAST = 0.6;

test("speed", async (t) => {
    const overworld = world.getDimension("overworld"), [traveler] = await come(t, ["Traveler"]);
    traveler.teleport(on(0), { dimension: overworld });
    await t.wait(200);
    mark("travel begins");
    // Both versions have to make the same land
    const land = new Set();
    const travel = await measure(STEPS, (i) => {
        traveler.teleport(on(i));
        if (i % 16 === 0) look(land, on(i));
    });
    // What was asked for on the way still has to come
    const rest = await measure(200);
    look(land, TO);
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
