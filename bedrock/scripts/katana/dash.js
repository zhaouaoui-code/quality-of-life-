// A Dash Katana in each hand, crossed in front of the player: they shoot forward behind the blades, through everybody in the way, and nothing hurts them meanwhile. Then they have to rest.
import { EntityDamageCause as Cause, EquipmentSlot, GameMode, PlayerPermissionLevel, system, world } from "@minecraft/server";
import { hurry } from "../armor/speed.js";
import { foodOf } from "../lib/food.js";
import { wearOut, worn } from "../lib/items.js";
import { blockAt } from "../lib/places.js";
import { isHarming } from "../lib/harm.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { add, dot, length, minus, times } from "../lib/vectors.js";
import { isAlive } from "../lib/who.js";
import { isStunned } from "../lightning/stun.js";
import { isRoots } from "../mushrooms/ground.js";
import { bleed, hasTotem } from "./bleeding.js";
import { isCalm } from "./calm.js";
import { showCross, showEnd, showHit, showOpening, showRush, showWay } from "./dash_looks.js";
import { groundUnder, lookAhead, pastSolid, reachOf } from "./dash_way.js";
import { getsHungry, hasToRest, hush, isTooHungry, say } from "./guard.js";
import { isGuarding, setGuarding } from "./guarding.js";
import { DASH_KATANA, hasPair, isKatana } from "./pattern.js";
import { isOpen } from "./reach.js";
import { Rest } from "./rest.js";
import { HEAVY, isMeant } from "./shove.js";
import { enchant, levelOf, strengthOf, strike } from "./strike.js";
import { forget, putOut, shelter, unshelter, wasHit } from "./unhurt.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/**
 * @typedef {object} Dash
 * @property {Player} player
 * @property {string} dimension
 * @property {number} slot where the katana of the main hand is, also if they choose another slot meanwhile
 * @property {import("@minecraft/server").ItemStack | undefined} katana that one as it was when they began. Its enchantments count, also if it breaks
 * @property {number} start
 * @property {Vector3} way
 * @property {number} length how far it goes
 * @property {Vector3} from where it began
 * @property {Vector3} last where the player was a tick ago
 * @property {Vector3} speed how they moved then, as long as the blades cross
 * @property {number} pushed how far the last push should have brought them since then
 * @property {number} sent how far all of the pushes should have brought them
 * @property {Vector3 | undefined} skipped to where they just got past something solid
 * @property {number | undefined} floor how high the ground is that the player goes along, or nothing in the air
 * @property {number} base how high the ground is where they began or that they went along last
 * @property {number | undefined} end when it was over
 * @property {boolean} isTaken whether something else took the player away from the way
 * @property {boolean} isFree whether nothing was in the way of a push, so that one has to see it
 * @property {number | undefined} rushed when the player was last seen shooting forward
 * @property {Set<string>} met everybody who got a cut
 */

/** How long the blades take to cross, and how long nothing hurts the player after the way, in ticks. */
const CROSSING = 2, AFTER = 2;
/** How far the player gets in each tick, in blocks. That makes 7. And how much of that is left in water and in lava. */
const STEPS = [1.5, 1.4, 1.25, 1.1, 0.95, 0.8], WADING = 0.5;
/** Whoever runs or walks meanwhile gets faster or slower by that. So each push makes up for the last ones, but not by more than this part of it. */
const LEAST = 0.4, MOST = 1.1;
/** Whoever gets no further than this part of a push, and has no more room than this, has come to a wall. */
const STUCK = 0.3, NO_ROOM = 0.1;
/** Whoever gets so much further in a tick than all pushes bring them, or so far to any other side, was taken there by something else. And whoever stands still after that is known by less, in blocks. */
const TAKEN = 1.5, FELL = 2, TAKEN_STILL = 1, STILL = 0.01;
/** As long as the blades cross they go on as before. With a slow connection as much as that can come at once, in ticks. */
const AT_ONCE = 5;
/** So far apart they look for what holds them. */
const NEAR = 0.4;
/** As fast somebody flies on who is in the air then, in blocks per tick, like after a jump while running. */
const FLIES_ON = 0.28;
/** Whoever just climbed a step is still so little above it, and doesn't fly. */
const LOW = 0.1;
/** Whoever is faster than this, in blocks per tick, is still on the way. With a slow connection that can be so many ticks later. */
const LATE = 10, FAST = 0.5;
/** So long after the end they can dash again. */
const REST = 200;
const DAMAGE = 6, MOST_HIT = 5;
const HALT = { x: 0, y: 0, z: 0 };
/** What it costs: food, how much it wears out each of the katanas, and how much more for each enemy. */
const FOOD = 1, WEAR = 2, WEAR_EACH = 1;
/** How far to the sides of the body the blades get, and how high above the feet they are. */
const ASIDE = 0.5, CHEST = 0.9;
/** How hard each level of Knockback pushes somebody to the side, and how high. That makes about a block. Whoever stands closer to the middle of the way than this, in blocks, goes to either side by turns. */
const PUSH = 0.6, LIFT = 0.2, MIDDLE = 0.1;
/** How much further away than any place on them the feet of somebody big can be. */
const BIG = 7;
/** What lies around in great numbers. */
const LITTER = ["minecraft:item", "minecraft:xp_orb"];
/** The surface of lava is so far below the edge of the land around it. */
const SURFACE = 0.11;

