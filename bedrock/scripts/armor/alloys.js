import { EquipmentSlot } from "@minecraft/server";

/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {"swift" | "fireproof" | "leaping" | "aether" | "sea"} Alloy */
/** @typedef {{alloy?: Alloy, material: string, piece: string}} Armor alloy: what was put on it, if anything. */

/** In the order in which an alloy goes onto what somebody wears. */
export const SLOTS = [EquipmentSlot.Chest, EquipmentSlot.Legs, EquipmentSlot.Head, EquipmentSlot.Feet];

const ARMOR = /^(?:minecraft:|quality_of_life:(swift|fireproof|leaping|aether|sea)_)(copper|iron|golden|diamond|netherite|turtle)_(helmet|chestplate|leggings|boots)$/;

/** What kind of armor an item is, or undefined if no alloy fits it. @param {string | undefined} type @returns {Armor | undefined} */
export function armorOf(type) {
    const found = type ? ARMOR.exec(type) : null;
    return found ? { alloy: /** @type {Alloy | undefined} */ (found[1]), material: found[2], piece: found[3] } : undefined;
}

/** @param {Alloy} alloy @param {Armor} armor */
export const withAlloy = (alloy, armor) => `quality_of_life:${alloy}_${armor.material}_${armor.piece}`;

const LORE = "alloy.quality_of_life.lore.";

/** Writes what its alloy does below the name of an armor. Other lines stay. @param {ItemStack} armor */
export function describe(armor) {
    const alloy = armorOf(armor.typeId)?.alloy;
    if (!alloy) return;
    const others = armor.getRawLore().filter((line) => !JSON.stringify(line).includes(LORE));
    armor.setLore([{ translate: LORE + alloy }, { translate: `${LORE}condition` }, ...others]);
}

/** Whether that was done already. @param {ItemStack} armor */
export const isDescribed = (armor) => armor.getRawLore().some((line) => JSON.stringify(line).includes(LORE));

/** An alloy works on the chestplate, or on two of the other pieces. @param {(Armor | undefined)[]} worn in the order of SLOTS @returns {Set<Alloy>} */
export function activeAlloys(worn) {
    /** @type {Set<Alloy>} */
    const active = new Set();
    const [chest, ...others] = worn.map((armor) => armor?.alloy);
    if (chest) active.add(chest);
    others.forEach((alloy, i) => {
        if (alloy && others.indexOf(alloy) < i) active.add(alloy);
    });
    return active;
}
