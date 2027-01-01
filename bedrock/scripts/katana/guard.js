// A katana in each hand, crossed in front of the player: for a moment they stop what a shield would stop. That costs hunger and wears them out. When the time is over, they shove enemies back, and the player has to rest.
import { Difficulty, EffectTypes, EntityDamageCause as Cause, EquipmentSlot, GameMode, system, world } from "@minecraft/server";
import { wholeDamage } from "../armor/protection.js";
import { onlyWalk } from "../armor/speed.js";
import { lentTo } from "../coffee/rush.js";
import { remember } from "../hammer/targets.js";
import { isHarming } from "../lib/harm.js";
import { isCreative, wearOut } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { every, everyPlayer } from "../lib/ticks.js";
import { normalize } from "../lib/vectors.js";
import { isAlive, isBoss } from "../lib/who.js";
import { isStunned } from "../lightning/stun.js";
import { isGuarding, setGuarding } from "./guarding.js";
import { endShow, show, showHit, showToOthers } from "./guard_looks.js";
import { hasTwo } from "./pattern.js";
import { attackerOf, breaksShields, meetsShield, wayTo } from "./shield.js";
import { shove } from "./shove.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{type: string, tick: number, before: {duration: number, amplifier: number} | undefined}} Poison An effect that somebody got while they block. before: the same effect from before that. */
/** @typedef {{tick: number, speed: Vector3, way: Vector3 | undefined}} Push What a hit may have done to the speed of a player. speed: how it was before. way: to where the hit came from. */
/**
 * @typedef {object} Guard
 * @property {Player} player
 * @property {string} dimension
 * @property {number} slot
 * @property {number} start
 * @property {number} food how much it has taken already
 * @property {number} stopped when it stopped the last hit
 * @property {boolean} burns whether the player was on fire before that
 * @property {Vector3[]} fires where the last shot that it stopped can set something on fire
 * @property {boolean} isBroken by an axe. The hit that did that is stopped, and the next one isn't
 * @property {Map<string, number>} hits when everybody who hit it did that for the last time
 * @property {Poison[]} poisons
 * @property {Push | undefined} push
 */

const TICKS = 50;
/** So long after the end they can cross them again. */
const REST = 300;
/** What each hit costs: how much it wears out each of the katanas, and how much food. */
const WEAR = 2, FOOD = 1;
/** As much food as it takes at most, no matter how many hits there are. */
const MOST_FOOD = 6;
/** A hit with so much damage costs as much as three. */
const HARD = 10, HARD_COUNTS = 3;
/** Slimes and the like hit whoever they touch again and again. That only counts as often as it would hurt somebody. */
const SAME_HIT = 10;
/** So long after a hit its push and its fire can still come, in ticks, and a push is at least so fast. */
const LATE = 2, PUSH = 0.12;
/** How hard whoever hits it is pushed back, and how high. It is only a little, so that they stay close by. */
const BACK = 0.62, UP = 0.25;
/** What a hit can leave behind. */
const POISONS = /poison|wither|slowness|weakness|hunger|fatigue|blindness|nausea|darkness|levitation|infested|oozing|weaving|wind|damage|harm/i;
const SKULLS = ["minecraft:wither_skull", "minecraft:wither_skull_dangerous"];
/** What the Shroomlord throws. */
const SPORE = "quality_of_life:shroomlord_spore";
/** The items have the same, so that everyone sees how long it still rests. */
const COOLDOWN = "quality_of_life_katana";
const SHOWN_LATE = 2;
/** For how many more ticks a player has to rest. It is there from the beginning, so that nobody gets around it by leaving. */
const LEFT = "quality_of_life:katana_rest";

/** @type {Map<string, Guard>} */
const guards = new Map();
/** Until when somebody has to rest. @type {Map<string, {player: Player, until: number}>} */
const resting = new Map();

