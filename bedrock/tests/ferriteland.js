// For the tests of the ferrite caves: a way to look at a piece of the world, and to write it into the log, so that it can be drawn.
import { BlockVolume, system, world } from "@minecraft/server";

export const overworld = () => world.getDimension("overworld");

/** Looks at a place while its land is there. */
export async function visit(t, { x, z }, far, look) {
    const areas = world.tickingAreaManager, dimension = overworld(), name = "ferrite_test";
    if (areas.hasTickingArea(name)) areas.removeTickingArea(name);
    await areas.createTickingArea(name, { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far - 1, y: 80, z: z + far - 1 } });
    try {
        for (const a of [-far, 0, far - 1]) for (const c of [-far, 0, far - 1]) await t.until(() => dimension.isChunkLoaded({ x: x + a, y: 80, z: z + c }), 400, "the land is loaded");
        return await look(dimension);
    } finally {
        areas.removeTickingArea(name);
        await t.wait(5);
    }
}
export const listed = (volume) => [...volume.getBlockLocationIterator()];
export const inBox = (a, b, types) => listed(overworld().getBlocks(new BlockVolume(a, b), { includeTypes: types }, true));

/** What is drawn in the same way, each with a letter. */
const KINDS = {
    a: ["air"], w: ["water", "flowing_water"], l: ["lava", "flowing_lava"], g: ["grass_block"], d: ["dirt", "coarse_dirt", "dirt_with_roots", "podzol"],
    k: ["cherry_log", "oak_log", "birch_log", "spruce_log"], p: ["cherry_leaves"], o: ["oak_leaves", "birch_leaves", "spruce_leaves"],
    F: ["quality_of_life:ferrite"], I: ["quality_of_life:iron_ferrite"], T: ["quality_of_life:thermite"], B: ["quality_of_life:burning_thermite"], m: ["moss_block"], v: ["cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries"],
    f: ["short_grass", "tall_grass", "dandelion", "poppy", "fern", "leaf_litter"], e: ["pink_petals"],
    i: ["pointed_dripstone", "glow_lichen", "calcite", "smooth_basalt", "amethyst_block", "budding_amethyst", "amethyst_cluster", "small_amethyst_bud", "medium_amethyst_bud", "large_amethyst_bud", "hanging_roots", "moss_carpet", "dripstone_block"],
    s: ["stone", "deepslate", "granite", "diorite", "andesite", "tuff", "gravel", "bedrock", "infested_stone", "infested_deepslate", "sand", "sandstone", "snow", "snow_layer", "clay", "raw_iron_block", "raw_copper_block",
        ...["coal", "iron", "copper", "gold", "lapis", "redstone", "diamond", "emerald"].flatMap((ore) => [`${ore}_ore`, `deepslate_${ore}_ore`])],
};
/** @type {[string, string[]][]} */
const types = Object.entries(KINDS).map(([letter, names]) => [letter, names.map((name) => (name.includes(":") ? name : `minecraft:${name}`))]);
const WORDS = 900;

/** Writes all blocks from one corner to the other into the log: column by column from below, each as letters with how many of them follow. Anything unknown is an x. */
export async function dump(t, name, from, to) {
    const high = to.y - from.y + 1;
    console.info(`[LAND] begin ${name} ${from.x} ${from.y} ${from.z} ${to.x} ${to.y} ${to.z}`);
    let words = "";
    for (let x = from.x; x <= to.x; x += 16) {
        for (let z = from.z; z <= to.z; z += 16) {
            const cells = Array.from({ length: 256 }, () => new Array(high).fill("x"));
            for (const [letter, names] of types) {
                for (const at of overworld().getBlocks(new BlockVolume({ x, y: from.y, z }, { x: x + 15, y: to.y, z: z + 15 }), { includeTypes: names }, true).getBlockLocationIterator()) cells[(at.x - x) * 16 + at.z - z][at.y - from.y] = letter;
            }
            words += "|";
            for (const column of cells) {
                let before = column[0], count = 0;
                for (const letter of [...column, ""]) {
                    if (letter === before) {
                        count++;
                        continue;
                    }
                    words += before + (count > 1 ? count : "");
                    [before, count] = [letter, 1];
                }
                words += ",";
            }
            while (words.length > WORDS) {
                console.info(`[LAND] ${words.slice(0, WORDS)}`);
                words = words.slice(WORDS);
            }
            await system.waitTicks(1);
        }
    }
    console.info(`[LAND] ${words}`);
    console.info(`[LAND] end ${name}`);
}
