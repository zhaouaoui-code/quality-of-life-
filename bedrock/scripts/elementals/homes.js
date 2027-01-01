import { BlockVolume, EntityInitializationCause, system, world } from "@minecraft/server";

/**
 * Grazes live in woodland mansions and waves in ocean monuments, and nowhere else. Packs can't add monsters to a structure, so some of the monsters that appear there are turned into them.
 */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{inhabitant: string, others: Set<string>, chance: number, alone: number, biomes?: Set<string>, size: Vector3, blocks: Record<string, number>, known: Map<string, {is: boolean, time: number}>}} Home
 * others: who is turned into the inhabitant. alone: how far away all players are from monsters that appear by themselves, and not from a spawn egg or a spawner.
 * size: how far to look for the blocks. blocks: what such a building has at least this many of. known: places that have been looked at already. */

/** How many blocks such a building has nearby was measured at real ones. What players build has far less, or not all of them. @type {Home[]} */
const HOMES = [{
    inhabitant: "quality_of_life:graze",
    others: new Set(["zombie", "zombie_villager", "zombie_villager_v2", "skeleton", "creeper", "spider", "enderman", "witch", "slime"].map((name) => `minecraft:${name}`)),
    chance: 0.3, alone: 23,
    biomes: new Set(["roofed_forest", "roofed_forest_mutated", "pale_garden"].map((name) => `minecraft:${name}`)),
    size: { x: 24, y: 12, z: 24 },
    blocks: { "minecraft:dark_oak_planks": 900, "minecraft:birch_planks": 450, "minecraft:cobblestone_wall": 20 },
    known: new Map(),
}, {
    inhabitant: "quality_of_life:wave",
    others: new Set(["minecraft:guardian"]),
    chance: 1 / 6, alone: 12,
    size: { x: 16, y: 16, z: 16 },
    blocks: { "minecraft:prismarine": 200 },
    known: new Map(),
}];

/** Places this close together are in the same building. */
const SECTION = 8;
/** A building can change, and sometimes not all of it was loaded. */
const REMEMBER_TICKS = 6000, REMEMBER = 300;

world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
    if (cause !== EntityInitializationCause.Spawned || !entity.isValid || entity.dimension.id !== "minecraft:overworld") return;
    const home = HOMES.find(({ others }) => others.has(entity.typeId));
    if (!home || Math.random() >= home.chance) return;
    const { dimension, location } = entity;
    try {
        if (dimension.getPlayers({ location, maxDistance: home.alone }).length || !isIn(home, dimension, location)) return;
        entity.remove();
        dimension.spawnEntity(home.inhabitant, location);
    } catch { /* it is at the end of what is loaded */ }
});

/** Whether a place is in such a building, or right beside it. @param {Home} home @param {Dimension} dimension @param {Vector3} place */
function isIn(home, dimension, place) {
    const { biomes, size, blocks, known } = home;
    if (biomes && !biomes.has(dimension.getBiome(place).id)) return false;
    const section = [place.x, place.y, place.z].map((n) => Math.floor(n / SECTION)).join();
    let answer = known.get(section);
    if (!answer || system.currentTick - answer.time > REMEMBER_TICKS) {
        const around = new BlockVolume({ x: place.x - size.x, y: place.y - size.y, z: place.z - size.z }, { x: place.x + size.x, y: place.y + size.y, z: place.z + size.z });
        answer = { is: Object.entries(blocks).every(([type, count]) => dimension.getBlocks(around, { includeTypes: [type] }, true).getCapacity() >= count), time: system.currentTick };
        if (known.size >= REMEMBER) known.clear();
        known.set(section, answer);
    }
    return answer.is;
}
