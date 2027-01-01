// Whoever was struck by a charged weapon or stopped by an electrified floor can't walk, fly, swim or attack for a moment, only fall.
import { EntityDamageCause, InputPermissionCategory, system, world } from "@minecraft/server";
import { isUnhurt } from "../katana/unhurt.js";
import { showMessage } from "../lib/bar.js";
import { isHarming } from "../lib/harm.js";
import { playSound } from "../lib/places.js";
import { every, everyPlayer } from "../lib/ticks.js";
import { isAlive, isBoss, isPlayer, isThing } from "../lib/who.js";
import { show, sparks } from "./looks.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{entity: Entity, since: number, until: number, at: Vector3, id: string}} Stunned at: where it has to stay, and id: of the dimension that is in. */

/** How long a charged weapon stuns: one and a half seconds. */
const SHOCK = 30;
/** How long they can't be stunned again after that: three seconds. Otherwise the first blow would decide every fight. */
const RECOVERY = 60;
/** How long an electrified floor stops somebody: half a second. */
const FREEZE = 10;
/** So long a player can still be on the way to the place where the server stops them. */
const LATE = 5;
/** From farther away nobody is brought back: something else has taken them there, and nobody falls that far in a tick. */
const FAR = 4;
/** They don't fall down when they stop flying. */
const FLOATS = new Set(["minecraft:phantom", "minecraft:ghast", "minecraft:happy_ghast", "minecraft:vex", "minecraft:allay"]);
/** They can run away from a stun with their own teleporting, so they are brought back from everywhere. */
const TELEPORTS = new Set(["minecraft:enderman", "minecraft:shulker"]);
/** A player whose way to move was taken, in case the world is closed before it is given back. */
const HELD = "quality_of_life:held";

/** @type {Map<string, Stunned>} */
export const stunned = new Map();
/** The ticks from which on somebody can be stunned again, and stopped by a floor again. @type {Map<string, number>} */
const recovered = new Map();
/** @type {Map<string, number>} */
const thawed = new Map();
/** Over whom lightning runs, and how long. @type {Map<string, {entity: Entity, until: number, next: number}>} */
const arcs = new Map();

/** Whether somebody is stunned right now. @param {Entity} entity */
export const isStunned = (entity) => stunned.has(entity.id);

/** Whether a charged weapon stuns this. Bosses only feel the blow, and so does everyone who has just been stunned. Nothing stops somebody who dashes with two katanas. @param {Entity} entity */
export const canStun = (entity) => entity.hasComponent("minecraft:health") && !isThing(entity) && !isBoss(entity) && !isUnhurt(entity) && (recovered.get(entity.id) ?? 0) <= system.currentTick;

/** Stuns somebody for one and a half seconds, and what they ride too, or it would carry them on. @param {Entity} target */
export function stun(target) {
    const until = system.currentTick + SHOCK;
    for (let entity = /** @type {Entity | undefined} */ (target), i = 0; entity && i < 5; entity = entity.getComponent("minecraft:riding")?.entityRidingOn, i++) {
        if (!isAlive(entity) || isBoss(entity)) continue;
        stop(entity, until);
        recovered.set(entity.id, until + RECOVERY);
        if (isPlayer(entity)) showMessage(/** @type {Player} */ (entity), { rawtext: [{ text: "§b" }, { translate: "effect.quality_of_life.shocked" }] });
    }
    showArcs(target, SHOCK);
}

/**
 * Stops somebody for half a second, unless a floor or a weapon did that a moment ago. Weapons don't care about it: they can still stun whoever a floor has stopped.
 * @param {Entity} target @param {number} pause for how many ticks no floor can stop them again after that. Otherwise nobody would get off it.
 */
export function freeze(target, pause) {
    const now = system.currentTick;
    if (!canStun(target) || (thawed.get(target.id) ?? 0) > now) return;
    stop(target, now + FREEZE);
    thawed.set(target.id, now + FREEZE + pause);
    showArcs(target, FREEZE);
}

