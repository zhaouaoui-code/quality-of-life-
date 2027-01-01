// Gremlins in real ferrite caves, which the game and the scripts of the add-on made in a normal world.
// world: normal
import { BlockVolume, GameMode, ItemStack, system } from "@minecraft/server";
import { ask as askFerrite, inBox, overworld, visit } from "./ferriteland.js";
import { ask } from "./gremlintools.js";
import { restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
const PUREST = "purest_iron";
/** In how many caves below each kind of land it looks, and how often up to eight gremlins come in each of them. */
const CAVES = { "minecraft:cherry_grove": 11, "minecraft:pale_garden": 2 }, FAR = 12000, ROUNDS = 45;
/** How much land there is around a cave of each size. As in scripts/ferrite/plan.js, and a little more. */
const HALF = [64, 80, 96];
const OWN = [`${Q}ferrite`, `${Q}iron_ferrite`, `${Q}thermite`];
const BERRIES = ["minecraft:cave_vines_body_with_berries", "minecraft:cave_vines_head_with_berries"];

/** @type {any[]} */
const caves = [];
/** @type {{x: number, z: number, biome: string}[]} */
const places = [];
const around = ({ middle }) => ({ x: Math.round(middle.x / 16) * 16, z: Math.round(middle.z / 16) * 16 });
/** Does something while the land of a cave is there. */
const at = (t, cave, look) => visit(t, around(cave), HALF[cave.size], look);
const floored = ({ x, y, z }) => ({ x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) });
const box = ({ x, y, z }, far, high = far) => new BlockVolume({ x: x - far, y: Math.max(-64, y - high), z: z - far }, { x: x + far, y: Math.min(319, y + high), z: z + far });
const removeAll = (center) => overworld().getEntities({ families: ["shining"], location: center, maxDistance: 120 }).forEach((e) => e.remove());
const kindOf = (type) => type.slice(Q.length, -"_gremlin".length);
const isIn = async (t, all) => (await ask(t, "inside", { places: all.map(({ x, y, z }) => [x, y, z]) })).inside;
const add = (counts, kind, n = 1) => { counts[kind] = (counts[kind] ?? 0) + n; };
/** All glow berries around the biggest room of a cave. */
const berriesAround = ({ room: { x, y, z } }) => [-64, -32, 0, 32].flatMap((a) => [-64, -32, 0, 32].flatMap((c) => inBox({ x: x + a, y: y - 32, z: z + c }, { x: x + a + 31, y: y + 32, z: z + c + 31 }, BERRIES)));
const sum = (counts) => Object.values(counts).reduce((a, b) => a + b, 0);

/** Lets the next caves below such land grow. */
async function grow(t, count, biome = "minecraft:cherry_grove") {
    if (!places.length) for (let first = 0, all = 1; first < all; first += 30) {
        const answer = await askFerrite(t, "places", { from: { x: 0, z: 0 }, far: FAR, first });
        all = answer.count;
        places.push(...answer.places.map(([x, z, biome]) => ({ x, z, biome })));
    }
    const isThere = (one) => one.biome === biome;
    while (caves.filter(isThere).length < count && places.some(isThere)) {
        const [place] = places.splice(places.findIndex(isThere), 1), { cave } = await askFerrite(t, "visit", { place });
        if (cave?.room) caves.push({ ...cave, biome, place });
    }
}

