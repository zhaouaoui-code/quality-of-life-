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

/** Where a test has its cave. The add-on has places of its own in this land, and would use up the hidden blocks where one of them overlaps with it. */
async function freeLand(t) {
    const x = t.origin.x, z = 1400 + 600 * (t.index % 3), { places } = await ask(t, "places", { from: { x, z }, far: 600 });
    const found = Array.from({ length: 20 }, (_, n) => z + 16 * n).find((z) => places.every(([a, c]) => Math.abs(a - x + 8) >= 2 * HALF || Math.abs(c - z + 8) >= 2 * HALF));
    t.ok(found, "there is no free land");
    return { x, z: found };
}

/** A block of rock with a big cave in it. Its floor is at y 0 of the test. The test moves there, because Colories are never near to each other. @param {any} t @param {{floor?: number, rock?: string, isMarked?: (x?: number, z?: number) => boolean}} [options] */
async function cave(t, { floor = 20, rock = floor < 0 ? "minecraft:deepslate" : "minecraft:stone", isMarked = () => true } = {}) {
    letGo(t);
    t.origin = { ...await freeLand(t), y: floor };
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

for (const [floor, rock] of [[20], [-20], [-2], [10, "quality_of_life:ferrite"]]) test(`a Colory in a cave at ${floor}${rock ? ` of ${rock}` : ""}`, async (t) => {
    const { dome, found } = await colory(t, { floor, rock });
    t.log(dome, { ...found, cells: undefined });
    t.equal(seedsLeft(t), 0, "hidden blocks that are left");
    t.equal(dome.state, "closed", "state");
    t.ok(found.lichen >= 3 && found.lichen <= 7, `${found.lichen} glow lichens`);
    const floorCells = found.cells.hollow.filter(([, y]) => y === dome.at.y);
    // Light takes a moment to get everywhere
    await t.until(() => floorCells.every(([x, y, z]) => t.dimension.getLightLevel({ x, y, z }) > 0), 40, "there is some light in every corner");
    await t.wait(100);
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong after a while");
}, { ticks: 2400 });

test("nobody gets through the wall of a closed Colory", async (t) => {
    const { dome, found } = await colory(t), guests = guestsOf(dome), jock = guests.find(isJock), before = names(guests);
    const player = playerAt(t, seenFrom(dome, 0, 0, frontOf(dome, found, 0, 0) + 1), GameMode.Survival);
    await t.wait(20);
    for (let n = 0; n < 12; n++) {
        for (const guest of guests) {
            guest.applyDamage(15, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
            guest.applyDamage(15, { cause: EntityDamageCause.magic });
        }
        t.dimension.createExplosion(middle(seenFrom(dome, 0, 1, 9)), 2, { breaksBlocks: false });
        await t.wait(50);
        t.ok(!jock.target, "the jock is after somebody");
        player.getComponent("minecraft:health").resetToMaxValue();
    }
    t.equal(names(guestsOf(dome)), before, "who is inside");
    t.equal(t.health(jock), 120, "health of the jock");
    for (const guest of guests) t.equal(t.health(guest), guest.getComponent("minecraft:health").effectiveMax, `health of ${guest.typeId}`);
    t.equal((await known(t)).state, "closed", "state");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
}, { ticks: 2400 });

test("somebody opens a Colory", async (t) => {
    const { dome, found } = await colory(t), jock = jockIn(dome), z = frontOf(dome, found, 0, 1), player = playerAt(t, seenFrom(dome, 0, 0, z + 1), GameMode.Survival);
    await t.wait(20);
    t.hold(player, "minecraft:netherite_pickaxe");
    player.breakBlock(seenFrom(dome, 0, 1, z), Direction.Up);
    await t.until(() => t.dimension.getBlock(seenFrom(dome, 0, 1, z)).isAir, 200, "the block breaks");
    const broken = system.currentTick;
    for (let x = 0; x < 2; x++) for (let y = 0; y < 3; y++) for (let far = 4; far < 7; far++) {
        const place = seenFrom(dome, x, y, far);
        if (found.cells.wall.some((other) => other.join() === [place.x, place.y, place.z].join())) t.dimension.getBlock(place).setType("minecraft:air");
    }
    await t.until(() => jock.getEffect("slowness"), 400, "the jock roars");
    const roared = system.currentTick;
    t.ok(!jock.target, "it is after him while it roars");
    const yaw = Math.atan2(jock.location.x - player.location.x, player.location.z - jock.location.z) * 180 / Math.PI;
    t.log("roars", roared - broken, "ticks after the first block broke, looks aside by", ((jock.getRotation().y - yaw) % 360 + 540) % 360 - 180);
    await t.until(() => jock.target?.id === player.id, 200, "it comes");
    const came = system.currentTick - roared;
    t.log("comes after", came, "ticks");
    t.ok(came >= 18 && came <= 50, `it comes ${came} ticks after it roared`);
    t.equal((await known(t)).state, "awake", "state");
    const health = t.health(jock);
    jock.applyDamage(10, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    await t.wait(2);
    t.ok(t.health(jock) < health, "it is not hurt");
    await t.until(() => t.health(player) < 20, 300, "it hits him");
    t.log("hit after", system.currentTick - roared, "ticks, health", t.health(player));
    t.near(20 - t.health(player), 6, 0.1, "how much a hit hurts");
    // Away from the hole, so that it has to come out
    player.addEffect("resistance", 2000, { amplifier: 4 });
    player.teleport(middle(seenFrom(dome, 3, 0, 14)));
    await t.until(() => jock.isValid && Math.hypot(jock.location.x - dome.at.x - 0.5, jock.location.z - dome.at.z - 0.5) > 7.5, 600, "it comes out");
    const gremlins = guestsOf(dome).filter((guest) => !isJock(guest));
    for (const gremlin of gremlins) {
        const before = t.health(gremlin);
        gremlin.applyDamage(2, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        await t.wait(2);
        t.ok(!gremlin.isValid || t.health(gremlin) < before, `${gremlin.typeId} is not hurt`);
    }
}, { ticks: 4000 });

test("a hole that the jock doesn't see anybody through", async (t) => {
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

test("no Colory in old land, and none where somebody has built", async (t) => {
    await cave(t, { isMarked: () => false });
    t.equal(await visited(t), null, "what becomes of land without hidden blocks");
    t.equal(basalt(t), 0, "smooth basalt");
}, { ticks: 2400 });

test("no Colory where somebody has built", async (t) => {
    await cave(t);
    for (let x = -18; x <= 18; x += 6) for (let z = 2; z <= 32; z += 6) t.set(x, 0, z, "minecraft:oak_planks");
    t.equal(await visited(t), null, "what becomes of it");
    t.equal(basalt(t), 0, "smooth basalt");
    t.equal(seedsLeft(t), 0, "hidden blocks that are left");
}, { ticks: 2400 });

test("the light of gremlins in a cave keeps no Colory away", async (t) => {
    await cave(t);
    // It goes out by itself where nobody shines
    const clock = system.runInterval(() => {
        for (let x = -18; x <= 18; x += 6) for (let z = 2; z <= 32; z += 6) if (t.block(x, 0, z)?.isAir) t.set(x, 0, z, "quality_of_life:gremlin_glow");
    });
    t.cleanup.push(() => system.clearRun(clock));
    const dome = await visited(t);
    system.clearRun(clock);
    t.ok(dome, "there is no dome");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong with it");
}, { ticks: 2400 });

test("no Colory behind pillars", async (t) => {
    await cave(t);
    for (let x = -18; x <= 18; x += 4) for (let z = 3; z <= 31; z += 4) t.fill(x, 0, z, x, 9, z, "minecraft:stone");
    t.equal(await visited(t), null, "what becomes of it");
    t.equal(basalt(t), 0, "smooth basalt");
}, { ticks: 2400 });

test("no Colory beside water and lava", async (t) => {
    await cave(t);
    t.fill(-20, 0, 1, 20, 0, 33, "minecraft:water");
    t.equal(await visited(t), null, "what becomes of it");
    t.equal(basalt(t), 0, "smooth basalt");
}, { ticks: 2400 });

test("a Colory that only fits into a part of the marked land", async (t) => {
    // The other half is older than the add-on
    await cave(t, { isMarked: (x) => x < 0 });
    const dome = await visited(t);
    t.log(dome ? t.relative(dome.at) : dome);
    if (!dome) return;
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    for (const [x] of inspect(dome).cells.wall) t.ok(x < placeOf(t).x, "a block of it is in old land");
}, { ticks: 2400 });

test("two come to the same Colory", async (t) => {
    await cave(t);
    const [a, b] = await Promise.all([visited(t), visited(t)]), again = await visited(t);
    t.ok(a && JSON.stringify(a) === JSON.stringify(b) && JSON.stringify(a) === JSON.stringify(again), "they found different ones");
    const found = inspect(a);
    t.equal(found.wrong.join("; "), "", "what is wrong");
    t.equal(basalt(t), [...found.cells.wall, ...found.cells.floor].filter(([x, y, z]) => t.dimension.getBlock({ x, y, z }).typeId === "minecraft:smooth_basalt").length, "smooth basalt in the whole cave");
    t.equal(t.entities("quality_of_life:ore_jock").length, 1, "jocks");
}, { ticks: 3000 });

test("nobody sees a Colory appear", async (t) => {
    await cave(t);
    const player = t.player(0, 0, 17, { mode: GameMode.Creative });
    await t.wait(10);
    t.equal(await visited(t), undefined, "what becomes of it while somebody is there");
    t.equal(basalt(t), 0, "smooth basalt");
    t.ok(seedsLeft(t) === 36, "the hidden blocks are gone");
    player.teleport(t.at(0, 60, 17));
    await t.wait(5);
    const dome = await visited(t);
    t.ok(dome, "there is none after he left");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
}, { ticks: 3000 });

test("everybody is still in a Colory after its land was not loaded", async (t) => {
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

test("those in a Colory never vanish, and nobody else does not", async (t) => {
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

test("no jock in a peaceful world", async (t) => {
    world.setDifficulty(Difficulty.Peaceful);
    try {
        await cave(t);
        const dome = await visited(t);
        t.ok(dome, "there is no dome");
        await t.wait(60);
        const guests = guestsOf(dome);
        t.log(names(guests));
        t.ok(guests.length === 3 && !guests.some(isJock), names(guests));
        t.equal(inspect(dome).wrong.filter((text) => !text.startsWith("the guests")).join("; "), "", "what is wrong");
    } finally {
        world.setDifficulty(Difficulty.Normal);
    }
}, { ticks: 3000, alone: true });

test("gremlins still come to a cave with a Colory, but not into it", async (t) => {
    const { dome } = await colory(t), before = names(guestsOf(dome));
    playerAt(t, t.at(0, 0, 17), GameMode.Creative);
    await t.wait(20);
    const at = t.at(0, 2, 17), { made } = await askGremlins(t, "near", { at, times: 14, patience: 4000 });
    t.log("came", made.map(({ type, at }) => [type.slice(16), Math.round(at.x - dome.at.x), Math.round(at.y - dome.at.y), Math.round(at.z - dome.at.z)]));
    t.equal(made.length, 8, "how many came besides the three inside");
    t.equal(names(guestsOf(dome)), before, "who is inside");
}, { ticks: 6000, alone: true });

test("monsters come into the cave, but not into the Colory", async (t) => {
    const { dome, found } = await colory(t), before = names(guestsOf(dome)), place = t.relative(seenFrom(dome, 0, 0, 30)), jock = jockIn(dome), hollow = new Set(found.cells.hollow.map((cell) => cell.join()));
    const player = t.player(0, 0, 17, { mode: GameMode.Creative });
    player.teleport(t.at(Math.max(-19, Math.min(19, place.x)) + 0.5, 0, Math.max(2, Math.min(32, place.z)) + 0.5));
    const came = new Set(), inside = new Set();
    world.gameRules.doMobSpawning = true;
    try {
        for (let n = 0; n < 300; n++) {
            await t.wait(20);
            // Some lean on the wall from outside
            const guests = guestsOf(dome).filter(({ location: { x, y, z } }) => hollow.has([Math.floor(x), Math.floor(y + 0.1), Math.floor(z)].join()));
            for (const mob of t.dimension.getEntities({ families: ["mob"], location: t.at(0, 4, 17), maxDistance: 26 })) if (!guests.some(({ id }) => id === mob.id)) came.add(mob.id);
            if (names(guests) !== before) inside.add(names(guests));
        }
    } finally {
        world.gameRules.doMobSpawning = false;
    }
    t.log("came into the cave", came.size);
    t.ok(came.size > 5, `only ${came.size} came into the cave`);
    t.equal([...inside].join(" / "), "", "who else was inside");
    t.ok(jock.isValid && t.health(jock) === 120, "the jock");
}, { ticks: 8000, alone: true });

restartTest("a Colory after the world was closed", async (t) => {
    const { dome, found } = await colory(t);
    await t.together();
    await t.wait(CLOSING);
    return { dome, wall: found.cells.wall.map((place) => [place, t.dimension.getBlock({ x: place[0], y: place[1], z: place[2] }).typeId]), guests: names(guestsOf(dome)), origin: t.origin };
}, async (t, { dome, wall, guests, origin }) => {
    t.origin = origin;
    await land(t, true);
    await t.wait(40);
    t.equal(names(guestsOf(dome)), guests, "who is inside");
    t.equal(JSON.stringify(await visited(t)), JSON.stringify(dome), "what is known about it");
    t.ok(wall.every(([[x, y, z], type]) => t.dimension.getBlock({ x, y, z }).typeId === type), "another wall");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    const jock = jockIn(dome);
    jock.applyDamage(20, { cause: EntityDamageCause.magic });
    t.equal(t.health(jock), 120, "health of the jock");
    const [aheadX, aheadZ] = AWAY[dome.turn];
    for (const [[x, y, z]] of wall) if ((x - dome.at.x) * aheadX + (z - dome.at.z) * aheadZ > 2) t.dimension.getBlock({ x, y, z }).setType("minecraft:air");
    const player = playerAt(t, dome.feet, GameMode.Survival);
    await t.until(() => jock.target?.id === player.id || t.health(player) < 20, 600, "it still wakes up");
}, { ticks: 4000 });

restartTest("the world is closed while a Colory is built", async (t) => {
    await cave(t);
    await t.together();
    await t.wait(CLOSING - 30);
    visited(t).catch(() => undefined);
    return { origin: t.origin };
}, async (t, { origin }) => {
    t.origin = origin;
    await land(t, true);
    t.log("when the world is open again", await known(t) ? "it is there" : "it is not there", seedsLeft(t), "hidden blocks", basalt(t), "smooth basalt");
    const dome = await visited(t);
    t.ok(dome, "there is none");
    await t.wait(40);
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    t.equal(t.entities("quality_of_life:ore_jock").length, 1, "jocks");
}, { ticks: 4000 });
