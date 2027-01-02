// The Colory in caves that the tests make themselves: how it is built, who lives in it, and what happens when somebody opens it. Real caves are in colorylands.js.
import { BlockVolume, Difficulty, Direction, EntityDamageCause, GameMode, system, world } from "@minecraft/server";
import { ask, guestsOf, inspect, isJock, overworld } from "./colorytools.js";
import { ask as askGremlins } from "./gremlintools.js";
import { CLOSING, restartTest, test } from "./harness.js";

const SEED = "quality_of_life:colory_seed";
const AWAY = [[0, 1], [-1, 0], [0, -1], [1, 0]];
/** The marked land goes so far to each side of its middle. */
const HALF = 48;

/** The middle of the marked land. */
const placeOf = (t) => ({ x: t.origin.x - 8 + (t.aside ?? 0), z: t.origin.z - 8 });
/** Waits until all of the marked land is there, or none of it. */
async function land(t, isThere) {
    const { x, z } = placeOf(t), all = [-48, -32, -16, 0, 16, 32];
    await t.until(() => all.every((dx) => all.every((dz) => t.dimension.isChunkLoaded({ x: x + dx, y: 0, z: z + dz }) === isThere)), 1200, `the land is ${isThere ? "" : "not "}loaded`);
    await t.wait(5);
}
async function keep(t, half = HALF) {
    const { x, z } = placeOf(t);
    // The name is only free again a little after it was let go
    await t.wait(5);
    t.ok(t.dimension.runCommand(`tickingarea add ${x - half} 0 ${z - half} ${x + half - 1} 0 ${z + half - 1} ${t.area} true`).successCount, "the land can't be kept");
}
const letGo = (t) => t.dimension.runCommand(`tickingarea remove ${t.area}`);

/** Where a test has its cave. The add-on has places of its own in this land, and would use up the hidden blocks where one of them overlaps with it. */
async function freeLand(t) {
    const start = { x: t.origin.x, z: 1400 + 704 * (t.index % 3) }, { places } = await ask(t, "places", { from: start, far: 700 });
    const found = [0, 16, -16, 32, -32, 48, -48, 64, -64].flatMap((dx) => Array.from({ length: 20 }, (_, n) => ({ x: start.x + dx, z: start.z + 16 * n })))
        .find(({ x, z }) => places.every(([a, c]) => Math.abs(a - x + 8 - t.aside) >= 2 * HALF || Math.abs(c - z + 8) >= 2 * HALF));
    t.ok(found, "there is no free land");
    return found;
}

/** A block of rock with a big cave in it. Its floor is at y 0 of the test. The test moves there, because Colories are never near to each other. @param {any} t @param {{floor?: number, half?: number, rock?: string, isMarked?: (x?: number, z?: number) => boolean, aside?: number}} [options]
 * half: how wide it is to each side. aside: how far the marked land is moved to the side */
async function cave(t, { floor = 20, half = 20, aside = 0, rock = floor < 0 ? "minecraft:deepslate" : "minecraft:stone", isMarked = () => true } = {}) {
    letGo(t);
    t.aside = aside;
    t.origin = { ...await freeLand(t), y: floor };
    await keep(t, HALF + Math.abs(aside));
    await land(t, true);
    for (let x = -56; x < 40; x += 32) for (let z = -56; z < 40; z += 32) {
        t.fill(x, -9, z, x + 31, 22, z + 31, rock);
        await t.wait(1);
    }
    t.fill(-half, 0, 0, half, 9, 34, "minecraft:air");
    // Walls that are not quite straight
    for (let x = -half; x <= half; x++) for (let y = 0; y < 10; y++) if ((x * 7 + y * 13 + x * y * 5) % 4 === 0) {
        t.set(x, y, 0, rock);
        t.set(x, y, 34, rock);
    }
    const { x, z } = placeOf(t);
    for (let a = x - HALF + 8; a < x + HALF; a += 16) for (let c = z - HALF + 8; c < z + HALF; c += 16) if (isMarked(a - x, c - z)) t.dimension.getBlock({ x: a, y: -64, z: c }).setType(SEED);
    t.cleanup.push(() => {
        for (let x = -56; x < 40; x += 32) for (let z = -56; z < 40; z += 32) t.fill(x, -9, z, x + 31, 22, z + 31, "minecraft:air");
    });
}

const visited = async (t) => (await ask(t, "visit", { place: placeOf(t) })).dome;
const known = async (t) => (await ask(t, "recall", { place: placeOf(t) })).dome;
const seedsLeft = (t) => {
    const { x, z } = placeOf(t);
    return t.dimension.getBlocks(new BlockVolume({ x: x - HALF, y: -64, z: z - HALF }, { x: x + HALF - 1, y: -64, z: z + HALF - 1 }), { includeTypes: [SEED] }, true).getCapacity();
};
const basalt = (t) => t.count(-56, -9, -56, 39, 22, 39, "minecraft:smooth_basalt");

