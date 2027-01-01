// Whom the hammer and its lightning may hit, and whom they look for by themselves.
import { system, world } from "@minecraft/server";
import { isCreative } from "../lib/items.js";
import { isFriend, isPlayer, ownerOf } from "../lib/who.js";
import { isEnemy, isVictim } from "../elementals/foes.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

/** They only attack whoever angers them. @param {string[]} names */
const game = (...names) => new Set(names.map((name) => `minecraft:${name}`));
const PEACEFUL = game("enderman", "zombie_pigman", "piglin", "piglin_brute");
/** And these fight back when a player hits them. */
const FIGHTS_BACK = game("enderman", "zombie_pigman", "piglin", "piglin_brute", "wolf", "bee", "iron_golem", "polar_bear", "llama", "trader_llama", "panda", "dolphin", "goat");
const VILLAGERS = game("villager", "villager_v2", "wandering_trader");
/** For how many ticks somebody counts as an attacker after the last blow. */
const ANGRY = 400;

/** For each player: who fights with them, and when the last blow was. @type {Map<string, Map<string, number>>} */
const fights = new Map();
/** @param {Entity} player @param {Entity} other */
export function remember(player, other) {
    const now = system.currentTick, list = fights.get(player.id) ?? new Map();
    for (const [id, time] of list) if (now - time > ANGRY) list.delete(id);
    list.set(other.id, now);
    fights.set(player.id, list);
}
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity } }) => {
    if (!damagingEntity?.isValid || damagingEntity.id === hurtEntity.id) return;
    if (isPlayer(hurtEntity)) remember(hurtEntity, damagingEntity);
    else if (isPlayer(damagingEntity) && hurtEntity.isValid && FIGHTS_BACK.has(hurtEntity.typeId)) remember(damagingEntity, hurtEntity);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => void fights.delete(playerId));

/** Whether a mob fights with a player. @param {Player} player @param {Entity} mob */
export const attacks = (player, mob) => !isCreative(player) && system.currentTick - (fights.get(player.id)?.get(mob.id) ?? -Infinity) <= ANGRY;
/** Mobs with a name, on a lead or of a player. @param {Entity} mob */
const isSomeones = (mob) => mob.nameTag !== "" || mob.getComponent("minecraft:leashable")?.isLeashed === true || mob.hasComponent("minecraft:is_tamed") || ownerOf(mob) !== undefined;

/**
 * Whether the hammer looks for this by itself, without being thrown at it: monsters, whoever attacks the player, and more of the kind that it was meant for.
 * @param {Player} player @param {Entity} mob @param {string} [prey] what it was meant for
 */
export function isWorthSeeking(player, mob, prey) {
    if (!isVictim(mob) || isPlayer(mob) || isFriend(player, mob)) return false;
    if (attacks(player, mob)) return true;
    return !isSomeones(mob) && ((isEnemy(mob) && !PEACEFUL.has(mob.typeId)) || (mob.typeId === prey && !VILLAGERS.has(mob.typeId)));
}