/** What was said last, for tests. @type {Map<string, string>} */
const said = new Map();
/** Above the hotbar. @param {Player} player @param {"rests" | "rests_one" | "hungry" | "one"} what @param {string[]} [values] */
export function say(player, what, values) {
    player.onScreenDisplay.setActionBar({ translate: `quality_of_life.katana.${what}`, with: values });
    if (TESTING) said.set(player.id, [what, ...values ?? []].join(" "));
}

/** @param {Player} player */
const getsHungry = (player) => !isCreative(player) && world.getDifficulty() !== Difficulty.Peaceful;
/** What somebody has eaten, without what coffee lends them. @param {Player} player */
const foodOf = (player) => (player.getComponent("minecraft:player.hunger")?.currentValue ?? 0) - lentTo(player);
/** @param {Player} player */
const canGuard = (player) => hasTwo(player) && isAlive(player) && player.getGameMode() !== GameMode.Spectator && !player.isSleeping;

/** How many more ticks somebody has to rest. @param {Player} player */
function restOf(player) {
    const rest = resting.get(player.id), left = player.getDynamicProperty(LEFT);
    return rest ? rest.until - system.currentTick : typeof left === "number" ? left : 0;
}

/** Called when somebody uses a katana with another one in the other hand. @param {Player} player */
export function cross(player) {
    if (isGuarding(player) || !canGuard(player) || isStunned(player)) return;
    const seconds = Math.ceil(restOf(player) / 20);
    if (seconds > 0) return say(player, seconds === 1 ? "rests_one" : "rests", [`${seconds}`]);
    if (getsHungry(player) && foodOf(player) <= 0) return say(player, "hungry");
    guards.set(player.id, {
        player, dimension: player.dimension.id, slot: player.selectedSlotIndex, start: system.currentTick,
        food: 0, stopped: -LATE - 1, burns: player.hasComponent("minecraft:onfire"), fires: [], isBroken: false, hits: new Map(), poisons: [], push: undefined,
    });
    setGuarding(player.id, true);
    player.setDynamicProperty(LEFT, REST);
    onlyWalk(player, true);
    show(player);
}

/** How somebody is, for tests. What was said is only told once. @param {Player} player */
export function lookAt(player) {
    const guard = guards.get(player.id), words = said.get(player.id);
    said.delete(player.id);
    return { guards: guard !== undefined, food: guard?.food, rests: restOf(player), says: words };
}

/** @param {Guard} guard @param {boolean} [isLetDown] whether the time is over and nothing else ended it */
function end({ player }, isLetDown = false) {
    guards.delete(player.id);
    setGuarding(player.id, false);
    if (!player.isValid) return;
    onlyWalk(player, false);
    endShow(player, isLetDown);
    if (isLetDown) shove(player);
    rest(player, REST);
}

/** As if somebody had just joined, for tests. @param {Player} player */
export const forget = (player) => void resting.delete(player.id);

/** @param {Player} player @param {number} ticks */
export function rest(player, ticks) {
    resting.set(player.id, { player, until: system.currentTick + ticks });
    player.setDynamicProperty(LEFT, ticks);
    player.startItemCooldown(COOLDOWN, ticks);
}

every(1, () => {
    const now = system.currentTick;
    for (const guard of guards.values()) {
        const { dimension, player, push, slot, start } = guard;
        const isUnbroken = player.isValid && !guard.isBroken && canGuard(player) && player.dimension.id === dimension && player.selectedSlotIndex === slot;
        if (!isUnbroken || now - start >= TICKS) {
            end(guard, isUnbroken);
            continue;
        }
        onlyWalk(player, true);
        showToOthers(player, now - start);
        if (push && now <= push.tick + LATE) hold(guard, push);
        // A blaze sets somebody on fire before it hits, so it is too late to look then
        if (now <= guard.stopped + LATE) cool(guard);
        else {
            guard.burns = player.hasComponent("minecraft:onfire");
            guard.fires = [];
        }
    }
    for (const [id, { player, until }] of resting) {
        if (!player.isValid) resting.delete(id);
        else if (until <= now) {
            resting.delete(id);
            player.setDynamicProperty(LEFT, undefined);
            if (isAlive(player)) player.playSound("quality_of_life.katanas.ready");
        } else if ((until - now) % 20 === 0) {
            player.setDynamicProperty(LEFT, until - now);
            // While somebody goes to another dimension, what is shown stands still
            if (Math.abs(player.getItemCooldown(COOLDOWN) - (until - now)) > SHOWN_LATE) player.startItemCooldown(COOLDOWN, until - now);
        }
    }
});

