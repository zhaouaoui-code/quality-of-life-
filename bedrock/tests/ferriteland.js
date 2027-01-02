// For the tests of the ferrite caves: a way to look at a piece of the world, and to write it into the log, so that it can be drawn.
import { BlockVolume, system, world } from "@minecraft/server";

export const overworld = () => world.getDimension("overworld");

let visits = 0;
/** Looks at a place while its land is there. */
export async function visit(t, { x, z }, far, look) {
    const areas = world.tickingAreaManager, dimension = overworld(), chunks = [];
    for (let a = x - far; a < x + far; a += 16) for (let c = z - far; c < z + far; c += 16) chunks.push({ x: a, y: 80, z: c });
    const isThere = () => chunks.every((chunk) => dimension.isChunkLoaded(chunk));
    for (let n = 0; n < 6; n++) {
        const name = `ferrite_test_${visits++}`;
        areas.createTickingArea(name, { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far - 1, y: 80, z: z + far - 1 } }).catch(() => undefined);
        try {
            for (let i = 0; i < 300 && !isThere(); i += 5) await t.wait(5);
            if (isThere()) return await look(dimension);
        } finally {
            areas.removeTickingArea(name);
            await t.wait(10);
        }
    }
    throw new Error(`the land at ${x} ${z} never comes`);
}
export const listed = (volume) => [...volume.getBlockLocationIterator()];
export const inBox = (a, b, types) => listed(overworld().getBlocks(new BlockVolume(a, b), { includeTypes: types }, true));

let asked = 0;
/** @type {Map<number, any>} */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:ferrite_answer") return;
    const answer = JSON.parse(message);
    answers.set(answer.number, answer);
}, { namespaces: ["quality_of_life"] });
/** Asks the add-on something, see scripts/ferrite/hooks.js. @param {any} t @param {string} what @param {object} question */
export async function ask(t, what, question) {
    const number = ++asked;
    system.sendScriptEvent("quality_of_life:ferrite_ask", JSON.stringify({ number, what, ...question }));
    await t.until(() => answers.has(number), 6000, `an answer to ${what}`);
    const answer = answers.get(number);
    if (answer.error) throw new Error(`${what}: ${answer.error}`);
    return answer;
}

/** Does a long job a little in every tick. */
export async function slowly(job) {
    for (;;) {
        const end = Date.now() + 25;
        do {
            const { done, value } = job.next();
            if (done) return value;
        } while (Date.now() < end);
        await system.waitTicks(1);
    }
}

const ORES = { C: "coal", U: "copper", N: "iron", A: "gold", R: "redstone", Z: "lapis", X: "diamond", E: "emerald" };
/** What is drawn in the same way, each with a letter. */
const KINDS = {
    a: ["air"], w: ["water", "flowing_water"], l: ["lava", "flowing_lava"], g: ["grass_block"], d: ["dirt", "coarse_dirt", "dirt_with_roots", "podzol"],
    k: ["cherry_log", "oak_log", "birch_log", "spruce_log", "pale_oak_log", "dark_oak_log", "creaking_heart"], p: ["cherry_leaves"], y: ["pale_oak_leaves"], o: ["oak_leaves", "birch_leaves", "spruce_leaves", "dark_oak_leaves"],
    F: ["quality_of_life:ferrite"], I: ["quality_of_life:iron_ferrite"], T: ["quality_of_life:thermite"], B: ["quality_of_life:burning_thermite"], m: ["moss_block"], v: ["cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries"],
    S: ["quality_of_life:ferrite_cave_seed"],
    f: ["short_grass", "tall_grass", "dandelion", "poppy", "fern", "leaf_litter", "open_eyeblossom", "closed_eyeblossom", "wildflowers", "bush", "moss_carpet"], e: ["pink_petals"],
    n: ["pale_moss_block"], u: ["pale_moss_carpet"], h: ["pale_hanging_moss", "resin_clump"],
    i: ["pointed_dripstone", "glow_lichen", "hanging_roots", "azalea", "flowering_azalea", "big_dripleaf", "small_dripleaf_block", "spore_blossom", "sculk_vein", "sculk_sensor", "sculk_shrieker"],
    // What caves of the game are made of: geodes, dripstone, clay, sculk, mineshafts and monster rooms
    G: ["calcite", "smooth_basalt", "amethyst_block", "budding_amethyst", "amethyst_cluster", "small_amethyst_bud", "medium_amethyst_bud", "large_amethyst_bud"], D: ["dripstone_block"], J: ["clay"], K: ["sculk", "sculk_catalyst"],
    P: ["oak_planks", "dark_oak_planks", "oak_fence", "dark_oak_fence", "web", "iron_chain"], r: ["rail", "golden_rail", "detector_rail", "activator_rail", "torch"], M: ["mob_spawner", "chest"],
    c: ["cobblestone", "cobbled_deepslate"], q: ["mossy_cobblestone"],
    s: ["stone", "deepslate", "granite", "diorite", "andesite", "tuff", "gravel", "bedrock", "infested_stone", "infested_deepslate", "sand", "sandstone", "snow", "snow_layer", "raw_iron_block", "raw_copper_block"],
    ...Object.fromEntries(Object.entries(ORES).map(([letter, ore]) => [letter, [`${ore}_ore`, `deepslate_${ore}_ore`]])),
};
/** @type {[string, string[]][]} */
const types = Object.entries(KINDS).map(([letter, names]) => [letter, names.map((name) => (name.includes(":") ? name : `minecraft:${name}`))]);
const WORDS = 900;

