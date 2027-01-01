// The Shroomlord: what he decides, and everything that he does. Walking is up to the game, see gen/shroomlord_mobs.py.
import { BlockVolume, Difficulty, EntityDamageCause, system, world } from "@minecraft/server";
import { changeDamage } from "../lib/hits.js";
import { blockAt, mobsMayChangeBlocks, playSound, sees, showParticle } from "../lib/places.js";
import { canStandAt, hasRoom, isSafe, isWeak, shuffled, standing } from "../lib/room.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { add, distance, floor, key, middle, normalize, times } from "../lib/vectors.js";
import { isAlive, isOut, isPlayer } from "../lib/who.js";
import { Act, TICKS, isAttack } from "./acts.js";
import { DARK_GREEN, GLOW, GREEN, bits, cloud, groundOf, materialOf, poof, ring } from "./clouds.js";
import { grow, isAnyLeft } from "./mushlings.js";
import { aim, distanceTo, isFoe, shoot } from "./spores.js";
import { GrownStems } from "./stems.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const LORD = "quality_of_life:shroomlord";
const ACT = "quality_of_life:act", KIND = "quality_of_life:kind", ANGRY = "quality_of_life:angry";
/** What he has to remember while nobody is near. */
const STATE = "quality_of_life:state";
/** Who he is after. The game only lets him walk to those who have it. */
const PREY = "quality_of_life:shroomlord_prey";

/** Blocks that he and his room are wide and high. */
const SIDE = 3, HIGH = 4;
const HALF_WIDTH = 0.9;
const EYES = 2.1;
const SPEED = 0.25, ANGRY_SPEED = 0.3;
/** How far he turns in a tick while he stands, in degrees. */
const TURN = 15;
/** In blocks. */
const SIGHT = 40;
const SPORE_RANGE = 24;
/** Like those of an iron golem, his fists do not always hit equally hard, but never harder than the 8 of a wither's skull. He has to be beatable in iron armor. */
const DAMAGE = 7, DAMAGE_SPREAD = 1;
/** They throw his victim away and up into the air. */
const PUSH = 0.95, LIFT = 0.6;
/** How far his fists reach, from his edge, and how much further when they come down, so that whoever only took a small step back is still hit. */
const FIST_REACH = 1.3, FIST_MARGIN = 0.4;
/** In ticks, from the start of an attack to the next one of its kind. */
const SPORE_PAUSE = 120, ANGRY_SPORE_PAUSE = 90, SMASH_PAUSE = 60;
/** How many spores he shoots at once. */
const SPORES = 3, ANGRY_SPORES = 5;
/** Between one spore and the next, in radians. */
const SPREAD = 7 * Math.PI / 180;
/** Ticks after which his fists are on the ground. Whoever sees them go up has enough time to step back. */
const HIT_TICK = 12;
/** Ticks of growing until he roars, and of coming out after which he can be hurt again. */
const ROAR_TICK = 46, OUT_TICK = 10;
/** After so many ticks without getting to or seeing his target he digs, and then so many until he tries again if there was no place to come out. */
const PATIENCE = 100, DIG_PAUSE = 40;
/** In blocks, how far from his target he comes out. As long as he can't see them from there either, it's only worth it from further away. */
const MIN_DIG = 3, MAX_DIG = 6, DIG_CLIMB = 4, WORTH_DIGGING = 9;
/** So many places are looked at each time. */
const PLACES = 40;
/** In ticks: no mushlings come in the first seconds of a fight, and then about every 30 to 35 seconds, but only if there is room. */
const FIRST_CALL = 240, MIN_CALL_PAUSE = 600, MAX_CALL_PAUSE = 700, NO_ROOM_PAUSE = 60;
/** Ticks after which his arms are up, and they begin to grow. */
const CALL_TICK = 12;
const MIN_MUSHLINGS = 3, MAX_MUSHLINGS = 4;
/** In blocks, how far away from him they grow. */
const MIN_CALL = 2, MAX_CALL = 4;
/** Once, when only so much of his health is left, green spores burst out of him. They hurt everyone around him, and make them dizzy. */
const BURST_HEALTH = 0.25;
/** Before that he stands still, and after so many ticks begins to swell. */
const SWELL_TICK = 18, BURST_TICK = 40;
/** For so many ticks they spread, until they are so many blocks away. */
const SPREADING_TICKS = 8, BURST_REACH = 8;
/** Right beside him, and where the last of them get to. */
const MOST_BURST_DAMAGE = 6, LEAST_BURST_DAMAGE = 2;
const NAUSEA = 200;
const ARMOR = 4;
/** How hard he pushes a minecart away, in blocks per tick. */
const CART_PUSH = 0.5;
const HOLDING = ["minecraft:web", "minecraft:sweet_berry_bush"];
/** How long each breath of the roots on the ground slows somebody down, in ticks. They do nothing to him. */
const ROOTS = 10;
/** How long he goes after an animal that hurt him, in ticks. */
const GRUDGE = 200;

