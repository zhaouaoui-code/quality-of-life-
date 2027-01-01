import { EntityDamageCause, ItemStack, system, world } from "@minecraft/server";
import { changeDamage } from "../lib/hits.js";
import { isCreative } from "../lib/items.js";
import { playSound } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { add, length, normalize, times } from "../lib/vectors.js";
import { isAlive, isBoss, isMonster, isPlayer, mayHurt } from "../lib/who.js";
import { splinter } from "./chipping.js";
import { breakGlass, cutVines, lightCampfire, mayChange } from "./cutting.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{power: number, punch: number, flame: boolean, gleams: boolean}} Force What the enchantments of a pouch do. */
/** @typedef {{entity: Entity, force: Force, spent: boolean, struck: boolean}} Flight spent: it has hit something, and hurts nobody any more. struck: it hurt somebody, and no shield was in the way. */
/** @typedef {{entity: Entity, place: Vector3, onTop: boolean, sharpAt: number, looseAt: number}} Lying onTop: feet can get to it. sharpAt: when it can hurt somebody again. looseAt: when it can be picked up, because it still shakes before. */

export const SHURIKEN = "quality_of_life:obsidian_shuriken";
export const PLAIN = { power: 0, punch: 0, flame: false, gleams: false };
/** One every one and a half seconds, out of a pouch or not. */
export const COOLDOWN = "quality_of_life_shuriken";
export const COOLDOWN_TICKS = 30;
/** In blocks per tick. */
const SPEED = 1.75;
/** The same as a bow that does 0.5 wrong. */
const SPREAD = 0.0172275 * 0.5;
/** What it does without Power, and the speed of an arrow that Power counts with. */
const DAMAGE = 7;
const ARROW_SPEED = 3;
/** One in so many shatters. */
const SHATTER_CHANCE = 4;
/** If it is slower than this, glass stops it like everything else. One that was just thrown gets through about four blocks of it. */
const GLASS_BREAKING_SPEED = 0.6;
const SPEED_AFTER_GLASS = 0.75;
const STEP_DAMAGE = 2;
const STEP_PAUSE = 20;
const STEP_HEIGHT = 0.5;
const STEP_MARGIN = 0.1;
const SHAKES_FOR = 7;
/** In seconds, like an arrow from a bow with Flame. */
const BURNS_FOR = 100;
const SETS_ON_FIRE_FOR = 5;
/** Whoever is slower stands still, in blocks per tick. */
const WALKING_SPEED = 0.003;
/** How many of those on the ground are looked at in one tick. */
const AT_ONCE = 12;
/** Those around a player who opens a world are loaded within this time. Everything that is loaded later comes from a place that nobody was at. */
const LOADING_TIME = 200;

const OWNER = "quality_of_life:owner";
const FREE = "quality_of_life:free";
const ON_TOP = "quality_of_life:on_top";
const STUCK = "quality_of_life:stuck";

/** @type {Map<string, Flight>} */
const flying = new Map();
/** @type {Map<string, Lying>} */
const lying = new Map();

/** What Power adds to a shuriken, as much as to an arrow from a fully drawn bow. @param {number} power */
const damageOf = (power) => (power > 0 ? Math.ceil(ARROW_SPEED * ((DAMAGE - 0.1) / ARROW_SPEED + 0.5 * power + 0.5)) : DAMAGE);

/** @param {Player} player @param {Force} force */
export function throwOne(player, force) {
    const eyes = player.getHeadLocation();
    const wrong = () => (Math.random() + Math.random() - 1) * SPREAD * 2;
    const look = normalize(add(player.getViewDirection(), { x: wrong(), y: wrong(), z: wrong() }));
    const own = player.getVelocity();
    const velocity = add(times(look, SPEED), { x: own.x, y: player.isOnGround ? 0 : own.y, z: own.z });
    const entity = player.dimension.spawnEntity(SHURIKEN, { x: eyes.x, y: eyes.y - 0.1, z: eyes.z });
    entity.setDynamicProperty(OWNER, player.id);
    // nobody gets an item for one that cost nothing
    if (isCreative(player)) entity.setDynamicProperty(FREE, true);
    if (force.gleams) entity.setProperty("quality_of_life:gleams", true);
    if (force.flame) entity.setOnFire(BURNS_FOR, true);
    const flight = { entity, force, spent: false, struck: false };
    flying.set(entity.id, flight);
    const projectile = entity.getComponent("minecraft:projectile");
    if (projectile) {
        projectile.owner = player;
        projectile.shoot(velocity);
    }
    clearWay(flight, entity.location, velocity);
    playSound(player.dimension, "item.trident.throw", eyes, { volume: 0.5, pitch: 1.5 + Math.random() * 0.3 });
    player.playAnimation("animation.quality_of_life.throw", { blendOutTime: 0.1 });
}

/** The player who threw it, if still here. @param {Entity} shuriken @returns {Player | undefined} */
function throwerOf(shuriken) {
    const id = shuriken.getDynamicProperty(OWNER);
    const thrower = typeof id === "string" ? world.getEntity(id) : undefined;
    return thrower && isPlayer(thrower) ? /** @type {Player} */ (thrower) : undefined;
}

