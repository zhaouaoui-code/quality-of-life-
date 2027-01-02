// Corn mazes in real land. Each of the areas cornwild, cornwildb and cornwildc runs this in a world of its own, where everything was made by the game and grown by the scripts.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { ask as askColory } from "./colorytools.js";
import { askWhileLooking, comeTo, goOff, watch, WAYS } from "./coming.js";
import { ask, barrelOf, dump, find, HOUSES, inspect, overworld, STALKS, VILLAGE, wrongLoot } from "./cornland.js";
import { isCave, recall as recallCave } from "./ferritecaves.js";
import { ask as askFerrite, visit } from "./ferriteland.js";
import { test } from "./harness.js";

/** How far from the middle of the world it looks, how long that may take in milliseconds, and how many mazes are written down. The server is stopped after 25 minutes, and the other tests need up to 12 of them. */
const FAR = 9000, TIME = 9 * 60 * 1000, PICTURES = 4;
const HALF = 96, LOW = 50, TOP = 160;
const round = (n) => Math.round(n * 10) / 10;
/** What grew in the first test, and the villages where nobody was, for the others. @type {{place: {x: number, z: number}, maze: any}[]} */
const grown = [];
/** @type {{x: number, z: number}[]} */
let places = [];
const corner = ({ x, z }, far = HALF) => [{ x: x - far, y: LOW, z: z - far }, { x: x + far - 1, y: TOP, z: z + far - 1 }];
/** How far it is from a place to the nearest of these blocks, as seen from above. */
const away = (x, z, blocks) => Math.min(...[...blocks.keys()].map((name) => name.split(" ").map(Number)).map(([a, , c]) => Math.hypot(a + 0.5 - x, c + 0.5 - z)));
/** How far from its middle a maze changes anything, with the trees that are felled for it. */
const REACH = 26;
/** Paths below a block turn into dirt by themselves, and in 1 of some hundred villages a few bales of a heap of hay were gone, nobody knows why. They only count where a maze can change something. */
const isFromElsewhere = (at, type, { middle }) => {
    const [x, y, z] = at.split(" ").map(Number);
    return Math.max(Math.abs(x - middle.x), Math.abs(z - middle.z)) > REACH && (type === "minecraft:hay_block" || type === "minecraft:grass_path" && overworld().getBlock({ x, y, z })?.typeId === "minecraft:dirt");
};
const around = (at) => {
    const [x, y, z] = at.split(" ").map(Number);
    return [[0, 0, 0], [1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]].map(([a, b, c]) => overworld().getBlock({ x: x + a, y: y + b, z: z + c })?.typeId.replace(/^.*:/, "")).join(" ");
};
/** Only what is as wide as a house, and not lamps, and not what is in mines below the land. */
const realHouses = (houses, { middle }) => {
    const all = [...houses.keys()].map((at) => at.split(" ").map(Number)).filter(([, y]) => y > middle.y - 16), columns = new Set(all.map(([x, , z]) => `${x} ${z}`));
    const isWide = (x, z) => [-1, 0, 1].flatMap((a) => [-1, 0, 1].map((c) => columns.has(`${x + a} ${z + c}`))).filter(Boolean).length >= 4;
    return new Map(all.filter(([x, , z]) => isWide(x, z)).map((at) => [at.join(" "), true]));
};
/** The next place where nobody was yet, not even the players of the other tests. */
async function nextNew(t) {
    for (;;) {
        const place = places.shift();
        if (!place) throw new Error("no place is left");
        if ((await ask(t, "recall", { place })).maze === undefined) return place;
    }
}
const middleOf = (numbers) => [...numbers].sort((a, b) => a - b)[numbers.length >> 1];

