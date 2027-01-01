// Panning at rivers. The flat world of the tests has none, so the add-on is told where there are some. Those of the game are in coffeewild.js.
import { BlockVolume, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { METAL_PAN, PAN, ask, carriedMetal, click, isPan, press } from "./coffeetools.js";
import { restartTest, test } from "./harness.js";

const Q = "quality_of_life:";
/** How long a scoop takes, and when it counts. */
const SCOOP = 50, FIND = 45;
const WHOLE = 40, COMES_BACK = 600, DAY = 24000;
/** On this height people stand on the shore. The water is right below it. */
const SHORE = 12, WATER = SHORE - 1;
const send = (what, message) => system.sendScriptEvent(`${Q}coffee_${what}`, JSON.stringify(message));
const sum = (numbers) => numbers.reduce((all, n) => all + n, 0);

/** Places in two different stretches: another one begins every 16 blocks, at 8 and -8. */
const LEFT = -5, RIGHT = 11;
/** The add-on takes a part of the land for another biome. */
const pretend = (t, x, z, size, biome) => send("pretend", { x: t.at(x, 0, z).x, z: t.at(x, 0, z).z, size, biome });
/** A river beside the shore, shallow on the left and deep on the right. What is near it decides what is in it. */
function makeRiver(t, near = "mesa") {
    t.fill(-20, 0, -4, 20, SHORE - 1, 12, "minecraft:stone");
    fillRiver(t);
    if (near !== "lake") pretend(t, -40, -40, 80, "river");
    if (["mesa", "cherry_grove", "pale_garden"].includes(near)) pretend(t, -40, 14, 80, near);
}
function fillRiver(t) {
    t.fill(-18, WATER - 2, 1, -2, WATER - 2, 10, "minecraft:sand");
    t.fill(-18, WATER - 1, 1, -2, WATER, 10, "minecraft:water");
    t.fill(0, 1, 1, 18, WATER, 10, "minecraft:water");
    t.fill(-18, SHORE, 1, 18, SHORE + 2, 10, "minecraft:air");
}
/** What a river looks like when nobody changed it: how much water there is, and how much of its bed. */
const riverIs = (t) => `${t.count(-18, 1, 1, 18, WATER, 10, "minecraft:water")} ${t.count(-18, WATER - 2, 1, -2, WATER - 2, 10, "minecraft:sand")}`;
const WHOLE_RIVER = `${17 * 2 * 10 + 19 * 11 * 10} 170`;

const scoopsAt = async (t, x, z) => (await ask(t, { dimension: t.dimension.id, ...t.at(x, WATER, z) })).scoops;
const takeAt = (t, x, z, scoops) => send("scoop", { dimension: t.dimension.id, ...t.at(x, WATER, z), scoops });
const said = async (t, player) => (await ask(t, { player: player.name })).said;
/** Lets somebody stand somewhere and look at something, with pans in the hand. */
async function stand(t, player, feet, at, pans = 5) {
    if (pans) player.setItem(new ItemStack(PAN, pans), 0, true);
    player.teleport(t.at(...feet), { rotation: { x: 0, y: 0 } });
    await t.wait(6);
    player.lookAtLocation(t.at(...at));
    await t.wait(6);
}
function pansOf(t, player) {
    const container = player.getComponent("minecraft:inventory").container;
    return sum(Array.from({ length: container.size }, (_, slot) => container.getItem(slot)).filter(isPan).map(({ amount }) => amount));
}
const pansAround = (t) => t.count(-20, 0, -4, 20, SHORE + 3, 12, PAN) + t.count(-20, 0, -4, 20, SHORE + 3, 12, METAL_PAN);

/** A day later every river is full again. Only for tests that run alone. */
const nextDay = () => world.setAbsoluteTime(world.getAbsoluteTime() + DAY);
const ON_SHORE = [-5.5, SHORE, 0.6], AT_WATER = [-5.5, WATER + 0.89, 2.2];

test("panning at a river", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    t.equal(riverIs(t), WHOLE_RIVER, "the river");
    let left = WHOLE;
    for (const [where, feet, at, chunk] of [
        ["on the shore, the bed in reach", ON_SHORE, AT_WATER, -5], ["on the shore, the bed out of reach", [5.5, SHORE, 0.6], [5.5, WATER + 0.89, 2.2], 5],
        ["in the river", [-5.5, WATER - 1, 4.5], [-5.5, WATER + 0.89, 5.9], -5], ["swimming", [5.5, SHORE - 1.2, 4.5], [5.5, WATER + 0.89, 5.9], 5],
    ]) {
        if (where === "in the river") {
            // so shallow that the head is above it
            t.fill(-8, WATER - 1, 3, -3, WATER - 1, 6, "minecraft:sand");
            feet[1] = WATER;
        }
        await stand(t, player, feet, at);
        // Somebody who swims keeps the head above the water
        const swims = system.runInterval(() => where === "swimming" && player.isValid && player.location.y < t.at(0, WATER - 0.4, 0).y && player.applyImpulse({ x: 0, y: 0.08, z: 0 }));
        t.cleanup.push(() => system.clearRun(swims));
        nextDay();
        const before = await scoopsAt(t, chunk, 2), start = system.currentTick, letGo = press(t, player);
        t.log(where, "feet", t.relative(player.location), "in water", player.isInWater, "left", before);
        let counted = 0;
        for (let i = 1; i <= 3; i++) {
            await t.until(() => system.currentTick - start >= i * SCOOP - (SCOOP - FIND) - 4, 200, "time");
            t.equal(before - await scoopsAt(t, chunk, 2), i - 1, `${where}: too early for scoop ${i}`);
            while (before - await scoopsAt(t, chunk, 2) < i && system.currentTick - start < i * SCOOP + 30) await t.wait(1);
            counted = before - await scoopsAt(t, chunk, 2);
            t.equal(counted, i, `${where}: scoops`);
            t.near(system.currentTick - start, i * SCOOP - (SCOOP - FIND), 9 + i * 4, `${where}: when scoop ${i} counts`);
        }
        // By this the model in the hand knows how far it is
        t.near(player.getItemCooldown("quality_of_life.scoop"), SCOOP / 2, SCOOP / 2 - 1, `${where}: the clock of the movement`);
        await letGo();
        t.equal(player.getItemCooldown("quality_of_life.scoop"), 0, `${where}: the clock after letting go`);
        t.log("afterwards", t.relative(player.location), "in water", player.isInWater);
        system.clearRun(swims);
        await t.wait(SCOOP + 20);
        t.equal(before - await scoopsAt(t, chunk, 2), 3, `${where}: after letting go`);
        t.equal(`${pansOf(t, player)} ${pansAround(t)}`, "5 0", `${where}: pans`);
        if (where === "in the river") t.fill(-8, WATER - 1, 3, -3, WATER - 1, 6, "minecraft:water");
        t.equal(riverIs(t), WHOLE_RIVER, `${where}: the river stays as it is`);
        player.getComponent("minecraft:inventory").container.clearAll();
    }
    t.equal(t.dropped("minecraft:gold_nugget"), 0, "what lies around");
}, { ticks: 2400, alone: true });

