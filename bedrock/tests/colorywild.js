// The Colory in real land.
// world: normal
import { BlockPermutation, BlockVolume, system, world } from "@minecraft/server";
import { dump, overworld } from "./coloryland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

const SEED = "quality_of_life:colory_seed";
const PLACEMENT = { spacing: 27, separation: 12, salt: 58204417n };
class Chance {
    constructor(seed) { this.seed = BigInt.asUintN(48, seed ^ 0x5DEECE66Dn); }
    below(bound) {
        this.seed = BigInt.asUintN(48, this.seed * 0x5DEECE66Dn + 0xBn);
        const number = Number(BigInt.asUintN(31, this.seed >> 17n));
        return (bound & bound - 1) === 0 ? Math.floor(bound * number / 2 ** 31) : number % bound;
    }
}
const startIn = (x, z, seed) => {
    const chance = new Chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + seed + PLACEMENT.salt), range = PLACEMENT.spacing - PLACEMENT.separation;
    return { x: (x * PLACEMENT.spacing + chance.below(range)) * 16, z: (z * PLACEMENT.spacing + chance.below(range)) * 16 };
};

test("land for the plan", async (t) => {
    const seed = BigInt(world.seed);
    t.log("seed", String(seed));
    let n = 0;
    for (let ring = 0; n < 42; ring++) for (let a = -ring; a <= ring; a++) for (let b = -ring; b <= ring; b++) {
        if (Math.max(Math.abs(a), Math.abs(b)) !== ring || n >= 42) continue;
        const place = startIn(a, b, seed), now = Date.now();
        n++;
        try {
            await visit(t, place, 64, async (dimension) => {
                const found = [];
                for (let y = -64; y <= -60; y++) for (const at of dimension.getBlocks(new BlockVolume({ x: place.x - 64, y, z: place.z - 64 }, { x: place.x + 63, y, z: place.z + 63 }), { includeTypes: [SEED] }, true).getBlockLocationIterator()) found.push(at);
                const xs = found.map(({ x }) => x), zs = found.map(({ z }) => z), from = { x: Math.min(...xs) - 8, z: Math.min(...zs) - 8 };
                t.log("place", place.x, place.z, "seeds", found.length, found[0]?.y, "from", from.x, from.z, "to", Math.max(...xs) + 7, Math.max(...zs) + 7, "surface", dimension.getTopmostBlock(place)?.location.y, "in", Date.now() - now, "ms");
                if (!found.length) return;
                const start = Date.now();
                await dump(t, `land_${place.x}_${place.z}`, { x: from.x - 16, y: -62, z: from.z - 16 }, { x: from.x + 79, y: 76, z: from.z + 79 });
                t.log("read in", Date.now() - start, "ms", dimension.getBiome({ ...place, y: 64 }).id, dimension.getBiome({ ...place, y: -40 }).id);
            });
        } catch (error) {
            t.log("place", place.x, place.z, String(error));
        }
    }
}, { ticks: 20 * 60 * 22, alone: true });

test("how lichen holds on", async (t) => {
    const at = t.at(0, 260, 0), dimension = overworld();
    for (let bit = 0; bit < 6; bit++) {
        const middle = { x: at.x + 4 * bit, y: at.y, z: at.z };
        for (const [side, x, y, z] of [["down", 0, -1, 0], ["up", 0, 1, 0], ["north", 0, 0, -1], ["south", 0, 0, 1], ["west", -1, 0, 0], ["east", 1, 0, 0]]) {
            dimension.fillBlocks(new BlockVolume({ x: middle.x - 1, y: middle.y - 1, z: middle.z - 1 }, { x: middle.x + 1, y: middle.y + 1, z: middle.z + 1 }), "minecraft:air");
            dimension.setBlockType({ x: middle.x + x, y: middle.y + y, z: middle.z + z }, "minecraft:stone");
            dimension.setBlockPermutation(middle, BlockPermutation.resolve("minecraft:glow_lichen", { multi_face_direction_bits: 1 << bit }));
            // Something else beside it, so that it looks whether it still holds on
            dimension.setBlockType({ x: middle.x - (x || 1), y: middle.y, z: middle.z }, "minecraft:stone");
            await system.waitTicks(4);
            const block = dimension.getBlock(middle);
            t.log("bit", 1 << bit, "wall", side, block?.typeId, JSON.stringify(block?.permutation.getAllStates()));
        }
    }
});
