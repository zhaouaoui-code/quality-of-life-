// world: normal
// Snow on every block of the add-on. Needs a world with cold land.
import { BlockPermutation, BlockTypes, BlockVolume, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:", Y = 120;

/** Snow only lies on blocks that are whole on top. @param {string} name */
const isWhole = (name) => /tnt$|log$|(coffee|ferrite)_(wood|planks|bricks|tiles|pillar|leaves)$|ferrite$|thermite$|heart$/.test(name);

test("where snow lies on the blocks of the add-on", async (t) => {
    const overworld = world.getDimension("overworld"), game = ["stone", "redstone_wire", "unpowered_repeater", "lectern", "lightning_rod", "hanging_roots", "tnt", "anvil", "rail", "brown_mushroom_block", "enchanting_table", "ladder", "moss_carpet", "wooden_door"].map((name) => M + name);
    const names = [...game, ...BlockTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q) && !/_seed$|barista_post|gremlin_glow|burning_thermite|fading_soul_fire|pan_with_(little|much)|corn_crop|coffee_door/.test(id))];
    const edge = overworld.calculateClosestBiomeFromSeed({ x: 0, y: 80, z: 0 }, "minecraft:ice_plains");
    t.ok(edge, "there are no ice plains");
    // The nearest place is always at the edge
    const way = Math.hypot(edge.x, edge.z) || 1, [cornerX, cornerZ] = [edge.x, edge.z].map((n) => Math.floor((n + (n / way) * 60) / 16) * 16);
    const chunks = [-16, 0, 16].flatMap((x) => [-16, 0, 16].map((z) => ({ x: cornerX + x, z: cornerZ + z })));
    await world.tickingAreaManager.createTickingArea("snow", { dimension: overworld, from: { x: cornerX - 16, y: Y, z: cornerZ - 16 }, to: { x: cornerX + 31, y: Y, z: cornerZ + 31 } });
    t.cleanup.push(() => {
        for (const command of ["weather clear", "gamerule doweathercycle false", "gamerule randomtickspeed 1", "time set 6000"]) overworld.runCommand(command);
        world.tickingAreaManager.removeTickingArea("snow");
    });
    await t.wait(20);
    // At night nothing grows
    for (const command of ["time set 18000", "gamerule randomtickspeed 0"]) overworld.runCommand(command);
    const places = [];
    for (const { x, z } of chunks) {
        overworld.fillBlocks(new BlockVolume({ x, y: Y - 1, z }, { x: x + 15, y: Y - 1, z: z + 15 }), "minecraft:dirt");
        // Every second place stays free, so that none holds on to another one
        for (let dx = 0; dx < 16; dx++) for (let dz = dx % 2; dz < 16; dz += 2) {
            const name = names[places.length % names.length], at = { x: x + dx, y: Y, z: z + dz };
            try { overworld.setBlockPermutation(at, BlockPermutation.resolve(name)); } catch { /* it can't stand there */ }
            places.push({ name, at });
        }
    }
    // Without this game rule it rains, but no snow falls
    for (const command of ["gamerule doweathercycle true", "weather rain 1000000", "gamerule randomtickspeed 200"]) overworld.runCommand(command);
    await t.wait(350);
    // Roots wither later
    const early = new Set(places.filter(({ name, at }) => name.startsWith(Q) && !isWhole(name) && overworld.getBlock(at).typeId === name && overworld.getBlock({ ...at, y: Y + 1 }).typeId === "minecraft:snow_layer").map(({ name }) => name));
    await t.wait(350);
    const snow = {};
    for (const { name, at } of places) {
        const now = overworld.getBlock(at).typeId, above = overworld.getBlock({ ...at, y: Y + 1 }).typeId, sum = (snow[name] ??= { on: 0, inside: 0, there: 0, gone: "" });
        if (now === name) sum.there++;
        else if (now === "minecraft:snow_layer") sum.inside++;
        else sum.gone = now;
        if (above === "minecraft:snow_layer") sum.on++;
    }
    for (const [name, { on, inside, there, gone }] of Object.entries(snow)) t.log(name, "snow on it", on, "in its place", inside, "still there", there, gone);
    t.ok(snow["minecraft:stone"].on > 8, "it doesn't snow");
    const wrong = Object.entries(snow).filter(([name, { on, inside }]) => name.startsWith(Q) && ((inside > 0 && !name.endsWith("_roots")) || early.has(name) || (isWhole(name) ? on < 9 : on > 0)));
    t.equal(wrong.map(([name, { on, inside }]) => `${name} ${on}/${inside}`).join("; "), "", "blocks with too much or too little snow");
}, { ticks: 3000, alone: true });