/** @param {number} part @param {number} a @param {number} b */
const lerp = (part, a, b) => a + part * (b - a);
/** @param {number} low @param {number} high */
const between = (low, high) => low + Math.floor(Math.random() * (high - low + 1));
/** Any of the four kinds but this one. @param {number} last */
const another = (last) => (last + 1 + Math.floor(Math.random() * 3)) % 4;
/** @param {number} yaw @param {number} far @returns {Vector3} */
const forward = (yaw, far) => ({ x: -Math.sin(yaw * Math.PI / 180) * far, y: 0, z: Math.cos(yaw * Math.PI / 180) * far });
/** @param {Vector3} a @param {Vector3} b */
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

/** Everyone that is loaded. @type {Map<string, Lord>} */
const lords = new Map();

class Lord {
    /** @param {Entity} entity */
    constructor(entity) {
        this.entity = entity;
        this.dimension = entity.dimension;
        this.location = entity.location;
        const text = entity.getDynamicProperty(STATE);
        /** @type {{act?: number, ticks?: number, burst?: boolean, pause?: number, mushlings?: string[], stems?: [number, number, number, number][]}} */
        const saved = typeof text === "string" ? JSON.parse(text) : {};
        /** Whether the green spores are out already, and the ids of those they have reached. */
        this.burst = saved.burst ?? false;
        /** @type {Set<string>} */
        this.reached = new Set();
        /** Ticks of fighting until he may call mushlings again, and the last ones that he called. */
        this.callPause = saved.pause ?? FIRST_CALL;
        this.mushlings = saved.mushlings ?? [];
        this.stems = new GrownStems(saved.stems);
        this.age = 0;
        /** When the next attack of each kind may start, in his own ticks. */
        this.nextSpores = 0;
        this.nextSmash = 0;
        /** For how long he has neither seen his target nor got closer to it. */
        this.stuckTicks = 0;
        this.closest = Infinity;
        /** For how long he has wanted to walk, but not moved. */
        this.still = 0;
        /** Where he is going to come out of the ground. @type {Vector3 | undefined} */
        this.exit = undefined;
        /** @type {Entity | undefined} */
        this.target = undefined;
        this.grudge = 0;
        this.kind = Number(entity.getProperty(KIND));
        /** @type {number} */
        this.act = Act.NONE;
        this.ticks = 0;
        // Whoever is new grows out of the ground. He starts attacks again, but has to finish what he was doing in the ground.
        const act = saved.act ?? (text === undefined ? Act.AWAKENING : Act.NONE);
        this.start(isAttack(act) ? Act.NONE : act, saved.ticks ?? 0);
    }

    get health() {
        return this.entity.getComponent("minecraft:health");
    }

    get isAngry() {
        const health = this.health;
        return health !== undefined && health.currentValue < health.effectiveMax / 2;
    }

    get eyes() {
        return add(this.entity.location, { x: 0, y: EYES, z: 0 });
    }

    /** Whether he is in the ground, or grows out of it, so that nothing can hurt him. */
    get isOutOfReach() {
        return this.act === Act.AWAKENING || this.act === Act.SINKING || this.act === Act.RISING && this.ticks < OUT_TICK || this.act === Act.DYING;
    }

    save() {
        this.entity.setDynamicProperty(STATE, JSON.stringify({ act: this.act, ticks: this.ticks, burst: this.burst, pause: this.callPause, mushlings: this.mushlings, stems: this.stems.save() }));
    }

    /** @param {string} sound @param {number} volume @param {number} [pitch] */
    say(sound, volume, pitch = 1) {
        playSound(this.dimension, `quality_of_life.shroomlord.${sound}`, this.entity.location, { volume, pitch });
    }

    /** @param {number} act @param {number} [ticks] */
    start(act, ticks = 0) {
        this.act = act;
        this.ticks = ticks;
        this.entity.setProperty(ACT, act);
        this.entity.triggerEvent(`quality_of_life:${act === Act.NONE ? "idle" : act === Act.DYING ? "dying" : "busy"}`);
        this.save();
        if (ticks > 0) return;
        switch (act) {
            case Act.AWAKENING:
                this.say("awaken", 3);
                break;
            case Act.CHARGING:
                this.say("charge", 2.5, this.isAngry ? 1.2 : 1);
                break;
            case Act.SINKING:
            case Act.RISING:
                this.say("burrow", 2, act === Act.SINKING ? 0.9 : 1.1);
                break;
            case Act.CALLING:
                this.say("charge", 2.5, 0.7);
                break;
            case Act.SMASHING:
                this.say("ambient", 2, 1.4);
                break;
            case Act.BURSTING:
                this.say("ambient", 3, 0.6);
                break;
            case Act.DYING:
                this.say("death", 2);
                break;
        }
    }

