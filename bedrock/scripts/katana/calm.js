// Endermen and piglins leave players alone until something makes them angry. Whoever dashes past calm ones doesn't want to wake them. Piglin brutes aren't among them, because they attack everybody.
import { EquipmentSlot, system, world } from "@minecraft/server";
import { attacks } from "../hammer/targets.js";
import { isCreative, worn } from "../lib/items.js";
import { distance } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

const PIGLIN = "minecraft:piglin", PIGLINS = [PIGLIN, "minecraft:piglin_brute"], OFTEN_CALM = ["minecraft:enderman", "minecraft:zombie_pigman", PIGLIN];
/** The events of the game that make them angry and calm again. The last one of the first is for piglins who see somebody break gold or open a chest. */
const ROBBED = "important_block_destroyed_event", ANGRY = ["minecraft:become_angry", "become_angry_event", ROBBED], CALM = ["minecraft:on_calm", "become_calm_event"];
/** Whom piglins go for besides players: grown hoglins, withers and wither skeletons. */
const PREY = ["hoglin_huntable", "wither"];
/** So far piglins see, and call each other, in blocks. */
const NEAR = 16;
/** So long they are angry with somebody, in ticks. */
const GRUDGE = 600;
const ARMOR = [EquipmentSlot.Head, EquipmentSlot.Chest, EquipmentSlot.Legs, EquipmentSlot.Feet], GOLD = /^minecraft:golden_/;

/** Who is angry now. The game doesn't tell with whom. hunts: whether it may only be after its prey. @type {Map<string, {mob: Entity, hunts: boolean}>} */
const angry = new Map();
/** When somebody has given piglins a reason to go for them for the last time, no matter what they wear. @type {Map<string, number>} */
const reasons = new Map();

/** @param {Entity} mob */
const isHunting = ({ dimension, location, typeId }) => typeId === PIGLIN && (PREY.some((family) => dimension.getEntities({ families: [family], location, maxDistance: NEAR }).length > 0)
    // Or one that hunts has called it
    || [...angry.values()].some(({ hunts, mob }) => hunts && mob.dimension.id === dimension.id && distance(mob.location, location) <= NEAR));

world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity: mob, eventId }) => {
    for (const [id, one] of angry) if (!one.mob.isValid) angry.delete(id);
    if (CALM.includes(eventId)) angry.delete(mob.id);
    else if (mob.isValid) angry.set(mob.id, { mob, hunts: eventId !== ROBBED && (angry.get(mob.id)?.hunts ?? isHunting(mob)) });
    // They go for whoever is near then
    if (eventId === ROBBED && mob.isValid) mob.dimension.getPlayers({ location: mob.location, maxDistance: NEAR }).forEach(giveReason);
}, { entityTypes: OFTEN_CALM, eventTypes: [...ANGRY, ...CALM] });

/** @param {Entity} player */
function giveReason(player) {
    if (player.isValid && isPlayer(player)) reasons.set(player.id, system.currentTick);
}
world.afterEvents.entityHurt.subscribe(({ damageSource: { damagingEntity: by }, hurtEntity }) => {
    if (by?.isValid && hurtEntity.isValid && PIGLINS.includes(hurtEntity.typeId)) giveReason(by);
    if (by?.isValid && PIGLINS.includes(by.typeId)) giveReason(hurtEntity);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void reasons.delete(playerId));

/** Whether somebody leaves a player alone right now, although it is a monster. @param {Player} player @param {Entity} mob */
export function isCalm(player, mob) {
    if (!OFTEN_CALM.includes(mob.typeId) || attacks(player, mob)) return false;
    const found = angry.get(mob.id);
    if (!found || isCreative(player)) return true;
    // Gold keeps piglins that hunt from going for the player too
    return found.hunts && system.currentTick - (reasons.get(player.id) ?? -Infinity) > GRUDGE && ARMOR.some((slot) => GOLD.test(worn(player, slot)?.typeId ?? ""));
}