/** How far the player gets from a tick on. @param {number} tick */
const wayFrom = (tick) => STEPS.slice(tick).reduce((sum, step) => sum + step, 0);

/** @type {Map<string, Dash>} */
const dashes = new Map();
/** Who hasn't touched the ground since their last dash. @type {Map<string, Player>} */
const flying = new Map();
const resting = new Rest({ property: "quality_of_life:dash_rest", cooldown: "quality_of_life_dash_katana", isBusy: (player) => dashes.has(player.id), pitch: 1.2 });

/** @param {Player} player */
const touchesGround = (player) => player.isOnGround || player.isInWater || player.isClimbing || player.isFlying || player.hasComponent("minecraft:riding");

/** Whether a cobweb or roots hold whoever stands there. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place */
const isSticky = (dimension, place) => [0, 1].some((high) => {
    const type = blockAt(dimension, { ...place, y: place.y + high })?.typeId;
    return type !== undefined && (type === "minecraft:web" || isRoots(type));
});
/** @param {Player} player */
const isHeld = (player) => isStunned(player) || isSticky(player.dimension, player.location);

/** @param {Player} player */
const isWading = (player) => player.isInWater || /lava$/.test(blockAt(player.dimension, { ...player.location, y: player.location.y + SURFACE })?.typeId ?? "");

/** @param {Player} player */
function isUnderWater(player) {
    const block = blockAt(player.dimension, player.getHeadLocation());
    return block !== undefined && (block.isWaterlogged || block.typeId.endsWith("water"));
}

/** @param {Player} player */
const canDash = (player) => hasPair(player, DASH_KATANA) && isAlive(player) && player.getGameMode() !== GameMode.Spectator && !isHeld(player)
    && !player.isSleeping && !player.isGliding && !player.isFlying && !player.isSwimming && !player.hasComponent("minecraft:riding") && !isUnderWater(player);

/** Says so, if somebody hasn't landed since their last dash. @param {Player} player */
function hasToLand(player) {
    const isFlying = flying.has(player.id) && !touchesGround(player);
    if (isFlying) say(player, "in_the_air");
    return isFlying;
}

/** Called when somebody with two Dash Katanas uses one. @param {Player} player */
export function dash(player) {
    if (isGuarding(player) || !canDash(player) || hasToRest(player, resting) || hasToLand(player) || isTooHungry(player)) return;
    /** @type {Dash} */
    const dash = {
        player, dimension: player.dimension.id, slot: player.selectedSlotIndex, katana: worn(player), start: system.currentTick, way: { x: 0, y: 0, z: 1 }, length: wayFrom(0), from: player.location, last: player.location, speed: player.getVelocity(),
        pushed: 0, sent: 0, skipped: undefined, floor: undefined, base: -Infinity, end: undefined, isTaken: false, isFree: false, rushed: undefined, met: new Set(),
    };
    dashes.set(player.id, dash);
    setGuarding(player.id, true);
    shelter(player);
    resting.announce(player, REST);
    const hunger = player.getComponent("minecraft:player.hunger");
    if (hunger && getsHungry(player)) hunger.setCurrentValue(hunger.currentValue - Math.min(FOOD, foodOf(player)));
    wear(dash, WEAR);
    hush(player);
    showCross(player);
}

