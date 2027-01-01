// The katanas: like an iron sword, and with one in each hand the clicks become a swing, two cuts and three cuts.
import { LiquidType, system, world } from "@minecraft/server";
import { wearOut } from "../lib/items.js";
import { isPlayer } from "../lib/who.js";
import { DASH_KATANA, KATANA } from "../katana/pattern.js";
import "../katana/cuts.js";

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:katana", {
        // The swords of the game lose 1 for each hit, and 2 for each block that isn't gone at once. Items of add-ons lose 2 and nothing
        onBeforeDurabilityDamage: (event) => {
            event.durabilityDamage = 1;
        },
        onMineBlock: ({ source, minedBlockPermutation }) => {
            // Grass, flowers and torches are gone at once. The game doesn't tell, but water flows through them and no tool is made for them
            const isSoft = !minedBlockPermutation.isLiquidBlocking(LiquidType.Water) && !minedBlockPermutation.getTags().some((tag) => tag.endsWith("_item_destructible"));
            if (isPlayer(source) && !isSoft) wearOut(/** @type {import("@minecraft/server").Player} */ (source), 2);
        },
    });
});

// The lines below the name that say what two of them do
const LORE = "quality_of_life.katana.lore";
/** @type {Record<string, string[]>} */
const LINES = { [KATANA]: [LORE, "quality_of_life.katana.guard", "quality_of_life.katana.shove"], [DASH_KATANA]: [LORE, "quality_of_life.katana.dash", "quality_of_life.katana.bleed", "quality_of_life.katana.enchantments"] };
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    // They may have left, and it may be somewhere else by now
    const container = player.isValid ? player.getComponent("minecraft:inventory")?.container : undefined;
    const katana = container?.getItem(slot), lines = LINES[katana?.typeId ?? ""];
    if (!katana || !lines) return;
    const lore = katana.getRawLore();
    /** @param {import("@minecraft/server").RawMessage} line @param {string} key */
    const says = (line, key) => JSON.stringify(line).includes(`"${key}"`);
    if (lines.every((key) => lore.some((line) => says(line, key)))) return;
    katana.setLore([...lines.map((translate) => ({ translate })), ...lore.filter((line) => !lines.some((key) => says(line, key)))]);
    container?.setItem(slot, katana);
}, { includeItems: Object.keys(LINES) });
