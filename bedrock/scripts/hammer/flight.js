// A hammer that flies. It seeks up to three mobs, one after the other, and then comes back to the hand through everything that is in the way.
import { system, world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { blockAt, playSound, sees, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { add, distance, eyes, length, minus, normalize, times } from "../lib/vectors.js";
import { isAlive, isFriend, isPlayer, pvp } from "../lib/who.js";
import { isVictim } from "../elementals/foes.js";
import { sparks } from "../lightning/looks.js";
import { rest, rests, wearDown } from "./hand.js";
import { drop, forget, giveBack, keep } from "./kept.js";
import { play } from "./poses.js";
import { findEntry, findWall, inWorld, isInside } from "./rays.js";
import { chargesIn, isBroken, make, WHOLE } from "./stack.js";
import { isWorthSeeking } from "./targets.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./stack.js").Hammer} Hammer */

const DAMAGE = 8;
/** In blocks per tick. */
const SPEED = 2.5;
/** The same as a bow that does 0.5 wrong. */
const SPREAD = 0.0172275 * 0.5;
const GRAVITY = 0.05, DRAG = 0.99;
/** How hungry a throw makes: as much as sprinting for ten blocks. */
const EXHAUSTION = 1;
/** It rests this long after it was thrown, and again when it is back in the hand. */
const PAUSE = 20;
/** How many mobs one throw can hit. */
const MOST_HITS = 3;
/** It hits somebody it only just misses, like an arrow. */
const MARGIN = 0.3;
/** How far away the next mob can be. */
const SEEK_REACH = 10;
const SEEK_SPEED = 1.6;
/** It gives up on someone who runs or teleports away. */
const MOST_SEEK_TICKS = 30;
/** It turns around this far away from its owner, or after this time. */
const REACH = 32, MOST_FLIGHT_TICKS = 100;
/** For how long it sticks in a block before it comes back. */
const STUCK_TICKS = 4;
const RETURN_SPEED = 1.2, MOST_RETURN_SPEED = 3;
const CATCH_REACH = 0.6;
/** From this far away it comes back as fast as it can. From close by it is slower, or nobody would see it. */
const FULL_PACE = 32;
/** Something is wrong if it takes longer than that to get back. */
const MOST_HOME_TICKS = 200;
/** Its owner did not walk that far. */
const TOO_FAR = 64;
/** The place of an entity is its lowest point, and this is how far above it the middle of the hammer is. */
const MIDDLE = 0.25;

const BREEZE = "minecraft:breeze", ENDERMAN = "minecraft:enderman";
/** Blocks that break when something like a trident hits them. */
const FRAGILE = new Set(["minecraft:decorated_pot", "minecraft:chorus_flower"]);

/** All hammers that did not get back yet. @type {Set<Flight>} */
const flights = new Set();

class Flight {
    /** @param {Player} owner @param {Hammer} hammer @param {number} slot where in the inventory it came from @param {number} id under which its owner keeps it @param {Vector3} place @param {Vector3} velocity */
    constructor(owner, hammer, slot, id, place, velocity) {
        this.owner = owner;
        this.hammer = hammer;
        this.slot = slot;
        this.id = id;
        this.dimension = owner.dimension;
        /** Where its middle is. The entity gets there a moment later. */
        this.place = place;
        this.velocity = velocity;
        /** Who was hit already. @type {Set<string>} */
        this.struck = new Set();
        /** What kind of mob it was thrown at. @type {string | undefined} */
        this.prey = undefined;
        /** The mob it flies to. @type {Entity | undefined} */
        this.target = undefined;
        this.returning = false;
        /** Whether it flies right into the hand of its owner in this tick. */
        this.arrives = false;
        /** How fast it comes back, compared to other times. */
        this.pace = 1;
        /** How many it hit already. */
        this.hits = 0;
        this.flightTicks = 0;
        this.seekTicks = 0;
        this.returnTicks = 0;
        /** How long it is stuck in a block already, or -1. */
        this.stuckTicks = -1;
        this.entity = this.dimension.spawnEntity(WHOLE, inWorld(this.dimension, { x: place.x, y: place.y - MIDDLE, z: place.z }), { initialRotation: 0 });
        this.entity.setProperty("quality_of_life:kind", isBroken(hammer) ? "broken" : chargesIn(hammer) > 0 ? "charged" : "whole");
        this.point();
        flights.add(this);
    }

