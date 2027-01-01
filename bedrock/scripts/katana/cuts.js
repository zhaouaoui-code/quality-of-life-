// What the clicks of somebody with a katana in each hand do besides the hit that the game does: the small sweep of a swing, and the second and the third cut.
import { EntityDamageCause, EquipmentSlot, system, world } from "@minecraft/server";
import { distanceToBox, isVictim } from "../elementals/foes.js";
import { isHarming } from "../lib/harm.js";
import { wearOut, worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { isAlive, isBoss, isPlayer, isThing } from "../lib/who.js";
import { isStunned } from "../lightning/stun.js";
import { follow, play } from "./moves.js";
import { APART, LOST, count, holdsTwo, isUnbroken, stepAt } from "./pattern.js";
import { pushSoftly } from "./push.js";
import { REACH, beside, canBeHurt, isSpared, nearestInReach } from "./reach.js";
import { isMeant } from "./shove.js";
import { showCut, showSwing } from "./slash.js";
import { enchant, levelOf, protectionOf, strengthOf, strike } from "./strike.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./strike.js").Blow} Blow */
/** @typedef {{target: Entity, tick: number, strength: number, left: number, far: number, box: import("@minecraft/server").AABB, isPushed: boolean, runs: boolean, from: Vector3, isFriend: boolean, isLate: boolean}} Hit What the game is just working out. strength: what it would do to somebody without armor. left: the health that the game wants to leave. far: how far away the target is. runs: whether the player does. from: where the target stood. isFriend: whether the player can't have meant them. isLate: whether the click had to wait. */
/** @typedef {{player: Player, tick: number, reach: number, struck: Map<string, {target: Entity, blow: Blow | undefined, isFriend?: boolean}>}} Cuts The cuts of one click. tick: when that was. struck: who got one, and what the last one did. First comes the one that the player clicked on. */

/** How many ticks each cut comes after the one before. */
const WAIT = 3;
/** How much further away somebody can be who already got a cut, in blocks. */
const MORE_REACH = 1.5;
const CRITICAL = 1.5;
/** What the small sweep does, as in Java. */
const SWEEP = 1;

/** The hits of players with two katanas that the game is just working out. @type {Map<string, Hit>} */
const hits = new Map();
/** The last click of each player with two katanas that hurt somebody: whom, and when. @type {Map<string, {id: string, tick: number}>} */
const landed = new Map();
/** The players with a click that has to wait. @type {Set<string>} */
const waiting = new Set();
/** How strong such a click was, while it is done. @type {number | undefined} */
let late;
/** @param {Entity} player @param {Entity} target */
const keyOf = (player, target) => `${player.id} ${target.id}`;

/** Whether a hit does half as much again. @param {Player} player */
const isCritical = (player) => player.isFalling && !player.isOnGround && !player.isInWater && !player.isClimbing && !player.isFlying && !player.hasComponent("minecraft:riding") && !player.getEffect("blindness");
/** What the next hit of a player does to somebody without armor. @param {Player} player @param {Entity} target */
const strengthNow = (player, target) => strengthOf(player, worn(player), target) * (isCritical(player) ? CRITICAL : 1);
/** No boat and no armor stand. Somebody who dies from the hit counts too. @param {Entity} target */
const isSomebody = (target) => !isThing(target) && target.hasComponent("minecraft:health");
/** Whether somebody has hit somebody by hand, and no script did. @param {import("@minecraft/server").EntityDamageSource} source */
const isClick = ({ cause, damagingEntity, damagingProjectile }) => cause === EntityDamageCause.entityAttack && !damagingProjectile && damagingEntity !== undefined && damagingEntity.isValid && isPlayer(damagingEntity);

world.beforeEvents.entityHurt.subscribe(({ damageSource, hurtEntity }) => {
    if (isHarming() || !isClick(damageSource)) return;
    const player = /** @type {Player} */ (damageSource.damagingEntity);
    if (!holdsTwo(player) || !isSomebody(hurtEntity)) return;
    hits.set(keyOf(player, hurtEntity), {
        target: hurtEntity, tick: system.currentTick, strength: late ?? strengthNow(player, hurtEntity), isLate: late !== undefined,
        // At this moment the health has already gone down
        left: hurtEntity.getComponent("minecraft:health")?.currentValue ?? 0,
        far: distanceToBox(hurtEntity, player.getHeadLocation()), box: hurtEntity.getAABB(),
        // The game pushes nobody who was hurt a moment ago
        isPushed: !protectionOf(hurtEntity), runs: player.isSprinting, from: hurtEntity.location,
        // From now on a golem is angry, and the next click is meant
        isFriend: isSpared(player, hurtEntity) && !isMeant(player, hurtEntity),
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
    landed.set(player.id, { id: hurtEntity.id, tick: hit.tick });
    if (hit.isLate) {
        if (hurtEntity.isValid) enchant(worn(player), hurtEntity);
        wearOut(player, 1);
    }
    if (hit.isPushed) pushSoftly(player, hurtEntity, { runs: hit.runs, from: hit.from, level: levelOf(worn(player), "knockback") });
    const step = count(player, hit.tick);
    if (step === undefined) return;
    follow(player, step);
    if (step) cuts(player, hit, damage, step);
    else swing(player, hit);
});

// With a click on somebody who can't be hurt again yet the game does nothing, and only tells about it
world.afterEvents.entityHitEntity.subscribe(({ damagingEntity, hitEntity }) => {
    if (isPlayer(damagingEntity)) comeEarly(/** @type {Player} */ (damagingEntity), hitEntity);
});
if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message, sourceEntity }) => {
    // Simulated players can't click again so soon
    const target = id === "quality_of_life:katana_click" ? world.getEntity(message) : undefined;
    if (target && sourceEntity) comeEarly(/** @type {Player} */ (sourceEntity), target);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void landed.delete(playerId));