test("what ends a scoop", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    await stand(t, player, ON_SHORE, AT_WATER);
    const isStill = async (what) => t.equal(`${await scoopsAt(t, LEFT, 2)} ${pansAround(t)} ${await carriedMetal(t, player)}`, `${WHOLE} 0 0,0,0,0,0`, what);
    // letting go, as often as somebody likes
    for (let i = 0; i < 3; i++) {
        const letGo = press(t, player);
        await t.wait(FIND - 12);
        await letGo();
        await t.wait(4);
    }
    await t.wait(FIND);
    await isStill("letting go");
    // looking away, and then it starts over
    for (const [what, at] of [["the shore", [-5.5, SHORE, 1]], ["the sky", [-5.5, SHORE + 8, 6]], ["water far away", [-5.5, WATER + 0.89, 8]]]) {
        const letGo = press(t, player);
        await t.wait(FIND - 15);
        player.lookAtLocation(t.at(...at));
        await t.wait(4);
        player.lookAtLocation(t.at(...AT_WATER));
        await t.wait(FIND - 12);
        await isStill(`looking at ${what}`);
        await letGo();
        await t.wait(12);
    }
    // another slot, also with another pan in it
    player.setItem(new ItemStack(PAN, 1), 1);
    const letGo = press(t, player);
    await t.wait(FIND - 15);
    player.selectedSlotIndex = 1;
    await t.wait(FIND - 12);
    await isStill("another pan");
    await letGo();
    player.selectedSlotIndex = 0;
    await t.wait(10);
    t.equal(riverIs(t), WHOLE_RIVER, "the river");
}, { ticks: 900 });

