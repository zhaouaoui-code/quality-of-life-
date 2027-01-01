import { system } from "@minecraft/server";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:hammer", {});
    blockComponentRegistry.registerCustomComponent("quality_of_life:hammer", { onPlayerInteract() {}, onTick() {} });
});
