import { BlockVolume, system, world } from "@minecraft/server";
import { stayAt } from "../lib/staying.js";
import { AIR, Land, ROCK, STRANGE } from "./search.js";
import { Land as FLand } from "../ferrite/land.js";
import { blockLists as coloryLists, readLand } from "./land.js";
import { blockLists as ferriteLists, readLand as readFerrite } from "../ferrite/reading.js";
import { SEED } from "../ferrite/places.js";
const CHUNK = 16;
/** Reads a box of whole chunks. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* oldColory(dimension, from, size) {
    const land = new Land(from, size), { cells } = land, { rocks, ferrite, cobbled, kinds } = coloryLists(), natural = [...rocks, ...kinds.flatMap(([, types]) => types), "minecraft:air"], to = { x: from.x + size.x - 1, y: from.y + size.y - 1, z: from.z + size.z - 1 };
    const isFerrite = dimension.containsBlock(new BlockVolume(from, to), { includeTypes: ferrite }, true), rock = isFerrite ? [...rocks, ...cobbled] : rocks, usual = isFerrite ? [...natural, ...cobbled] : natural;
    /** Returns how many there are. @param {BlockVolume} box @param {import("@minecraft/server").BlockFilter} filter @param {number} kind */
    const mark = (box, filter, kind) => {
        let count = 0;
        for (const { x, y, z } of dimension.getBlocks(box, filter, true).getBlockLocationIterator()) {
            cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
            count++;
        }
        return count;
    };
    for (let x = from.x; x <= to.x; x += CHUNK) {
        for (let z = from.z; z <= to.z; z += CHUNK) {
            for (let low = from.y; low <= to.y; low = Math.floor(low / CHUNK) * CHUNK + CHUNK) {
                const box = new BlockVolume({ x, y: low, z }, { x: x + CHUNK - 1, y: Math.min(to.y, Math.floor(low / CHUNK) * CHUNK + CHUNK - 1), z: z + CHUNK - 1 });
                if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) {
                    // The game lists no air where there is nothing else
                    for (let a = 0; a < CHUNK; a++) for (let c = 0; c < CHUNK; c++) cells.fill(AIR, land.at(x + a - from.x, low - from.y, z + c - from.z), land.at(x + a - from.x, box.to.y - from.y, z + c - from.z) + 1);
                    continue;
                }
                // Where there is water in some block of a section, the game calls all of its blocks air too
                if (mark(box, { includeTypes: ["minecraft:air"] }, AIR) > box.getCapacity() / 2) mark(box, { includeTypes: rock }, ROCK);
                for (const [kind, types] of kinds) if (dimension.containsBlock(box, { includeTypes: types }, true)) mark(box, { includeTypes: types }, kind);
                if (dimension.containsBlock(box, { excludeTypes: usual }, true)) mark(box, { excludeTypes: usual }, STRANGE);
                yield;
            }
        }
    }
    return land;
}
/** Reads a box of whole chunks. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* oldFerrite(dimension, from, size) {
    const land = new FLand(from, size), { cells, high } = land, { kinds, rocks } = ferriteLists(), natural = [...rocks, ...kinds.flatMap(([, types]) => types), "minecraft:air"];
    /** Returns how many there are. @param {BlockVolume} box @param {import("@minecraft/server").BlockFilter} filter @param {number} kind */
    const mark = (box, filter, kind) => {
        let count = 0;
        for (const { x, y, z } of dimension.getBlocks(box, filter, true).getBlockLocationIterator()) {
            cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
            count++;
        }
        return count;
    };
    for (let x = from.x; x < from.x + size.x; x += CHUNK) {
        for (let z = from.z; z < from.z + size.z; z += CHUNK) {
            // Everything above the highest block is air
            let top = from.y;
            for (let a = 0; a < CHUNK; a++) {
                for (let c = 0; c < CHUNK; c++) {
                    const y = Math.min(from.y + high - 1, dimension.getTopmostBlock({ x: x + a, z: z + c })?.y ?? from.y), start = land.at(x + a - from.x, 0, z + c - from.z);
                    cells.fill(AIR, start + y - from.y + 1, start + high);
                    top = Math.max(top, y);
                }
            }
            yield;
            // The game doesn't look at empty sections, so it goes from one to the next
            for (let low = from.y; low <= top; low = Math.floor(low / CHUNK) * CHUNK + CHUNK) {
                const box = new BlockVolume({ x, y: low, z }, { x: x + CHUNK - 1, y: Math.min(top, Math.floor(low / CHUNK) * CHUNK + CHUNK - 1), z: z + CHUNK - 1 });
                if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) {
                    for (let a = 0; a < CHUNK; a++) for (let c = 0; c < CHUNK; c++) cells.fill(AIR, land.at(x + a - from.x, low - from.y, z + c - from.z), land.at(x + a - from.x, box.to.y - from.y, z + c - from.z) + 1);
                    continue;
                }
                // Where there is water in some block of a section, the game calls all of its blocks air too
                if (mark(box, { includeTypes: ["minecraft:air"] }, AIR) > box.getCapacity() / 2) mark(box, { includeTypes: rocks }, ROCK);
                for (const [kind, types] of kinds) if (dimension.containsBlock(box, { includeTypes: types }, true)) mark(box, { includeTypes: types }, kind);
                if (dimension.containsBlock(box, { excludeTypes: natural }, true)) mark(box, { excludeTypes: natural }, STRANGE);
                yield;
            }
        }
    }
    land.found = cells.slice();
    return land;
}


