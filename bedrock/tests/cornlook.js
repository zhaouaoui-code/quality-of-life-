// world: normal
// seed: 20270101
import { ask, dump, find, HOUSES, overworld, VILLAGE } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

const HOUSE = /:(oak|spruce|birch|cobblestone)_(planks|stairs)$|cobblestone$|stripped_|terracotta$|glass|_door$|:bed$/;
const near = () => {
    const found = [];
    for (let x = 3355; x < 3436; x++) for (let z = -2590; z < -2512; z++) {
        for (let block = overworld().getTopmostBlock({ x, z }), n = 0; block && n < 40; block = block.below(), n++) {
            if (/:(grass_block|dirt|stone|sand|gravel)$/.test(block.typeId)) break;
            if (HOUSE.test(block.typeId) || block.typeId.startsWith("quality_of_life")) { found.push(`${block.typeId} ${x} ${block.y} ${z}`); break; }
        }
    }
    return found;
};
test("one village", async (t) => {
    const place = { x: 3408, z: -2496 }, from = { x: place.x - 96, y: 50, z: place.z - 96 }, to = { x: place.x + 95, y: 160, z: place.z + 95 };
    await visit(t, place, 96, async () => { await find(from, to, VILLAGE); const houses = await find(from, to, HOUSES); t.log("before", houses.size, near().length, near().slice(0, 30)); });
    const { maze } = await ask(t, "visit", { place });
    t.log("maze", maze ?? "none", (await ask(t, "why", { place })).why);
    await visit(t, place, 96, async () => { t.log("after", near().filter((one) => !/corn_stalks/.test(one)).slice(0, 40)); await dump(t, "look", { x: 3344, y: 60, z: -2590 }, { x: 3446, y: 92, z: -2480 }); });
}, { ticks: 6000, alone: true });
