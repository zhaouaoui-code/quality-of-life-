import { world } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { everyPlayer } from "../lib/ticks.js";
import { KINDS, canGrowAt, entityOf } from "./kinds.js";
import { livingIn } from "./bodies.js";
import { wayAt } from "./growing.js";
import { WAY } from "./way_out.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const INTERVAL = 60 * 20;
/** Few, because every one of them can become a giant tree. */
const MAX_NEARBY = 2;
const NEARBY = 64;
const MIN_DISTANCE = 20;
const MAX_DISTANCE = 48;
const TRIES = 20;
/** Nobody sees one appear closer than this. */
const ALONE = 16;
/** The islands of the End where chorus grows are at least this far from the dragon. */
const OUTER_END = 700;

/**
 * Tries to add one saplinger around here. The game only adds animals by itself where its own rules want them, and these are rarer and only in forests.
 * @param {Dimension} dimension @param {Vector3} center
 */
export function spawnNear(dimension, center) {
    const { min, max } = dimension.heightRange;
    // Counted from the bottom to the top of the world, because they spawn on the surface even if the player is far below it.
    const nearby = dimension.getEntities({
        families: ["saplinger"], location: { x: center.x - NEARBY, y: min, z: center.z - NEARBY }, volume: { x: NEARBY * 2, y: max - min, z: NEARBY * 2 }, closest: MAX_NEARBY,
    });
    if (nearby.length >= MAX_NEARBY) return false;
    for (let i = 0; i < TRIES; i++) {
        const angle = Math.random() * Math.PI * 2;
        const distance = MIN_DISTANCE + Math.floor(Math.random() * (MAX_DISTANCE - MIN_DISTANCE + 1));
        const column = { x: Math.floor(center.x) + Math.round(Math.cos(angle) * distance), y: Math.floor(center.y), z: Math.floor(center.z) + Math.round(Math.sin(angle) * distance) };
        if (dimension.isChunkLoaded(column) && spawnInColumn(dimension, column)) return true;
    }
    return false;
}

/** @param {Dimension} dimension @param {Vector3} column */
function spawnInColumn(dimension, column) {
    if (dimension.id !== "minecraft:nether") {
        const ground = dimension.getBlockBelow({ ...column, y: dimension.heightRange.max - 1 }, { excludeTags: ["minecraft:leaves"], includeLiquidBlocks: true, includePassableBlocks: false });
        return ground !== undefined && spawnAt(dimension, { ...column, y: ground.y + 1 });
    }
    // The Nether has floors at many heights, so look for one near the player's.
    for (let up = 16; up >= -16; up--) if (spawnAt(dimension, { ...column, y: column.y + up })) return true;
    return false;
}

/** @param {Dimension} dimension @param {Vector3} at */
function spawnAt(dimension, at) {
    const block = blockAt(dimension, at);
    // Most places in the Nether are not worth a closer look.
    if (!block || !block.isAir && wayAt(dimension, at) !== WAY.OPEN) return false;
    const fits = KINDS.filter((kind) => canGrowAt(kind, dimension, at));
    if (fits.length === 0 || dimension.id === "minecraft:the_end" && Math.hypot(at.x, at.z) < OUTER_END) return false;
    const biome = dimension.getBiome(at).id;
    const choices = fits.filter((kind) => kind.biomes.includes(biome));
    const middle = { x: at.x + 0.5, y: at.y, z: at.z + 0.5 };
    if (choices.length === 0 || dimension.getPlayers({ location: middle, maxDistance: ALONE }).some((player) => player.getGameMode() !== "Spectator")) return false;
    if (wayAt(dimension, at) !== WAY.OPEN || wayAt(dimension, { ...at, y: at.y + 1 }) !== WAY.OPEN) return false;
    const kind = choices[Math.floor(Math.random() * choices.length)];
    dimension.spawnEntity(entityOf(kind), middle, { initialRotation: Math.random() * 360 - 180 });
    return true;
}

everyPlayer(INTERVAL, (player) => {
    if (world.gameRules.doMobSpawning && player.getGameMode() !== "Spectator") spawnNear(player.dimension, player.location);
});
