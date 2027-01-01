// In which order the game tells that somebody used something on a mob, and for which ways of a simulated player to do that.
import { ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const BARISTA = "quality_of_life:barista";

test("what the game tells about a click on a mob", async (t) => {
    const told = [];
    let way = "";
    const note = (what) => told.push(`${way}: ${what} @${system.currentTick - start}`);
    const start = system.currentTick;
    const signals = [
        [world.beforeEvents.playerInteractWithEntity, ({ player, target, itemStack }) => note(`before ${player.name} ${target.typeId} ${itemStack?.typeId}`)],
        [world.afterEvents.playerInteractWithEntity, ({ player, target, itemStack, beforeItemStack }) => note(`after ${player.name} ${target.typeId} ${itemStack?.typeId} ${beforeItemStack?.typeId}`)],
        [world.afterEvents.dataDrivenEntityTrigger, ({ entity, eventId }) => entity.typeId === BARISTA && /into_bucket/.test(eventId) && note(`trigger ${eventId}`)],
        [world.afterEvents.playerSwingStart, ({ player, swingSource }) => note(`swing ${player.name} ${swingSource}`)],
        [world.beforeEvents.itemUse, ({ source }) => note(`itemUse ${source.name}`)],
        [world.afterEvents.playerInventoryItemChange, ({ player, itemStack, beforeItemStack }) => note(`changed ${player.name} ${beforeItemStack?.typeId} ${itemStack?.typeId}`)],
    ].map(([signal, listener]) => [signal, signal.subscribe(listener)]);
    const ways = {
        interactWithEntity: (player, one) => player.interactWithEntity(one), interact: (player) => player.interact(), useItemInSlot: (player) => player.useItemInSlot(0), useItem: (player) => player.useItem(new ItemStack("minecraft:bucket")),
    };
    for (const [i, [name, click]] of Object.entries(ways).entries()) {
        const player = t.player(i * 8 - 12, 0, 2), barista = t.spawn(BARISTA, i * 8 - 12, 0, 0);
        await t.wait(20);
        t.hold(player, "minecraft:bucket");
        player.lookAtEntity(barista);
        await t.wait(5);
        way = name;
        const answer = click(player, barista);
        note(`returned ${answer}`);
        await t.wait(10);
        t.log(name, told.splice(0));
    }
    for (const [signal, listener] of signals) signal.unsubscribe(listener);
});
