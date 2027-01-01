// Only for now: what the game does to its own caves when new land is left and somebody comes back.
// world: normal
import { system } from "@minecraft/server";
import { findPlaces } from "./ferritecaves.js";
import { Blocks, overworld, slowly, visit } from "./ferriteland.js";
import { test } from "./harness.js";

const GAMES = new Set([..."DiJGPrMvhKw"].map((letter) => letter.charCodeAt(0)));

test("how new land changes when somebody comes back", async (t) => {
    const places = [...(await findPlaces(t, "minecraft:cherry_grove", 9000)).slice(4, 10), ...(await findPlaces(t, "minecraft:pale_garden", 12000)).slice(2, 8)];
    for (const [n, { x, z }] of places.entries()) {
        const [far, wait] = [[80, 0], [96, 100], [80, 300]][n % 3];
        let before;
        for (let turn = 0; turn < 4; turn++) {
            const land = await visit(t, { x, z }, far, async (dimension) => {
                await t.wait(wait);
                const land = new Blocks({ x: x - 80, y: 0, z: z - 80 }, { x: 160, y: 130, z: 160 });
                await slowly(land.read(dimension));
                return land;
            });
            if (before) {
                const changes = {}, edges = [], some = [];
                for (let i = 0; i < land.letters.length; i++) if (land.letters[i] !== before[i] && GAMES.has(before[i])) {
                    const key = String.fromCharCode(before[i], 62, land.letters[i]), [a, b, c] = land.place(i), edge = Math.min(a, c, 159 - a, 159 - c);
                    changes[key] = (changes[key] ?? 0) + 1;
                    edges.push(edge);
                    if (some.length < 6) some.push(`${key} ${a} ${b} ${c}`);
                }
                t.log("far", far, "wait", wait, "land at", x, z, "turn", turn, ":", edges.length, "changed,", edges.filter((n) => n >= 16).length, "of them more than 16 from the edge", changes, some.join(", "));
            }
            before = land.letters;
            for (let k = 0; k < 400 && overworld().isChunkLoaded({ x, y: 80, z }); k++) await t.wait(1);
            t.log("gone after", system.currentTick, overworld().isChunkLoaded({ x, y: 80, z }));
        }
    }
}, { ticks: 20 * 60 * 25 });