test("corn mazes beside villages", async (t) => {
    t.hurry();
    t.log("seed", world.seed);
    for (let first = 0, count = 1; first < count; first += 30) {
        const answer = await ask(t, "villages", { from: { x: 0, z: 0 }, far: FAR, first });
        count = answer.count;
        places.push(...answer.places.map(([x, z]) => ({ x, z })));
    }
    t.log(places.length, "places for villages within", FAR);
    const wrong = [], kinds = {}, ticks = [], started = Date.now(), lengths = [], distances = [], ears = [], times = [];
    let last = Date.now(), longest = 0;
    const clock = system.runInterval(() => {
        ticks.push(Date.now() - last);
        longest = Math.max(longest, Date.now() - last);
        last = Date.now();
    });
    t.cleanup.push(() => system.clearRun(clock));
    let looked = 0;
    for (const place of places) {
        if (Date.now() - started > TIME) break;
        looked++;
        const [from, to] = corner(place);
        // The game still moves a few blocks of a village when its land comes for the second time
        await visit(t, place, HALF, async () => undefined);
        const { before, biome, houses } = await visit(t, place, HALF, async (dimension) => ({ before: await find(from, to, VILLAGE), houses: await find(from, to, HOUSES), biome: dimension.getBiome({ x: place.x + 8, y: dimension.getTopmostBlock({ x: place.x + 8, z: place.z + 8 })?.y ?? 64, z: place.z + 8 }).id.replace("minecraft:", "") }));
        longest = 0;
        const start = system.currentTick, { maze } = await ask(t, "visit", { place }), took = system.currentTick - start, name = `village ${place.x} ${place.z} ${biome}`;
        times.push(took);
        const isVillage = houses.size > 150, kind = kinds[biome] ??= { villages: 0, mazes: 0 };
        if (isVillage) kind.villages++;
        if (!maze) {
            t.log(name, "houses", houses.size, maze === null ? "has none" : "is unknown", "ticks", took, "longest", longest, isVillage ? (await ask(t, "why", { place })).why : "");
            if (maze === undefined) wrong.push(`${name} is unknown`);
            continue;
        }
        kind.mazes++;
        grown.push({ place, maze });
        await visit(t, place, HALF, async () => {
            const after = await find(from, to, VILLAGE), found = inspect(maze), loot = barrelOf(maze), changed = [...before].filter(([at, type]) => after.get(at) !== type), cut = changed.filter(([at, type]) => !isFromElsewhere(at, type, maze));
            for (const [at, type] of changed) if (type !== "minecraft:grass_path") t.log(name, "changed", type, at, "now there and around it", around(at));
            const near = realHouses(houses, maze);
            const ahead = round(away(maze.feet.x, maze.feet.z, near)), nearest = round(Math.min(...[...near.keys()].map((at) => at.split(" ").map(Number)).map(([a, , c]) => Math.hypot(Math.max(0, Math.abs(a - maze.middle.x) - 12), Math.max(0, Math.abs(c - maze.middle.z) - 12)))));
            lengths.push(found.length);
            distances.push(ahead);
            ears.push(found.ears);
            t.log(name, maze, "houses", houses.size, "the nearest is", ahead, "from the entrance and", nearest, "from the corn;", { ...found, wrong: undefined, route: undefined }, loot, "ticks", took, "longest", longest);
            const bad = [...found.wrong, ...wrongLoot(loot), ...cut.map(([at, type]) => `${type} of the village at ${at} is ${after.get(at) ?? "gone"}`)];
            if (!isVillage) bad.push("there is no village");
            if (ahead > 40) bad.push(`it is ${ahead} blocks from the nearest house`);
            if (found.length < 40) bad.push(`its way has ${found.length} blocks`);
            if (bad.length) {
                wrong.push(`${name}: ${bad.length} ${bad.slice(0, 4).join(", ")}`);
                t.log("WRONG", name, bad.length, bad.slice(0, 12));
            }
            if (grown.length <= PICTURES || bad.length && grown.length < 12) {
                const far = grown.length === 1 ? 52 : 26, { x, y, z } = maze.middle;
                await dump(t, `maze_${biome}_${place.x}_${place.z}`, { x: x - far, y: y - 8, z: z - far }, { x: x + far, y: y + 24, z: z + far });
            }
        });
    }
    system.clearRun(clock);
    ticks.sort((a, b) => a - b);
    const villages = Object.values(kinds).reduce((sum, kind) => sum + kind.villages, 0);
    t.log(looked, "places,", villages, "villages,", grown.length, "mazes:", round(100 * grown.length / villages), "percent", kinds);
    t.log("blocks from the entrance to the middle", { least: Math.min(...lengths), middle: middleOf(lengths), most: Math.max(...lengths) }, "from the entrance to the nearest house", { least: Math.min(...distances), middle: middleOf(distances), most: Math.max(...distances) }, "ears", { least: Math.min(...ears), middle: middleOf(ears), most: Math.max(...ears) });
    t.log("ticks for a village", { least: Math.min(...times), middle: middleOf(times), most: Math.max(...times) }, "milliseconds from tick to tick", { middle: middleOf(ticks), "99 of 100": ticks[Math.floor(ticks.length * 0.99)], "999 of 1000": ticks[Math.floor(ticks.length * 0.999)], most: ticks.at(-1) });
    places = places.slice(looked);
    t.equal(wrong.join("; "), "", "what is wrong");
    t.ok(grown.length >= villages / 2, `only ${grown.length} of ${villages} villages have one`);
}, { ticks: 20 * 60 * 25, alone: true });

