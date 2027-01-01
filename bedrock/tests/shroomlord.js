import { BlockVolume, world } from "@minecraft/server";
import { test } from "./harness.js";

test("the hut as it is placed", async (t) => {
    const box = world.structureManager.placeJigsawStructure("quality_of_life:mushroom_hut", t.dimension, t.at(0, 0, 0), { ignoreStartHeight: false });
    t.log("box", box);
    await t.wait(5);
    const hearts = [...t.dimension.getBlocks(new BlockVolume(t.at(-35, -30, -35), t.at(35, 30, 35)), { includeTypes: ["quality_of_life:spore_heart"] }, true).getBlockLocationIterator()];
    t.equal(hearts.length, 1, "hearts");
    const heart = hearts[0];
    t.log("heart", t.relative(heart));
    const names = {};
    for (let y = -2; y <= 19; y++) for (let x = -13; x <= 13; x++) for (let z = -13; z <= 13; z++) {
        const name = t.dimension.getBlock({ x: heart.x + x, y: heart.y + y, z: heart.z + z }).typeId.replace("minecraft:", "");
        names[name] = (names[name] ?? 0) + 1;
    }
    t.log("blocks", names);
    for (const type of ["spruce_trapdoor", "chest", "bed", "flower_pot", "dark_oak_shelf", "decorated_pot", "cauldron", "dark_oak_stairs", "candle", "lantern", "campfire", "lit_pumpkin"]) {
        for (const place of t.dimension.getBlocks(new BlockVolume({ x: heart.x - 13, y: heart.y - 2, z: heart.z - 13 }, { x: heart.x + 13, y: heart.y + 19, z: heart.z + 13 }), { includeTypes: [`minecraft:${type}`] }, true).getBlockLocationIterator()) {
            const block = t.dimension.getBlock(place);
            const chest = block.getComponent("minecraft:inventory")?.container;
            t.log(type, { x: place.x - heart.x, y: place.y - heart.y, z: place.z - heart.z }, block.permutation.getAllStates(), chest ? Array.from({ length: chest.size }, (_, i) => chest.getItem(i)).filter(Boolean).map((s) => `${s.amount} ${s.typeId.split(":")[1]}`).join(", ") : "");
            if (type === "spruce_trapdoor") {
                const hit = t.dimension.getBlockFromRay({ x: place.x + 0.5, y: place.y + 0.5, z: place.z + 0.5 }, { x: Math.sign(heart.x + 5 - place.x), y: 0, z: Math.sign(heart.z - 5 - place.z) }, { maxDistance: 0.6 });
                t.log("towards the fire", hit?.block.typeId, hit?.faceLocation);
            }
        }
    }
    const rows = {};
    for (let y = -2; y <= 2; y++) for (let z = -13; z <= 13; z++) rows[`${y}/${z}`] = Array.from({ length: 27 }, (_, i) => t.dimension.getBlock({ x: heart.x + i - 13, y: heart.y + y, z: heart.z + z }).typeId.replace("minecraft:", "").slice(0, 2)).join("");
    for (const [name, row] of Object.entries(rows)) t.log("row", name, row);
}, { ticks: 400 });