/** Cuts vines and breaks glass before the shuriken gets there in the next tick. @param {Flight} flight @param {Vector3} from @param {Vector3} velocity */
function clearWay({ entity }, from, velocity) {
    const thrower = throwerOf(entity);
    if (!mayChange(thrower, entity.getDynamicProperty(OWNER) !== undefined)) return;
    cutVines(entity.dimension, from, velocity, thrower);
    if (length(velocity) >= GLASS_BREAKING_SPEED && breakGlass(entity.dimension, from, times(velocity, 1.1))) entity.applyImpulse(times(velocity, SPEED_AFTER_GLASS - 1));
}

every(1, () => {
    for (const [id, flight] of flying) {
        if (!flight.entity.isValid) flying.delete(id);
        else if (!flight.spent) clearWay(flight, flight.entity.location, flight.entity.getVelocity());
    }
});

/** One in four shatters, once per throw. @param {Flight} flight @returns {boolean} whether it did */
function shatters(flight) {
    if (flight.spent) return false;
    flight.spent = true;
    if (Math.floor(Math.random() * SHATTER_CHANCE) !== 0) return false;
    const { dimension, location } = flight.entity;
    splinter(dimension, location, 24, 0.15);
    playSound(dimension, "random.glass", location, { volume: 0.8, pitch: 1.2 + Math.random() * 0.3 });
    flying.delete(flight.entity.id);
    flight.entity.remove();
    return true;
}

world.afterEvents.projectileHitBlock.subscribe((event) => {
    const { projectile } = event;
    if (!projectile.isValid || projectile.typeId !== SHURIKEN) return;
    const { block, face } = event.getBlockHit();
    const flight = flying.get(projectile.id);
    if (flight && !flight.spent && projectile.hasComponent("minecraft:onfire") && mayChange(throwerOf(projectile), true)) lightCampfire(block);
    if (flight && shatters(flight)) return;
    flying.delete(projectile.id);
    projectile.setProperty(STUCK, true);
    projectile.setDynamicProperty(ON_TOP, face === "Up");
    lie(projectile, SHAKES_FOR);
});

/** @param {Entity} entity @param {number} shakes */
function lie(entity, shakes = 0) {
    lying.set(entity.id, { entity, place: entity.location, onTop: entity.getDynamicProperty(ON_TOP) === true, sharpAt: 0, looseAt: system.currentTick + shakes });
}

world.beforeEvents.entityHurt.subscribe((event) => {
    const shuriken = event.damageSource.damagingProjectile;
    if (shuriken?.typeId !== SHURIKEN) return;
    const flight = flying.get(shuriken.id);
    if (flight?.spent) event.cancel = true;
    else if (flight) {
        flight.struck = true;
        changeDamage(event, (damage) => damage * damageOf(flight.force.power) / DAMAGE);
    }
});

world.afterEvents.projectileHitEntity.subscribe((event) => {
    const { projectile } = event;
    if (!projectile.isValid || projectile.typeId !== SHURIKEN) return;
    const flight = flying.get(projectile.id);
    if (!flight || flight.spent) return;
    const target = event.getEntityHit().entity;
    const way = normalize({ x: event.hitVector.x, y: 0, z: event.hitVector.z });
    if (flight.struck && target?.isValid && isAlive(target)) {
        if (flight.force.punch > 0) target.applyKnockback({ x: way.x * 0.6 * flight.force.punch, z: way.z * 0.6 * flight.force.punch }, 0.1);
        // water may have put it out on its way
        if (projectile.hasComponent("minecraft:onfire")) target.setOnFire(SETS_ON_FIRE_FOR, true);
    }
    if (shatters(flight)) return;
    // it drops at their feet
    projectile.clearVelocity();
    projectile.applyImpulse({ x: event.hitVector.x * -0.02, y: event.hitVector.y * -0.2, z: event.hitVector.z * -0.02 });
});

// Those on the ground: whoever walks over one gets hurt, and players have it then.
let turn = 0;
every(2, () => {
    const all = [...lying.values()];
    const count = Math.min(AT_ONCE * 2, all.length);
    for (let i = 0; i < count; i++) {
        const one = all[(turn + i) % all.length];
        if (!one.entity.isValid) lying.delete(one.entity.id);
        else if (moved(one)) fall(one);
        else touch(one);
    }
    turn = all.length > 0 ? (turn + count) % all.length : 0;
});

/** @param {Lying} one */
function moved({ entity, place }) {
    const { x, y, z } = entity.location;
    return Math.abs(x - place.x) + Math.abs(y - place.y) + Math.abs(z - place.z) > 0.02;
}

/** What it was stuck in is gone. @param {Lying} one */
function fall({ entity }) {
    lying.delete(entity.id);
    entity.setProperty(STUCK, false);
    flying.set(entity.id, { entity, force: PLAIN, spent: true, struck: false });
}

