import { EntityDamageCause } from "@minecraft/server";
import { worn } from "../lib/items.js";
import { normalize } from "../lib/vectors.js";
import { SLOTS, armorOf } from "./alloys.js";

// The armor of the game has toughness, and netherite holds against being pushed. Items of add-ons can't have either, so scripts do that part.

/** Protection of a helmet, a chestplate, leggings and boots. @type {Record<string, number[]>} */
const POINTS = { leather: [1, 3, 2, 1], chainmail: [2, 5, 4, 1], copper: [2, 4, 3, 1], iron: [2, 6, 5, 2], golden: [2, 5, 3, 1], diamond: [3, 8, 6, 3], netherite: [3, 8, 6, 3], turtle: [2], purest_iron: [2, 6, 5, 2] };
const PIECES = ["helmet", "chestplate", "leggings", "boots"];
/** The armor that no alloy fits. */
const OTHERS = /^(?:minecraft|quality_of_life):(leather|chainmail|purest_iron)_(helmet|chestplate|leggings|boots)$/;
/** For each piece. @type {Record<string, number>} */
const TOUGHNESS = { diamond: 2, netherite: 3 };
const SPORE_CHESTPLATE = { type: "quality_of_life:spore_chestplate", points: 7, toughness: 1 };
const PUSH_RESISTANCE = 0.1;
/** Armor helps against these. */
const CAUSES = new Set([EntityDamageCause.anvil, EntityDamageCause.blockExplosion, EntityDamageCause.campfire, EntityDamageCause.contact, EntityDamageCause.entityAttack, EntityDamageCause.entityExplosion, EntityDamageCause.fallingBlock,
    EntityDamageCause.fire, EntityDamageCause.lava, EntityDamageCause.lightning, EntityDamageCause.maceSmash, EntityDamageCause.magma, EntityDamageCause.none, EntityDamageCause.projectile, EntityDamageCause.ramAttack, EntityDamageCause.soulCampfire,
    EntityDamageCause.stalactite, EntityDamageCause.stalagmite, EntityDamageCause.thorns]);

/** Enchantments that count twice against some of them. @type {Partial<Record<EntityDamageCause, string>>} */
const SPECIAL_PROTECTION = {
    [EntityDamageCause.fire]: "fire_protection", [EntityDamageCause.lava]: "fire_protection", [EntityDamageCause.magma]: "fire_protection", [EntityDamageCause.campfire]: "fire_protection", [EntityDamageCause.soulCampfire]: "fire_protection",
    [EntityDamageCause.blockExplosion]: "blast_protection", [EntityDamageCause.entityExplosion]: "blast_protection", [EntityDamageCause.projectile]: "projectile_protection",
};

/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {{points: number, toughness: number, missing: number, steadiness: number}} Protection missing: the part of the toughness that the game does not know, because it is that of our armor. steadiness: what our netherite takes from a push. */

/** @param {(string | undefined)[]} types what somebody wears @returns {Protection} */
export function protectionOf(types) {
    const sum = { points: 0, toughness: 0, missing: 0, steadiness: 0 };
    for (const type of types) {
        if (type === SPORE_CHESTPLATE.type) {
            sum.points += SPORE_CHESTPLATE.points;
            sum.toughness += SPORE_CHESTPLATE.toughness;
            sum.missing += SPORE_CHESTPLATE.toughness;
            continue;
        }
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

/** What the alloyed netherite that somebody wears takes from a push. The game does this by itself for its own. @param {import("@minecraft/server").Entity} entity */
export const steadinessOf = (entity) => protectionOf(SLOTS.map((slot) => worn(entity, slot)?.typeId)).steadiness;

/** What is left of damage behind armor, the formula of the game. @param {number} damage @param {number} points @param {number} toughness */
const behind = (damage, points, toughness) => damage * (1 - Math.min(20, Math.max(points / 5, points - damage / (2 + toughness / 4))) / 25);

/** What Protection and its relatives let through. @param {(ItemStack | undefined)[]} armor @param {EntityDamageCause} cause */
function throughEnchantments(armor, cause) {
    const special = SPECIAL_PROTECTION[cause];
    let points = 0;
    for (const stack of armor) {
        const enchantments = stack?.getComponent("minecraft:enchantable");
        points += enchantments?.getEnchantment("protection")?.level ?? 0;
        if (special) points += 2 * (enchantments?.getEnchantment(special)?.level ?? 0);
    }
    return 1 - Math.min(20, points) / 25;
}

/** What gets through the enchantments of somebody and through Resistance. @param {import("@minecraft/server").Entity} wearer @param {EntityDamageCause} cause */
function throughOthers(wearer, cause) {
    const resistance = wearer.getEffect("resistance");
    return throughEnchantments(SLOTS.map((slot) => worn(wearer, slot)), cause) * (resistance ? Math.max(0, 0.8 - resistance.amplifier * 0.2) : 1);
}

/** How much damage was before the armor. @param {number} damage what is left of it @param {number} points @param {number} toughness @param {number} through what got past everything else */
function beforeArmor(damage, points, toughness, through) {
    let low = damage;
    let high = (damage / through) * 5 + 1;
    for (let i = 0; i < 20; i++) {
        const middle = (low + high) / 2;
        if (behind(middle, points, toughness) * through < damage) low = middle;
        else high = middle;
    }
    return low;
}

/**
 * What damage would be if the game knew the toughness of all the armor.
 * @param {Protection} protection @param {number} damage behind the armor, its enchantments and Resistance @param {EntityDamageCause} cause @param {import("@minecraft/server").Entity} wearer
 */
export function toughened({ points, toughness, missing }, damage, cause, wearer) {
    if (missing === 0 || damage <= 0 || !CAUSES.has(cause)) return damage;
    const through = throughOthers(wearer, cause);
    return through <= 0 ? damage : behind(beforeArmor(damage, points, toughness - missing, through), points, toughness) * through;
}

/** How hard a hit was before the armor and everything else took its part. @param {number} damage what the game tells @param {EntityDamageCause} cause @param {import("@minecraft/server").Entity} wearer */
export function wholeDamage(damage, cause, wearer) {
    if (damage <= 0 || !CAUSES.has(cause)) return damage;
    const { points, toughness, missing } = protectionOf(SLOTS.map((slot) => worn(wearer, slot)?.typeId)), through = throughOthers(wearer, cause);
    return through <= 0 ? damage : beforeArmor(damage, points, toughness - missing, through);
}

/** The push of a hit, in blocks per tick. Iron golems push harder than all others. */
const PUSH = { away: 0.4, up: 0.38 };
const GOLEM_PUSH = { away: 0.52, up: 0.47 };

/** Takes a part of a push away. @param {import("@minecraft/server").Entity} entity @param {import("@minecraft/server").Entity} from who or what pushed it @param {number} part */
export function steady(entity, from, part) {
    const { away, up } = from.typeId === "minecraft:iron_golem" ? GOLEM_PUSH : PUSH;
    const way = normalize({ x: entity.location.x - from.location.x, y: 0, z: entity.location.z - from.location.z });
    entity.applyImpulse({ x: -way.x * away * part, y: entity.isOnGround ? -up * part : 0, z: -way.z * away * part });
}
