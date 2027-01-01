// world: normal
// seed: -731
import { find, overworld, VILLAGE } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

test("one village without a maze", async (t) => {
    const place = { x: 832, z: -4128 }, from = { x: place.x - 96, y: 50, z: place.z - 96 }, to = { x: place.x + 95, y: 160, z: place.z + 95 };
    const at = [2, 1, 0, -1, -2].map((up) => ({ x: 837, y: 68 + up, z: -4197 }));
    await visit(t, place, 96, async () => {
        const before = await find(from, to, VILLAGE);
        for (let n = 0; n < 8; n++) {
            const after = await find(from, to, VILLAGE);
            t.log(n * 110, at.map((one) => overworld().getBlock(one)?.typeId.slice(10)).join(" "), "changed", [...before].filter(([one, type]) => after.get(one) !== type).map(([one, type]) => `${type} ${one}`).slice(0, 8));
            await t.wait(100);
        }
    });
    await visit(t, place, 96, async () => t.log("later", at.map((one) => overworld().getBlock(one)?.typeId.slice(10)).join(" ")));
}, { ticks: 6000, alone: true });