test("where the pan is put down at a river", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    const bed = () => `${t.block(-6, WATER - 1, 2).typeId} ${t.block(-6, WATER - 1, 2).isWaterlogged}`;
    // whoever sneaks puts it down on the bed, whatever that is
    for (const ground of ["sand", "gravel", "dirt", "clay", "stone", "sandstone"]) {
        t.set(-6, WATER - 2, 2, `minecraft:${ground}`);
        await stand(t, player, ON_SHORE, [-5.5, WATER - 1, 2.5]);
        player.isSneaking = true;
        await t.wait(2);
        await click(t, player, t.at(-6, WATER - 2, 2));
        player.isSneaking = false;
        t.equal(`${bed()} ${pansOf(t, player)} ${pansAround(t)}`, `${PAN} true 4 1`, `sneaking, on ${ground}`);
        t.set(-6, WATER - 1, 2, "minecraft:water");
        // and nobody else does, neither with a click nor by holding the button
        await stand(t, player, ON_SHORE, [-5.5, WATER - 1, 2.5]);
        await click(t, player, t.at(-6, WATER - 2, 2));
        const letGo = press(t, player);
        await t.wait(FIND + 8);
        await letGo();
        t.equal(`${bed()} ${pansOf(t, player)} ${pansAround(t)}`, "minecraft:water false 5 0", `panning above ${ground}`);
        player.getComponent("minecraft:inventory").container.clearAll();
    }
    t.near(await scoopsAt(t, LEFT, 2), WHOLE - 6, 1, "scoops of all that");
    t.set(-6, WATER - 2, 2, "minecraft:sand");
    // somebody whose eyes are in the waves for a moment doesn't put it down either
    player.addEffect("water_breathing", 2000, { showParticles: false });
    await stand(t, player, [-5.5, WATER - 1, 4.5], [-5.5, WATER - 1, 6.5]);
    await click(t, player, t.at(-6, WATER - 2, 6));
    t.log("in the waves", t.relative(player.getHeadLocation()));
    t.equal(`${pansAround(t)} ${pansOf(t, player)} ${(await said(t, player))?.what}`, "0 5 below", "in the waves");
    player.isSneaking = true;
    await t.wait(2);
    await click(t, player, t.at(-6, WATER - 2, 6));
    player.isSneaking = false;
    t.equal(`${t.block(-6, WATER - 1, 6).typeId} ${pansOf(t, player)}`, `${PAN} 4`, "sneaking in the waves");
    t.set(-6, WATER - 1, 6, "minecraft:water");
    player.getComponent("minecraft:inventory").container.clearAll();
    // below the surface it is a block like any other
    t.fill(0, 1, 1, 18, WATER - 3, 10, "minecraft:stone");
    await stand(t, player, [5.5, WATER - 2, 4.5], [5.5, WATER - 2, 6]);
    nextDay();
    const letGo = press(t, player);
    await t.wait(FIND + 8);
    await letGo();
    t.equal(`${await scoopsAt(t, 5, 5)} ${pansAround(t) > 0}`, `${WHOLE} true`, "below the surface");
    // the shore
    player.getComponent("minecraft:inventory").container.clearAll();
    await stand(t, player, [-5.5, SHORE, -2.5], [-5.5, SHORE, -0.5]);
    await click(t, player, t.at(-6, SHORE - 1, -1));
    t.equal(`${t.block(-6, SHORE, -1).typeId} ${pansOf(t, player)}`, `${PAN} 4`, "on the shore");
}, { ticks: 1800, alone: true });

test("clicks at a river from a high bank", async (t) => {
    makeRiver(t);
    // of blocks that the game would put a pan on
    t.fill(-20, SHORE, -4, 20, SHORE, 0, "minecraft:hardened_clay");
    for (let x = -18; x <= -2; x++) for (let z = 1; z <= 6; z++) t.fill(x, WATER - 2, z, x, WATER - 2 + Math.floor(Math.random() * 2), z, "minecraft:hardened_clay");
    await t.wait(5);
    const player = t.player(-9, SHORE + 1, 0);
    await t.wait(10);
    await stand(t, player, [-8.5, SHORE + 1, 0.6], [-8.5, WATER + 0.89, 3]);
    const wrong = [];
    let clicks = 0;
    for (let i = 0; i < 400 && clicks < 60; i++) {
        const at = t.at(-8.5 + Math.random() * 4 - 2, WATER + 0.89, 1.05 + Math.random() * 2.4), eyes = player.getHeadLocation(), way = { x: at.x - eyes.x, y: at.y - eyes.y, z: at.z - eyes.z }, length = Math.hypot(way.x, way.y, way.z);
        const seen = t.dimension.getBlockFromRay(eyes, { x: way.x / length, y: way.y / length, z: way.z / length }, { maxDistance: 12, includeLiquidBlocks: true, includePassableBlocks: true });
        // A hair's breadth beside the edge of the bank it isn't sure which of them is clicked
        const edge = t.at(0, SHORE + 1, 1), past = eyes.z + (way.z * (edge.y - eyes.y)) / way.y - edge.z;
        if (length > 4.5 || past < 0.08 || seen?.block.typeId !== "minecraft:water") continue;
        clicks++;
        player.lookAtLocation(at);
        await t.wait(3);
        player.startBuild(player.selectedSlotIndex);
        await t.wait(2);
        player.stopBuild();
        player.stopUsingItem();
        await t.wait(1);
        if (pansOf(t, player) === 5) continue;
        const { x, y, z } = t.relative(at);
        wrong.push(`${x.toFixed(2)} ${y.toFixed(2)} ${z.toFixed(2)}`);
        t.fill(-20, SHORE + 1, -4, 20, SHORE + 2, 0, "minecraft:air");
        for (const pan of t.dimension.getBlocks(new BlockVolume(t.at(-18, WATER - 2, 1), t.at(-2, WATER, 10)), { includeTypes: [PAN] }).getBlockLocationIterator()) t.dimension.getBlock(pan).setType("minecraft:water");
        player.setItem(new ItemStack(PAN, 5), 0, true);
    }
    t.ok(clicks > 40, `only ${clicks} clicks`);
    t.equal(wrong.join(), "", `of ${clicks} clicks, pans that were put down`);
}, { ticks: 900 });

