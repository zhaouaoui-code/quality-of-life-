// Endermen and piglins leave players alone until something makes them angry. Whoever dashes past calm ones doesn't want to wake them.
import { EquipmentSlot, system, world } from "@minecraft/server";
import { attacks } from "../hammer/targets.js";
import { isCreative, worn } from "../lib/items.js";
import { isPlayer } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

const PIGLIN = "minecraft:piglin", BRUTE = "minecraft:piglin_brute", OFTEN_CALM = ["minecraft:enderman", "minecraft:zombie_pigman", PIGLIN, BRUTE];
/** The events of the game that make them angry and calm again. The last one of the first is for piglins whose gold or chests somebody has broken. */
const ROBBED = "important_block_destroyed_event", ANGRY = ["minecraft:become_angry", "become_angry_event", ROBBED], CALM = ["minecraft:on_calm", "become_calm_event"];
/** So long piglins are angry with somebody who has hit one of them, in ticks. */
const GRUDGE = 600;
const ARMOR = [EquipmentSlot.Head, EquipmentSlot.Chest, EquipmentSlot.Legs, EquipmentSlot.Feet], GOLD = /^minecraft:golden_/;

/** Who is angry now. The game doesn't tell with whom. @type {Map<string, {mob: Entity, isRobbed: boolean}>} */
const angry = new Map();
/** When somebody hit a piglin for the last time. @type {Map<string, number>} */
const hitters = new Map();

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity: mob, eventId }) => {
    for (const [id, one] of angry) if (!one.mob.isValid) angry.delete(id);
    if (CALM.includes(eventId)) angry.delete(mob.id);
    else angry.set(mob.id, { mob, isRobbed: eventId === ROBBED || angry.get(mob.id)?.isRobbed === true });
}, { entityTypes: OFTEN_CALM, eventTypes: [...ANGRY, ...CALM] });
world.afterEvents.entityHurt.subscribe(({ damageSource: { damagingEntity: by } }) => {
    if (by?.isValid && isPlayer(by)) hitters.set(by.id, system.currentTick);
}, { entityTypes: [PIGLIN, BRUTE] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => void hitters.delete(playerId));

/** Whether somebody leaves a player alone right now, although it is a monster. @param {Player} player @param {Entity} mob */
export function isCalm(player, mob) {
    if (!OFTEN_CALM.includes(mob.typeId) || attacks(player, mob)) return false;
    const found = angry.get(mob.id);
    if (!found || isCreative(player)) return true;
    // Piglins also go hunting, and gold keeps them from going for the player
    return mob.typeId === PIGLIN && !found.isRobbed && system.currentTick - (hitters.get(player.id) ?? -Infinity) > GRUDGE && ARMOR.some((slot) => GOLD.test(worn(player, slot)?.typeId ?? ""));
}
