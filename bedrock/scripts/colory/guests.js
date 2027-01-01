// Those who live in a Colory: an ore jock and three gremlins. They are there from the start and stay. As long as it is closed nothing hurts or wakes them, and when somebody opens it, the jock roars first.
import { Difficulty, EntityInitializationCause, GameMode, ListBlockVolume, system, world } from "@minecraft/server";
import { pick, random } from "../gremlins/kinds.js";
import { playSound } from "../lib/places.js";
import { isOpen } from "../lib/room.js";
import { every } from "../lib/ticks.js";
import { add, distance } from "../lib/vectors.js";
import { REACH, shapeOf, standsOf } from "./dome.js";
import { change, domesAround, isInside, recall, remember } from "./places.js";
import { turned } from "./search.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("./places.js").Dome} Dome */

const TAG = "quality_of_life:colory";
/** A jock that woke up has this one too. */
const AWAKE = "quality_of_life:colory_awake";
/** Everybody in a dome carries what is known about it, and about its place. */
const HOME = "quality_of_life:colory";
const JOCK = "quality_of_life:ore_jock";
/** One of this many has a gremlin of diamond or emerald. */
const RARITY = 20;
/** How near a player has to be for anything to happen, and how far the jock can see. */
const NEAR = 32, SIGHT = 24;
/** Where its shoulders are: so far to each side, and so high above its feet. */
const SHOULDER = 0.6, SHOULDER_HEIGHT = 1.7;
/** How long it roars before it comes, in ticks. */
const ROAR = 22;
/** Nothing appears by itself so close to a player. Whatever does was put there by him. */
const PUT = 20;

/** Whether somebody lives in a Colory. @param {Entity} entity */
export const isGuest = (entity) => entity.hasTag(TAG);

/** Three different kinds, as in caves at that height. @param {number} y */
function kindsAt(y) {
    const rare = ["diamond", "emerald"], kinds = new Set(random(RARITY) ? [] : [rare[random(2)]]);
    while (kinds.size < 3) {
        const kind = pick(y, "caves");
        if (!rare.includes(kind)) kinds.add(kind);
    }
    return [...kinds];
}

/** Puts them into a new dome. @param {Dimension} dimension @param {import("./places.js").Place} home @param {Dome} dome @param {import("./dome.js").Shape} shape */
export function settle(dimension, home, dome, shape) {
    const { at, turn, number } = dome, isPeaceful = world.getDifficulty() === Difficulty.Peaceful, names = ["ore_jock", ...kindsAt(at.y).map((kind) => `${kind}_gremlin`)], place = turned(turn, [at.x, at.y, at.z]);
    for (const [i, stand] of standsOf(number, shape).entries()) {
        if (!i && isPeaceful) continue;
        const [x, y, z] = place(stand);
        const spawnEvent = `quality_of_life:settle${y < 0 ? "_in_deepslate" : ""}`;
        const guest = dimension.spawnEntity(`quality_of_life:${names[i]}`, { x: x + 0.5, y, z: z + 0.5 }, { initialPersistence: true, initialRotation: random(360) - 180, spawnEvent });
        guest.addTag(TAG);
        guest.setDynamicProperty(HOME, JSON.stringify({ home, dome }));
    }
}

/** If the game ends without closing the world, the land can be newer than what the add-on remembers, or older. Then those who live there tell about their dome. @param {Entity} guest */
function compare(guest) {
    const saved = guest.getDynamicProperty(HOME);
    if (typeof saved !== "string") return;
    const { home, dome } = JSON.parse(saved), known = recall(home);
    if (!known) remember(home, dome);
    // Whether it is open is looked up again as soon as somebody is near
    else if (known.state === "open" || known.state === "awake" && guest.typeId === JOCK && !guest.hasTag(AWAKE)) change(known, "closed");
}

/** They may have walked some way out of an open one. @param {Dimension} dimension @param {Dome} dome */
const jockOf = (dimension, { at }) => dimension.getEntities({ type: JOCK, tags: [TAG], location: at, maxDistance: NEAR, closest: 1 })[0];

/** All blocks around the hollow of every dome that somebody was near. @type {WeakMap<Dome, ListBlockVolume>} */
const shells = new WeakMap();
/** @param {Dome} dome */
function shellOf(dome) {
    const known = shells.get(dome);
    if (known) return known;
    const { at, turn, number } = dome, place = turned(turn, [at.x, at.y, at.z]), { hollow, wall } = shapeOf(number);
    const floor = hollow.filter(([, y]) => y === 0).map(([x, , z]) => /** @type {import("./dome.js").Place} */ ([x, -1, z]));
    const shell = new ListBlockVolume([...wall, ...floor].map((block) => {
        const [x, y, z] = place(block);
        return { x, y, z };
    }));
    shells.set(dome, shell);
    return shell;
}
const STONES = ["coal", "copper", "iron", "redstone", "lit_redstone", "lapis", "gold", "emerald", "diamond"].flatMap((ore) => (ore.startsWith("lit_") ? [`${ore}_ore`, `lit_deepslate_${ore.slice(4)}_ore`] : [`${ore}_ore`, `deepslate_${ore}_ore`]))
    .concat("smooth_basalt", "andesite", "diorite", "cobblestone", "cobbled_deepslate", "gravel").map((name) => `minecraft:${name}`);