test("what grows in a river and lies on it", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    const all = (y, type, states) => t.fill(-8, y, 1, -4, y, 4, type, states);
    for (const [what, put, isWater] of [
        ["seagrass", () => all(WATER - 1, "minecraft:seagrass"), true], ["kelp", () => { all(WATER - 1, "minecraft:kelp"); all(WATER, "minecraft:kelp"); }, true],
        ["flowing water", () => all(WATER, "minecraft:flowing_water", { liquid_depth: 3 }), true],
        ["ice", () => all(WATER, "minecraft:ice"), false], ["lily pads", () => all(SHORE, "minecraft:waterlily"), false],
    ]) {
        put();
        await stand(t, player, ON_SHORE, AT_WATER);
        const before = await scoopsAt(t, LEFT, 2), letGo = press(t, player);
        await t.wait(FIND + 8);
        await letGo();
        t.log(what, t.block(-6, WATER, 2).typeId, "left", await scoopsAt(t, LEFT, 2), "pans", pansAround(t));
        t.equal(`${before - await scoopsAt(t, LEFT, 2)} ${pansAround(t) > 0}`, isWater ? "1 false" : "0 true", what);
        fillRiver(t);
        player.getComponent("minecraft:inventory").container.clearAll();
        await t.wait(10);
    }
}, { ticks: 900 });

test("rivers without metal, and water that is no river", async (t) => {
    makeRiver(t, "nothing");
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    for (const [feet, at] of [[ON_SHORE, AT_WATER], [[5.5, SHORE, 0.6], [5.5, WATER + 0.89, 2.2]]]) {
        await stand(t, player, feet, at);
        const start = system.currentTick, letGo = press(t, player);
        await t.wait(10);
        const first = await said(t, player);
        t.equal(first?.what, "none", "what they are told");
        t.ok(first.tick - start < 6, "at once");
        await t.wait(100);
        t.ok((await said(t, player)).tick > first.tick + 40, "again after a while");
        await letGo();
        t.equal(`${await scoopsAt(t, LEFT, 2)} ${pansAround(t)} ${pansOf(t, player)}`, `${WHOLE} 0 5`, "nothing is taken, and no pan is put down");
        await t.wait(50);
    }
    t.equal(riverIs(t), WHOLE_RIVER, "the river");
    t.equal((await ask(t, { player: player.name, glints: 100 })).glints.length, 0, "glints");
}, { ticks: 700 });

test("the edges of rivers in deserts and mesas", async (t) => {
    // As high as the sea, where the game puts its rivers
    const sea = 62 - t.at(0, 0, 0).y, high = sea + 1;
    for (const [x, z, size, biome] of [[-40, -40, 80, "desert"], [18, 0, 8, "river"], [26, -8, 24, "mesa"], [18, 8, 8, "plains"], [18, -16, 8, "ocean"]]) pretend(t, x, z, size, biome);
    t.fill(-37, sea - 1, -17, 35, sea, 17, "minecraft:stone");
    // A river far into the desert that flows into the sea, a bay on the other side of the sea, and a pool beside the river
    for (const [x1, z1, x2, z2] of [[-36, 1, 34, 6], [18, -16, 25, 0], [6, -16, 17, -9], [18, 7, 25, 15], [2, 11, 12, 15]]) t.fill(x1, sea, z1, x2, sea, z2, "minecraft:water");
    // and some that somebody has poured one block higher
    t.fill(-16, sea, -9, -10, high, -4, "minecraft:stone");
    t.fill(-15, high, -8, -11, high, -5, "minecraft:water");
    await t.wait(5);
    const at = async (x, y, z) => ask(t, { dimension: t.dimension.id, ...t.at(x, y, z) });
    const player = t.player(0, high + 1, 3);
    await t.wait(10);
    for (const [where, x, y, z, deposit] of [
        ["in the river", 20, sea, 3, "mesa"], ["at the edge in the desert", 12, sea, 3, "desert"], ["at the edge in the mesa", 31, sea, 3, "mesa"], ["a long way into the desert", -25, sea, 3, "desert"],
        ["too far into the desert", -34, sea, 3, undefined], ["in a pool beside the river", 7, sea, 13, undefined], ["poured above the river", -13, high, -6, undefined],
        ["in plains at the river", 21, sea, 12, undefined], ["in the sea at the river", 21, sea, -12, undefined], ["where it flows into the sea", 21, sea, -5, "desert"], ["in a bay on the other side of the sea", 12, sea, -12, undefined],
    ]) {
        await stand(t, player, [x + 0.5, y, z - 0.9], [x + 0.5, y + 0.89, z + 0.5]);
        const before = await at(x, y, z);
        t.equal(before.deposit, deposit, `${where}: where the gold is from`);
        if (deposit) {
            const letGo = press(t, player);
            await t.wait(FIND + 6);
            await letGo();
        } else await click(t, player, t.at(x, y - 1, z));
        t.equal(`${before.scoops - (await at(x, y, z)).scoops} ${t.block(x, y, z).typeId} ${pansOf(t, player)}`, deposit ? "1 minecraft:water 5" : `0 ${PAN} 4`, `${where}: scoops, the water and the pans`);
        const { glints } = await ask(t, { player: player.name, glints: 200 });
        t.ok(glints.every(({ at: { y: height } }) => Math.abs(height - t.at(0, sea, 0).y - 0.92) < 0.01), `${where}: glints only on the river`);
        if (deposit) t.ok(glints.length > 20, `${where}: ${glints.length} glints`);
        player.getComponent("minecraft:inventory").container.clearAll();
    }
    t.equal(`${(await at(15, sea, 3)).scoops} ${(await at(19, sea, 3)).scoops}`, `${WHOLE - 3} ${WHOLE - 3}`, "the edges and the river beside them share their scoops");
    t.equal((await at(12, sea - 1, 3)).deposit, undefined, "below the surface of the edge");
}, { ticks: 1400 });

