// world: normal
// seed: 20270101
import { ask, dump } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

test("one village", async (t) => {
    const place = { x: 3408, z: -2496 };
    const { maze } = await ask(t, "visit", { place });
    t.log(maze);
    await visit(t, place, 96, async () => dump(t, "look", { x: 3344, y: 60, z: -2590 }, { x: 3446, y: 92, z: -2480 }));
}, { ticks: 6000, alone: true });
