// The lightning bolt: whoever holds the button gathers lightning, and lets go to shoot.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { blockAt, playSound } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { add, distance, dot, eyes, minus, normalize, times } from "../lib/vectors.js";
import { isBoss, isOut, isPlayer } from "../lib/who.js";
import { distanceToBox, isFoe } from "../elementals/foes.js";
import { sparks } from "../lightning/looks.js";
import { showArcs } from "../lightning/stun.js";
import { throwHammer } from "./flight.js";
import { beside, findCharged, held, rest, rests, spend } from "./hand.js";
import { showBolt, showJump } from "./looks.js";
import { play } from "./poses.js";
import { findEntry, findWall, inWorld, seesSome } from "./rays.js";
import { stopSlam } from "./slam.js";
import { isBroken } from "./stack.js";
import { hurt } from "./strike.js";
import { isWorthSeeking } from "./targets.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{place: Vector3, target?: Entity}} Hit Where it ends, and who is there. */

/** About as far as an arrow from a fully drawn bow can fly. */
const RANGE = 120;
/** It goes this far at once, and only where the world is loaded. */
const STEP = 16;
/** The same as for arrows: how far off it can be. */
const MARGIN = 0.3;
/** The strongest leaders of zombies have almost 100 health, and armor doesn't help against it. */
const DAMAGE = 100;
/** For bosses, and those who almost are. */
const BOSS_DAMAGE = 25;
/** Two hearts for those that it jumps to. */
const JUMP_DAMAGE = 4;
const JUMP_REACH = 4, MOST_JUMPS = 5;
/** Whoever lets go before this throws the hammer. */
const TAP = 10;
/** The hammer goes up after this time, and the whole charge takes two seconds. */
const LIFT = 8, READY = 40;
const PAUSE = 30;
/** How much it wears the hammer down. */
const WEAR = 2;
/** For how long lightning runs over those who were hit. */
const ARCS = 30;
const CRACKLE_EVERY = 8;
const BAR = 24, BAR_EVERY = 2;
const HEAD_SIZE = 1.5;
const CRYSTAL = "minecraft:ender_crystal", DRAGON = "minecraft:ender_dragon";

/** Who holds the button, and since when. @type {Map<string, {player: Player, since: number, slot: number}>} */
const charging = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => void charging.delete(playerId));

/** @param {Player} player */
export function startCharging(player) {
    charging.set(player.id, { player, since: system.currentTick, slot: player.selectedSlotIndex });
    play(player, "wait");
}

/** @param {Player} player @param {boolean} [quiet] whether something else shows what happens now */
export function stopCharging(player, quiet = false) {
    const charge = charging.get(player.id);
    if (!charge) return;
    charging.delete(player.id);
    if (quiet || !player.isValid || system.currentTick - charge.since < LIFT) return;
    play(player, "rest");
    showMessage(player, "");
}

/** The player let go. It only costs something when it shoots. @param {Player} player @param {number} when */
export function release(player, when) {
    const charge = charging.get(player.id);
    if (!charge) return;
    const ticks = when - charge.since, hammer = held(player);
    const isReady = ticks >= READY;
    stopCharging(player, isReady);
    if (!hammer || isBroken(hammer) || player.selectedSlotIndex !== charge.slot) return;
    if (ticks < TAP) throwHammer(player, hammer);
    else if (isReady && findCharged(player)) shoot(player);
}

every(1, () => {
    for (const { player, since, slot } of charging.values()) {
        const ticks = system.currentTick - since;
        // Not while they slam the ground or leap, and then that is what everybody sees
        if (!player.isValid || player.selectedSlotIndex !== slot || !findCharged(player)) stopCharging(player);
        else if (rests(player)) stopCharging(player, true);
        else if (ticks >= LIFT) gather(player, ticks);
    }
});

/** Faster and higher, until it is ready. @param {Player} player @param {number} ticks */
function gather(player, ticks) {
    const { dimension } = player, done = ticks - LIFT, whole = READY - LIFT;
    if (done === 0) play(player, "gather");
    if (ticks % BAR_EVERY === 0) showBar(player, done / whole, ticks);
    if (done > whole) return;
    const above = add(add(eyes(player), beside(player, 0.45)), { x: 0, y: 0.55, z: 0 });
    sparks(dimension, above, 1 + Math.floor(done / 12), 0.4);
    if (done === whole) {
        playSound(dimension, "beacon.power", above, { volume: 0.6, pitch: 2 });
        sparks(dimension, above, 15, 0.8);
    } else if (done % CRACKLE_EVERY === 0) playSound(dimension, "quality_of_life.shock", above, { volume: 0.3, pitch: 0.8 + 1.1 * done / whole });
}

/** @param {Player} player @param {number} part @param {number} ticks */
function showBar(player, part, ticks) {
    const full = Math.min(Math.floor(part * BAR), BAR);
    const bar = `${part >= 1 && ticks % (2 * BAR_EVERY) === 0 ? "§f" : "§b"}${"|".repeat(full)}§8${"|".repeat(BAR - full)}`;
    showMessage(player, part < 1 ? bar : { rawtext: [{ text: `${bar} §f` }, { translate: "block.quality_of_life.thors_hammer.ready" }] });
}