    /** What he is full of: one of the four kinds, or 4 for the green ones. @param {number} kind */
    fill(kind) {
        if (kind < 4) this.kind = kind;
        this.entity.setProperty(KIND, kind);
    }

    tick() {
        const { entity } = this;
        this.age++;
        this.pushCartAway();
        // What he let grow stays behind when he is taken to another dimension.
        if (entity.dimension.id !== this.dimension.id) this.stems.takeAll(this.dimension);
        this.dimension = entity.dimension;
        this.location = entity.location;
        if (world.getDifficulty() === Difficulty.Peaceful) {
            this.stems.takeAll(this.dimension);
            entity.remove();
            return;
        }
        if (this.age % 10 === 1 && entity.getProperty(ANGRY) !== this.isAngry) entity.setProperty(ANGRY, this.isAngry);
        if (this.act === Act.DYING) {
            this.fallApart();
            return;
        }
        if (this.act !== Act.AWAKENING) this.choose();
        this.behave();
        if (!entity.isValid) return;
        if (this.act === Act.CHARGING || this.act === Act.CALLING || this.act === Act.SMASHING && this.ticks < HIT_TICK || this.act === Act.NONE && this.target && this.isInReach(this.target, 0)) this.turn();
        if (this.stems.tick(this.dimension) || this.age % 20 === 0) this.save();
        this.callPause = this.target ? this.callPause - 1 : Math.max(this.callPause, FIRST_CALL);
        this.walk();
    }

    /** Nothing can carry him, but the game lets minecarts on rails catch everybody who touches them. */
    pushCartAway() {
        const cart = this.entity.getComponent("minecraft:riding")?.entityRidingOn;
        if (!cart) return;
        cart.getComponent("minecraft:rideable")?.ejectRider(this.entity);
        // Not beside it, or he would never get past it.
        this.entity.teleport(this.location);
        cart.applyImpulse(times(normalize({ x: cart.location.x - this.location.x, y: 0, z: cart.location.z - this.location.z }), CART_PUSH));
    }

    /** He only walks if he does nothing else, and stops in front of his target. */
    walk() {
        const movement = this.entity.getComponent("minecraft:movement");
        const speed = this.act !== Act.NONE || this.target && this.isInReach(this.target, 0) ? 0 : this.isAngry ? ANGRY_SPEED : SPEED;
        if (movement && Math.abs(movement.currentValue - speed) > 0.001) movement.setCurrentValue(speed);
    }

    /** Turns to his target while he stands still. */
    turn() {
        if (!this.target?.isValid) return;
        const way = { x: this.target.location.x - this.location.x, z: this.target.location.z - this.location.z };
        if (Math.hypot(way.x, way.z) < 0.1) return;
        const { x, y } = this.entity.getRotation();
        const left = ((Math.atan2(-way.x, way.z) * 180 / Math.PI - y) % 360 + 540) % 360 - 180;
        if (Math.abs(left) > 2) this.entity.setRotation({ x, y: y + Math.sign(left) * Math.min(Math.abs(left), TURN) });
    }

    /** @param {Entity | undefined} entity */
    isTarget(entity) {
        if (!entity?.isValid || entity.dimension.id !== this.dimension.id || distance(entity.location, this.location) > SIGHT || !isAlive(entity)) return false;
        return isPlayer(entity) ? !isOut(/** @type {Player} */ (entity)) : this.age < this.grudge;
    }

    /** Goes after the nearest player, also behind walls, because he digs his way to them, or after whoever has just hurt him. */
    choose() {
        if (this.isTarget(this.target) || this.age % 5) return;
        const near = this.dimension.getPlayers({ location: this.location, maxDistance: SIGHT, closest: 4 }).find((player) => this.isTarget(player));
        if (near || this.target) this.follow(near);
    }

    /** @param {Entity | undefined} target */
    follow(target) {
        if (target?.id === this.target?.id) return;
        if (this.target?.isValid) this.target.removeTag(PREY);
        target?.addTag(PREY);
        this.target = target;
        this.stuckTicks = 0;
        this.closest = Infinity;
    }

    /** Somebody has hurt him. @param {Entity} [attacker] */
    strikeBack(attacker) {
        if (!attacker?.isValid || attacker.id === this.entity.id || attacker.typeId === LORD) return;
        this.grudge = this.age + GRUDGE;
        if (this.isTarget(attacker)) this.follow(attacker);
    }

    behave() {
        this.burstIfWeak();
        if (this.act === Act.NONE) {
            if (this.target) this.fight(this.target);
            return;
        }
        this.ticks++;
        this.during();
        if (this.ticks < TICKS[this.act]) return;
        switch (this.act) {
            case Act.CHARGING:
                this.shoot();
                this.start(Act.SHOOTING);
                break;
            case Act.SINKING:
                this.comeOut();
                this.start(Act.RISING);
                break;
            case Act.AWAKENING:
                this.health?.resetToMaxValue();
                // Time to step back.
                this.nextSpores = this.age + 20;
                this.start(Act.NONE);
                break;
            default:
                this.start(Act.NONE);
        }
        this.burstIfWeak();
    }