    /** Lets its head point to where it flies. */
    point() {
        const { x, y, z } = this.velocity, { entity } = this;
        entity.setProperty("quality_of_life:still", this.stuckTicks >= 0);
        if (this.stuckTicks >= 0 || length(this.velocity) < 0.01) return;
        entity.setProperty("quality_of_life:yaw", Math.atan2(x, z) * 180 / Math.PI);
        entity.setProperty("quality_of_life:pitch", Math.atan2(y, Math.hypot(x, z)) * 180 / Math.PI);
    }

    tick() {
        const { entity, owner } = this;
        if (!owner.isValid) {
            // Whoever left gets it back together with everything else
            this.end();
            return;
        }
        // Gone with a command, for example, or where nothing is loaded any more
        const isLost = !entity.isValid || !isAlive(entity) || owner.dimension.id !== this.dimension.id || !isAlive(owner) || distance(owner.location, this.place) > TOO_FAR
            || this.returnTicks > MOST_HOME_TICKS || this.place.y < this.dimension.heightRange.min - 8;
        if (isLost) {
            this.giveBack();
            return;
        }
        if (!this.returning) this.decide();
        if (this.returning) {
            if (this.comeCloser()) return;
        } else if (this.stuckTicks < 0) this.fly();
        this.point();
        if (this.stuckTicks < 0 && chargesIn(this.hammer) > 0) sparks(this.dimension, this.place, 1, 0.25);
        const { x, y, z } = this.place, now = entity.location;
        entity.clearVelocity();
        entity.applyImpulse({ x: x - now.x, y: y - MIDDLE - now.y, z: z - now.z });
    }

    decide() {
        const { owner, target } = this;
        if (target) {
            if (!target.isValid || !isAlive(target) || target.dimension.id !== this.dimension.id) {
                if (!this.seekNext()) this.goBack();
            } else if (isInside(target.getAABB(), this.place, MARGIN)) {
                // Those who stand close together: from inside of one it would never run into it
                this.hit(target);
            } else if (++this.seekTicks > MOST_SEEK_TICKS) this.goBack();
        } else if (this.stuckTicks >= 0 ? ++this.stuckTicks >= STUCK_TICKS : ++this.flightTicks > MOST_FLIGHT_TICKS || distance(owner.location, this.place) > REACH) {
            this.goBack();
        }
    }

    fly() {
        if (this.target) this.velocity = times(normalize(minus(this.target.getAABB().center, this.place)), SEEK_SPEED);
        const from = this.place, to = add(from, this.velocity);
        // It doesn't go where nothing is loaded
        if (!blockAt(this.dimension, inWorld(this.dimension, to))) {
            this.goBack();
            return;
        }
        const wall = findWall(this.dimension, from, to);
        const end = wall?.place ?? to, victim = this.findVictim(from, end);
        if (victim) {
            this.place = victim.place;
            this.hit(victim.entity);
            return;
        }
        this.place = end;
        if (wall) this.land(wall.block);
        else this.velocity = { x: this.velocity.x * DRAG, y: this.velocity.y * DRAG - GRAVITY, z: this.velocity.z * DRAG };
    }

    /** The first one on this part of its way. On its way to a mob it doesn't hit anyone else. @param {Vector3} from @param {Vector3} to @returns {{entity: Entity, place: Vector3} | undefined} */
    findVictim(from, to) {
        const middle = times(add(from, to), 0.5);
        const near = this.target ? [this.target] : this.dimension.getEntities({ location: middle, maxDistance: distance(from, to) / 2 + 8 });
        let first = 2, found;
        for (const entity of near) {
            if (this.struck.has(entity.id) || !canHit(this.owner, entity)) continue;
            const part = findEntry(from, to, entity.getAABB(), MARGIN);
            if (part === undefined || part >= first) continue;
            first = part;
            found = entity;
        }
        return found && { entity: found, place: add(from, times(minus(to, from), first)) };
    }