test("one of ten in ferrite caves is of purest iron, and nobody else's share changes", async (t) => {
    for (const [biome, count] of Object.entries(CAVES)) await grow(t, count, biome);
    /** Who came in ferrite caves and in the other caves around them, for every 16 blocks of height. @type {Record<string, Record<string, number>>[]} */
    const [inside, outside, pale] = [{}, {}, {}];
    const wrong = [], grounds = {}, each = [];
    let time = 0, calls = 0, nearBerries = 0, jocks = 0, tops = {};
    for (const cave of caves) await at(t, cave, async (dimension) => {
        const berries = berriesAround(cave), counts = { below: cave.biome.slice(10), in: 0, purest: 0, out: 0, berries: berries.length };
        for (const one of berries.slice(0, 3)) if ((await ask(t, "light", { at: { ...one, y: one.y - 1 } })).isLight) wrong.push(`glow berries at ${JSON.stringify(one)} count as a light that somebody placed`);
        for (let round = 0; round < ROUNDS; round++) {
            const { made, time: took } = await ask(t, "near", { at: cave.room, times: 8 });
            time += took;
            calls += 8;
            const spots = made.map((one) => floored(one.at)), are = await isIn(t, spots);
            made.forEach(({ type }, i) => {
                const spot = spots[i], kind = kindOf(type), ground = dimension.getBlock({ ...spot, y: spot.y - 1 }).typeId, isOwn = dimension.containsBlock(box(spot, 3), { includeTypes: OWN }, true);
                const all = cave.biome === "minecraft:pale_garden" ? pale[are[i] ? "inside" : "outside"] ??= {} : are[i] ? inside : outside, band = Math.floor(spot.y / 16);
                add(all[band] ??= {}, kind);
                add(counts, are[i] ? "in" : "out");
                if (are[i]) add(grounds, ground);
                if (are[i] && berries.some((one) => Math.hypot(one.x - spot.x, one.y - spot.y, one.z - spot.z) < 16)) nearBerries++;
                if (kind === PUREST) counts.purest++;
                if (kind === PUREST && !are[i]) wrong.push(`one of purest iron outside at ${JSON.stringify(spot)}`);
                if (are[i] && !isOwn) wrong.push(`${kind} without any ferrite around it at ${JSON.stringify(spot)} on ${ground}`);
                if ((dimension.getTopmostBlock(spot)?.y ?? 0) < spot.y) wrong.push(`${kind} on top of the land at ${JSON.stringify(spot)}`);
            });
            removeAll(cave.room);
        }
        const { made: big } = await ask(t, "jock", { at: cave.room, times: 2 });
        jocks += big.length;
        if (big.some(({ type }) => type !== `${Q}ore_jock`) || big.length > 1) wrong.push("other jocks");
        removeAll(cave.room);
        for (const { type } of (await ask(t, "crowd", { at: cave.at, times: 10 })).made) add(tops, kindOf(type));
        removeAll(cave.at);
        each.push(counts);
    });
    for (const [name, all] of /** @type {[string, any][]} */ ([["in ferrite caves", inside], ["in other caves", outside]])) for (const band of Object.keys(all).sort((a, b) => Number(a) - Number(b))) t.log(name, "from", Number(band) * 16, all[band]);
    t.log("caves", JSON.stringify(each), "below pale gardens", pale, "ground", grounds, "jocks", jocks, "on top", tops, "beside glow berries", nearBerries, "milliseconds for each", time / calls);
    const all = each.reduce((n, one) => n + one.in, 0), purest = each.reduce((n, one) => n + one.purest, 0), below = each.filter((one) => one.below === "pale_garden");
    t.log("of", all, "in ferrite caves", purest, "are of purest iron:", purest / all, "other caves", each.reduce((n, one) => n + one.out, 0));
    t.equal(wrong.slice(0, 10).join("; "), "", "what is wrong");
    t.ok(all >= 1000 && each.every((one) => one.in > 0), "too few to say something");
    t.near(purest / all, 0.1, 4 * Math.sqrt(0.09 / all), "the share of purest iron");
    t.ok(Object.keys(tops).every((kind) => kind === "coal" || kind === "emerald"), "others on top of the land");
    t.ok(nearBerries > 0, "glow berries keep them away");
    t.ok(below.length > 0 && below.reduce((n, one) => n + one.purest, 0) > 0, "no purest iron below pale gardens");
    // The others are as common as in any cave of this height
    for (const [name, all] of /** @type {[string, any][]} */ ([["in ferrite caves", inside], ["in other caves", outside]])) for (const [band, { [PUREST]: _, ...counts }] of Object.entries(all)) {
        const n = sum(counts);
        if (n < 60) continue;
        const { counts: usual } = await ask(t, "pick", { times: 20000, y: Number(band) * 16 + 8, where: "caves", homes: ["mountain"] });
        for (const kind of new Set([...Object.keys(usual), ...Object.keys(counts)])) {
            const expected = (usual[kind] ?? 0) / 20000 * n;
            t.near(counts[kind] ?? 0, expected, 4.5 * Math.sqrt(expected) + 0.06 * n + 1, `${kind} ${name} from ${Number(band) * 16}`);
        }
    }
}, { ticks: 20 * 60 * 15, alone: true });

