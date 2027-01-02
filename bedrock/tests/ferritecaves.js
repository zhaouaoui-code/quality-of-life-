// What the tests of the ferrite caves below cherry groves and below pale gardens have in common.
import { BlockVolume, GameMode, system } from "@minecraft/server";
import { ask, Blocks, countGames, dump, examine, inBox, overworld, slowly, visit } from "./ferriteland.js";

/** No two caves are nearer to each other, and how much land there is around a cave of each size. As in scripts/ferrite/places.js and plan.js, and a little more. */
const APART = 160;
export const HALF = [64, 80, 96];
export const SEED = "quality_of_life:ferrite_cave_seed";
/** How far below the hidden block and above it the land is compared. */
const DOWN = 52, UP = 30;
/** Ticks until nothing changes any more in new land. */
const SETTLED = 100;
/** How many patches of ore there are at most in a cave of each size. Where there is little wall there can be fewer than wanted. */
const PATCHES = [5, 12, 20];

export const isCave = (what) => Boolean(what?.room);
export const recall = async (t, place) => (await ask(t, "recall", { place })).cave;
export const visited = async (t, place) => (await ask(t, "visit", { place })).cave;
/** The land around a cave, in whole chunks. */
export const around = ({ middle }) => ({ x: Math.round(middle.x / 16) * 16, z: Math.round(middle.z / 16) * 16 });
/** What is there now. @param {any} t @param {any} cave @param {Blocks} [before] the land as it was without the cave */
export const look = (t, cave, before) => visit(t, around(cave), HALF[cave.size], (dimension) => slowly(examine(dimension, around(cave), cave, HALF[cave.size], before)));
/** How deep below somebody the command says that a cave is. */
export const depthOf = async (t, cave, feet) => (await ask(t, "depth", { cave, feet })).depth;
export const findSeed = (place) => inBox({ ...place, y: -60 }, { ...place, y: 300 }, [SEED])[0];

/** All places for caves below one kind of land. @param {any} t @param {string} biome @param {number} far */
export async function findPlaces(t, biome, far) {
    const places = [], others = {};
    for (let first = 0, count = 1; first < count; first += 30) {
        const answer = await ask(t, "places", { from: { x: 0, z: 0 }, far, first });
        count = answer.count;
        for (const [x, z, other] of answer.places) {
            others[other] = (others[other] ?? 0) + 1;
            if (other === biome) places.push({ x, z });
        }
    }
    t.log("places within", far, others);
    return places;
}

/** Lets a cave grow, and looks at the land before and after it. All that time the land stays loaded: the game forgets new land where nothing has changed, and makes it a little different the next time.
 * @param {any} t @param {{x: number, z: number}} place @param {(seed: any) => void} [build] what to do before that */
export const grow = (t, place, build) => visit(t, place, 96, async (dimension) => {
    const seed = findSeed(place);
    if (!seed) return {};
    build?.(seed);
    // The game goes on with new land for a while
    await t.wait(SETTLED);
    const low = Math.max(-60, seed.y - DOWN), before = new Blocks({ x: place.x - 80, y: low, z: place.z - 80 }, { x: 160, y: seed.y + UP - low, z: 160 });
    await slowly(before.read(dimension));
    const start = system.currentTick, now = Date.now();
    let last = now, longest = 0;
    const clock = system.runInterval(() => {
        longest = Math.max(longest, Date.now() - last);
        last = Date.now();
    });
    t.cleanup.push(() => system.clearRun(clock));
    const cave = await visited(t, place), ticks = system.currentTick - start, time = `${ticks} ticks, ${Date.now() - now} ms, longest tick ${longest} ms`;
    system.clearRun(clock);
    return { cave, ticks, time, before: countGames(before), found: isCave(cave) ? await look(t, cave, before) : undefined };
});

const middleOf = (list) => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)];
const sum = (list) => list.reduce((all, n) => all + n, 0);
const add = (counts, more) => { for (const [key, n] of Object.entries(more)) counts[key] = (counts[key] ?? 0) + n; };

/** The biome above a cave. At the edge of a grove it may be that of a block nearby, because a cave only looks at every fourth one. */
const biomeThere = (dimension, { x, y, z }, wanted) => [0, -3, 3].some((a) => [0, -3, 3].some((c) => dimension.getBiome({ x: x + a, y: y + 1, z: z + c }).id === wanted)) ? wanted : dimension.getBiome({ x, y: y + 1, z }).id;