test("a big lake in a desert", async (t) => {
    const sea = 62 - t.at(0, 0, 0).y, size = 8;
    pretend(t, -40, -40, 80, "desert");
    t.fill(-38, sea - 1, -38, 38, sea, 38, "minecraft:stone");
    t.fill(-37, sea, -37, 37, sea, 30, "minecraft:water");
    await t.wait(5);
    const look = async (x, z) => ask(t, { dimension: t.dimension.id, ...t.at(x, sea, z), size, step: 4 });
    const first = await look(-16, -16);
    // With a river beside it that it isn't joined to, all of the lake has to be looked through, but only once
    pretend(t, 0, 32, 8, "river");
    const second = await look(-30, 0), third = await look(-30, 0);
    t.log("ms for 64 parts of the lake", first.ms, "with a river beside it", second.ms, "and again", third.ms);
    t.equal(`${first.map}${second.map}`, ".".repeat(2 * size * size), "what is in it");
    t.ok(first.ms < 200 && second.ms < 200 && third.ms < 20, "it takes too long");
}, { ticks: 300 });

test("clicks at a river from far away", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, -3, { mode: GameMode.Creative }), takeUp = () => t.set(-6, WATER - 1, 6, "minecraft:water");
    await t.wait(10);
    // Over the river, on the land behind it, the pan is put down
    t.fill(-8, WATER, 6, -3, WATER, 12, "minecraft:stone");
    await stand(t, player, ON_SHORE, [-5.5, SHORE, 8.5]);
    await click(t, player, t.at(-6, WATER, 8));
    t.equal(`${t.block(-6, SHORE, 8).typeId} ${pansAround(t)}`, `${PAN} 1`, "on the other bank");
    fillRiver(t);
    for (const isTouch of [false, true]) {
        if (isTouch) send("touch", { player: player.name });
        for (const ground of ["sand", "sandstone"]) for (const high of [1, 3]) {
            t.set(-6, WATER - 2, 6, `minecraft:${ground}`);
            t.set(-6, SHORE + high - 1, -4, "minecraft:glass");
            await stand(t, player, [-5.5, SHORE + high, -3.5], [-5.5, WATER - 1, 6.5]);
            const eyes = t.relative(player.getHeadLocation()), bed = Math.hypot(eyes.y - (WATER - 1), 6.5 - eyes.z), surface = (bed * (eyes.y - WATER - 0.89)) / (eyes.y - WATER + 1);
            const what = `${isTouch ? "a tap" : "a click"} at water ${surface.toFixed(1)} blocks away, above ${ground}`;
            t.ok(surface > 5.5 && surface < 9, what);
            for (let i = 0; i < 3; i++) {
                await click(t, player, t.at(-6, WATER - 2, 6));
                t.equal(`${pansAround(t)} ${pansOf(t, player)}`, "0 5", what);
            }
            const letGo = press(t, player);
            await t.wait(FIND + 8);
            await letGo();
            t.equal(`${pansAround(t)} ${pansOf(t, player)} ${await scoopsAt(t, LEFT, 2)} ${(await said(t, player))?.what}`, `0 5 ${WHOLE} undefined`, `${what}, holding the button`);
            // Whoever sneaks puts it down from there
            player.isSneaking = true;
            await t.wait(2);
            await click(t, player, t.at(-6, WATER - 2, 6));
            player.isSneaking = false;
            t.equal(`${t.block(-6, WATER - 1, 6).typeId} ${pansAround(t)}`, `${PAN} 1`, `${what}, sneaking`);
            takeUp();
            t.set(-6, SHORE + high - 1, -4, "minecraft:air");
        }
    }
}, { ticks: 1500 });

