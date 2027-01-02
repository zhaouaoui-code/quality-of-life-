// Gremlins in real ferrite caves, which the game and the scripts of the add-on made in a normal world.
// world: normal
import { BlockVolume, GameMode, ItemStack, system, world } from "@minecraft/server";
import { around, findSeed, HALF } from "./ferritecaves.js";
import { ask as askFerrite, Blocks, inBox, overworld, slowly, visit } from "./ferriteland.js";
import { ask } from "./gremlintools.js";
import { restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const PUREST = "purest_iron";
/** In how many caves below each kind of land it looks, and how often up to eight gremlins come in each of them. */
const CAVES = { "minecraft:cherry_grove": 11, "minecraft:pale_garden": 2 }, FAR = 12000, ROUNDS = 45;
const OWN = [`${Q}ferrite`, `${Q}iron_ferrite`, `${Q}thermite`];
/** What is only natural in a ferrite cave. */
const COBBLED = ["minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:cobbled_deepslate", `${Q}iron_ferrite`, `${Q}thermite`];
const BERRIES = ["minecraft:cave_vines_body_with_berries", "minecraft:cave_vines_head_with_berries"];
const GLOW = `${Q}gremlin_glow`;
/** Where nothing solid is, as the land is written down in ferriteland.js. */
const FREE = new Set([..."avfeurhiwl"].map((letter) => letter.charCodeAt(0)));

/** All caves that grew, each with the places that were dug out for it: rock before, and open right after. That is so whatever the add-on thinks. @type {any[]} */
const caves = [];
/** @type {{x: number, z: number, biome: string}[]} */
const places = [];
/** Does something while the land of a cave is there. */
const at = (t, cave, look) => visit(t, around(cave), HALF[cave.size], look);
const floored = ({ x, y, z }) => ({ x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) });
const box = ({ x, y, z }, far, high = far) => new BlockVolume({ x: x - far, y: Math.max(-64, y - high), z: z - far }, { x: x + far, y: Math.min(319, y + high), z: z + far });
const removeAll = (center) => overworld().getEntities({ families: ["shining"], location: center, maxDistance: 120 }).forEach((e) => e.remove());
const kindOf = (type) => type.slice(Q.length, -"_gremlin".length);
/** What the add-on takes for the floor of a ferrite cave. A message can't hold many places. */
async function isIn(t, all) {
    const are = [];
    for (let i = 0; i < all.length; i += 50) are.push(...(await ask(t, "inside", { places: all.slice(i, i + 50).map(({ x, y, z }) => [x, y, z]) })).inside);
    return are;
}
const add = (counts, kind, n = 1) => { counts[kind] = (counts[kind] ?? 0) + n; };
/** All glow berries around the biggest room of a cave. */
const berriesAround = ({ room: { x, y, z } }) => [-64, -32, 0, 32].flatMap((a) => [-64, -32, 0, 32].flatMap((c) => inBox({ x: x + a, y: y - 32, z: z + c }, { x: x + a + 31, y: y + 32, z: z + c + 31 }, BERRIES)));
const sum = (counts) => Object.values(counts).reduce((a, b) => a + b, 0);
const away = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);

const isOneOf = (which, { x, y, z }) => caves.some(({ land, [which]: places }) => {
    const place = [x - land.from.x, y - land.from.y, z - land.from.z];
    return land.has(...place) && places.has(land.at(...place));
});
const wasDug = (spot) => isOneOf("dug", spot);
/** Whether gravel was there before, which can have been dug out or have fallen down by itself. */
const isUnclear = (spot) => isOneOf("fell", spot);
/** Where somebody stands on the floor of the biggest room. */
const footing = (dimension, { room }) => [...box(room, 6).getBlockLocationIterator()].filter((spot) => wasDug(spot) && dimension.getBlock(spot).isAir && dimension.getBlock({ ...spot, y: spot.y + 1 }).isAir && dimension.getBlock({ ...spot, y: spot.y - 1 }).isSolid)
    .sort((a, b) => away(a, room) - away(b, room))[0];