/** @param {Player} player */
function shoot(player) {
    const hammer = findCharged(player);
    if (!hammer) return;
    const { dimension } = player, eye = eyes(player), look = player.getViewDirection();
    const hit = aim(player, eye, look);
    // In front of the hand, unless there is a wall
    const start = add(add(eye, times(look, Math.min(1, distance(eye, hit.place) / 2))), { ...beside(player, 0.35), y: -0.2 });
    stopSlam(player);
    spend(player, hammer, WEAR);
    rest(player, PAUSE);
    play(player, "shoot");
    showBolt(dimension, start, hit.place);
    playSound(dimension, "quality_of_life.thunderclap", start, { volume: 1.5, pitch: 1.7 });
    playSound(dimension, "quality_of_life.shock", start, { volume: 1, pitch: 1.4 });
    playSound(dimension, "quality_of_life.shock", hit.place, { volume: 2, pitch: 1 });
    sparks(dimension, hit.place, 30, 1);
    if (hit.target) strike(player, hit.target, hit.place, eye, distance(start, hit.place));
}

/** Goes on until something is in the way. @param {Player} player @param {Vector3} eye @param {Vector3} look @returns {Hit} */
function aim(player, eye, look) {
    const { dimension } = player;
    let from = eye;
    for (let way = STEP; way - STEP < RANGE; way += STEP) {
        const to = add(eye, times(look, Math.min(way, RANGE)));
        if ([to, times(add(from, to), 0.5)].some((place) => !blockAt(dimension, inWorld(dimension, place)))) break;
        const wall = findWall(dimension, from, to), end = wall?.place ?? to;
        const hit = findTarget(player, from, end);
        if (hit || wall) return hit ?? { place: end };
        from = to;
    }
    return { place: from };
}

/** Friends, pets, boats and the like are not in the way. @param {Player} player @param {Vector3} from @param {Vector3} to @returns {Hit | undefined} */
function findTarget(player, from, to) {
    let first = 2;
    /** @type {Entity | undefined} */
    let target;
    for (const entity of player.dimension.getEntities({ location: times(add(from, to), 0.5), maxDistance: distance(from, to) / 2 + 8 })) {
        if (entity.typeId !== CRYSTAL && (!isFoe(player, entity) || (isPlayer(entity) && isOut(/** @type {Player} */ (entity))))) continue;
        const box = entity.getAABB();
        const part = findEntry(from, to, box, MARGIN);
        // Someone who touches the player may be right behind them
        if (part === undefined || part >= first || (part === 0 && isBehind(from, to, box.center))) continue;
        first = part;
        target = entity;
    }
    return target && { place: add(from, times(minus(to, from), first)), target };
}
/** @param {Vector3} from @param {Vector3} to @param {Vector3} center */
const isBehind = (from, to, center) => (to.x - from.x) * (center.x - from.x) + (to.y - from.y) * (center.y - from.y) + (to.z - from.z) * (center.z - from.z) <= 0;

/** @param {Player} player @param {Entity} target @param {Vector3} place @param {Vector3} eye @param {number} far */
function strike(player, target, place, eye, far) {
    const { dimension } = player, center = target.typeId === DRAGON ? place : target.getAABB().center;
    // Before it dies, because then it may be gone
    const others = findOthers(player, target, center);
    const damage = target.typeId === DRAGON ? dragonDamage(target, eye, place) : isBoss(target) ? BOSS_DAMAGE : DAMAGE;
    // Neither armor nor resistance helps against the first one. Totems still save players
    if (hurt(player, target, damage, isPlayer(target) ? EntityDamageCause.sonicBoom : EntityDamageCause.override) && target.isValid) showArcs(target, ARCS);
    for (const other of others) {
        if (!other.isValid) continue;
        const middle = other.getAABB().center;
        if (!hurt(player, other, JUMP_DAMAGE, EntityDamageCause.sonicBoom)) continue;
        if (other.isValid) showArcs(other, ARCS);
        showJump(dimension, place, middle, far);
    }
}

/** Like the hammer it only seeks monsters, those who attack its owner, and more of what it was meant for. @param {Player} player @param {Entity} target @param {Vector3} center */
function findOthers(player, target, center) {
    return player.dimension.getEntities({ location: center, maxDistance: JUMP_REACH + 4 })
        .filter((mob) => mob.id !== target.id && distanceToBox(mob, center) <= JUMP_REACH && isWorthSeeking(player, mob, target.typeId) && seesSome(center, mob))
        .sort((a, b) => distanceToBox(a, center) - distanceToBox(b, center)).slice(0, MOST_JUMPS);
}

/** The dragon only feels a quarter of everything, and 1 more, except at its head. The game doesn't say where it was hit, so that is worked out here. @param {Entity} dragon @param {Vector3} from @param {Vector3} to */
function dragonDamage(dragon, from, to) {
    const head = dragon.getHeadLocation(), way = normalize(minus(to, from));
    const passes = add(from, times(way, dot(minus(head, from), way)));
    return distance(passes, head) <= HEAD_SIZE ? (BOSS_DAMAGE - 1) * 4 : BOSS_DAMAGE;
}