test("a pan at a lake", async (t) => {
    makeRiver(t, "lake");
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    for (const ground of ["sand", "sandstone"]) {
        t.fill(-18, WATER - 2, 1, -2, WATER - 2, 10, `minecraft:${ground}`);
        await stand(t, player, ON_SHORE, [-5.5, WATER - 1, 2.5]);
        await click(t, player, t.at(-6, WATER - 2, 2));
        t.equal(`${t.block(-6, WATER - 1, 2).typeId} ${t.block(-6, WATER - 1, 2).isWaterlogged} ${pansOf(t, player)}`, `${PAN} true 4`, `a click, with ${ground} below the water`);
        t.set(-6, WATER - 1, 2, "minecraft:water");
    }
    // where nothing is in reach, nothing happens
    await stand(t, player, [5.5, SHORE, 0.6], [5.5, WATER + 0.89, 2.2]);
    const letGo = press(t, player);
    await t.wait(FIND + 15);
    await letGo();
    t.equal(`${pansAround(t)} ${pansOf(t, player)} ${(await said(t, player))?.what}`, "0 5 undefined", "holding the button at deep water");
}, { ticks: 400 });

test("who may pan", async (t) => {
    makeRiver(t, "cherry_grove");
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    await t.wait(10);
    for (const [mode, scoops] of [[GameMode.Creative, 1], [GameMode.Adventure, 0]]) {
        await stand(t, player, ON_SHORE, AT_WATER);
        player.setGameMode(mode);
        await t.wait(5);
        const before = await scoopsAt(t, LEFT, 2), letGo = press(t, player);
        await t.wait(FIND + 8);
        await letGo();
        t.equal(`${before - await scoopsAt(t, LEFT, 2)} ${pansAround(t)} ${pansOf(t, player)}`, `${scoops} 0 5`, `in ${mode} mode`);
        const { glints } = await ask(t, { player: player.name, glints: 20 });
        t.equal(glints.length > 0, scoops > 0, `glints in ${mode} mode`);
        t.ok(glints.every(({ isIron }) => isIron), "silver ones");
        player.getComponent("minecraft:inventory").container.clearAll();
    }
}, { ticks: 400 });

test("rivers near pale gardens", async (t) => {
    makeRiver(t, "pale_garden");
    await t.wait(5);
    const player = t.player(-6, SHORE, 0), nearest = async () => (await ask(t, { dimension: t.dimension.id, ...t.at(LEFT, WATER, 2) })).deposit;
    await t.wait(10);
    t.equal(await nearest(), "pale_garden", "with nothing else near");
    await stand(t, player, ON_SHORE, AT_WATER);
    const letGo = press(t, player);
    await t.wait(FIND + 8);
    await letGo();
    t.equal(`${await scoopsAt(t, LEFT, 2)} ${pansAround(t)} ${pansOf(t, player)}`, `${WHOLE - 1} 0 5`, "panning there");
    const { glints } = await ask(t, { player: player.name, glints: 50 });
    t.ok(glints.length > 10 && glints.every(({ isIron }) => isIron), `${glints.length} glints, silver ones`);
    // What is nearer counts, and the cherry grove if both are as near
    pretend(t, -40, -40, 12, "cherry_grove");
    t.equal(await nearest(), "pale_garden", "with a cherry grove further away");
    pretend(t, 0, 14, 40, "cherry_grove");
    t.equal(await nearest(), "cherry_grove", "with a cherry grove as near");
}, { ticks: 300 });

test("a stretch of a river gets empty", async (t) => {
    makeRiver(t);
    await t.wait(5);
    // two people at each of two stretches, and one further along
    const people = [LEFT - 1, LEFT + 1, RIGHT - 1, RIGHT + 1].map((x) => ({ x, player: t.player(x, SHORE, 0) }));
    await t.wait(10);
    for (const { x, player } of people) await stand(t, player, [x + 0.5, SHORE, 0.6], [x + 0.5, WATER + 0.89, 2.2], 2);
    takeAt(t, RIGHT, 2, 30);
    t.equal(`${await scoopsAt(t, LEFT, 2)} ${await scoopsAt(t, RIGHT, 2)}`, `${WHOLE} ${WHOLE - 30}`, "before");
    const releases = people.map(({ player }) => press(t, player)), start = system.currentTick;
    const left = [];
    let empty;
    while (system.currentTick - start < 24 * SCOOP) {
        await t.wait(20);
        left.push(`${await scoopsAt(t, LEFT, 2)}/${await scoopsAt(t, RIGHT, 2)}`);
        if (left.at(-1) === "0/0") empty ??= system.currentTick - start;
    }
    t.log("left while two people pan at each", left.join(" "));
    // 20 for each of them
    t.equal(left.at(-1), "0/0", "empty");
    t.near(empty, WHOLE / 2 * SCOOP, 60, "how long it took them");
    for (const { player } of people) t.equal((await said(t, player)).what, "empty", "what they are told");
    const metal = [];
    for (const { player } of people) metal.push(await carriedMetal(t, player));
    await t.wait(2 * SCOOP);
    for (const [i, { player }] of people.entries()) t.equal(`${await carriedMetal(t, player)}`, `${metal[i]}`, "holding on doesn't help");
    await Promise.all(releases.map((release) => release()));
    t.log("found", metal.map((one) => one.join("/")));
    t.ok(metal.every((one) => one[1] + one[3] + one[4] === 0), "only gold");
    // 50 scoops with 1.5 nuggets in one of four
    t.near(sum(metal.map((one) => one[2])), 50 * 1.5 / 4, 4 * 0.7 * Math.sqrt(50), "nuggets");
    t.equal(`${people.map(({ player }) => pansOf(t, player))} ${pansAround(t)}`, "2,2,2,2 0", "pans");
    t.equal(riverIs(t), WHOLE_RIVER, "the river");
    const [{ player }] = people;
    // no glints on what is empty, but on the next stretch
    const { glints } = await ask(t, { player: player.name, glints: 200 });
    t.ok(glints.length > 20, `${glints.length} glints`);
    t.ok(glints.every(({ at }) => t.relative(at).x < -8 || t.relative(at).z >= 8), "glints where nothing is left");
    // another pan, other water and coming back don't help
    fillRiver(t);
    await stand(t, player, [-5.5, SHORE, 0.6], AT_WATER, 1);
    const letGo = press(t, player);
    await t.wait(SCOOP + 5);
    await letGo();
    t.equal(`${await carriedMetal(t, player)} ${(await said(t, player)).what}`, "0,0,0,0,0 empty", "another pan");
    // further along it goes on
    await stand(t, player, [-10.5, SHORE, 0.6], [-10.5, WATER + 0.89, 2.2], 1);
    const before = await scoopsAt(t, -10, 2), release = press(t, player);
    await t.wait(SCOOP);
    await release();
    t.equal(before - await scoopsAt(t, -10, 2), 1, "further along");
}, { ticks: 2400 });