test("boulders of old growth taigas are no village", async (t) => {
    t.hurry();
    const land = ["mega_taiga", "redwood_taiga_mutated"].map((name) => `minecraft:${name}`), found = new Map(), wrong = [];
    const biomeNear = (at, biome, size) => overworld().calculateClosestBiomeFromSeed({ ...at, y: 64 }, biome, { boundingSize: { x: size, y: 128, z: size } });
    // Places for villages that lie in such land, where the game builds none
    for (let ring = 0; ring < 12 && found.size < 3; ring++) for (let a = -ring; a <= ring; a++) for (let c = -ring; c <= ring && found.size < 3; c++) {
        if (Math.max(Math.abs(a), Math.abs(c)) !== ring) continue;
        for (const biome of land) {
            const near = biomeNear({ x: a * 2048, z: c * 2048 }, biome, 2048);
            await t.wait(1);
            if (!near) continue;
            for (const [x, z] of (await ask(t, "villages", { from: { x: near.x, z: near.z }, far: 700 })).places) {
                const at = biomeNear({ x: x + 8, z: z + 8 }, biome, 128);
                if (at && Math.hypot(at.x - x - 8, at.z - z - 8) < 9) found.set(`${x} ${z}`, { x, z });
            }
        }
    }
    for (const place of found.values()) {
        const [from, to] = corner(place), look = async (dimension) => ({
            biome: dimension.getBiome({ x: place.x + 8, y: dimension.getTopmostBlock({ x: place.x + 8, z: place.z + 8 })?.y ?? 64, z: place.z + 8 }).id,
            mossy: (await find(from, to, ["minecraft:mossy_cobblestone"])).size, houses: (await find(from, to, HOUSES)).size,
        });
        const { biome, mossy, houses } = await visit(t, place, HALF, look), { why } = await ask(t, "why", { place }), { maze } = await ask(t, "visit", { place });
        t.log(place, biome, mossy, "blocks of boulders and", houses, "of houses", why, maze);
        if (maze || why.houses >= 40) wrong.push(`${why.houses} columns of houses at ${place.x} ${place.z}${maze ? " and a maze" : ""}`);
    }
    t.log(found.size, "places in old growth taigas");
    t.equal(wrong.join("; "), "", "what is wrong");
}, { ticks: 20 * 60 * 5, alone: true });

