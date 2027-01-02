// Buildings that the game puts on new land (gen/structures.py), and the commands that bring a player to the door of the nearest one.
import { BlockVolume, CommandPermissionLevel, CustomCommandStatus, Player, system, world } from "@minecraft/server";
import { showMessage } from "./bar.js";
import { blockAt, sees } from "./places.js";
import { isSafe, isWeak, standing, topOf } from "./room.js";
import { AT_ONCE, slowly } from "./slowly.js";
import { add } from "./vectors.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{x: number, z: number}} Place */
/**
 * A kind of building. All lengths are in blocks.
 * @typedef {object} Kind
 * @property {string} name also that of its command and its texts
 * @property {string[]} biomes where it stands
 * @property {{spacing: number, separation: number, salt: bigint}} placement how the game chooses the places for it, in chunks: one in every square of so many chunks. The same numbers as in its gen file.
 * @property {Place} middle the block of its structure that everything else is counted from. Its door is straight ahead of it, to the south as long as it isn't turned.
 * @property {number} reach how far it goes from there to each side at most
 * @property {[type: string, x: number, up: number, z: number][]} marks some of its blocks, and where they are from the middle of its floor as long as it isn't turned
 * @property {number} door how far its door is from the middle
 * @property {number} sight how far above the floor players look when they arrive
 * @property {{best: number, min: number, max: number, aside: number}} arrival how far from the middle they stand then
 * @property {number[]} doorstep here one always stands well, on something that is one block higher than the floor
 */
/** What is known about a building: the middle of its floor and the way to its door. @typedef {{middle: Vector3, door: Vector3}} Building */

/** How far it looks, and how big the squares are in which it looks for the right land one after the other. */
const RADIUS = 16384, SQUARE = 2048;
/** Ticks that it waits for the land of a building. */
const PATIENCE = 400;
/** How much higher or lower than the floor of the building somebody can arrive. */
const MAX_STEP = 8;
/** Players can take blocks away or put others there, so only this part of the marks has to be there. A house of a player has some of the same blocks, but not at the same places. */
const ENOUGH = 0.5;
const EYES = 1.62;

/** What was found before, by kind and start chunk. */
const known = /** @type {Map<string, Building | undefined>} */ (new Map());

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

/** The chunk in which the building of a square of chunks starts, if the land is right. @param {Pick<Kind, "placement">} kind @param {number} x @param {number} z @param {bigint} seed */
export function startIn({ placement: { spacing, separation, salt } }, x, z, seed) {
    const chance = new Chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + seed + salt);
    const range = spacing - separation;
    return { x: x * spacing + chance.below(range), z: z * spacing + chance.below(range) };
}

/** From the corner of its start chunk a building reaches into one of four directions, and its door turns with it: to the south, west, north or east. @type {((place: Place) => Place)[]} */
export const TURNS = [({ x, z }) => ({ x, z }), ({ x, z }) => ({ x: -z, z: x }), ({ x, z }) => ({ x: -x, z: -z }), ({ x, z }) => ({ x: z, z: -x })];

/** Which of these directions it is for what starts in a chunk. @param {Place} chunk @param {bigint} seed */
export function turnIn(chunk, seed) {
    const first = new Chance(seed);
    const a = first.long(), b = first.long();
    return new Chance(BigInt.asIntN(64, BigInt(chunk.x) * a) ^ BigInt.asIntN(64, BigInt(chunk.z) * b) ^ seed).below(4);
}

/** Where the middle of the building is that starts in a chunk. @param {Kind} kind @param {Place} chunk @param {bigint} seed */
function planned({ name, middle }, chunk, seed) {
    const turn = TURNS[turnIn(chunk, seed)];
    const inside = turn(middle);
    return { key: `${name} ${chunk.x} ${chunk.z}`, x: chunk.x * 16 + inside.x, z: chunk.z * 16 + inside.z, turn, door: { y: 0, ...turn({ x: 0, z: 1 }) } };
}

/** Whether the right land is within about 64 blocks, or anywhere in a bigger square around a place, or at most so far away. @param {Pick<Kind, "biomes">} kind @param {Dimension} dimension @param {Place} place @param {number} [size] @param {number} [far] */
export function isNearLand({ biomes }, dimension, place, size = 128, far = Infinity) {
    return biomes.some((biome) => {
        const found = dimension.calculateClosestBiomeFromSeed({ x: place.x, y: 64, z: place.z }, biome, { boundingSize: { x: size, y: 128, z: size } });
        return found !== undefined && Math.hypot(found.x - place.x, found.z - place.z) <= far;
    });
}