test("a river fills up again", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const clock = world.getAbsoluteTime(), places = { empty: LEFT, used: RIGHT };
    takeAt(t, places.empty, 2, 50);
    takeAt(t, places.used, 2, 25);
    await t.wait(2);
    const now = async () => `${await scoopsAt(t, places.empty, 2)} ${await scoopsAt(t, places.used, 2)}`;
    const later = async (ticks) => { world.setAbsoluteTime(world.getAbsoluteTime() + ticks); await t.wait(2); };
    t.equal(await now(), "0 15", "at first");
    // the clock of the world stands still in these tests, so the ticks count
    await t.wait(COMES_BACK);
    t.equal(await now(), "0 16", "without a daylight cycle");
    // turned back, which takes nothing away and doesn't stop anything
    world.setAbsoluteTime(0);
    await t.wait(20);
    t.equal(await now(), "0 16", "after the clock was turned back");
    await t.wait(COMES_BACK - 30);
    await later(20);
    t.equal(await now(), "0 17", "and it goes on");
    // 2 are back. With 7 more it isn't worth it yet, and with 8 more it is
    await later(7 * COMES_BACK);
    t.equal(await now(), "0 24", "after less than 5 minutes");
    await later(COMES_BACK);
    t.equal(await now(), "10 25", "after 5 minutes");
    t.ok((await ask(t, { rivers: true })).notFull >= 2, "the world remembers them");
    await later(29 * COMES_BACK);
    t.equal(await now(), "39 40", "after almost a day");
    await later(COMES_BACK);
    t.equal(await now(), "40 40", "after a day");
    await later(DAY);
    await t.wait(210);
    const { notFull, bytes } = await ask(t, { rivers: true });
    t.log("remembered", notFull, bytes, "bytes");
    t.equal(notFull, 0, "nothing is remembered about full ones");
    world.setAbsoluteTime(clock);
}, { ticks: 2400, alone: true });

test("a thousand stretches", async (t) => {
    const clock = world.getAbsoluteTime(), before = await ask(t, { rivers: true });
    send("rivers", { rivers: 1000 });
    await t.wait(5);
    const full = await ask(t, { rivers: true });
    t.log("before", before, "with 1000", full);
    t.equal(full.notFull - before.notFull, 1000, "remembered");
    t.ok(full.bytes - before.bytes < 100000, `${full.bytes - before.bytes} bytes`);
    t.ok(full.ms < 5, `looking through them takes ${full.ms} ms`);
    world.setAbsoluteTime(clock + DAY);
    await t.wait(210);
    const after = await ask(t, { rivers: true });
    t.ok(after.notFull === 0 && after.bytes <= before.bytes, `left ${JSON.stringify(after)}`);
    world.setAbsoluteTime(clock);
}, { ticks: 500, alone: true });

