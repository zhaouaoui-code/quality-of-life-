// How fast the game is in a world of the release that players have: in land that is completely there, somebody opens the world at home, rides away, rides back, and stays there.
// tools/speed.py makes the land with that release, and then opens copies of it with both versions. tests/oldspeed.js does the same in new land.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// speed: again
// real: players
// world: normal
// seed: 4242
import { world } from "@minecraft/server";
import { restartTest } from "./harness.js";
import { FROM, HIGH, STEPS, TO, come, look, mark, measure, on, stand } from "./riding.js";

/** Somebody has left a block deep in the ground of each chunk, because the game only saves those in which something has changed. */
const MARK = "minecraft:glass";
const overworld = () => world.getDimension("overworld");
/** What the traveler comes past on the way sees less far to the sides than both of these ways together, and than so many blocks more at its ends. */
const ASIDE = 96, BEYOND = 128;

restartTest("speed", async (t) => {
    const [traveler] = await come(t, ["Traveler"]), chunks = new Set(), marked = new Set();
    for (const [side, from, to] of [[-ASIDE, FROM.z - BEYOND, TO.z + BEYOND], [ASIDE, TO.z + BEYOND, FROM.z - BEYOND]]) {
        for (let i = 0; i < STEPS; i++) {
            const at = { x: FROM.x + side, y: HIGH, z: from + (to - from) * i / STEPS };
            traveler.teleport(at, { dimension: overworld() });
            await t.wait(1);
            if (i % 10) continue;
            look(chunks, at);
            for (const chunk of chunks) {
                const [x, z] = chunk.split(",").map(Number), place = { x: x * 16 + 8, y: -58, z: z * 16 + 8 };
                if (marked.has(chunk) || Math.hypot(place.x - at.x, place.z - at.z) > 128) continue;
                overworld().setBlockType(place, MARK);
                marked.add(chunk);
            }
        }
    }
    await t.wait(200);
    // At home
    traveler.teleport(stand(overworld(), FROM.x, FROM.z), { dimension: overworld() });
    await t.wait(200);
    t.log(chunks.size, "chunks came past,", marked.size, "of them are old land now");
    await t.together();
}, async (t) => {
    mark("at home begins");
    const [home] = await Promise.all([measure(1200), come(t, ["Traveler"])]);
    mark("at home ends");
    t.log("SPEED at home", home);
    const traveler = world.getAllPlayers()[0], seen = new Set();
    t.ok(Math.hypot(traveler.location.x - FROM.x, traveler.location.z - FROM.z) < 20, "the traveler is somewhere else");
    for (const [part, from, to] of [["there", 0, STEPS], ["back", STEPS, 0]]) {
        mark(`${part} begins`);
        const way = await measure(STEPS, (i) => {
            const at = on(from + (to - from) * i / STEPS);
            traveler.teleport(at, { dimension: overworld() });
            if (i % 16 === 0) look(seen, at);
        });
        mark(`${part} ends`);
        t.log(`SPEED ${part}`, way);
    }
    // What was asked for on the way is done by then
    await t.wait(400);
    mark("at home again begins");
    const again = await measure(1000);
    mark("at home again ends");
    t.log("SPEED at home again", again);
    let old = 0, fresh = 0;
    for (const chunk of seen) {
        const [x, z] = chunk.split(",").map(Number), place = { x: x * 16 + 8, y: -58, z: z * 16 + 8 };
        // Only what is around home is still there
        if (!overworld().isChunkLoaded(place)) continue;
        if (overworld().getBlock(place)?.typeId === MARK) old++;
        else fresh++;
    }
    t.log("of the land around home", old, "chunks are old and", fresh, "new");
    t.ok(old > 90 && fresh < 5, "this was not old land");
}, { ticks: 12000 });
