// world: normal
// Looks how the land lies around many huts.
import { BlockVolume, world } from "@minecraft/server";
import { test } from "./harness.js";

const HEART = "quality_of_life:spore_heart";
const SIDES = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] };
const SOFT = /air$|mushroom|leaves|_log|grass$|fern|flower|snow_layer|vine/;

test("the land around huts", async (t) => {
    const overworld = world.getDimension("overworld"), areas = world.tickingAreaManager;
    const islands = new Map();
    for (let x = -30000; x <= 30000; x += 3000) for (let z = -30000; z <= 30000; z += 3000) {
        const place = overworld.calculateClosestBiomeFromSeed({ x, y: 64, z }, "minecraft:mushroom_island", { boundingSize: { x: 2944, y: 128, z: 2944 } });
        if (place) islands.set(`${Math.round(place.x / 400)} ${Math.round(place.z / 400)}`, place);
        await t.wait(1);
    }
    t.log("islands", islands.size);
    let huts = 0;
    for (const place of islands.values()) {
        if (huts >= 24) break;
        const x = Math.floor(place.x), z = Math.floor(place.z), reach = 88;
        await areas.createTickingArea("huts", { dimension: overworld, from: { x: x - reach, y: 0, z: z - reach }, to: { x: x + reach, y: 0, z: z + reach } });
        const corners = [-reach, -reach / 2, 0, reach / 2, reach];
        try {
            await t.until(() => corners.every((a) => corners.every((b) => overworld.isChunkLoaded({ x: x + a, y: 64, z: z + b }))), 600, "no land");
        } catch {
            areas.removeTickingArea("huts");
            continue;
        }
        await t.wait(20);
        for (const heart of overworld.getBlocks(new BlockVolume({ x: x - reach + 24, y: 60, z: z - reach + 24 }, { x: x + reach - 24, y: 130, z: z + reach - 24 }), { includeTypes: [HEART] }, true).getBlockLocationIterator()) {
            huts++;
            const floor = heart.y - 2;
            const ground = (a, b) => {
                let block = overworld.getTopmostBlock({ x: a, z: b });
                while (block && SOFT.test(block.typeId)) block = block.below();
                return `${block.y - floor}${block.isLiquid ? "w" : ""}`;
            };
            const sides = Object.entries(SIDES).map(([name, [dx, dz]]) => {
                const open = [8, 9].every((far) => [1, 2, 3].every((up) => overworld.getBlock({ x: heart.x + dx * far, y: floor + up, z: heart.z + dz * far }).isAir));
                return `${open ? "DOOR " : ""}${name} ${[12, 13, 14, 15, 16, 18, 20].map((far) => ground(heart.x + dx * far, heart.z + dz * far)).join(" ")}`;
            });
            // How many blocks there are between the floor and the ground below it, and what is in front of the door.
            const gaps = {}, door = Object.values(SIDES).find(([dx, dz]) => [8, 9].every((far) => [1, 2, 3].every((up) => overworld.getBlock({ x: heart.x + dx * far, y: floor + up, z: heart.z + dz * far }).isAir)));
            for (let dx = -13; dx <= 13; dx++) for (let dz = -13; dz <= 13; dz++) {
                const at = { x: heart.x + dx, z: heart.z + dz };
                if (Math.hypot(dx, dz) > 11.3 && !(door && Math.abs(dx * door[1] + dz * door[0]) <= 1 && dx * door[0] + dz * door[1] > 0)) continue;
                let gap = 0;
                while (gap < 30 && /air$|water/.test(overworld.getBlock({ ...at, y: floor - 1 - gap }).typeId)) gap++;
                if (gap) gaps[gap] = (gaps[gap] ?? 0) + 1;
            }
            const front = [];
            for (const aside of door ? [-1, 0, 1] : []) {
                let y = floor, line = "";
                for (let far = 12; far <= 20; far++) {
                    const at = (up) => overworld.getBlock({ x: heart.x + door[0] * far + door[1] * aside, y: y + up, z: heart.z + door[1] * far + door[0] * aside });
                    const open = (up) => SOFT.test(at(up).typeId) || at(up).isAir;
                    while (y > floor - 30 && open(0)) y--;
                    while (y < floor + 30 && !open(1)) y++;
                    line += `${y - floor}${open(2) ? "" : "!"}:${at(0).typeId.replace("minecraft:", "")} `;
                }
                front.push(line);
            }
            t.log("in front", heart.x, JSON.stringify(gaps), front);
            let holes = 0, wet = 0;
            for (let dx = -13; dx <= 13; dx++) for (let dz = -13; dz <= 13; dz++) {
                if (Math.hypot(dx, dz) > 11) continue;
                for (let down = 1; down <= 4; down++) {
                    const block = overworld.getBlock({ x: heart.x + dx, y: floor - down, z: heart.z + dz });
                    if (block.isAir) holes++;
                    if (block.isLiquid) wet++;
                }
            }
            t.log("hut", heart.x, floor, heart.z, "holes", holes, "wet", wet, "|", sides.join(" | "));
        }
        areas.removeTickingArea("huts");
        await t.wait(5);
    }
    t.ok(huts > 0, "no huts");
}, { ticks: 20000, alone: true });