// Whoever comes back goes on resting, and their game has forgotten it
/** @param {Player} player */
const goOn = (player) => {
    const left = guards.has(player.id) ? 0 : restOf(player);
    if (left > 0) rest(player, left);
};
everyPlayer(20, (player) => {
    if (!resting.has(player.id)) goOn(player);
});
world.afterEvents.playerSpawn.subscribe(({ player }) => goOn(player));
world.afterEvents.playerDimensionChange.subscribe(({ player }) => goOn(player));
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    guards.delete(playerId);
    setGuarding(playerId, false);
    resting.delete(playerId);
});
// With some game rules one dies and is back before that is noticed
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    const guard = guards.get(deadEntity.id);
    if (guard) end(guard);
}, { entityTypes: ["minecraft:player"] });

// What hits them

world.beforeEvents.entityHurt.subscribe((event) => {
    if (!guards.size) return;
    const { damage, damageSource, hurtEntity } = event, { cause, damagingEntity: by, damagingProjectile: shot } = damageSource;
    const guard = guards.get(hurtEntity.id);
    if (guard && stops(guard, damageSource)) {
        event.cancel = true;
        // A zombie that burns sets whoever it hits on fire
        if (cause !== Cause.fireTick) meet(guard, damageSource, damage);
    } else if (by && guards.has(by.id) && !shot && !isHarming() && (cause === Cause.entityAttack || cause === Cause.maceSmash)) {
        event.cancel = true;
    }
});

/** @param {Guard} guard @param {import("@minecraft/server").EntityDamageSource} source */
function stops(guard, source) {
    if (source.cause === Cause.fireTick) return system.currentTick <= guard.stopped + LATE && !guard.burns;
    return !guard.isBroken && meetsShield(guard.player, source);
}

/** Right before the game hurts somebody, when nothing may change yet. @param {Guard} guard @param {import("@minecraft/server").EntityDamageSource} source @param {number} damage */
function meet(guard, source, damage) {
    const { player } = guard, now = system.currentTick, attacker = attackerOf(source), last = guard.hits.get(attacker), way = wayTo(player, source), shot = source.damagingProjectile;
    const isNew = last === undefined || now - last >= SAME_HIT;
    if (isNew) guard.hits.set(attacker, now);
    // As with a shield, only the damage of the spores is stopped, and not the poison, the fire or the wind in them
    if (shot?.typeId !== SPORE) {
        if (guard.stopped !== now) guard.push = { tick: now, speed: player.getVelocity(), way };
        guard.stopped = now;
        if (shot?.isValid) guard.fires = [player.location, shot.location].filter((place) => !isFire(blockAt(player.dimension, place)));
    }
    if (breaksShields(source)) guard.isBroken = true;
    // Snowballs do nothing at all
    const counts = !isNew || damage <= 0 ? 0 : wholeDamage(damage, source.cause, player) >= HARD ? HARD_COUNTS : 1;
    // Arrows give their effect before they hit
    const poisons = guard.poisons.filter(({ tick }) => tick === now);
    const from = isNew && !shot ? source.damagingEntity : undefined;
    system.run(() => {
        if (!player.isValid) return;
        if (guard.stopped === now) cool(guard);
        for (const poison of poisons) heal(player, poison);
        if (from?.isValid) remember(player, from);
        // Not once more if they have been let down in this moment
        if (from?.isValid && way && guards.get(player.id) === guard) pushBack(from, way);
        if (isNew) showHit(player, now - guard.start);
        if (counts) pay(guard, counts);
        if (guard.isBroken && guards.get(player.id) === guard) end(guard);
    });
}

