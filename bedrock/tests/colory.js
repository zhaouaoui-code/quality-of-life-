// The Colory in caves that the tests make themselves: how it is built, who lives in it, and what happens when somebody opens it. Real caves are in colorylands.js.
import { BlockVolume, ListBlockVolume, Difficulty, Direction, EntityDamageCause, GameMode, system, world } from "@minecraft/server";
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
/** How many chunks there count as new land. */
const newChunks = (t) => {
    const { x, z } = placeOf(t);
    let count = 0;
    for (let a = x - HALF + 8; a < x + HALF; a += 16) for (let c = z - HALF + 8; c < z + HALF; c += 16) if (t.dimension.getBlock({ x: a, y: -64, z: c }).permutation.getState("infiniburn_bit")) count++;
    return count;
};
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

for (const [floor, rock] of [[20], [-20], [-2], [10, "quality_of_life:ferrite"]]) test(`a Colory in a cave at ${floor}${rock ? ` of ${rock}` : ""}`, async (t) => {
    const { dome, found } = await colory(t, { floor, rock });
    t.log(dome, { ...found, cells: undefined });
    t.equal(seedsLeft(t), 0, "hidden blocks that are left");
    t.equal(newChunks(t), 36, "chunks that still count as new land");
    t.equal(dome.state, "closed", "state");
    t.ok(found.lichen >= 3 && found.lichen <= 7, `${found.lichen} glow lichens`);
    const floorCells = found.cells.hollow.filter(([, y]) => y === dome.at.y);
    // Light takes a moment to get everywhere
    await t.until(() => floorCells.every(([x, y, z]) => t.dimension.getLightLevel({ x, y, z }) > 0), 40, "there is some light in every corner");
    await t.wait(100);
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong after a while");
}, { ticks: 2400 });

