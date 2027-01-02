// Reads a piece of the world into plain numbers, and writes a cave back into it.
import { ListBlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { readCells } from "../lib/cells.js";
import { add, middle } from "../lib/vectors.js";
import { AIR, BUILT, CAVE, COBBLE, DECOR, FERRITE, GRASS, IRON, IS_OPEN, LAID, LAVA, LEAVES, LOG, Land, MOSS, MOSSY, ORE, ORES, PETALS, PLANT, POOL, ROCK, SOFT, SOIL, STRANGE, THERMITE, VINE, WATER } from "./land.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @param {string} names */
const words = (names) => names.trim().split(/\s+/);

function makeLists() {
    const ores = ORES.flatMap((ore) => [`${ore}_ore`, `deepslate_${ore}_ore`]);
    // What a cave may take away or turn into ferrite
    const rocks = known(...words(`
        stone deepslate granite diorite andesite tuff gravel sand red_sand sandstone infested_stone infested_deepslate raw_iron_block raw_copper_block raw_gold_block
        quality_of_life:ferrite quality_of_life:ferrite_cave_seed`), ...ores);
    const soils = known(...words("grass_block dirt coarse_dirt podzol mycelium mud snow")), softs = known(...words("moss_block pale_moss_block dirt_with_roots clay"));
    const iron = known("quality_of_life:iron_ferrite"), thermite = known("quality_of_life:thermite"), glow = known("quality_of_life:gremlin_glow"), plants = known(...words(`
        short_grass tall_grass fern large_fern bush firefly_bush short_dry_grass tall_dry_grass deadbush leaf_litter pink_petals wildflowers red_shrub moss_carpet pale_moss_carpet open_eyeblossom closed_eyeblossom snow_layer red_mushroom brown_mushroom sweet_berry_bush
        dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony`));
    const woods = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry", "mangrove", "pale_oak", "poplar"];
    /** @type {[kind: number, types: string[]][]} */
    const kinds = [
        // What a cave already had when the world was closed
        [IRON, iron], [THERMITE, thermite],
        // The light of gremlins that are there already
        [AIR, glow], [SOIL, soils], [SOFT, softs], [PLANT, plants],
        [WATER, known(...words("water flowing_water ice seagrass kelp waterlily bubble_column"))], [LAVA, known("lava", "flowing_lava")],
        [LEAVES, known(...woods.map((wood) => `${wood}_leaves`), ...words("orange_poplar_leaves red_poplar_leaves yellow_poplar_leaves azalea_leaves azalea_leaves_flowered bee_nest vine pale_hanging_moss resin_clump shelf_mushroom red_mushroom_block brown_mushroom_block quality_of_life:coffee_leaves"))],
        [LOG, known(...woods.map((wood) => `${wood}_log`), "mushroom_stem", "creaking_heart", "quality_of_life:coffee_log")],
        [DECOR, known(...words(`
            pointed_dripstone glow_lichen cave_vines cave_vines_body_with_berries cave_vines_head_with_berries hanging_roots spore_blossom azalea flowering_azalea big_dripleaf small_dripleaf_block
            small_amethyst_bud medium_amethyst_bud large_amethyst_bud amethyst_cluster sculk_vein sculk_sensor sculk_shrieker potent_sulfur sulfur_spike powder_snow
            web oak_fence dark_oak_fence iron_chain chain mob_spawner chest`))],
        [BUILT, known(...words(`
            dripstone_block sulfur cinnabar amethyst_block budding_amethyst smooth_basalt calcite sculk sculk_catalyst magma obsidian packed_ice blue_ice
            oak_planks dark_oak_planks cobblestone mossy_cobblestone`))],
        [LAID, known(...words("rail golden_rail detector_rail activator_rail torch"))],
    ];
    // What can be changed, and what it still has to be then. What is no longer like that was changed by somebody else in the meantime, and stays: a shaft isn't filled, and earth that was put somewhere isn't taken away
    const open = [...plants, ...glow, "minecraft:air"];
    const same = new Map([[ROCK, rocks], [SOIL, soils], [SOFT, softs], [AIR, open], [PLANT, open], [IRON, iron], [THERMITE, thermite]]);
    return { rocks, kinds, same };
}
/** @type {ReturnType<typeof makeLists> | undefined} */
let lists;
/** The game doesn't say which blocks it has before the world is there. */
const blockLists = () => (lists ??= makeLists());

/** Reads a box of whole chunks. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* readLand(dimension, from, size) {
    const land = new Land(from, size), { kinds, rocks } = blockLists();
    yield* readCells(dimension, land, { air: AIR, rock: ROCK, strange: STRANGE, rocks, kinds });
    land.found = land.cells.slice();
    return land;
}

/** What is put where a cave wants it, in this order, so that nothing falls or loses its hold meanwhile. The last one is for below height 0. @type {[kind: number, type: string, deep?: string][]} */
const BLOCKS = [
    [FERRITE, "quality_of_life:ferrite"], [IRON, "quality_of_life:iron_ferrite"], [THERMITE, "quality_of_life:thermite"], [GRASS, "minecraft:grass_block"], [MOSS, "minecraft:moss_block"],
    [COBBLE, "minecraft:cobblestone", "minecraft:cobbled_deepslate"], [MOSSY, "minecraft:mossy_cobblestone", "minecraft:cobbled_deepslate"],
    ...ORES.map((ore, n) => /** @type {[number, string, string]} */ ([ORE + n, `minecraft:${ore}_ore`, `minecraft:deepslate_${ore}_ore`])),
    [VINE, "minecraft:air"], [CAVE, "minecraft:air"], [POOL, "minecraft:water"], [PETALS, "minecraft:pink_petals"],
];
/** What can be put into the world in one go. */
const MOST = 512;

/** How many of the places that one sees are looked at: the highest, and some of the others, above and below. */
const LOOKS = 24;
/** How far around its opening or its spike one sees from above what a cave changes. */
const SHOWN = 10;

/**
 * Everything that a cave changes.
 * all: the blocks of each kind, first those that one sees from above. visible: places in the world right beside some of them, in the open. Whoever sees one of those would see it change.
 * @param {Land} land @param {{x: number, z: number}} [sign] where one sees from above that there is a cave
 */
export function* listChanges(land, sign) {
    const { changes, from, high, deep, steps } = land, parts = new Uint8Array(land.ground.length).fill(1);
    if (sign) for (let a = -SHOWN; a <= SHOWN; a++) for (let c = -SHOWN; c <= SHOWN; c++) if (Math.hypot(a, c) < SHOWN) parts[Math.round(sign.x + a) * deep + Math.round(sign.z + c)] = 0;
    /** @type {Map<number, number[]>[]} */
    const all = [new Map(), new Map()];
    /** @type {number[][]} */
    const beside = [[], []];
    for (const [kind] of BLOCKS) {
        /** @type {number[][]} */
        const lists = [[], []];
        // From the top down. Otherwise gravel falls into what is half dug, and stands on the floor in the end
        for (let i = changes.lastIndexOf(kind), n = 0; i > 0; i = changes.lastIndexOf(kind, i - 1)) {
            const part = parts[Math.floor(i / high)];
            lists[part].push(i);
            if (++n % 1024 === 0) yield;
            // There are so many below that a few of them are enough
            if (part && n % 8) continue;
            // What gets something new in the open is seen itself
            const open = IS_OPEN[land.cells[i]] ? 0 : steps.find((step) => !changes[i + step] && land.isOpen(i + step));
            if (open !== undefined) beside[part].push(i + open);
        }
        for (const [part, list] of lists.entries()) if (list.length) all[part].set(kind, list);
        yield;
    }
    /** Some of a list, from all parts of it. @param {number[]} list @param {number} many */
    const few = (list, many) => list.filter((_, n) => n % Math.ceil(list.length / many) === 0);
    const [near, far] = beside, sorted = [...near].sort((a, b) => b % high - a % high);
    // The highest are those that one sees from afar: a whole spike, and the edge of an opening
    return { all, visible: [...sorted.slice(0, LOOKS), ...few(sorted.slice(LOOKS), LOOKS), ...few(far, LOOKS)].map((i) => middle(add(land.place(i), from))) };
}

/** Writes what a cave changes into the world, first whatever one sees from above. @param {Dimension} dimension @param {Land} land @param {{all: Map<number, number[]>[]}} changes @param {Record<number, string>} greens what grows in this biome instead of moss and petals */
export function* writeLand(dimension, land, { all }, greens) {
    const { changes, found, from } = land, { same } = blockLists();
    /** @param {number} i */
    const place = (i) => add(land.place(i), from);
    for (const part of all) {
        for (const [kind, type, deep = type] of BLOCKS) {
            const list = part.get(kind) ?? [];
            for (const [was, includeTypes] of same) {
                /** @type {Vector3[]} */
                let some = [];
                for (const [n, i] of list.entries()) {
                    if (n % 2048 === 2047) yield;
                    if (found[i] === was) some.push(place(i));
                    if (some.length < MOST && n < list.length - 1) continue;
                    for (const [name, places] of /** @type {[string, Vector3[]][]} */ (deep === type ? [[greens[kind] ?? type, some]] : [[type, some.filter(({ y }) => y >= 0)], [deep, some.filter(({ y }) => y < 0)]])) {
                        if (places.length) dimension.fillBlocks(new ListBlockVolume(places), name, { blockFilter: { includeTypes }, ignoreChunkBoundErrors: true });
                    }
                    some = [];
                    yield;
                }
            }
        }
        for (const i of part.get(VINE) ?? []) {
            if (!dimension.getBlock(place(i))?.isAir) continue;
            const isLast = changes[i - 1] !== VINE;
            dimension.setBlockType(place(i), `minecraft:cave_vines_${isLast ? "head" : "body"}_with_berries`);
        }
        yield;
    }
}
