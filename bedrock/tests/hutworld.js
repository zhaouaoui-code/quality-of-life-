// world: normal
// Whether the mushroom huts really generate on mushroom islands, and the command that leads to them. Needs a world with land, all other tests use a flat one.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const HEART = "quality_of_life:spore_heart";
const SIDES = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] };
const r = (n) => Math.round(n * 100) / 100;
const short = (v) => [r(v.x), r(v.y), r(v.z)];

/** Waits until the land around a place is there. */
async function land(t, place, reach = 48) {
    const areas = world.tickingAreaManager, dimension = world.getDimension("overworld");
    const name = `look${place.x}`;
    await areas.createTickingArea(name, { dimension, from: { x: place.x - reach, y: 0, z: place.z - reach }, to: { x: place.x + reach, y: 0, z: place.z + reach } });
    t.cleanup.push(() => areas.hasTickingArea(name) && areas.removeTickingArea(name));
    await t.until(() => [-reach, 0, reach].every((x) => [-reach, 0, reach].every((z) => dimension.isChunkLoaded({ x: place.x + x, y: 64, z: place.z + z }))), 400, "no land");
    await t.wait(20);
    return () => areas.removeTickingArea(name);
}
const heartsAround = (place, reach = 40) => [...world.getDimension("overworld").getBlocks(new BlockVolume({ x: place.x - reach, y: -60, z: place.z - reach }, { x: place.x + reach, y: 200, z: place.z + reach }), { includeTypes: [HEART] }, true).getBlockLocationIterator()];

test("huts stand on dry land", async (t) => {
    const overworld = world.getDimension("overworld");
    t.equal(world.seed, "4242", "the seed");
    const loot = [];
    // Known from earlier runs. The last place is in shallow water.
    for (const [x, z, dry] of /** @type {[number, number, boolean][]} */ ([[4381, 10429, true], [4323, 10563, true], [-7213, -9859, true], [-7165, -9789, false]])) {
        const done = await land(t, { x, z });
        const hearts = heartsAround({ x, z }, 30).filter((heart) => heart.x === x && heart.z === z);
        t.log("hut at", x, z, hearts);
        t.equal(hearts.length, dry ? 1 : 0, `hearts at ${x}, ${z}`);
        if (dry) {
            const floor = hearts[0].y - 2;
            t.equal(overworld.getBiome(hearts[0]).id, "minecraft:mushroom_island", "biome");
            t.ok(floor >= 63, `its floor is at ${floor}`);
            // What is right below the edge of the hut, and how the land around it lies.
            const below = {}, around = [];
            for (let dx = -10; dx <= 10; dx++) for (let dz = -10; dz <= 10; dz++) {
                if (Math.hypot(dx, dz) > 10) continue;
                const name = overworld.getBlock({ x: x + dx, y: floor - 1, z: z + dz }).typeId.replace("minecraft:", "");
                below[name] = (below[name] ?? 0) + 1;
            }
            for (const [dx, dz] of [[18, 0], [-18, 0], [0, 18], [0, -18]]) around.push((overworld.getTopmostBlock({ x: x + dx, z: z + dz })?.y ?? -99) - floor);
            t.log("floor", floor, "below", below, "land around it", around);
            t.equal(below.air ?? 0, 0, "holes below the floor");
            const box = new BlockVolume({ x: x - 13, y: floor, z: z - 13 }, { x: x + 13, y: floor + 20, z: z + 13 });
            for (const chest of overworld.getBlocks(box, { includeTypes: ["minecraft:chest"] }, true).getBlockLocationIterator()) {
                const way = overworld.getBlock(chest).permutation.getState("minecraft:cardinal_direction"), [dx, dz] = SIDES[way];
                t.ok(dx * (x - chest.x) + dz * (z - chest.z) > 0, "a chest looks at the wall");
                overworld.runCommand(`setblock ${chest.x} ${chest.y} ${chest.z} air destroy`);
                await t.wait(2);
                const items = overworld.getEntities({ type: "minecraft:item", location: chest, maxDistance: 3 });
                loot.push(items.map((e) => e.getComponent("minecraft:item").itemStack).filter((s) => s.typeId !== "minecraft:chest").map((s) => `${s.amount} ${s.typeId.split(":")[1]}`).sort().join(", "));
                t.log("chest", way, loot.at(-1));
                items.forEach((e) => e.remove());
            }
        }
        done();
        await t.wait(5);
    }
    t.equal(loot.length, 9, "chests");
    t.equal(new Set(loot).size, 9, "different chests");
    t.ok(loot.every((items) => items.includes("spores")), "chests without spores");
}, { ticks: 6000, alone: true });

for (const [from, x, z, command] of /** @type {[string, number, number, string][]} */ ([["overworld", 4000, 10000, "quality_of_life:mushroom_hut"], ["nether", 0, 0, "mushroom_hut"]])) {
    test(`the command from the ${from}`, async (t) => {
        const player = t.player(0, 0, 0, { mode: GameMode.Creative });
        await t.wait(10);
        player.teleport({ x: x + 0.5, y: 120, z: z + 0.5 }, { dimension: world.getDimension(from) });
        await t.wait(20);
        const start = system.currentTick;
        const result = player.runCommand(command);
        t.log("the command", result.successCount);
        await t.until(() => player.dimension.id === "minecraft:overworld" && Math.hypot(player.location.x - x - 0.5, player.location.z - z - 0.5) > 50, 3000, "nobody is brought anywhere");
        const ticks = system.currentTick - start;
        await t.wait(30);
        const hearts = heartsAround(player.location, 32);
        t.log("after", ticks, "ticks", "player", short(player.location), player.getRotation(), "hearts", hearts);
        t.equal(hearts.length, 1, "huts near");
        const [heart] = hearts;
        const way = { x: heart.x + 0.5 - player.location.x, z: heart.z + 0.5 - player.location.z };
        t.near(Math.hypot(way.x, way.z), 20, 9, "distance to the hut");
        const yaw = Math.atan2(-way.x, way.z) * 180 / Math.PI;
        t.near(((player.getRotation().y - yaw) % 360 + 540) % 360 - 180, 0, 25, "the way the player looks");
        const feet = { x: Math.floor(player.location.x), y: Math.floor(player.location.y + 0.01), z: Math.floor(player.location.z) };
        const column = [-1, 0, 1].map((y) => player.dimension.getBlock({ ...feet, y: feet.y + y }).typeId);
        t.log("stands on", column);
        t.ok(column[0] !== "minecraft:air" && column[2] === "minecraft:air", "where the player stands");
        t.equal(world.tickingAreaManager.hasTickingArea("quality_of_life_mushroom_hut"), false, "land that stays loaded");
    }, { ticks: 4000, alone: true });
}