test("a Colory right above another cave", async (t) => {
    await cave(t);
    t.fill(-14, -6, -2, -10, -2, 2, "minecraft:air");
    const dome = await visited(t);
    t.ok(dome && t.relative(dome.at).x === -12 && t.relative(dome.at).z === 0, "it is not above the other cave");
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong with it");
    t.equal(t.count(-14, -2, -2, -10, -2, 2, "minecraft:air"), 0, "holes below its floor");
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
    const { dome, found } = await colory(t), jock = jockIn(dome), z = frontOf(dome, found, 0, 1), player = playerAt(t, seenFrom(dome, 0, 0, frontOf(dome, found, 0, 0) + 1), GameMode.Survival);
    await t.wait(20);
    t.hold(player, "minecraft:netherite_pickaxe");
    player.breakBlock(seenFrom(dome, 0, 1, z), Direction.Up);
    await t.until(() => t.dimension.getBlock(seenFrom(dome, 0, 1, z)).isAir, 200, "the block breaks");
    const broken = system.currentTick;
    openFront(t, dome, found);
    // Where it sees him through the hole
    jock.teleport(middle(seenFrom(dome, 0, 0, 0)));
    await t.until(() => jock.getEffect("slowness"), 10, "the jock roars");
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

/** A Colory with a hole, and somebody 5 blocks in front of it. */
async function opened(t) {
    const { dome, found } = await colory(t), jock = jockIn(dome), player = playerAt(t, seenFrom(dome, 0, 0, frontOf(dome, found, 0, 0) + 5), GameMode.Survival);
    await t.wait(20);
    const hollow = new Set(found.cells.hollow.map((cell) => cell.join())), corners = [-0.7, 0, 0.7];
    const places = found.cells.hollow.filter(([, y]) => y === dome.at.y).flatMap(([x, y, z]) => [0.25, 0.5, 0.75].flatMap((a) => [0.25, 0.5, 0.75].map((c) => ({ x: x + a, y, z: z + c }))))
        .filter(({ x, y, z }) => corners.every((a) => corners.every((c) => [0, 1, 2].every((up) => hollow.has([Math.floor(x + a), y + up, Math.floor(z + c)].join())))));
    const isSeen = (place) => [player.getHeadLocation(), player.getAABB().center, { ...player.location, y: player.location.y + 0.1 }].some((part) => isFree(place, part));
    /** How much of a jock that stands there he can see, by a few points all over it. */
    const share = ({ x, y, z }, half = 0.68, heights = [0.1, 1.2, 1.7, 2.2]) => {
        const points = [-half, 0, half].flatMap((a) => [-half, 0, half].flatMap((c) => heights.map((up) => ({ x: x + a, y: y + up, z: z + c }))));
        return points.filter(isSeen).length / points.length;
    };
    openFront(t, dome, found);
    return { dome, jock, places, isSeen, share };
}

test("a jock of which one only sees a shoulder through the hole", async (t) => {
    const { dome, jock, places, isSeen, share } = await opened(t), head = jock.getHeadLocation().y - jock.location.y;
    const place = places.find(({ x, y, z }) => !isSeen({ x, y: y + head, z }) && !isSeen({ x, y: y + 1.15, z }) && share({ x, y, z }, 0.6, [1.2, 1.7]) > 0.2);
    t.ok(place, "there is no place beside the hole");
    let n = 0;
    for (; n < 30 && !jock.getEffect("slowness"); n++) {
        jock.teleport(place);
        await t.wait(1);
    }
    t.log("at", { x: place.x - dome.at.x, z: place.z - dome.at.z }, "he sees", Math.round(share(place) * 100), "% of it; it roars after", n, "ticks");
    t.ok(n <= 10, "it doesn't roar");
}, { ticks: 2400 });

test("a jock that stands beside the hole", async (t) => {
    const { dome, jock, places, isSeen, share } = await opened(t), isInSight = (place, half) => share(place, half) > 0;
    const aside = places.find((place) => !isInSight(place, 1));
    t.ok(aside, "there is no place beside the hole");
    jock.teleport(aside);
    let seen = 0, n = 0;
    for (; n < 1500 && !jock.getEffect("slowness"); n++) {
        t.ok(!jock.target, "it is after him before it roars");
        // Its head or its middle
        seen = isSeen(jock.getHeadLocation()) || isSeen(jock.getAABB().center) ? seen + 1 : 0;
        t.ok(seen <= 10, `it has seen him for ${seen} ticks`);
        await t.wait(1);
    }
    const { x, y, z } = jock.location, rest = { x: x - dome.at.x, y: y - dome.at.y, z: z - dome.at.z };
    t.log("put at", { x: aside.x - dome.at.x, z: aside.z - dome.at.z }, n < 1500 ? "roars" : "doesn't roar", "after", n, "ticks at", rest, "in sight", isInSight(jock.location), "its head", isSeen(jock.getHeadLocation()));
    t.ok(n > 1, "it roared through the wall");
    if (n < 1500) return t.ok(isInSight(jock.location), "it roars, but nobody can see it");
    jock.teleport(middle(seenFrom(dome, 0, 0, 0)));
    await t.until(() => jock.getEffect("slowness"), 10, "the jock roars after it was put in front of the hole");
}, { ticks: 4000 });

test("a jock from a Colory fights like any other while it is hit all the time", async (t) => {
    const { dome, found } = await colory(t), jock = jockIn(dome), other = t.dimension.spawnEntity(/** @type {any} */ ("quality_of_life:ore_jock"), t.at(16.5, 0, 20.5));
    // So far apart that each of them only knows its own
    const fights = [{ jock, x: -16 }, { jock: other, x: 16 }].map(({ jock, x }) => ({ jock, x, player: t.player(x, 0, 24), hits: 0 }));
    openFront(t, dome, found);
    jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: fights[0].player });
    await t.wait(10);
    jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: fights[0].player });
    jock.teleport(t.at(-15.5, 0, 22.5));
    await t.until(() => fights.every(({ jock, player }) => jock.target?.id === player.id), 400, "both are after somebody");
    const count = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity } }) => {
        for (const fight of fights) if (hurtEntity.id === fight.player.id && damagingEntity?.id === fight.jock.id) fight.hits++;
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(count));
    let lost = 0;
    for (let n = 0; n < 400; n++) {
        for (const { jock, player, x } of fights) {
            player.getComponent("minecraft:health").resetToMaxValue();
            if (n % 10) continue;
            const stand = t.at(x + 0.5, 0, 24.5);
            player.teleport(stand);
            // Each of them throws the other back now and then, and how long it takes to come again is mere chance
            if (Math.hypot(jock.location.x - stand.x, jock.location.z - stand.z) > 1.7) jock.teleport(t.at(x + 0.5, 0, 23));
            jock.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        }
        if (!jock.target) lost++;
        await t.wait(1);
    }
    const [ours, usual] = fights.map(({ hits }) => hits);
    t.log("hits in 20 seconds", ours, "and", usual, "by an ordinary one; without a target for", lost, "ticks");
    t.ok(usual > 12 && ours >= usual - 4, `it only hit ${ours} times, an ordinary one ${usual} times`);
    t.ok(lost < 20, `it had nobody to fight for ${lost} ticks`);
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

test("no Colory in a cave full of water", async (t) => {
    await cave(t);
    t.fill(-20, 0, 1, 20, 0, 33, "minecraft:water");
    t.equal(await visited(t), null, "what becomes of it");
    t.equal(basalt(t), 0, "smooth basalt");
}, { ticks: 2400 });

