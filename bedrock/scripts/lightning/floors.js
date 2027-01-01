// Patches of metal floor that lightning runs through. They hurt whoever stands on them twice a second, and sometimes stop them for a moment.
// A patch is never saved: whatever electrified it does so again after loading.
import { BlockVolume, EntityDamageCause, system } from "@minecraft/server";
import { blockAt } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isAlive, isOut, isPlayer } from "../lib/who.js";
import { covers } from "./faces.js";
import { playCrackle, show, sparks } from "./looks.js";
import { AROUND, isMetal, METALS } from "./parts.js";
import { freeze } from "./stun.js";

/** @typedef {import("./parts.js").Dimension} Dimension */
/** @typedef {import("./parts.js").Vector3} Vector3 */
/** @typedef {{corner: Vector3, blocks: Uint8Array, open: Uint8Array, size: number}} Square Where a patch could be: its north-western block, its metal blocks, those of them that can be stepped on, and how many that are. */
/**
 * @typedef {{dimension: Dimension, corner: Vector3, blocks: Uint8Array, open: Uint8Array, size: number, left: number, age: number, lookedAt: number, touched: Set<string>, touchedAt: number}} Floor
 * left: for how many more ticks it has power. lookedAt: when it was last moved to the best place. touched: where lightning touched it last, and touchedAt: when.
 */

/** The most blocks that a patch is long and wide. */
const SIZE = 6;
const BLOCKS = SIZE * SIZE;
/** From one hit to the next. */
const PULSE = 10;
const DAMAGE = 1.5;
/** Twice a second would be too much of it. */
const SOUND_EVERY = 4 * PULSE;
/** How often it checks which of its blocks are still there, and which are covered. */
const CHECK_EVERY = 4;
/** How often it looks for a better place, if it could be larger. */
const LOOK_EVERY = 40;
/** The most blocks of one floor that are searched for all the places where wires touch it. */
const MOST_SEARCHED = 1024;
/** The most of these places that are tried to find the best square. */
const MOST_TRIED = 32;
/** Lightning in a wire needs at most this long from one block to the next. */
const NEXT_CONTACT = 2;
/** How far a wire can lead away over a large floor before the lightning in it makes another patch. */
const WIRE_REACH = 64;
/** How far around a contact a square that contains it can reach, and how wide all of that is. */
const REACH = SIZE - 1, WIDTH = REACH + 1 + REACH;
/** Where in the square the contact can be. Of equally good squares, the one with the contact in the middle wins. */
const MIDDLE_FIRST = [2, 3, 1, 4, 0, 5];

/** How many of the hits stop somebody, and for how many ticks no floor can do that again after it. Gold stops one and a half times and netherite twice as often as other metals. */
const NORMAL = { chance: 0.5, pause: 20 };
const SPECIAL = new Map([["gold_block", { chance: 0.6, pause: 10 }], ["raw_gold_block", { chance: 0.6, pause: 10 }], ["netherite_block", { chance: 1, pause: 10 }]].map(([name, metal]) => [`minecraft:${name}`, /** @type {typeof NORMAL} */ (metal)]));

/** @type {Floor[]} */
let floors = [];

export const allFloors = () => floors;

/** @param {Vector3} at */
const flat = (at) => `${at.x},${at.y},${at.z}`;
/** The number of a block in a patch, or -1 if it isn't in there. @param {Vector3} corner @param {number} x @param {number} y @param {number} z */
function indexOf(corner, x, y, z) {
    const dx = x - corner.x, dz = z - corner.z;
    return y === corner.y && dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE ? dz * SIZE + dx : -1;
}
/** Whether a patch has this block, even if it is covered. @param {Floor} floor @param {Vector3} at */
const contains = (floor, at) => floor.blocks[indexOf(floor.corner, at.x, at.y, at.z)] === 1;
/** Whether this block of a patch can be stepped on. @param {Floor} floor @param {number} x @param {number} y @param {number} z */
const isOpen = (floor, x, y, z) => floor.open[indexOf(floor.corner, x, y, z)] === 1;

