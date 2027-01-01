// The Colory in real land.
// world: normal
import { BlockVolume, world } from "@minecraft/server";
import { dump } from "./coloryland.js";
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
                const found = {};
                for (const type of ["gold_block", "diamond_block", "emerald_block", "lapis_block", "netherite_block", "iron_block", "redstone_block", "coal_block", "quartz_block", "sponge", "sea_lantern"].map((name) => `minecraft:${name}`).concat(SEED)) {
                    const all = [...dimension.getBlocks(new BlockVolume({ x: place.x - 64, y: -64, z: place.z - 64 }, { x: place.x + 63, y: 100, z: place.z + 63 }), { includeTypes: [type] }, true).getBlockLocationIterator()];
                    if (all.length) found[type.slice(10)] = `${all.length} at ${all[0].x - place.x} ${all[0].y} ${all[0].z - place.z}`;
                }
                t.log("place", place.x, place.z, found, "surface", dimension.getTopmostBlock(place)?.location.y, "in", Date.now() - now, "ms");
                const start = Date.now();
                await dump(t, `land_${place.x}_${place.z}`, { x: place.x - 48, y: -62, z: place.z - 48 }, { x: place.x + 47, y: 76, z: place.z + 47 });
                t.log("read in", Date.now() - start, "ms", dimension.getBiome({ ...place, y: 64 }).id, dimension.getBiome({ ...place, y: -40 }).id);
            });
        } catch (error) {
            t.log("place", place.x, place.z, String(error));
        }
    }
}, { ticks: 20 * 60 * 22, alone: true });
