/**
 * How the areas "lightning" and "hammer" meet, without knowing each other.
 * Lightning that runs through wires looks for a receiver in each block that it reaches, and the hammer asks for the charge of a tesla coil.
 */
/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {{wants: (block: Block) => boolean, take: (block: Block) => void}} Receiver wants: whether it can take a charge now. take: it gets the charge of one strike. */

/** @type {Map<string, Receiver>} */
const receivers = new Map();
/** @param {string} type @param {Receiver} receiver */
export const addReceiver = (type, receiver) => void receivers.set(type, receiver);
/** @param {Block | undefined} block */
export const receiverOf = (block) => (block ? receivers.get(block.typeId) : undefined);

/** @type {{isCharged: (block: Block) => boolean, empty: (block: Block) => void}} */
let coils = { isCharged: () => false, empty: () => {} };
/** The area "lightning" says here how tesla coils work. @param {typeof coils} made */
export const setCoils = (made) => void (coils = made);
/** Takes the charge out of a tesla coil. @param {Block | undefined} block @returns {boolean} whether there was one */
export function takeFromCoil(block) {
    if (!block || !coils.isCharged(block)) return false;
    coils.empty(block);
    return true;
}