/** Puts out the fire that came with a hit, such as that of a blaze, which also sets the place on fire. @param {Guard} guard */
function cool({ burns, fires, player }) {
    if (!burns && player.hasComponent("minecraft:onfire")) player.extinguishFire();
    for (const place of fires) {
        const block = blockAt(player.dimension, place);
        if (block && isFire(block)) block.setType("minecraft:air");
    }
}
/** @param {import("@minecraft/server").Block | undefined} block */
const isFire = (block) => block?.typeId === "minecraft:fire";

/** The game tells the name of an effect, such as Wither II, and asks for its id. @param {string} name */
function idOf(name) {
    const words = name.replace(/(?<=[a-z])(?=[A-Z])/g, " ").toLowerCase().split(" ");
    while (words.length > 1 && !EffectTypes.get(words.join("_"))) words.pop();
    return words.join("_");
}

/** What the game adds right after a hit that was stopped came with it. */
world.beforeEvents.effectAdd.subscribe((event) => {
    const guard = guards.get(event.entity.id), { effectType: type } = event, tick = system.currentTick;
    if (!guard || !POISONS.test(type)) return;
    if (guard.stopped === tick || hasSkull(guard.player)) {
        event.cancel = true;
        return;
    }
    const id = idOf(type), before = guard.player.getEffect(id);
    guard.poisons = [...guard.poisons.filter((poison) => poison.tick === tick), { type: id, tick, before: before && { duration: before.duration, amplifier: before.amplifier } }];
});

/** Whether a skull of a wither hits the katanas right now. It gives its effect first and explodes afterwards. @param {Player} player */
const hasSkull = (player) => SKULLS.some((type) => player.dimension.getEntities({ type, location: player.location, maxDistance: 3 })
    .some((skull) => meetsShield(player, { cause: Cause.projectile, damagingProjectile: skull })));

/** Takes an effect away that came with a hit. @param {Player} player @param {Poison} poison */
function heal(player, { type, before }) {
    player.removeEffect(type);
    if (before) player.addEffect(type, before.duration, { amplifier: before.amplifier });
}

/** @param {Guard} guard @param {number} hits */
function pay(guard, hits) {
    const { player } = guard, hunger = player.getComponent("minecraft:player.hunger");
    if (hunger && getsHungry(player)) {
        const lost = Math.min(hits * FOOD, MOST_FOOD - guard.food, Math.max(foodOf(player), 0));
        guard.food += lost;
        if (lost) hunger.setCurrentValue(hunger.currentValue - lost);
    }
    if (!hasTwo(player)) return;
    // Both wear out, also if the first one breaks
    for (const slot of [EquipmentSlot.Mainhand, EquipmentSlot.Offhand]) if (wearOut(player, hits * WEAR, slot)) guard.isBroken = true;
}

/** As a shield does it. @param {Entity} attacker @param {Vector3} way to them */
function pushBack(attacker, { x, z }) {
    if (!isAlive(attacker) || isBoss(attacker) || attacker.typeId === "minecraft:iron_golem") return;
    const away = normalize({ x, y: 0, z });
    try {
        attacker.applyKnockback({ x: away.x * BACK, z: away.z * BACK }, UP);
    } catch { /* nothing moves it */ }
}

/** Takes back what the game or a script did to the speed of somebody whose katanas stopped it. @param {Guard} guard @param {Push} push */
function hold(guard, { speed, way }) {
    const { player } = guard, now = player.getVelocity(), x = now.x - speed.x, z = now.z - speed.z;
    const away = normalize(way ? { x: -way.x, y: 0, z: -way.z } : { x, y: 0, z });
    const far = x * away.x + z * away.z, up = player.isJumping || now.y < PUSH ? 0 : now.y - Math.max(speed.y, 0);
    if (far < PUSH && up < PUSH) return;
    guard.push = undefined;
    player.applyImpulse({ x: far < PUSH ? 0 : -away.x * far, y: up < PUSH ? 0 : -up, z: far < PUSH ? 0 : -away.z * far });
}
