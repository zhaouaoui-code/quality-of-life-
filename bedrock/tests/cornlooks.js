import { BlockVolume, world } from "@minecraft/server";
import { overworld } from "./cornland.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

const SPOTS = { 4242: [{ x: 3936, z: 2432 }, { x: 3944, y: 147, z: 2366 }], 20270101: [{ x: 4144, z: -1920 }, { x: 4169, y: 70, z: -1968 }] };
test("where hay was lost", async (t) => {
    const [place, at] = SPOTS[world.seed];
    await visit(t, place, 96, async () => undefined);
    for (const ticks of [0, 300, 600]) {
        await visit(t, place, 96, async () => {
            if (ticks) await t.wait(ticks);
            for (let y = at.y + 3; y >= at.y - 3; y--) {
                for (let z = at.z - 5; z <= at.z + 5; z++) t.log(ticks, "y", y, "z", z, "x", at.x - 5, "...", Array.from({ length: 11 }, (_, i) => overworld().getBlock({ x: at.x - 5 + i, y, z })?.typeId.replace(/^.*:/, "").padEnd(11).slice(0, 11)).join(" "));
            }
            const top = overworld().getTopmostBlock({ x: at.x, z: at.z });
            t.log("topmost", top?.typeId, top?.y, "lava and fire near", ["lava", "flowing_lava", "fire", "campfire"].map((type) => [type, [...overworld().getBlocks(new BlockVolume({ x: at.x - 12, y: at.y - 8, z: at.z - 12 }, { x: at.x + 12, y: at.y + 8, z: at.z + 12 }), { includeTypes: [`minecraft:${type}`] }, true).getBlockLocationIterator()].slice(0, 6)]));
        });
    }
}, { ticks: 6000, alone: true });