    during() {
        const { dimension, ticks, location } = this;
        if (this.act === Act.AWAKENING) {
            const health = this.health;
            // The bar at the top fills while he grows.
            health?.setCurrentValue(Math.max(1, Math.floor(health.effectiveMax * ticks / TICKS[Act.AWAKENING])));
            if (ticks === ROAR_TICK) this.roar();
        }
        const digs = this.act === Act.AWAKENING ? ticks < ROAR_TICK - 4 : this.act === Act.SINKING || this.act === Act.RISING && ticks < OUT_TICK;
        if (digs && ticks % 2) bits(dimension, location, groundOf(dimension, location), { amount: this.act === Act.AWAKENING ? 12 : 32, wide: 1.1, high: 0.1, up: 5.5 });
        if (this.act === Act.SMASHING && ticks === HIT_TICK) this.smash();
        if (this.act === Act.CALLING && ticks === CALL_TICK) this.letMushlingsGrow();
        if (this.act === Act.CHARGING || this.act === Act.BURSTING && ticks >= SWELL_TICK) {
            if (ticks % 2) cloud(dimension, { ...location, y: location.y + 3.5 }, this.act === Act.BURSTING ? GREEN : GLOW[this.kind], { amount: 10, size: 1.6, wide: 0.8, high: 0.3 });
        }
        if (this.act !== Act.BURSTING) return;
        if (ticks === SWELL_TICK) this.say("charge", 3, 0.5);
        if (ticks >= BURST_TICK && ticks < BURST_TICK + SPREADING_TICKS) this.spreadGreenSpores(ticks - BURST_TICK);
    }

    /** Whatever he wanted to do next has to wait. */
    burstIfWeak() {
        const health = this.health;
        if (this.burst || this.act !== Act.NONE || !health || health.currentValue > BURST_HEALTH * health.effectiveMax) return;
        this.fill(4);
        this.start(Act.BURSTING);
    }

    /** A ring of them that gets bigger, as high as he is close to him, and lower further away. It hurts whoever it reaches, but only once, and makes them dizzy. @param {number} tick */
    spreadGreenSpores(tick) {
        const { dimension, location } = this;
        if (tick === 0) {
            this.burst = true;
            this.reached.clear();
            this.say("roar", 4, 1.2);
            playSound(dimension, "quality_of_life.shroomlord_spore.burst", location, { volume: 3, pitch: 0.5 });
            cloud(dimension, { ...location, y: location.y + 2.4 }, GREEN, { amount: 70, size: 2.6, wide: 1.1, high: 0.9 });
            poof(dimension, { ...location, y: location.y + 2.4 }, { amount: 40, wide: 0.9, high: 0.8, speed: 0.2 });
            this.save();
        }
        const reach = lerp((tick + 1) / SPREADING_TICKS, HALF_WIDTH, BURST_REACH);
        const high = 3.3 - 1.6 * reach / BURST_REACH;
        ring(dimension, { ...location, y: location.y + 0.3 }, GREEN, { amount: 28 + 10 * tick, size: 2.4, radius: reach, high });
        ring(dimension, { ...location, y: location.y + 0.3 }, DARK_GREEN, { amount: 14 + 5 * tick, size: 2.4, radius: reach, high });
        // Some of them float down for a while.
        if (tick === SPREADING_TICKS - 1) showParticle(dimension, "quality_of_life:shroomlord_green_rain", { ...location, y: location.y + 2.6 });
        const { center } = this.entity.getAABB();
        for (const victim of dimension.getEntities({ location, maxDistance: reach + 3, excludeTypes: ["minecraft:item"] })) {
            const far = flat(victim.location, location);
            if (far > reach || this.reached.has(victim.id) || Math.abs(victim.location.y - location.y) > BURST_REACH || !isFoe(this, victim) || !sees(dimension, center, victim.getHeadLocation())) continue;
            this.reached.add(victim.id);
            victim.addEffect("nausea", NAUSEA);
            const part = Math.min(1, Math.max(0, (far - HALF_WIDTH) / (BURST_REACH - HALF_WIDTH)));
            victim.applyDamage(lerp(part, MOST_BURST_DAMAGE, LEAST_BURST_DAMAGE), { cause: EntityDamageCause.entityAttack, damagingEntity: this.entity });
        }
    }

    /** The whole cap throws out spores. They do nothing to anybody. */
    roar() {
        const { dimension, location } = this;
        this.say("roar", 4);
        for (const color of GLOW) {
            cloud(dimension, { ...location, y: location.y + 3.2 }, color, { amount: 35, size: 2.2, wide: 1.6, high: 0.7 });
            ring(dimension, { ...location, y: location.y + 2.2 }, color, { amount: 20, size: 2.2, radius: 2.8, high: 0.4 });
        }
        poof(dimension, { ...location, y: location.y + 3 }, { amount: 40, wide: 1, high: 0.4, speed: 0.25 });
    }

