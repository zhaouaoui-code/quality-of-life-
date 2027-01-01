// Only for now: how long the game goes on with new land after its chunks are there.
// world: normal
import { system, world } from "@minecraft/server";
import { findPlaces } from "./ferritecaves.js";
import { Blocks, overworld, slowly } from "./ferriteland.js";
import { test } from "./harness.js";

test("how long new land changes", async (t) => {
    const places = [...(await findPlaces(t, "minecraft:cherry_grove", 9000)).slice(4, 8), ...(await findPlaces(t, "minecraft:pale_garden", 12000)).slice(2, 5)], dimension = overworld(), areas = world.tickingAreaManager;
    for (const { x, z } of places) {
        const far = 80, chunks = [];
        for (let a = x - far; a < x + far; a += 16) for (let c = z - far; c < z + far; c += 16) chunks.push({ x: a, y: 80, z: c });
        const start = system.currentTick, name = `settle_${x}_${z}`;
        areas.createTickingArea(name, { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far - 1, y: 80, z: z + far - 1 } }).catch(() => undefined);
        for (let n = 0; n < 2000 && !chunks.every((chunk) => dimension.isChunkLoaded(chunk)); n++) await t.wait(1);
        t.log("land at", x, z, "there after", system.currentTick - start);
        const there = system.currentTick;
        let before, when = "";
        for (const wait of [0, 10, 20, 40, 80, 160, 320]) {
            while (system.currentTick - there < wait) await t.wait(1);
            const from = system.currentTick - there, land = new Blocks({ x: x - 64, y: 0, z: z - 64 }, { x: 128, y: 150, z: 128 });
            await slowly(land.read(dimension));
            const changes = {}, far = [];
            if (before) for (let i = 0; i < land.letters.length; i++) if (land.letters[i] !== before[i]) {
                const key = String.fromCharCode(before[i], 62, land.letters[i]), [a, , c] = land.place(i);
                changes[key] = (changes[key] ?? 0) + 1;
                far.push(Math.min(a, c, 127 - a, 127 - c));
            }
            t.log(`read from ${from} to ${system.currentTick - there}, before ${when}:`, far.length, "changed,", far.filter((n) => n >= 16).length, "of them more than 16 from the edge", Object.fromEntries(Object.entries(changes).sort((a, b) => b[1] - a[1]).slice(0, 14)));
            before = land.letters;
            when = `${from}`;
        }
        areas.removeTickingArea(name);
        await t.wait(10);
    }
}, { ticks: 20 * 60 * 15 });
