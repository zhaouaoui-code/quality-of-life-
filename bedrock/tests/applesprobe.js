// Only for now: where there are ancient cities.
// world: normal
import { test } from "./harness.js";

test("where cities are", async (t) => {
    for (let x = -8000; x <= 8000; x += 1600) for (let z = -8000; z <= 8000; z += 1600) {
        console.info(`[CONSOLE] execute positioned ${x} 0 ${z} run locate structure ancient_city`);
        await t.wait(4);
    }
    await t.wait(200);
}, { ticks: 2000 });