    /** Goes to his target, and decides what to do to it. @param {Entity} target */
    fight(target) {
        const far = distance(target.location, this.location);
        const seen = sees(this.dimension, this.eyes, target.getHeadLocation());
        const inReach = seen && this.isInReach(target, 0);
        // Mushlings go after nobody but players.
        if (this.callPause <= 0 && isPlayer(target) && seen && far <= SPORE_RANGE && this.call()) return;
        if (inReach && this.age >= this.nextSmash) {
            this.nextSmash = this.age + SMASH_PAUSE;
            this.start(Act.SMASHING);
            return;
        }
        if (seen && far <= SPORE_RANGE && this.age >= this.nextSpores) {
            this.nextSpores = this.age + (this.isAngry ? ANGRY_SPORE_PAUSE : SPORE_PAUSE);
            this.fill(another(this.kind));
            this.start(Act.CHARGING);
            return;
        }
        if (this.isStuck(seen && far <= SPORE_RANGE || inReach, far) && this.dig()) return;
        if (!inReach) this.push(target);
    }

    /** Whether he has tried to get to his target for too long. @param {boolean} fights @param {number} far */
    isStuck(fights, far) {
        if (fights || far < this.closest - 1) {
            this.closest = fights ? Infinity : far;
            this.stuckTicks = 0;
            return false;
        }
        if (++this.stuckTicks < PATIENCE) return false;
        this.stuckTicks = PATIENCE - DIG_PAUSE;
        return true;
    }

    /** Where he gets no further he tears down what he can, and walks straight ahead. @param {Entity} target */
    push(target) {
        // These don't stop him, but would slow him down.
        if (this.age % 4 === 0 && this.isHeld()) this.tearDown();
        const { x, z } = this.entity.getVelocity();
        this.still = Math.hypot(x, z) < 0.03 ? this.still + 1 : 0;
        if (this.still < 5) return;
        if (this.still % 5 === 0) this.tearDown();
        const way = { x: target.location.x - this.location.x, z: target.location.z - this.location.z };
        const far = Math.hypot(way.x, way.z);
        if (far > 1 && this.entity.isOnGround) this.entity.applyImpulse({ x: way.x / far * 0.08, y: 0, z: way.z / far * 0.08 });
    }

    /** Whether he is in something that holds others. */
    isHeld() {
        const { center, extent } = this.entity.getAABB();
        const body = new BlockVolume(floor({ x: center.x - extent.x, y: center.y - extent.y, z: center.z - extent.z }), floor(add(center, extent)));
        return this.dimension.containsBlock(body, { includeTypes: HOLDING }, true);
    }

    /** @param {Entity} target @param {number} margin */
    isInReach(target, margin) {
        const mine = this.entity.getAABB(), other = target.getAABB();
        const reach = FIST_REACH + margin;
        return Math.abs(mine.center.x - other.center.x) < mine.extent.x + other.extent.x + reach && Math.abs(mine.center.z - other.center.z) < mine.extent.z + other.extent.z + reach
            && Math.abs(mine.center.y - other.center.y) < mine.extent.y + other.extent.y + 0.5;
    }

    smash() {
        const { dimension, location, target } = this;
        const spot = add(location, forward(this.entity.getRotation().y, 1.9));
        this.say("smash", 1.6, 0.9 + 0.2 * Math.random());
        bits(dimension, { ...spot, y: spot.y + 0.1 }, groundOf(dimension, location), { amount: 45, wide: 0.9, high: 0.1, up: 4.5 });
        poof(dimension, { ...spot, y: spot.y + 0.2 }, { amount: 12, wide: 0.9, high: 0.1, speed: 0.04 });
        if (!target?.isValid || !isAlive(target) || !this.isInReach(target, FIST_MARGIN) || !sees(dimension, this.eyes, target.getHeadLocation())) return;
        const damage = DAMAGE + lerp(Math.random(), -DAMAGE_SPREAD, DAMAGE_SPREAD);
        // Not if a shield was in the way.
        if (!target.applyDamage(damage, { cause: EntityDamageCause.entityAttack, damagingEntity: this.entity }) || !target.isValid) return;
        const way = { x: target.location.x - location.x, z: target.location.z - location.z };
        const far = Math.max(0.1, Math.hypot(way.x, way.z));
        target.applyKnockback({ x: way.x / far * PUSH, z: way.z / far * PUSH }, LIFT);
    }

