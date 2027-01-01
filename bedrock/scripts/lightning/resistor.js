// A resistor stops lightning until a redstone signal opens it. The next signal closes it again, like a copper bulb changes its light.
// Lightning runs straight through it, and redstone comes in at the other two sides. It turns by itself to fit what is beside it.
import { playSound } from "../lib/places.js";
import { around, hasPower, nameOf, Watch } from "../lib/redstone.js";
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

/** Whether something beside a resistor is at one of its two sides for redstone. @param {Axis} axis @returns {(neighbor: import("../lib/redstone.js").Neighbor) => boolean} */
const isAtSide = (axis) => ({ way }) => AROUND.some(({ name, axis: other }) => name === way && other !== axis);
/** Whether there is something with power at one of these sides. @param {Block} block @param {Axis} axis */
const isBesidePower = (block, axis) => around(block).filter(isAtSide(axis)).some(({ other }) => hasPower(other));
/** What comes in at these sides. @param {Block} block @param {Axis} axis */
function listen(block, axis) {
    const all = around(block), isSide = isAtSide(axis), sides = all.filter(isSide);
    // In this edition dust that runs past doesn't bend to a resistor and gives it no power, but it counts too
    const dust = sides.find(({ other }) => other.typeId === "minecraft:redstone_wire" && hasPower(other));
    return dust ? { powered: true, givers: [dust.other] } : watch.listen([block], sides, all.filter((neighbor) => !isSide(neighbor)));
}

/** @param {Block} block */
const axisOf = (block) => /** @type {Axis} */ (stateOf(block, AXIS));

/** @param {Block} block @param {Record<string, string | boolean>} states */
function change(block, states) {
    let { permutation } = block;
    for (const [name, value] of Object.entries(states)) permutation = permutation.withState(/** @type {any} */ (name), /** @type {any} */ (value));
    block.setPermutation(permutation);
    watch.start(block, true);
    // Lightning doesn't care about the signal itself
    if (AXIS in states || OPEN in states) noteChange(block);
}

/** Every new signal opens or closes it. @param {Block} block */
function checkSignal(block) {
    const signal = listen(block, axisOf(block)), { powered } = signal;
    if (powered === undefined || powered === stateOf(block, POWERED)) return signal;
    if (!powered) {
        change(block, { [POWERED]: false });
        return signal;
    }
    const open = !stateOf(block, OPEN);
    change(block, { [POWERED]: true, [OPEN]: open });
    const { x, y, z } = block.location, middle = { x: x + 0.5, y: y + 0.5, z: z + 0.5 };
    playSound(block.dimension, open ? "block.copper_bulb.turn_on" : "block.copper_bulb.turn_off", middle, { pitch: 1.2 });
    sparks(block.dimension, middle, 4, 0.15);
    return signal;
}

const watch = new Watch((block) => (block.typeId === RESISTOR ? checkSignal(block) : undefined), (block) => around(block).filter(isAtSide(axisOf(block))));

/** Turns it, if its new neighbors want that. @param {Block} block @param {import("@minecraft/server").NeighborChange[]} changes */
function turn(block, changes) {
    noteChange(block);
    const axis = findAxis(block, axisOf(block));
    if (axis === axisOf(block)) return;
    // Only redstone that was just placed there can bring a new signal. Everything else may uncover one that has been there for a while.
    const isNew = changes.every(({ blockPermutation }) => isRedstone(blockPermutation.type.id));
    change(block, { [AXIS]: axis, [POWERED]: stateOf(block, POWERED) === true || (!isNew && isBesidePower(block, axis)) });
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
        if (block.typeId === RESISTOR) change(block, { [POWERED]: isBesidePower(block, axisOf(block)) });
    },
    onBreak: ({ block }) => noteChange(block),
    onNeighborChanged(event) {
        const { block } = event, changes = event.getChanges();
        if (block.typeId !== RESISTOR) return;
        // Only the kinds of the blocks turn it
        if (changes.some(({ previousPermutation: before, blockPermutation: after }) => before.type.id !== after.type.id)) turn(block, changes);
        // Redstone needs a moment to come and go
        watch.start(block);
    },
    /** The game also tells it while the land is being unloaded. */
    onRedstoneUpdate: ({ block, powerLevel }) => block.isValid && watch.hear(block, powerLevel),
    /** The game doesn't always tell about a signal. Those that have one are watched anyway. */
    onTick: ({ block }) => {
        if (!(stateOf(block, POWERED) && watch.on.has(nameOf(block)))) watch.look(block);
    },
};
