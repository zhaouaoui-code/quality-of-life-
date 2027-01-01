import { EquipmentSlot } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { useUp, wear, worn } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { SLOTS, armorOf, describe, withAlloy } from "./alloys.js";
import { copyOnto } from "./copying.js";
import { trimOf, withTrim } from "./trims.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./alloys.js").Alloy} Alloy */
/** @typedef {import("./alloys.js").Armor} Armor */

/** Turtle armor is only a helmet, and takes the alloys of iron. @param {string} fits @param {Armor} armor */
const suits = (fits, armor) => fits === "any" || fits === armor.material || (fits === "iron" && armor.material === "turtle");

/**
 * Puts an alloy from the hand onto armor that the player wears: the chestplate first, where it works alone, then the others.
 * Armor without any alloy comes first. To replace another alloy one has to sneak, so nobody loses one by accident.
 * @param {Player} player @param {Alloy} alloy @param {string} fits
 */
export function putOn(player, alloy, fits) {
    const pieces = SLOTS.map((slot) => ({ slot, armor: armorOf(worn(player, slot)?.typeId) })).filter(({ armor }) => armor && suits(fits, armor));
    const plain = pieces.find(({ armor }) => !armor?.alloy);
    const other = pieces.find(({ armor }) => armor?.alloy !== alloy);
    const chosen = plain ?? (player.isSneaking ? other : undefined);
    if (!chosen?.armor) {
        const key = pieces.length === 0 ? `none.${fits}` : other ? "replace" : "already";
        showMessage(player, { translate: `alloy.quality_of_life.message.${key}` });
        return;
    }
    const before = worn(player, chosen.slot);
    if (!before) return;
    const trim = trimOf(before);
    if (trim === "unknown" && !player.isSneaking) {
        showMessage(player, { translate: "alloy.quality_of_life.message.trim" });
        return;
    }
    const after = copyOnto(before, withTrim(withAlloy(alloy, chosen.armor), trim));
    describe(after);
    wear(player, after, chosen.slot);
    useUp(player, 1, EquipmentSlot.Mainhand);
    playSound(player.dimension, "smithing_table.use", player.location, { volume: 0.7, pitch: 1.2 });
}
