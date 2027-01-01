// Small changes to mobs: hoglins that are afraid of a warped fungus in somebody's hand, and cave spiders without poison.
import { Difficulty, EquipmentSlot, system, world } from "@minecraft/server";
import { changeDamage } from "../lib/hits.js";
import { worn } from "../lib/items.js";
import { everyPlayer } from "../lib/ticks.js";

const FUNGUS_RANGE = 8;
/** Hoglins stay calm for at least ten seconds, so they are calmed again after five. */
const CALM = 100;
/** When each hoglin was calmed. @type {Map<string, number>} */
const calmed = new Map();

// Hoglins keep away by themselves, because of their behaviour. This also calms those that are about to attack.
everyPlayer(10, (player) => {
    if (worn(player, EquipmentSlot.Mainhand)?.typeId !== "minecraft:warped_fungus") return;
    const now = system.currentTick;
    for (const [id, at] of calmed) if (now - at >= CALM) calmed.delete(id);
    for (const hoglin of player.dimension.getEntities({ type: "minecraft:hoglin", location: player.location, maxDistance: FUNGUS_RANGE })) {
        if (calmed.has(hoglin.id)) continue;
        calmed.set(hoglin.id, now);
        hoglin.triggerEvent("escaped_event");
    }
});

/** Whom a cave spider bit last, and when: the poison comes right after the bite. */
let bitten = "";
let bittenAt = -1;

world.beforeEvents.entityHurt.subscribe((event) => {
    if (event.damageSource.damagingEntity?.typeId !== "minecraft:cave_spider") return;
    bitten = event.hurtEntity.id;
    bittenAt = system.currentTick;
    // Three health on normal difficulty, as in Java, where players lose a little less on easy
    const easy = event.hurtEntity.typeId === "minecraft:player" && world.getDifficulty() === Difficulty.Easy;
    changeDamage(event, (damage) => damage * (easy ? 1.25 : 1.5));
});

world.beforeEvents.effectAdd.subscribe((event) => {
    if (bittenAt === system.currentTick && event.entity.id === bitten && /poison/i.test(event.effectType)) event.cancel = true;
});
