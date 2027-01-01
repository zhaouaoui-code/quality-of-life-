import { EntityDamageCause, MolangVariableMap } from "@minecraft/server";
import { harm } from "../lib/harm.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isFoe } from "./foes.js";
import { groundAround } from "./quake_ground.js";
import { GRASS, LOOKS } from "./ground_looks.js";

/**
 * A ring of ground that jumps up and falls down again, further and further away from the middle. Whoever stands on it is thrown into the air, and whoever jumps over it is not.
 * The ground only seems to move: no block is changed.
 */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./quake_ground.js").Piece} Piece */
/** @typedef {{radius: number, damage: number, push: number, small: boolean, volume: number, pitch: number}} Size push: how fast it throws somebody into the air, in blocks per tick */

/** Where a graze lands. As strong as the fangs of an evoker. @type {Size} */
export const LARGE = { radius: 5.5, damage: 6, push: 0.5, small: false, volume: 1.2, pitch: 0.9 };
/** Where a graze ball lands. @type {Size} */
export const SMALL = { radius: 2.5, damage: 4, push: 0.4, small: true, volume: 0.7, pitch: 1.3 };

/** How fast the ring grows, in blocks per tick, and how wide it is. */
const SPEED = 0.35, WIDTH = 1.5;
/** How far above the ground one is still thrown up. The lowest part of a jump is not enough to get over the ring. */
const REACH = 0.35;
/** How far below the highest point of a block one can stand on it, as on the lower step of stairs. */
const STEP = 0.51;
const AWAY = 0.35;

/** @typedef {{dimension: Dimension, center: Vector3, size: Size, owner?: Entity, fights?: string, ground: Map<string, Piece>, grass: number[], struck: Set<string>, time: number}} Quake grass: the color of the grass here */
/** @type {Set<Quake>} */
const quakes = new Set();

/** Starts one on the ground at this place. @param {Dimension} dimension @param {Vector3} center @param {Size} size @param {Entity} [owner] @param {string} [fights] whom the owner fights with */
export function quake(dimension, center, size, owner, fights) {
    const ground = groundAround(dimension, center, size.radius);
    const grass = grassAt(dimension, center);
    quakes.add({ dimension, center, size, owner, fights, ground, grass, struck: new Set(), time: 0 });
    playSound(dimension, "quality_of_life.earthquake", center, { volume: size.volume, pitch: size.pitch });
    show(dimension, center, size, [...ground.values()], grass);
}

every(1, () => {
    for (const now of quakes) {
        const front = ++now.time * SPEED;
        if (front - WIDTH > now.size.radius) quakes.delete(now);
        else {
            throwDust(now, front);
            shake(now, front);
        }
    }
});

/** @param {Quake} now @param {number} front */
function shake({ dimension, center, size, owner, fights, ground, struck }, front) {
    for (const victim of dimension.getEntities({ location: center, maxDistance: size.radius + 3 })) {
        if (struck.has(victim.id) || !isFoe(owner, victim, fights) || !isOnRing(victim, ground, front)) continue;
        struck.add(victim.id);
        const hurt = owner?.isValid ? harm(victim, size.damage, { cause: EntityDamageCause.entityAttack, damagingEntity: owner }) : victim.applyDamage(size.damage, { cause: EntityDamageCause.contact });
        if (hurt && victim.isValid) push(victim, center, size.push);
    }
}

/** Whether the ground below somebody is just being thrown up. @param {Entity} entity @param {Map<string, Piece>} ground @param {number} front */
function isOnRing(entity, ground, front) {
    const { center, extent } = entity.getAABB();
    const feet = entity.location.y;
    for (let x = Math.floor(center.x - extent.x); x <= Math.floor(center.x + extent.x); x++) {
        for (let z = Math.floor(center.z - extent.z); z <= Math.floor(center.z + extent.z); z++) {
            const piece = ground.get(`${x},${z}`);
            if (piece && piece.distance <= front && piece.distance > front - WIDTH && feet - piece.top <= REACH && feet - piece.top >= -STEP) return true;
        }
    }
    return false;
}

/** Throws somebody up into the air, and a little away from the middle. @param {Entity} victim @param {Vector3} center @param {number} up */
function push(victim, center, up) {
    const x = victim.location.x - center.x, z = victim.location.z - center.z, far = Math.max(Math.hypot(x, z), 0.01);
    try {
        // This replaces the push of the damage itself. The game gives 0.4 blocks per tick for each 1 of it, and looks how heavy somebody is.
        victim.clearVelocity();
        victim.applyKnockback({ x: x / far * AWAY / 0.4, z: z / far * AWAY / 0.4 }, up);
    } catch { /* nothing moves it */ }
}

/** @type {Map<string, number>} */
const looks = new Map(LOOKS.flatMap((look, i) => look.blocks.split(" ").map((name) => /** @type {[string, number]} */ (["minecraft:" + name, i]))));
/** What the blocks of this add-on look most like. As in the normal game, nothing is seen of walls and of what only lies on the ground. @type {[RegExp, string][]} */
const ALIKE = [[/^quality_of_life:(thermite|\w*ferrite\w*(?<!_wall|_button|_plate|_seed))$/, "deepslate_bricks"], [/coffee_(planks|stairs|slab|log|wood)$/, "jungle_planks"]];
/** The number of the look of a block, if it has one. @param {string} type */
const lookOf = (type) => looks.get(type) ?? looks.get(`minecraft:${ALIKE.find(([ours]) => ours.test(type))?.[1]}`);
/** @type {Map<string, number[]>} */
const grassOf = new Map(GRASS.flatMap(({ color, biomes }) => biomes.split(" ").map((biome) => /** @type {[string, number[]]} */ (["minecraft:" + biome, color]))));
const USUAL_GRASS = [145, 189, 89];