/** The next place for a cave below such land. */
async function nextPlace(t, biome = "minecraft:cherry_grove") {
    if (!places.length) for (let first = 0, all = 1; first < all; first += 30) {
        const answer = await askFerrite(t, "places", { from: { x: 0, z: 0 }, far: FAR, first });
        all = answer.count;
        places.push(...answer.places.map(([x, z, biome]) => ({ x, z, biome })));
    }
    const i = places.findIndex((one) => one.biome === biome);
    return i < 0 ? undefined : places.splice(i, 1)[0];
}

/** The land around a place as it is now. */
const landAround = ({ x, z }, seed) => {
    const low = Math.max(-60, seed.y - 52);
    return slowly(new Blocks({ x: x - 80, y: low, z: z - 80 }, { x: 160, y: seed.y + 30 - low, z: 160 }).read(overworld()));
};

/** Where something lies that falls down as soon as anything beside it changes, also far from the cave. @param {Blocks} land */
function looseIn(land) {
    const { from: { x, y, z } } = land, loose = new Set();
    for (let a = 0; a < 160; a += 32) for (let c = 0; c < 160; c += 32) {
        const found = inBox({ x: x + a, y, z: z + c }, { x: x + a + 31, y: y + land.high - 1, z: z + c + 31 }, ["minecraft:gravel", "minecraft:sand", "minecraft:red_sand"]);
        for (const one of found) loose.add(land.at(one.x - x, one.y - y, one.z - z));
    }
    return loose;
}

/**
 * Lets a cave grow. Its land stays loaded all that time: the game forgets new land where nothing has changed, and makes it a little different the next time.
 * @param {any} t @param {any} place @param {(land: Blocks) => () => void} [change] what to do with the land before that, and how to end it
 */
const growAt = (t, place, change) => visit(t, place, 96, async () => {
    const seed = findSeed(place);
    if (!seed) return undefined;
    // The game goes on with new land for a while
    await t.wait(100);
    const before = await landAround(place, seed), loose = looseIn(before), end = change?.(before);
    let cave;
    try {
        ({ cave } = await askFerrite(t, "visit", { place }));
    } finally {
        end?.();
    }
    if (!cave?.room) return undefined;
    const land = await landAround(place, seed), dug = new Set(), fell = new Set();
    before.letters.forEach((letter, i) => {
        if (!FREE.has(letter) && FREE.has(land.letters[i])) (loose.has(i) ? fell : dug).add(i);
    });
    return { ...cave, biome: place.biome, place, land, dug, fell };
});

/** Lets the next caves below such land grow. */
async function grow(t, count, biome) {
    while (caves.filter((one) => one.biome === (biome ?? "minecraft:cherry_grove")).length < count) {
        const place = await nextPlace(t, biome);
        if (!place) return;
        const cave = await growAt(t, place);
        if (cave) caves.push(cave);
    }
}

/** Whether the kinds that come everywhere are as common as the game has their ore at these heights. All heights count together, so that it shows if one of them is missing. @param {Record<string, Record<string, number>>} bands who came, for every 16 blocks of height */
async function compare(t, name, bands, homes) {
    const came = {}, usual = {};
    for (const [band, { [PUREST]: _, ...counts }] of Object.entries(bands)) {
        const n = sum(counts), { counts: picked } = await ask(t, "pick", { times: 20000, y: Number(band) * 16 + 8, where: "caves", homes });
        for (const kind of Object.keys(picked)) add(usual, kind, picked[kind] / 20000 * n);
        for (const kind of Object.keys(counts)) add(came, kind, counts[kind]);
    }
    t.log(name, "came", came, "usual", Object.fromEntries(Object.entries(usual).map(([kind, n]) => [kind, Math.round(n)])));
    for (const kind of new Set([...Object.keys(usual), ...Object.keys(came)])) {
        const expected = usual[kind] ?? 0, n = came[kind] ?? 0;
        // Some of the land beside a pale garden can be a mountain
        if (kind === "emerald" && !homes.length) continue;
        t.near(n, expected, 4.5 * Math.sqrt(expected) + 1, `${kind} ${name}`);
        t.ok(n > 0 || expected < 10, `no ${kind} ${name}`);
    }
}

