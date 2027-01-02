// world: normal
// Whether cafes really generate in savannas, how they stand there, and the command that leads to them. Needs a world with land.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", BARISTA = `${Q}barista`, PRESS = `${Q}french_press`, DOOR = `${Q}coffee_door`, PAN = `${Q}pan`;
const SAVANNAS = ["savanna", "savanna_plateau"].map((name) => `minecraft:${name}`);
// The same numbers as in gen/cafe.py
const SPACING = 20, SEPARATION = 8, SALT = 51873320n;
/** How many blocks of a kind the whole building has. */
const WHOLE = { [`${Q}coffee_planks`]: 79, [`${Q}coffee_slab`]: 63, "minecraft:stone_bricks": 25, "minecraft:glass_pane": 6, [DOOR]: 2, [`${Q}coffee_fence_gate`]: 1, [PAN]: 2, [PRESS]: 1, "minecraft:chest": 2, "minecraft:campfire": 1 };
const LEAVES = ["minecraft:acacia_leaves", "minecraft:oak_leaves", `${Q}coffee_leaves`];
const overworld = () => world.getDimension("overworld");
const isOf = (entity, family) => entity.getComponent("minecraft:type_family").hasTypeFamily(family);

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
/** Where a cafe starts in a square of chunks. */
function startIn(x, z) {
    const below = chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + BigInt(world.seed) + SALT), range = SPACING - SEPARATION;
    return { x: (x * SPACING + below(range)) * 16, z: (z * SPACING + below(range)) * 16 };
}
const isSavanna = ({ x, z }) => SAVANNAS.some((biome) => overworld().calculateClosestBiomeFromSeed({ x, y: 64, z }, biome, { boundingSize: { x: 128, y: 128, z: 128 } }));

/** All places within so many squares that are near a savanna, the nearest first. */
async function planned(around) {
    const places = [];
    for (let x = -around; x <= around; x++) {
        for (let z = -around; z <= around; z++) {
            const place = startIn(x, z);
            if (isSavanna(place)) places.push(place);
            if (z % 4 === 0) await system.waitTicks(1);
        }
    }
    return places.sort((a, b) => Math.hypot(a.x, a.z) - Math.hypot(b.x, b.z));
}
/** Looks at a place while its land is there. */
async function visit(t, { x, z }, look) {
    const far = 40, areas = world.tickingAreaManager, dimension = overworld();
    await areas.createTickingArea("cafe", { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far, y: 80, z: z + far } });
    try {
        await t.until(() => [-far, 0, far].every((dx) => [-far, 0, far].every((dz) => dimension.isChunkLoaded({ x: x + dx, y: 64, z: z + dz }))), 600, "no land");
        await t.wait(50);
        return await look(dimension);
    } finally {
        areas.removeTickingArea("cafe");
        await t.wait(5);
    }
}
const inBox = (a, b, types) => [...overworld().getBlocks(new BlockVolume(a, b), { includeTypes: types }, true).getBlockLocationIterator()];
/** The building that starts in a chunk: a way to get from the numbers of src/main/structures/cafe.json to its blocks. */
function building({ x, z }) {
    const [press] = inBox({ x: x - 24, y: 40, z: z - 24 }, { x: x + 24, y: 220, z: z + 24 }, [PRESS]);
    if (!press) return undefined;
    const [door] = inBox({ x: press.x - 3, y: press.y - 1, z: press.z - 3 }, { x: press.x + 3, y: press.y - 1, z: press.z + 3 }, [DOOR]);
    const [dx, dz] = [(door.x - press.x) / 3, (door.z - press.z) / 3], floor = press.y - 2;
    const at = (a, up, b) => ({ x: press.x + (a + 2) * dx - (b - 3) * dz, y: floor + up, z: press.z + (a + 2) * dz + (b - 3) * dx });
    return { at, floor, looks: `${-dz},${dx}`, block: (a, up, b) => overworld().getBlock(at(a, up, b)), count: (types) => inBox(at(-4, 0, -3), at(5, 6, 5), types).length };
}
const isLand = (block) => /grass_block|dirt|stone|sand|gravel|terracotta|_ore|granite|diorite|andesite/.test(block.typeId);
/** How much higher than the floor the ground is there, or undefined if there is none near. */
const groundAt = (cafe, a, b) => [0, -1, 1, -2, 2, -3, 3].find((up) => isLand(cafe.block(a, up, b)) && !isLand(cafe.block(a, up + 1, b)));