test("glints on a river", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-4, SHORE, 0), other = t.player(-2, SHORE, 0);
    await t.wait(10);
    const see = async (who) => (await ask(t, { player: who.name, glints: 300 })).glints;
    t.equal((await see(player)).length, 0, "without a pan");
    player.setItem(new ItemStack(PAN), 0, true);
    player.teleport(t.at(-3.5, SHORE, 0.5), { rotation: { x: 20, y: 0 } });
    await t.wait(3);
    const glints = await see(player);
    t.log(glints.length, "glints of 300", glints.slice(0, 3).map(({ at }) => t.relative(at)));
    t.ok(glints.length > 150, "most of the time");
    t.ok(glints.every(({ at }) => t.relative(at).z > 1), "in front of them");
    t.ok(glints.every(({ isIron }) => !isIron), "gold");
    const wrong = glints.map(({ at }) => t.relative(at)).filter(({ x, y, z }) => t.block(Math.floor(x), WATER, Math.floor(z)).typeId !== "minecraft:water" || Math.abs(y - WATER - 0.92) > 0.01 || Math.hypot(x + 3.5, z - 0.5) > 16.5);
    t.equal(wrong.length, 0, `glints beside the water: ${JSON.stringify(wrong.slice(0, 3))}`);
    t.equal((await see(other)).length, 0, "for somebody else");
}, { ticks: 200 });

test("panning with a touch screen", async (t) => {
    makeRiver(t);
    await t.wait(5);
    const player = t.player(-6, SHORE, 0);
    send("touch", { player: player.name });
    await t.wait(10);
    let before = WHOLE;
    /** Whether one scoop comes out of it, and not two. */
    const isOne = async (what) => {
        await t.wait(SCOOP);
        const left = await scoopsAt(t, LEFT, 2);
        t.equal(before - left, 1, what);
        before = left;
        await t.wait(SCOOP);
        t.equal(`${await scoopsAt(t, LEFT, 2)} ${pansAround(t)} ${pansOf(t, player)}`, `${left} 0 5`, `${what}, later`);
    };
    // one tap on the river
    await stand(t, player, ON_SHORE, AT_WATER);
    await t.until(() => player.useItemInSlotOnBlock(0, t.at(-6, WATER - 2, 2), Direction.Up), 20, "a tap");
    await isOne("a tap on the water");
    // the button for the pan, for a moment, while they look over the river
    player.getComponent("minecraft:inventory").container.clearAll();
    await stand(t, player, ON_SHORE, [-5.5, SHORE + 1.2, 9]);
    player.useItemInSlot(0);
    await t.wait(1);
    player.stopUsingItem();
    await isOne("the button, looking over the river");
    // turning away ends it
    player.getComponent("minecraft:inventory").container.clearAll();
    await stand(t, player, ON_SHORE, AT_WATER);
    player.useItemInSlot(0);
    await t.wait(20);
    player.lookAtLocation(t.at(-5.5, SHORE + 1, -3));
    await t.wait(SCOOP);
    player.stopUsingItem();
    t.equal(`${await scoopsAt(t, LEFT, 2)} ${pansAround(t)}`, `${before} 0`, "turning away");
    // a finger that stays on the bed of the river digs, as far as the game knows
    player.getComponent("minecraft:inventory").container.clearAll();
    await stand(t, player, ON_SHORE, [-5.5, WATER - 1, 2.5]);
    const swings = [], listener = world.afterEvents.playerSwingStart.subscribe(({ player: who, swingSource }) => who.id === player.id && swings.push(`${system.currentTick} ${swingSource}`));
    t.cleanup.push(() => world.afterEvents.playerSwingStart.unsubscribe(listener));
    player.breakBlock(t.at(-6, WATER - 2, 2), Direction.Up);
    await t.wait(140);
    player.stopBreakingBlock();
    await t.wait(SCOOP + 10);
    const left = await scoopsAt(t, LEFT, 2);
    t.log("digging", before - left, "scoops", swings);
    t.ok(before - left >= 1, `digging pans: ${before - left}`);
    t.equal(`${riverIs(t)} ${pansAround(t)}`, `${WHOLE_RIVER} 0`, "the river");
    // and sneaking puts it down
    player.getComponent("minecraft:inventory").container.clearAll();
    await stand(t, player, ON_SHORE, [-5.5, WATER - 1, 2.5]);
    player.isSneaking = true;
    await t.wait(2);
    await click(t, player, t.at(-6, WATER - 2, 2));
    player.isSneaking = false;
    t.equal(pansAround(t), 1, "sneaking");
}, { ticks: 1100 });

restartTest("a river when the world is closed", async (t) => {
    makeRiver(t);
    await t.wait(5);
    takeAt(t, LEFT, 2, 40);
    takeAt(t, RIGHT, 2, 25);
    await t.together();
    return { left: `${await scoopsAt(t, LEFT, 2)} ${await scoopsAt(t, RIGHT, 2)}`, clock: world.getAbsoluteTime() };
}, async (t, before) => {
    await t.wait(5);
    const now = async () => `${await scoopsAt(t, LEFT, 2)} ${await scoopsAt(t, RIGHT, 2)}`;
    t.log("before", before, "after", await now(), "clock", world.getAbsoluteTime(), "tick", system.currentTick);
    t.equal(before.left, "0 15", "before");
    t.equal(await now(), "0 15", "after");
    const clock = world.getAbsoluteTime();
    world.setAbsoluteTime(clock + 10 * COMES_BACK);
    await t.wait(2);
    t.equal(await now(), "10 25", "5 minutes later");
    world.setAbsoluteTime(clock);
}, { ticks: 500 });