/** All places for a building in a ring of squares around a place, the nearest first. @param {Kind} kind @param {Dimension} dimension @param {Place} from @param {number} ring */
function* placesIn(kind, dimension, from, ring) {
    const seed = BigInt(world.seed), places = [];
    for (let x = -ring; x <= ring; x++) {
        for (let z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) !== ring) continue;
            const middle = { x: from.x + x * SQUARE, z: from.z + z * SQUARE }, isThere = isNearLand(kind, dimension, middle, SQUARE);
            yield;
            if (!isThere) continue;
            const [west, east, north, south] = [middle.x - SQUARE / 2, middle.x + SQUARE / 2, middle.z - SQUARE / 2, middle.z + SQUARE / 2].map((n) => Math.floor(n / 16 / kind.placement.spacing));
            for (let a = west; a <= east; a++) {
                for (let b = north; b <= south; b++) {
                    const place = planned(kind, startIn(kind, a, b, seed), seed);
                    if (isNearLand(kind, dimension, place)) places.push(place);
                    yield;
                }
            }
        }
    }
    return places.sort((a, b) => Math.hypot(a.x - from.x, a.z - from.z) - Math.hypot(b.x - from.x, b.z - from.z));
}

/** The nearest building that was really built, or undefined. @param {Kind} kind @param {Dimension} dimension @param {Place} from */
async function find(kind, dimension, from) {
    for (let ring = 0; ring * SQUARE <= RADIUS; ring++) {
        for (const place of await slowly(placesIn(kind, dimension, from, ring), AT_ONCE)) {
            const building = known.get(place.key) ?? await visit(kind, dimension, place);
            if (building) return building;
        }
    }
    return undefined;
}

/** Loads the land there and looks whether the building was built. Land that was there before there were any has none. @param {Kind} kind @param {Dimension} dimension @param {ReturnType<typeof planned>} place @returns {Promise<Building | undefined>} */
async function visit(kind, dimension, place) {
    if (known.has(place.key)) return undefined;
    if (!await load(kind, dimension, place)) return undefined;
    const y = findFloor(kind, dimension, place);
    const building = y === undefined ? undefined : { middle: { x: place.x, y, z: place.z }, door: place.door };
    known.set(place.key, building);
    return building;
}

/** How high the floor of the building is, or undefined if it isn't there. @param {Kind} kind @param {Dimension} dimension @param {ReturnType<typeof planned>} place */
function findFloor({ marks }, dimension, { x, z, turn }) {
    /** How many of the marks fit to a floor of this height. @type {Map<number, number>} */
    const floors = new Map();
    for (const [type, ...mark] of marks) {
        const [across, up, ahead] = mark, from = turn({ x: across, z: ahead });
        const column = new BlockVolume({ x: x + from.x, y: 40, z: z + from.z }, { x: x + from.x, y: 220, z: z + from.z });
        for (const found of dimension.getBlocks(column, { includeTypes: [type] }, true).getBlockLocationIterator()) floors.set(found.y - up, (floors.get(found.y - up) ?? 0) + 1);
    }
    return [...floors].find(([, count]) => count >= marks.length * ENOUGH)?.[0];
}

/** @param {Kind} kind */
const areaOf = ({ name }) => `quality_of_life_${name}`;

/** Keeps the land around a building loaded, until another one is asked for or it is let go. @param {Kind} kind @param {Dimension} dimension @param {Place} place */
async function load(kind, dimension, place) {
    const areas = world.tickingAreaManager;
    letGo(kind);
    const far = kind.reach + kind.arrival.max;
    const area = { dimension, from: { x: place.x - far, y: 0, z: place.z - far }, to: { x: place.x + far, y: 0, z: place.z + far } };
    // Caves and mazes that grow need land too
    for (let i = 0; !areas.hasCapacity(area); i += 5) {
        if (i >= PATIENCE) return false;
        await system.waitTicks(5);
    }
    await areas.createTickingArea(areaOf(kind), area);
    for (let i = 0; i < PATIENCE; i += 5) {
        if ([-far, 0, far].every((x) => [-far, 0, far].every((z) => dimension.isChunkLoaded({ x: place.x + x, y: 64, z: place.z + z })))) return true;
        await system.waitTicks(5);
    }
    return false;
}

/** @param {Kind} kind */
function letGo(kind) {
    if (world.tickingAreaManager.hasTickingArea(areaOf(kind))) world.tickingAreaManager.removeTickingArea(areaOf(kind));
}