    /** @param {import("@minecraft/server").Block} block */
    land(block) {
        this.stuckTicks = 0;
        this.velocity = { x: 0, y: 0, z: 0 };
        this.target = undefined;
        playSound(this.dimension, "quality_of_life.smash", this.place);
        if (!FRAGILE.has(block.typeId) || !world.gameRules.projectilesCanBreakBlocks || !mayBuild(this.owner)) return;
        const { x, y, z } = block.location;
        this.dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);
    }

    /** @param {Entity} victim */
    hit(victim) {
        this.struck.add(victim.id);
        if (victim.typeId === BREEZE) {
            // They throw everything back that flies at them
            const turn = (Math.random() - 0.5) * Math.PI / 9, { x, y, z } = this.velocity;
            this.velocity = { x: -0.5 * (x * Math.cos(turn) - z * Math.sin(turn)), y: -0.5 * y, z: -0.5 * (x * Math.sin(turn) + z * Math.cos(turn)) };
            this.target = undefined;
            playSound(this.dimension, "mob.breeze.deflect", this.place);
            return;
        }
        this.prey ??= victim.typeId;
        this.hits++;
        victim.applyDamage(DAMAGE, { damagingProjectile: this.entity, damagingEntity: this.owner });
        playSound(this.dimension, "item.trident.hit", this.place, { pitch: 0.8 });
        playSound(this.dimension, "mace.smash_air", this.place, { volume: 0.6, pitch: 1.2 });
        if (this.hits >= MOST_HITS || !this.seekNext()) this.goBack();
    }

    /** Flies on to the next mob. Returns whether there is one. */
    seekNext() {
        const { dimension, place } = this;
        this.seekTicks = 0;
        this.target = undefined;
        let closest = Infinity;
        for (const mob of dimension.getEntities({ location: place, maxDistance: SEEK_REACH })) {
            // Those who teleport away from it or throw it back are not worth the way
            if (this.struck.has(mob.id) || mob.typeId === ENDERMAN || mob.typeId === BREEZE || !isWorthSeeking(this.owner, mob, this.prey)) continue;
            const far = distance(mob.location, place);
            if (far >= closest || !sees(dimension, place, mob.getAABB().center)) continue;
            closest = far;
            this.target = mob;
        }
        return this.target !== undefined;
    }

    goBack() {
        if (TESTING) console.info(`[TEST] note TRY goes back at ${JSON.stringify(this.place)} hits ${this.hits} stuck ${this.stuckTicks} flew ${this.flightTicks} ${new Error().stack?.split("\n").slice(1, 4).join("|")}`);
        this.target = undefined;
        this.returning = true;
        this.stuckTicks = -1;
        playSound(this.dimension, "item.trident.return", this.place, { volume: 1, pitch: 0.9 });
    }

    /** Flies on to its owner. Returns whether it is there. */
    comeCloser() {
        const { owner } = this;
        const way = minus(add(eyes(owner), { x: 0, y: -0.4, z: 0 }), this.place), far = length(way);
        if (this.arrives || far <= CATCH_REACH) {
            this.giveBack();
            // While it was away the first pause was of no use
            rest(owner, PAUSE);
            playSound(owner.dimension, "random.pop", owner.location, { volume: 0.3, pitch: 1 });
            return true;
        }
        const speed = Math.min(RETURN_SPEED + this.returnTicks * 0.06, MOST_RETURN_SPEED) * Math.min(this.pace + this.returnTicks * 0.01, 1);
        // Everybody sees it a little later. It is only caught one tick after it got here, or it would vanish on its way.
        this.arrives = far <= speed;
        // It turns around in a curve, but in the end it flies straight to its owner, however fast they move
        const turn = Math.min(0.25 + this.returnTicks * 0.08, 1);
        this.velocity = this.arrives ? way : add(times(this.velocity, 1 - turn), times(normalize(way), speed * turn));
        this.place = add(this.place, this.velocity);
        this.returnTicks++;
        if (this.pace < 1) this.glitter();
        return false;
    }

    /** Its owner has been waiting for it, and should see it from far away. There is no lightning in a broken one. */
    glitter() {
        if (!isBroken(this.hammer)) sparks(this.dimension, this.place, 4, 0.3);
        else for (let i = 0; i < 3; i++) showParticle(this.dimension, "minecraft:white_smoke_particle", add(this.place, { x: (Math.random() - 0.5) * 0.4, y: (Math.random() - 0.5) * 0.4, z: (Math.random() - 0.5) * 0.4 }));
    }

    giveBack() {
        const { owner, hammer, slot } = this;
        this.end();
        forget(owner, this.id);
        returnTo(owner, hammer, slot);
    }

    end() {
        flights.delete(this);
        if (this.entity.isValid) this.entity.remove();
    }
}