/** Sorts places where lightning touches metal by the floors that they belong to. @param {Dimension} dimension @param {Vector3[]} contacts @returns {Vector3[][]} */
export function groupContacts(dimension, contacts) {
    const waiting = new Map(contacts.map((at) => [flat(at), at]));
    const groups = [];
    for (const first of contacts) {
        if (!waiting.has(flat(first))) continue;
        /** @type {Vector3[]} */
        const group = [];
        const next = [first], seen = new Set([flat(first)]);
        for (let i = 0; i < next.length && waiting.size; i++) {
            const at = next[i];
            // The very same object, because others compare them
            const given = waiting.get(flat(at));
            if (given && waiting.delete(flat(at))) group.push(given);
            for (const { x, z } of AROUND) {
                const beside = { x: at.x + x, y: at.y, z: at.z + z }, key = flat(beside);
                if (seen.size >= MOST_SEARCHED || seen.has(key) || !isMetal(blockAt(dimension, beside)?.typeId ?? "")) continue;
                seen.add(key);
                next.push(beside);
            }
        }
        groups.push(group);
    }
    return groups;
}

/** Electrifies the floors that these places belong to, or keeps them electrified. Each gets one patch. @param {Dimension} dimension @param {Vector3[][]} groups @param {number} ticks for how long, unless they have more time left @returns {number} how many patches there are now */
export const powerGroups = (dimension, groups, ticks) => groups.filter((contacts) => powerFloor(dimension, contacts, ticks)).length;

/** @param {Dimension} dimension @param {Vector3[]} contacts @param {number} ticks */
function powerFloor(dimension, contacts, ticks) {
    const others = findNear(dimension, contacts, SIZE);
    let floor = others.find((patch) => contacts.some((at) => contains(patch, at)));
    if (!floor) {
        const passed = findNear(dimension, contacts, WIRE_REACH).find((patch) => wasJustPassedBefore(patch, contacts));
        if (passed) {
            keepOn(passed, contacts, ticks);
            return true;
        }
    } else if (floor.size === BLOCKS || (floor.size > 0 && system.currentTick - floor.lookedAt < LOOK_EVERY)) {
        keepOn(floor, contacts, ticks);
        return true;
    }
    const best = findBest(dimension, contacts, others.filter((patch) => patch !== floor), floor);
    if (!best?.size) return false;
    if (floor) Object.assign(floor, best);
    else {
        floor = { dimension, ...best, left: 0, age: 0, lookedAt: 0, touched: new Set(), touchedAt: 0 };
        floors.push(floor);
    }
    floor.lookedAt = system.currentTick;
    keepOn(floor, contacts, ticks);
    return true;
}

/** All patches at the height of these contacts and not too far away, the oldest first. @param {Dimension} dimension @param {Vector3[]} contacts @param {number} reach */
function findNear(dimension, contacts, reach) {
    const y = contacts[0].y;
    return floors.filter((patch) => patch.dimension.id === dimension.id && patch.corner.y === y && contacts.some((at) =>
        patch.corner.x <= at.x + reach && patch.corner.x + SIZE > at.x - reach && patch.corner.z <= at.z + reach && patch.corner.z + SIZE > at.z - reach));
}

/** @param {Floor} floor @param {Vector3[]} contacts @param {number} ticks */
function keepOn(floor, contacts, ticks) {
    floor.left = Math.max(floor.left, ticks);
    if (!wasJustPassed(floor)) floor.touched.clear();
    for (const at of contacts) floor.touched.add(flat(at));
    floor.touchedAt = system.currentTick;
}

