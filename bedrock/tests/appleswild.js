// world: normal
// The chests that the game itself has put into a mansion.
import { BlockVolume, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { areEqual, boxOf, count, openAll, stacksIn, sum } from "./appletools.js";
import { test } from "./harness.js";

// Where it is with the seed of the tests
const MANSION = { x: -3576, z: -600 };

test("chests of a real mansion", async (t) => {
    const over = world.getDimension("overworld");
    over.runCommand("tickingarea remove_all");
    await t.wait(20);
    for (const [i, dx] of [-64, 0, 64].entries()) for (const [j, dz] of [-64, 0, 64].entries()) over.runCommand(`tickingarea add circle ${MANSION.x + dx} 64 ${MANSION.z + dz} 3 m${i}${j} true`);
    t.cleanup.push(() => over.runCommand("tickingarea remove_all"));
    await t.until(() => [-96, 0, 96].every((dx) => [-96, 0, 96].every((dz) => over.isChunkLoaded({ x: MANSION.x + dx, y: 64, z: MANSION.z + dz }))), 3000, "it is loaded");
    const near = Array.from({ length: 10 }, (_, i) => i * 16 - 64);
    await t.until(() => near.every((dx) => near.every((dz) => over.isChunkLoaded({ x: MANSION.x + dx, y: 64, z: MANSION.z + dz }))), 3000, "all of it is loaded");
    const chests = [];
    for (let x = -64; x < 64; x += 32) for (let z = -64; z < 64; z += 32) {
        const from = { x: MANSION.x + x, y: 40, z: MANSION.z + z };
        chests.push(...over.getBlocks(new BlockVolume(from, { x: from.x + 31, y: 110, z: from.z + 31 }), { includeTypes: ["minecraft:chest", "minecraft:trapped_chest"] }).getBlockLocationIterator());
    }
    // The double ones belong to a room full of empty chests
    const single = chests.filter((at) => boxOf(over.getBlock(at)).size === 27), before = single.map((at) => stacksIn(boxOf(over.getBlock(at))).length);
    const player = spawnSimulatedPlayer({ dimension: over, ...single[0] }, "looter", "Survival");
    t.players.push(player);
    await t.wait(20);
    const found = [];
    for (const [i, at] of single.entries()) {
        await openAll(t, [player], [at]);
        const stacks = stacksIn(boxOf(over.getBlock(at)));
        found.push(count(stacks));
        t.log(at, before[i], "stacks before, and then", stacks.map(({ typeId, amount }) => `${typeId.split(":")[1]} ${amount}`).join(", "));
    }
    t.log(single.length, "of", chests.length, "chests, with golden, enchanted golden, purest iron and enchanted apples:", sum(found).join(" "));
    t.ok(found.every(areEqual), "as many as golden ones in each of them");
}, { ticks: 6000, alone: true });

// Another seed has other ones, and only some of them have a golden apple in the middle
const CITY_CHEST = { x: 1296, y: -44, z: -5260 };

test("the golden apple of a real ancient city", async (t) => {
    const over = world.getDimension("overworld"), { x, z } = CITY_CHEST;
    over.runCommand("tickingarea remove_all");
    await t.wait(20);
    over.runCommand(`tickingarea add circle ${x} 0 ${z} 4 city true`);
    t.cleanup.push(() => over.runCommand("tickingarea remove_all"));
    await t.until(() => [-48, -24, 0, 24, 48].every((dx) => [-48, -24, 0, 24, 48].every((dz) => over.isChunkLoaded({ x: x + dx, y: 0, z: z + dz }))), 3000, "it is loaded");
    await t.wait(20);
    const found = () => stacksIn(boxOf(over.getBlock(CITY_CHEST))).map(({ typeId, amount }) => `${typeId.split(":")[1]} ${amount}`).sort().join(", ");
    t.equal(found(), "golden_apple 1", "what the game has put in");
    const player = spawnSimulatedPlayer({ dimension: over, x: x + 0.5, y: CITY_CHEST.y, z: z + 2.5 }, "burglar", "Survival");
    t.players.push(player);
    await t.wait(20);
    await openAll(t, [player], [CITY_CHEST]);
    t.log("after opening it", found());
    t.equal(found(), "golden_apple 1, purest_iron_apple 1", "after opening it");
}, { ticks: 4500, alone: true });
