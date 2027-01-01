// For the tests of the ferrite caves: where the game wants to put them, and a way to write a piece of the world into the log, so that it can be drawn.
import { BlockVolume, system, world } from "@minecraft/server";

// The same numbers as in gen/ferrite.py
export const SPACING = 21, SEPARATION = 10, SALT = 73190462n;
export const CHERRY = "minecraft:cherry_grove";
export const overworld = () => world.getDimension("overworld");

/** The random numbers of Java, as in scripts/lib/buildings.js. */
function chance(start) {
    let seed = BigInt.asUintN(48, start ^ 0x5DEECE66Dn);
    const next = (bits) => {
        seed = BigInt.asUintN(48, seed * 0x5DEECE66Dn + 0xBn);
        return BigInt.asIntN(32, seed >> BigInt(48 - bits));
    };
    return (bound) => {
        const number = Number(BigInt.asUintN(31, next(31)));
        return (bound & bound - 1) === 0 ? Math.floor(bound * number / 2 ** 31) : number % bound;
    };
}
/** Where a cave starts in a square of chunks. */
export function startIn(x, z, spacing = SPACING, separation = SEPARATION, salt = SALT) {
    const below = chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + BigInt(world.seed) + salt), range = spacing - separation;
    return { x: (x * spacing + below(range)) * 16, z: (z * spacing + below(range)) * 16 };
}
/** Whether a place is in a cherry grove, as well as one can tell without its land. */
export function isCherry(x, z) {
    const found = overworld().calculateClosestBiomeFromSeed({ x, y: 100, z }, CHERRY, { boundingSize: { x: 128, y: 128, z: 128 } });
    return found !== undefined && Math.hypot(found.x - x, found.z - z) < 24;
}

/** Looks at a place while its land is there. */
export async function visit(t, { x, z }, far, look) {
    const areas = world.tickingAreaManager, dimension = overworld(), name = "ferrite_test";
    if (areas.hasTickingArea(name)) areas.removeTickingArea(name);
    await areas.createTickingArea(name, { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far, y: 80, z: z + far } });
    try {
        return await look(dimension);
    } finally {
        areas.removeTickingArea(name);
        await t.wait(5);
    }
}
export const listed = (volume) => [...volume.getBlockLocationIterator()];
export const inBox = (a, b, types) => listed(overworld().getBlocks(new BlockVolume(a, b), { includeTypes: types }, true));

/** What is drawn in the same color, each with a letter. */
const KINDS = {
    a: ["air"], w: ["water", "flowing_water"], l: ["lava", "flowing_lava"], g: ["grass_block"], d: ["dirt", "coarse_dirt", "dirt_with_roots", "podzol"], k: ["cherry_log"], p: ["cherry_leaves"],
    F: ["quality_of_life:ferrite"], I: ["quality_of_life:iron_ferrite"], T: ["quality_of_life:thermite"], m: ["moss_block", "moss_carpet"], v: ["cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries"],
    f: ["pink_petals", "short_grass", "tall_grass", "dandelion", "poppy"],
    s: ["stone", "deepslate", "granite", "diorite", "andesite", "tuff", "gravel", "bedrock", "coal_ore", "iron_ore", "copper_ore", "gold_ore", "lapis_ore", "redstone_ore", "diamond_ore", "emerald_ore", "infested_stone", "infested_deepslate", "sand", "sandstone", "snow", "snow_layer", "clay",
        ...["coal", "iron", "copper", "gold", "lapis", "redstone", "diamond", "emerald"].map((ore) => `deepslate_${ore}_ore`)],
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
