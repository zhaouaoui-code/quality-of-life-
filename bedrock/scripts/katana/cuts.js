// What the clicks of somebody with a katana in each hand do besides the hit that the game does: the small sweep of a swing, and the second and the third cut.
import { EntityDamageCause, EquipmentSlot, system, world } from "@minecraft/server";
import { distanceToBox, isVictim } from "../elementals/foes.js";
import { isHarming } from "../lib/harm.js";
import { wearOut, worn } from "../lib/items.js";
import { every } from "../lib/ticks.js";
import { isAlive, isBoss, isPlayer, isThing } from "../lib/who.js";
import { isStunned } from "../lightning/stun.js";
import { follow, play } from "./moves.js";
import { count, holdsTwo, isUnbroken } from "./pattern.js";
import { beside, canBeHurt, nearestInReach } from "./reach.js";
import { showCut, showSwing } from "./slash.js";
import { enchant, levelOf, protectionOf, strengthOf, strike } from "./strike.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./strike.js").Blow} Blow */
/** @typedef {{target: Entity, tick: number, strength: number, left: number, far: number, box: import("@minecraft/server").AABB}} Hit What the game is just working out. strength: what it would do to somebody without armor. left: the health that the game wants to leave. far: how far away the target is. */
/** @typedef {{player: Player, tick: number, reach: number, struck: Map<string, {target: Entity, blow: Blow | undefined}>}} Cuts The cuts of one click. tick: when that was. struck: who got one, and what the last one did. First comes the one that the player clicked on. */

/** How many ticks each cut comes after the one before. */
const WAIT = 3;
/** From how far a player can hit something, and how much further away somebody can be who already got a cut, in blocks. */
const REACH = 3, MORE_REACH = 1.5;
const CRITICAL = 1.5;
/** What the small sweep does, as in Java. */
const SWEEP = 1;
/** How much further a hit pushes for each level of knockback, if it does so by 1 for somebody who runs, and how high. */
const PUSH = 1.15, LIFT = 0.12, FLAT = 0.2, HIGHEST = 0.4;

/** The hits of players with two katanas that the game is just working out. @type {Map<string, Hit>} */
const hits = new Map();
/** @param {Entity} player @param {Entity} target */
const keyOf = (player, target) => `${player.id} ${target.id}`;

/** Whether a hit does half as much again. @param {Player} player */
const isCritical = (player) => player.isFalling && !player.isOnGround && !player.isInWater && !player.isClimbing && !player.isFlying && !player.hasComponent("minecraft:riding") && !player.getEffect("blindness");
/** No boat and no armor stand. Somebody who dies from the hit counts too. @param {Entity} target */
const isSomebody = (target) => !isThing(target) && target.hasComponent("minecraft:health");
/** Whether somebody has hit somebody by hand, and no script did. @param {import("@minecraft/server").EntityDamageSource} source */
const isClick = ({ cause, damagingEntity, damagingProjectile }) => cause === EntityDamageCause.entityAttack && !damagingProjectile && damagingEntity !== undefined && damagingEntity.isValid && isPlayer(damagingEntity);

world.beforeEvents.entityHurt.subscribe(({ damageSource, hurtEntity }) => {
    if (isHarming() || !isClick(damageSource)) return;
    const player = /** @type {Player} */ (damageSource.damagingEntity);
    if (!holdsTwo(player) || !isSomebody(hurtEntity)) return;
    hits.set(keyOf(player, hurtEntity), {
        target: hurtEntity, tick: system.currentTick, strength: strengthOf(player, worn(player), hurtEntity) * (isCritical(player) ? CRITICAL : 1),
        // At this moment the health has already gone down
        left: hurtEntity.getComponent("minecraft:health")?.currentValue ?? 0,
        far: distanceToBox(hurtEntity, player.getHeadLocation()), box: hurtEntity.getAABB(),
    });
});
every(200, () => {
    for (const [key, { tick }] of hits) if (tick < system.currentTick - 1) hits.delete(key);
});

// Only what really hurt somebody counts
world.afterEvents.entityHurt.subscribe(({ damage, damageSource, hurtEntity }) => {
    if (!isClick(damageSource)) return;
    const player = /** @type {Player} */ (damageSource.damagingEntity), key = keyOf(player, hurtEntity), hit = hits.get(key);
    hits.delete(key);
    // The hit itself can be a tick ago
    if (!hit || hit.tick < system.currentTick - 1 || damage <= 0) return;
    const step = count(player, hit.tick);
    if (step === undefined) return;
    follow(player, step);
    if (step) cuts(player, hit, damage, step);
    else swing(player, hit);
});

/** @param {Player} player @param {Hit} hit what the click did */
function swing(player, { target, box }) {
    // Thorns can hurt the player in between
    for (const other of beside(player, target, box)) if (!protectionOf(other) && isAlive(player)) strike(player, other, SWEEP);
    showSwing(player);
}

/** @param {Player} player @param {Hit} hit what the click did: that is the first cut @param {number} damage @param {number} more how many cuts follow */
function cuts(player, { target, tick, strength, left, far }, damage, more) {
    const health = target.isValid ? target.getComponent("minecraft:health") : undefined;
    /** @type {Blow} */
    const blow = {
        // After a bite of a wolf, for example, the click only added what it was stronger
        strength, did: Math.min(protectionOf(target), strength),
        // The ender dragon always loses less than the game tells
        isYellow: health !== undefined && !isBoss(target) && health.currentValue > left + damage / 2,
    };
    /** @type {Cuts} */
    const all = { player, tick, reach: Math.max(far, REACH), struck: new Map([[target.id, { target, blow }]]) };
    showCut(player, 0, target);
    for (let i = 1; i <= more; i++) system.runTimeout(() => cut(all, i), i * WAIT - (system.currentTick - tick));
}

/** One more cut, with the other katana or with the first one again. @param {Cuts} all @param {number} number 1 or 2 */
function cut(all, number) {
    const { player, tick, reach, struck } = all;
    if (!player.isValid || !isUnbroken(player, tick) || !isVictim(player) || player.isSleeping || isStunned(player)) return;
    /** @param {Entity} target */
    const isNear = (target) => canBeHurt(target) && player.dimension.id === target.dimension.id && distanceToBox(target, player.getHeadLocation()) <= reach + MORE_REACH;
    const target = nearestInReach(player, struck, reach) ?? [...struck.values()].find(({ target }) => isNear(target))?.target;
    play(player, number === 1 ? "cut_left" : "cut_last");
    showCut(player, number, target);
    if (!target) return;
    const slot = number === 1 ? EquipmentSlot.Offhand : EquipmentSlot.Mainhand, katana = worn(player, slot), before = struck.get(target.id)?.blow;
    // Nobody is pushed again who still flies from another hit
    const isPushed = !before && !protectionOf(target);
    const blow = strike(player, target, strengthOf(player, katana, target), before);
    struck.set(target.id, { target, blow: blow ?? before });
    if (!blow) return;
    if (target.isValid) enchant(katana, target);
    if (isPushed) push(player, katana, target);
    wearOut(player, 1, slot);
}

/** The game has already pushed them, but not as far as it does for a click. @param {Player} player @param {ItemStack | undefined} katana @param {Entity} target */
function push(player, katana, target) {
    const far = Number(player.isSprinting) + PUSH * levelOf(katana, "knockback");
    if (!far || !isAlive(target)) return;
    const x = target.location.x - player.location.x, z = target.location.z - player.location.z, length = Math.hypot(x, z) || 1;
    target.applyKnockback({ x: x / length * far, z: z / length * far }, Math.min(FLAT + LIFT * far, HIGHEST));
}