test("the command brings somebody to the entrance of a corn maze", async (t) => {
    const player = t.player(0, 250, 0, { mode: GameMode.Creative });
    for (const [x, z] of [[300, 300], [-1900, 1700]]) {
        player.teleport({ x, y: 250, z }, { dimension: overworld() });
        await t.wait(5);
        const start = system.currentTick;
        player.runCommand(z === 300 ? "cornmaze" : "quality_of_life:cornmaze");
        await t.until(() => Math.hypot(player.location.x - x, player.location.z - z) > 20, 6000, `brought somewhere from ${x} ${z}`);
        const ticks = system.currentTick - start;
        await t.wait(25);
        const { location } = player, near = grown.find(({ maze }) => Math.hypot(maze.feet.x - location.x, maze.feet.z - location.z) < 3);
        t.ok(near, `no maze is known at ${JSON.stringify(location)}`);
        const { maze } = near, feet = { x: Math.floor(location.x), y: Math.floor(location.y + 0.01), z: Math.floor(location.z) };
        const nearest = Math.min(...grown.map(({ maze }) => Math.hypot(maze.feet.x - x, maze.feet.z - z))), column = [-1, 0, 1].map((up) => overworld().getBlock({ ...feet, y: feet.y + up }).typeId);
        const yaw = Math.atan2(location.x - maze.sight.x, maze.sight.z - location.z) * 180 / Math.PI, aside = ((player.getRotation().y - yaw) % 360 + 540) % 360 - 180;
        t.log("from", x, z, "after", ticks, "ticks to", feet, round(Math.hypot(maze.feet.x - x, maze.feet.z - z)), "blocks away, the nearest is", round(nearest), "looks aside by", round(aside), "up by", round(player.getRotation().x), "stands on", column.join());
        t.ok(!/air|water|corn/.test(column[0]) && column.slice(1).join() === "minecraft:air,minecraft:air", column.join());
        t.near(aside, 0, 5, "the way the player looks");
        t.ok(Math.hypot(maze.feet.x - x, maze.feet.z - z) < nearest + 150, "another one is much nearer");
    }
}, { ticks: 20 * 60 * 6, alone: true });

test("the command brings somebody to the nearest maze although he looks towards its place", async (t) => {
    for (let n = 0; n < 6; n++) {
        // So far away no place for a maze is too near to him
        const place = await nextNew(t), at = { x: place.x - 140, y: 190, z: place.z };
        const { location, ticks } = await askWhileLooking(t, at, { ...place, y: 64 }, "cornmaze"), all = (await ask(t, "villages", { from: at, far: 2000 })).places.map(([x, z]) => ({ x, z })), skipped = [];
        let nearest;
        for (const village of all) {
            const { maze } = await ask(t, "recall", { place: village });
            if (maze?.feet) { nearest = maze; break; }
            if (maze !== null) skipped.push(village);
        }
        t.log(place, "after", ticks, "ticks at", location, "nearest", nearest?.feet, "skipped", skipped);
        t.equal(JSON.stringify(skipped), "[]", "villages that are nearer and weren't looked at");
        t.ok(nearest && Math.hypot(location.x - nearest.feet.x, location.z - nearest.feet.z) < 3, "he isn't at the nearest maze");
        if (Math.hypot(nearest.middle.x - place.x, nearest.middle.z - place.z) < HALF) return;
    }
    throw new Error("no village has one");
}, { ticks: 20 * 60 * 6, alone: true });

/** How many barrels and how much corn there are around a village. */
const grownAt = (place) => {
    const [a, b] = corner(place);
    return [...overworld().getBlocks(new BlockVolume({ ...a, y: LOW }, { ...b, y: TOP }), { includeTypes: [STALKS] }, true).getBlockLocationIterator()].length;
};

/** How far away the players start, how near they come, and how far a horse gets in a tick. */
const START = 600, END = 60, RIDE = 0.6;

test("a corn maze grows by itself, and only one, when two players ride there from two sides", async (t) => {
    let maze, place;
    for (let n = 0; n < 6 && !maze; n++) {
        place = places.shift();
        const sides = [-1, 1], start = system.currentTick, farNow = () => Math.max(END, START - (system.currentTick - start) * RIDE);
        const players = sides.map(() => t.player(0, 0, 0, { mode: GameMode.Creative })), ride = () => players.forEach((player, i) => {
            // They look ahead, and back to where they came from as soon as they are there. As long as they looked at it, no maze would appear.
            player.teleport({ x: place.x + sides[i] * farNow(), y: 200, z: place.z }, { dimension: overworld(), facingLocation: { x: place.x + (farNow() > END ? 0 : sides[i] * START), y: 64, z: place.z } });
        });
        for (maze = undefined; maze === undefined || maze?.plan;) {
            ride();
            await t.wait(10);
            ({ maze } = await ask(t, "recall", { place }));
        }
        t.log(place, maze, "is done", system.currentTick - start, "ticks after two players rode off", START, "blocks away. Now they are", Math.round(farNow()), "blocks away");
        for (const player of players) player.disconnect();
        await t.wait(20);
    }
    t.ok(maze, "no village has one");
    await visit(t, place, HALF, async () => {
        const found = inspect(maze), count = grownAt(place);
        t.equal(found.wrong.join("; "), "", "what is wrong");
        t.equal(count, found.corn * 3, "blocks of corn beside the village");
    });
    // Asked again, everything stays as it is
    await visit(t, place, HALF, async (dimension) => dimension.setBlockType(maze.middle, "minecraft:stone"));
    await ask(t, "visit", { place });
    await visit(t, place, HALF, async () => t.equal(grownAt(place), inspect(maze).corn * 3, "blocks of corn after another visit"));
}, { ticks: 20 * 60 * 5, alone: true });