/** @param {Lying} one */
function touch(one) {
    const { entity, place } = one;
    for (const other of entity.dimension.getEntities({ location: place, maxDistance: 3, excludeTypes: [SHURIKEN, "minecraft:item", "minecraft:xp_orb"] })) {
        if (!other.isValid || !isAlive(other)) continue;
        if (isPlayer(other)) {
            if (touchedByPlayer(one, /** @type {Player} */ (other))) return;
        } else if (one.onTop && isUnderFeetOf(one, other)) stepOn(one, other);
    }
}

/** Whether the box of somebody, made a little larger, reaches the shuriken. @param {Lying} one @param {Entity} other @param {number} sideways @param {number} upwards */
function reaches({ place }, other, sideways, upwards) {
    const { center, extent } = other.getAABB();
    return Math.abs(center.x - place.x) < extent.x + sideways + 0.25 && Math.abs(center.z - place.z) < extent.z + sideways + 0.25
        && place.y < center.y + extent.y + upwards && place.y + 0.5 > center.y - extent.y - upwards;
}

/** @param {Lying} one @param {Entity} other */
const isUnderFeetOf = (one, other) => other.isOnGround && !other.isSneaking && !other.hasComponent("minecraft:riding") && Math.abs(other.location.y - one.place.y) < STEP_HEIGHT && reaches(one, other, STEP_MARGIN, STEP_HEIGHT);

/** Players step on it before they have it. Those who sneak pick it up with care, and from as far away as everything else. @param {Lying} one @param {Player} player @returns {boolean} whether it is gone */
function touchedByPlayer(one, player) {
    if (system.currentTick < one.looseAt || player.getGameMode() === "Spectator" || !reaches(one, player, 1, 0.5)) return false;
    if (one.onTop && hasToStepOnIt(one, player)) {
        if (!isUnderFeetOf(one, player)) return false;
        stepOn(one, player);
        if ((player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0) return false;
    }
    const { entity } = one;
    // those from creative mode are for nobody, but without this nobody could ever get them out of the way
    if (entity.getDynamicProperty(FREE) !== true) {
        const left = player.getComponent("minecraft:inventory")?.container?.addItem(new ItemStack(SHURIKEN));
        if (left) return false;
        playSound(player.dimension, "random.pop", entity.location, { volume: 0.2, pitch: 1.6 + Math.random() * 1.2 });
    }
    lying.delete(entity.id);
    entity.remove();
    return true;
}

/** Whether they get to it on foot. Whoever jumps past it gets it after landing on it. @param {Lying} one @param {Player} player */
function hasToStepOnIt({ place }, player) {
    if (player.isSneaking || isCreative(player) || player.hasComponent("minecraft:riding") || place.y - player.location.y >= 0.7) return false;
    return player.isOnGround || (!player.isInWater && !player.isClimbing && !player.isGliding);
}

/** @param {Lying} one @param {Entity} walker */
function stepOn(one, walker) {
    const { x, z } = walker.getVelocity();
    if (system.currentTick < one.sharpAt || Math.hypot(x, z) <= WALKING_SPEED || !hurtsFeetOf(one, walker)) return;
    // nobody did this to them, so they don't get angry at whoever threw it
    if (walker.applyDamage(STEP_DAMAGE, { cause: EntityDamageCause.contact })) one.sharpAt = system.currentTick + STEP_PAUSE;
}

/** Also those of its owner, but not of their pets and friends. Bosses don't even notice it. @param {Lying} one @param {Entity} walker */
function hurtsFeetOf({ entity }, walker) {
    const thrower = throwerOf(entity);
    return !isBoss(walker) && (thrower ? walker.id === thrower.id || mayHurt(thrower, walker) : isMonster(walker));
}

// They would pile up in places where nobody comes back to, so they are gone once nobody is near enough to keep the place loaded.
// Those around the players are still there after closing and opening the world.
let openedAt = Infinity;
world.afterEvents.playerSpawn.subscribe(({ initialSpawn }) => {
    if (initialSpawn) openedAt = Math.min(openedAt, system.currentTick);
});
world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (!entity.isValid || entity.typeId !== SHURIKEN) return;
    if (system.currentTick > openedAt + LOADING_TIME) entity.remove();
    else found(entity);
});
world.afterEvents.worldLoad.subscribe(findAll);

function findAll() {
    for (const id of ["overworld", "nether", "the_end"]) for (const entity of world.getDimension(id).getEntities({ type: SHURIKEN })) found(entity);
}

if (TESTING) {
    // the same as after closing and opening the world: all that the script knew is gone
    system.afterEvents.scriptEventReceive.subscribe(({ id }) => {
        if (id !== "quality_of_life:obsidian_restart") return;
        flying.clear();
        lying.clear();
        findAll();
    });
}

/** One from before the world was opened. @param {Entity} entity */
function found(entity) {
    if (flying.has(entity.id) || lying.has(entity.id)) return;
    if (entity.getProperty(STUCK) === true) lie(entity);
    else flying.set(entity.id, { entity, force: PLAIN, spent: true, struck: false });
}