/** What is put at one end of a narrow cave, z blocks away from its wall. */
const DANGERS = {
    "lava that falls down in front of the wall": (fill) => {
        fill(0, 10, 3, 0, 17, 3, "minecraft:air");
        fill(0, 17, 3, 0, 17, 3, "minecraft:lava");
    },
    // Behind a block of rock. It would flow 7 blocks as soon as that is gone
    "a spring 10 blocks beside the place": (fill) => fill(10, 3, 4, 12, 3, 4, "minecraft:water"),
};
for (const [name, put] of Object.entries(DANGERS)) for (const ends of [0, 1, 2]) test(`${name}, at ${ends} ends of a cave`, async (t) => {
    // Without them a dome comes to one of the ends, see the first case
    await cave(t, { half: 8 });
    if (ends) put((...args) => t.fill(...args));
    if (ends > 1) put((x0, y0, z0, x1, y1, z1, type) => t.fill(x0, y0, 34 - z1, x1, y1, 34 - z0, type));
    if (ends && name.startsWith("lava")) {
        // It spreads over three more blocks. Halfway there it could still come nearer to where the dome goes
        await t.until(() => t.block(0, 0, 4).typeId.endsWith("lava"), 1000, "it has come down");
        await t.wait(100);
    }
    const dome = await visited(t);
    if (ends > 1) {
        t.equal(dome, null, "what becomes of it");
        t.equal(basalt(t), 0, "smooth basalt");
        return;
    }
    t.ok(dome, "there is none at the other end");
    const { x, z } = t.relative(dome.at), { wrong } = inspect(dome);
    t.log("at", x, z);
    t.equal(wrong.join("; "), "", "what is wrong with it");
    t.ok(ends ? z > 14 : x === 0 && z === 0, `it is at ${x} ${z}`);
}, { ticks: 2400 });

for (const isDry of [true, false]) test(`a Colory at the edge of the marked land, ${isDry ? "with nothing" : "with a spring"} behind the edge`, async (t) => {
    // The land begins 12 blocks beside the place
    await cave(t, { aside: 32 });
    if (!isDry) t.fill(-25, 2, 4, -25, 2, 4, "minecraft:water");
    const dome = await visited(t);
    t.log(dome ? t.relative(dome.at) : dome);
    if (isDry) t.ok(dome && t.relative(dome.at).x === -12, "it is not where the other test needs it");
    else t.equal(dome, null, "what becomes of it");
    t.equal(seedsLeft(t), 0, "hidden blocks that are left");
}, { ticks: 2400 });

