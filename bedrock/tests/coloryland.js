// For the tests of the Colory: writes a piece of the world into the log, so that it can be drawn and measured.
import { BlockVolume, system, world } from "@minecraft/server";

export const overworld = () => world.getDimension("overworld");
const ORES = { C: "coal", U: "copper", I: "iron", R: "redstone", P: "lapis", G: "gold", E: "emerald", D: "diamond" };
const minecraft = (names) => names.map((name) => (name.includes(":") ? name : `minecraft:${name}`));

/** What is drawn in the same way, each with a letter. */
const KINDS = {
    a: ["air"], w: ["water", "flowing_water", "seagrass", "kelp", "bubble_column"], l: ["lava", "flowing_lava"],
    s: ["stone", "infested_stone"], d: ["deepslate", "infested_deepslate"], t: ["tuff"], g: ["granite"], i: ["diorite"], n: ["andesite"], v: ["gravel"], b: ["smooth_basalt"], c: ["cobblestone"], k: ["cobbled_deepslate"],
    e: ["dirt", "grass_block", "coarse_dirt", "dirt_with_roots", "podzol", "mycelium", "moss_block", "mud", "clay", "sand", "sandstone", "red_sand", "red_sandstone", "snow"], z: ["bedrock", "quality_of_life:colory_seed"],
    o: ["dripstone_block", "pointed_dripstone"], h: ["glow_lichen"], q: ["amethyst_block", "budding_amethyst", "calcite"], y: ["sculk", "sculk_vein", "sculk_sensor", "sculk_shrieker", "sculk_catalyst"],
    p: ["cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries", "moss_carpet", "azalea", "flowering_azalea", "big_dripleaf", "small_dripleaf_block", "hanging_roots", "spore_blossom", "vine", "brown_mushroom", "red_mushroom"],
    F: ["quality_of_life:ferrite", "quality_of_life:iron_ferrite", "quality_of_life:thermite"],
    ...Object.fromEntries(Object.entries(ORES).map(([letter, ore]) => [letter, [`${ore}_ore`, `deepslate_${ore}_ore`]])),
};
const types = Object.entries(KINDS).map(([letter, names]) => [letter, minecraft(names)]);
const known = types.flatMap(([, names]) => names);
const WORDS = 900;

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

/** All blocks in a box as letters, [x][z] and then from below. Anything unknown is an x. */
function* read(dimension, from, to) {
    const columns = Array.from({ length: to.x - from.x + 1 }, () => Array.from({ length: to.z - from.z + 1 }, () => new Array(to.y - from.y + 1).fill("x"))), strange = new Set();
    for (let x = from.x; x <= to.x; x += 16) for (let z = from.z; z <= to.z; z += 16) for (let y = from.y; y <= to.y; y += 16) {
        const box = new BlockVolume({ x, y, z }, { x: Math.min(to.x, x + 15), y: Math.min(to.y, y + 15), z: Math.min(to.z, z + 15) });
        for (const [letter, names] of types) {
            if (!dimension.containsBlock(box, { includeTypes: names }, true)) {
                // The game lists no air where there is nothing else
                if (letter !== "a" || dimension.containsBlock(box, { excludeTypes: names }, true)) continue;
            }
            for (const at of dimension.getBlocks(box, { includeTypes: names }, true).getBlockLocationIterator()) columns[at.x - from.x][at.z - from.z][at.y - from.y] = letter;
        }
        if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) for (let a = x; a <= box.to.x; a++) for (let c = z; c <= box.to.z; c++) columns[a - from.x][c - from.z].fill("a", y - from.y, box.to.y - from.y + 1);
        if (dimension.containsBlock(box, { excludeTypes: known }, true)) for (const at of dimension.getBlocks(box, { excludeTypes: known }, true).getBlockLocationIterator()) if (strange.size < 12) strange.add(dimension.getBlock(at)?.typeId);
        yield;
    }
    return { columns, strange: [...strange] };
}

/** Writes all blocks from one corner to the other into the log: column by column, each as letters with how many of them follow. */
export async function dump(t, name, from, to) {
    const { columns, strange } = await slowly(read(overworld(), from, to));
    console.info(`[LAND] begin ${name} ${from.x} ${from.y} ${from.z} ${to.x} ${to.y} ${to.z}`);
    let words = "";
    for (const row of columns) {
        for (const column of row) words += `${column.join("").replace(/(.)\1+/g, (same) => same[0] + same.length)},`;
        while (words.length > WORDS) {
            console.info(`[LAND] ${words.slice(0, WORDS)}`);
            words = words.slice(WORDS);
        }
        await system.waitTicks(1);
    }
    console.info(`[LAND] ${words}`);
    console.info(`[LAND] end ${name}`);
    if (strange.length) t.log(name, "has", strange);
}