/** @param {Floor} floor */
const wasJustPassed = (floor) => system.currentTick - floor.touchedAt <= NEXT_CONTACT;
/**
 * Whether lightning that is at these blocks now was at this patch or right after it a moment ago. It follows a wire that leads on over a large floor then,
 * and would electrify all of the floor if it made new patches on its way.
 * @param {Floor} floor @param {Vector3[]} contacts
 */
const wasJustPassedBefore = (floor, contacts) => wasJustPassed(floor) && contacts.some((at) => AROUND.some(({ x, z }) => floor.touched.has(flat({ x: at.x + x, y: at.y, z: at.z + z }))));

/**
 * Finds the square with the most blocks, or undefined if there is nothing to electrify.
 * @param {Dimension} dimension @param {Vector3[]} contacts
 * @param {Floor[]} others patches whose blocks are left to them
 * @param {Floor | undefined} current a patch that stays where it is unless there is a better place for it
 */
function findBest(dimension, contacts, others, current) {
    /** @type {Square | undefined} */
    let best;
    const inside = current && contacts.find((at) => contains(current, at));
    if (current && inside) best = makeSquare(lookAround(dimension, inside, others), current.corner);
    for (const contact of contacts.slice(0, MOST_TRIED)) {
        if (best?.size === BLOCKS) break;
        const around = lookAround(dimension, contact, others);
        for (const contactX of MIDDLE_FIRST) {
            for (const contactZ of MIDDLE_FIRST) {
                const corner = { x: contact.x - contactX, y: contact.y, z: contact.z - contactZ };
                if (countOpen(around, corner) <= (best?.size ?? 0)) continue;
                const square = makeSquare(around, corner);
                if (square.size > (best?.size ?? 0)) best = square;
            }
        }
    }
    return best;
}

/** @typedef {{contact: Vector3, corner: Vector3, metal: Uint8Array, free: Uint8Array, open: Uint8Array}} Surroundings The floor around a contact, as far as a square with the contact in it can reach. */

/** The metal blocks in an area, and those that lie over other blocks there. @param {Dimension} dimension @param {Vector3} corner @param {number} width */
function readBlocks(dimension, corner, width) {
    const far = { x: corner.x + width - 1, y: corner.y, z: corner.z + width - 1 };
    const metal = new Uint8Array(width * width), open = new Uint8Array(width * width);
    for (const { x, z } of dimension.getBlocks(new BlockVolume(corner, far), { includeTypes: METALS }, true).getBlockLocationIterator()) {
        const i = (z - corner.z) * width + x - corner.x;
        metal[i] = open[i] = 1;
    }
    // Nothing can be above the highest blocks of the world
    if (corner.y + 1 >= dimension.heightRange.max) return { metal, open };
    const above = new BlockVolume({ ...corner, y: corner.y + 1 }, { ...far, y: far.y + 1 });
    for (const at of dimension.getBlocks(above, { excludeTypes: ["minecraft:air"] }, true).getBlockLocationIterator()) {
        const i = (at.z - corner.z) * width + at.x - corner.x;
        if (!open[i]) continue;
        const block = blockAt(dimension, at);
        if (!block || covers(block)) open[i] = 0;
    }
    return { metal, open };
}

/** @param {Dimension} dimension @param {Vector3} contact @param {Floor[]} others @returns {Surroundings} */
function lookAround(dimension, contact, others) {
    const corner = { x: contact.x - REACH, y: contact.y, z: contact.z - REACH };
    const free = new Uint8Array(WIDTH * WIDTH).fill(1);
    for (let z = 0; z < WIDTH; z++) {
        for (let x = 0; x < WIDTH; x++) {
            if (others.some((patch) => contains(patch, { x: corner.x + x, y: corner.y, z: corner.z + z }))) free[z * WIDTH + x] = 0;
        }
    }
    return { contact, corner, free, ...readBlocks(dimension, corner, WIDTH) };
}