test("one of ten in ferrite caves is of purest iron, and nobody else's share changes", async (t) => {
    for (const [biome, count] of Object.entries(CAVES)) await grow(t, count, biome);
    /** Who came where a ferrite cave was dug, in the other caves below the same cherry grove, and below the land around it, where the emerald ones of mountains don't live. @type {Record<string, Record<string, number>>[]} */
    const [inside, outside, pale, others] = [{}, {}, {}, {}];
    const wrong = [], grounds = {}, each = [], beside = {}, jocks = { inside: 0, outside: 0 }, tops = {};
    let time = 0, calls = 0, nearBerries = 0, missed = 0;
    for (const cave of caves) await at(t, cave, async (dimension) => {
        const berries = berriesAround(cave), counts = { below: cave.biome.slice(10), in: 0, purest: 0, out: 0, berries: berries.length }, isPale = cave.biome === "minecraft:pale_garden";
        for (const one of berries.slice(0, 3)) if ((await ask(t, "light", { at: { ...one, y: one.y - 1 } })).isLight) wrong.push(`glow berries at ${JSON.stringify(one)} count as a light that somebody placed`);
        for (let round = 0; round < ROUNDS; round++) {
            const { made: all, time: took } = await ask(t, "near", { at: cave.room, times: 8 }), made = all.filter((one) => !isUnclear(floored(one.at)));
            time += took;
            calls += 8;
            const spots = made.map((one) => floored(one.at)), are = await isIn(t, spots);
            made.forEach(({ type }, i) => {
                const spot = spots[i], kind = kindOf(type), ground = dimension.getBlock({ ...spot, y: spot.y - 1 }).typeId, isDug = wasDug(spot), isOwn = dimension.containsBlock(box(spot, 3), { includeTypes: OWN }, true);
                const top = dimension.getTopmostBlock(spot)?.y ?? 0, isGrove = dimension.getBiome({ ...spot, y: top + 1 }).id === "minecraft:cherry_grove";
                add((isGrove ? isDug ? inside : outside : isPale && isDug ? pale : others)[Math.floor(spot.y / 16)] ??= {}, kind);
                add(counts, isDug ? "in" : "out");
                if (isDug) add(grounds, ground);
                else if (ground === `${Q}ferrite`) add(beside, kind);
                if (isDug && berries.some((one) => away(one, spot) < 16)) nearBerries++;
                if (isDug && kind === PUREST) counts.purest++;
                if (isDug && !are[i]) missed++;
                if (!isDug && kind === PUREST) wrong.push(`one of purest iron in a normal cave at ${JSON.stringify(spot)} on ${ground}`);
                if (!isDug && are[i]) wrong.push(`a normal cave counts as a ferrite cave at ${JSON.stringify(spot)} on ${ground}`);
                if (!isDug && COBBLED.includes(ground)) wrong.push(`${kind} on ${ground} in a normal cave at ${JSON.stringify(spot)}`);
                if (isDug && !isOwn) wrong.push(`${kind} without any ferrite around it at ${JSON.stringify(spot)} on ${ground}`);
                if (top < spot.y) wrong.push(`${kind} on top of the land at ${JSON.stringify(spot)}`);
            });
            removeAll(cave.room);
        }
        for (let n = 0; n < 4 || !jocks.inside && n < 12; n++) {
            const { made: big } = await ask(t, "jock", { at: cave.room, times: 2 });
            if (big.some(({ type }) => type !== `${Q}ore_jock`) || big.length > 1) wrong.push("other jocks");
            for (const one of big) add(jocks, wasDug(floored(one.at)) ? "inside" : "outside");
            removeAll(cave.room);
        }
        for (const { type } of (await ask(t, "crowd", { at: cave.at, times: 10 })).made) add(tops, kindOf(type));
        removeAll(cave.at);
        each.push(counts);
    });
    for (const [name, all] of /** @type {[string, any][]} */ ([["in ferrite caves", inside], ["in other caves", outside], ["in ferrite caves below pale gardens", pale], ["below other land", others]])) for (const band of Object.keys(all).sort((a, b) => Number(a) - Number(b))) t.log(name, "from", Number(band) * 16, all[band]);
    t.log("caves", JSON.stringify(each), "on the ferrite of normal caves", beside, "jocks", jocks, "on top", tops, "beside glow berries", nearBerries, "milliseconds for each", time / calls);
    const all = each.reduce((n, one) => n + one.in, 0), purest = each.reduce((n, one) => n + one.purest, 0), below = each.filter((one) => one.below === "pale_garden");
    t.log("of", all, "in ferrite caves", purest, "are of purest iron:", purest / all, "other caves", each.reduce((n, one) => n + one.out, 0), "floors that the add-on doesn't know", missed, "ground", grounds);
    t.equal(`${wrong.length} ${wrong.slice(0, 10).join("; ")}`, "0 ", "what is wrong");
    t.ok(all >= 800 && each.filter((one) => one.in >= 10).length >= 7, "too few to say something");
    t.ok(missed < 0.03 * all, `${missed} floors of ferrite caves count as normal ones`);
    t.near(purest / all, 0.1, 4 * Math.sqrt(0.09 / all), "the share of purest iron");
    t.ok(sum(beside) > 0, "nobody came on the ferrite of a normal cave");
    t.ok(Object.keys(tops).every((kind) => kind === "coal" || kind === "emerald"), "others on top of the land");
    t.ok(nearBerries > 0, "glow berries keep them away");
    t.ok(jocks.inside > 0, "no ore jock in a ferrite cave");
    t.ok(below.length > 0 && below.reduce((n, one) => n + one.purest, 0) > 0, "no purest iron below pale gardens");
    await compare(t, "in ferrite caves", inside, ["mountain"]);
    await compare(t, "in other caves", outside, ["mountain"]);
    await compare(t, "in ferrite caves below pale gardens", pale, []);
}, { ticks: 20 * 60 * 25, alone: true });

