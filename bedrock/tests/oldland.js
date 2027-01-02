// Real land that was made with the release that players have. What is there has to stay as it is, and new things only come into land that nobody has seen yet.
// tools/oldworld.py compares all blocks of the old land before and after, out of the files of the world.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// world: normal
// seed: 4242
import { BlockVolume, GameMode, ItemStack, world } from "@minecraft/server";
import { restartTest } from "./harness.js";

const Q = "quality_of_life:";
/** How wide each piece of old land is, in blocks, if it doesn't say anything else. */
const WIDE = 160;
/** The corner of each piece, and what would stand there or beside it in a new world. */
const LANDS = {
    "a village": { x: 256, z: 1248 },
    "the edge of a big ferrite cave": { x: 464, z: 3280 },
    "a cherry grove with a cave": { x: -1936, z: 560 },
    "the edge of a cafe in a savanna": { x: 1344, z: -1040 },
    "the edge of a Colory": { x: 400, z: 160 },
    "a mushroom hut": { x: 4240, z: 10480 },
    // The chunk from which the game turns a building is the first one of the old land here, and the first one of the new land there
    "old land to the east of a cafe": { x: 1392, z: -1136, wide: 64 },
    "new land to the south of a cafe": { x: 1376, z: -1936, wide: 64 },
};
/** The game only saves a chunk once something has changed in it, and makes all others again. So land where somebody has only looked around is new as well, and that is this piece. */
const UNTOUCHED = "the edge of a cafe in a savanna";
const middle = ({ x, z, wide = WIDE }) => ({ x: x + wide / 2, z: z + wide / 2 });
const isOld = ({ x, z }) => Object.entries(LANDS).some(([name, land]) => name !== UNTOUCHED && x >= land.x && x < land.x + (land.wide ?? WIDE) && z >= land.z && z < land.z + (land.wide ?? WIDE));
/** The corner of each chunk of a piece. */
const chunksOf = ({ x, z, wide = WIDE }) => Array.from({ length: (wide / 16) ** 2 }, (_, i) => ({ x: x + (i % (wide / 16)) * 16, z: z + Math.floor(i / (wide / 16)) * 16 }));
const overworld = () => world.getDimension("overworld");

/** Keeps all old land loaded. */
async function load(t) {
    Object.values(LANDS).forEach(({ x, z, wide = WIDE }, i) => overworld().runCommand(`tickingarea add ${x} 0 ${z} ${x + wide - 1} 0 ${z + wide - 1} old${i} true`));
    const chunks = Object.values(LANDS).flatMap(chunksOf);
    await t.until(() => chunks.every(({ x, z }) => overworld().isChunkLoaded({ x, y: 64, z })), 6000, "the land is there");
    t.log(chunks.length, "chunks are loaded");
}
const letGo = () => Object.keys(LANDS).forEach((_, i) => overworld().runCommand(`tickingarea remove old${i}`));

/** The blocks of some types around a place, as far as land is loaded there. */
function blocksAround({ x, y, z }, far, types, low = -60, high = 200) {
    const found = [];
    for (let a = x - far; a < x + far; a += 32) for (let c = z - far; c < z + far; c += 32) {
        if (![0, 31].every((i) => [0, 31].every((k) => overworld().isChunkLoaded({ x: a + i, y: 64, z: c + k })))) continue;
        for (let from = low; from < high; from += 64) found.push(...overworld().getBlocks(new BlockVolume({ x: a, y: from, z: c }, { x: a + 31, y: Math.min(from + 63, high), z: c + 31 }), { includeTypes: types }, true).getBlockLocationIterator());
    }
    return found;
}

/** One player in the middle of each piece. */
function visit(t) {
    const players = {};
    for (const [name, land] of Object.entries(LANDS)) {
        players[name] = t.player(0, 0, 0, { mode: GameMode.Creative, name: `old ${Object.keys(players).length}` });
        players[name].teleport(stand({ x: middle(land).x + 0.5, z: middle(land).z + 0.5 }), { dimension: overworld() });
    }
    return players;
}