/** Lets caves grow, and looks at every block of them. They are also in `grown` then. @param {any} t @param {{biome: string, places: {x: number, z: number}[], shown: number, connected: number, grown: {place: {x: number, z: number}, cave: any}[]}} what */
export async function growCaves(t, { biome, places, shown, connected: enough, grown }) {
    t.hurry();
    const ticks = [], wrong = [], founds = [];
    for (const place of places) {
        const { cave, before, found: all, time, ticks: took } = await grow(t, place), name = `cave ${place.x} ${place.z}`;
        if (took) ticks.push(took);
        if (!all) {
            t.log(name, before ? "no cave" : "no hidden block", time);
            continue;
        }
        const { from, to, ...found } = all, [top, sunk, seed, depth] = await visit(t, around(cave), HALF[cave.size], async (dimension) => [biomeThere(dimension, cave.at, biome), dimension.getBiome(cave.room).id, findSeed(place), await depthOf(t, cave, cave.at)]);
        grown.push({ place, cave });
        founds.push({ cave, ...found });
        const { veins, ...others } = found;
        t.log(name, JSON.stringify(cave), time, JSON.stringify(others), "before it", before, "ores", veins.map(({ ore, count, seen, y }) => `${ore} ${seen}/${count} at ${y}`).join(", "), top, sunk);
        for (const [what, is] of /** @type {[string, boolean][]} */ ([
            ["stands in another biome", top !== biome], ["has thermite beside lava", found.besideLava > 0], ["burns", found.burning > 0], ["has its hidden block left", seed !== undefined],
            ["has rock that floats", found.loose > 0], ["has gravel on its floor", found.fallen > 0], ["ends at a chunk", found.border > 3.5], ["has too little iron ferrite", found.iron < 3], ["has too much iron ferrite", found.iron > 26], ["has ores in the ferrite", found.ores > 0 || veins.some((vein) => vein.isBare)],
            ["has no thermite", found.thermite < 4], ["has no iron ferrite in its walls", found.seen < 1], ["can't be walked through", found.walk.inside < 20], ["took away what the game built", found.gone > 0],
            ["has no glow berries", found.berries < 2], ["has other numbers of patches", found.patches.length < 2 || found.patches.length > PATCHES[cave.size]], ["has a patch without ore", found.empty > 0], ["hides an ore", veins.some((vein) => vein.seen < Math.min(2, vein.count))],
            [`is ${found.depth} blocks below the grass and not ${depth}`, !cave.sign && Math.abs(depth - found.depth) > 1],
        ])) if (is) wrong.push(`${name} ${what}`);
        if (grown.length > shown) continue;
        const title = ["cave", place.x, place.z, cave.size, cave.sign ?? "hidden", cave.at.x, cave.at.y, cave.at.z, cave.room.x, cave.room.y, cave.room.z].join("_"), chunk = (n) => Math.floor(n / 16) * 16;
        await visit(t, around(cave), HALF[cave.size], () => dump(t, title, { x: chunk(from.x - 8), y: Math.max(-60, from.y - 6), z: chunk(from.z - 8) }, { x: chunk(to.x + 8) + 15, y: Math.min(319, Math.max(to.y, cave.at.y) + 14), z: chunk(to.z + 8) + 15 }));
    }
    const nearest = Math.min(...grown.flatMap(({ cave: { middle: a } }, i) => grown.slice(i + 1).map(({ cave: { middle: b } }) => Math.hypot(a.x - b.x, a.z - b.z))));
    const connected = founds.filter(({ walk }) => walk.normal >= 5).length, blocks = sum(founds.map(({ ferrite }) => ferrite)), straight = sum(founds.map(({ ferrite, border }) => ferrite * border)) / blocks;
    t.log("caves", grown.length, "of", ticks.length, "hidden blocks in", places.length, "places, connected", connected, "nearest two", nearest, "edges of chunks", straight, "ticks", JSON.stringify(ticks));
    const signs = {}, near = {};
    for (const { cave, near: what } of founds) {
        add(signs, { [cave.sign ?? "hidden"]: 1 });
        add(near, Object.fromEntries(Object.keys(what).map((letter) => [letter, 1])));
    }
    t.log("signs", signs, "how many caves come near what the game built", near);
    for (const size of [0, 1, 2]) {
        const all = founds.filter(({ cave }) => cave.size === size), veins = all.flatMap((found) => found.veins), kinds = {};
        if (!all.length) continue;
        for (const { ore, count, seen } of veins) {
            const kind = kinds[ore] ??= { veins: 0, blocks: 0, seen: 0 };
            add(kind, { veins: 1, blocks: count, seen });
        }
        t.log("size", size, "caves", all.length, "across", JSON.stringify(all.map((found) => found.size.join("x"))), "iron ferrite", JSON.stringify(all.map(({ iron }) => iron)), "thermite", JSON.stringify(all.map(({ thermite }) => thermite)),
            "berries", JSON.stringify(all.map(({ berries }) => berries)), "patches", JSON.stringify(all.map(({ patches }) => patches.length)), "blocks of a patch", middleOf(all.flatMap(({ patches }) => patches)), "ores", JSON.stringify(kinds));
    }
    t.equal(wrong.join("; "), "", "what is wrong");
    t.ok(grown.length >= 0.7 * places.length, "too few caves");
    t.ok(straight < 1.3, "the ferrite ends at the edges of chunks too often");
    t.ok(nearest >= APART, `two caves are ${nearest} blocks apart`);
    t.ok(connected >= enough * grown.length, `only ${connected} have a way to other caves`);
}

