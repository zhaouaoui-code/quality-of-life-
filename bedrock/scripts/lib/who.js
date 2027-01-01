import { Difficulty, system, world } from "@minecraft/server";
import { mayBuild, worn } from "./items.js";
import { TESTING } from "./testing.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */

/** Bosses and those that almost are: neither stunned nor slowed, and some weapons do less to them. The same list as the tag warp_immune of the Java mod. */
const BOSSES = new Set(["minecraft:ender_dragon", "minecraft:wither", "minecraft:warden", "minecraft:elder_guardian", "minecraft:ravager", "minecraft:breeze", "quality_of_life:shroomlord"]);
/** @param {Entity} entity */
export const isBoss = (entity) => BOSSES.has(entity.typeId);

/** Something that lives and can be hurt: no items, arrows, clouds and the like. @param {Entity} entity */
export function isAlive(entity) {
    return entity.isValid && entity.typeId !== "minecraft:armor_stand" && !entity.hasComponent("minecraft:projectile") && (entity.getComponent("minecraft:health")?.currentValue ?? 0) > 0;
}

/** @param {Entity} entity @param {string} family */
export const isOf = (entity, family) => entity.getComponent("minecraft:type_family")?.hasTypeFamily(family) ?? false;
/** Something that can't be hurt even if it has health, like a boat, or that isn't solid at all, like smoke. Ore gremlins only count as such so that wardens and withers leave them alone. @param {Entity} entity */
export const isThing = (entity) => isOf(entity, "inanimate") && !isOf(entity, "gremlin");
/** @param {Entity} entity */
export const isPlayer = (entity) => entity.typeId === "minecraft:player";
/** @param {Entity} entity */
export const isMonster = (entity) => isOf(entity, "monster");

/** The id of the player that an animal belongs to. @param {Entity} entity */
export const ownerOf = (entity) => entity.getComponent("minecraft:tameable")?.tamedToPlayerId ?? entity.getComponent("minecraft:is_tamed")?.tamedToPlayerId;

/** Somebody that an attack of a player has to spare: the player, the pets, what they ride and who rides with them. @param {Entity} player @param {Entity} other */
export function isFriend(player, other) {
    if (player.id === other.id || ownerOf(other) === player.id) return true;
    const mount = player.getComponent("minecraft:riding")?.entityRidingOn;
    return mount !== undefined && (mount.id === other.id || mount.id === other.getComponent("minecraft:riding")?.entityRidingOn?.id);
}

/** Whether players can hurt each other here. */
export const pvp = () => world.gameRules.pvp;
/** Whether an attack of a player may hurt somebody. @param {Entity} player @param {Entity} other */
export const mayHurt = (player, other) => isAlive(other) && !isFriend(player, other) && (!isPlayer(other) || pvp());

/** A player that mobs and attacks leave alone. @param {Player} player */
export const isOut = (player) => player.getGameMode() === "Creative" || player.getGameMode() === "Spectator";

/** What a shot of a monster does to somebody. Players lose less on easy and more on hard. The game does this by itself for blows, but not for shots. @param {number} damage @param {Entity} victim */
export function shotDamage(damage, victim) {
    const difficulty = isPlayer(victim) ? world.getDifficulty() : Difficulty.Normal;
    return difficulty === Difficulty.Easy ? Math.min(damage / 2 + 1, damage) : difficulty === Difficulty.Hard ? damage * 1.5 : damage;
}

/** The mob that each player used something on, and when. @type {Map<string, {id: string, tick: number}>} */
const lastUse = new Map();
/** @param {string} playerId @param {string} id */
const remember = (playerId, id) => void lastUse.set(playerId, { id, tick: system.currentTick });
world.beforeEvents.playerInteractWithEntity.subscribe(({ player, target }) => remember(player.id, target.id));
world.afterEvents.playerLeave.subscribe(({ playerId }) => void lastUse.delete(playerId));
if (TESTING) {
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        const { player, target } = id === "quality_of_life:clicked" ? JSON.parse(message) : {};
        if (player) remember(player, target);
    });
}

/** How far away somebody can be who uses something on a mob, and how many ticks later the mob can tell about it at most. */
const ARM = 8, LATE = 5;
/** Who just used one of these items on a mob, if that player may change things here. The event of the mob itself doesn't tell who it was. @param {Entity} entity @param {string[]} items */
export function userOn(entity, items) {
    if (!entity.isValid) return undefined;
    const near = entity.dimension.getPlayers({ location: entity.location, maxDistance: ARM, closest: 20 });
    const clicked = near.filter((player) => {
        const use = lastUse.get(player.id);
        return use?.id === entity.id && system.currentTick - use.tick <= LATE;
    });
    // The game doesn't tell about the clicks of simulated players. Then it was the one who looks at the mob, or else the nearest.
    const able = (clicked.length ? clicked : near).filter((player) => mayBuild(player) && items.includes(worn(player)?.typeId ?? ""));
    return able.find((player) => player.getEntitiesFromViewDirection({ maxDistance: ARM }).some((seen) => seen.entity.id === entity.id)) ?? able[0];
}