/** Both katanas with which it began wear out, also if the first one breaks. @param {Dash} dash @param {number} amount */
function wear({ player, slot }, amount) {
    for (const one of [slot, EquipmentSlot.Offhand]) if (isKatana(worn(player, one))) wearOut(player, amount, one);
}

every(1, () => {
    /** @type {unknown} */
    let mistake;
    for (const dash of dashes.values()) {
        try {
            pass(dash);
        } catch (error) {
            // Nobody may stay unhurt for ever because of it, and the others go on
            mistake ??= error;
            finish(dash);
        }
    }
    for (const [id, player] of flying) if (!player.isValid || touchesGround(player)) flying.delete(id);
    if (mistake) throw mistake;
});

/** Called in every tick. @param {Dash} dash */
function pass(dash) {
    const { dimension, player, start } = dash, age = system.currentTick - start - CROSSING;
    if (!player.isValid || !isAlive(player) || player.dimension.id !== dimension || player.hasComponent("minecraft:riding")) return finish(dash);
    putOut(player);
    if (age <= 0 && dash.end === undefined) {
        if (wasTakenBefore(dash)) return stopThere(dash);
        if (age === 0) begin(dash);
    }
    if (age >= 0 || dash.end !== undefined) go(dash, age);
}

/** Whether something else took the player somewhere while the blades crossed, and not their own feet, a fall or a push. @param {Dash} dash */
function wasTakenBefore(dash) {
    const { last, player, speed } = dash, now = player.getVelocity(), moved = minus(player.location, last);
    dash.last = player.location;
    dash.speed = now;
    // Whoever has just landed isn't fast any more, and whoever has just jumped wasn't before
    return [speed, now].every((one) => {
        const ticks = dot(moved, one) / (dot(one, one) || 1);
        return length(minus(moved, times(one, Math.min(Math.max(ticks, 0), AT_ONCE)))) > TAKEN;
    });
}

/** The blades are crossed, and the player shoots forward. @param {Dash} dash */
function begin(dash) {
    const { player } = dash, turn = player.getRotation().y * Math.PI / 180;
    dash.way = { x: -Math.sin(turn), y: 0, z: Math.cos(turn) };
    dash.from = dash.last = player.location;
    dash.base = groundUnder(player);
    hurry(player, true);
    showRush(player);
}

/** @param {Dash} dash @param {number} tick since the player began to shoot forward */
function go(dash, tick) {
    const { end, from, last, player, pushed, way } = dash, at = player.location, moved = dot(minus(at, last), way), now = system.currentTick;
    if (wasTaken(dash, at)) return stopThere(dash);
    dash.last = at;
    dash.skipped = undefined;
    if (moved > FAST) dash.rushed = now;
    if (end !== undefined) {
        if (!dash.isTaken) cutAll(dash, last, moved);
        // What tried to hurt them may have pushed them
        if (wasHit(player)) send(() => move(player, dash.isTaken ? HALT : flyOn(player, way)));
        // With a slow connection they can still be where they began
        const there = dash.isTaken ? end : dash.rushed ?? (dash.isFree ? Infinity : end);
        if (now - Math.max(end, Math.min(there, end + LATE)) >= AFTER) finish(dash);
        return;
    }
    if (player.isOnGround) dash.floor ??= at.y;
    dash.base = dash.floor ?? dash.base;
    const usual = STEPS[tick] ?? 0, wades = isWading(player), step = wades ? usual * WADING : usual;
    dash.length -= usual - step;
    const left = dash.length - dot(minus(at, from), way), push = untilSticky(player, way, step * Math.min(Math.max(left / (step + wayFrom(tick + 1) || 1), LEAST), MOST));
    const ahead = push ? lookAhead(player, way, push, dash.floor, dash.base, wades) : undefined, isOver = !ahead || isSticky(player.dimension, at) || tick > 0 && moved < STUCK * pushed && ahead.room < NO_ROOM;
    const next = isOver ? 0 : Math.min(push, Math.max(ahead.room, 0));
    dash.pushed = push;
    dash.sent += push;
    dash.isFree ||= next > FAST;
    if (!isOver) dash.floor = ahead.floor;
    cutAll(dash, last, moved + next, next < push ? [next] : STEPS.slice(tick).map((one) => one * push / usual));
    if (isOver) return arrive(dash);
    const past = pastSolid(player, way, push, left);
    showWay(player, way);
    send(() => {
        if (past && player.tryTeleport(past, { checkForBlocks: true })) {
            dash.skipped = past;
            dash.sent += dot(minus(past, at), way);
        }
        move(player, { ...times(way, push), y: ahead.up });
    });
}