/** How many blocks a square there can have at most. @param {Surroundings} around @param {Vector3} corner */
function countOpen({ corner: from, free, open }, corner) {
    let count = 0;
    for (let z = corner.z - from.z; z < corner.z - from.z + SIZE; z++) {
        for (let x = corner.x - from.x, i = z * WIDTH + x; x < corner.x - from.x + SIZE; x++, i++) count += open[i] & free[i];
    }
    return count;
}

/** The square with that corner, with all blocks in it that are connected to the contact. @param {Surroundings} around @param {Vector3} corner @returns {Square} */
function makeSquare({ contact, corner: from, metal, free, open }, corner) {
    const blocks = new Uint8Array(BLOCKS), openBlocks = new Uint8Array(BLOCKS);
    const west = corner.x - from.x, north = corner.z - from.z;
    const start = indexOf(corner, contact.x, contact.y, contact.z);
    const seen = new Uint8Array(BLOCKS);
    const next = [start];
    let size = 0;
    seen[start] = 1;
    for (let i = 0; i < next.length; i++) {
        const x = next[i] % SIZE, z = Math.floor(next[i] / SIZE), there = (north + z) * WIDTH + west + x;
        if (!metal[there]) continue;
        if (free[there]) {
            blocks[next[i]] = 1;
            if (open[there]) {
                openBlocks[next[i]] = 1;
                size++;
            }
        }
        for (const way of AROUND) {
            const nextX = x + way.x, nextZ = z + way.z, index = nextZ * SIZE + nextX;
            if (nextX < 0 || nextX >= SIZE || nextZ < 0 || nextZ >= SIZE || seen[index]) continue;
            seen[index] = 1;
            next.push(index);
        }
    }
    return { corner, blocks, open: openBlocks, size };
}

/** The electrified floor that a metal block is in. If the block itself is covered, by a battery for example, it belongs to the floor that has more of the blocks around it. @param {Dimension} dimension @param {Vector3} contact */
export function findFloor(dimension, contact) {
    const { x, y, z } = contact;
    let best, most = -1;
    for (const floor of floors) {
        if (floor.dimension.id !== dimension.id || indexOf(floor.corner, x, y, z) < 0) continue;
        if (isOpen(floor, x, y, z)) return floor;
        const around = AROUND.filter((way) => isOpen(floor, x + way.x, y, z + way.z)).length;
        if (around > most) {
            best = floor;
            most = around;
        }
    }
    return best;
}

/** Blocks can be mined, oxidize or get something put on them at any time, and that can be undone too. Returns whether there is any floor left. @param {Floor} floor */
function checkBlocks(floor) {
    const { metal, open } = readBlocks(floor.dimension, floor.corner, SIZE);
    let left = false, size = 0;
    for (let i = 0; i < BLOCKS; i++) {
        if (floor.blocks[i] && metal[i]) left = true;
        floor.open[i] = floor.blocks[i] & open[i];
        size += floor.open[i];
    }
    floor.size = size;
    return left;
}

/** Shows lightning on all blocks that can be stepped on. @param {Floor} floor */
function showLightning({ dimension, corner, open }) {
    const left = Uint8Array.from(open);
    const shiftX = Math.floor(Math.random() * (SIZE + 1)), shiftZ = Math.floor(Math.random() * (SIZE + 1)), frame = Math.floor(Math.random() * 8);
    for (let z = 0; z < SIZE; z++) {
        for (let x = 0; x < SIZE; x++) {
            if (!left[z * SIZE + x]) continue;
            let wide = 1, deep = 1;
            while (x + wide < SIZE && left[z * SIZE + x + wide]) wide++;
            while (z + deep < SIZE && left.subarray((z + deep) * SIZE + x, (z + deep) * SIZE + x + wide).every((block) => block === 1)) deep++;
            for (let i = z; i < z + deep; i++) left.fill(0, i * SIZE + x, i * SIZE + x + wide);
            show(dimension, "electrified_floor", { x: corner.x + x + wide / 2, y: corner.y + 1.02, z: corner.z + z + deep / 2 }, { w: wide, d: deep, u: shiftX + x, v: shiftZ + z, frame });
        }
    }
}