/** All blocks in a box of whole chunks, as letters. Those above each other are beside each other. */
export class Blocks {
    constructor(from, size) {
        this.from = from;
        this.wide = size.x;
        this.high = size.y;
        this.deep = size.z;
        this.letters = new Uint8Array(size.x * size.y * size.z).fill(code("x"));
        this.steps = [-this.deep * this.high, this.deep * this.high, -this.high, this.high, -1, 1];
    }

    at(x, y, z) {
        return (x * this.deep + z) * this.high + y;
    }

    place(i) {
        const y = i % this.high, column = (i - y) / this.high, z = column % this.deep;
        return [(column - z) / this.deep, y, z];
    }

    has(x, y, z) {
        return x >= 0 && y >= 0 && z >= 0 && x < this.wide && y < this.high && z < this.deep;
    }

    isEdge(i) {
        const [x, y, z] = this.place(i);
        return x === 0 || y === 0 || z === 0 || x === this.wide - 1 || y === this.high - 1 || z === this.deep - 1;
    }

    * read(dimension) {
        const { from, letters } = this;
        for (let x = 0; x < this.wide; x += 16) for (let z = 0; z < this.deep; z += 16) {
            for (let low = from.y; low < from.y + this.high; low = Math.floor(low / 16) * 16 + 16) {
                const box = new BlockVolume({ x: from.x + x, y: low, z: from.z + z }, { x: from.x + x + 15, y: Math.min(from.y + this.high, Math.floor(low / 16) * 16 + 16) - 1, z: from.z + z + 15 });
                // The game lists no air where there is nothing else
                if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) {
                    for (let a = x; a < x + 16; a++) for (let c = z; c < z + 16; c++) letters.fill(code("a"), this.at(a, low - from.y, c), this.at(a, box.to.y - from.y, c) + 1);
                    continue;
                }
                for (const [letter, names] of types) {
                    if (!dimension.containsBlock(box, { includeTypes: names }, true)) continue;
                    for (const at of dimension.getBlocks(box, { includeTypes: names }, true).getBlockLocationIterator()) letters[this.at(at.x - from.x, at.y - from.y, at.z - from.z)] = code(letter);
                }
                yield;
            }
        }
        return this;
    }
}
const code = (letter) => letter.charCodeAt(0);
const marked = (letters) => {
    const is = new Uint8Array(128);
    for (const letter of letters) is[code(letter)] = 1;
    return is;
};
const ALL_ORES = Object.keys(ORES).join("");
const OWN = marked("FITB"), ORE = marked(ALL_ORES), COBBLE = marked("cq"), ROCK = marked(`sgdmnGDJKcqFITB${ALL_ORES}`), FREE = marked("avfeurw"), SOLID = marked(`sgdmnGDJKcqPFITBkxw${ALL_ORES}`);
/** What the game puts into caves, and where the walls of them have it. All of it has to stay. */
const GAMES = marked("iGDJKPrMcqhv");