    /** The first one flies straight at his target, and the others left and right of it. */
    shoot() {
        const { dimension, target } = this;
        this.say("shoot", 2.5, 0.9 + 0.2 * Math.random());
        const eyes = this.eyes;
        const way = target?.isValid ? { x: target.location.x - eyes.x, z: target.location.z - eyes.z } : forward(this.entity.getRotation().y, 1);
        const far = Math.max(0.1, Math.hypot(way.x, way.z));
        const before = add(eyes, { x: way.x / far * 1.2, y: 0, z: way.z / far * 1.2 });
        const mouth = sees(dimension, eyes, before) ? before : eyes;
        const to = target?.isValid ? target.getAABB().center : add(mouth, { x: way.x / far * 8, y: 0, z: way.z / far * 8 });
        const straight = aim(mouth, to);
        cloud(dimension, mouth, GLOW[this.kind], { amount: 30, size: 1.8, wide: 0.4, high: 0.3 });
        poof(dimension, mouth, { amount: 10, wide: 0.2, high: 0.2, speed: 0.08 });
        /** @type {Set<string>} */
        const blown = new Set();
        for (let i = 0; i < (this.isAngry ? ANGRY_SPORES : SPORES); i++) {
            const side = Math.ceil(i / 2) * (i % 2 ? -1 : 1), turn = side * SPREAD;
            shoot(this, this.kind, mouth, {
                x: straight.x * Math.cos(turn) + straight.z * Math.sin(turn),
                y: straight.y + (i ? 0.04 * distance(mouth, to) * Math.random() : 0),
                z: straight.z * Math.cos(turn) - straight.x * Math.sin(turn),
            }, blown);
        }
    }

    /** @param {Entity} victim */
    growAround(victim) {
        if (this.entity.isValid && this.act !== Act.DYING && victim.dimension.id === this.dimension.id) this.stems.growAround(this.dimension, victim, this.eyes);
    }

    /** Begins to call mushlings, unless some of the last ones are left, or there is no room for new ones. */
    call() {
        if (isAnyLeft(this.mushlings)) return false;
        if (this.findSpots(MIN_MUSHLINGS).length < MIN_MUSHLINGS) {
            this.callPause = NO_ROOM_PAUSE;
            return false;
        }
        this.callPause = between(MIN_CALL_PAUSE, MAX_CALL_PAUSE);
        this.start(Act.CALLING);
        return true;
    }

    /** Three or four of random kinds, but never two of the same one after the other. */
    letMushlingsGrow() {
        this.roar();
        const spots = this.findSpots(between(MIN_MUSHLINGS, MAX_MUSHLINGS));
        // Somebody can have built something there since he began.
        if (spots.length < MIN_MUSHLINGS) return;
        const yaw = this.entity.getRotation().y;
        /** @type {string[]} */
        const called = [];
        let { kind } = this;
        // Whoever is left of the ones before withers now.
        this.mushlings = called;
        for (const spot of spots) {
            kind = another(kind);
            const wanted = () => lords.get(this.entity.id) === this && this.act !== Act.DYING && this.mushlings === called;
            called.push(grow(this.dimension, standing(spot), kind, yaw, wanted));
        }
    }

    /** So many places around him where mushlings can grow, in any order. @param {number} count */
    findSpots(count) {
        const { dimension, location } = this;
        const feet = floor(add(location, { x: 0, y: 0.01, z: 0 }));
        const columns = [];
        for (let x = -MAX_CALL; x <= MAX_CALL; x++) {
            for (let z = -MAX_CALL; z <= MAX_CALL; z++) {
                const far = flat(standing(add(feet, { x, y: 0, z })), location);
                if (far >= MIN_CALL && far <= MAX_CALL) columns.push(add(feet, { x, y: 0, z }));
            }
        }
        const spots = [];
        for (const column of shuffled(columns)) {
            const spot = [0, 1, -1].map((y) => add(column, { x: 0, y, z: 0 })).find((place) => this.canGrowAt(place));
            if (spot && spots.push(spot) === count) break;
        }
        return spots;
    }

    /** Whether a mushling has solid ground and room there, and no wall or fence is between it and him. @param {Vector3} feet */
    canGrowAt(feet) {
        const { dimension, location } = this;
        if (!isSafe(dimension, feet, 1, 1)) return false;
        const y = Math.max(location.y, feet.y) + 0.9;
        const above = { x: feet.x + 0.5, y, z: feet.z + 0.5 };
        return sees(dimension, { ...location, y }, above) && sees(dimension, above, middle(feet)) && !dimension.getEntities({ location: middle(feet), maxDistance: 1, excludeTypes: ["minecraft:item"] }).length;
    }

    /** Tears down what he bumped into, if it is one of the things that he can't be kept from by. */
    tearDown() {
        if (!mobsMayChangeBlocks()) return;
        const { dimension } = this;
        const { center, extent } = this.entity.getAABB();
        const around = new BlockVolume(
            floor({ x: center.x - extent.x - 0.4, y: center.y - extent.y + 0.1, z: center.z - extent.z - 0.4 }),
            floor({ x: center.x + extent.x + 0.4, y: center.y + extent.y, z: center.z + extent.z + 0.4 }));
        tearDownIn(dimension, around);
    }