/** Gives a hammer to somebody who may have died in the meantime. @param {Player} owner @param {Hammer} hammer @param {number} slot */
function returnTo(owner, hammer, slot) {
    const isDead = (owner.getComponent("minecraft:health")?.currentValue ?? 0) <= 0;
    if (!isDead || world.gameRules.keepInventory) giveBack(owner, hammer, slot);
    else if (world.isHardcore) drop(owner, make(hammer));
    // They get it later
    else keep(owner, hammer, slot, true);
}

/** Things that an arrow hits too. */
const THINGS = /^minecraft:(ender_crystal|boat|chest_boat|.*minecart)$/;
/** @param {Player} owner @param {Entity} entity */
function canHit(owner, entity) {
    if (!isVictim(entity) && !THINGS.test(entity.typeId)) return false;
    if (isPlayer(entity)) return pvp() && !isFriend(owner, entity);
    return entity.id !== owner.getComponent("minecraft:riding")?.entityRidingOn?.id;
}

/** Throws the hammer that somebody holds. @param {Player} player @param {Hammer} hammer */
export function throwHammer(player, hammer) {
    if (rests(player)) return;
    const slot = player.selectedSlotIndex, after = wearDown(player, hammer, 1);
    // It also leaves the hand in creative mode, because it comes back
    player.getComponent("minecraft:inventory")?.container?.setItem(slot, undefined);
    const wrong = () => (Math.random() + Math.random() - 1) * SPREAD * 2;
    const look = normalize(add(player.getViewDirection(), { x: wrong(), y: wrong(), z: wrong() })), own = player.getVelocity();
    const velocity = add(times(look, SPEED), { x: own.x, y: player.isOnGround ? 0 : own.y, z: own.z });
    launch(player, { hammer: after, slot, id: keep(player, after, slot, false) }, add(eyes(player), { x: 0, y: -0.1, z: 0 }), velocity);
    playSound(player.dimension, "item.trident.throw", player.location, { volume: 1, pitch: 0.8 });
    play(player, "throw");
    rest(player, PAUSE);
    const exhaustion = player.getComponent("minecraft:player.exhaustion");
    exhaustion?.setCurrentValue(Math.min(exhaustion.currentValue + EXHAUSTION, exhaustion.effectiveMax));
}

/** Lets a hammer fly that its owner keeps. If that goes wrong, they have it again at once. @param {Player} owner @param {{hammer: Hammer, slot: number, id: number}} kept @param {Vector3} place @param {Vector3} velocity */
function launch(owner, { hammer, slot, id }, place, velocity) {
    try {
        return new Flight(owner, hammer, slot, id, place, velocity);
    } catch (error) {
        console.error(`Armors, Mushrooms, and Conveniences: a hammer can't fly: ${error}`);
        forget(owner, id);
        giveBack(owner, hammer, slot);
        return undefined;
    }
}

/** Lets a hammer fly to its owner from there. @param {Player} owner @param {import("./kept.js").Kept} kept @param {Vector3} start */
export function comeFrom(owner, kept, start) {
    const way = minus(eyes(owner), start);
    const pace = Math.min(Math.max(length(way) / FULL_PACE, 0.2), 1);
    const flight = launch(owner, kept, start, times(normalize(way), RETURN_SPEED * pace));
    if (!flight) return;
    flight.pace = pace;
    flight.goBack();
}

every(1, () => {
    for (const flight of flights) flight.tick();
});

// Those that were in the air when the world was closed, or when the scripts started anew, are in the inventory of their owner again
world.afterEvents.worldLoad.subscribe(() => {
    for (const id of ["overworld", "nether", "the_end"]) for (const entity of world.getDimension(id).getEntities({ type: WHOLE })) entity.remove();
});
world.afterEvents.entityLoad.subscribe(({ entity }) => {
    if (entity.typeId === WHOLE && ![...flights].some((flight) => flight.entity.id === entity.id)) system.run(() => entity.isValid && entity.remove());
});
