// Only for now: golden apples that the game itself puts into the chests of ancient cities.
// world: normal
import { BlockVolume, world } from "@minecraft/server";
import { boxOf } from "./appletools.js";
import { test } from "./harness.js";

const CITIES = [[-1384, 4744],[-1816, 3992],[-2104, 5896],[-2264, -7528],[-2552, -1752],[-2856, -1096],[-2936, 888],[-344, -7224],[-4168, 8904],[-4376, 136],[-4824, 6744],[-5176, 3256],[-5208, -1384],[-5240, 2808],[-5592, 2792],[-5592, 504],[-6040, -8008],[-6472, -7608],[-648, 5032],[-6840, -1768],[-6904, -3624],[-7080, -344],[-7112, -680],[-7176, -1752],[-7208, -3448],[-7608, 6696],[-7864, 6664],[-7944, 7400],[-9432, 6264],[-9496, -9592],[1000, 8232],[1304, -5256],[1304, -6760],[2040, -7160],[2072, -648],[2712, -3656],[3208, -9480],[3224, 7448],[3480, -10616],[40, 552],[5560, 9272],[5832, -248],[5864, 3880],[5912, 9352],[6184, -3448],[6200, -3688],[6248, 3224],[6312, 152],[7032, -200],[7096, -952],[856, 4360],[904, -5336],[9672, -7272]];
const over = () => world.getDimension("overworld");
const findAll = ({ x, z }, far, types) => {
    const found = [];
    for (let dx = -far; dx < far; dx += 32) for (let dz = -far; dz < far; dz += 32) {
        const from = { x: x + dx, y: -62, z: z + dz };
        found.push(...over().getBlocks(new BlockVolume(from, { x: from.x + 31, y: 0, z: from.z + 31 }), { includeTypes: types }, true).getBlockLocationIterator());
    }
    return found;
};
const show = (v) => `${v.x} ${v.y} ${v.z}`;

test("cities", async (t) => {
    let centers = 0, chests = 0, filled = 0;
    for (const [n, [x, z]] of CITIES.entries()) {
        for (const [i, dx] of [-40, 40].entries()) for (const [j, dz] of [-40, 40].entries()) over().runCommand(`tickingarea add circle ${x + dx} 0 ${z + dz} 4 c${i}${j} true`);
        const steps = Array.from({ length: 11 }, (_, i) => i * 16 - 80), missing = () => steps.some((dx) => steps.some((dz) => !over().isChunkLoaded({ x: x + dx, y: 0, z: z + dz })));
        for (let i = 0; i < 60 && missing(); i++) await t.wait(10);
        await t.wait(20);
        try {
            const frame = findAll({ x, z }, 64, ["minecraft:reinforced_deepslate"]), all = findAll({ x, z }, 64, ["minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel"]);
            const ends = frame.length ? ["x", "y", "z"].map((axis) => [Math.min(...frame.map((at) => at[axis])), Math.max(...frame.map((at) => at[axis]))].join("..")) : [];
            if (frame.length) centers++;
            chests += all.length;
            const lines = [];
            for (const at of all) {
                const block = over().getBlock(at), box = boxOf(block), stacks = Array.from({ length: box.size }, (_, slot) => [slot, box.getItem(slot)]).filter(([, stack]) => stack).map(([slot, stack]) => `${slot} ${stack.typeId.split(":")[1]} ${stack.amount}`);
                if (!stacks.length) continue;
                filled++;
                const beside = [[0, -1, 0], [0, 1, 0], [1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1]].map(([x, y, z]) => over().getBlock({ x: at.x + x, y: at.y + y, z: at.z + z })?.typeId.split(":")[1]);
                lines.push({ at: show(at), stacks, size: box.size, looks: block.permutation.getState("minecraft:cardinal_direction"), type: block.typeId, biome: over().getBiome(at).id, beside });
            }
            t.log(n, `city ${x} ${z}`, missing() ? "not all loaded" : "", "frame", frame.length, ends, "chests", all.length, lines);
        } catch (error) {
            t.log(n, `city ${x} ${z}`, String(error));
        }
        over().runCommand("tickingarea remove_all");
        await t.wait(10);
    }
    t.log("centers", centers, "chests", chests, "filled", filled);
}, { ticks: 24000, alone: true });
