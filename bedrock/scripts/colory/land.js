// A piece of land as plain numbers, so that a place for a Colory can be looked for without asking the game for every block.
import { BlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { layersWithRoom, readCells } from "../lib/cells.js";
import { AIR, KEEP, LAVA, Land, ROCK, SOFT, STRANGE, WATER } from "./search.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @param {string} names */
const words = (names) => known(...names.trim().split(/\s+/));

function makeLists() {
    const ores = words(["coal", "iron", "copper", "gold", "lapis", "redstone", "diamond", "emerald"].map((ore) => `${ore}_ore deepslate_${ore}_ore`).join(" "));
    const rocks = [...ores, ...words(`
        stone deepslate granite diorite andesite tuff gravel clay sand red_sand sandstone red_sandstone dripstone_block infested_stone infested_deepslate raw_iron_block raw_copper_block sulfur cinnabar
        dirt coarse_dirt dirt_with_roots grass_block podzol mycelium mud moss_block packed_ice calcite bedrock quality_of_life:ferrite quality_of_life:colory_seed`)];
    const ferrite = words("quality_of_life:ferrite");
    // In a ferrite cave this is natural too. Elsewhere somebody put it there, or it belongs to a monster room.
    const cobbled = words("cobblestone mossy_cobblestone cobbled_deepslate");
    /** @type {[kind: number, types: string[]][]} */
    const kinds = [
        // The light of gremlins
        [AIR, words("quality_of_life:gremlin_glow")],
        [WATER, words("water flowing_water ice seagrass kelp waterlily bubble_column")], [LAVA, words("lava flowing_lava")],
        [SOFT, words(`
            pointed_dripstone icicle glow_lichen cave_vines cave_vines_body_with_berries cave_vines_head_with_berries hanging_roots spore_blossom azalea flowering_azalea big_dripleaf small_dripleaf_block moss_carpet vine
            short_grass tall_grass fern large_fern red_mushroom brown_mushroom`)],
        [KEEP, words("quality_of_life:iron_ferrite quality_of_life:thermite")],
    ];
    return { rocks, ferrite, cobbled, kinds };
}
/** @type {ReturnType<typeof makeLists> | undefined} */
let lists;
/** The game doesn't say which blocks it has before the world is there. */
const blockLists = () => (lists ??= makeLists());

/** @param {string} [type] */
export const isRock = (type = "") => blockLists().rocks.includes(type) || blockLists().cobbled.includes(type);

/** Water and lava. */
export const wet = () => blockLists().kinds.filter(([kind]) => kind === WATER || kind === LAVA).flatMap(([, types]) => types);

/** What a dome may take the place of. */
export const replaceable = () => [...blockLists().rocks, ...blockLists().cobbled, ...blockLists().kinds.filter(([kind]) => kind === SOFT || kind === AIR).flatMap(([, types]) => types), "minecraft:air"];

/** A dome needs a cave with about 1300 open blocks in front of it. Plants may be in some of them. */
const ROOM = 800;

/** Reads a box of whole chunks as far as there are big caves. Nothing if there are none. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* readLand(dimension, from, size) {
    const land = new Land(from, size), layers = yield* layersWithRoom(dimension, land, ROOM);
    if (!layers.length) return undefined;
    const { rocks, ferrite, cobbled, kinds } = blockLists(), to = { x: from.x + size.x - 1, y: from.y + size.y - 1, z: from.z + size.z - 1 };
    const isFerrite = dimension.containsBlock(new BlockVolume(from, to), { includeTypes: ferrite }, true);
    yield* readCells(dimension, land, { air: AIR, rock: ROCK, strange: STRANGE, rocks: isFerrite ? [...rocks, ...cobbled] : rocks, kinds }, layers);
    return land;
}
