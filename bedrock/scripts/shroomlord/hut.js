// The command /quality_of_life:mushroom_hut brings a player to the door of the nearest mushroom hut.
import { BlockVolume, CommandPermissionLevel, CustomCommandStatus, Player, system, world } from "@minecraft/server";
import { blockAt, sees } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { isSafe, isWeak, standing } from "./room.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** What is known about a hut: the middle of its floor and the way to its door. @typedef {{middle: Vector3, door: Vector3}} Hut */

const ISLAND = "minecraft:mushroom_island";
/** How the game chooses the places for huts, in chunks: one in every square of SPACING chunks. The same numbers as in gen/shroomlord_hut.py. */
const SPACING = 9, SEPARATION = 4, SALT = 20611207n;
/** In blocks: a hut reaches so far from the middle of its floor to each side. */
const HALF = 13;
/** Blocks of a hut that nobody takes away all at once, and how far above its floor the lowest of them is. */
const MARKS = /** @type {[type: string, up: number][]} */ ([["quality_of_life:spore_heart", 2], ["minecraft:yellow_stained_glass", 3], ["minecraft:chest", 1], ["minecraft:bookshelf", 1]]);
/** How far it looks, and how big the squares are in which it looks for islands one after the other. */
const RADIUS = 16384, SQUARE = 2048;
/** How long it may look for islands in one tick, in milliseconds. */
const BUSY = 15;
const AREA = "quality_of_life_mushroom_hut";
/** Ticks that it waits for the land of a hut. */
const PATIENCE = 400;

/** All in blocks. The door is this far away from the middle. */
const DOOR = 9;
/** How far above the floor players look when they arrive. The door is 4 blocks high. */
const DOOR_MIDDLE = 2.5;
/** The best place to stand in front of it, and the nearest and furthest one. */
const BEST_DISTANCE = 18, MIN_DISTANCE = 15, MAX_DISTANCE = 26, MAX_ASIDE = 8;
/** How much higher or lower than the floor of the hut. */
const MAX_STEP = 8;
/** On this part of its path one always stands well. */
const DOORSTEP = [12, 11, 10];
const EYES = 1.62;

/** What was found before, by start chunk. */
const known = /** @type {Map<string, Hut | undefined>} */ (new Map());
let isBusy = false;

/** The random numbers of the game, which decide where its structures stand. */
class Chance {
    /** @param {bigint} seed */
    constructor(seed) {
        this.seed = BigInt.asUintN(48, seed ^ 0x5DEECE66Dn);
    }

    /** @param {number} bits */
    next(bits) {
        this.seed = BigInt.asUintN(48, this.seed * 0x5DEECE66Dn + 0xBn);
        return BigInt.asIntN(32, this.seed >> BigInt(48 - bits));
    }

    /** @param {number} bound */
    below(bound) {
        const number = Number(BigInt.asUintN(31, this.next(31)));
        return (bound & bound - 1) === 0 ? Math.floor(bound * number / 2 ** 31) : number % bound;
    }

    long() {
        return BigInt.asIntN(64, (this.next(32) << 32n) + this.next(32));
    }
}

/** The chunk in which the hut of a square of chunks starts, if there is an island. @param {number} x @param {number} z @param {bigint} seed */
function startIn(x, z, seed) {
    const chance = new Chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + seed + SALT);
    const range = SPACING - SEPARATION;
    return { x: x * SPACING + chance.below(range), z: z * SPACING + chance.below(range) };
}

/** From the corner of its start chunk the hut reaches into one of four directions, and its door turns with it. */
const TURNS = [{ x: 1, z: 1, door: { x: 0, y: 0, z: 1 } }, { x: -1, z: 1, door: { x: -1, y: 0, z: 0 } }, { x: -1, z: -1, door: { x: 0, y: 0, z: -1 } }, { x: 1, z: -1, door: { x: 1, y: 0, z: 0 } }];

/** Where the middle of the hut is that starts in a chunk. @param {{x: number, z: number}} chunk @param {bigint} seed */
function planned(chunk, seed) {
    const first = new Chance(seed);
    const a = first.long(), b = first.long();
    const turn = TURNS[new Chance(BigInt.asIntN(64, BigInt(chunk.x) * a) ^ BigInt.asIntN(64, BigInt(chunk.z) * b) ^ seed).below(4)];
    return { key: `${chunk.x} ${chunk.z}`, x: chunk.x * 16 + HALF * turn.x, z: chunk.z * 16 + HALF * turn.z, door: turn.door };
}

