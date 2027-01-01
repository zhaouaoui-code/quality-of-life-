import { BlockPermutation, EquipmentSlot, ItemStack, MolangVariableMap, system } from "@minecraft/server";
import { mayBuild, wearOut, worn } from "../lib/items.js";
import { playSound, showParticle } from "../lib/places.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

export const CHIPPER = "quality_of_life:obsidian_chipper";
export const CHIPPED = "quality_of_life:chipped_obsidian";
export const CHIP = "quality_of_life:obsidian_chip";
const CHIPS = "quality_of_life:chips";
/** One chip in so many ticks. */
const PAUSE = 8;
/** A block gives at least and at most so many chips. */
export const MIN_CHIPS = 9;
const MAX_CHIPS = 12;
/** Which chip takes each of the 4x4x4 pieces of the block, as a hex digit: along x, then z, then up. */
const PIECES = "bbbabccaccca8cc566b46cca8caa885526642c77899733512244297439713311";
/** @type {Record<string, Vector3>} */
const FACES = { Up: { x: 0, y: 1, z: 0 }, Down: { x: 0, y: -1, z: 0 }, North: { x: 0, y: 0, z: -1 }, South: { x: 0, y: 0, z: 1 }, East: { x: 1, y: 0, z: 0 }, West: { x: -1, y: 0, z: 0 } };

/** When each player took the last chip. @type {Map<string, number>} */
const lastChip = new Map();

/** How many chips have been taken, or -1 if it is no obsidian. @param {BlockPermutation} permutation */
export function chipsTaken(permutation) {
    if (permutation.type.id === "minecraft:obsidian") return 0;
    return permutation.type.id === CHIPPED ? Number(permutation.getAllStates()[CHIPS]) : -1;
}

/** Little pieces of obsidian fly around. @param {Dimension} dimension @param {Vector3} location @param {number} amount @param {number} spread */
export function splinter(dimension, location, amount, spread) {
    const variables = new MolangVariableMap();
    variables.setFloat("variable.amount", amount);
    variables.setFloat("variable.spread", spread);
    showParticle(dimension, "quality_of_life:obsidian_splinters", location, variables);
}

/** Holding the button calls this again and again. @param {Player} player @param {Block | undefined} block @param {string} face @param {Vector3} aim where the block was hit, seen from its corner */
export function chip(player, block, face, aim) {
    if (!block?.isValid || worn(player, EquipmentSlot.Mainhand)?.typeId !== CHIPPER || !mayBuild(player)) return;
    const taken = chipsTaken(block.permutation);
    const now = system.currentTick;
    if (taken < 0 || now - (lastChip.get(player.id) ?? -PAUSE) < PAUSE) return;
    lastChip.set(player.id, now);
    const { dimension, location } = block;
    const chips = taken + 1;
    // it lasts 9, 10, 11 or 12 chips, each equally often
    const gone = chips >= MIN_CHIPS && Math.floor(Math.random() * (MAX_CHIPS - chips + 1)) === 0;
    const middle = { x: location.x + 0.5, y: location.y + 0.5, z: location.z + 0.5 };
    if (gone) {
        block.setType("minecraft:air");
        splinter(dimension, middle, 60, 0.45);
        playSound(dimension, "dig.stone", middle, { pitch: 0.8 });
    } else block.setPermutation(BlockPermutation.resolve(CHIPPED, { [CHIPS]: chips }));
    const hit = nearestPiece(taken, aim);
    splinter(dimension, { x: location.x + hit.x, y: location.y + hit.y, z: location.z + hit.z }, 14, 0.12);
    playSound(dimension, "dig.deepslate", middle, { volume: 0.8, pitch: 1.3 + Math.random() * 0.3 });
    playSound(dimension, "break.amethyst_cluster", middle, { volume: 0.5, pitch: 0.6 + Math.random() * 0.2 });
    popFrom(dimension, middle, FACES[face] ?? FACES.Up);
    player.playAnimation("animation.quality_of_life.chip", { blendOutTime: 0.05 });
    wearOut(player);
}

/** The splinters fly from the obsidian itself, which may be a little behind the edge of the block. @param {number} taken @param {Vector3} aim @returns {Vector3} */
function nearestPiece(taken, aim) {
    let best = aim;
    let nearest = Infinity;
    for (let i = 0; i < PIECES.length; i++) {
        if (parseInt(PIECES[i], 16) <= taken) continue;
        const near = (/** @type {number} */ at, /** @type {number} */ piece) => Math.min(Math.max(at, piece / 4), (piece + 1) / 4);
        const point = { x: near(aim.x, i % 4), y: near(aim.y, Math.floor(i / 16)), z: near(aim.z, Math.floor(i / 4) % 4) };
        const distance = Math.hypot(point.x - aim.x, point.y - aim.y, point.z - aim.z);
        if (distance < nearest) [best, nearest] = [point, distance];
    }
    return best;
}

/** A chip falls out of the side that was hit. @param {Dimension} dimension @param {Vector3} middle @param {Vector3} way */
function popFrom(dimension, middle, way) {
    const sideways = (/** @type {number} */ side) => (side === 0 ? (Math.random() - 0.5) * 0.5 : side * 0.65);
    const item = dimension.spawnItem(new ItemStack(CHIP), { x: middle.x + sideways(way.x), y: middle.y + sideways(way.y) - 0.1, z: middle.z + sideways(way.z) });
    item.clearVelocity();
    const push = (/** @type {number} */ side) => (side === 0 ? (Math.random() - 0.5) * 0.2 : side * 0.1);
    item.applyImpulse({ x: push(way.x), y: way.y === 0 ? Math.random() * 0.1 : way.y * 0.1, z: push(way.z) });
}

/** @param {string} playerId */
export const forgetChips = (playerId) => void lastChip.delete(playerId);
