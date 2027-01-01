import { Difficulty, system, world } from "@minecraft/server";
import { sees } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isOut, isPlayer } from "../lib/who.js";
import { hides, smokeIn } from "../dynamite/hiding.js";
import { isVictim } from "./foes.js";

/** What grazes and waves have in common: who is there right now, and whom they go for. */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{entity: Entity, eye: number, age: number, enemy?: string, target?: Entity, unseen: number}} Mob eye: how high its eyes are. enemy: the id of the one that hurt it last. unseen: for how many ticks it hasn't seen its target. */

const FOLLOW = 24;
/** After so many ticks without seeing somebody it gives up. */
const MEMORY = 60;
/** How often it looks around, in ticks. */
const INTERVAL = 10;

/** The eyes of a player or mob. @param {Entity} entity */
const eyesOf = (entity) => entity.getHeadLocation();
/** @param {Mob} mob @returns {Vector3} */
export const eyesOfMob = ({ entity, eye }) => ({ x: entity.location.x, y: entity.location.y + eye, z: entity.location.z });
/** @param {Entity} a @param {Entity} b */
export const between = (a, b) => Math.hypot(a.location.x - b.location.x, a.location.y - b.location.y, a.location.z - b.location.z);

/**
 * Does something with every mob of a kind in each tick. They are found again after the world or their land was loaded.
 * @template {Mob} T
 * @param {string} type
 * @param {(entity: Entity) => T} begin what is remembered about a new one
 * @param {(mob: T) => void} tick
 * @param {(player: Player) => boolean} isPrey which players it goes for by itself
 * @returns {Map<string, T>} all of them
 */
export function keep(type, begin, tick, isPrey) {
    /** @type {Map<string, T>} */
    const mobs = new Map();
    /** @param {Entity} entity */
    const add = (entity) => {
        if (entity.isValid && entity.typeId === type && !mobs.has(entity.id)) mobs.set(entity.id, begin(entity));
    };
    world.afterEvents.entitySpawn.subscribe(({ entity }) => add(entity));
    world.afterEvents.entityLoad.subscribe(({ entity }) => add(entity));
    world.afterEvents.worldLoad.subscribe(() => {
        for (const name of ["overworld", "nether", "the_end"]) for (const entity of world.getDimension(name).getEntities({ type })) add(entity);
    });
    world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity } }) => {
        const mob = mobs.get(hurtEntity.id);
        if (mob && damagingEntity && damagingEntity.id !== hurtEntity.id && damagingEntity.typeId !== type) mob.enemy = damagingEntity.id;
    });
    every(1, () => {
        if (!mobs.size) return;
        const peaceful = system.currentTick % 20 === 0 && world.getDifficulty() === Difficulty.Peaceful;
        for (const [id, mob] of mobs) {
            if (!mob.entity.isValid) mobs.delete(id);
            else if (peaceful) mob.entity.remove();
            else if ((mob.entity.getComponent("minecraft:health")?.currentValue ?? 0) > 0) {
                // Not all of them look around in the same tick.
                if (++mob.age % INTERVAL === 1) look(mob, isPrey);
                if (mob.target && !isStillThere(mob, mob.target)) mob.target = undefined;
                tick(mob);
            }
        }
    });
    return mobs;
}

/** @param {Mob} mob @param {Entity} target */
const isStillThere = (mob, target) => target.isValid && target.dimension.id === mob.entity.dimension.id && isVictim(target);

/** Finds its target: the one that hurt it, or the nearest player that it sees. @param {Mob} mob @param {(player: Player) => boolean} isPrey */
function look(mob, isPrey) {
    const { entity } = mob;
    const before = mob.target;
    const enemy = mob.enemy ? world.getEntity(mob.enemy) : undefined;
    if (enemy && isStillThere(mob, enemy) && between(entity, enemy) <= FOLLOW && !(isPlayer(enemy) && isOut(/** @type {Player} */ (enemy)))) mob.target = enemy;
    else {
        mob.enemy = undefined;
        const players = entity.dimension.getPlayers({ location: entity.location, maxDistance: FOLLOW, closest: 8 }).filter((player) => !isOut(player) && isVictim(player) && isPrey(player));
        mob.target = players.find((player) => canSee(mob, player)) ?? players.find((player) => player.id === before?.id);
    }
    if (!mob.target || mob.target.id !== before?.id || canSee(mob, mob.target)) mob.unseen = 0;
    else if ((mob.unseen += INTERVAL) > MEMORY) mob.target = mob.enemy = undefined;
}

/** Walls and smoke are in the way. @param {Mob} mob @param {Entity} target */
export function canSee(mob, target) {
    const { dimension } = mob.entity;
    const from = eyesOfMob(mob), to = eyesOf(target);
    return !target.getEffect("invisibility") && !hides(smokeIn(dimension), from, to) && sees(dimension, from, to);
}
