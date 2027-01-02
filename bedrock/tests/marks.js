// For one run: where new land has no mark.
// world: normal
import { system, world } from "@minecraft/server";
import { findPlaces, HALF } from "./ferritecaves.js";
import { overworld, visit } from "./ferriteland.js";
import { test } from "./harness.js";

const isMarked = (x, z) => overworld().getBlock({ x: x + 8, y: -64, z: z + 8 })?.permutation.getState("infiniburn_bit") === true;
/** A map of the chunks, as rows of letters. */
function map({ x, z }, half) {
    const rows = [];
    for (let c = z - half; c < z + half; c += 16) {
        let row = "";
        for (let a = x - half; a < x + half; a += 16) {
            const at = { x: a + 8, y: -64, z: c + 8 };
            row += !overworld().isChunkLoaded(at) ? "?" : isMarked(a, c) ? "." : "X";
        }
        rows.push(row);
    }
    return rows.join("|");
}
const missing = ({ x, z }, half) => {
    const found = [];
    for (let a = x - half; a < x + half; a += 16) for (let c = z - half; c < z + half; c += 16) if (!isMarked(a, c)) found.push({ x: a, z: c });
    return found;
};
for (const [name, biome] of [["cherries", "minecraft:cherry_grove"], ["pale", "minecraft:pale_garden"]]) test(`marks below ${name}`, async (t) => {
    const places = (await findPlaces(t, biome, 12000)).slice(0, 10);
    for (const place of places) {
        for (const half of [64, HALF[2]]) await visit(t, place, half, async (dimension) => {
            const maps = [map(place, half)];
            for (const wait of [20, 100, 400]) { await t.wait(wait); maps.push(map(place, half)); }
            t.log(place, "half", half, maps.join("   "));
            const some = missing(place, half).slice(0, 40), kinds = {};
            for (const { x, z } of some) {
                const top = dimension.getTopmostBlock({ x: x + 8, z: z + 8 }), key = `${dimension.getBlock({ x: x + 8, y: -64, z: z + 8 })?.typeId} at ${dimension.getBiome({ x: x + 8, y: -64, z: z + 8 }).id}, ${dimension.getBiome({ x: x + 8, y: top?.y ?? 64, z: z + 8 }).id}, corner ${dimension.getBiome({ x, y: top?.y ?? 64, z }).id}`;
                kinds[key] = (kinds[key] ?? 0) + 1;
            }
            t.log("missing", some.length, kinds);
        });
    }
}, { ticks: 20 * 60 * 20, alone: true });
