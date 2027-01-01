// The katana: like an iron sword, and with one in each hand every click hits twice.
import { system, world } from "@minecraft/server";
import { wearOut } from "../lib/items.js";
import { isPlayer } from "../lib/who.js";
import { KATANA } from "../katana/second.js";

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:katana", {
        // The swords of the game lose 1 for each hit, and 2 for each block. Items of add-ons lose 2 and nothing
        onBeforeDurabilityDamage: (event) => {
            event.durabilityDamage = 1;
        },
        onMineBlock: ({ source }) => {
            if (isPlayer(source)) wearOut(/** @type {import("@minecraft/server").Player} */ (source), 2);
        },
    });
});

// The line below the name that says what two of them do
const LORE = "quality_of_life.katana.lore";
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    const container = player.getComponent("minecraft:inventory")?.container;
    // It may be somewhere else by now
    const katana = container?.getItem(slot), lore = katana?.typeId === KATANA ? katana.getRawLore() : undefined;
    if (!katana || !lore || lore.some((line) => JSON.stringify(line).includes(LORE))) return;
    katana.setLore([{ translate: LORE }, ...lore]);
    container?.setItem(slot, katana);
}, { includeItems: [KATANA] });
