// Who can't be hurt for a moment, because they dash. Nothing gets at them then: no blow, no fire, and nothing that hangs on a hit.
import { EntityDamageCause as Cause, system, world } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{burns: number, hit: number}} Shelter burns: for how many more ticks the player was on fire before. hit: when something last tried to hurt them. */

/** What a hit can leave behind. */
export const POISONS = /poison|wither|slowness|weakness|hunger|fatigue|blindness|nausea|darkness|levitation|infested|oozing|weaving|wind|damage|harm/i;
/** These get at everybody: the void, and the command /kill. */
const ALWAYS = new Set([Cause.void, Cause.selfDestruct]);

/** @type {Map<string, Shelter>} */
const shelters = new Map();

/** @param {Entity} entity */
export const isUnhurt = (entity) => shelters.has(entity.id);

/** From now on nothing hurts somebody. @param {Player} player */
export const shelter = (player) => void shelters.set(player.id, { burns: player.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0, hit: -1 });

/** It is over. Who was on fire before goes on burning. @param {Player} player */
export function unshelter(player) {
    const burns = shelters.get(player.id)?.burns ?? 0;
    forget(player.id);
    if (burns && player.isValid) player.setOnFire(Math.ceil(burns / 20));
}

/** @param {string} playerId */
export const forget = (playerId) => void shelters.delete(playerId);

/** Whether something tried to hurt somebody since the last tick. @param {Player} player */
export const wasHit = (player) => (shelters.get(player.id)?.hit ?? -1) >= system.currentTick - 1;

/** Whoever goes through fire or lava isn't lit by it, and the game doesn't ask before a burn. Has to be called in every tick meanwhile. @param {Player} player */
export function putOut(player) {
    if (player.hasComponent("minecraft:onfire")) player.extinguishFire();
}

world.beforeEvents.entityHurt.subscribe((event) => {
    const found = shelters.get(event.hurtEntity.id);
    if (!found || ALWAYS.has(event.damageSource.cause)) return;
    found.hit = system.currentTick;
    event.cancel = true;
});
world.beforeEvents.effectAdd.subscribe((event) => {
    if (shelters.has(event.entity.id) && POISONS.test(event.effectType)) event.cancel = true;
});
