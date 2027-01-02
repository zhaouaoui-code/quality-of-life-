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
/** What falls out of a block that somebody breaks. */
async function breakOpen(t, place) {
    const overworld = world.getDimension("overworld"), { typeId } = overworld.getBlock(place);
    overworld.runCommand(`setblock ${place.x} ${place.y} ${place.z} air destroy`);
    await t.wait(2);
    const items = overworld.getEntities({ type: "minecraft:item", location: place, maxDistance: 3 });
    const things = items.map((e) => e.getComponent("minecraft:item").itemStack).filter((s) => s.typeId !== typeId).map((s) => `${s.amount} ${s.typeId.split(":")[1]}`).sort().join(", ");
    items.forEach((e) => e.remove());
    return things;
}
const heartsAround = (place, reach = 40) => [...world.getDimension("overworld").getBlocks(new BlockVolume({ x: place.x - reach, y: -60, z: place.z - reach }, { x: place.x + reach, y: 200, z: place.z + reach }), { includeTypes: [HEART] }, true).getBlockLocationIterator()];

test("huts stand on dry land", async (t) => {
    const overworld = world.getDimension("overworld");
    t.equal(world.seed, "4242", "the seed");
    const loot = [], shelves = [];
    // Known from earlier runs. The next one is at a cliff, then one whose door would be in a hill, and one above a flooded cave. The last place is in shallow water.
    for (const [x, z, dry] of /** @type {[number, number, boolean][]} */ ([
        [4381, 10429, true], [4323, 10563, true], [-7213, -9859, true], [-17075, 30861, true], [2749, -11773, true], [3949, -15667, true], [-7165, -9789, false],
    ])) {
        const done = await land(t, { x, z });
        const hearts = heartsAround({ x, z }, 30).filter((heart) => heart.x === x && heart.z === z);
        t.log("hut at", x, z, hearts);
        t.equal(hearts.length, dry ? 1 : 0, `hearts at ${x}, ${z}`);
        if (dry) {
            const floor = hearts[0].y - 2;
            t.equal(overworld.getBiome(hearts[0]).id, "minecraft:mushroom_island", "biome");
            t.ok(floor >= 63, `its floor is at ${floor}`);
            // What holds it, also below the way to the door.
            const [doorX, doorZ] = Object.values(SIDES).find(([dx, dz]) => [8, 9].every((far) => [1, 2, 3].every((up) => overworld.getBlock({ x: x + dx * far, y: floor + up, z: z + dz * far }).isAir)));
            const below = {};
            for (let dx = -13; dx <= 13; dx++) for (let dz = -13; dz <= 13; dz++) {
                const isPath = dx * doorX + dz * doorZ > 0 && Math.abs(dx * doorZ) + Math.abs(dz * doorX) <= 1;
                if (Math.hypot(dx, dz) > 11.3 && !isPath) continue;
                for (const down of [1, 8]) {
                    const name = `${overworld.getBlock({ x: x + dx, y: floor - down, z: z + dz }).typeId.replace("minecraft:", "")} ${down}`;
                    below[name] = (below[name] ?? 0) + 1;
                }
            }
            t.log("floor", floor, "below", below);
            t.ok(Object.keys(below).every((name) => !/air|water/.test(name)), "holes below the floor");
            // The land goes on from the end of the path, so nobody opens the door and looks at a wall of earth or into an abyss.
            const way = [14, 15, 16].map((far) => [-3, -2, -1, 0, 1, 2, 3].find((up) => {
                const ground = overworld.getBlock({ x: x + doorX * far, y: floor + up, z: z + doorZ * far });
                return ground.typeId === "minecraft:mycelium";
            }));
            t.log("land in front of the door", way);
            t.ok(way.every((up) => up !== undefined && Math.abs(up) <= 1), `land in front of the door: ${way}`);
            const box = new BlockVolume({ x: x - 13, y: floor, z: z - 13 }, { x: x + 13, y: floor + 20, z: z + 13 });
            for (const chest of overworld.getBlocks(box, { includeTypes: ["minecraft:chest"] }, true).getBlockLocationIterator()) {
                const way = overworld.getBlock(chest).permutation.getState("minecraft:cardinal_direction"), [dx, dz] = SIDES[way];
                t.ok(dx * (x - chest.x) + dz * (z - chest.z) > 0, "a chest looks at the wall");
                loot.push(await breakOpen(t, chest));
                t.log("chest", way, loot.at(-1));
            }
            for (const shelf of overworld.getBlocks(box, { includeTypes: ["minecraft:dark_oak_shelf"] }, true).getBlockLocationIterator()) {
                shelves.push(await breakOpen(t, shelf));
                t.log("shelf", shelves.at(-1));
            }
        }
        done();
        await t.wait(5);
    }
    t.equal(loot.length, 18, "chests");
    t.equal(new Set(loot).size, 18, "different chests");
    const balls = (items, kind) => items.split(", ").filter((item) => item.endsWith(` ${kind}_spore_ball`)).reduce((n, item) => n + parseInt(item), 0);
    t.ok(loot.every((items) => ["brown", "red"].every((kind) => balls(items, kind) >= 3 && balls(items, kind) <= 6)), "chests without 3 to 6 brown and red spore balls");
    t.ok(!loot.some((items) => /_spores|warped|crimson/.test(items)), "chests with spores or things of the Nether");
    t.equal(shelves.length, 18, "shelves");
    t.ok(shelves.every((items) => items.split(", ").reduce((n, item) => n + (parseInt(item) || 0), 0) === 3), "shelves without three things");
    t.ok(!shelves.some((items) => /_spores|warped|crimson/.test(items)), "shelves with spores or things of the Nether");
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
        await t.until(() => !world.tickingAreaManager.getAllTickingAreas().some(({ identifier }) => identifier.startsWith("quality_of_life_")), 1500, "its land is let go");
    }, { ticks: 4000, alone: true });
}
