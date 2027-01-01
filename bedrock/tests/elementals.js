import { test } from "./harness.js";
const short = (v) => (v ? [v.x, v.y, v.z].map((n) => Math.round(n * 1000) / 1000) : v);
const cast = (t, from, way, d) => {
    const n = Math.hypot(way.x, way.y, way.z);
    const hit = t.dimension.getBlockFromRay(t.at(...from), { x: way.x / n, y: way.y / n, z: way.z / n }, { maxDistance: d, includePassableBlocks: false, includeLiquidBlocks: false });
    return hit ? [hit.block.typeId.slice(10), hit.face, short(hit.faceLocation), short(t.relative(hit.block.location))] : "nothing";
};
test("far rays", async (t) => {
    t.set(0, 3, 0, "minecraft:stone");
    t.set(4, 3, 0, "minecraft:smooth_stone_slab");
    t.set(8, 3, 0, "minecraft:smooth_stone_slab", { "minecraft:vertical_half": "top" });
    t.set(12, 3, 0, "minecraft:oak_fence");
    t.set(16, 3, 0, "minecraft:heavy_core");
    await t.wait(3);
    t.log("fractions", [1.4, 1.6, 1.99, 2, 2.1, 3].map((d) => [d, cast(t, [0.5, 5.5, 0.5], { x: 0, y: -1, z: 0 }, d)]));
    t.log("sideways", [1.4, 1.6, 1.99, 2, 2.1, 3].map((d) => [d, cast(t, [-1.5, 3.3, 0.5], { x: 1, y: 0, z: 0 }, d)]));
    t.log("slanted", [1.4, 1.6, 2, 2.2, 3, 4].map((d) => [d, cast(t, [-1.5, 3.3, -1.5], { x: 1, y: 0, z: 1 }, d)]));
    for (const x of [0, 4, 8, 12, 16]) for (const [name, way] of Object.entries({ up: [0, 1, 0], down: [0, -1, 0], north: [0, 0, -1], south: [0, 0, 1], east: [1, 0, 0], west: [-1, 0, 0] })) t.log(x, "flies", name, cast(t, [x + 0.4 - way[0] * 2, 3.3 - way[1] * 2, 0.6 - way[2] * 2], { x: way[0], y: way[1], z: way[2] }, 3));
});