test("no corn maze appears as long as somebody looks at its place", async (t) => {
    let maze;
    for (let n = 0; n < 6 && !maze; n++) {
        const place = await nextNew(t), at = { x: place.x - 30, y: 190, z: place.z }, somebody = watch(t, at, { ...place, y: 64 }), start = system.currentTick;
        const later = async () => {
            await t.wait(10);
            ({ maze } = await ask(t, "recall", { place }));
        };
        do await later(); while (maze === undefined && system.currentTick - start < 1000);
        const before = maze, turned = system.currentTick;
        somebody.lookAt({ ...at, y: 300 });
        // There may only be room right below him
        while ((maze === undefined || maze?.plan) && system.currentTick - turned < 3000) await later();
        t.log(place, "looked at for", turned - start, "ticks:", before, "and then done after", system.currentTick - turned, "ticks:", maze);
        // Without any place for a maze it is known at once
        if (maze) t.ok(before === undefined, `a maze grew while somebody looked there: ${JSON.stringify(before)}`);
        somebody.leave();
        await t.wait(20);
    }
    t.ok(maze, "no village has one");
}, { ticks: 20 * 60 * 8, alone: true });

/** From here on nobody sees a maze appear, and from so far away on they grow. */
const SIGHT = 256, NEAR = 576;

test("a corn maze is there before somebody who comes there can see it", async (t) => {
    for (const [name, speed] of Object.entries(WAYS)) {
        // Some villages have no room for one. That says little about how long a maze takes.
        let isMaze = false;
        for (let n = 1; n <= 4 && !isMaze; n++) {
            const place = await nextNew(t), { what, away, ticks } = await comeTo(t, place, speed, async () => {
                const { maze } = await ask(t, "recall", { place });
                return maze?.plan ? undefined : maze;
            }, { near: NEAR });
            isMaze = Boolean(what);
            t.log(name, `${n}:`, "he is still", away, "blocks away after", ticks, "ticks:", what ? "a maze" : "none");
            t.ok(away >= SIGHT, `${name} he is only ${away} blocks away`);
        }
        t.ok(isMaze, `${name} he comes to none`);
    }
}, { ticks: 20 * 60 * 10, alone: true });

test("no maze grows over what somebody builds while it waits until nobody looks", async (t) => {
    let isBetween = false;
    for (let n = 0; n < 8 && !isBetween; n++) {
        const place = await nextNew(t);
        if (!(await ask(t, "why", { place })).why.free) continue;
        await visit(t, place, HALF, async (dimension) => {
            // Four tries one after the other, and each of them waits for a while
            const at = { x: place.x - 30, y: 190, z: place.z }, somebody = watch(t, at, { ...place, y: 64 }), ends = [];
            for (let i = 0; i < 4; i++) ask(t, "visit", { place }).then(({ maze }) => ends.push({ maze, tick: system.currentTick }), () => undefined);
            await t.wait(300 + 30 * n);
            const [a, b] = corner(place), planks = [], before = ends.length;
            for (let x = a.x; x <= b.x; x += 12) for (let z = a.z; z <= b.z; z += 12) {
                const top = dimension.getTopmostBlock({ x, z }).above();
                top.setType("minecraft:oak_planks");
                planks.push(top.location);
            }
            const start = system.currentTick;
            somebody.lookAt({ ...at, y: 300 });
            await t.until(() => ends.length === 4, 2400, "all four tries are over");
            // Without the planks there would be a maze now if the next try ends right away
            isBetween = ends[before]?.maze === undefined && ends[before]?.tick - start < 20;
            const gone = planks.filter((place) => dimension.getBlock(place)?.typeId !== "minecraft:oak_planks");
            t.log(place, ends.map(({ maze, tick }) => [tick - start, maze]), isBetween ? "one waited already" : "none waited", "planks that are gone", gone.length);
            t.equal(gone.length, 0, "planks that are gone");
            t.equal(grownAt(place), 0, "blocks of corn");
            somebody.leave();
        });
    }
    t.ok(isBetween, "nobody has built at the right moment");
}, { ticks: 20 * 60 * 8, alone: true });

