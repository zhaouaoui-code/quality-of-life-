// Changes how much a hit does. Somebody who was hurt a moment ago only loses what the next hit is stronger, and only that is told then.
// But the game compares what a script makes of it with everything that the hits before did, and does nothing if it isn't more.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { harm } from "./harm.js";
import { every } from "./ticks.js";
import { isAlive } from "./who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").EntityHurtBeforeEvent} HurtEvent */
/** @typedef {{tick: number, compared: number, lost: number}} Hits compared: what the game compares the next one with. lost: what they did together. */

/** Hits that follow each other within so many ticks. */
const SAFE = 10;
/** So little doesn't matter. */
const TINY = 0.002;

/** @type {Map<string, Hits>} */
const lately = new Map();
/** @param {string} id @returns {Hits} */
function lastOf(id) {
    const last = lately.get(id), tick = system.currentTick;
    return last && tick - last.tick < SAFE ? last : { tick, compared: 0, lost: 0 };
}

/** The hit that is going on. told: what the game says about it. whole: what it would do to somebody who wasn't hurt before. */
let hit = { told: 0, whole: 0 };
world.beforeEvents.entityHurt.subscribe(({ damage, hurtEntity }) => {
    hit = { told: damage, whole: damage + lastOf(hurtEntity.id).compared };
});

/** Makes a hit stronger or weaker. @param {HurtEvent} event @param {(whole: number) => number} change what becomes of it if nothing hurt them a moment ago */
export function changeDamage(event, change) {
    hit.whole = change(hit.whole);
    const damage = Math.max(hit.whole - lastOf(event.hurtEntity.id).lost, 0);
    // Even to say the same once more would make the game compare it
    if (Math.abs(damage - event.damage) > TINY) event.damage = damage;
}

// After everybody else. Nobody hears of a hit any more as soon as one of them stops it
system.run(() => system.run(() => world.beforeEvents.entityHurt.subscribe((event) => {
    const { damage, damageSource: { cause, damagingEntity }, hurtEntity } = event;
    // That gets past everything and doesn't count for the next one
    if (cause === EntityDamageCause.override) return;
    const { tick, compared, lost } = lastOf(hurtEntity.id);
    if (damage === hit.told || damage > compared) lately.set(hurtEntity.id, { tick, compared: compared + damage, lost: lost + damage });
    else if (damage > TINY) {
        lately.set(hurtEntity.id, { tick, compared, lost: lost + damage });
        system.run(() => loseMore(hurtEntity, damage, damagingEntity));
    }
})));

/** Takes what the game wouldn't. @param {Entity} entity @param {number} damage @param {Entity | undefined} by */
function loseMore(entity, damage, by) {
    if (!isAlive(entity)) return;
    // Whoever does it would push them once more, so the game only hears who it was when they die
    const isOver = damage >= (entity.getComponent("minecraft:health")?.currentValue ?? 0);
    harm(entity, damage, { cause: EntityDamageCause.override, damagingEntity: isOver && by?.isValid ? by : undefined });
}

every(200, () => {
    for (const [id, { tick }] of lately) if (system.currentTick - tick >= SAFE) lately.delete(id);
});