/** The nearest place on the floor of a cave where a room of 5 x 5 fits into the rock behind its wall, which is so thick. @param {any} cave @param {number} thick */
function besideHall({ room, land }, thick) {
    const { from } = land, isSolid = (x, y, z) => land.has(x, y, z) && !FREE.has(land.letters[land.at(x, y, z)]);
    for (const spot of [...box(room, 30, 12).getBlockLocationIterator()].sort((a, b) => away(a, room) - away(b, room))) {
        const [x, y, z] = [spot.x - from.x, spot.y - from.y, spot.z - from.z];
        if (!wasDug(spot) || isSolid(x, y, z) || isSolid(x, y + 1, z) || !isSolid(x, y - 1, z)) continue;
        for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            /** The wall, and the room with a wall of its own around it. */
            const all = [];
            for (let k = 1; k <= thick + 6; k++) for (let side = -3; side <= 3; side++) for (let up = -1; up <= 3; up++) if (k >= thick || !side && up >= 0 && up < 3) all.push([x + dx * k + dz * side, y + up, z + dz * k + dx * side]);
            if (all.every(([a, b, c]) => isSolid(a, b, c))) return { ...spot, x: spot.x + dx * (thick + 3), z: spot.z + dz * (thick + 3) };
        }
    }
    return undefined;
}

