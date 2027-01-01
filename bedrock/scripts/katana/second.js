// A katana in each hand: whoever gets hit by the one in the main hand gets hit by the other one a moment later.
import { EntityDamageCause, EquipmentSlot, system, world } from "@minecraft/server";
import { SLOTS } from "../armor/alloys.js";
import { distanceToBox, isVictim } from "../elementals/foes.js";
import { harm, isHarming } from "../lib/harm.js";
import { wearOut, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isAlive, isBoss, isOf, isOut, isPlayer, pvp } from "../lib/who.js";
import { isStunned } from "../lightning/stun.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").EntityHealthComponent} Health */
/** @typedef {{tick: number, slot: number, strength: number, left: number, far: number}} Hit strength: what it would do to somebody without armor. left: the health that the game wanted to leave. far: how far away the target was. */

export const KATANA = "quality_of_life:katana";
/** How many ticks the second hit comes after the first one. */
const WAIT = 3;
/** Nobody can be hurt by another click within so many ticks, only a stronger one does as much as it is stronger. That doesn't count as another hit. */
const SAFE = 10;
/** From how far a player can hit something, and how much further away the target can be by then, in blocks. */
const REACH = 3, MORE_REACH = 1.5;
/** What a katana does to somebody without armor, together with the hand that holds it. */
const DAMAGE = 7;
const CRITICAL = 1.5;
/** As good as dead. */
const LEAST = 0.5;
/** How long fire aspect burns, in seconds, and how likely thorns sting, for each level. */
const BURNS = 4, STINGS = 0.15;

/** The hits of players with two katanas that the game is just working out. @type {Map<string, Hit>} */
const hits = new Map();
/** @param {Entity} player @param {Entity} target */
const keyOf = (player, target) => `${player.id} ${target.id}`;
/** When the game began to hurt somebody. It tells what came of it later. @type {Map<string, number>} */
const began = new Map();
/** What the last hits of anybody did to somebody, added up as long as they follow each other so closely that only stronger ones count. @type {Map<string, {tick: number, did: number}>} */
const lately = new Map();
/** Whom a player has hit last, and when. @type {Map<string, {id: string, tick: number}>} */
const last = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => last.delete(playerId));
/** Whom the second hit would hurt that the game is asked about right now, and whether it may. */
const NOTHING = { id: "", allowed: false };
let asked = NOTHING;

/** @param {Player} player */
const holdsTwo = (player) => worn(player)?.typeId === KATANA && worn(player, EquipmentSlot.Offhand)?.typeId === KATANA;

/** @param {ItemStack | undefined} stack @param {string} enchantment */
const levelOf = (stack, enchantment) => stack?.getComponent("minecraft:enchantable")?.getEnchantment(enchantment)?.level ?? 0;

/** What a katana does to somebody without armor, calculated like the game does. @param {Player} player @param {ItemStack | undefined} katana @param {Entity} target */
function strengthOf(player, katana, target) {
    let damage = DAMAGE + Math.floor(levelOf(katana, "sharpness") * 1.25);
    if (isOf(target, "undead")) damage += Math.floor(levelOf(katana, "smite") * 2.5);
    if (isOf(target, "arthropod")) damage += Math.floor(levelOf(katana, "bane_of_arthropods") * 2.5);
    for (let i = player.getEffect("strength")?.amplifier ?? -1; i >= 0; i--) damage = damage * 1.3 + 1;
    for (let i = player.getEffect("weakness")?.amplifier ?? -1; i >= 0; i--) damage = Math.max(damage * 0.8 - 0.5, 0);
    return damage;
}

/** Whether a hit does half as much again. @param {Player} player */
const isCritical = (player) => player.isFalling && !player.isOnGround && !player.isInWater && !player.isClimbing && !player.isFlying && !player.hasComponent("minecraft:riding") && !player.getEffect("blindness");

/** What is left of another hit, if the armor of the target leaves this much of the first one. The game doesn't tell how good armor is. @param {number} first @param {number} left @param {number} other */
function throughSameArmor(first, left, other) {
    const taken = (1 - left / first) * 25;
    if (taken <= 0) return other * left / first;
    // Heavy blows go through it better. But no armor gets worse than a fifth of what it is
    const armor = Math.min(taken * 5, taken + first / 2);
    return other * (1 - Math.max(armor / 5, armor - other / 2) / 25);
}

