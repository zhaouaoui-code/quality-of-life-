// Nobody loses the hammer. Whoever dies gets it back two seconds after they are back: it comes flying from where they died.
import { system, world } from "@minecraft/server";
import { blockAt, playSound } from "../lib/places.js";
import { everyPlayer } from "../lib/ticks.js";
import { add, distance, eyes, normalize, times } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";
import { comeFrom } from "./flight.js";
import { forget, giveBack, keep, keptBy, send } from "./kept.js";
import { findWall, inWorld } from "./rays.js";
import { isHammer, read, staysAfterDeath } from "./stack.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** How long the owner has to be back before they come, in ticks. */
const PAUSE = 40;
/** How far away they appear, in blocks. */
const FARTHEST = 20, CLOSEST = 8;
/** How much higher than the owner they may appear, for each block that they are away. */
const CLIMBS = [0.25, 0.1, 0];
/** How far beside the right direction they may appear, in degrees. */
const ASIDE = [0, 25, -25, 50, -50];
/** If a wall is closer than this in all of these directions, they come from somewhere else. */
const TOO_CLOSE = 4;
const ELSEWHERE = [80, -80, 110, -110, 140, -140, 180];
/** How far apart several of them fly, in degrees. */
const SPREAD = 12;
/** What lies in an anvil or at the pointer is only dropped a moment after death, and so close to it. */
const DROPS_FOR = 5, DROPS_WITHIN = 3;

const DIED = "quality_of_life:died";

/** Who just died. @type {Map<string, {player: Player, at: Vector3, dimension: string, until: number}>} */
const dead = new Map();
/** For how long somebody has been back. @type {Map<string, number>} */
const backFor = new Map();
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    dead.delete(playerId);
    backFor.delete(playerId);
});

world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (!deadEntity.isValid || !isPlayer(deadEntity)) return;
    const player = /** @type {Player} */ (deadEntity), { x, y, z } = player.location;
    player.setDynamicProperty(DIED, JSON.stringify({ x, y, z, dimension: player.dimension.id }));
    backFor.delete(player.id);
    if (!staysAfterDeath() || world.gameRules.keepInventory) return;
    dead.set(player.id, { player, at: { x, y, z }, dimension: player.dimension.id, until: system.currentTick + DROPS_FOR });
    const container = player.getComponent("minecraft:inventory")?.container;
    for (let slot = 0; container && slot < container.size; slot++) {
        const stack = container.getItem(slot);
        if (!isHammer(stack)) continue;
        keep(player, read(stack), slot, true);
        container.setItem(slot, undefined);
    }
});

// They may have been in the middle of repairing it, and the one that they just got does not know yet that it has to stay
world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!dead.size || !entity.isValid || entity.typeId !== "minecraft:item") return;
    const stack = entity.getComponent("minecraft:item")?.itemStack;
    if (!isHammer(stack)) return;
    for (const { player, at, dimension } of dead.values()) {
        if (!player.isValid || entity.dimension.id !== dimension || distance(entity.location, at) > DROPS_WITHIN) continue;
        keep(player, read(stack), player.selectedSlotIndex, true);
        entity.remove();
        return;
    }
});

/** Hammers that were in the air when their owner left, or when the world was closed, are in the inventory again. @param {Player} player */
export function recall(player) {
    for (const { id, hammer, slot, waits } of keptBy(player)) {
        if (waits) continue;
        forget(player, id);
        giveBack(player, hammer, slot);
    }
}
world.afterEvents.playerSpawn.subscribe(({ initialSpawn, player }) => {
    if (!player.isValid) return;
    if (initialSpawn) recall(player);
    if (keptBy(player).length) backFor.set(player.id, 0);
});
world.afterEvents.worldLoad.subscribe(() => world.getAllPlayers().forEach(recall));

everyPlayer(1, (player) => {
    const lately = dead.get(player.id);
    if (lately && system.currentTick > lately.until) dead.delete(player.id);
    const ticks = backFor.get(player.id);
    if (ticks === undefined || (player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0 || player.getGameMode() === "Spectator") return;
    backFor.set(player.id, ticks + 1);
    if (ticks + 1 < PAUSE) return;
    backFor.delete(player.id);
    bring(player);
});

/** Lets all hammers fly to their owner. @param {Player} player */
function bring(player) {
    const waiting = keptBy(player).filter((kept) => kept.waits);
    if (!waiting.length) return;
    send(player);
    const death = wayToDeath(player), far = death && Math.hypot(death.x, death.z);
    const way = !death || !far || far < 2 ? player.getRotation().y : Math.atan2(-death.x, death.z) * 180 / Math.PI;
    const away = far === undefined ? FARTHEST : Math.min(Math.max(far, CLOSEST), FARTHEST);
    // The first one in the middle, and the others beside it
    waiting.forEach((kept, i) => comeFrom(player, kept, findStart(player, way + (i % 2 ? 1 : -1) * Math.floor((i + 1) / 2) * SPREAD, away)));
    playSound(player.dimension, "item.trident.return", player.location, { volume: 1, pitch: 0.9 });
}

/** In which direction they died, or nothing if that was in another world. @param {Player} player */
function wayToDeath(player) {
    const saved = player.getDynamicProperty(DIED);
    if (typeof saved !== "string") return undefined;
    const { x, z, dimension } = JSON.parse(saved);
    return dimension === player.dimension.id ? { x: x - player.location.x, z: z - player.location.z } : undefined;
}

/** As far away as they can see in that direction, or a little beside it: most beds are in a room, and behind a wall nobody would notice it. @param {Player} player @param {number} way @param {number} far */
function findStart(player, way, far) {
    const best = findBest(player, way, far, ASIDE, 120);
    if (best.seen >= TOO_CLOSE) return best.place;
    const other = findBest(player, way, far, ELSEWHERE, 360);
    return other.seen > best.seen ? other.place : best.place;
}

/** One that is this many degrees beside the right direction would be worth nothing. @param {Player} player @param {number} way @param {number} far @param {number[]} directions @param {number} worthless */
function findBest(player, way, far, directions, worthless) {
    const eye = eyes(player);
    let most = 0, best = { place: eye, seen: 0 };
    for (const aside of directions) {
        for (const climb of CLIMBS) {
            const turn = (way + aside) * Math.PI / 180, look = normalize({ x: -Math.sin(turn), y: climb, z: Math.cos(turn) });
            const end = findWall(player.dimension, eye, add(eye, times(look, far)))?.place ?? add(eye, times(look, far)), seen = distance(eye, end);
            // Better a little less far than from the wrong side
            const worth = seen * (1 - Math.abs(aside) / worthless), place = add(eye, times(look, Math.max(seen - 0.4, 0.5)));
            if (worth <= most || !blockAt(player.dimension, inWorld(player.dimension, place))) continue;
            most = worth;
            best = { place, seen };
        }
    }
    return best;
}
