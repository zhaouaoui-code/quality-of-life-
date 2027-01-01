import { system } from "@minecraft/server";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{amplifier: number, until: number}} Covered A potion that was weaker or shorter than the effect of the armor, which took its place. */

/** An effect lasts this long and is renewed in time, in ticks. Its picture would blink in the last ten seconds. */
const LENGTH = 400;
const RENEW = 260;
/** Which effects players have from their armor. @type {Map<string, Covered | undefined>} */
const given = new Map();

/** @param {Player} player @param {string} type */
const keyOf = (player, type) => `${player.id} ${type}`;

/** Keeps an effect going. It never replaces a stronger or longer one. @param {Player} player @param {string} type @param {number} amplifier */
export function keep(player, type, amplifier) {
    const key = keyOf(player, type);
    const current = player.getEffect(type);
    if (current && (current.amplifier > amplifier || (current.amplifier === amplifier && current.duration > RENEW))) return;
    const covered = !current ? undefined : given.has(key) ? given.get(key) : { amplifier: current.amplifier, until: system.currentTick + current.duration };
    given.set(key, covered);
    const health = player.getComponent("minecraft:health");
    const before = health?.currentValue ?? 0;
    player.addEffect(type, LENGTH, { amplifier, showParticles: false });
    // renewing extra hearts must not take away what was in them
    if (type === "health_boost" && health && before > 0 && health.currentValue < before) health.setCurrentValue(Math.min(before, health.effectiveMax));
}

/** Ends an effect that came from the armor. What was drunk before goes on. @param {Player} player @param {string} type @param {number} amplifier */
export function end(player, type, amplifier) {
    const key = keyOf(player, type);
    if (!given.has(key)) return;
    const covered = given.get(key);
    given.delete(key);
    const current = player.getEffect(type);
    if (!current || current.amplifier !== amplifier || current.duration > LENGTH) return;
    player.removeEffect(type);
    const left = covered ? covered.until - system.currentTick : 0;
    if (covered && left > 0) player.addEffect(type, left, { amplifier: covered.amplifier });
}

/** @param {string} playerId */
export function forget(playerId) {
    for (const key of given.keys()) if (key.startsWith(`${playerId} `)) given.delete(key);
}