/** The color of a look here, between 0 and 1. Grass has another one in each kind of land. @param {typeof LOOKS[number]} look @param {number[]} grass */
const colorOf = (look, grass) => look.color.map((part, i) => part / 255 * (look.tinted ? grass[i] / 255 : 1));

/** @param {Quake} now @param {number} front */
function throwDust({ dimension, ground, grass }, front) {
    for (const piece of ground.values()) {
        const look = piece.distance <= front && piece.distance > front - SPEED ? lookOf(piece.type) : undefined;
        if (look !== undefined) crumbs(dimension, { x: piece.x + 0.5, y: piece.top + 0.1, z: piece.z + 0.5 }, colorOf(LOOKS[look], grass), 3, 0.5, 6);
    }
}

/** Crumbs of a block that fly up. @param {Dimension} dimension @param {Vector3} place @param {number[]} color @param {number} count @param {number} wide @param {number} speed */
export function crumbs(dimension, place, color, count, wide, speed) {
    const variables = new MolangVariableMap();
    variables.setColorRGB("variable.color", { red: color[0], green: color[1], blue: color[2] });
    variables.setFloat("variable.count", count);
    variables.setFloat("variable.wide", wide);
    variables.setFloat("variable.speed", speed);
    showParticle(dimension, "quality_of_life:crumbs", place, variables);
}
/** @param {string} type a block @returns {number[]} */
export const dustOf = (type) => colorOf(LOOKS[lookOf(type) ?? 1], USUAL_GRASS);

// --- What one sees: an entity for all of the ground that looks the same. gen/elementals_quake.py has the same numbers. ---
/** @type {string[]} */
const CELLS = [];
for (let x = -5; x <= 5; x++) for (let z = -5; z <= 5; z++) if (Math.hypot(Math.max(Math.abs(x) - 0.5, 0), Math.max(Math.abs(z) - 0.5, 0)) <= LARGE.radius) CELLS.push(`${x},${z}`);
const DIGITS = 5, BASE = 22;
/** More kinds of ground than this are not shown, for the sake of phones. */
const MOST_LOOKS = 8;

/** @param {Dimension} dimension @param {Vector3} center @param {Size} size @param {Piece[]} ground @param {number[]} grass */
function show(dimension, center, size, ground, grass) {
    if (!ground.length) return;
    const middle = ground[0], floor = middle.y + 1;
    /** How high each cell is, for each look. @type {Map<number, {x: number, z: number, height: number}[]>} */
    const shown = new Map();
    /** @param {string | undefined} type @param {Piece} piece @param {boolean} above */
    const add = (type, piece, above) => {
        const look = type === undefined ? undefined : lookOf(type);
        // In half blocks, where 0 means that there is nothing. What stands on the ground goes up with it.
        const height = Math.round((piece.top - floor) * 2) + BASE / 2;
        if (look === undefined || (LOOKS[look].kind !== "block") !== above || height < 1 || height >= BASE) return;
        if (!shown.has(look)) shown.set(look, []);
        shown.get(look)?.push({ x: piece.x - middle.x, z: piece.z - middle.z, height });
    };
    for (const piece of ground) {
        add(piece.type, piece, false);
        add(blockAt(dimension, { x: piece.x, y: piece.y + 1, z: piece.z })?.typeId, piece, true);
    }
    for (const [look, cells] of [...shown].sort((a, b) => b[1].length - a[1].length).slice(0, MOST_LOOKS)) {
        const entity = dimension.spawnEntity("quality_of_life:earthquake", { x: middle.x + 0.5, y: floor, z: middle.z + 0.5 }, { initialRotation: 0 });
        /** @param {string} name @param {number | boolean} value */
        const set = (name, value) => entity.setProperty(`quality_of_life:${name}`, value);
        const packed = new Array(Math.ceil(CELLS.length / DIGITS)).fill(0);
        for (const { x, z, height } of cells) {
            const cell = CELLS.indexOf(`${x},${z}`);
            if (cell >= 0) packed[Math.floor(cell / DIGITS)] += height * BASE ** (cell % DIGITS);
        }
        packed.forEach((value, i) => value && set(`ground${i}`, value));
        set("x", center.x - middle.x - 0.5);
        set("z", center.z - middle.z - 0.5);
        if (LOOKS[look].tinted) ["red", "green", "blue"].forEach((name, i) => set(name, grass[i] / 255));
        set("look", look);
        set("small", size.small);
        set("ready", true);
    }
}

/** The color of grass here. @param {Dimension} dimension @param {Vector3} place */
function grassAt(dimension, place) {
    try {
        return grassOf.get(dimension.getBiome(place).id) ?? USUAL_GRASS;
    } catch {
        return USUAL_GRASS;
    }
}