/** Whether there is a mushroom island within about 64 blocks, or anywhere in a bigger square around a place. @param {Dimension} dimension @param {{x: number, z: number}} place @param {number} [size] */
function isNearIsland(dimension, place, size = 128) {
    return dimension.calculateClosestBiomeFromSeed({ x: place.x, y: 64, z: place.z }, ISLAND, { boundingSize: { x: size, y: 128, z: size } }) !== undefined;
}

/** The nearest hut that was really built, or undefined. @param {Dimension} dimension @param {{x: number, z: number}} from */
async function find(dimension, from) {
    const seed = BigInt(world.seed);
    let start = Date.now();
    const rest = async () => {
        if (Date.now() - start < BUSY) return;
        await system.waitTicks(1);
        start = Date.now();
    };
    for (let ring = 0; ring * SQUARE <= RADIUS; ring++) {
        const places = [];
        for (let x = -ring; x <= ring; x++) {
            for (let z = -ring; z <= ring; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) !== ring) continue;
                const middle = { x: from.x + x * SQUARE, z: from.z + z * SQUARE };
                await rest();
                if (!isNearIsland(dimension, middle, SQUARE)) continue;
                const [west, east, north, south] = [middle.x - SQUARE / 2, middle.x + SQUARE / 2, middle.z - SQUARE / 2, middle.z + SQUARE / 2].map((n) => Math.floor(n / 16 / SPACING));
                for (let a = west; a <= east; a++) {
                    for (let b = north; b <= south; b++) {
                        const place = planned(startIn(a, b, seed), seed);
                        await rest();
                        if (isNearIsland(dimension, place)) places.push(place);
                    }
                }
            }
        }
        places.sort((a, b) => Math.hypot(a.x - from.x, a.z - from.z) - Math.hypot(b.x - from.x, b.z - from.z));
        for (const place of places) {
            const hut = known.get(place.key) ?? await visit(dimension, place);
            if (hut) return hut;
        }
    }
    return undefined;
}

/** Loads the land there and looks whether the hut was built. Land that was there before there were huts has none. @param {Dimension} dimension @param {ReturnType<typeof planned>} place @returns {Promise<Hut | undefined>} */
async function visit(dimension, place) {
    if (known.has(place.key)) return undefined;
    if (!await load(dimension, place)) return undefined;
    const box = new BlockVolume({ x: place.x - HALF, y: 40, z: place.z - HALF }, { x: place.x + HALF, y: 220, z: place.z + HALF });
    for (const [type, up] of MARKS) {
        const found = [...dimension.getBlocks(box, { includeTypes: [type] }, true).getBlockLocationIterator()].map(({ y }) => y);
        if (!found.length) continue;
        const hut = { middle: { x: place.x, y: Math.min(...found) - up, z: place.z }, door: place.door };
        known.set(place.key, hut);
        return hut;
    }
    known.set(place.key, undefined);
    return undefined;
}

/** Keeps the land around a hut loaded, until another one is asked for or it is let go. @param {Dimension} dimension @param {{x: number, z: number}} place */
async function load(dimension, place) {
    const areas = world.tickingAreaManager;
    letGo();
    const far = HALF + MAX_DISTANCE;
    const area = { dimension, from: { x: place.x - far, y: 0, z: place.z - far }, to: { x: place.x + far, y: 0, z: place.z + far } };
    if (!areas.hasCapacity(area)) return false;
    await areas.createTickingArea(AREA, area);
    for (let i = 0; i < PATIENCE; i += 5) {
        if ([-far, 0, far].every((x) => [-far, 0, far].every((z) => dimension.isChunkLoaded({ x: place.x + x, y: 64, z: place.z + z })))) return true;
        await system.waitTicks(5);
    }
    return false;
}

function letGo() {
    if (world.tickingAreaManager.hasTickingArea(AREA)) world.tickingAreaManager.removeTickingArea(AREA);
}

/** Where a player stands on the ground at this place. Not on top of huge mushrooms or trees, and not in a cave. @param {Dimension} dimension @param {Vector3} place */
function findGround(dimension, place) {
    let ground = dimension.getTopmostBlock({ x: place.x, z: place.z });
    while (ground && (ground.isAir || isWeak(ground.typeId) || ground.typeId.endsWith("_log") || !ground.isLiquid && !isSolid(dimension, ground))) ground = ground.below();
    if (!ground || Math.abs(ground.location.y - place.y) > MAX_STEP) return undefined;
    const feet = add(ground.location, { x: 0, y: 1, z: 0 });
    return isSafe(dimension, feet) ? standing(feet) : undefined;
}