test("rooms that somebody built around a ferrite cave are no ferrite caves", async (t) => {
    await grow(t, 2);
    const found = { rooms: 0, cellars: 0, came: 0 };
    for (const cave of caves.slice(0, 4)) await visit(t, cave.place, 96, async (dimension) => {
        const { room } = cave, kinds = async (spot, times = 3000) => (await ask(t, "kinds", { at: spot, times })).counts;
        const floor = footing(dimension, cave);
        t.near((await kinds(floor))[PUREST] / 3000, 0.1, 0.025, "the share in the cave itself");
        // Who digs deeper or builds a floor of his own stands on something else
        t.equal((await isIn(t, [floor, { ...floor, y: floor.y - 1 }, { ...floor, y: floor.y + 1 }, { ...floor, y: floor.y + 2 }])).join(), "true,false,false,false", "what counts on the floor, below and above it");
        /** A room of so many blocks to each side of its middle, with a wall around it. */
        const build = (/** @type {any} */ { x, y, z }, type, far, high) => {
            dimension.fillBlocks(new BlockVolume({ x: x - far - 1, y: y - 1, z: z - far - 1 }, { x: x + far + 1, y: y + high, z: z + far + 1 }), type);
            dimension.fillBlocks(new BlockVolume({ x: x - far, y, z: z - far }, { x: x + far, y: y + high - 1, z: z + far }), "minecraft:air");
        };
        const spots = ({ x, y, z }, far) => [...new BlockVolume({ x: x - far, y, z: z - far }, { x: x + far, y, z: z + far }).getBlockLocationIterator()];
        // Right behind the wall of a hall
        for (const thick of [1, 2, 4]) {
            const place = besideHall(cave, thick);
            if (!place) continue;
            found.rooms++;
            build(place, "minecraft:cobblestone", 2, 3);
            t.equal((await isIn(t, spots(place, 2))).filter(Boolean).length, 0, `places that count as a ferrite cave in a room behind a wall of ${thick}`);
            for (const spot of spots(place, 2)) t.equal((await kinds(spot, 60))[PUREST], undefined, `purest iron in a room behind a wall of ${thick}`);
            build(place, `${Q}ferrite`, 2, 3);
        }
        // A house on top of the land, right above the cave
        let top = -64;
        for (let a = -7; a <= 7; a++) for (let c = -7; c <= 7; c++) top = Math.max(top, dimension.getTopmostBlock({ x: room.x + a, z: room.z + c })?.y ?? -64);
        const house = { x: room.x, y: top + 1, z: room.z };
        // And the nearest big room that fits into the rock
        const isRock = ({ x, y, z }) => !dimension.containsBlock(new BlockVolume({ x: x - 7, y: y - 1, z: z - 7 }, { x: x + 7, y: y + 4, z: z + 7 }), { includeTypes: ["minecraft:air", "minecraft:water", "minecraft:flowing_water", "minecraft:lava", "minecraft:flowing_lava"] }, true);
        const near = [-32, -28, -24, -20, -16, -12, 0, 12, 16, 20, 24, 28, 32].flatMap((a, _, all) => all.flatMap((c) => [-12, -8, -4, 0, 4, 8].map((up) => ({ x: room.x + a, y: room.y + up, z: room.z + c })))).sort((a, b) => away(a, room) - away(b, room));
        const cellar = near.find((spot) => spot.y + 8 < (dimension.getTopmostBlock(spot)?.y ?? -64) && isRock(spot));
        if (cellar) found.cellars++;
        t.log(cave.place, "house", house, "cellar", cellar, cellar && Math.round(away(cellar, room)), "blocks away");
        for (const [name, place] of /** @type {[string, any][]} */ ([["house", house], ["cellar", cellar]])) {
            if (!place) continue;
            for (const type of [`${Q}ferrite`, "minecraft:cobblestone"]) {
                build(place, type, 6, 4);
                await t.wait(5);
                t.equal((await isIn(t, spots(place, 6))).filter(Boolean).length, 0, `places that count as a ferrite cave in a ${name} of ${type}`);
                t.equal((await kinds(place))[PUREST], undefined, `purest iron in a ${name} of ${type}`);
                // Who really comes there
                let here = 0;
                for (let i = 0; i < 12; i++) {
                    const { made } = await ask(t, "near", { at: { ...place, x: place.x + 24 }, times: 12 });
                    for (const one of made) if (Math.abs(one.at.x - place.x) < 7 && Math.abs(one.at.z - place.z) < 7 && one.at.y >= place.y && one.at.y < place.y + 4) {
                        here++;
                        t.ok(type !== "minecraft:cobblestone" && kindOf(one.type) !== PUREST, `${one.type} in a ${name} of ${type}`);
                    }
                    removeAll(place);
                }
                found.came += here;
                t.log(name, type, "gremlins in it", here);
            }
        }
    });
    t.log(found);
    t.ok(found.rooms >= 4 && found.cellars > 0 && found.came > 0, "too few rooms to say something");
}, { ticks: 20 * 60 * 8, alone: true });