/** Whether something else took the player somewhere since the last tick, like a command, an ender pearl or a chorus fruit. Pushes that are still on their way can all come at once. @param {Dash} dash @param {Vector3} at */
function wasTaken({ end, from, last, player, sent, skipped = last, way }, at) {
    const off = minus(at, skipped), ahead = dot(off, way), aside = Math.hypot(off.x - way.x * ahead, off.z - way.z * ahead), speed = player.getVelocity();
    if (end === undefined && Math.hypot(off.x, off.y, off.z) > TAKEN_STILL && Math.hypot(speed.x, speed.y, speed.z) < STILL) return true;
    return ahead > Math.max(sent - dot(minus(skipped, from), way), 0) + TAKEN || ahead < -TAKEN || aside > TAKEN || Math.abs(off.y) > Math.max(ahead, 0) + FELL + FELL * Math.abs(speed.y);
}

/** The dash is over where something else has taken the player, and nobody in between gets a cut. @param {Dash} dash */
function stopThere(dash) {
    const { player } = dash;
    dash.last = player.location;
    dash.skipped = undefined;
    dash.isTaken = true;
    send(() => move(player, HALT));
    if (dash.end !== undefined) return;
    dash.end = system.currentTick;
    letGo(player);
    showOpening(player);
}

/** How far a push gets somebody until something holds them. @param {Player} player @param {Vector3} way @param {number} push */
function untilSticky(player, way, push) {
    for (let far = NEAR; far < push; far += NEAR) if (isSticky(player.dimension, add(player.location, times(way, far)))) return far;
    return push;
}

/** How somebody moves on after it: in the air like after a jump, and on the ground they stand. @param {Player} player @param {Vector3} way */
const flyOn = (player, way) => touchesGround(player) ? HALT : { ...times(way, FLIES_ON), y: Math.min(player.getVelocity().y, 0) };

/** @param {Player} player @param {Vector3} speed in blocks per tick */
function move(player, speed) {
    player.clearVelocity();
    player.applyImpulse(speed);
}

/** The way is over, and the blades are torn apart. @param {Dash} dash */
function arrive(dash) {
    const { base, floor, player, way } = dash, high = player.location.y - (lookAhead(player, way, 0, floor, base, isWading(player))?.here ?? -Infinity);
    dash.end = system.currentTick;
    send(() => move(player, high < (floor === undefined ? LOW : Infinity) ? { x: 0, y: Math.min(-high, 0), z: 0 } : flyOn(player, way)));
    letGo(player);
    showOpening(player);
}

/** They can use their hands again. @param {Player} player */
function letGo(player) {
    setGuarding(player.id, false);
    hurry(player, false);
    resting.begin(player, REST);
}

/** @param {Dash} dash */
function finish({ end, player }) {
    // First what would stay for ever if something goes wrong in here
    dashes.delete(player.id);
    if (end === undefined) setGuarding(player.id, false);
    unshelter(player);
    if (!player.isValid) return;
    if (end === undefined) {
        letGo(player);
        showEnd(player);
    }
    if (!touchesGround(player)) flying.set(player.id, player);
}

world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    dashes.delete(playerId);
    flying.delete(playerId);
    forget(playerId);
    setGuarding(playerId, false);
});
// With some game rules one dies and is back before that is noticed
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    const dash = dashes.get(deadEntity.id);
    if (dash) finish(dash);
}, { entityTypes: ["minecraft:player"] });
// They have no hand free for a blow
world.beforeEvents.entityHurt.subscribe((event) => {
    const { cause, damagingEntity: by, damagingProjectile: shot } = event.damageSource, dash = by && dashes.get(by.id);
    if (dash && dash.end === undefined && !shot && !isHarming() && (cause === Cause.entityAttack || cause === Cause.maceSmash)) event.cancel = true;
});

