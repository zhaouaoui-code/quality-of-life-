// Changes how much a hit does. Somebody who was hurt a moment ago only loses what the next hit is stronger, and only that is told then.
// But the game compares what a script makes of it with everything that the hits before did, and does nothing if it isn't more.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { harm } from "./harm.js";
import { every } from "./ticks.js";
import { isAlive } from "./who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").EntityHurtBeforeEvent} HurtEvent */
/** Hits that follow each other within so many ticks. */
const SAFE = 10;
/** So little doesn't matter. */
const TINY = 0.002;

/** What the last hits of somebody did together, and when the last one of them was. @type {Map<string, {tick: number, did: number}>} */
const lately = new Map();
/** What the next hit is compared with. @param {string} id */
function lastOf(id) {
    const last = lately.get(id);
    return last && system.currentTick - last.tick < SAFE ? last.did : 0;
}

/** The hit that is going on. told: what the game says about it. whole: what it would do to somebody who wasn't hurt before. */
let hit = { told: 0, whole: 0 };
world.beforeEvents.entityHurt.subscribe(({ damage, hurtEntity }) => {
    hit = { told: damage, whole: damage + lastOf(hurtEntity.id) };
});

/** Makes a hit stronger or weaker. @param {HurtEvent} event @param {(whole: number) => number} change what becomes of it if nothing hurt them a moment ago */
export function changeDamage(event, change) {
    hit.whole = change(hit.whole);
    const damage = Math.max(hit.whole - lastOf(event.hurtEntity.id), 0);
    // Even to say the same once more would make the game compare it
    if (Math.abs(damage - event.damage) > TINY) event.damage = damage;
}

// After everybody else. It hears of a hit also if somebody stopped it
system.run(() => system.run(() => world.beforeEvents.entityHurt.subscribe(({ cancel, damage, damageSource: { cause, damagingEntity }, hurtEntity }) => {
    // The katanas ask with some hits only what they would do
    if (cancel) return;
    const { id } = hurtEntity, did = lastOf(id);
    if (cause === EntityDamageCause.override || damage === hit.told || damage > did) lately.set(id, { tick: system.currentTick, did: did + damage });
    else if (damage > TINY) system.run(() => loseMore(hurtEntity, damage, damagingEntity));
})));

/** Takes what the game wouldn't. An override always gets through, and the next hit is compared with it too. @param {Entity} entity @param {number} damage @param {Entity | undefined} by */
function loseMore(entity, damage, by) {
    if (!isAlive(entity)) return;
    // Whoever does it would push them once more, so the game only hears who it was when they die
    const isOver = damage >= (entity.getComponent("minecraft:health")?.currentValue ?? 0);
    harm(entity, damage, { cause: EntityDamageCause.override, damagingEntity: isOver && by?.isValid ? by : undefined });
}

every(200, () => {
    for (const [id, { tick }] of lately) if (system.currentTick - tick >= SAFE) lately.delete(id);
});
