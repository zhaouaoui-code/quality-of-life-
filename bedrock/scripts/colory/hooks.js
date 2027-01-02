/** Lets the tests ask where Colories are, and have them built. */
import { BlockVolume, ListBlockVolume, system, world } from "@minecraft/server";
import { stayAt } from "../lib/staying.js";
import { readLand } from "./land.js";
import { slowly } from "../lib/slowly.js";
import { TESTING } from "../lib/testing.js";
import { visited } from "./growing.js";
import { placesAround, recall, remember } from "./places.js";

/** @param {any} place */
async function bench(place) {
    const d = world.getDimension("overworld"), say = (...w) => console.info("[BENCH]", `${place.x} ${place.z}`, ...w.map((x) => (typeof x === "string" ? x : JSON.stringify(x))));
    const air = { includeTypes: ["minecraft:air"] }, not = { excludeTypes: ["minecraft:air"] };
    await stayAt(place, async () => {
        const fx = place.x - 48, fz = place.z - 48, counts = [];
        let t = Date.now();
        for (let x = 0; x < 96; x += 16) for (let z = 0; z < 96; z += 16) for (let y = -64; y < 64; y += 16) counts.push(d.getBlocks(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 15, y: y + 15, z: fz + z + 15 }), air, true).getCapacity());
        say("count 288 sections", Date.now() - t, "ms", counts.join());
        await system.waitTicks(2);
        t = Date.now();
        for (let x = 0; x < 96; x += 16) for (let z = 0; z < 96; z += 16) for (let y = -64; y < 64; y += 16) d.containsBlock(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 15, y: y + 15, z: fz + z + 15 }), { includeTypes: ["minecraft:chest"] }, true);
        say("contains no chest in 288 sections", Date.now() - t);
        await system.waitTicks(2);
        t = Date.now();
        let n = 0, sum = 0;
        for (let x = 0; x < 96; x += 8) for (let z = 0; z < 96; z += 8) for (let y = -64; y < 0; y += 8, n++) sum += d.getBlocks(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 7, y: y + 7, z: fz + z + 7 }), air, true).getCapacity();
        say("count boxes of 8", n, Date.now() - t, "ms", sum);
        await system.waitTicks(2);
        t = Date.now(); n = 0; sum = 0;
        for (let x = 0; x < 48; x += 4) for (let z = 0; z < 48; z += 4) for (let y = -48; y < 0; y += 4, n++) sum += d.getBlocks(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 3, y: y + 3, z: fz + z + 3 }), air, true).getCapacity();
        say("count boxes of 4", n, Date.now() - t, "ms", sum);
        await system.waitTicks(2);
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 16) for (let z = 0; z < 48; z += 16) for (let y = -64; y < 0; y += 16) for (const { x: a, y: b, z: c } of d.getBlocks(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 15, y: y + 15, z: fz + z + 15 }), air, true).getBlockLocationIterator()) n += a + b + c ? 1 : 0;
        say("iterate", n, "blocks", Date.now() - t, "ms");
        await system.waitTicks(2);
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 16) for (let z = 0; z < 48; z += 16) for (let y = -64; y < 0; y += 16) { const it = d.getBlocks(new BlockVolume({ x: fx + x, y, z: fz + z }, { x: fx + x + 15, y: y + 15, z: fz + z + 15 }), air, true).getBlockLocationIterator(); for (let r = it.next(); !r.done; r = it.next()) n += r.value.y ? 1 : 0; }
        say("iterate by next", n, "blocks", Date.now() - t, "ms");
        await system.waitTicks(2);
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 4) for (let z = 0; z < 48; z += 4) for (let y = -60; y < 0; y += 4) n += d.getBlock({ x: fx + x, y, z: fz + z }).isAir ? 1 : 0;
        say("getBlock isAir", 144 * 15, n, Date.now() - t, "ms");
        await system.waitTicks(2);
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 2) for (let z = 0; z < 48; z += 2) { const b = d.getBlockBelow({ x: fx + x, y: 0, z: fz + z }, { includeTypes: ["minecraft:air"], maxDistance: 60 }); n += b ? b.y : 0; }
        say("getBlockBelow air", 576, n, Date.now() - t, "ms");
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 2) for (let z = 0; z < 48; z += 2) { const b = d.getBlockBelow({ x: fx + x, y: 0, z: fz + z }, { excludeTypes: ["minecraft:air"], maxDistance: 60 }); n += b ? b.y : 0; }
        say("getBlockBelow not air", 576, n, Date.now() - t, "ms");
        await system.waitTicks(2);
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 2) for (let z = 0; z < 48; z += 2) n += d.getTopmostBlock({ x: fx + x, z: fz + z }).y;
        say("getTopmostBlock y", 576, Date.now() - t, "ms");
        t = Date.now();
        for (let x = 0; x < 48; x += 2) for (let z = 0; z < 48; z += 2) { const b = d.getTopmostBlock({ x: fx + x, z: fz + z }); n += b.typeId.length; }
        say("getTopmostBlock typeId", 576, Date.now() - t, "ms");
        t = Date.now();
        for (let x = 0; x < 48; x += 2) for (let z = 0; z < 48; z += 2) { const b = d.getTopmostBlock({ x: fx + x, z: fz + z }).above(); n += b.typeId.length + (b.isWaterlogged ? 1 : 0); }
        say("getTopmostBlock above typeId isWaterlogged", 576, Date.now() - t, "ms");
        await system.waitTicks(2);
        const points = [];
        for (let x = 1; x < 16; x += 4) for (let z = 1; z < 16; z += 4) for (let y = 1; y < 16; y += 3) points.push({ x, y, z });
        t = Date.now(); n = 0;
        for (let x = 0; x < 48; x += 16) for (let z = 0; z < 48; z += 16) for (let y = -64; y < 0; y += 16) n += d.getBlocks(new ListBlockVolume(points.map((p) => ({ x: fx + x + p.x, y: y + p.y, z: fz + z + p.z }))), air, true).getCapacity();
        say("36 lists of 80 points", n, Date.now() - t, "ms");
        await system.waitTicks(2);
        const land = readLand(d, { x: fx, y: -58, z: fz }, { x: 96, y: 122, z: 96 });
        let r = land.next();
        for (let i = 0; !r.done; r = land.next()) if (++i % 8 === 0) await system.waitTicks(1);
        const { cells } = /** @type {any} */ (r.value), letters = "ABCDEFGH";
        console.info(`[DUMP] begin ${place.x} ${place.z}`);
        let text = "";
        for (let c = 0; c < 96 * 96; c++) {
            for (let y = 0; y < 122;) {
                let m = 1;
                const k = cells[c * 122 + y];
                while (y + m < 122 && cells[c * 122 + y + m] === k) m++;
                text += letters[k] + m.toString(36);
                y += m;
            }
            if (text.length > 1500) {
                console.info(`[DUMP] ${text}`);
                text = "";
            }
            if (c % 512 === 0) await system.waitTicks(1);
        }
        console.info(`[DUMP] ${text}`);
        console.info("[DUMP] end");
    }, 48);
}

/** @param {any} question */
async function answerTo({ what, from, far, place, dome: told }) {
    if (what === "places") return { places: (await slowly(placesAround(from, far))).map(({ x, z }) => [x, z]) };
    if (what === "bench") return void await bench(place);
    // As if the game had ended before it saved what really became of a place
    if (what === "remember") return void remember(place, told);
    const start = system.currentTick, dome = what === "visit" ? await visited(place) : recall(place);
    return { dome, ticks: system.currentTick - start };
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:colory_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer = {}) => system.sendScriptEvent("quality_of_life:colory_answer", JSON.stringify({ number: question.number, ...answer }));
    answerTo(question).then(answer, (error) => answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` }));
}, { namespaces: ["quality_of_life"] });
