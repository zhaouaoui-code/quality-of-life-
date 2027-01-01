import { EntityDamageCause } from "@minecraft/server";
import { normalize, times } from "../lib/vectors.js";
import { armorOf } from "./alloys.js";

// The armor of the game has toughness, and netherite holds against being pushed. Items of add-ons can't have either, so scripts do that part.

/** Protection of a helmet, a chestplate, leggings and boots. @type {Record<string, number[]>} */
const POINTS = { leather: [1, 3, 2, 1], chainmail: [2, 5, 4, 1], copper: [2, 4, 3, 1], iron: [2, 6, 5, 2], golden: [2, 5, 3, 1], diamond: [3, 8, 6, 3], netherite: [3, 8, 6, 3], turtle: [2] };
const PIECES = ["helmet", "chestplate", "leggings", "boots"];
/** The armor that no alloy fits. */
const OTHERS = /^minecraft:(leather|chainmail)_(helmet|chestplate|leggings|boots)$/;
/** For each piece. @type {Record<string, number>} */
const TOUGHNESS = { diamond: 2, netherite: 3 };
const PUSH_RESISTANCE = 0.1;
/** Armor helps against these. */
const CAUSES = new Set([EntityDamageCause.anvil, EntityDamageCause.blockExplosion, EntityDamageCause.campfire, EntityDamageCause.contact, EntityDamageCause.entityAttack, EntityDamageCause.entityExplosion, EntityDamageCause.fallingBlock,
    EntityDamageCause.fire, EntityDamageCause.lava, EntityDamageCause.lightning, EntityDamageCause.maceSmash, EntityDamageCause.magma, EntityDamageCause.none, EntityDamageCause.projectile, EntityDamageCause.ramAttack, EntityDamageCause.soulCampfire,
    EntityDamageCause.stalactite, EntityDamageCause.stalagmite, EntityDamageCause.thorns]);

/** @typedef {{points: number, toughness: number, missing: number, steadiness: number}} Protection missing: the part of the toughness that the game does not know. steadiness: what our netherite takes from a push. */

/** @param {(string | undefined)[]} types what somebody wears @returns {Protection} */
export function protectionOf(types) {
    const sum = { points: 0, toughness: 0, missing: 0, steadiness: 0 };
    for (const type of types) {
        const other = OTHERS.exec(type ?? "");
        const { alloy, material, piece } = armorOf(type) ?? { alloy: undefined, material: other?.[1] ?? "", piece: other?.[2] ?? "" };
        if (!material) continue;
        const toughness = TOUGHNESS[material] ?? 0;
        sum.points += POINTS[material][PIECES.indexOf(piece)];
        sum.toughness += toughness;
        if (!alloy) continue;
        sum.missing += toughness;
        if (material === "netherite") sum.steadiness += PUSH_RESISTANCE;
    }
    return sum;
}

/** What is left of damage behind armor, the formula of the game. @param {number} damage @param {number} points @param {number} toughness */
const behind = (damage, points, toughness) => damage * (1 - Math.min(20, Math.max(points / 5, points - damage / (2 + toughness / 4))) / 25);

/** What damage would be if the game knew the toughness of all the armor. @param {Protection} protection @param {number} damage behind the armor @param {EntityDamageCause} cause */
export function toughened({ points, toughness, missing }, damage, cause) {
    if (missing === 0 || damage <= 0 || !CAUSES.has(cause)) return damage;
    // how much it was before the armor
    let low = damage;
    let high = damage * 5 + 1;
    for (let i = 0; i < 20; i++) {
        const middle = (low + high) / 2;
        if (behind(middle, points, toughness - missing) < damage) low = middle;
        else high = middle;
    }
    return behind(low, points, toughness);
}

/** The push of a hit, in blocks per tick. */
const PUSH = 0.52;

/** Takes a part of a push away. @param {import("@minecraft/server").Entity} entity @param {import("@minecraft/server").Vector3} from where the push came from @param {number} part */
export function steady(entity, from, part) {
    const way = normalize({ x: entity.location.x - from.x, y: 0, z: entity.location.z - from.z });
    entity.applyImpulse(times(way, -PUSH * part));
}
