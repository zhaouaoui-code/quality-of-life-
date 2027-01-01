// Copper wire lies and connects like redstone dust, but it can also stand on another wire, and it has nothing to do with redstone.
import { system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { canLieOn, isSturdy, isWhole } from "./faces.js";
import { AROUND, BATTERY, beside, COIL, connects, DOWN, HAMMER, isThin, placeKey, setState, stateOf, UP, WIRE } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("./parts.js").Way} Way */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */
/** @typedef {"none" | "side" | "up" | "far"} Side */

const LIT = "quality_of_life:lit";
const DARK = "dark";
/** How long a wire glows that a command made glowing. */
const SHORT_GLOW = 8;
/** However they change, it makes no difference for a wire beside them. */
const ALWAYS_SAME = new Set([WIRE, COIL, BATTERY, HAMMER, "minecraft:redstone_wire"]);

/** Until when wires glow. @type {Map<string, number>} */
const glowing = new Map();

/** Grows with every change at a wire or a switch. Whoever knows a way through the wires has to look for it again then. */
let changes = 0;
export const countChanges = () => changes;
export const noteChange = () => void changes++;

/** Whether a wire can be here. @param {Block} block */
function canStay(block) {
    const below = beside(block, DOWN);
    return below === undefined || below.typeId === WIRE || canLieOn(below);
}

/**
 * Whether nothing is in the way between a wire and one on the step beside it. Anything that the lower wire connects to above itself is in the way too.
 * @param {Block} lower @param {Block | undefined} step
 */
function isStepFree(lower, step) {
    const above = beside(lower, UP);
    return above !== undefined && step !== undefined && !connects(above, UP) && !isWhole(above) && canLieOn(step);
}

/** The wire on top of the block beside a wire, if it goes on to there. @param {Block} wire @param {Way} way */
export function findUp(wire, way) {
    const upper = beside(wire, way, 1);
    return upper?.typeId === WIRE && isStepFree(wire, beside(wire, way)) ? upper : undefined;
}

/** The same from the other end: the wire beside the block that a wire lies on. @param {Block} wire @param {Way} way */
export function findDown(wire, way) {
    const lower = beside(wire, way, -1);
    return lower?.typeId === WIRE && isStepFree(lower, beside(wire, DOWN)) ? lower : undefined;
}

/** @param {Block} block @param {Way} way @returns {Side | undefined} undefined if nothing is loaded there */
function findSide(block, way) {
    const other = beside(block, way);
    if (!other) return undefined;
    if (findUp(block, way)) return isSturdy(other, way.back) ? "up" : "side";
    if (connects(other, way)) return isThin(other) ? "far" : "side";
    return findDown(block, way) ? "side" : "none";
}

/** How a wire has to look here. @param {Block} block @param {BlockPermutation} wire */
function withConnections(block, wire) {
    for (const way of AROUND) {
        const side = findSide(block, way);
        if (side) wire = wire.withState(/** @type {any} */ (`quality_of_life:${way.name}`), /** @type {any} */ (side));
    }
    const above = beside(block, UP);
    return wire.withState(/** @type {any} */ ("quality_of_life:up"), /** @type {any} */ (above !== undefined && connects(above, UP)));
}

/** Breaks it like a player would, or connects it to whatever is beside it now. @param {Block} block */
function update(block) {
    if (!canStay(block)) {
        const { x, y, z } = block.location;
        block.dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
        return;
    }
    const wire = withConnections(block, block.permutation);
    if (JSON.stringify(wire.getAllStates()) !== JSON.stringify(block.permutation.getAllStates())) block.setPermutation(wire);
}

/** Tells the wires a step higher and lower, which are no neighbors for the game. @param {Block} block */
function updateSteps(block) {
    const { x, y, z } = block.location;
    for (const way of AROUND) {
        for (const higher of [1, -1]) {
            const step = blockAt(block.dimension, { x: x + way.x, y: y + higher, z: z + way.z });
            if (step?.typeId === WIRE) update(step);
        }
    }
}

/** Lets a wire glow for a while. Does nothing with other blocks. @param {Block} block @param {number} ticks */
export function light(block, ticks) {
    if (!block.isValid || block.typeId !== WIRE) return;
    const key = placeKey(block.dimension, block.location), now = system.currentTick;
    glowing.set(key, Math.max(glowing.get(key) ?? 0, now + ticks));
    // A change of the block stops its timer, so this comes first
    setState(block, LIT, true);
    if (!block.hasScheduledNamedTick(DARK)) block.scheduleNamedTick(DARK, ticks);
}

/** Lets a wire go out, unless it has to glow for longer. @param {Block} block @param {boolean} hasTimer whether it will be looked at again anyway */
function goOut(block, hasTimer) {
    if (block.typeId !== WIRE) return;
    const key = placeKey(block.dimension, block.location);
    const left = (glowing.get(key) ?? 0) - system.currentTick;
    if (left > 0) {
        if (!hasTimer) block.scheduleNamedTick(DARK, left);
        return;
    }
    glowing.delete(key);
    setState(block, LIT, false);
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const wire = {
    beforeOnPlayerPlace(event) {
        if (canStay(event.block)) event.permutationToPlace = withConnections(event.block, event.permutationToPlace);
        else event.cancel = true;
    },
    onPlace({ block }) {
        noteChange();
        glowing.delete(placeKey(block.dimension, block.location));
        if (block.typeId !== WIRE) return;
        update(block);
        if (block.typeId === WIRE && stateOf(block, LIT)) block.scheduleNamedTick(DARK, SHORT_GLOW);
        updateSteps(block);
    },
    onBreak({ block }) {
        noteChange();
        glowing.delete(placeKey(block.dimension, block.location));
        updateSteps(block);
    },
    onNeighborChanged(event) {
        const matters = event.getChanges().some(({ previousPermutation: before, blockPermutation: after }) => before.type.id !== after.type.id || !ALWAYS_SAME.has(after.type.id));
        if (!matters || event.block.typeId !== WIRE) return;
        noteChange();
        update(event.block);
        updateSteps(event.block);
    },
    onNamedTick({ block }) {
        goOut(block, false);
    },
};

/** In case nobody else puts a wire out after the world was loaded again. @type {import("@minecraft/server").BlockCustomComponent} */
export const glow = {
    onTick({ block }) {
        goOut(block, block.hasScheduledNamedTick(DARK));
    },
};