/** How much there is of everything that the game put into the caves of a piece of land. @param {Blocks} land */
export function countGames(land) {
    const counts = {};
    for (const letter of land.letters) if (GAMES[letter]) counts[String.fromCharCode(letter)] = (counts[String.fromCharCode(letter)] ?? 0) + 1;
    return counts;
}

/** Looks at the land around a cave block by block: what there is, how far somebody can walk from its biggest room and back, and what looks wrong. @param {any} dimension @param {any} place @param {any} cave @param {number} half @param {Blocks} [before] a part of this land as it was without the cave */
export function* examine(dimension, place, cave, half, before) {
    const low = Math.max(-60, cave.room.y - 50), from = { x: place.x - half, y: low, z: place.z - half };
    const land = new Blocks(from, { x: 2 * half, y: Math.min(319, cave.at.y + 50) - low, z: 2 * half }), { letters, high, deep, wide, steps } = land;
    yield* land.read(dimension);
    const ground = new Int16Array(wide * deep), isOwn = (i) => OWN[letters[i]] === 1, counts = { F: 0, I: 0, T: 0, B: 0 };
    for (let column = 0; column < ground.length; column++) {
        let y = high - 1;
        while (y > 0 && !ROCK[letters[column * high + y]]) y--;
        ground[column] = y;
    }
    // Where there is ferrite, in cubes of 4
    const mass = new Uint8Array((wide >> 2) * (deep >> 2) * ((high >> 2) + 1)), cube = (x, y, z) => ((x >> 2) * (deep >> 2) + (z >> 2)) * ((high >> 2) + 1) + (y >> 2);
    const least = [wide, high, deep], most = [0, 0, 0];
    let besideLava = 0, seen = 0, ores = 0;
    const edges = new Array(16).fill(0);
    for (let i = 0; i < letters.length; i++) {
        if (i % 16384 === 16383) yield;
        const letter = String.fromCharCode(letters[i]);
        if (letter in counts) counts[letter]++;
        if (ORE[letters[i]] && steps.every((step) => isOwn(i + step))) ores++;
        if (!OWN[letters[i]]) continue;
        const at = land.place(i);
        for (let axis = 0; axis < 3; axis++) [least[axis], most[axis]] = [Math.min(least[axis], at[axis]), Math.max(most[axis], at[axis])];
        mass[cube(...at)] = 1;
        if (letter === "T" && steps.some((step) => letters[i + step] === code("l"))) besideLava++;
        if (letter === "I" && steps.some((step) => letters[i + step] === code("a"))) seen++;
        // How often the ferrite ends between two blocks, for each place in a chunk
        for (const [step, n] of [[steps[0], from.x + at[0]], [steps[2], from.z + at[2]]]) if (letters[i + step] === code("s")) edges[((n % 16) + 16) % 16]++;
    }
    const others = edges.slice(1).reduce((sum, n) => sum + n, 0) / 15;
    const isNear = (i) => {
        const [x, y, z] = land.place(i);
        for (let a = x - 4; a <= x + 4; a += 4) for (let c = z - 4; c <= z + 4; c += 4) for (let b = y - 4; b <= y + 4; b += 4) {
            if (a >= 0 && b >= 0 && c >= 0 && a < wide && b < high && c < deep && mass[cube(a, b, c)]) return true;
        }
        return false;
    };

    // What was there before the cave, what of it is gone now, and how much of it the cave comes near
    const gone = [], near = {}, patches = [], veins = [];
    /** How much earth and rock there is above the cave. */
    let depth;
    let berries = 0, elsewhere = 0, empty = 0, fallen = 0;
    if (before) {
        /** Where the same block is in the land before. */
        const old = (i) => {
            const [x, y, z] = land.place(i), a = x + from.x - before.from.x, b = y + from.y - before.from.y, c = z + from.z - before.from.z;
            return before.has(a, b, c) ? before.at(a, b, c) : -1;
        };
        const isAir = (letter) => letter === code("a") || letter === code("v"), feet = land.at(cave.at.x - from.x, cave.at.y - from.y, cave.at.z - from.z);
        let top = feet - 1;
        // Either the cave dug this place out, or it made something else of the roof of a place that was there already
        while (top % high && !(isAir(letters[top]) && (!isAir(before.letters[old(top)]) || !isAir(letters[top + 1]) && letters[top + 1] !== before.letters[old(top + 1)]))) top--;
        while (isAir(letters[top + 1])) top++;
        depth = feet - 1 - top;
        for (let i = 0; i < letters.length; i++) {
            if (i % 16384 === 16383) yield;
            const k = old(i), was = k < 0 ? 0 : before.letters[k];
            if (k >= 0 && was !== letters[i] && letters[i] === code("v")) berries++;
            // Gravel that fell down while the cave was dug stands there as a pillar
            if (was === code("s") && [i, i + 1].every((k) => letters[k] === code("s") && steps.slice(0, 4).every((step) => FREE[letters[k + step]])) && isOwn(i - 1)) fallen++;
            if (!GAMES[was]) continue;
            const letter = String.fromCharCode(was);
            // Far from the cave it's the game itself: water runs, and dripstone falls. And no cave puts plain rock anywhere, but gravel falls
            if (letters[i] !== was && (!isNear(i) || letters[i] === code("s"))) elsewhere++;
            else if (letters[i] !== was) gone.push(`${letter} ${land.place(i).map((n, axis) => n + [from.x, from.y, from.z][axis]).join(" ")} is ${String.fromCharCode(letters[i])}`);
            if (!land.isEdge(i) && steps.some((step) => isOwn(i + step))) near[letter] = (near[letter] ?? 0) + 1;
        }

        // Patches of cobblestone with a vein of a normal ore in each
        const isNew = (i) => {
            const k = old(i);
            return k >= 0 && !land.isEdge(i) && before.letters[k] !== letters[i];
        };
        /** All blocks that touch each other. */
        const together = (start, done, is) => {
            const all = [start];
            done[start] = 1;
            for (let k = 0; k < all.length; k++) for (const step of steps) if (!done[all[k] + step] && is(all[k] + step)) {
                done[all[k] + step] = 1;
                all.push(all[k] + step);
            }
            return all;
        };
        const known = new Uint8Array(letters.length), apart = new Uint8Array(letters.length);
        for (let i = 0; i < letters.length; i++) {
            if (i % 16384 === 16383) yield;
            if (!COBBLE[letters[i]] || known[i] || !isNew(i)) continue;
            const all = together(i, known, (k) => (ORE[letters[k]] === 1 || COBBLE[letters[k]] === 1) && isNew(k));
            // A block or two that lie apart belong to the frayed edge of a patch
            if (all.length > 3) {
                patches.push(all.length);
                // The ore may be where the same ore was before
                if (!all.some((k) => ORE[letters[k]] || steps.some((step) => ORE[letters[k + step]]))) empty++;
            }
            for (const start of all) {
                if (!ORE[letters[start]] || apart[start]) continue;
                // A part of it may be where the same ore was before
                const vein = together(start, apart, (k) => letters[k] === letters[start]);
                veins.push({ ore: ORES[String.fromCharCode(letters[start])], count: vein.filter(isNew).length, seen: vein.filter((k) => steps.some((step) => FREE[letters[k + step]])).length, y: land.place(start)[1] + from.y, isBare: vein.some((k) => isNew(k) && steps.some((step) => isOwn(k + step))) });
            }
        }
    }

    // Who starts in the biggest room goes up and down one block at a time, so that he can also go back. He can swim too
    const isPlace = (i) => SOLID[letters[i - 1]] === 1 && FREE[letters[i]] === 1 && FREE[letters[i + 1]] === 1, walked = new Uint8Array(letters.length), way = [];
    for (let far = 0; far < 7 && !way.length; far++) for (let a = -far; a <= far; a++) for (let c = -far; c <= far; c++) for (let b = -4; b <= 4; b++) {
        const i = land.at(cave.room.x - from.x + a, cave.room.y - from.y + b, cave.room.z - from.z + c);
        if (!way.length && isPlace(i)) way.push(i);
    }
    const walk = { inside: 0, normal: 0, outside: 0 };
    for (const i of way) walked[i] = 1;
    for (let k = 0; k < way.length; k++) {
        if (k % 1024 === 1023) yield;
        const i = way[k], [x, y, z] = land.place(i), depth = ground[x * deep + z] - y;
        if (depth < 0) walk.outside++;
        else if (isNear(i)) walk.inside++;
        else if (depth > 5) walk.normal++;
        if (land.isEdge(i) || depth < 0 && walk.outside > 400) continue;
        for (const side of steps.slice(0, 4)) for (const up of [0, 1, -1]) {
            const next = i + side + up;
            if (walked[next] || !isPlace(next) || up === 1 && !FREE[letters[i + 2]] || up === -1 && !FREE[letters[next + 2]]) continue;
            walked[next] = 1;
            way.push(next);
        }
    }

    // Everything that holds on to the edge of this land, and what is left then hangs in the air
    const held = new Uint8Array(letters.length), list = new Int32Array(letters.length), isThere = (i) => !FREE[letters[i]] && letters[i] !== code("w") && letters[i] !== code("i");
    let count = 0;
    for (let i = 0; i < letters.length; i++) if ((i % high === 0 || i % high < 60 && land.isEdge(i)) && isThere(i)) {
        held[i] = 1;
        list[count++] = i;
    }
    for (let k = 0; k < count; k++) {
        if (k % 8192 === 8191) yield;
        const [x, , z] = land.place(list[k]);
        if (x === 0 || z === 0 || x === wide - 1 || z === deep - 1) continue;
        for (const step of steps) if (!held[list[k] + step] && isThere(list[k] + step)) {
            held[list[k] + step] = 1;
            list[count++] = list[k] + step;
        }
    }
    const loose = [];
    for (let i = 0; i < letters.length; i++) if (OWN[letters[i]] && !held[i]) loose.push(land.place(i).map((n, axis) => n + [from.x, from.y, from.z][axis]));
    const back = (/** @type {number[]} */ [x, y, z]) => ({ x: x + from.x, y: y + from.y, z: z + from.z });
    return {
        ferrite: counts.F, iron: counts.I, seen, thermite: counts.T, burning: counts.B, besideLava, fallen, ores, patches, empty, veins, gone: gone.length, elsewhere, lost: gone.slice(0, 5), near, berries, loose: loose.length, where: loose.slice(0, 2),
        size: most.map((n, axis) => n - least[axis] + 1), depth, walk, border: Math.round(100 * edges[0] / Math.max(1, others)) / 100, from: back(least), to: back(most),
    };
}

