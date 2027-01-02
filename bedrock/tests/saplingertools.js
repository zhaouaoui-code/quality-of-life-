// What several tests of saplingers look at.
import { BlockVolume } from "@minecraft/server";

const AROUND = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];
const isWood = (typeId) => /(_log|_wood|_roots)$/.test(typeId);
/** What no root can stand on. */
export const isLitter = (typeId) => /:(waterlily|(.*_)?torch|.*_mushroom|.*_fence|.*_slab)$/.test(typeId);
const isOpen = (typeId) => /(air|water|seagrass|grass|fern|bush|vine|propagule|carpet|leaves|litter|dandelion|poppy|orchid|snow_layer)$/.test(typeId) && !typeId.endsWith("grass_block");

/** The ends of mangrove roots that neither stand on firm ground nor lean on it, and what is below each. */
export function looseRoots(dimension, low, high) {
    const loose = [];
    for (const place of dimension.getBlocks(new BlockVolume(low, high), { includeTypes: ["minecraft:mangrove_roots"] }).getBlockLocationIterator()) {
        const near = AROUND.map(([x, y, z]) => dimension.getBlock({ x: place.x + x, y: place.y + y, z: place.z + z })?.typeId ?? "minecraft:air");
        if (near.filter(isWood).length < 2 && near.every((typeId) => isWood(typeId) || isOpen(typeId) || isLitter(typeId))) loose.push({ place, on: near[3] });
    }
    return loose;
}