test("ten players run in ten directions", async (t) => {
    const from = places[places.length - 1], speed = WAYS["at a run"], ticks = 2400, far = ticks * speed + 400, list = (places) => places.map(([x, z]) => ({ x, z }));
    const villages = list((await ask(t, "villages", { from, far })).places), caves = list((await askFerrite(t, "places", { from, far })).places), colories = list((await askColory(t, "places", { from, far })).places);
    const seen = await goOff(t, { from, count: 10, speed, ticks }, {
        mazes: { sight: SIGHT, places: villages, isDone: async (place) => { const { maze } = await ask(t, "recall", { place }); return maze !== undefined && !maze?.plan; } },
        caves: { sight: SIGHT, places: caves, isDone: async (place) => { const cave = await recallCave(t, place); return cave === null || isCave(cave); } },
        colories: { sight: 128, places: colories, isDone: async (place) => (await askColory(t, "recall", { place })).dome !== undefined },
    });
    t.log("from", from, "places that one of them came near to, and how many of those were done by then", seen);
    // For Colories there isn't enough time then
    t.ok(seen.mazes.done >= seen.mazes.seen / 2, "most mazes come too late");
}, { ticks: 4000, alone: true });

test("villagers don't stay in a corn maze for good", async (t) => {
    const [{ maze }] = grown, player = t.player(0, 0, 0, { mode: GameMode.Creative }), isInside = ({ location }) => Math.abs(location.x - maze.middle.x - 0.5) < 11.5 && Math.abs(location.z - maze.middle.z - 0.5) < 11.5;
    player.teleport({ x: maze.middle.x + 40, y: maze.middle.y + 30, z: maze.middle.z }, { dimension: overworld() });
    await visit(t, maze.middle, 48, async () => {
        const all = ["villager_v2", "villager_v2", "iron_golem", "cat"].map((type, i) => overworld().spawnEntity(`minecraft:${type}`, { x: maze.middle.x - 0.5 + i % 2 * 2, y: maze.middle.y + 1, z: maze.middle.z - 0.5 + (i >> 1) * 2 }));
        // And some who don't walk, everywhere in the maze
        const ways = [], { x, z } = maze.middle;
        for (let a = x - 12; a <= x + 12; a++) for (let c = z - 12; c <= z + 12; c++) {
            const ground = overworld().getTopmostBlock({ x: a, z: c });
            if (/dirt$|grass_block$/.test(ground.typeId) && Math.hypot(a - x + 11, c - z + 11) > 6) ways.push(ground.above().bottomCenter());
        }
        const still = ways.filter((_, i) => i % 15 === 0).concat(ways.at(-1)).map((at) => overworld().spawnEntity("minecraft:villager_v2", at));
        for (const one of still) one.addEffect("slowness", 20000, { amplifier: 255 });
        const named = overworld().spawnEntity("minecraft:villager_v2", { x: maze.middle.x + 1.5, y: maze.middle.y + 1, z: maze.middle.z + 1.5 });
        named.nameTag = "Bob";
        named.addEffect("slowness", 20000, { amplifier: 9 });
        // Where a player has built something, in a corner of the maze, somebody is at home
        const place = { x: maze.middle.x - 11, z: maze.middle.z - 11 }, top = (x) => overworld().getTopmostBlock({ x, z: place.z }).above();
        const table = top(place.x + 1), atHome = overworld().spawnEntity("minecraft:villager_v2", top(place.x).bottomCenter());
        table.setType("minecraft:crafting_table");
        atHome.addEffect("slowness", 20000, { amplifier: 255 });
        // Whoever goes out for a moment has as much time again, and whoever is pushed to the table by others is at home there
        const isLost = (one) => one.isValid && isInside(one) && Math.max(Math.abs(Math.floor(one.location.x) - table.x), Math.abs(Math.floor(one.location.z) - table.z)) > 3;
        const everyone = [...all, ...still], since = new Map(everyone.map((one) => [one.id, system.currentTick])), counts = [], gone = new Set();
        for (let n = 0; n < 760; n++) {
            await t.wait(5);
            for (const one of everyone) if (!isLost(one)) since.set(one.id, system.currentTick);
            for (const one of still) if (one.isValid && !isInside(one)) gone.add(one.id);
            if (n % 20 === 19) counts.push(everyone.filter(isLost).length);
        }
        t.log("how many of", everyone.length, "were lost every 5 seconds", counts, "so many of", still.length, "who stood still came out", gone.size, "the one with a name", isInside(named), "the one beside a table", isInside(atHome));
        const stuck = everyone.filter((one) => system.currentTick - since.get(one.id) > 3200).map((one) => `${one.typeId} ${round(one.location.x - maze.middle.x)} ${round(one.location.y - maze.middle.y)} ${round(one.location.z - maze.middle.z)}`);
        t.equal(stuck.join("; "), "", "who was lost all the time");
        t.ok(still.length > 20 && gone.size >= still.length - 3, `only ${gone.size} of ${still.length} who stood still came out`);
        t.ok(all.slice(0, 3).every((one) => one.isValid), "somebody is gone");
        t.ok(isInside(named), "the one with a name was brought out");
        t.ok(isInside(atHome), "the one beside a table was brought out");
    });
}, { ticks: 4500, alone: true });

