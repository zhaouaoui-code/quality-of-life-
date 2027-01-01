import { system, world } from "@minecraft/server";
import { ask, find, overworld, VILLAGE } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

test("villages without mazes", async (t) => {
    const places = [], started = Date.now();
    for (let first = 0, count = 1; first < count && first < 90; first += 30) {
        const answer = await ask(t, "villages", { from: { x: 0, z: 0 }, far: 9000, first });
        count = answer.count;
        places.push(...answer.places.map(([x, z]) => ({ x, z })));
    }
    let times = 0, looked = 0;
    const kinds = {};
    for (const place of places) {
        if (Date.now() - started > 15 * 60 * 1000) break;
        const from = { x: place.x - 96, y: 50, z: place.z - 96 }, to = { x: place.x + 95, y: 160, z: place.z + 95 };
        await visit(t, place, 96, async () => undefined);
        let before = await visit(t, place, 96, () => find(from, to, VILLAGE));
        if (before.size < 300) continue;
        looked++;
        for (let n = 0; n < 4; n++) {
            await visit(t, place, 96, async () => {
                const after = await find(from, to, VILLAGE), gone = [...before].filter(([at, type]) => after.get(at) !== type);
                times++;
                for (const [at, type] of gone) {
                    const [x, y, z] = at.split(" ").map(Number), now = overworld().getBlock({ x, y, z })?.typeId, key = `${type.slice(10)} > ${now?.slice(10)}`;
                    kinds[key] = (kinds[key] ?? 0) + 1;
                    if (type !== "minecraft:grass_path") t.log("changed", place, "load", n + 3, key, at, "land", overworld().getTopmostBlock({ x, z })?.y, "around", [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]].map(([a, b, c]) => overworld().getBlock({ x: x + a, y: y + b, z: z + c })?.typeId.replace(/^.*:/, "")).join(" "));
                }
                before = after;
            });
        }
    }
    t.log(world.seed, looked, "villages", times, "times, what changed", kinds, "players", world.getAllPlayers().length);
}, { ticks: 20 * 60 * 20, alone: true });