test("the light of gremlins that are there before a cave grows leaves no lumps of rock in it", async (t) => {
    let cave, lights = [];
    for (let n = 0; n < 4 && !cave; n++) cave = await growAt(t, await nextPlace(t), (land) => {
        // On the floors of the normal caves that are there
        const { letters, high, deep, from } = land, floors = [], middle = land.wide / 2;
        for (let x = middle - 32; x < middle + 32; x++) for (let z = middle - 32; z < middle + 32; z++) {
            let depth = 0;
            for (let i = (x * deep + z) * high + high - 1; i % high; i--) {
                if (!FREE.has(letters[i])) depth++;
                else if (depth > 6 && letters[i] === "a".charCodeAt(0) && !FREE.has(letters[i - 1])) floors.push(i);
            }
        }
        lights = floors.filter((_, i) => i % Math.ceil(floors.length / 100) === 0).map((i) => land.place(i)).map(([x, y, z]) => ({ x: x + from.x, y: y + from.y, z: z + from.z }));
        // It goes out by itself where nobody shines
        const clock = system.runInterval(() => lights.forEach((one) => { if (overworld().getBlock(one)?.isAir) overworld().setBlockType(one, GLOW); }));
        return () => system.clearRun(clock);
    });
    t.ok(cave, "no cave grows there");
    const beside = await at(t, cave, (dimension) => lights.filter((one) => dimension.containsBlock(box(one, 1), { includeTypes: OWN }, true)).length);
    t.log(cave.place, "lights", lights.length, "of them beside ferrite now", beside);
    t.ok(beside > 0, `there is no ferrite beside any of ${lights.length} lights`);
}, { ticks: 20 * 60 * 5, alone: true });

test("lights of players keep them away in ferrite caves too, and glow berries do not", async (t) => {
    await grow(t, 1);
    const [cave] = caves, { room } = cave;
    await at(t, cave, async (dimension) => {
        // Where the lantern will stand
        const spot = [...box(room, 3).getBlockLocationIterator()].find((one) => dimension.getBlock(one)?.isAir && dimension.getBlock({ ...one, y: one.y - 1 })?.isSolid);
        const count = async () => {
            let near = 0, all = 0, nearest = Infinity;
            for (let i = 0; i < 20; i++) {
                const { made } = await ask(t, "near", { at: { ...room, x: room.x + 32 }, times: 8 });
                const far = made.map((one) => floored(one.at)).map((one) => Math.hypot(one.x - spot.x, one.y - spot.y, one.z - spot.z));
                all += far.length;
                near += far.filter((one) => one <= 16).length;
                nearest = Math.min(nearest, ...far);
                removeAll(room);
            }
            return { near, all, nearest };
        };
        const before = await count();
        // As the cave itself hangs them up
        const hooks = [...box(room, 5, 8).getBlockLocationIterator()].filter((one) => dimension.getBlock(one)?.isAir && OWN.includes(dimension.getBlock({ ...one, y: one.y + 1 })?.typeId ?? "")).slice(0, 4);
        for (const one of hooks) dimension.setBlockType(one, BERRIES[1]);
        await t.wait(10);
        const hanging = hooks.filter((one) => BERRIES.includes(dimension.getBlock(one)?.typeId ?? "")).length;
        const berries = await count();
        for (const one of hooks) dimension.setBlockType(one, "minecraft:air");
        dimension.setBlockType(spot, "minecraft:lantern");
        await t.wait(5);
        const after = await count();
        dimension.setBlockType(spot, "minecraft:air");
        t.log("before", before, "with", hanging, "glow berries", berries, "with a lantern", after);
        t.ok(before.near > 0, "nobody comes there at all");
        t.ok(hanging > 0 && berries.near > 0, "glow berries keep them away");
        t.equal(after.near, 0, "gremlins beside a lantern");
    });
}, { ticks: 4000, alone: true });

