// A map of pale gardens, and how many of them have a start of a cave for some distances.
// world: normal
import { system, world } from "@minecraft/server";
import { test } from "./harness.js";

const overworld = () => world.getDimension("overworld");
test("pale gardens", async (t) => {
    const far = 8000, step = 32, wide = 2 * far / step;
    for (const biome of ["minecraft:pale_garden", "minecraft:cherry_grove"]) {
        const map = Array.from({ length: wide }, () => new Array(wide).fill(0));
        let last = Date.now();
        const isHere = (x, z) => {
            const found = overworld().calculateClosestBiomeFromSeed({ x, y: 64, z }, biome, { boundingSize: { x: 128, y: 128, z: 128 } });
            return found !== undefined && Math.hypot(found.x - x, found.z - z) < 24;
        };
        for (let i = 0; i < wide; i += 4) for (let j = 0; j < wide; j += 4) {
            if (!overworld().calculateClosestBiomeFromSeed({ x: -far + (i + 2) * step, y: 64, z: -far + (j + 2) * step }, biome, { boundingSize: { x: 192, y: 128, z: 192 } })) continue;
            for (let a = i; a < i + 4; a++) for (let c = j; c < j + 4; c++) map[a][c] = isHere(-far + a * step, -far + c * step) ? 1 : 0;
            if (Date.now() - last > 200) {
                await system.waitTicks(1);
                last = Date.now();
            }
        }
        console.info(`[MAP] begin ${biome} ${far} ${step} ${world.seed}`);
        for (const row of map) console.info(`[MAP] ${row.join("")}`);
        console.info("[MAP] end");
    }
}, { ticks: 60000, alone: true });
