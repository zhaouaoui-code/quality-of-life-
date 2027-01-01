// In smoke one sees about 3 blocks far, and so do monsters. They lose players who stand in it or behind it.
import { EntityDamageCause, EquipmentSlot, system, world } from "@minecraft/server";
import { worn } from "../lib/items.js";
import { sees } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, distance, dot, eyes, middle, minus, times } from "../lib/vectors.js";
import { isOut } from "../lib/who.js";
import { cloudsIn, LIFT, THICK } from "./clouds.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./clouds.js").Cloud} Cloud */

/** How much smoke one can look through, in blocks. */
const SIGHT = 3;
/** How far from a cloud monsters could still be after somebody. */
const RANGE = 24;
/** How long a monster remembers somebody that it can't see any more, in ticks. */
const MEMORY = 60;
/** The effect is renewed all the time and ends soon after leaving the smoke. */
const INVISIBLE = 30;
// Every monster is looked at once in this many ticks, a few in each of them. Only very many at once take up to half a second.
const ROUND = 5;
const LONGEST = 10;
const AT_ONCE = 6;
const DECOY = "quality_of_life:gas_decoy";
const ARMOR = [EquipmentSlot.Head, EquipmentSlot.Chest, EquipmentSlot.Legs, EquipmentSlot.Feet];

/** @param {string} names */
const list = (names) => names.split(" ").map((name) => `minecraft:${name}`);
/** Nobody hides from these. */
const BOSSES = [...list("ender_dragon wither warden elder_guardian"), "quality_of_life:shroomlord"];
/** They see less far than this, or don't need to. */
const BOSS_RANGE = 64;
/** These hear or feel where somebody is, or are in peace with players who leave them alone. */
const UNTOUCHED = [...BOSSES, ...list("player item breeze creaking enderman zombie_pigman piglin")];
/** These don't care who has hurt them, so they can only be stopped. */
const STUBBORN = new Set(list("creeper slime magma_cube endermite guardian phantom"));

/** Monsters that see no player because of smoke. @type {Map<string, {mob: Entity, since: number, decoy?: Entity}>} */
const blinded = new Map();

/** All smoke of a dimension that is thick enough to hide somebody. @param {import("@minecraft/server").Dimension} dimension */
export const smokeIn = (dimension) => cloudsIn(dimension).filter((cloud) => cloud.gas === "smoke" && cloud.entity.isValid && cloud.thickness >= THICK);

/** Whether there is too much smoke between two places. @param {Cloud[]} clouds @param {Vector3} from @param {Vector3} to */
export function hides(clouds, from, to) {
    const far = distance(from, to);
    if (far <= SIGHT) return false;
    const way = times(minus(to, from), 1 / far);
    const crossed = clouds.filter((cloud) => isCrossed(cloud, from, way, far));
    if (crossed.length === 0) return false;
    const step = far / Math.ceil(far * 2);
    let smoke = 0;
    for (let at = step / 2; at < far; at += step) {
        const place = add(from, times(way, at));
        if (crossed.some((cloud) => cloud.fills(place))) smoke += step;
        if (smoke > SIGHT) return true;
    }
    return false;
}

/** Whether a line comes close enough to a cloud to go through it. @param {Cloud} cloud @param {Vector3} from @param {Vector3} way with a length of 1 @param {number} far */
function isCrossed(cloud, from, way, far) {
    const center = middle(cloud.spot);
    center.y += cloud.radius * LIFT;
    const nearest = Math.min(far, Math.max(0, dot(minus(center, from), way)));
    return distance(center, add(from, times(way, nearest))) < cloud.radius + 1.2;
}

/** The monsters that are looked at next, and what they could see. @type {{id: string, mob: Entity, smoke: Cloud[], players: Player[]}[]} */
let turns = [];
let atOnce = AT_ONCE;
let nextRound = 0;

every(1, () => {
    if (turns.length === 0 && system.currentTick >= nextRound) {
        nextRound = system.currentTick + ROUND;
        turns = findMonsters();
        atOnce = Math.max(AT_ONCE, Math.ceil(turns.length / LONGEST));
    }
    for (const { id, mob, smoke, players } of turns.splice(0, atOnce)) {
        if (!mob.isValid) continue;
        const near = players.filter((player) => player.isValid && distance(player.location, mob.location) < RANGE * 1.5);
        if (near.length > 0 && near.every((player) => hides(smoke, eyes(mob), eyes(player)))) confuse(mob, near);
        else calm(id);
    }
});

/** Everybody who could be after a player near some smoke. */
function findMonsters() {
    /** @type {Map<string, typeof turns[number]>} */
    const found = new Map();
    for (const dimension of new Set(world.getAllPlayers().map((player) => player.dimension))) {
        const smoke = smokeIn(dimension);
        if (smoke.length === 0) continue;
        const players = dimension.getPlayers().filter((player) => !isOut(player) && !vanishes(player, smoke));
        if (players.length === 0) continue;
        for (const cloud of smoke) {
            const monsters = dimension.getEntities({ location: middle(cloud.spot), maxDistance: cloud.radius * (1 + LIFT) + RANGE, families: ["monster"], excludeTypes: UNTOUCHED });
            for (const mob of monsters) found.set(mob.id, { id: mob.id, mob, smoke, players });
        }
    }
    for (const id of blinded.keys()) if (!found.has(id)) calm(id);
    return [...found.values()];
}

/** It sees players again. @param {string} id */
function calm(id) {
    const decoy = blinded.get(id)?.decoy;
    if (decoy?.isValid) decoy.remove();
    blinded.delete(id);
}

/** Somebody without armor who stands in smoke gets invisible, and monsters don't notice that one at all. Bosses must not be fooled like that. @param {Player} player @param {Cloud[]} smoke */
function vanishes(player, smoke) {
    if (!smoke.some((cloud) => cloud.fills(eyes(player)))) return false;
    if (BOSSES.some((type) => player.dimension.getEntities({ type, location: player.location, maxDistance: BOSS_RANGE, closest: 1 }).length > 0)) return false;
    if ((player.getEffect("invisibility")?.duration ?? 0) < INVISIBLE / 2) player.addEffect("invisibility", INVISIBLE, { showParticles: false });
    return !ARMOR.some((slot) => worn(player, slot));
}

/** Scripts can't make a monster forget somebody, but it turns to whoever hurt it last. So it gets a tiny prick from something in the ground that it can't reach, and is busy with that. @param {Entity} mob @param {Player[]} players */
function confuse(mob, players) {
    const entry = blinded.get(mob.id) ?? { mob, since: system.currentTick };
    blinded.set(mob.id, entry);
    if (system.currentTick - entry.since < MEMORY) return;
    if (STUBBORN.has(mob.typeId)) return void mob.addEffect("slowness", LONGEST + 5, { amplifier: 9, showParticles: false });
    // Somebody behind a wall is not the one it is after
    if (entry.decoy?.isValid || !players.some((player) => sees(mob.dimension, eyes(mob), eyes(player)))) return;
    const { location } = mob;
    entry.decoy = mob.dimension.spawnEntity(DECOY, { ...location, y: Math.max(location.y - 3, mob.dimension.heightRange.min) });
    const health = mob.getComponent("minecraft:health");
    const before = health?.currentValue ?? 0;
    mob.applyDamage(0.01, { cause: EntityDamageCause.entityAttack, damagingEntity: entry.decoy });
    if (mob.isValid && before > 0) health?.setCurrentValue(before);
}

// Those from before the world was closed
world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (entity.isValid && entity.typeId === DECOY) entity.remove();
});