test("cafes in savannas", async (t) => {
    t.equal(world.seed, "4242", "the seed");
    const places = await planned(12), ways = new Set(), loot = [], stands = { level: 0, edge: 0 };
    let cafes = 0, savannas = 0;
    t.log(places.length, "places near savannas within", 12 * SPACING * 16, "blocks");
    for (const place of places) {
        await visit(t, place, async (dimension) => {
            const biome = dimension.getBiome({ ...place, y: 80 }).id, cafe = building(place);
            if (SAVANNAS.includes(biome)) savannas++;
            if (!cafe) {
                // Where the land is below the sea there is none either
                const top = dimension.getTopmostBlock(place);
                t.log("none at", place, biome, top?.typeId, top?.location.y);
                t.ok(!SAVANNAS.includes(biome) || top.isLiquid || top.location.y < 64, `no cafe at ${JSON.stringify(place)}`);
                return;
            }
            cafes++;
            const { at, floor, looks, count } = cafe, name = `the cafe at ${Object.values(at(0, 1, 0))}`;
            ways.add(looks);
            t.ok(SAVANNAS.includes(dimension.getBiome(at(0, 1, 0)).id), `${name} is in ${dimension.getBiome(at(0, 1, 0)).id}`);
            for (const [type, n] of Object.entries(WHOLE)) t.equal(count([type]), n, `${type} of ${name}`);
            t.ok(floor >= 63, `the floor of ${name} is at ${floor}`);
            t.equal(count([...LEAVES, "minecraft:water", "minecraft:flowing_water"]), 0, `leaves and water in ${name}`);
            t.equal(inBox(at(-3, 0, -2), at(3, 5, 3), ["minecraft:acacia_log", "minecraft:oak_log"]).length, 0, `trunks and branches in ${name}`);
            // Nothing hollow below it
            for (let a = -3; a <= 3; a++) for (let b = -2; b <= 5; b++) for (const down of [-1, -4]) t.ok(!cafe.block(a, down, b).isAir && !cafe.block(a, down, b).isLiquid, `a hole below ${name}`);
            // In front of the window and the door
            const front = [-2, 0, 2].flatMap((a) => [6, 7, 8].map((b) => groundAt(cafe, a, b)));
            t.ok(front.every((up) => up !== undefined && Math.abs(up) <= 2) && Math.abs(front[3]) <= 1, `the land in front of ${name}: ${front}`);
            const around = [-7, 8].flatMap((a) => [-5, 1, 7].map((b) => groundAt(cafe, a, b))).concat([-3, 1, 5].map((a) => groundAt(cafe, a, -6)));
            stands[around.every((up) => up !== undefined) ? "level" : "edge"]++;
            const baristas = dimension.getEntities({ type: BARISTA, location: at(0, 1, 0), maxDistance: 30 });
            t.equal(baristas.length, 1, `baristas of ${name}`);
            const [window, { location }] = [at(-1, 1, 2), baristas[0]];
            t.ok(Math.hypot(location.x - window.x - 0.5, location.z - window.z - 0.5) < 2.5 && !isOf(baristas[0], "villager"), `the barista of ${name} is at ${JSON.stringify(location)}`);
            t.log(name, biome, "front", front, "around", around);
            if (cafes > 3) return;
            for (const chest of inBox(at(-4, 0, -3), at(5, 6, 5), ["minecraft:chest"])) {
                dimension.runCommand(`setblock ${chest.x} ${chest.y} ${chest.z} air destroy`);
                await t.wait(2);
                const items = dimension.getEntities({ type: "minecraft:item", location: chest, maxDistance: 3 });
                loot.push(items.map((item) => item.getComponent("minecraft:item").itemStack).filter((stack) => stack.typeId !== "minecraft:chest").map((stack) => `${stack.amount} ${stack.typeId.split(":")[1]}`).sort().join(", "));
                t.log("chest", loot.at(-1));
                items.forEach((item) => item.remove());
            }
        });
    }
    t.log(cafes, "cafes,", savannas, "of the places are in a savanna,", stands, "ways", [...ways]);
    t.ok(cafes >= 12, "cafes");
    t.equal(ways.size, 4, "ways that they look");
    t.ok(loot.length === 6 && new Set(loot).size === 6 && loot.every((items) => items.includes("coffee_berries") && items.includes("dark_roast_beans")), "chests");
}, { ticks: 30000, alone: true });

test("somebody comes back to a cafe", async (t) => {
    // Known from the survey above
    const place = { x: 1744, z: -2544 };
    const who = () => visit(t, place, async (dimension) => {
        const { at } = building(place);
        await t.wait(150);
        const baristas = dimension.getEntities({ type: BARISTA, location: at(0, 1, 0), maxDistance: 30 });
        const { location } = baristas[0], window = at(-1, 1, 2);
        t.ok(Math.hypot(location.x - window.x - 0.5, location.z - window.z - 0.5) < 2.5, "where it is");
        return baristas.map((barista) => barista.id).join();
    });
    const first = await who();
    for (let i = 0; i < 3; i++) {
        await t.until(() => !overworld().isChunkLoaded({ x: place.x, y: 64, z: place.z }), 600, "the land goes away");
        world.setAbsoluteTime(world.getAbsoluteTime() + 24000);
        t.equal(await who(), first, "the barista");
    }
}, { ticks: 8000, alone: true });