/** @param {Dimension} dimension @param {import("@minecraft/server").Block} block */
const isSolid = (dimension, block) => dimension.getBlockFromRay({ x: block.x + 0.5, y: block.y + 1.01, z: block.z + 0.5 }, { x: 0, y: -1, z: 0 }, { maxDistance: 1, includePassableBlocks: false }) !== undefined;

/** Preferably on the ground a few blocks in front of the hut, where one sees its door. Or else on its doorstep, or wherever one can stand. @param {Dimension} dimension @param {Hut} hut @param {Vector3} entrance */
function findSpot(dimension, { middle, door }, entrance) {
    const aside = { x: -door.z, y: 0, z: door.x };
    /** @param {number} far @param {number} side */
    const at = (far, side) => ({ x: middle.x + door.x * far + aside.x * side, y: middle.y, z: middle.z + door.z * far + aside.z * side });
    const places = [];
    for (let far = MIN_DISTANCE; far <= MAX_DISTANCE; far++) for (let side = -MAX_ASIDE; side <= MAX_ASIDE; side++) places.push({ far, side, worse: Math.abs(far - BEST_DISTANCE) + 2 * Math.abs(side) });
    places.sort((a, b) => a.worse - b.worse);
    let other;
    for (const { far, side } of places) {
        const feet = findGround(dimension, at(far, side));
        if (feet && sees(dimension, add(feet, { x: 0, y: EYES, z: 0 }), entrance)) return feet;
        other ??= feet;
    }
    const step = DOORSTEP.map((far) => add(at(far, 0), { x: 0, y: 1, z: 0 })).find((feet) => isSafe(dimension, feet));
    return step ? standing(step) : other;
}

/** @param {Player} player */
async function bring(player) {
    const overworld = world.getDimension("overworld");
    // From the Nether it counts from where a portal would lead to.
    const scale = player.dimension.id === "minecraft:nether" ? 8 : 1;
    /** @param {string} text @param {string | number} [more] */
    const say = (text, more) => {
        if (player.isValid) player.sendMessage({ translate: `commands.quality_of_life.mushroom_hut.${text}`, with: more === undefined ? [] : [String(more)] });
    };
    // On a phone this can take a few seconds.
    const looking = system.runInterval(() => {
        if (player.isValid) player.onScreenDisplay.setActionBar({ translate: "commands.quality_of_life.mushroom_hut.looking" });
    }, 30);
    try {
        const hut = await find(overworld, { x: Math.floor(player.location.x * scale), z: Math.floor(player.location.z * scale) });
        if (!hut) {
            say("not_found", RADIUS);
            return;
        }
        const { middle, door } = hut;
        const name = `${middle.x}, ${middle.y + 1}, ${middle.z}`;
        // It is remembered, but its land is perhaps not there any more.
        const entrance = { x: middle.x + 0.5 + DOOR * door.x, y: middle.y + 1 + DOOR_MIDDLE, z: middle.z + 0.5 + DOOR * door.z };
        const spot = blockAt(overworld, entrance) || await load(overworld, middle) ? findSpot(overworld, hut, entrance) : undefined;
        if (!spot) {
            say("blocked", name);
            return;
        }
        if (!player.isValid) return;
        player.teleport(spot, { dimension: overworld, facingLocation: entrance });
        player.clearVelocity();
        say("success", name);
        await system.waitTicks(20);
    } finally {
        system.clearRun(looking);
        letGo();
    }
}

system.beforeEvents.startup.subscribe(({ customCommandRegistry }) => {
    customCommandRegistry.registerCommand({
        name: "quality_of_life:mushroom_hut",
        description: "commands.quality_of_life.mushroom_hut.description",
        permissionLevel: CommandPermissionLevel.GameDirectors,
        cheatsRequired: true,
    }, ({ sourceEntity }) => {
        if (!(sourceEntity instanceof Player)) return { status: CustomCommandStatus.Failure };
        if (isBusy) return { status: CustomCommandStatus.Failure };
        isBusy = true;
        system.run(() => bring(sourceEntity).catch((error) => console.error(`mushroom hut: ${error}`)).finally(() => {
            isBusy = false;
        }));
        return { status: CustomCommandStatus.Success };
    });
});