/** Lets lightning run over somebody. @param {Entity} entity @param {number} ticks */
export function showArcs(entity, ticks) {
    const body = measure(entity);
    if (!body) return;
    const { center, width, height } = body, now = system.currentTick;
    sparks(entity.dimension, center, 10, width / 2 + 0.15, height / 2);
    playSound(entity.dimension, "quality_of_life.shock", center, { volume: 0.4, pitch: 1.6 + Math.random() * 0.3 });
    const until = Math.max(arcs.get(entity.id)?.until ?? 0, now + ticks);
    arcs.set(entity.id, { entity, until, next: now });
}

/** @param {Entity} entity */
function measure(entity) {
    try {
        const { center, extent } = entity.getAABB();
        return { center, width: Math.max(extent.x, extent.z) * 2, height: extent.y * 2 };
    } catch {
        return undefined;
    }
}

/** @param {Entity} entity @param {number} until */
function stop(entity, until) {
    const now = system.currentTick, known = stunned.get(entity.id);
    if (known) {
        known.until = Math.max(known.until, until);
    } else {
        stunned.set(entity.id, { entity, since: now, until, at: entity.location, id: entity.dimension.id });
        if (isPlayer(entity)) holdPlayer(/** @type {Player} */ (entity));
    }
    // It ends by itself, even if nobody is there any more to end it
    if (!isPlayer(entity)) entity.addEffect("slowness", until - now, { amplifier: 255, showParticles: false });
}

// Players

/** Who is using an item right now, such as drawing a bow. @type {Set<string>} */
const using = new Set();
world.afterEvents.itemStartUse.subscribe(({ source }) => void using.add(source.id));
world.afterEvents.itemStopUse.subscribe(({ source }) => void using.delete(source.id));

/** @param {Player} player */
function holdPlayer(player) {
    if (using.has(player.id)) {
        // Only another item in the hand makes them stop, and a moment of that is enough
        const slot = player.selectedSlotIndex;
        player.selectedSlotIndex = (slot + 1) % 9;
        system.run(() => {
            if (player.isValid) player.selectedSlotIndex = slot;
        });
    }
    const { inputPermissions: may } = player;
    // If something else doesn't let them move, they don't get that back afterwards
    if (may.isPermissionCategoryEnabled(InputPermissionCategory.Movement)) {
        player.setDynamicProperty(HELD, true);
        may.setPermissionCategory(InputPermissionCategory.Movement, false);
    }
    // Takes the speed that they still have
    if (!player.hasComponent("minecraft:riding")) player.teleport(player.location);
}

/** @param {Player} player */
function letGo(player) {
    if (!player.getDynamicProperty(HELD)) return;
    player.inputPermissions.setPermissionCategory(InputPermissionCategory.Movement, true);
    player.setDynamicProperty(HELD, undefined);
}

/** @param {Entity} entity */
function release(entity) {
    stunned.delete(entity.id);
    if (entity.isValid && isPlayer(entity)) letGo(/** @type {Player} */ (entity));
}

// Nobody may stay held: not after coming back, not after death, and not if something went wrong
everyPlayer(20, (player) => {
    if (!stunned.has(player.id)) letGo(player);
});
world.afterEvents.playerSpawn.subscribe(({ player }) => {
    forget(player.id);
    release(player);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    stunned.delete(playerId);
    forget(playerId);
});
/** Whoever comes back from death was not struck. @param {string} id */
function forget(id) {
    recovered.delete(id);
    thawed.delete(id);
    arcs.delete(id);
    using.delete(id);
}

/** @param {{cancel: boolean}} event @param {Entity | undefined} entity */
function refuse(event, entity) {
    if (entity && stunned.has(entity.id)) event.cancel = true;
}
world.beforeEvents.itemUse.subscribe((event) => refuse(event, event.source));
world.beforeEvents.playerBreakBlock.subscribe((event) => refuse(event, event.player));
world.beforeEvents.playerInteractWithBlock.subscribe((event) => refuse(event, event.player));
world.beforeEvents.playerInteractWithEntity.subscribe((event) => refuse(event, event.player));

