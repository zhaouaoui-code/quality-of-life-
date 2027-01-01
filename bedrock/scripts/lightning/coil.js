// A tesla coil keeps the lightning that hits it or that a battery gives it, until somebody charges a weapon with it, or a hammer stands at it.
import { setCoils } from "../lib/charge.js";
import { playSound, showParticle } from "../lib/places.js";
import { crackle, sparks } from "./looks.js";
import { noteChange } from "./net.js";
import { chargeHammer } from "./network.js";
import { COIL, placeKey, setState, stateOf } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */

const LIT = "quality_of_life:lit";
/** How long the wires to a hammer glow. */
const GLOW = 15;

/** @param {Block} block */
export const isCharged = (block) => block.typeId === COIL && stateOf(block, LIT) === true;

/** Charges the coil here. Returns whether that changed anything. @param {Block} block */
export function charge(block) {
    if (block.typeId !== COIL || isCharged(block)) return false;
    setState(block, LIT, true);
    crackle(block.dimension, block.location);
    showArcs(block);
    return true;
}

/** Its lightning went into something else. @param {Block} block */
export function discharge(block) {
    setState(block, LIT, false);
    crackle(block.dimension, block.location);
}
setCoils({ isCharged, empty: discharge });

/** @param {Block} block */
function showArcs({ dimension, location: { x, y, z } }) {
    showParticle(dimension, "quality_of_life:coil_arcs", { x: x + 0.5, y: y + 0.84, z: z + 0.5 });
}

/** How often charged coils have ticked since they were charged. @type {Map<string, number>} */
const ticked = new Map();

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const coil = {
    onPlace: ({ block }) => noteChange(block),
    onBreak({ block }) {
        noteChange(block);
        ticked.delete(placeKey(block.dimension, block.location));
    },
    // Twice a second
    onTick({ block }) {
        const key = placeKey(block.dimension, block.location);
        if (!isCharged(block)) {
            ticked.delete(key);
            return;
        }
        const ticks = (ticked.get(key) ?? 0) + 1;
        ticked.set(key, ticks);
        // Not right away, so that everyone can see that the coil was charged
        if (ticks % 2 === 0 && chargeHammer(block, GLOW)) {
            discharge(block);
            return;
        }
        showArcs(block);
        const { x, y, z } = block.location;
        sparks(block.dimension, { x: x + 0.5, y: y + 0.9, z: z + 0.5 }, 1 + Math.floor(Math.random() * 3), 0.3, 0.2);
        if (Math.random() < 1 / 3) playSound(block.dimension, "firework.twinkle", { x: x + 0.5, y: y + 0.5, z: z + 0.5 }, { volume: 0.25, pitch: 1.6 + Math.random() * 0.4 });
    },
};
