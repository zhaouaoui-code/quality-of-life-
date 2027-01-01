import { test } from "./harness.js";
const short = (v) => (v ? [v.x, v.y, v.z].map((n) => Math.round(n * 1000) / 1000) : v);
test("rays", async (t) => {
    t.fill(0, 0, 0, 0, 1, 0, "minecraft:stone");
    t.fill(2, 1, 0, 2, 1, 0, "minecraft:stone");
    t.fill(4, 1, 0, 4, 1, 0, "minecraft:smooth_stone_slab");
    t.set(4, 0, 0, "minecraft:stone");
    t.fill(6, 0, 0, 6, 3, 0, "minecraft:stone");
    await t.wait(3);
    const look = (x, y, d) => {
        const hit = t.dimension.getBlockFromRay(t.at(x + 0.5, y, 0.5), { x: 0, y: -1, z: 0 }, { maxDistance: d, includePassableBlocks: false, includeLiquidBlocks: false });
        return hit ? [hit.block.typeId.slice(10), hit.face, short(hit.faceLocation), hit.block.location.y - t.origin.y] : "nothing";
    };
    for (const x of [0, 2, 4, 6]) for (const y of [2.001, 1.999, 1.5, 1.001, 0.999]) t.log("x", x, "from", y, [0.3, 0.5, 0.998, 1.01, 1.2, 3].map((d) => [d, look(x, y, d)]));
});
test("turning", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setRotation({ x: 30, y: 40 });
    for (let i = 0; i < 12; i++, await t.wait(1)) t.log(i, player.getRotation(), short(player.getViewDirection()), short(t.relative(player.location)));
});