const say = (...w) => console.info("[BENCH]", ...w.map((x) => (typeof x === "string" ? x : JSON.stringify(x))));
async function timed(job) {
    let all = 0, longest = 0, steps = 0;
    for (let n = 0; ; steps++) {
        const t = Date.now(), { done, value } = job.next(), took = Date.now() - t;
        all += took; n += took; longest = Math.max(longest, took);
        if (done) return { value, all, longest, steps };
        if (n > 20) { await system.waitTicks(1); n = 0; }
    }
}
async function dump(name, land) {
    console.info(`[DUMP] begin ${name}`);
    const letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ", { cells, high } = land;
    let text = "";
    for (let c = 0; c < land.wide * land.deep; c++) {
        for (let y = 0; y < high;) {
            let m = 1;
            const k = cells[c * high + y];
            while (y + m < high && cells[c * high + y + m] === k) m++;
            text += letters[k] + m.toString(36);
            y += m;
        }
        if (text.length > 1500) { console.info(`[DUMP] ${text}`); text = ""; }
        if (c % 512 === 0) await system.waitTicks(1);
    }
    console.info(`[DUMP] ${text}`);
    console.info("[DUMP] end");
}
function compare(a, b) {
    const wrong = {};
    for (let i = 0; i < a.cells.length; i++) if (a.cells[i] !== b.cells[i]) wrong[`${a.cells[i]} ${b.cells[i]}`] = (wrong[`${a.cells[i]} ${b.cells[i]}`] ?? 0) + 1;
    return wrong;
}
export async function bench(place) {
    const d = world.getDimension("overworld");
    await stayAt(place, async () => {
        const from = { x: place.x - 48, y: -58, z: place.z - 48 }, size = { x: 96, y: 122, z: 96 };
        const { value: a, ...old } = await timed(oldColory(d, from, size));
        const { value: b, ...now } = await timed(readLand(d, from, size));
        say("colory", place, "old", old, "new", now, "different", compare(a, b));
    }, 48);
}
export async function bench2(place) {
    const d = world.getDimension("overworld"), half = 64;
    await stayAt(place, async () => {
        const seed = [...d.getBlocks(new BlockVolume({ x: place.x, y: -60, z: place.z }, { x: place.x, y: 319, z: place.z }), { includeTypes: [SEED] }, true).getBlockLocationIterator()][0];
        if (!seed) return say("no seed", place);
        let highest = seed.y;
        for (let a = -half; a < half; a += 4) for (let c = -half; c < half; c += 4) highest = Math.max(highest, d.getTopmostBlock({ x: place.x + a, z: place.z + c }).y);
        await system.waitTicks(1);
        const low = Math.max(-60, seed.y - 52), from = { x: place.x - half, y: low, z: place.z - half }, size = { x: 2 * half, y: Math.min(319, highest + 12) - low, z: 2 * half };
        const { value: a, ...old } = await timed(oldFerrite(d, from, size));
        const { value: b, ...now } = await timed(readFerrite(d, from, size));
        say("ferrite", place, seed, size, "old", old, "new", now, "different", compare(a, b));
        await dump(`${place.x} ${place.z} ${size.x} ${size.y} ${size.z} ${from.x} ${from.y} ${from.z}`, b);
    }, half);
}