test("rooms that somebody built around a ferrite cave are no ferrite caves", async (t) => {
    await grow(t, 2);
    for (const cave of caves.slice(0, 4)) await at(t, cave, async (dimension) => {
        const { room } = cave, kinds = async (spot) => (await ask(t, "kinds", { at: spot, times: 3000 })).counts;
        t.near((await kinds(room))[PUREST] / 3000, 0.1, 0.025, "the share in the cave itself");
        const build = (/** @type {any} */ { x, y, z }, type) => {
            dimension.fillBlocks(new BlockVolume({ x: x - 7, y: y - 1, z: z - 7 }, { x: x + 7, y: y + 4, z: z + 7 }), type);
            dimension.fillBlocks(new BlockVolume({ x: x - 6, y, z: z - 6 }, { x: x + 6, y: y + 3, z: z + 6 }), "minecraft:air");
        };
        /** All places on the floor of such a room. */
        const spots = ({ x, y, z }, far = 6) => [...new BlockVolume({ x: x - far, y, z: z - far }, { x: x + far, y, z: z + far }).getBlockLocationIterator()].filter((spot) => (spot.x - x) % 3 === 0 && (spot.z - z) % 3 === 0);
        // A house on top of the land, right above the cave
        let top = -64;
        for (let a = -7; a <= 7; a++) for (let c = -7; c <= 7; c++) top = Math.max(top, dimension.getTopmostBlock({ x: room.x + a, z: room.z + c })?.y ?? -64);
        const house = { x: room.x, y: top + 1, z: room.z };
        // A room in the rock beside it, as near as there is place for one
        let cellar;
        const near = [-32, -24, -16, 0, 16, 24, 32].flatMap((a) => [-32, -24, -16, 0, 16, 24, 32].flatMap((c) => [-8, 0, 8].map((up) => ({ x: room.x + a, y: room.y + up, z: room.z + c })))).sort((a, b) => Math.hypot(a.x - room.x, a.z - room.z) - Math.hypot(b.x - room.x, b.z - room.z));
        for (const spot of near) {
            const inside = [...await isIn(t, spots(spot)), ...await isIn(t, spots({ ...spot, y: spot.y + 3 }))];
            if (inside.every((is) => !is) && spot.y + 8 < Math.min(...[[-7, -7], [7, -7], [-7, 7], [7, 7], [0, 0]].map(([a, c]) => dimension.getTopmostBlock({ x: spot.x + a, z: spot.z + c })?.y ?? -64))) {
                cellar = spot;
                break;
            }
        }
        t.log(cave.place, "house", house, "cellar", cellar);
        for (const [name, place] of [["house", house], ["cellar", cellar]]) {
            if (!place) continue;
            for (const type of [`${Q}ferrite`, "minecraft:cobblestone"]) {
                build(place, type);
                await t.wait(5);
                const all = spots(place, 5);
                t.ok((await isIn(t, all)).every((is) => !is), `a ${name} of ${type} is a ferrite cave`);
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
                t.log(name, type, "gremlins in it", here);
            }
        }
    });
}, { ticks: 20 * 60 * 6, alone: true });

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
    const [cave] = caves, { room } = cave, player = t.player(0, 0, 0, { mode: GameMode.Creative }), home = player.location;
    await at(t, cave, async (dimension) => {
        removeAll(room);
        player.teleport(room, { dimension });
        await t.wait(20);
        const named = dimension.spawnEntity(/** @type {any} */ (`${Q}purest_iron_gremlin`), { x: room.x + 0.5, y: room.y, z: room.z + 0.5 }, { initialPersistence: false });
        const tag = new ItemStack("minecraft:name_tag");
        tag.nameTag = "Silver";
        t.hold(player, tag);
        await t.wait(3);
        player.lookAtEntity(named);
        player.interactWithEntity(named);
        await t.wait(3);
        t.equal(named.nameTag, "Silver", "its name");
        named.applyDamage(2);
        t.ok((await isIn(t, [room]))[0], "the room is no part of its cave");
        player.teleport(home);
        await t.wait(60);
        t.ok(named.isValid, "it is gone when nobody is there");
    });
    await t.together();
    return cave;
}, async (t, cave) => {
    const { room } = cave, player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await at(t, cave, async (dimension) => {
        player.teleport(room, { dimension });
        const silver = () => dimension.getEntities({ type: `${Q}purest_iron_gremlin`, location: room, maxDistance: 60 });
        await t.until(() => silver().length > 0, 600, "it comes back");
        const [named] = silver();
        t.equal(named.nameTag, "Silver", "its name");
        t.equal(t.health(named), 10, "its health");
        await t.until(() => dimension.containsBlock(box(floored(named.location), 2), { includeTypes: [`${Q}gremlin_glow`] }, true), 100, "its light");
        t.equal((await isIn(t, [room]))[0], true, "whether the cave is still known");
        t.near((await ask(t, "kinds", { at: room, times: 3000 })).counts[PUREST] / 3000, 0.1, 0.025, "the share");
        named.remove();
    });
}, { ticks: 2400 });