test("nobody is brought to a house in the place of a cafe", async (t) => {
    // Known from the survey above: a forest next to a savanna, where the game wanted to build one
    const place = { x: 2064, z: -224 };
    const box = (y, [x1, up, z1], [x2, high, z2], type) => overworld().fillBlocks(new BlockVolume({ x: place.x + x1, y: y + up, z: place.z + z1 }, { x: place.x + x2, y: y + high, z: place.z + z2 }), type);
    await visit(t, place, async (dimension) => {
        t.equal(building(place), undefined, "the cafe there");
        const { y } = dimension.getTopmostBlock(place);
        // Somebody who likes coffee lives here
        box(y, [-10, 1, -10], [10, 8, 10], "minecraft:air");
        box(y, [-10, 0, -10], [10, 0, 10], `${Q}coffee_planks`);
        box(y, [-10, 1, -10], [10, 3, 10], `${Q}coffee_planks`);
        box(y, [-9, 1, -9], [9, 3, 9], "minecraft:air");
        box(y, [-10, 4, -10], [10, 4, 10], `${Q}coffee_slab`);
        for (const [x, type] of [[-2, "minecraft:furnace"], [0, "minecraft:chest"], [2, PRESS]]) box(y, [x, 1, 0], [x, 1, 0], type);
    });
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    player.teleport({ x: place.x + 70.5, y: 140, z: place.z + 0.5 });
    await t.wait(20);
    t.equal(player.runCommand("cafe").successCount, 1, "the command");
    await t.until(() => Math.hypot(player.location.x - place.x - 70, player.location.z - place.z) > 40, 4000, "nobody is brought anywhere");
    await t.wait(60);
    t.log("brought to", player.location);
    t.ok(Math.hypot(player.location.x - place.x, player.location.z - place.z) > 200, "the player is brought to the house");
    t.equal(overworld().getEntities({ type: BARISTA, location: player.location, maxDistance: 30 }).length, 1, "baristas");
}, { ticks: 5000, alone: true });

test("two friends ask for a cafe at the same moment", async (t) => {
    const friends = [t.player(0, 0, 0, { mode: GameMode.Creative }), t.player(3, 0, 0, { mode: GameMode.Creative })];
    await t.wait(10);
    for (const [i, friend] of friends.entries()) friend.teleport({ x: 3000.5 + 10 * i, y: 140, z: -900.5 });
    await t.wait(20);
    t.equal(friends.map((friend) => friend.runCommand("cafe").successCount).join(), "1,1", "the commands");
    t.equal(friends[0].runCommand("cafe").successCount, 0, "once more while it looks");
    for (const [i, friend] of friends.entries()) {
        await t.until(() => Math.hypot(friend.location.x - 3000, friend.location.z + 900) > 50, 3000, `number ${i + 1} is brought nowhere`);
        await t.wait(60);
        t.log("brought to", friend.location);
        t.equal(overworld().getEntities({ type: BARISTA, location: friend.location, maxDistance: 30 }).length, 1, `baristas where number ${i + 1} is`);
    }
    await t.until(() => !world.tickingAreaManager.getAllTickingAreas().some(({ identifier }) => identifier.startsWith("quality_of_life_")), 1500, "its land is let go");
}, { ticks: 7000, alone: true });

for (const [from, x, z, command] of /** @type {[string, number, number, string][]} */ ([["overworld", 1000, 0, "quality_of_life:cafe"], ["nether", 200, -300, "cafe"]])) {
    test(`the command from the ${from}`, async (t) => {
        const player = t.player(0, 0, 0, { mode: GameMode.Creative });
        await t.wait(10);
        player.teleport({ x: x + 0.5, y: 120, z: z + 0.5 }, { dimension: world.getDimension(from) });
        await t.wait(20);
        const start = system.currentTick;
        t.equal(player.runCommand(command).successCount, 1, "the command");
        await t.until(() => player.dimension.id === "minecraft:overworld" && Math.hypot(player.location.x - x - 0.5, player.location.z - z - 0.5) > 50, 3000, "nobody is brought anywhere");
        const ticks = system.currentTick - start;
        await t.wait(60);
        const cafe = building({ x: Math.floor(player.location.x), z: Math.floor(player.location.z) });
        const door = cafe.at(1, 1, 3), way = { x: door.x + 0.5 - player.location.x, z: door.z + 0.5 - player.location.z };
        t.log("after", ticks, "ticks", player.location, player.getRotation(), "door", door, "way", way);
        t.near(Math.hypot(way.x, way.z), 10, 5, "distance to the door");
        const yaw = Math.atan2(-way.x, way.z) * 180 / Math.PI;
        t.near(((player.getRotation().y - yaw) % 360 + 540) % 360 - 180, 0, 25, "the way the player looks");
        t.equal(overworld().getEntities({ type: BARISTA, location: cafe.at(0, 1, 0), maxDistance: 30 }).length, 1, "baristas");
        await t.until(() => !world.tickingAreaManager.getAllTickingAreas().some(({ identifier }) => identifier.startsWith("quality_of_life_")), 1500, "its land is let go");
    }, { ticks: 4000, alone: true });
}
