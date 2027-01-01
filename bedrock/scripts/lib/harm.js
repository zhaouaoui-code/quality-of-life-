// Damage that scripts do in the name of somebody, such as the quake of a graze ball. For the game it is the same as a blow of that one.

/** @typedef {import("@minecraft/server").Entity} Entity */

let harming = false, isCut = false;

/** Hurts somebody like applyDamage, but so that nobody takes it for a blow with whatever the attacker holds. @param {Entity} victim @param {number} damage @param {Parameters<Entity["applyDamage"]>[1]} options */
export function harm(victim, damage, options) {
    harming = true;
    try {
        return victim.applyDamage(damage, options);
    } finally {
        harming = false;
    }
}

/** Whether harm() is doing it. Only an event before the damage can ask, because those after it come later. */
export const isHarming = () => harming;

/** Does something during which harm() is a blow with what the attacker holds after all, such as the further cuts of two katanas. Only whoever stops a blow cares about that. @template T @param {() => T} action @returns {T} */
export function byHand(action) {
    isCut = true;
    try {
        return action();
    } finally {
        isCut = false;
    }
}

/** Whether what hurts somebody right now comes from the hand of the attacker. Only an event before the damage can ask. */
export const isByHand = () => !harming || isCut;
