// world: normal
// Where the villages of plains and forests stand, and whether corn mazes stand beside them. Needs a world with land.
import { BlockVolume, system, world } from "@minecraft/server";
import { test } from "./harness.js";

// How the game places villages in Java
const SPACING = 34, SEPARATION = 8, SALT = 10387312n;
const overworld = () => world.getDimension("overworld");

/** The random numbers of Java, as in scripts/lib/buildings.js. */
function chance(start) {
    let seed = BigInt.asUintN(48, start ^ 0x5DEECE66Dn);
    const next = (bits) => {
        seed = BigInt.asUintN(48, seed * 0x5DEECE66Dn + 0xBn);
        return BigInt.asIntN(32, seed >> BigInt(48 - bits));
    };
    return (bound) => {
        const number = Number(BigInt.asUintN(31, next(31)));
        return (bound & bound - 1) === 0 ? Math.floor(bound * number / 2 ** 31) : number % bound;
    };
}
function startIn(x, z) {
    const below = chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + BigInt(world.seed) + SALT), range = SPACING - SEPARATION;
    return { x: (x * SPACING + below(range)) * 16, z: (z * SPACING + below(range)) * 16 };
}

test("where the game says that villages are", async (t) => {
    overworld().runCommand("gamerule sendcommandfeedback true");
    for (let x = -4000; x <= 4000; x += 1000) for (let z = -4000; z <= 4000; z += 1000) {
        console.info(`[CONSOLE] execute positioned ${x} 64 ${z} run locate structure village`);
        await t.wait(4);
    }
    await t.wait(100);
    overworld().runCommand("gamerule sendcommandfeedback false");
}, { ticks: 3000, alone: true });

test("whether villages stand where they would in Java", async (t) => {
    const areas = world.tickingAreaManager, dimension = overworld();
    for (const [a, b] of [[0, 0], [-1, 0], [0, -1], [-1, -1], [1, 0], [0, 1], [1, 1], [-2, 0], [0, -2], [-2, -1], [-1, -2], [1, -1], [-1, 1]]) {
        const { x, z } = startIn(a, b), far = 64;
        await areas.createTickingArea("village", { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far, y: 80, z: z + far } });
        for (let i = 0; i < 300 && ![-far, 0, far].every((dx) => [-far, 0, far].every((dz) => dimension.isChunkLoaded({ x: x + dx, y: 64, z: z + dz }))); i++) await system.waitTicks(2);
        const box = new BlockVolume({ x: x - far, y: 50, z: z - far }, { x: x + far, y: 130, z: z + far });
        const find = (...types) => [...dimension.getBlocks(box, { includeTypes: types.map((type) => `minecraft:${type}`) }, true).getBlockLocationIterator()];
        t.log(a, b, { x, z }, dimension.getBiome({ x, y: 70, z }).id, dimension.getTopmostBlock({ x, z })?.location.y, dimension.getGeneratedStructures({ x, y: 64, z }), "bells", find("bell"), "paths", find("grass_path").length, "doors", find("wooden_door", "spruce_door", "acacia_door").length, "beds", find("bed").length);
        areas.removeTickingArea("village");
        await system.waitTicks(5);
    }
}, { ticks: 20000, alone: true });