/** Where a player stands on the ground at this place. Not on top of huge mushrooms or trees, and not in a cave. @param {Dimension} dimension @param {Vector3} place */
export function findGround(dimension, place) {
    let ground = dimension.getTopmostBlock({ x: place.x, z: place.z });
    while (ground && ground.y >= place.y - MAX_STEP && (ground.isAir || isWeak(ground.typeId) || ground.typeId.endsWith("_log") || !ground.isLiquid && !topOf(dimension, ground.location))) ground = ground.below();
    if (!ground || Math.abs(ground.location.y - place.y) > MAX_STEP) return undefined;
    const feet = add(ground.location, { x: 0, y: 1, z: 0 });
    return isSafe(dimension, feet) ? standing(feet) : undefined;
}

/** Preferably on the ground a few blocks in front of the building, where one sees its door. Or else on its doorstep, or wherever one can stand. @param {Kind} kind @param {Dimension} dimension @param {Building} building @param {Vector3} entrance */
function findSpot({ arrival: { best, min, max, aside }, doorstep }, dimension, { middle, door }, entrance) {
    const across = { x: -door.z, y: 0, z: door.x };
    /** @param {number} far @param {number} side */
    const at = (far, side) => ({ x: middle.x + door.x * far + across.x * side, y: middle.y, z: middle.z + door.z * far + across.z * side });
    const places = [];
    for (let far = min; far <= max; far++) for (let side = -aside; side <= aside; side++) places.push({ far, side, worse: Math.abs(far - best) + 2 * Math.abs(side) });
    places.sort((a, b) => a.worse - b.worse);
    let other;
    for (const { far, side } of places) {
        const feet = findGround(dimension, at(far, side));
        if (feet && sees(dimension, add(feet, { x: 0, y: EYES, z: 0 }), entrance)) return feet;
        other ??= feet;
    }
    const step = doorstep.map((far) => add(at(far, 0), { x: 0, y: 1, z: 0 })).find((feet) => isSafe(dimension, feet));
    return step ? standing(step) : other;
}

/** @param {Kind} kind @param {Player} player @param {Promise<void>} others those who asked earlier */
async function bring(kind, player, others) {
    const overworld = world.getDimension("overworld"), texts = `commands.quality_of_life.${kind.name}`;
    /** @param {string} text @param {string | number} [more] */
    const say = (text, more) => {
        if (player.isValid) player.sendMessage({ translate: `${texts}.${text}`, with: more === undefined ? [] : [String(more)] });
    };
    // On a phone this can take a few seconds.
    const looking = system.runInterval(() => {
        if (player.isValid) showMessage(player, { translate: `${texts}.looking` });
    }, 30);
    try {
        await others;
        if (!player.isValid) return;
        // From the Nether it counts from where a portal would lead to.
        const scale = player.dimension.id === "minecraft:nether" ? 8 : 1;
        const building = await find(kind, overworld, { x: Math.floor(player.location.x * scale), z: Math.floor(player.location.z * scale) });
        if (!building) {
            say("not_found", RADIUS);
            return;
        }
        const { middle, door } = building;
        const name = `${middle.x}, ${middle.y + 1}, ${middle.z}`;
        // It is remembered, but its land is perhaps not there any more.
        const entrance = { x: middle.x + 0.5 + kind.door * door.x, y: middle.y + 1 + kind.sight, z: middle.z + 0.5 + kind.door * door.z };
        const spot = blockAt(overworld, entrance) || await load(kind, overworld, middle) ? findSpot(kind, overworld, building, entrance) : undefined;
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
        letGo(kind);
    }
}

/** Adds the command that brings a player with cheats to the nearest building of a kind. @param {Kind} kind */
export const addCommand = (kind) => addWay(kind.name, (player, others) => bring(kind, player, others));

/** Adds a command that brings a player with cheats to something. @param {string} name @param {(player: Player, others: Promise<void>) => Promise<void>} bringThere with those who asked earlier */
export function addWay(name, bringThere) {
    /** Who is waiting for it. Only one place can be looked at at a time, so they are brought there one after the other. */
    const waiting = new Set();
    let last = Promise.resolve();
    system.beforeEvents.startup.subscribe(({ customCommandRegistry }) => {
        customCommandRegistry.registerCommand({
            name: `quality_of_life:${name}`,
            description: `commands.quality_of_life.${name}.description`,
            permissionLevel: CommandPermissionLevel.GameDirectors,
            cheatsRequired: true,
        }, ({ sourceEntity }) => {
            // Those who are waiting can read above the hotbar that it is being looked for
            if (!(sourceEntity instanceof Player) || waiting.has(sourceEntity.id)) return { status: CustomCommandStatus.Failure };
            const { id } = sourceEntity;
            waiting.add(id);
            system.run(() => {
                last = bringThere(sourceEntity, last).catch((error) => console.error(`${name}: ${error}`)).finally(() => waiting.delete(id));
            });
            return { status: CustomCommandStatus.Success };
        });
    });
}