// Blows and shots of those who are stunned

const BLOWS = new Set([EntityDamageCause.entityAttack, EntityDamageCause.ramAttack, EntityDamageCause.maceSmash, EntityDamageCause.contact, EntityDamageCause.sonicBoom]);
world.beforeEvents.entityHurt.subscribe((event) => {
    const { cause, damagingEntity, damagingProjectile } = event.damageSource;
    // Their thorns still work, and so does what they threw before, also if it is a script that hurts somebody then
    if (damagingEntity && !damagingProjectile && !isHarming() && BLOWS.has(cause)) refuse(event, damagingEntity);
});
world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!stunned.size || !entity.isValid) return;
    const shooter = entity.getComponent("minecraft:projectile")?.owner;
    if (shooter && stunned.has(shooter.id)) entity.remove();
});

// Every tick while somebody is stunned

/** Keeps somebody where they are. They only may fall. @param {Stunned} held @param {number} now */
function keep(held, now) {
    const { entity } = held, { x, y, z } = entity.location, { id } = entity.dimension;
    const isHuman = isPlayer(entity);
    if (entity.typeId === "minecraft:creeper") entity.triggerEvent("minecraft:stop_exploding");
    const away = Math.hypot(x - held.at.x, y - held.at.y, z - held.at.z);
    // What they ride is held instead, and somebody else may have brought them to another place
    if (entity.hasComponent("minecraft:riding") || (isHuman && now - held.since < LATE) || id !== held.id || (away > FAR && !TELEPORTS.has(entity.typeId))) {
        held.at = { x, y, z };
        held.id = id;
        return;
    }
    const speed = entity.getVelocity();
    // They don't sink in water either
    const floats = FLOATS.has(entity.typeId) || entity.isInWater;
    const ground = floats ? held.at.y : Math.min(y, held.at.y);
    const slip = Math.hypot(x - held.at.x, z - held.at.z);
    const fall = floats ? 0 : Math.min(speed.y, 0);
    held.at = { x: held.at.x, y: ground, z: held.at.z };
    const isRidden = (entity.getComponent("minecraft:rideable")?.getRiders().length ?? 0) > 0;
    if (!isRidden && (slip > (isHuman ? 0.2 : 0.05) || y - ground > 0.05)) entity.teleport(held.at);
    else if (isHuman || (Math.hypot(speed.x, speed.z) < 0.005 && speed.y === fall)) return;
    else entity.clearVelocity();
    if (fall < 0) entity.applyImpulse({ x: 0, y: fall, z: 0 });
}

/** @param {{entity: Entity, until: number, next: number}} arc @param {number} now */
function crawl(arc, now) {
    const body = measure(arc.entity);
    if (!body || now >= arc.until) return false;
    if (now < arc.next) return true;
    arc.next = now + 5;
    const { center, width, height } = body;
    show(arc.entity.dimension, "shock_arcs", { x: center.x, y: center.y - height / 2, z: center.z }, {
        width, height, count: Math.min(5 + Math.floor(width * height * 2), 12), length: Math.hypot(height * 0.3, width * 0.4 + 0.1) * 0.55, time: Math.min(5, arc.until - now) / 20,
    });
    return true;
}

every(1, () => {
    const now = system.currentTick;
    for (const held of stunned.values()) {
        if (now >= held.until || !held.entity.isValid || !isAlive(held.entity)) release(held.entity);
        else keep(held, now);
    }
    for (const [id, arc] of arcs) if (!arc.entity.isValid || !crawl(arc, now)) arcs.delete(id);
});
every(200, () => {
    for (const times of [recovered, thawed]) for (const [id, until] of times) if (until <= system.currentTick) times.delete(id);
});
