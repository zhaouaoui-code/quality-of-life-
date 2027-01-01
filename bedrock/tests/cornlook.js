// world: normal
// seed: -731
import { ask, find, overworld, VILLAGE } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

test("one village with a maze", async (t) => {
    // Villages before it in the same order as in the long test load other land first
    for (const place of [{ x: 832, z: -4128 }, { x: -1024, z: -4112 }]) {
        const from = { x: place.x - 96, y: 50, z: place.z - 96 }, to = { x: place.x + 95, y: 160, z: place.z + 95 };
        const at = [2, 1, 0, -1, -2].map((up) => ({ x: 837, y: 68 + up, z: -4197 })), column = () => place.x === 832 ? at.map((one) => overworld().getBlock(one)?.typeId.slice(10)).join(" ") : "";
        let before;
        await visit(t, place, 96, async () => { before = await find(from, to, VILLAGE); t.log("first", before.size, column()); });
        const changed = async (when) => visit(t, place, 96, async () => {
            const after = await find(from, to, VILLAGE);
            t.log(when, column(), "gone", [...before].filter(([one, type]) => after.get(one) !== type).map(([one, type]) => `${type} ${one}`).slice(0, 8), "new", [...after].filter(([one]) => !before.has(one)).map(([one, type]) => `${type} ${one}`).filter((one) => !/hay_block|oak_fence|barrel/.test(one)).slice(0, 8));
        });
        await changed("loaded again, without a maze");
        await changed("and again");
        const { maze } = await ask(t, "visit", { place });
        t.log("maze", maze?.middle ?? "none");
        await changed("with the maze");
    }
}, { ticks: 6000, alone: true });