/** @param {import("@minecraft/server").Block | undefined} block */
const isEarth = (block) => ["minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt", "minecraft:podzol"].includes(block?.typeId);

test("no maze grows in land that is older than the add-on, or where somebody has built everywhere", async (t) => {
    for (const how of ["old", "built", "lived in"]) {
        let place = await nextNew(t), marks = 0;
        // Without the chests there would be a maze
        while (how === "lived in" && !(await ask(t, "why", { place })).why.free) place = await nextNew(t);
        t.log(how, place);
        const planks = [];
        await visit(t, place, HALF, async (dimension) => {
            const [a, b] = corner(place);
            for (let x = a.x; x <= b.x; x += how === "old" ? 16 : 12) {
                for (let z = a.z; z <= b.z; z += how === "old" ? 16 : 12) {
                    if (how === "old") {
                        const mark = dimension.getBlock({ x: x + 8, y: -64, z: z + 8 });
                        if (mark.permutation.getState("infiniburn_bit")) marks++;
                        mark.setType("minecraft:stone");
                        mark.setType("minecraft:bedrock");
                        t.equal(mark.permutation.getState("infiniburn_bit"), false, "bedrock without the mark");
                    } else {
                        const top = dimension.getTopmostBlock({ x, z }).above();
                        // From above nobody sees what is below the grass
                        const at = how === "built" ? top : [1, 2, 3].map((deep) => top.below(deep)).find(isEarth)?.below();
                        if (!at) continue;
                        at.setType(how === "built" ? "minecraft:oak_planks" : "minecraft:chest");
                        planks.push(at.location);
                    }
                }
                await t.wait(1);
            }
        });
        if (how === "old") t.ok(marks > 90, `only ${marks} of 144 chunks were marked as new`);
        const { maze } = await ask(t, "visit", { place });
        t.equal(maze, null, `what became of a village in ${how} land`);
        await visit(t, place, HALF, async (dimension) => {
            t.equal(grownAt(place), 0, "blocks of corn");
            t.equal(planks.filter((at) => dimension.getBlock(at)?.typeId !== (how === "built" ? "minecraft:oak_planks" : "minecraft:chest")).length, 0, "blocks that are gone");
        });
    }
}, { ticks: 20 * 60 * 5, alone: true });
