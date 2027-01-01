// Reads a piece of the world into plain numbers, and writes a cave back into it.
import { BlockVolume, ListBlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { AIR, CAVE, DECOR, FERRITE, GRASS, IRON, LAVA, LEAVES, LOG, Land, MOSS, PETALS, PLANT, POOL, ROCK, SOIL, STRANGE, THERMITE, VINE, WATER } from "./land.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @param {string} names */
const words = (names) => names.trim().split(/\s+/);

function makeLists() {
    const ores = ["coal", "iron", "copper", "gold", "lapis", "redstone", "diamond", "emerald"].flatMap((ore) => [`${ore}_ore`, `deepslate_${ore}_ore`]);
    // What a cave may take away or turn into ferrite
    const rocks = known(...words(`
        stone deepslate granite diorite andesite tuff gravel clay sand red_sand sandstone dripstone_block infested_stone infested_deepslate raw_iron_block raw_copper_block raw_gold_block sulfur cinnabar
        quality_of_life:ferrite quality_of_life:iron_ferrite quality_of_life:thermite quality_of_life:ferrite_cave_seed`), ...ores);
    const soils = known(...words("grass_block dirt coarse_dirt dirt_with_roots podzol mycelium moss_block mud snow"));
    const plants = known(...words(`
        short_grass tall_grass fern large_fern bush firefly_bush short_dry_grass tall_dry_grass deadbush leaf_litter pink_petals wildflowers moss_carpet snow_layer red_mushroom brown_mushroom sweet_berry_bush
        dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony`));
    const woods = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry", "mangrove", "pale_oak", "poplar"];
    /** @type {[kind: number, types: string[]][]} */
    const kinds = [
        [SOIL, soils], [PLANT, plants],
        [WATER, known(...words("water flowing_water ice seagrass kelp waterlily bubble_column"))], [LAVA, known("lava", "flowing_lava")],
        [LEAVES, known(...woods.map((wood) => `${wood}_leaves`), ...words("orange_poplar_leaves red_poplar_leaves yellow_poplar_leaves azalea_leaves azalea_leaves_flowered bee_nest vine shelf_mushroom red_mushroom_block brown_mushroom_block"))],
        [LOG, known(...woods.map((wood) => `${wood}_log`), "mushroom_stem")],
        [DECOR, known(...words(`
            pointed_dripstone glow_lichen cave_vines cave_vines_body_with_berries cave_vines_head_with_berries hanging_roots spore_blossom azalea flowering_azalea big_dripleaf small_dripleaf_block
            amethyst_block budding_amethyst small_amethyst_bud medium_amethyst_bud large_amethyst_bud amethyst_cluster smooth_basalt calcite sculk sculk_vein sculk_sensor sculk_shrieker sculk_catalyst magma obsidian
            potent_sulfur sulfur_spike packed_ice blue_ice powder_snow`))],
    ];
    const natural = [...rocks, ...kinds.flatMap(([, types]) => types), "minecraft:air"];
    // What may be changed. What is no longer like that was changed by somebody else in the meantime, and stays
    const changeable = [...rocks, ...soils, ...plants, "minecraft:air"];
    return { rocks, kinds, natural, changeable };
}
/** @type {ReturnType<typeof makeLists> | undefined} */
let lists;
/** The game doesn't say which blocks it has before the world is there. */
const blockLists = () => (lists ??= makeLists());

/** In blocks, and in the sections of the game. */
const CHUNK = 16;

/** Reads a box of whole chunks. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* readLand(dimension, from, size) {
    const land = new Land(from, size), { cells, high } = land, { kinds, natural, rocks } = blockLists();
    /** Returns how many there are. @param {BlockVolume} box @param {import("@minecraft/server").BlockFilter} filter @param {number} kind */
    const mark = (box, filter, kind) => {
        let count = 0;
        for (const { x, y, z } of dimension.getBlocks(box, filter, true).getBlockLocationIterator()) {
            cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
            count++;
        }
        return count;
    };
    for (let x = from.x; x < from.x + size.x; x += CHUNK) {
        for (let z = from.z; z < from.z + size.z; z += CHUNK) {
            // Everything above the highest block is air
            let top = from.y;
            for (let a = 0; a < CHUNK; a++) {
                for (let c = 0; c < CHUNK; c++) {
                    const y = Math.min(from.y + high - 1, dimension.getTopmostBlock({ x: x + a, z: z + c })?.y ?? from.y), start = land.at(x + a - from.x, 0, z + c - from.z);
                    cells.fill(AIR, start + y - from.y + 1, start + high);
                    top = Math.max(top, y);
                }
            }
            yield;
            // The game doesn't look at empty sections, so it goes from one to the next
            for (let low = from.y; low <= top; low = Math.floor(low / CHUNK) * CHUNK + CHUNK) {
                const box = new BlockVolume({ x, y: low, z }, { x: x + CHUNK - 1, y: Math.min(top, Math.floor(low / CHUNK) * CHUNK + CHUNK - 1), z: z + CHUNK - 1 });
                if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) {
                    for (let a = 0; a < CHUNK; a++) for (let c = 0; c < CHUNK; c++) cells.fill(AIR, land.at(x + a - from.x, low - from.y, z + c - from.z), land.at(x + a - from.x, box.to.y - from.y, z + c - from.z) + 1);
                    continue;
                }
                // Where there is water in some block of a section, the game calls all of its blocks air too
                if (mark(box, { includeTypes: ["minecraft:air"] }, AIR) > box.getCapacity() / 2) mark(box, { includeTypes: rocks }, ROCK);
                for (const [kind, types] of kinds) if (dimension.containsBlock(box, { includeTypes: types }, true)) mark(box, { includeTypes: types }, kind);
                if (dimension.containsBlock(box, { excludeTypes: natural }, true)) mark(box, { excludeTypes: natural }, STRANGE);
                yield;
            }
        }
    }
    return land;
}