    /** Digs to his target if there is a place to come out. */
    dig() {
        if (!this.entity.isOnGround && !this.entity.isInWater) return false;
        this.exit = this.findExit();
        if (!this.exit) return false;
        this.start(Act.SINKING);
        return true;
    }

    /** The target can be somewhere else by now. If there is no place any more, he comes out where he was. */
    comeOut() {
        const exit = this.findExit() ?? this.exit;
        this.exit = undefined;
        this.stuckTicks = 0;
        this.closest = Infinity;
        if (!exit || !canStandAt(this.dimension, exit, SIDE, HIGH)) return;
        const place = standing(exit);
        this.entity.teleport(place, this.target?.isValid ? { facingLocation: { ...this.target.location, y: place.y + EYES } } : {});
        this.entity.clearVelocity();
        this.location = place;
    }

    /** A place around his target with solid ground and room for him, best one from where he can see it, or undefined. */
    findExit() {
        const { dimension, target } = this;
        if (!target?.isValid) return undefined;
        const center = floor(add(target.location, { x: 0, y: 0.01, z: 0 })), head = target.getHeadLocation();
        const places = [];
        for (let x = -MAX_DIG; x <= MAX_DIG; x++) {
            for (let z = -MAX_DIG; z <= MAX_DIG; z++) {
                const far = x * x + z * z;
                if (far >= MIN_DIG * MIN_DIG && far <= MAX_DIG * MAX_DIG) places.push(add(center, { x, y: 0, z }));
            }
        }
        let blind;
        for (const place of shuffled(places).slice(0, PLACES)) {
            const feet = this.findFloor(place);
            if (!feet) continue;
            if (sees(dimension, add(standing(feet), { x: 0, y: EYES, z: 0 }), head)) return feet;
            blind = feet;
        }
        return distance(target.location, this.location) > WORTH_DIGGING ? blind : undefined;
    }

    /** Where he can stand, as close to this height as possible, or undefined. @param {Vector3} place */
    findFloor(place) {
        for (let step = 0; step <= DIG_CLIMB; step++) {
            for (const y of step ? [place.y + step, place.y - step] : [place.y]) if (canStandAt(this.dimension, { ...place, y }, SIDE, HIGH)) return { ...place, y };
        }
        return undefined;
    }

    /** A hit that may be the last one. How much health he had before shows only when it is over. @param {number} damage behind his armor */
    take(damage) {
        if (this.act === Act.DYING || !this.entity.isValid) return;
        if (damage < (this.health?.currentValue ?? 0)) this.entity.applyDamage(damage, { cause: EntityDamageCause.override });
        else this.die();
    }

    /** He has lost. Nothing falls out of him before he has fallen apart. */
    die() {
        if (this.act === Act.DYING || !this.entity.isValid) return;
        this.health?.setCurrentValue(1);
        this.follow(undefined);
        this.stems.takeAll(this.dimension);
        this.start(Act.DYING);
        this.walk();
    }

    fallApart() {
        const { dimension, location } = this;
        const left = 1 - ++this.ticks / TICKS[Act.DYING];
        this.walk();
        if (left > 0) {
            cloud(dimension, { ...location, y: location.y + 0.5 + 1.8 * left }, GLOW[this.ticks % 4], { amount: 6, size: 1.8, wide: 0.9, high: 0.3 + 0.8 * left });
            return;
        }
        for (const color of GLOW) cloud(dimension, { ...location, y: location.y + 0.9 }, color, { amount: 55, size: 1.8, wide: 1.5, high: 0.8 });
        poof(dimension, { ...location, y: location.y + 0.6 }, { amount: 60, wide: 0.9, high: 0.5, speed: 0.12 });
        bits(dimension, { ...location, y: location.y + 0.5 }, "stem", { amount: 80, wide: 0.8, high: 0.4, up: 4 });
        playSound(dimension, "quality_of_life.shroomlord_spore.burst", location, { volume: 2, pitch: 0.5 });
        lords.delete(this.entity.id);
        this.entity.kill();
    }
}

/** @param {Entity} entity */
function meet(entity) {
    if (entity.isValid && entity.typeId === LORD && !lords.has(entity.id)) lords.set(entity.id, new Lord(entity));
}

world.afterEvents.entitySpawn.subscribe(({ entity }) => meet(entity));
world.afterEvents.entityLoad.subscribe(({ entity }) => meet(entity));
world.afterEvents.worldLoad.subscribe(() => {
    for (const id of ["overworld", "nether", "the_end"]) for (const entity of world.getDimension(id).getEntities({ type: LORD })) meet(entity);
});
// Nobody may keep it who comes back after he was gone.
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn && player.isValid && ![...lords.values()].some((lord) => lord.target?.id === player.id)) player.removeTag(PREY);
});

