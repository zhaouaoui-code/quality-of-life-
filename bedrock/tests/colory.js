// The Colory in caves that the tests make themselves: how it is built, who lives in it, and what happens when somebody opens it. Real caves are in colorylands.js.
import { BlockVolume, Difficulty, Direction, EntityDamageCause, GameMode, system, world } from "@minecraft/server";
import { ask, guestsOf, inspect, isJock, overworld } from "./colorytools.js";
import { ask as askGremlins } from "./gremlintools.js";
import { CLOSING, restartTest, test } from "./harness.js";

const SEED = "quality_of_life:colory_seed";
const AWAY = [[0, 1], [-1, 0], [0, -1], [1, 0]];
/** The marked land goes so far to each side of its middle. */
const HALF = 48;

const placeOf = (t) => ({ x: t.origin.x - 8, z: t.origin.z - 8 });
/** Waits until all of the marked land is there, or none of it. */
async function land(t, isThere) {
    const { x, z } = placeOf(t), all = [-48, -32, -16, 0, 16, 32];
    await t.until(() => all.every((dx) => all.every((dz) => t.dimension.isChunkLoaded({ x: x + dx, y: 0, z: z + dz }) === isThere)), 1200, `the land is ${isThere ? "" : "not "}loaded`);
    await t.wait(5);
}
async function keep(t) {
    const { x, z } = placeOf(t);
    // The name is only free again a little after it was let go
    await t.wait(5);
    t.ok(t.dimension.runCommand(`tickingarea add ${x - HALF} 0 ${z - HALF} ${x + HALF - 1} 0 ${z + HALF - 1} ${t.area} true`).successCount, "the land can't be kept");
}
const letGo = (t) => t.dimension.runCommand(`tickingarea remove ${t.area}`);