/** A dome in a cave of its own. */
async function colory(t, options) {
    await cave(t, options);
    const dome = await visited(t);
    t.ok(dome, "there is no dome");
    const found = inspect(dome);
    t.equal(found.wrong.join("; "), "", "what is wrong with it");
    return { dome, found };
}
/** A place seen from a dome: so far to the side, up, and ahead into the cave. */
function seenFrom({ at, turn }, x, y, z) {
    const [aheadX, aheadZ] = AWAY[turn];
    return { x: at.x + x * aheadZ + z * aheadX, y: at.y + y, z: at.z - x * aheadX + z * aheadZ };
}
const middle = ({ x, y, z }) => ({ x: x + 0.5, y, z: z + 0.5 });
/** Somebody who stands there. */
function playerAt(t, place, mode) {
    const { x, y, z } = t.relative(place);
    return t.player(x, y, z, { mode });
}
/** The front of the wall in the middle: how far ahead it is at this height. The back is as many blocks behind. */
function frontOf(dome, found, x = 0, y = 1, side = 1) {
    const all = new Set(found.cells.wall.map((place) => place.join()));
    for (let z = 7; z > 0; z--) {
        const place = seenFrom(dome, x, y, z * side);
        if (all.has([place.x, place.y, place.z].join())) return z * side;
    }
    throw new Error("there is no wall");
}
/** Whether nothing is between two places. */
function isFree(from, to) {
    const way = { x: to.x - from.x, y: to.y - from.y, z: to.z - from.z }, far = Math.hypot(way.x, way.y, way.z);
    const hit = overworld().getBlockFromRay(from, way, { maxDistance: 100, includePassableBlocks: false });
    return !hit || Math.hypot(...["x", "y", "z"].map((axis) => hit.block[axis] + hit.faceLocation[axis] - from[axis])) > far - 0.01;
}
/** How many blocks of a dome one sees from there. */
const visibleFrom = (eyes, found) => found.cells.wall.filter(([x, y, z]) => {
    const block = { x: x + 0.5, y: y + 0.5, z: z + 0.5 }, hit = overworld().getBlockFromRay(eyes, { x: block.x - eyes.x, y: block.y - eyes.y, z: block.z - eyes.z }, { maxDistance: 200, includePassableBlocks: false });
    return hit?.block.x === x && hit.block.y === y && hit.block.z === z;
}).length;
/** Makes a hole into the front of a dome, 2 wide and 3 high. */
function openFront(t, dome, found) {
    for (let x = 0; x < 2; x++) for (let y = 0; y < 3; y++) for (let far = 4; far < 7; far++) {
        const place = seenFrom(dome, x, y, far);
        if (found.cells.wall.some((other) => other.join() === [place.x, place.y, place.z].join())) t.dimension.getBlock(place).setType("minecraft:air");
    }
}
const jockIn = (dome, far = 40) => overworld().getEntities({ type: "quality_of_life:ore_jock", location: dome.at, maxDistance: far })[0];
const names = (guests) => guests.map(({ typeId }) => typeId.replace("quality_of_life:", "")).sort().join();

for (const n of [1, 2, 3, 4, 5, 6]) test(`fight ${n}`, async (t) => {
    const { dome, found } = await colory(t), jock = jockIn(dome), other = t.dimension.spawnEntity(/** @type {any} */ ("quality_of_life:ore_jock"), t.at(16.5, 0, 20.5));
    // So far apart that each of them only knows its own
    const fights = [{ jock, x: -16 }, { jock: other, x: 16 }].map(({ jock, x }) => ({ jock, x, player: t.player(x, 0, 24), hits: 0 }));
    openFront(t, dome, found);
    jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: fights[0].player });
    await t.wait(10);
    jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: fights[0].player });
    jock.teleport(t.at(-15.5, 0, 20.5));
    await t.until(() => fights.every(({ jock, player }) => jock.target?.id === player.id), 400, "both are after somebody");
    const count = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity } }) => {
        for (const fight of fights) if (hurtEntity.id === fight.player.id && damagingEntity?.id === fight.jock.id) fight.hits++;
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(count));
    let lost = 0;
    const way = [[], []];
    t.log("gremlins", guestsOf(dome).filter((one) => !isJock(one)).map((one) => t.relative(one.location)).map(({ x, y, z }) => [x, y, z].map(Math.round)));
    for (let n = 0; n < 400; n++) {
        for (const { jock, player, x } of fights) {
            player.getComponent("minecraft:health").resetToMaxValue();
            if (n % 10 === 9) {
                const { x: a, y: b, z: c } = t.relative(jock.location), eye = t.relative(player.location);
                way[x < 0 ? 0 : 1].push([a - eye.x, b - eye.y, c - eye.z, fights[x < 0 ? 0 : 1].hits, jock.getEffect("slowness")?.duration ?? 0].map((v) => Math.round(v * 10) / 10).join(" "));
            }
            if (n % 10) continue;
            player.teleport(t.at(x + 0.5, 0, 24.5));
            jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        }
        if (!jock.target) lost++;
        await t.wait(1);
    }
    const [ours, usual] = fights.map(({ hits }) => hits);
    t.log("hits in 20 seconds", ours, "and", usual, "by an ordinary one; without a target for", lost, "ticks");
    for (const one of way) t.log("way", one.join(" | "));
    t.log("gremlins then", guestsOf(dome).filter((one) => !isJock(one)).map((one) => t.relative(one.location)).map(({ x, y, z }) => [x, y, z].map(Math.round)));
    t.ok(usual > 8 && ours >= usual * 0.75, `it only hit ${ours} times, an ordinary one ${usual} times`);
    t.ok(lost < 20, `it had nobody to fight for ${lost} ticks`);
}, { ticks: 4000 });