/** Whether a block is missing. @param {Dimension} dimension @param {Dome} dome */
function isBroken(dimension, dome) {
    try {
        return dimension.containsBlock(shellOf(dome), { excludeTypes: STONES });
    } catch {
        // Not all of it is loaded
        return false;
    }
}

/** Whether most of it is left. It has to be loaded. @param {Dimension} dimension @param {Dome} dome */
export function isStanding(dimension, dome) {
    const shell = shellOf(dome);
    return dimension.getBlocks(shell, { includeTypes: STONES }).getCapacity() > shell.getCapacity() / 2;
}

/** Jocks that are roaring. @type {Set<string>} */
const roaring = new Set();

/** @param {Entity} jock @param {Dome} [dome] */
function wake(jock, dome) {
    roaring.delete(jock.id);
    if (!jock.isValid) return;
    if (!jock.hasTag(AWAKE)) {
        jock.addTag(AWAKE);
        jock.triggerEvent("quality_of_life:wake");
    }
    if (dome) change(dome, "awake");
}

/** Whether a jock sees any part of somebody. It is so wide that its shoulder can be in front of a hole while its head isn't. @param {Entity} jock @param {import("@minecraft/server").Player} player */
function notices(jock, player) {
    const { dimension, location } = jock, way = Math.atan2(player.location.z - location.z, player.location.x - location.x), x = -Math.sin(way) * SHOULDER, z = Math.cos(way) * SHOULDER;
    return [jock.getHeadLocation(), jock.getAABB().center, add(location, { x, y: SHOULDER_HEIGHT, z }), add(location, { x: -x, y: SHOULDER_HEIGHT, z: -z })].some((from) => isOpen(dimension, from, player));
}

/** @param {Entity} jock @param {import("@minecraft/server").Player} player @param {Dome} dome */
function roar(jock, player, dome) {
    roaring.add(jock.id);
    const { x, z } = jock.location, { x: toX, z: toZ } = player.location;
    jock.setRotation({ x: 0, y: -Math.atan2(toX - x, toZ - z) * 180 / Math.PI });
    jock.addEffect("slowness", ROAR, { amplifier: 9, showParticles: false });
    jock.playAnimation("animation.quality_of_life.ore_jock.roar");
    playSound(jock.dimension, "quality_of_life.ore_jock.roar", jock.getHeadLocation());
    system.runTimeout(() => wake(jock, dome), ROAR);
}

/** @param {Dimension} dimension @param {Dome} dome @param {import("@minecraft/server").Player[]} players */
function watch(dimension, dome, players) {
    if (dome.state === "closed") {
        if (!isBroken(dimension, dome)) return;
        for (const guest of dimension.getEntities({ tags: [TAG], location: dome.at, maxDistance: 2 * REACH })) guest.triggerEvent("quality_of_life:open");
        change(dome, "open");
    }
    const jock = jockOf(dimension, dome);
    if (!jock || roaring.has(jock.id)) return;
    if (jock.hasTag(AWAKE)) return change(dome, "awake");
    const player = players.find((player) => [GameMode.Survival, GameMode.Adventure].includes(player.getGameMode()) && distance(player.location, jock.location) <= SIGHT && notices(jock, player));
    if (player) roar(jock, player, dome);
}

/** Starts to look after them. */
export function begin() {
    every(5, () => {
        const players = world.getAllPlayers().filter((player) => player.isValid && player.dimension.id === "minecraft:overworld");
        /** @type {Map<Dome, import("@minecraft/server").Player[]>} */
        const near = new Map();
        for (const player of players) {
            for (const dome of domesAround(player.location, NEAR)) if (dome.state !== "awake" && Math.abs(dome.at.y - player.location.y) < NEAR) near.set(dome, [...near.get(dome) ?? [], player]);
        }
        for (const [dome, around] of near) watch(world.getDimension("overworld"), dome, around);
    });
    // Who is hurt doesn't wait
    world.afterEvents.entityHurt.subscribe(({ hurtEntity }) => {
        if (hurtEntity.isValid && isGuest(hurtEntity) && !hurtEntity.hasTag(AWAKE)) wake(hurtEntity, domesAround(hurtEntity.location, NEAR).find(({ state }) => state === "open"));
    }, { entityTypes: [JOCK] });
    world.afterEvents.entityLoad.subscribe(({ entity }) => {
        if (entity.isValid && isGuest(entity)) compare(entity);
    });
    // Nobody else ever appears in there
    world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
        if (cause !== EntityInitializationCause.Spawned || !entity.isValid || !isInside(entity.dimension, entity.location) || !entity.matches({ families: ["mob"] })) return;
        system.run(() => {
            if (entity.isValid && !isGuest(entity) && !entity.dimension.getPlayers({ location: entity.location, maxDistance: PUT }).length) entity.remove();
        });
    });
}
