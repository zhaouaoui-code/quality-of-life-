// A resistor stops lightning until a redstone signal opens it. The next signal closes it again, like a copper bulb changes its light.
// Lightning runs straight through it, and redstone comes in at the other two sides. It turns by itself to fit what is beside it.
import { system } from "@minecraft/server";
import { blockAt, playSound } from "../lib/places.js";
import { sparks } from "./looks.js";
import { noteChange } from "./net.js";
import { AROUND, BATTERY, beside, COIL, isMetal, isRod, RESISTOR, stateOf, WIRE } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {"x" | "z"} Axis */

const AXIS = "quality_of_life:axis", OPEN = "quality_of_life:open", POWERED = "quality_of_life:powered";

// How much a neighbor turns it. One wire outweighs redstone at the other end and copper at both sides.
const WIRE_PULL = 5;
const REDSTONE_PULL = 2;
const COPPER_PULL = 1;

/** After so many ticks a change has reached everything beside it. */
const REDSTONE_DELAY = 4;
/** Everything that gives a redstone signal, or leads one. */
const REDSTONE = /redstone_(wire|block|torch)|lever$|button$|pressure_plate$|daylight_detector|observer|repeater|comparator|tripwire_hook|target$|trapped_chest|sculk_sensor|lectern|detector_rail|jukebox/;
/** @param {string} type */
const isRedstone = (type) => REDSTONE.test(type);

/** How much a neighbor wants lightning on its side, or less than nothing if it wants to be on a redstone side. @param {string} type */
function findPull(type) {
    if (type === WIRE || type === COIL || type === BATTERY || isRod(type)) return WIRE_PULL;
    if (type === RESISTOR || isMetal(type)) return COPPER_PULL;
    return isRedstone(type) ? -REDSTONE_PULL : 0;
}

/** Which way the neighbors turn it, or the way it is now if they don't care. @param {Block} block @param {Axis} now @returns {Axis} */
function findAxis(block, now) {
    let balance = 0;
    for (const way of AROUND) {
        const pull = findPull(beside(block, way)?.typeId ?? "");
        balance += way.axis === "x" ? pull : -pull;
    }
    return balance === 0 ? now : balance > 0 ? "x" : "z";
}

/** The ways to the two sides for redstone, if there is something with power. @param {Block} block @param {Axis} axis */
const findPower = (block, axis) => AROUND.filter((way) => way.axis !== axis && (beside(block, way)?.getRedstonePower() ?? 0) > 0);
/** These give power to everything beside them. In this edition dust that runs past doesn't bend to a resistor and gives it no power, but it counts too. */
const GIVES = /redstone_(wire|block|torch)$|lever$|button$|pressure_plate$|daylight_detector|detector_rail$/;
/** These give it only to what is in front of them. */
const GIVES_AHEAD = /(repeater|comparator)$/;
/** @param {Block} block @param {import("./parts.js").Way} way */
function isGivenPower(block, way) {
    const other = beside(block, way), type = other?.typeId ?? "";
    return GIVES.test(type) || (GIVES_AHEAD.test(type) && other?.permutation.getState("minecraft:cardinal_direction") === way.name);
}
/**
 * Whether power comes in at one of these sides. What the block itself knows about that is only needed for all the rest, such as a stone with a lever on its back:
 * if land with redstone on it is unloaded just when a block changes, the game tells that block nothing about redstone until it changes again.
 * @param {Block} block @param {Axis} axis
 */
function hasSignal(block, axis) {
    const ways = findPower(block, axis);
    return ways.some((way) => isGivenPower(block, way)) || (ways.length > 0 && (block.getRedstonePower() ?? 0) > 0);
}

/** @param {Block} block */
const axisOf = (block) => /** @type {Axis} */ (stateOf(block, AXIS));

/** @param {Block} block @param {Record<string, string | boolean>} states */
function change(block, states) {
    let { permutation } = block;
    for (const [name, value] of Object.entries(states)) permutation = permutation.withState(/** @type {any} */ (name), /** @type {any} */ (value));
    block.setPermutation(permutation);
    // Lightning doesn't care about the signal itself
    if (AXIS in states || OPEN in states) noteChange(block);
}

/** Every new signal opens or closes it. @param {Block} block */
function checkSignal(block) {
    const powered = hasSignal(block, axisOf(block));
    if (powered === stateOf(block, POWERED)) return;
    if (!powered) {
        change(block, { [POWERED]: false });
        return;
    }
    const open = !stateOf(block, OPEN);
    change(block, { [POWERED]: true, [OPEN]: open });
    const { x, y, z } = block.location, middle = { x: x + 0.5, y: y + 0.5, z: z + 0.5 };
    playSound(block.dimension, open ? "block.copper_bulb.turn_on" : "block.copper_bulb.turn_off", middle, { pitch: 1.2 });
    sparks(block.dimension, middle, 4, 0.15);
}

/** Turns it, if its new neighbors want that. @param {Block} block @param {import("@minecraft/server").NeighborChange[]} changes */
function turn(block, changes) {
    noteChange(block);
    const axis = findAxis(block, axisOf(block));
    if (axis === axisOf(block)) return;
    // Only redstone that was just placed there can bring a new signal. Everything else may uncover one that has been there for a while.
    const isNew = changes.every(({ blockPermutation }) => isRedstone(blockPermutation.type.id));
    change(block, { [AXIS]: axis, [POWERED]: stateOf(block, POWERED) === true || (!isNew && findPower(block, axis).length > 0) });
    checkSignal(block);
}

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const resistor = {
    /** Without anything beside it, lightning will run in the direction in which the player looks. */
    beforeOnPlayerPlace(event) {
        const turn = event.player?.getRotation().y ?? 0;
        const axis = findAxis(event.block, Math.abs(Math.sin((turn * Math.PI) / 180)) > Math.SQRT1_2 ? "x" : "z");
        event.permutationToPlace = event.permutationToPlace.withState(/** @type {any} */ (AXIS), /** @type {any} */ (axis));
    },
    /** A signal that is already there is no new one. */
    onPlace({ block }) {
        noteChange(block);
        if (block.typeId === RESISTOR) change(block, { [POWERED]: findPower(block, axisOf(block)).length > 0 });
    },
    onBreak: ({ block }) => noteChange(block),
    onNeighborChanged(event) {
        const { block } = event, changes = event.getChanges();
        if (block.typeId !== RESISTOR) return;
        // Only the kinds of the blocks turn it
        if (changes.some(({ previousPermutation: before, blockPermutation: after }) => before.type.id !== after.type.id)) turn(block, changes);
        checkSignal(block);
        // Redstone needs a moment to come and go
        const { dimension, location } = block;
        system.runTimeout(() => {
            const same = blockAt(dimension, location);
            if (same?.typeId === RESISTOR) checkSignal(same);
        }, REDSTONE_DELAY);
    },
    onRedstoneUpdate({ block }) {
        if (block.typeId === RESISTOR) checkSignal(block);
    },
};
