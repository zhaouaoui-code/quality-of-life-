// The katana: like an iron sword, and with one in each hand the clicks become a swing, two cuts and three cuts.
import { LiquidType, system, world } from "@minecraft/server";
import { wearOut } from "../lib/items.js";
import { isPlayer } from "../lib/who.js";
import { KATANA } from "../katana/pattern.js";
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

// The line below the name that says what two of them do
const LORE = "quality_of_life.katana.lore";
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    // They may have left, and it may be somewhere else by now
    const container = player.isValid ? player.getComponent("minecraft:inventory")?.container : undefined;
    const katana = container?.getItem(slot), lore = katana?.typeId === KATANA ? katana.getRawLore() : undefined;
    if (!katana || !lore || lore.some((line) => JSON.stringify(line).includes(LORE))) return;
    katana.setLore([{ translate: LORE }, ...lore]);
    container?.setItem(slot, katana);
}, { includeItems: [KATANA] });