/** How strong a hit has to be at least to do anything to somebody at this moment, behind the armor. @param {Entity} target */
function protectionOf(target, now = system.currentTick) {
    const { tick, did } = lately.get(target.id) ?? { tick: -SAFE, did: 0 };
    return now - tick < SAFE ? did : 0;
}

/** Whether somebody has hit somebody by hand, and no script did. @param {import("@minecraft/server").EntityDamageSource} source */
const isClick = ({ cause, damagingEntity, damagingProjectile }) => cause === EntityDamageCause.entityAttack && !damagingProjectile && damagingEntity !== undefined && damagingEntity.isValid && isPlayer(damagingEntity);

world.beforeEvents.entityHurt.subscribe(({ damageSource, hurtEntity }) => {
    began.set(hurtEntity.id, system.currentTick);
    if (isHarming() || !isClick(damageSource)) return;
    const player = /** @type {Player} */ (damageSource.damagingEntity);
    if (!holdsTwo(player)) return;
    hits.set(keyOf(player, hurtEntity), {
        tick: system.currentTick, slot: player.selectedSlotIndex,
        strength: strengthOf(player, worn(player), hurtEntity) * (isCritical(player) ? CRITICAL : 1),
        // At this moment the health has already gone down
        left: hurtEntity.getComponent("minecraft:health")?.currentValue ?? 0,
        far: distanceToBox(hurtEntity, player.getHeadLocation()),
    });
});
every(200, () => {
    const now = system.currentTick;
    for (const [key, { tick }] of hits) if (tick < now - 1) hits.delete(key);
    for (const [id, tick] of began) if (tick < now - 1) began.delete(id);
    for (const [id, { tick }] of lately) if (tick < now - SAFE) lately.delete(id);
});

// Only what really hurt somebody is followed by another hit, and not what one click breaks
world.afterEvents.entityHurt.subscribe(({ damage, damageSource, hurtEntity }) => {
    const tick = began.get(hurtEntity.id) ?? system.currentTick;
    // After a bite of a wolf, for example, the game only tells how much stronger the click was
    const did = protectionOf(hurtEntity, tick) + damage;
    lately.set(hurtEntity.id, { tick, did });
    if (!isClick(damageSource)) return;
    const player = /** @type {Player} */ (damageSource.damagingEntity), key = keyOf(player, hurtEntity), hit = hits.get(key);
    hits.delete(key);
    // The hit itself can be a tick ago
    if (!hit || hit.tick < system.currentTick - 1 || damage <= 0 || !hurtEntity.isValid || !isVictim(hurtEntity)) return;
    const before = last.get(player.id);
    if (before?.id === hurtEntity.id && hit.tick - before.tick < SAFE) return;
    last.set(player.id, { id: hurtEntity.id, tick: hit.tick });
    system.runTimeout(() => {
        if (canLand(player, hurtEntity, hit)) land(player, hurtEntity, hit, damage, did);
    }, WAIT - (system.currentTick - hit.tick));
});

/** Not if one of the katanas went somewhere else in between, or the target did, or if something protects it from a click. @param {Player} player @param {Entity} target @param {Hit} hit */
function canLand(player, target, hit) {
    return player.isValid && isVictim(player) && !player.isSleeping && !isStunned(player) && player.selectedSlotIndex === hit.slot && holdsTwo(player)
        && target.isValid && isVictim(target) && !(isPlayer(target) && (!pvp() || isOut(/** @type {Player} */ (target))))
        && player.dimension.id === target.dimension.id && distanceToBox(target, player.getHeadLocation()) <= Math.max(hit.far, REACH) + MORE_REACH;
}

/**
 * @param {Player} player @param {Entity} target @param {Hit} hit
 * @param {number} lost what the first hit did
 * @param {number} did what it would have done to somebody who wasn't hurt before
 */