for (const side of [-1, 1]) test(`a lava pool on the ${side < 0 ? "left" : "right"} side of a cave`, async (t) => {
    await cave(t);
    t.fill(Math.min(0, 20 * side), -1, 1, Math.max(0, 20 * side), -1, 33, "minecraft:lava");
    const dome = await visited(t);
    t.ok(dome, "there is none on the dry side");
    const { x } = t.relative(dome.at), { wrong } = inspect(dome);
    t.log("at", x);
    t.equal(wrong.join("; "), "", "what is wrong with it");
    t.ok(x * side <= -9, `it is at ${x}`);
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

/** Where somebody stands who sees the place from far away, and what else is in the cave. */
const VIEWS = {
    "straight from the front": { at: [-12, 0, 33] },
    // Behind a wall. He only sees what is right beside the rock, which nobody sees from the front
    "from the side": { at: [19, 0, 2], wall: [-3, 0, 2, -3, 9, 14] },
};
for (const [name, { at: [x, y, z], wall: [x0, y0, z0, x1, y1, z1] = [] }] of Object.entries(VIEWS)) test(`nobody sees a Colory appear from far away, ${name}`, async (t) => {
    await cave(t);
    if (x0 !== undefined) t.fill(x0, y0, z0, x1, y1, z1, "minecraft:stone");
    const player = t.player(x, y, z, { mode: GameMode.Creative });
    await t.wait(10);
    const eyes = player.getHeadLocation();
    t.equal(await visited(t), undefined, "what becomes of it while somebody is there");
    t.equal(basalt(t), 0, "smooth basalt");
    player.teleport(t.at(0, 60, 17));
    await t.wait(5);
    const dome = await visited(t);
    t.ok(dome, "there is none after he left");
    const found = inspect(dome), away = Math.hypot(dome.at.x - eyes.x, dome.at.z - eyes.z), visible = visibleFrom(eyes, found);
    t.log(Math.round(away), "blocks away he would have seen", visible, "blocks of it at", t.relative(dome.at));
    t.ok(away > 28 && visible > 3, "he would not have seen it there");
    t.equal(found.wrong.join("; "), "", "what is wrong");
}, { ticks: 3000 });

test("all long jobs together take a few milliseconds in a tick", async (t) => {
    const { busy, done } = await ask(t, "jobs", {}), sum = busy.reduce((all, millis) => all + millis, 0), jobs = [0, 1, 2, 3, 4].map((i) => done[`job ${i}`]);
    t.log("milliseconds in each tick", busy.join(" "), "done after so many ticks", done);
    t.equal(sum, 380, "milliseconds in all");
    t.ok(busy.every((millis) => millis <= 6 || millis >= 60), "several steps of a tick add up");
    t.ok(sum / busy.length < 4.5, `${sum / busy.length} milliseconds in a tick on average`);
    t.ok(done["this one goes wrong"] < 30, "the one that goes wrong is still waiting");
    t.ok(Math.max(...jobs) - Math.min(...jobs) < 6, "they don't take turns");
    t.ok(done["the last one"] < Math.min(...jobs), "whoever comes later has to wait for all others");
}, { ticks: 600, alone: true });

test("the command in a flat world", async (t) => {
    const player = t.player(0, 0, 0), start = system.currentTick, ask = () => player.runCommand("colory").successCount === 1;
    await t.wait(5);
    t.ok(ask(), "the command doesn't work");
    t.ok(!ask(), "it can be asked twice");
    // It can be asked again as soon as it has answered
    await t.until(ask, 600, "an answer");
    const ticks = system.currentTick - start, again = system.currentTick;
    await t.until(ask, 20, "an answer that it knows already");
    t.log("answers after", ticks, "ticks, and again after", system.currentTick - again);
    t.ok(Math.hypot(player.location.x - t.origin.x, player.location.z - t.origin.z) < 2 && !player.getEffect("night_vision"), "he was brought somewhere");
}, { ticks: 1200, alone: true });

test("everybody is still in a Colory after its land was not loaded", async (t) => {
    const { dome } = await colory(t), before = guestsOf(dome).map(({ id }) => id).sort().join();
    for (let n = 0; n < 2; n++) {
        // The second time the add-on remembers that it was open, but its land is from before that
        if (n) await ask(t, "remember", { place: placeOf(t), dome: { ...dome, state: "awake" } });
        letGo(t);
        await land(t, false);
        await t.wait(200);
        await keep(t);
        await land(t, true);
        await t.wait(40);
        t.equal(guestsOf(dome).map(({ id }) => id).sort().join(), before, "who is inside");
        t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
        t.equal((await known(t)).state, "closed", "state");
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

for (const isKnown of [true, false]) restartTest(isKnown ? "a Colory after the world was closed" : "a Colory that the add-on forgot, as if the game had ended before it was saved", async (t) => {
    const { dome, found } = await colory(t);
    await t.together();
    await t.wait(CLOSING - 20);
    if (!isKnown) {
        await ask(t, "remember", { place: placeOf(t), dome: null });
        t.equal(await known(t), null, "what is known about it");
    }
    await t.wait(20);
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
    jock.applyDamage(5, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    await t.wait(2);
    t.ok(t.health(jock) < 120, "it still can't be hurt");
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
    const strange = [], { x: px, z: pz } = placeOf(t);
    for (let x = px - 48; x < px + 48; x += 16) for (let z = pz - 48; z < pz + 48; z += 16) {
        const box = new BlockVolume({ x, y: 16, z }, { x: x + 15, y: 31, z: z + 15 }), type = t.dimension.getBlock(box.from).typeId, no = { excludeTypes: ["minecraft:air"] }, is = { includeTypes: ["minecraft:stone"] };
        if (t.dimension.containsBlock(box, no, true)) continue;
        const one = new ListBlockVolume([{ x: x + 3, y: 20, z: z + 3 }, { x: x + 4, y: 20, z: z + 3 }]);
        if (strange.length < 4) strange.push([x, z, type, t.dimension.getBlocks(box, no, true).getCapacity(), t.dimension.getBlocks(box, is, true).getCapacity(), t.dimension.containsBlock(box, is, true), t.dimension.fillBlocks(one, "minecraft:gold_block", { blockFilter: is }).getCapacity(), t.dimension.getBlock({ x: x + 3, y: 20, z: z + 3 }).typeId, t.dimension.containsBlock(box, no, true), t.dimension.getBlocks(box, no, true).getCapacity(), t.dimension.fillBlocks(one, "minecraft:stone").getCapacity()]);
    }
    t.log("SAME", strange);
    const dome = await visited(t);
    t.ok(dome, "there is none");
    await t.wait(40);
    await land(t, true);
    t.equal(inspect(dome).wrong.join("; "), "", "what is wrong");
    t.equal(t.entities("quality_of_life:ore_jock").length, 1, "jocks");
}, { ticks: 4000 });
