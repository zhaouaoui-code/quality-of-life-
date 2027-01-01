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
/** @typedef {{tick: number, slot: number, strength: number, left: number, far: number}} Hit strength: what it would do to somebody without armor. left: the health that the game wanted to leave. far: how far away the target was. */

export const KATANA = "quality_of_life:katana";
/** How many ticks the second hit comes after the first one. */
const WAIT = 3;
/** Nobody can be hurt by another click within so many ticks, only a stronger one does a little more. That doesn't count as another hit. */
const SAFE = 10;
/** From how far a player can hit something, and how much further away the target can be by then, in blocks. */
const REACH = 3, MORE_REACH = 1.5;
/** What a katana does to somebody without armor, together with the hand that holds it. */
const DAMAGE = 7;
const CRITICAL = 1.5;
/** How long fire aspect burns, in seconds, and how likely thorns sting, for each level. */
const BURNS = 4, STINGS = 0.15;

/** The hits of players with two katanas that the game is just working out. @type {Map<string, Hit>} */
const hits = new Map();
/** Whom a player has hit last, and when. @type {Map<string, {id: string, tick: number}>} */
const last = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => last.delete(playerId));
/** The second hit that the game is asked about right now. damage: what the game shall do by itself, or 0 if it shall only tell whether that is allowed. */
const NOTHING = { id: "", damage: 0, seen: false, allowed: false };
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

world.beforeEvents.entityHurt.subscribe(({ damageSource: { cause, damagingEntity, damagingProjectile }, hurtEntity }) => {
    if (cause !== EntityDamageCause.entityAttack || damagingProjectile || isHarming() || !damagingEntity?.isValid || !isPlayer(damagingEntity)) return;
    const player = /** @type {Player} */ (damagingEntity);
    if (!holdsTwo(player)) return;
    hits.set(hurtEntity.id, {
        tick: system.currentTick, slot: player.selectedSlotIndex,
        strength: strengthOf(player, worn(player), hurtEntity) * (isCritical(player) ? CRITICAL : 1),
        // At this moment the health has already gone down
        left: hurtEntity.getComponent("minecraft:health")?.currentValue ?? 0,
        far: distanceToBox(hurtEntity, player.getHeadLocation()),
    });
});
every(200, () => {
    for (const [id, { tick }] of hits) if (tick < system.currentTick - 1) hits.delete(id);
});

// Only what really hurt somebody is followed by another hit, and not what one click breaks
world.afterEvents.entityHurt.subscribe(({ damage, damageSource: { damagingEntity }, hurtEntity }) => {
    const hit = hits.get(hurtEntity.id);
    hits.delete(hurtEntity.id);
    // The hit itself can be a tick ago
    if (!hit || hit.tick < system.currentTick - 1 || damage <= 0 || !damagingEntity?.isValid || !isPlayer(damagingEntity) || !hurtEntity.isValid || !isVictim(hurtEntity)) return;
    const before = last.get(damagingEntity.id);
    if (before?.id === hurtEntity.id && hit.tick - before.tick < SAFE) return;
    last.set(damagingEntity.id, { id: hurtEntity.id, tick: hit.tick });
    system.runTimeout(() => {
        const player = /** @type {Player} */ (damagingEntity);
        if (canLand(player, hurtEntity, hit)) land(player, hurtEntity, hit, damage);
    }, WAIT - (system.currentTick - hit.tick));
});

/** Not if one of the katanas went somewhere else in between, or the target did, or if something protects it from a click. @param {Player} player @param {Entity} target @param {Hit} hit */
function canLand(player, target, hit) {
    return player.isValid && isVictim(player) && !player.isSleeping && !isStunned(player) && player.selectedSlotIndex === hit.slot && holdsTwo(player)
        && target.isValid && isVictim(target) && !(isPlayer(target) && (!pvp() || isOut(/** @type {Player} */ (target))))
        && player.dimension.id === target.dimension.id && distanceToBox(target, player.getHeadLocation()) <= Math.max(hit.far, REACH) + MORE_REACH;
}

/** @param {Player} player @param {Entity} target @param {Hit} hit @param {number} did what the first hit did */
function land(player, target, hit, did) {
    const katana = worn(player, EquipmentSlot.Offhand), strength = strengthOf(player, katana, target);
    const damage = throughSameArmor(hit.strength, did, strength);
    const health = target.getComponent("minecraft:health");
    if (!health) return;
    player.playAnimation("animation.quality_of_life.second_swing", { controller: "quality_of_life.second_swing", blendOutTime: 0.05 });
    const left = health.currentValue - damage;
    // Yellow hearts or the armor of a wolf took the first hit. The ender dragon always loses less than the game tells
    const saved = !isBoss(target) && health.currentValue > hit.left + did / 2;
    // If the game did it, that would also protect the target from the next click. So the health goes down without it, unless somebody dies or has yellow hearts, which only the game can work out
    const needsGame = saved || left <= 0;
    const landed = ask(player, target, hit.strength, strength, needsGame ? damage : 0, did);
    playSound(player.dimension, landed ? "game.player.attack.strong" : "game.player.attack.nodamage", player.location);
    if (!landed) return;
    if (!needsGame) {
        health.setCurrentValue(left);
        wearArmor(target, strength);
        sting(target, player);
    }
    if (target.isValid && isAlive(target)) afterHit(katana, target);
    wearOut(player, 1, EquipmentSlot.Offhand);
}

/**
 * Hurts somebody who was hurt a moment ago, or only finds out whether that is allowed.
 * @param {Player} player @param {Entity} target
 * @param {number} first @param {number} second what both hits would do to somebody without armor
 * @param {number} damage what the game shall take away, or 0 if it shall only tell
 * @param {number} did what the first hit did
 */
function ask(player, target, first, second, damage, did) {
    // Only what is stronger than the last hit gets through, and that one can be from somebody else
    for (let factor = 1; factor < 100; factor *= 4) {
        asked = { ...NOTHING, id: target.id, damage: damage && Math.max(damage, did * factor + 0.01) };
        harm(target, first * factor + second, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        const { seen, allowed } = asked;
        asked = NOTHING;
        if (seen) return allowed;
    }
    return false;
}
// After everybody else who has something to say about it
system.run(() => world.beforeEvents.entityHurt.subscribe((event) => {
    if (event.hurtEntity.id !== asked.id) return;
    asked.seen = true;
    asked.allowed = !event.cancel;
    if (asked.damage) event.damage = asked.damage;
    else event.cancel = true;
}));

/** What the armor of a player goes through, like with any other hit. @param {Entity} target @param {number} strength */
function wearArmor(target, strength) {
    if (isPlayer(target)) for (const slot of SLOTS) wearOut(/** @type {Player} */ (target), Math.max(Math.floor(strength / 4), 1), slot);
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
    if (bane && isOf(target, "arthropod")) target.addEffect("slowness", 20 + Math.floor(Math.random() * 10 * bane), { amplifier: 3 });
}