/** All thermite above the ground at a spike. */
export const spikeAt = (at) => inBox({ x: at.x - 2, y: at.y, z: at.z - 2 }, { x: at.x + 2, y: at.y + 9, z: at.z + 2 }, ["quality_of_life:thermite"]).map(({ x, y, z }) => [x - at.x, y - at.y, z - at.z]);

/** The command, for two caves of every kind. @param {any} t @param {{place: {x: number, z: number}, cave: any}[]} grown */
export async function goThere(t, grown) {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    for (const sign of ["opening", "spike", undefined]) {
        for (const { cave, place } of grown.filter(({ cave }) => cave.sign === sign).slice(0, 2)) {
            player.teleport({ x: cave.at.x + 30, y: 200, z: cave.at.z + 30 }, { dimension: overworld() });
            await t.wait(10);
            const start = system.currentTick;
            player.runCommand(sign ? "ferritecave" : "quality_of_life:ferritecave");
            await t.until(() => Math.hypot(player.location.x - cave.at.x, player.location.z - cave.at.z) < 20 && player.location.y < 199, 600, `brought to ${place.x} ${place.z}`);
            const ticks = system.currentTick - start;
            await t.wait(25);
            const { x, y, z } = player.location, feet = { x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) };
            const column = [-1, 0, 1].map((up) => overworld().getBlock({ ...feet, y: feet.y + up })?.typeId ?? "nothing"), away = Math.hypot(cave.at.x + 0.5 - x, cave.at.z + 0.5 - z);
            const yaw = Math.atan2(x - cave.at.x - 0.5, cave.at.z + 0.5 - z) * 180 / Math.PI, aside = ((player.getRotation().y - yaw) % 360 + 540) % 360 - 180;
            t.log(sign ?? "hidden", "after", ticks, "ticks", away, "blocks away, looks aside by", aside, "stands on", column.join());
            t.ok(!/air|water|leaves|log/.test(column[0]) && !/water|leaves|log/.test(column[1]) && /air|tall_grass/.test(column[2]), `where the player stands: ${column.join()}`);
            t.ok(overworld().getTopmostBlock(feet, feet.y + 40)?.y === feet.y - 1 || /leaves|log|hanging|resin/.test(overworld().getTopmostBlock(feet)?.typeId ?? ""), "the player stands below something");
            if (sign) {
                t.ok(away >= 4 && away <= 13, `${away} blocks away from the ${sign}`);
                t.near(aside, 0, 15, "the way the player looks");
                if (sign === "opening") continue;
                // Simulated players only turn to the side when they are teleported, they never look up or down
                const eyes = player.getHeadLocation(), spike = spikeAt(cave.at).sort((a, b) => b[1] - a[1]);
                const isSeen = (type) => type === "quality_of_life:thermite";
                // The way to the middle of a block can run exactly along the edge of a tree, and then he sees half of it
                const firstSeen = (includePassableBlocks) => spike.map(([x, y, z]) => {
                    const firsts = [0.5, 0.2, 0.8].map((aside) => overworld().getBlockFromRay(eyes, { x: cave.at.x + x + aside - eyes.x, y: cave.at.y + y + 0.5 - eyes.y, z: cave.at.z + z + aside - eyes.z }, { maxDistance: 60, includePassableBlocks })?.block.typeId);
                    return firsts.find(isSeen) ?? firsts[0];
                });
                const seen = { solid: firstSeen(false), any: firstSeen(true) };
                t.log("the spike", spike.join(" | "), "what is seen first on the way to each of its blocks", seen);
                t.ok(isSeen(seen.solid[0]), `the tip of the spike is behind ${seen.solid[0]}`);
                t.ok(seen.any.some(isSeen), `the spike is behind ${seen.any.join()}`);
                continue;
            }
            t.ok(away < 8, `${away} blocks away from where the cave is`);
            // Another cave right below the grass is not the one that the chat speaks of
            const before = await depthOf(t, cave, feet);
            overworld().fillBlocks(new BlockVolume({ x: cave.at.x - 3, y: cave.at.y - 5, z: cave.at.z - 3 }, { x: cave.at.x + 3, y: cave.at.y - 3, z: cave.at.z + 3 }), "minecraft:air");
            const after = await depthOf(t, cave, feet);
            t.log("so deep below", before, "and with a hole below the grass", after);
            t.ok(before > 5, `only ${before} blocks deep`);
            t.equal(after, before, "how deep it is with a hole below the grass");
        }
    }
}