/** What each command leads to. */
const WAYS = {
    cafe: { from: "the edge of a cafe in a savanna", types: [`${Q}coffee_planks`], far: 32 },
    ferritecave: { from: "a cherry grove with a cave", types: [`${Q}ferrite`, `${Q}thermite`], far: 96 },
    cornmaze: { from: "a village", types: [`${Q}corn_stalks`, `${Q}corn_crop`], far: 64 },
    colory: { from: "the edge of a Colory", types: ["minecraft:smooth_basalt"], far: 32 },
    mushroom_hut: { from: "a mushroom hut", types: ["minecraft:mushroom_stem"], far: 32 },
};
/** Somebody has left a block deep in the ground of each chunk. */
const MARK = "minecraft:glass", TOUCHED = Object.entries(LANDS).filter(([name]) => name !== UNTOUCHED).map(([, land]) => land);
const MARKS = TOUCHED.flatMap(chunksOf).map(({ x, z }) => ({ x: x + 8, y: -58, z: z + 8 }));
/** And a chest in each piece, which tools/land.py looks into. */
const CHESTS = TOUCHED.map(({ x, z }) => ({ x: x + 9, y: -58, z: z + 8 })), THINGS = [["minecraft:diamond", 5], [`${Q}obsidian_shuriken`, 7], [`${Q}thors_hammer`, 1], ["minecraft:bread", 64]];
/** What a whole cafe has. */
const CAFE = { coffee_planks: 79, coffee_slab: 63, coffee_door: 2, french_press: 1, barista: 1 };
/** How much of a cafe is around a place. */
async function cafeAround(t, { x, z }) {
    const far = 32;
    overworld().runCommand(`tickingarea add ${x - far} 0 ${z - far} ${x + far} 0 ${z + far} look true`);
    await t.until(() => [-far, 0, far - 1].every((a) => [-far, 0, far - 1].every((c) => overworld().isChunkLoaded({ x: x + a, y: 64, z: z + c }))), 1200, "the land of the cafe is there");
    // The barista comes a second later
    await t.wait(100);
    const y = overworld().getTopmostBlock({ x, z })?.y ?? 70, there = {};
    for (const [name, whole] of Object.entries(CAFE)) {
        const places = name === "barista" ? overworld().getEntities({ type: Q + name, location: { x, y, z }, maxDistance: 40 }).map((one) => one.location) : blocksAround({ x, y, z }, far, [Q + name], y - 32, y + 32);
        there[name] = `${places.length} of ${whole}`;
        if (places.length && places.length < whole) t.log("a part of a cafe:", name, places.slice(0, 12).map((one) => Object.values(one).join(" ")));
    }
    overworld().runCommand("tickingarea remove look");
    const counts = Object.values(there).map(parseFloat);
    return { ...there, isWhole: counts.join() === Object.values(CAFE).join(), isNone: counts.every((count) => !count) };
}
const stand = (place) => ({ ...place, y: (overworld().getTopmostBlock(place)?.y ?? 200) + 1 });

restartTest("old land and new land", async (t) => {
    await load(t);
    // The game puts trees, ores and caves into it a little later
    visit(t);
    await t.wait(3000);
    const ours = blocksAround({ ...middle(LANDS["a mushroom hut"]), y: 0 }, 80, ["minecraft:mushroom_stem"], 50, 120);
    t.log("blocks of the hut", ours.length);
    for (const place of MARKS) overworld().setBlockType(place, MARK);
    for (const place of CHESTS) {
        overworld().setBlockType(place, "minecraft:chest");
        THINGS.forEach(([type, amount], slot) => overworld().getBlock(place).getComponent("minecraft:inventory").container.setItem(slot, new ItemStack(type, amount)));
    }
    await t.wait(20);
    letGo();
    return {};
}, async (t) => {
    await load(t);
    const players = visit(t);
    await t.wait(t.round === 1 ? 3600 : 600);
    for (const [name, land] of Object.entries(LANDS)) {
        const counts = {};
        for (const type of ["ferrite", "iron_ferrite", "thermite", "coffee_log", "coffee_planks", "coffee_slab", "corn_stalks", "corn_crop"]) {
            let all = [];
            try { all = blocksAround({ ...middle(land), y: 0 }, 160, [Q + type]); } catch (error) { t.log(type, String(error)); }
            if (all.length) counts[type] = { old: all.filter(isOld).length, new: all.filter((place) => !isOld(place)).length, first: all.find(isOld) };
        }
        t.log(name, counts);
    }
    t.equal(MARKS.filter((place) => overworld().getBlock(place)?.typeId !== MARK).length, 0, "blocks that somebody left and that are gone");
    const wrong = [];
    // A cafe stands there whole or not at all
    for (const [name, place] of Object.entries({ "beside old land": { x: 1389, z: -1099 }, "in old land": { x: 1411, z: -1877 }, "where somebody looked around": { x: 1347, z: -949 } })) {
        const there = await cafeAround(t, place);
        t.log("a cafe", name, there);
        if (!there.isWhole && !there.isNone) wrong.push(`a part of a cafe ${name}`);
    }
    for (const [command, { from, types, far }] of Object.entries(WAYS)) {
        const player = players[from], start = player.location, land = LANDS[from];
        player.runCommand(`${Q}${command}`);
        for (let i = 0; i < 2400 && Math.hypot(player.location.x - start.x, player.location.z - start.z) < 8; i++) await t.wait(1);
        await t.wait(20);
        const { x, y, z } = player.location, here = { x: Math.floor(x), y: Math.floor(y), z: Math.floor(z) };
        const known = types.filter((type) => { try { overworld().getBlocks(new BlockVolume(here, here), { includeTypes: [type] }); return true; } catch { return false; } });
        const found = blocksAround(here, far, known, Math.max(here.y - 64, -60), here.y + 32).length;
        t.log(command, "leads to", here, "which is", Math.round(Math.hypot(x - middle(land).x, z - middle(land).z)), "blocks away, in old land", isOld(here), "blocks there", found);
        if (command === "cafe") {
            const there = await cafeAround(t, here);
            t.log("the cafe there", there);
            if (!there.isWhole) wrong.push("cafe leads to a part of one");
        }
        if (!found || (Math.hypot(x - start.x, z - start.z) < 8 && command !== "mushroom_hut")) wrong.push(command);
        if (isOld(here) && command !== "mushroom_hut") wrong.push(`${command} leads into old land`);
    }
    t.equal(wrong.join(), "", "what is not as it should be");
    letGo();
    return {};
}, { times: 2, ticks: 16000 });