/** Writes all blocks from one corner to the other into the log: column by column from below, each as letters with how many of them follow. Anything unknown is an x. */
export async function dump(t, name, from, to) {
    const land = new Blocks(from, { x: Math.ceil((to.x - from.x + 1) / 16) * 16, y: to.y - from.y + 1, z: Math.ceil((to.z - from.z + 1) / 16) * 16 });
    await slowly(land.read(overworld()));
    console.info(`[LAND] begin ${name} ${from.x} ${from.y} ${from.z} ${from.x + land.wide - 1} ${to.y} ${from.z + land.deep - 1}`);
    let words = "";
    for (let x = 0; x < land.wide; x += 16) for (let z = 0; z < land.deep; z += 16) {
        words += "|";
        for (let a = x; a < x + 16; a++) for (let c = z; c < z + 16; c++) {
            const column = String.fromCharCode(...land.letters.subarray(land.at(a, 0, c), land.at(a, 0, c) + land.high));
            words += `${column.replace(/(.)\1+/g, (same) => same[0] + same.length)},`;
        }
        while (words.length > WORDS) {
            console.info(`[LAND] ${words.slice(0, WORDS)}`);
            words = words.slice(WORDS);
        }
        await system.waitTicks(1);
    }
    console.info(`[LAND] ${words}`);
    console.info(`[LAND] end ${name}`);
}