every(1, () => {
    for (const [id, lord] of lords) {
        // After a command he lies there for a moment, but that is all he does.
        if (lord.entity.isValid && (lord.health?.currentValue ?? 0) > 0) {
            lord.tick();
            continue;
        }
        lords.delete(id);
        if (lord.target?.isValid) lord.target.removeTag(PREY);
        // Only put away with this part of the world, he remembers what he let grow until he is back. But if he is gone for good nobody else would take it away.
        if (lord.dimension.isChunkLoaded(lord.location)) lord.stems.takeAll(lord.dimension);
    }
});

/** What armor leaves of some damage, calculated like the game does. @param {number} damage */
const throughArmor = (damage) => damage * (1 - Math.max(ARMOR / 5, ARMOR - damage / 2) / 25);
const PAST_ARMOR = new Set([EntityDamageCause.drowning, EntityDamageCause.magic, EntityDamageCause.wither, EntityDamageCause.sonicBoom, EntityDamageCause.starve, EntityDamageCause.freezing, EntityDamageCause.override]);
/** From commands, or because the world ends below him. But the lightning bolt of the hammer is an override too, and then it is somebody who hurts him. */
const CERTAIN = new Set([EntityDamageCause.selfDestruct, EntityDamageCause.void, EntityDamageCause.override]);

world.beforeEvents.entityHurt.subscribe((event) => {
    const lord = lords.get(event.hurtEntity.id);
    const { cause, damagingEntity } = event.damageSource;
    if (!lord || CERTAIN.has(cause) && !damagingEntity) return;
    if (lord.isOutOfReach || cause === EntityDamageCause.suffocation) {
        event.cancel = true;
        return;
    }
    if (!PAST_ARMOR.has(cause)) changeDamage(event, throughArmor);
    system.run(() => lord.strikeBack(damagingEntity));
    // The game has already taken from his health what the hit would do without armor
    if ((lord.health?.currentValue ?? 0) > 0) return;
    const { damage } = event;
    event.cancel = true;
    system.run(() => lord.take(damage));
}, { entityFilter: { type: LORD } });

world.beforeEvents.effectAdd.subscribe((event) => {
    if (event.entity.typeId !== LORD) return;
    const effect = event.effectType.toLowerCase();
    if (effect.includes("poison") || effect.includes("slowness") && event.duration <= ROOTS) event.cancel = true;
});

/**
 * Whether there is room for one here. What he can tear down doesn't count, as long as he may do that.
 * @param {Dimension} dimension @param {Vector3} feet @param {Vector3[]} own blocks that turn into him
 */
export function hasRoomForLord(dimension, feet, own) {
    const mine = new Set(own.map(key)), mayBreak = mobsMayChangeBlocks();
    return hasRoom(dimension, feet, SIDE, HIGH, (type, place) => mine.has(key(place)) || mayBreak && isWeak(type));
}

/** Lets him grow out of the ground here. @param {Dimension} dimension @param {Vector3} feet @param {number} yaw */
export function awaken(dimension, feet, yaw) {
    // The game would push him out of leaves and the like.
    if (!hasRoom(dimension, feet, SIDE, HIGH)) tearDownIn(dimension, new BlockVolume(add(feet, { x: -1, y: 0, z: -1 }), add(feet, { x: 1, y: HIGH - 1, z: 1 })));
    dimension.spawnEntity(LORD, standing(feet), { initialRotation: yaw, initialPersistence: true });
}

/** Takes away what is weak enough for him, and leaves nothing behind. @param {Dimension} dimension @param {BlockVolume} around */
function tearDownIn(dimension, around) {
    for (const place of dimension.getBlocks(around, { excludeTypes: ["minecraft:air"] }, true).getBlockLocationIterator()) {
        const block = blockAt(dimension, place);
        if (!block || !isWeak(block.typeId)) continue;
        bits(dimension, middle(place), materialOf(block.typeId), { amount: 20, wide: 0.5, high: 0.5, up: 2 });
        playSound(dimension, "dig.fungus", middle(place), { volume: 0.8, pitch: 0.8 });
        const upper = block.permutation.getState("upper_block_bit");
        const other = upper === undefined ? undefined : upper ? block.below() : block.above();
        if (other?.typeId === block.typeId) other.setType("minecraft:air");
        block.setType("minecraft:air");
    }
}

if (TESTING) {
    system.afterEvents.scriptEventReceive.subscribe(({ id, message, sourceEntity }) => {
        const lord = sourceEntity ? lords.get(sourceEntity.id) : undefined;
        if (!lord || !id.startsWith("quality_of_life:shroomlord_")) return;
        const number = Number(message);
        switch (id.slice("quality_of_life:shroomlord_".length)) {
            case "act":
                lord.start(number);
                break;
            case "spores":
                lord.fill(number);
                lord.start(Act.CHARGING);
                break;
            case "call":
                lord.callPause = number;
                break;
            case "next_spores":
                lord.nextSpores = lord.age + number;
                break;
            case "next_smash":
                lord.nextSmash = lord.age + number;
                break;
        }
    });
}