/** A block of rock with a big cave in it. Its floor is at y 0 of the test. The test moves there, because Colories are never near to each other. @param {any} t @param {{floor?: number, rock?: string, isMarked?: (x?: number, z?: number) => boolean}} [options] */
async function cave(t, { floor = 20, rock = floor < 0 ? "minecraft:deepslate" : "minecraft:stone", isMarked = () => true } = {}) {
    letGo(t);
    t.origin = { x: t.origin.x, y: floor, z: 1400 + 400 * (t.index % 3) };
    await keep(t);
    await land(t, true);
    for (let x = -56; x < 40; x += 32) for (let z = -56; z < 40; z += 32) {
        t.fill(x, -9, z, x + 31, 22, z + 31, rock);
        await t.wait(1);
    }
    t.fill(-20, 0, 0, 20, 9, 34, "minecraft:air");
    // Walls that are not quite straight
    for (let x = -20; x <= 20; x++) for (let y = 0; y < 10; y++) if ((x * 7 + y * 13 + x * y * 5) % 4 === 0) {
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
const jockIn = (dome, far = 40) => overworld().getEntities({ type: "quality_of_life:ore_jock", location: dome.at, maxDistance: far })[0];
const names = (guests) => guests.map(({ typeId }) => typeId.replace("quality_of_life:", "")).sort().join();

for (let n = 0; n < 7; n++) {
test(`a hole that the jock doesn't see anybody through ${n}`, async (t) => {
    const { dome, found } = await colory(t), jock = jockIn(dome), before = names(guestsOf(dome));
    playerAt(t, seenFrom(dome, 0, 0, frontOf(dome, found, 0, 0) + 2), GameMode.Survival);
    await t.wait(20);
    // At the back, where there is rock
    t.dimension.createExplosion(middle(seenFrom(dome, 0, 2, frontOf(dome, found, 0, 2, -1))), 3, { breaksBlocks: true });
    await t.until(() => found.cells.wall.some(([x, y, z]) => t.dimension.getBlock({ x, y, z }).isAir), 20, "the blast breaks the wall");
    await t.wait(10);
    t.equal((await known(t)).state, "open", "state");
    t.equal(t.health(jock), 120, "health of the jock after the blast");
    await t.wait(300);
    t.equal((await known(t)).state, "open", "state after a while");
    t.ok(!jock.target && !jock.getEffect("slowness"), "it noticed him");
    t.equal(names(guestsOf(dome)), before, "who is inside");
    jock.applyDamage(5, { cause: EntityDamageCause.entityAttack });
    await t.wait(3);
    t.equal((await known(t)).state, "awake", "state after it was hurt");
    t.ok(t.health(jock) < 120, "it is not hurt");
}, { ticks: 3000 });

test(`no Colory beside water and lava ${n}`, async (t) => {
    await cave(t);
    t.fill(-20, 0, 1, 20, 0, 33, "minecraft:water");
    t.equal(await visited(t), null, "what becomes of it");
    t.equal(basalt(t), 0, "smooth basalt");
}, { ticks: 2400 });

test(`a Colory that only fits into a part of the marked land ${n}`, async (t) => {
    // The other half is older than the add-on
    await cave(t, { isMarked: (x) => x < 0 });
    const dome = await visited(t);
    t.log(dome ? t.relative(dome.at) : dome);
    if (!dome) return;
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    for (const [x] of inspect(dome).cells.wall) t.ok(x < placeOf(t).x, "a block of it is in old land");
}, { ticks: 2400 });

test(`two come to the same Colory ${n}`, async (t) => {
    await cave(t);
    const [a, b] = await Promise.all([visited(t), visited(t)]), again = await visited(t);
    t.ok(a && JSON.stringify(a) === JSON.stringify(b) && JSON.stringify(a) === JSON.stringify(again), "they found different ones");
    const found = inspect(a);
    t.equal(found.wrong.join("; "), "", "what is wrong");
    t.equal(basalt(t), [...found.cells.wall, ...found.cells.floor].filter(([x, y, z]) => t.dimension.getBlock({ x, y, z }).typeId === "minecraft:smooth_basalt").length, "smooth basalt in the whole cave");
    t.equal(t.entities("quality_of_life:ore_jock").length, 1, "jocks");
}, { ticks: 3000 });

test(`nobody sees a Colory appear ${n}`, async (t) => {
    await cave(t);
    const player = t.player(0, 0, 17, { mode: GameMode.Creative });
    await t.wait(10);
    t.equal(await visited(t), undefined, "what becomes of it while somebody is there");
    t.equal(basalt(t), 0, "smooth basalt");
    t.ok(seedsLeft(t) === 36, "the hidden blocks are gone");
    player.teleport(t.at(0, 60, 17));
    await t.wait(5);
    const left = system.currentTick, dome = await visited(t);
    if (!dome) t.log(`PROBE ${JSON.stringify(placeOf(t))} ${dome === null ? "null" : "undefined"}`, system.currentTick - left, player.location, t.dimension.getEntities({ location: t.at(0, 5, 17), maxDistance: 60 }).map((one) => [one.typeId, one.location]));
    t.ok(dome, "there is none after he left");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
}, { ticks: 3000 });

test(`everybody is still in a Colory after its land was not loaded ${n}`, async (t) => {
    const { dome } = await colory(t), before = guestsOf(dome).map(({ id }) => id).sort().join();
    for (let n = 0; n < 2; n++) {
        letGo(t);
        await land(t, false);
        await t.wait(200);
        await keep(t);
        await land(t, true);
        await t.wait(40);
        t.equal(guestsOf(dome).map(({ id }) => id).sort().join(), before, "who is inside");
        t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    }
}, { ticks: 4000 });

test(`those in a Colory never vanish, and nobody else does not ${n}`, async (t) => {
    const { dome } = await colory(t), before = names(guestsOf(dome)), jock = jockIn(dome);
    // One like those that come by themselves, in a cell of glass at the other end
    const [x, z] = [-15, 20];
    t.fill(x - 2, 0, z - 2, x + 2, 4, z + 2, "minecraft:glass");
    t.fill(x - 1, 0, z - 1, x + 1, 3, z + 1, "minecraft:air");
    const other = t.dimension.spawnEntity(/** @type {any} */ ("quality_of_life:ore_jock"), t.at(x + 0.5, 0, z + 0.5), { initialPersistence: false });
    const player = t.player(0, 80, 0, { mode: GameMode.Creative });
    player.teleport(t.at(-45, 80, -45));
    for (let n = 0; n < 60 && other.isValid; n++) await t.wait(50);
    t.log("the other one is", other.isValid ? "still there" : "gone");
    player.teleport(t.at(0, 180, 0));
    await t.until(() => !other.isValid, 2400, "the other one vanishes");
    await t.wait(1200);
    t.ok(jock.isValid, "the jock is gone");
    t.equal(names(guestsOf(dome)), before, "who is inside");
}, { ticks: 8000 });

}
