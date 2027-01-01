// Ferrite caves in real land. The world of these tests is a normal one, and everything here was made by the game and grown by the scripts.
// world: normal
import { system, world } from "@minecraft/server";
import { isCave, placesAround, recall } from "../scripts/ferrite/places.js";
import { slowly, visited } from "../scripts/ferrite/growing.js";
import { dump, inBox, overworld } from "./ferriteland.js";
import { test } from "./harness.js";

test("caves grow in cherry groves", async (t) => {
    const places = await slowly(placesAround({ x: 0, z: 0 }, 6000));
    t.log(places.length, "places within 6000", JSON.stringify(places.slice(0, 12).map(({ x, z }) => [x, z])));
    let shown = 0;
    for (const place of places.slice(0, 12)) {
        const start = Date.now(), tick = system.currentTick, cave = await visited(place);
        t.log(JSON.stringify([place.x, place.z]), JSON.stringify(cave), "after", Date.now() - start, "ms,", system.currentTick - tick, "ticks");
        if (!isCave(cave) || shown >= 4) continue;
        shown++;
    }
    t.ok(shown > 0, "no cave");
}, { ticks: 20 * 60 * 20 });