/** What is put where a cave wants it, in this order, so that nothing falls or loses its hold meanwhile. @type {[kind: number, type: string][]} */
const BLOCKS = [
    [FERRITE, "quality_of_life:ferrite"], [IRON, "quality_of_life:iron_ferrite"], [THERMITE, "quality_of_life:thermite"], [GRASS, "minecraft:grass_block"], [MOSS, "minecraft:moss_block"],
    [CAVE, "minecraft:air"], [POOL, "minecraft:water"], [PETALS, "minecraft:pink_petals"],
];
/** What can be put into the world in one go. */
const MOST = 2048;

/** Writes what a cave changes into the world, first whatever one sees from above. @param {Dimension} dimension @param {Land} land @param {(x: number, z: number) => boolean} isAbove */
export function* writeLand(dimension, land, isAbove) {
    const { changes, from, high, deep } = land, { changeable } = blockLists();
    /** The blocks of each kind, above and below. @type {Map<number, number[]>[]} */
    const all = [new Map(), new Map()];
    for (let column = 0; column < land.ground.length; column++) {
        const part = all[isAbove((column - column % deep) / deep, column % deep) ? 0 : 1];
        for (let i = column * high; i < column * high + high; i++) {
            if (!changes[i]) continue;
            const list = part.get(changes[i]);
            if (list) list.push(i);
            else part.set(changes[i], [i]);
        }
        if (column % 256 === 255) yield;
    }
    /** @param {number} i */
    const place = (i) => {
        const { x, y, z } = land.place(i);
        return { x: x + from.x, y: y + from.y, z: z + from.z };
    };
    for (const part of all) {
        for (const [kind, type] of BLOCKS) {
            const list = part.get(kind) ?? [];
            for (let n = 0; n < list.length; n += MOST) {
                dimension.fillBlocks(new ListBlockVolume(list.slice(n, n + MOST).map(place)), type, { blockFilter: { includeTypes: changeable }, ignoreChunkBoundErrors: true });
                yield;
            }
        }
        // Glow berries hang from the top down
        for (const i of (part.get(VINE) ?? []).reverse()) {
            if (!dimension.getBlock(place(i))?.isAir) continue;
            const isLast = changes[i - 1] !== VINE;
            dimension.setBlockType(place(i), `minecraft:cave_vines_${isLast ? "head" : "body"}_with_berries`);
        }
        yield;
    }
}