/** Whoever clicks every ten ticks loses nothing if one of these clicks was faster on its way than the one before. It comes a tick or two too early then, and waits for that long. @param {Player} player @param {Entity} target */
function comeEarly(player, target) {
    const { id, selectedSlotIndex: slot } = player, key = keyOf(player, target), last = landed.get(id), ago = system.currentTick - (last?.tick ?? 0);
    if (last?.id !== target.id || ago < APART - LOST || ago > APART + 1 || waiting.has(id) || !holdsTwo(player) || !isSomebody(target)) return;
    // The game is just working it out
    if ((hits.get(key)?.tick ?? 0) >= system.currentTick - 1) return;
    const strength = strengthNow(player, target), reach = Math.max(distanceToBox(target, player.getHeadLocation()), REACH);
    /** @param {number} tries */
    const click = (tries) => {
        const now = system.currentTick;
        // Another click can have taken its place
        if (!canCut(player) || !holdsTwo(player) || player.selectedSlotIndex !== slot || stepAt(player, now) === undefined || !isNear(player, target, reach)) return void waiting.delete(id);
        late = strength;
        try {
            target.applyDamage(strength, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        } finally {
            late = undefined;
        }
        // It can be a tick later than ten until somebody can be hurt again
        if (hits.get(key)?.tick !== now && tries > 1) system.run(() => click(tries - 1));
        else waiting.delete(id);
    };
    waiting.add(id);
    system.runTimeout(() => click(2), Math.max(APART - ago, 1));
}

/** Whether somebody still can do anything with a katana. @param {Player} player */
const canCut = (player) => player.isValid && isVictim(player) && !player.isSleeping && !isStunned(player);
/** Whether somebody who was hit from so far away can be hit once more. @param {Player} player @param {Entity} target @param {number} reach */
const isNear = (player, target, reach) => canBeHurt(target) && player.dimension.id === target.dimension.id && distanceToBox(target, player.getHeadLocation()) <= reach + MORE_REACH;

/** @param {Player} player @param {Hit} hit what the click did */
function swing(player, { target, box }) {
    // Thorns can hurt the player in between
    for (const other of beside(player, target, box)) if (!protectionOf(other) && isAlive(player) && strike(player, other, SWEEP)) pushSoftly(player, other);
    showSwing(player);
}

/** @param {Player} player @param {Hit} hit what the click did: that is the first cut @param {number} damage @param {number} more how many cuts follow */
function cuts(player, { target, tick, strength, left, far, isFriend }, damage, more) {
    const health = target.isValid ? target.getComponent("minecraft:health") : undefined;
    /** @type {Blow} */
    const blow = {
        // After a bite of a wolf, for example, the click only added what it was stronger
        strength, did: Math.min(protectionOf(target), strength),
        // The ender dragon always loses less than the game tells
        isYellow: health !== undefined && !isBoss(target) && health.currentValue > left + damage / 2,
    };
    /** @type {Cuts} */
    const all = { player, tick, reach: Math.max(far, REACH), struck: new Map([[target.id, { target, blow, isFriend }]]) };
    showCut(player, 0, target);
    for (let i = 1; i <= more; i++) system.runTimeout(() => cut(all, i), i * WAIT - (system.currentTick - tick));
}

/** One more cut, with the other katana or with the first one again. @param {Cuts} all @param {number} number 1 or 2 */
function cut(all, number) {
    const { player, tick, reach, struck } = all;
    if (!canCut(player) || !isUnbroken(player, tick)) return;
    const target = nearestInReach(player, struck, reach) ?? [...struck.values()].find(({ target, isFriend }) => !isFriend && isNear(player, target, reach))?.target;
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
    if (isPushed) pushSoftly(player, target, { runs: player.isSprinting, level: levelOf(katana, "knockback") });
    wearOut(player, 1, slot);
}