test("they come by themselves, and the game doesn't wait for them", async (t) => {
    await grow(t, 1);
    const [cave] = caves, player = t.player(0, 0, 0, { mode: GameMode.Creative }), rule = (on) => overworld().runCommand(`gamerule domobspawning ${on}`);
    t.cleanup.push(() => rule(false));
    await at(t, cave, async () => {
        player.teleport(cave.room, { dimension: overworld() });
        await t.wait(60);
        /** @type {number[]} */
        const ticks = [];
        let last = Date.now();
        const clock = system.runInterval(() => {
            ticks.push(Date.now() - last);
            last = Date.now();
        });
        t.cleanup.push(() => system.clearRun(clock));
        const measure = (what) => {
            const sorted = ticks.splice(0).sort((a, b) => a - b);
            t.log(what, sorted.length, "ticks, half of them within", sorted[sorted.length >> 1], "ms, 99 of 100 within", sorted[Math.floor(sorted.length * 0.99)], "ms, the longest", sorted.at(-1), "ms");
        };
        await t.wait(600);
        measure("without");
        rule(true);
        const gremlins = () => overworld().getEntities({ families: ["gremlin"], location: cave.room, maxDistance: 70 });
        await t.until(() => gremlins().length >= 4, 3000, "four gremlins");
        rule(false);
        measure("while they come");
        t.log(gremlins().map((one) => one.typeId.slice(Q.length)).join(" "));
        removeAll(cave.room);
    });
}, { ticks: 6000, alone: true });

restartTest("a purest iron gremlin with a name, and its cave, are still there after the world was closed", async (t) => {
    await grow(t, 1);
    const [cave] = caves, { room, size, middle } = cave, player = t.player(0, 0, 0, { mode: GameMode.Creative }), home = player.location;
    /** @type {any} */
    let floor;
    await at(t, cave, async (dimension) => {
        removeAll(room);
        floor = footing(dimension, cave);
        player.teleport(floor, { dimension });
        await t.wait(20);
        const named = dimension.spawnEntity(/** @type {any} */ (`${Q}purest_iron_gremlin`), { x: floor.x + 0.5, y: floor.y, z: floor.z + 0.5 }, { initialPersistence: false });
        const tag = new ItemStack("minecraft:name_tag");
        tag.nameTag = "Silver";
        t.hold(player, tag);
        await t.wait(3);
        player.lookAtEntity(named);
        player.interactWithEntity(named);
        await t.wait(3);
        t.equal(named.nameTag, "Silver", "its name");
        named.applyDamage(2);
        t.ok((await isIn(t, [floor]))[0], "the floor is no part of its cave");
        player.teleport(home);
        await t.wait(60);
        t.ok(named.isValid, "it is gone when nobody is there");
    });
    await t.together();
    return { room, size, middle, floor };
}, async (t, cave) => {
    const { room, floor } = cave, player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await at(t, cave, async (dimension) => {
        player.teleport(floor, { dimension });
        const silver = () => dimension.getEntities({ type: `${Q}purest_iron_gremlin`, location: room, maxDistance: 60 });
        await t.until(() => silver().length > 0, 600, "it comes back");
        const [named] = silver();
        t.equal(named.nameTag, "Silver", "its name");
        t.equal(t.health(named), 10, "its health");
        await t.until(() => dimension.containsBlock(box(floored(named.location), 2), { includeTypes: [GLOW] }, true), 100, "its light");
        t.equal((await isIn(t, [floor]))[0], true, "whether the cave is still known");
        t.near((await ask(t, "kinds", { at: floor, times: 3000 })).counts[PUREST] / 3000, 0.1, 0.025, "the share");
        named.remove();
    });
}, { ticks: 2400 });

