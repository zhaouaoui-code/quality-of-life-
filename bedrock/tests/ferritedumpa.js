// Writes down real land for the workshop.
// world: normal
import { ask } from "./ferriteland.js";
import { test } from "./harness.js";

test("lands", async (t) => {
    const places = [];
    for (let first = 0, count = 1; first < count; first += 30) {
        const answer = await ask(t, "places", { from: { x: 0, z: 0 }, far: 12000, first });
        count = answer.count;
        places.push(...answer.places.filter(([, , biome]) => biome === "minecraft:cherry_grove"));
    }
    t.log(places.length, "places", JSON.stringify(places.map(([x, z]) => [x, z])));
    for (const [x, z] of places.slice(0, 40)) t.log(x, z, JSON.stringify(await ask(t, "tell", { place: { x, z } })));
}, { ticks: 20 * 60 * 30, alone: true });
