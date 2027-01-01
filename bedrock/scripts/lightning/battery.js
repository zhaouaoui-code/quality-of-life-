// A battery stores lightning, keeps the metal floors it is connected to electrified with it, and charges tesla coils.
import { EquipmentSlot, system } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { blockAt, playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { crackle } from "./looks.js";
import { noteChange } from "./net.js";
import { chargeCoils, powerFloors } from "./network.js";
import { BATTERY, placeKey, setState, stateOf } from "./parts.js";

/** @typedef {import("./parts.js").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */

const ON = "quality_of_life:on", GAUGE = "quality_of_life:charge";
const DAY = 24000;
/** What one strike of lightning adds: enough to power a floor for a week. */
const STRIKE = 7 * DAY;
const FULL = 2 * STRIKE;
const BARS = 4;
/** All batteries look for floors in the same tick, so that they can see what the others power. */
const LOOK_EVERY = 10;
/** Longer than until the next look, so that floors stay on without a gap. */
const POWER = 15;
/** How often they look for tesla coils. */
const COILS_EVERY = 4 * LOOK_EVERY;

/** For how many more ticks a battery can power one floor. It is kept in the block and gone with it. @param {Block} block */
export function chargeOf(block) {
    const charge = block.getComponent("minecraft:dynamic_properties")?.get("charge");
    return typeof charge === "number" ? charge : 0;
}

/** @param {Block} block @param {number} charge */
export function setCharge(block, charge) {
    charge = Math.max(0, Math.min(charge, FULL));
    block.getComponent("minecraft:dynamic_properties")?.set("charge", charge);
    showCharge(block, charge);
}

/** The bars are rounded up, so that only an empty battery shows nothing. @param {Block} block @param {number} charge */
const showCharge = (block, charge) => setState(block, GAUGE, Math.ceil((charge * BARS) / FULL));

/** Lightning reached it. It takes that whether it is on or off. @param {Block} block */
export function addStrike(block) {
    setCharge(block, chargeOf(block) + STRIKE);
    crackle(block.dimension, block.location);
}

/** Each coil takes a whole strike, but the last one makes do with half of that if there is no more. @param {number} charge */
const countCoils = (charge) => Math.floor((charge + STRIKE / 2) / STRIKE);

/** How long a charge powers one floor, in Minecraft days. @param {number} charge @returns {import("@minecraft/server").RawMessage} */
function describe(charge) {
    const tenths = Math.ceil((charge * 10) / DAY);
    return tenths === 10 ? { translate: "block.quality_of_life.battery.day" } : { translate: "block.quality_of_life.battery.days", with: [String(tenths / 10)] };
}

/** Switches it on or off. @param {Block} block @param {Player} player */
export function toggle(block, player) {
    const on = stateOf(block, ON) !== true, charge = chargeOf(block);
    setState(block, ON, on);
    playSound(block.dimension, on ? "block.copper_bulb.turn_on" : "block.copper_bulb.turn_off", block.center());
    const message = `block.quality_of_life.battery.${on ? "on" : "off"}`;
    showMessage(player, charge === 0 ? { translate: `${message}.empty` } : { translate: message, with: { rawtext: [describe(charge)] } });
}

/** All batteries that are near enough to players, and when they ticked last. @type {Map<string, {dimension: import("@minecraft/server").Dimension, at: import("@minecraft/server").Vector3, seen: number}>} */
const batteries = new Map();

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const battery = {
    onPlace: ({ block }) => noteChange(block),
    onBreak({ block }) {
        noteChange(block);
        batteries.delete(placeKey(block.dimension, block.location));
    },
    // Using it is handled before this, except for an empty hand that the game doesn't tell about. But with this, every device knows that the block can be used.
    onPlayerInteract({ block, player }) {
        if (player && !player.getComponent("minecraft:equippable")?.getEquipment(EquipmentSlot.Mainhand)) toggle(block, player);
    },
    onTick({ block: { dimension, location } }) {
        const key = placeKey(dimension, location), known = batteries.get(key);
        if (known) known.seen = system.currentTick;
        else batteries.set(key, { dimension, at: location, seen: system.currentTick });
    },
};

let looks = 0;
every(LOOK_EVERY, () => {
    if (!batteries.size) return;
    const withCoils = ++looks % (COILS_EVERY / LOOK_EVERY) === 0;
    const round = { reached: new Set(), paid: new Set() };
    for (const [key, { dimension, at, seen }] of batteries) {
        const block = blockAt(dimension, at);
        if (system.currentTick - seen > 2 * LOOK_EVERY || block?.typeId !== BATTERY) {
            batteries.delete(key);
            continue;
        }
        let charge = chargeOf(block);
        showCharge(block, charge);
        if (!charge || !stateOf(block, ON)) continue;
        const coils = withCoils ? chargeCoils(block, countCoils(charge), POWER) : 0;
        charge = Math.max(0, charge - coils * STRIKE);
        const paid = charge ? powerFloors(block, POWER, round) : 0;
        if (coils || paid) setCharge(block, charge - paid * LOOK_EVERY);
    }
});