// Whom it cuts

/** Cuts everybody whom the player touches on a piece of the way, one after the other. @param {Dash} dash @param {Vector3} from @param {number} length @param {number[]} [steps] how far the player gets in this tick and in those after it */
function cutAll(dash, from, length, steps = []) {
    const { met, player, way } = dash;
    // Visitors can't hurt anybody in a world
    if (met.size >= MOST_HIT || player.playerPermissionLevel === PlayerPermissionLevel.Visitor) return;
    const { dimension } = player, { center, extent } = player.getAABB(), side = { x: -way.z, y: 0, z: way.x }, front = reachOf(extent, way), wide = reachOf(extent, side) + ASIDE, feet = Math.min(from.y, player.location.y);
    /** @type {{other: Entity, far: number}[]} */
    const found = [];
    for (const other of dimension.getEntities({ location: add(from, times(way, length / 2)), maxDistance: Math.abs(length) / 2 + front + BIG, excludeTypes: LITTER })) {
        if (met.has(other.id) || other.id === player.id) continue;
        const its = other.getAABB(), to = minus(its.center, from), far = dot(to, way), deep = reachOf(its.extent, way);
        if (far + deep < -front || far - deep > length + front || Math.abs(dot(to, side)) > wide + reachOf(its.extent, side)) continue;
        if (its.center.y + its.extent.y < feet || its.center.y - its.extent.y > center.y + extent.y || !isMeant(player, other) || isCalm(player, other)) continue;
        const beside = add(from, times(way, Math.min(Math.max(far, 0), Math.max(length, 0))));
        if (isOpen({ ...beside, y: beside.y + CHEST }, other, BIG)) found.push({ other, far: far - deep });
    }
    let hits = 0;
    for (const { other } of found.sort((a, b) => a.far - b.far).slice(0, MOST_HIT - met.size)) {
        met.add(other.id);
        showHit(player, other, way, steps);
        if (cut(dash, other)) hits++;
    }
    if (hits) wear(dash, hits * WEAR_EACH);
}

/** Each cut is like a hit with the Dash Katana, with all of its enchantments. @param {Dash} dash @param {Entity} other @returns {boolean} whether it hurt them */
function cut(dash, other) {
    const { katana, player } = dash, speed = other.getVelocity(), hadTotem = hasTotem(other), isHurt = strike(player, other, strengthOf(player, katana, other, DAMAGE)) !== undefined;
    // A totem also saves them from the fire
    if (isHurt && other.isValid && hadTotem === hasTotem(other)) enchant(katana, other);
    if (!isAlive(other)) return isHurt;
    if (!HEAVY.has(other.typeId)) pushAside(dash, other, speed, isHurt ? levelOf(katana, "knockback") : 0);
    if (isHurt) bleed(player, other);
    return isHurt;
}

/** They hardly notice who rushed past, unless it was with Knockback. @param {Dash} dash @param {Entity} other @param {Vector3} speed how they moved before the cut @param {number} level */
function pushAside({ met, player, way }, other, speed, level) {
    const side = { x: -way.z, y: 0, z: way.x }, far = dot(minus(other.location, player.location), side);
    const force = PUSH * level * (Math.abs(far) > MIDDLE ? Math.sign(far) : met.size % 2 ? 1 : -1);
    try {
        other.clearVelocity();
        if (level) other.applyKnockback({ x: side.x * force, z: side.z * force }, LIFT);
        else other.applyImpulse(speed);
    } catch { /* nothing moves it */ }
}

/** How much later a push gets to the player, in ticks. Tests act like a slow connection with it. */
let lag = 0;
/** @param {() => void} action */
const send = (action) => lag ? void system.runTimeout(action, lag) : action();

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message, sourceEntity }) => {
    const player = /** @type {Player | undefined} */ (sourceEntity);
    if (id === "quality_of_life:dash_lag") lag = Number(message);
    if (id === "quality_of_life:dash_rest" && player) resting.begin(player, Number(message));
    if (id === "quality_of_life:dash_forget" && player) resting.forget(player);
    if (id === "quality_of_life:dash_look" && player) system.sendScriptEvent("quality_of_life_test:dash", JSON.stringify({ player: player.id, dashes: dashes.has(player.id), waits: resting.of(player) }));
});