/** All places on a floor in the middle of the land around a cave. @param {Blocks} land */
function floorsOf({ letters, wide, high, deep }) {
    const floors = [];
    for (let x = wide / 2 - 40; x < wide / 2 + 40; x++) for (let z = deep / 2 - 40; z < deep / 2 + 40; z++) {
        for (let i = (x * deep + z) * high + 1; i % high; i++) if (FREE.has(letters[i]) && !FREE.has(letters[i - 1])) floors.push(i);
    }
    return floors;
}

restartTest("all floors of a cave are known that was half done when the world was closed", async (t) => {
    const place = await nextPlace(t), { x, z } = place, dimension = overworld();
    // The land is there already, so that the cave starts at once
    await world.tickingAreaManager.createTickingArea("gremlins_restart", { dimension, from: { x: x - 96, y: 0, z: z - 96 }, to: { x: x + 95, y: 0, z: z + 95 } });
    await t.wait(400);
    const seed = findSeed(place), floors = floorsOf(await landAround(place, seed));
    await t.together();
    askFerrite(t, "visit", { place }).catch(() => undefined);
    // The world is closed when the first of it is there
    await t.until(() => dimension.containsBlock(new BlockVolume({ x: x - 48, y: -60, z: z - 48 }, { x: x + 48, y: 200, z: z + 48 }), { includeTypes: OWN }, true), 3000, "a cave");
    // As how far it is from one to the next, which is shorter
    return { place, seed, floors: floors.map((i, n) => i - (floors[n - 1] ?? 0)).join(" ") };
}, async (t, { place, seed, floors }) => {
    const recall = async () => (await askFerrite(t, "recall", { place })).cave, first = await recall();
    let cave = first, last = 0;
    for (let n = 0; n < 2400 && !cave?.room; n += 10) {
        await t.wait(10);
        cave = await recall();
    }
    t.ok(cave?.room, "the cave is never done");
    const old = new Set(floors.split(" ").map((step) => last += Number(step)));
    await at(t, cave, async () => {
        const land = await landAround(place, seed), own = new Set([..."FITBcq"].map((letter) => letter.charCodeAt(0)));
        const spots = (all) => all.map((i) => land.place(i)).map(([x, y, z]) => ({ x: x + land.from.x, y: y + land.from.y, z: z + land.from.z }));
        const all = floorsOf(land).filter((i) => own.has(land.letters[i - 1])), dug = all.filter((i) => !old.has(i)), others = all.filter((i) => old.has(i));
        const known = (await isIn(t, spots(dug))).filter(Boolean).length, wrong = (await isIn(t, spots(others))).filter(Boolean).length;
        t.log("when it was opened again:", first?.room ? "done" : first, "floors", dug.length, "known", known, "floors of normal caves", others.length, "known", wrong);
        t.ok(known > 0.95 * dug.length, `only ${known} of ${dug.length} floors are known`);
        t.ok(wrong < 0.02 * others.length + 1, `${wrong} of ${others.length} floors of normal caves are known`);
    });
}, { ticks: 6000 });
