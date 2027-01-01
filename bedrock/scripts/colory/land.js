// A piece of land as plain numbers, so that a place for a Colory can be looked for without asking the game for every block.
import { BlockVolume } from "@minecraft/server";
import { known } from "../gremlins/grounds.js";
import { AIR, KEEP, LAVA, Land, ROCK, SOFT, STRANGE, WATER } from "./search.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** In blocks, and in the sections of the game. */
const CHUNK = 16;
/** @param {string} names */
const words = (names) => known(...names.trim().split(/\s+/));

function makeLists() {
    const ores = words(["coal", "iron", "copper", "gold", "lapis", "redstone", "diamond", "emerald"].map((ore) => `${ore}_ore deepslate_${ore}_ore`).join(" "));
    const rocks = [...ores, ...words(`
        stone deepslate granite diorite andesite tuff gravel clay sand red_sand sandstone red_sandstone dripstone_block infested_stone infested_deepslate raw_iron_block raw_copper_block sulfur cinnabar
        dirt coarse_dirt dirt_with_roots grass_block podzol mycelium mud moss_block bedrock quality_of_life:ferrite quality_of_life:colory_seed`)];
    const ferrite = words("quality_of_life:ferrite");
    // In a ferrite cave this is natural too. Elsewhere somebody put it there, or it belongs to a monster room.
    const cobbled = words("cobblestone mossy_cobblestone cobbled_deepslate");
    /** @type {[kind: number, types: string[]][]} */
    const kinds = [
        // The light of gremlins
        [AIR, words("quality_of_life:gremlin_glow")],
        [WATER, words("water flowing_water ice seagrass kelp waterlily bubble_column")], [LAVA, words("lava flowing_lava")],
        [SOFT, words(`
            pointed_dripstone glow_lichen cave_vines cave_vines_body_with_berries cave_vines_head_with_berries hanging_roots spore_blossom azalea flowering_azalea big_dripleaf small_dripleaf_block moss_carpet vine
            short_grass tall_grass fern large_fern red_mushroom brown_mushroom`)],
        [KEEP, words("quality_of_life:iron_ferrite quality_of_life:thermite")],
    ];
    return { rocks, ferrite, cobbled, kinds, natural: [...rocks, ...kinds.flatMap(([, types]) => types), "minecraft:air"] };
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

/** Reads a box of whole chunks. All of it has to be loaded. @param {Dimension} dimension @param {Vector3} from @param {Vector3} size */
export function* readLand(dimension, from, size) {
    const land = new Land(from, size), { cells } = land, { rocks, ferrite, cobbled, kinds, natural } = blockLists(), to = { x: from.x + size.x - 1, y: from.y + size.y - 1, z: from.z + size.z - 1 };
    const isFerrite = dimension.containsBlock(new BlockVolume(from, to), { includeTypes: ferrite }, true), rock = isFerrite ? [...rocks, ...cobbled] : rocks, usual = isFerrite ? [...natural, ...cobbled] : natural;
    /** Returns how many there are. @param {BlockVolume} box @param {import("@minecraft/server").BlockFilter} filter @param {number} kind */
    const mark = (box, filter, kind) => {
        let count = 0;
        for (const { x, y, z } of dimension.getBlocks(box, filter, true).getBlockLocationIterator()) {
            cells[land.at(x - from.x, y - from.y, z - from.z)] = kind;
            count++;
        }
        return count;
    };
    for (let x = from.x; x <= to.x; x += CHUNK) {
        for (let z = from.z; z <= to.z; z += CHUNK) {
            for (let low = from.y; low <= to.y; low = Math.floor(low / CHUNK) * CHUNK + CHUNK) {
                const box = new BlockVolume({ x, y: low, z }, { x: x + CHUNK - 1, y: Math.min(to.y, Math.floor(low / CHUNK) * CHUNK + CHUNK - 1), z: z + CHUNK - 1 });
                if (!dimension.containsBlock(box, { excludeTypes: ["minecraft:air"] }, true)) {
                    // The game lists no air where there is nothing else
                    for (let a = 0; a < CHUNK; a++) for (let c = 0; c < CHUNK; c++) cells.fill(AIR, land.at(x + a - from.x, low - from.y, z + c - from.z), land.at(x + a - from.x, box.to.y - from.y, z + c - from.z) + 1);
                    continue;
                }
                // Where there is water in some block of a section, the game calls all of its blocks air too
                if (mark(box, { includeTypes: ["minecraft:air"] }, AIR) > box.getCapacity() / 2) mark(box, { includeTypes: rock }, ROCK);
                for (const [kind, types] of kinds) if (dimension.containsBlock(box, { includeTypes: types }, true)) mark(box, { includeTypes: types }, kind);
                if (dimension.containsBlock(box, { excludeTypes: usual }, true)) mark(box, { excludeTypes: usual }, STRANGE);
                yield;
            }
        }
    }
    return land;
}