function land(player, target, hit, lost, did) {
    const katana = worn(player, EquipmentSlot.Offhand), strength = strengthOf(player, katana, target);
    const health = target.getComponent("minecraft:health");
    if (!health) return;
    player.playAnimation("animation.quality_of_life.second_swing", { controller: "quality_of_life.second_swing", blendOutTime: 0.05 });
    const protection = protectionOf(target);
    let enough = Math.max(hit.strength, protection) + strength;
    // First as strong as it is, because that is what a shield has to bear. Armor can be so good that it takes a lot to be stronger than what somebody else did in between
    const landed = mayHit(player, target, [strength, enough, ...(protection > did + 0.01 ? [enough * 100] : [])]);
    playSound(player.dimension, landed ? "game.player.attack.strong" : "game.player.attack.nodamage", player.location);
    if (!landed) return;
    let damage = throughSameArmor(hit.strength, Math.min(did, hit.strength), strength);
    // Yellow hearts took the first hit. The ender dragon always loses less than the game tells
    const saved = !isBoss(target) && health.currentValue > hit.left + lost / 2;
    const isYellow = saved || damage >= health.currentValue && target.getEffect("absorption") !== undefined;
    if (isYellow) {
        damage = throughYellowHearts(target, health, damage);
        enough += strength;
    }
    const left = health.currentValue - damage;
    // If the game did it, that would also protect the target from the next click. So the health goes down without it, unless somebody dies
    if (left > 0) {
        health.setCurrentValue(left);
        wearArmor(target, strength);
        sting(target, player);
    } else kill(player, target, health, [enough, enough * 100]);
    if (target.isValid && isAlive(target)) afterHit(katana, target);
    wearOut(player, 1, EquipmentSlot.Offhand);
}

/**
 * Asks the game whether somebody who was hurt a moment ago may be hit again. Nothing happens to them yet.
 * @param {Player} player @param {Entity} target
 * @param {number[]} strengths how strong the hit is said to be, one after the other until it is stronger than the last ones
 */
function mayHit(player, target, strengths) {
    for (const strength of strengths) {
        asked = { id: target.id, allowed: false };
        const hurt = harm(target, strength, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        const { allowed } = asked;
        asked = NOTHING;
        if (allowed) return true;
        // A shield was in the way. If it was too weak, the game doesn't say so
        if (!hurt) return false;
    }
    return false;
}

/** Lets the game kill somebody, because it knows about totems, what they drop and who did it. @param {Player} player @param {Entity} target @param {Health} health @param {number[]} strengths like above */
function kill(player, target, health, strengths) {
    const before = health.currentValue;
    // Whatever gets through is enough then, and a totem leaves more
    health.setCurrentValue(LEAST);
    for (const strength of strengths) {
        harm(target, strength, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        if (!isAlive(target) || health.currentValue > LEAST) return;
    }
    health.setCurrentValue(before);
}

/** How much of a hit the yellow hearts of somebody leave for the red ones. Only the game can tell, by using them up. @param {Entity} target @param {Health} health @param {number} damage */
function throughYellowHearts(target, health, damage) {
    const red = health.currentValue;
    health.resetToMaxValue();
    // Nobody dies from this, and it is still more than the 16 yellow hearts that somebody can have. It gets through however short ago the last hit was
    const most = health.currentValue, part = Math.min(damage, most * 0.9);
    harm(target, part, { cause: EntityDamageCause.override });
    const lost = most - health.currentValue;
    health.setCurrentValue(red);
    return lost + damage - part;
}

// After everybody else who can say no. Nobody is asked any more as soon as one of them does
system.run(() => world.beforeEvents.entityHurt.subscribe((event) => {
    if (event.hurtEntity.id !== asked.id) return;
    asked.allowed = true;
    event.cancel = true;
}));

/** What the armor of a player goes through, like with any other hit. Nothing happens to an elytra. @param {Entity} target @param {number} strength */
function wearArmor(target, strength) {
    if (isPlayer(target)) for (const slot of SLOTS) if (worn(target, slot)?.typeId !== "minecraft:elytra") wearOut(/** @type {Player} */ (target), Math.max(Math.floor(strength / 4), 1), slot);
}

/** Thorns hurt whoever hits them, each time. @param {Entity} target @param {Player} player */
function sting(target, player) {
    for (const slot of SLOTS) {
        if (Math.random() < levelOf(worn(target, slot), "thorns") * STINGS) harm(player, 1 + Math.floor(Math.random() * 4), { cause: EntityDamageCause.thorns, damagingEntity: target });
    }
}

/** What the enchantments do besides more damage. @param {ItemStack | undefined} katana @param {Entity} target */
function afterHit(katana, target) {
    const burns = levelOf(katana, "fire_aspect") * BURNS, bane = levelOf(katana, "bane_of_arthropods");
    if ((target.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0) < burns * 20) target.setOnFire(burns);
    if (bane && isOf(target, "arthropod")) target.addEffect("slowness", 20 + Math.floor(Math.random() * 10 * bane));
}