/** @param {Floor} floor */
function crackleAbove(floor) {
    const { dimension, corner, open } = floor;
    for (let i = 0; i < 2; i++) {
        const spot = Math.floor(Math.random() * BLOCKS);
        if (open[spot]) sparks(dimension, { x: corner.x + (spot % SIZE) + 0.5, y: corner.y + 1.1, z: corner.z + Math.floor(spot / SIZE) + 0.5 }, 3, 0.45, 0.05);
    }
    if (floor.age % SOUND_EVERY === 0) playCrackle(dimension, { x: corner.x + SIZE / 2, y: corner.y + 1, z: corner.z + SIZE / 2 }, 0.25);
}

/** When somebody can be hurt again. @type {Map<string, number>} */
const safeUntil = new Map();

/** The block of a patch that somebody stands on, or undefined. @param {Floor} floor @param {import("@minecraft/server").Entity} entity */
function findStoodOn(floor, entity) {
    const { x, y, z } = entity.location, ground = floor.corner.y;
    if (y < ground + 0.99 || y > ground + 1.1 || !entity.isOnGround) return undefined;
    const below = { x: Math.floor(x), y: ground, z: Math.floor(z) };
    if (isOpen(floor, below.x, below.y, below.z)) return below;
    // At the very edge of a floor the middle of the body is over nothing
    if (!blockAt(floor.dimension, below)?.isAir) return undefined;
    for (const [dx, dz] of [[-0.3, -0.3], [-0.3, 0.3], [0.3, -0.3], [0.3, 0.3]]) {
        const edge = { x: Math.floor(x + dx), y: ground, z: Math.floor(z + dz) };
        if (isOpen(floor, edge.x, edge.y, edge.z)) return edge;
    }
    return undefined;
}

/** @param {Floor} floor */
function hurtEverybody(floor) {
    const { dimension, corner } = floor, now = system.currentTick;
    const near = dimension.getEntities({ location: { ...corner, y: corner.y + 1 }, volume: { x: SIZE, y: 0.5, z: SIZE }, excludeTypes: ["minecraft:item", "minecraft:xp_orb"] });
    for (const entity of near) {
        // It tries that all the time, so that nobody can jump over it between two pulses. Who was just hurt is safe for half a second.
        if ((safeUntil.get(entity.id) ?? 0) > now || !isAlive(entity) || entity.hasComponent("minecraft:riding") || (isPlayer(entity) && isOut(/** @type {import("@minecraft/server").Player} */ (entity)))) continue;
        const block = findStoodOn(floor, entity);
        if (!block) continue;
        const health = entity.getComponent("minecraft:health"), before = health?.currentValue ?? 0;
        entity.applyDamage(DAMAGE, { cause: EntityDamageCause.lightning });
        // Somebody else may have hurt them a moment ago
        if (isAlive(entity) && health?.currentValue === before && !entity.getEffect("absorption")) continue;
        safeUntil.set(entity.id, now + PULSE);
        const metal = SPECIAL.get(blockAt(dimension, block)?.typeId ?? "") ?? NORMAL;
        if (isAlive(entity) && Math.random() < metal.chance) freeze(entity, metal.pause);
    }
}

every(1, () => {
    if (!floors.length) return;
    floors = floors.filter((floor) => {
        if (floor.left-- <= 0 || (floor.age % CHECK_EVERY === 0 && !checkBlocks(floor))) return false;
        if (floor.age % PULSE === 0 && floor.size) {
            showLightning(floor);
            crackleAbove(floor);
        }
        floor.age++;
        hurtEverybody(floor);
        return true;
    });
});
every(200, () => {
    for (const [id, until] of safeUntil) if (until <= system.currentTick) safeUntil.delete(id);
});
