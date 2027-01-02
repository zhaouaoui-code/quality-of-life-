// A world that was made with the release that players have. tools/oldworld.py closes it, puts the new one in, and opens it again, twice.
// The second part of each test runs both times, and what it does to the old things comes the last time.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// real: players
import { BlockVolume, Direction, ItemStack, world } from "@minecraft/server";
import { CLOSING } from "./harness.js";
import { AGAIN, LAST, M, nameIt, restartTest, same } from "./oldkeeps.js";
import { Q, stackText } from "./oldthings.js";

/** Uses what a simulated player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(0, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(3);
    return used;
}
const state = (block, name) => block.permutation.getState(Q + name);
const strike = (t, x, y, z) => t.dimension.spawnEntity(`${M}lightning_bolt`, t.at(x + 0.5, y, z + 0.5));
const places = (t, size, types, low = -1, high = 40) => [...t.dimension.getBlocks(new BlockVolume(t.at(-size, low, -size), t.at(size, high, size)), { includeTypes: types }, true).getBlockLocationIterator()];

restartTest("wires, batteries, resistors and a hammer", async (t) => {
    const player = t.player(0, 0, 30);
    // A full battery with a floor
    t.fill(-10, -1, -30, -5, -1, -25, `${M}iron_block`);
    for (let x = -12; x <= -10; x++) t.set(x, 0, -28, `${Q}copper_wire`);
    t.set(-13, 0, -28, `${Q}battery`, { [`${Q}on`]: true });
    for (const _ of [1, 2]) strike(t, -13, 1, -28);
    // One with the lightning of a single strike that is off, and a coil
    t.set(0, 0, -28, `${Q}battery`, { [`${Q}on`]: false });
    t.set(1, 0, -28, `${Q}copper_wire`);
    t.set(2, 0, -28, `${Q}tesla_coil`);
    strike(t, 0, 1, -28);
    // A coil that is charged
    t.set(10, 0, -28, `${Q}tesla_coil`);
    strike(t, 10, 1, -28);
    // A long wire from a lightning rod over a lever and an open resistor to a coil
    t.set(-34, 0, 0, `${M}lightning_rod`, { facing_direction: 1 });
    for (let x = -33; x <= 33; x++) t.set(x, 0, 0, `${Q}copper_wire`);
    t.set(0, 0, 0, `${M}lever`, { lever_direction: "up_east_west", open_bit: true });
    t.set(20, 0, 0, `${Q}resistor`, { [`${Q}axis`]: "x", [`${Q}open`]: true });
    t.set(34, 0, 0, `${Q}tesla_coil`);
    // Resistors that wait for a signal
    for (const x of [-20, -10]) t.set(x, 0, 15, `${Q}resistor`, { [`${Q}axis`]: "x" });
    t.set(-20, 0, 17, `${M}lever`, { lever_direction: "up_north_south" });
    t.set(-20, 0, 16, `${M}redstone_wire`);
    t.set(-10, 0, 16, `${M}stone`);
    t.set(-10, 0, 17, `${M}lever`, { lever_direction: "south" });
    // A hammer that somebody put down, and that lightning struck
    const hammer = new ItemStack(`${Q}thors_hammer`);
    hammer.nameTag = "Mjolnir";
    hammer.getComponent("minecraft:durability").damage = 200;
    player.setItem(hammer, 0, true);
    await t.wait(15);
    player.isSneaking = true;
    await t.wait(12);
    await use(t, player, 2, -1, 30);
    player.isSneaking = false;
    t.equal(t.block(2, 0, 30).typeId, `${Q}thors_hammer`, "the hammer stands there");
    strike(t, 2, 0, 30);
    // A sword that was charged
    player.teleport(t.at(8.5, 0, -28.5), { facingLocation: t.at(10.5, 0.5, -27.5) });
    player.setItem(new ItemStack(`${M}iron_sword`), 0, true);
    await t.wait(20);
    await use(t, player, 10, 0, -28, Direction.West);
    const sword = t.held(player);
    t.set(20, 0, 30, `${M}chest`);
    t.block(20, 0, 30).getComponent("minecraft:inventory").container.setItem(0, sword);
    strike(t, 10, 1, -28);
    await t.wait(40);
    const look = () => ({ full: state(t.block(-13, 0, -28), "charge"), half: state(t.block(0, 0, -28), "charge"), coil: state(t.block(10, 0, -28), "lit"), hammer: state(t.block(2, 0, 30), "lit"), sword: stackText(sword) });
    t.equal(JSON.stringify(Object.values(look()).slice(0, 4)), "[4,2,true,true]", "all are charged");
    t.ok(look().sword.includes("lightning_strikes"), "the sword is charged");
    await t.together();
    await t.wait(CLOSING);
    strike(t, -34, 1, 0);
    return look();
}, async (t, before) => {
    const player = t.player(0, 0, 25);
    await t.wait(5);
    const now = { full: state(t.block(-13, 0, -28), "charge"), half: state(t.block(0, 0, -28), "charge"), coil: state(t.block(10, 0, -28), "lit"), hammer: state(t.block(2, 0, 30), "lit"),
        sword: stackText(t.block(20, 0, 30).getComponent("minecraft:inventory").container.getItem(0)) };
    same(t, before, now, "charges");
    await t.until(() => state(t.block(34, 0, 0), "lit"), 120, "the lightning that was on its way comes to the end of the wire");
    const cow = t.spawn(`${M}cow`, -8, 0, -28), health = t.health(cow);
    await t.wait(60);
    t.ok(!cow.isValid || t.health(cow) < health, "the floor is not electrified any more");
    if (t.round < LAST) return before;
    // A whole strike was in there, and a coil takes that
    player.teleport(t.at(0.5, 0, -30.5), { facingLocation: t.at(0.5, 0.5, -27.5) });
    await t.wait(6);
    player.interactWithBlock(t.at(0, 0, -28), Direction.North);
    await t.wait(2);
    player.stopInteracting();
    await t.until(() => state(t.block(2, 0, -28), "lit"), 120, "the battery charges the coil");
    await t.wait(20);
    t.equal(state(t.block(0, 0, -28), "charge"), 0, "what is left in it");
    // Signals beside old resistors, and beside a new one
    t.set(0, 0, 15, `${Q}resistor`, { [`${Q}axis`]: "x" });
    t.set(0, 0, 16, `${M}stone`);
    t.set(0, 0, 17, `${M}lever`, { lever_direction: "south" });
    await t.wait(10);
    for (const x of [-20, -10, 0]) { const lever = t.block(x, 0, 17); lever.setPermutation(lever.permutation.withState("open_bit", true)); }
    await t.wait(40);
    const heard = [-20, -10, 0].map((x) => `${state(t.block(x, 0, 15), "powered")} ${state(t.block(x, 0, 15), "open")}`);
    t.log("resistors with a lever and dust, with a lever behind a stone, and a new one with that", heard);
    t.ok(heard.every((text) => text === "true true"), "a resistor didn't hear the signal");
    for (const x of [-20, -10, 0]) { const lever = t.block(x, 0, 17); lever.setPermutation(lever.permutation.withState("open_bit", false)); }
    await t.wait(40);
    t.ok([-20, -10, 0].every((x) => !state(t.block(x, 0, 15), "powered")), "a resistor didn't hear the end of the signal");
    // The hammer still knows its name and how worn it is
    player.teleport(t.at(0.5, 0, 30.5), { facingLocation: t.at(2.5, 0.5, 30.5) });
    await t.wait(8);
    player.interactWithBlock(t.at(2, 0, 30), Direction.Up);
    await t.wait(2);
    player.stopInteracting();
    await t.wait(5);
    const held = t.held(player);
    t.log("the hammer", stackText(held));
    t.ok(held?.typeId === `${Q}thors_hammer_charged` && held.nameTag === "Mjolnir" && held.getComponent("minecraft:durability").damage === 200 && stackText(held).includes('["6","6"]'), "it is another hammer");
    // And the sword how many strikes it has
    player.setItem(t.block(20, 0, 30).getComponent("minecraft:inventory").container.getItem(0), 0, true);
    const target = t.spawn(`${M}husk`, 4, 0, 30);
    await t.wait(15);
    const strikes = () => JSON.stringify(t.held(player).getRawLore()).match(/"with":\["(\d+)"/)?.[1], full = strikes();
    for (let i = 0; i < 40 && strikes() === full; i++) {
        player.teleport({ x: target.location.x - 1.5, y: target.location.y, z: target.location.z }, { facingLocation: target.location });
        player.attackEntity(target);
        await t.wait(1);
    }
    t.log("strikes of the sword", full, strikes());
    t.equal(Number(strikes()), Number(full) - 1, "strikes of the sword after one");
    return before;
}, AGAIN);

restartTest("a tree that grows, and goats", async (t) => {
    const player = t.player(0, 0, 12), birch = t.spawn(`${Q}birch_saplinger`, 0, 0, 0);
    t.fill(22, 0, 22, 32, 5, 29, `${M}glass`);
    t.fill(23, 0, 23, 31, 4, 28, `${M}air`);
    for (const [name, x, born] of [["Old goat", 25, false], ["Old kid", 28, true]]) await nameIt(t, player, t.dimension.spawnEntity(`${M}goat`, t.at(x + 0.5, 0, 25.5), born ? { spawnEvent: "minecraft:entity_born" } : {}), name);
    await t.wait(10);
    await t.together();
    birch.teleport(t.at(0.5, 0, 0.5));
    player.teleport(t.at(0.5, 0, 4.5), { facingLocation: birch.location });
    t.hold(player, `${M}carrot`, 3);
    await t.wait(2);
    t.ok(player.interactWithEntity(birch), "it takes no carrot");
    await t.wait(1);
    player.teleport(t.at(0.5, 0, 12.5));
    await t.until(() => !birch.isValid, 200, "it turns into a tree");
    await t.wait(28);
    return places(t, 16, [`${M}birch_log`, `${M}birch_wood`, `${M}birch_leaves`]).length;
}, async (t, before) => {
    const player = t.player(0, 0, 12), count = () => places(t, 16, [`${M}birch_log`, `${M}birch_wood`, `${M}birch_leaves`]).length;
    if (t.round === 1) {
        let last = -1;
        for (let i = 0; i < 20 && count() !== last; i++) {
            last = count();
            await t.wait(30);
        }
        t.log("blocks of the tree before and after", before, count());
        t.ok(before < 600 && count() > 650, "the rest never grew");
        return count();
    }
    t.ok(Math.abs(count() - before) < 60, `the tree changed from ${before} to ${count()} blocks`);
    // Old goats can be tamed like new ones
    const named = (name) => t.entities(`${M}goat`).find((one) => one.nameTag === name);
    await t.until(() => named("Old goat") && named("Old kid"), 100, "both goats are there");
    const goat = named("Old goat");
    if (goat.hasComponent("minecraft:is_baby")) goat.triggerEvent("minecraft:ageable_grow_up");
    for (let i = 0; i < 40 && !goat.getComponent("minecraft:tameable")?.tamedToPlayerId; i++) {
        player.teleport({ x: goat.location.x + 1.5, y: goat.location.y, z: goat.location.z }, { facingLocation: goat.getHeadLocation() });
        t.hold(player, `${Q}coffee_berries`, 16);
        await t.wait(2);
        player.interactWithEntity(goat);
        await t.wait(3);
    }
    t.equal(goat.getComponent("minecraft:tameable")?.tamedToPlayerId, player.id, "whose goat it is");
    t.equal(goat.getProperty(`${Q}goat`), "follows", "what it does");
    t.equal(goat.getComponent("minecraft:health").effectiveMax, 30, "its health at most");
}, AGAIN);

restartTest("a fight with the Shroomlord", async (t) => {
    const player = t.player(0, 0, 4);
    // He can't get out
    t.fill(-32, 0, -32, 32, 6, 32, `${M}bedrock`);
    t.fill(-31, 0, -31, 31, 6, 31, `${M}air`);
    for (const [x, y] of [[0, 0], [-1, 1], [1, 1]]) t.set(x, y, 0, `${M}mushroom_stem`);
    t.set(0, 1, 0, `${Q}spore_heart`);
    player.setItem(new ItemStack(`${Q}red_mushroom_cap`, 2), 0, true);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.wait(10);
    player.teleport(t.at(0.5, 0, 2.5), { facingLocation: t.at(0.5, 1.5, 0.5) });
    await use(t, player, 0, 1, 0, Direction.South);
    await t.until(() => t.entities(`${Q}shroomlord`).length === 1, 40, "he comes to life");
    const lord = t.entities(`${Q}shroomlord`)[0];
    player.teleport(t.at(0.5, 0, 9.5));
    await t.wait(120);
    lord.getComponent("minecraft:health").setCurrentValue(80);
    lord.nameTag = "Old boss";
    await t.together();
    await t.wait(CLOSING);
    return { health: t.health(lord), does: lord.getProperty(`${Q}act`), mushlings: t.entities().filter((one) => one.typeId.includes("angry_")).length };
}, async (t, before) => {
    await t.wait(20);
    const lords = t.entities(`${Q}shroomlord`);
    t.log("before", before, "now", lords.length, lords[0] && t.health(lords[0]), "does", lords[0]?.getProperty(`${Q}act`));
    t.equal(lords.length, 1, "bosses");
    t.near(t.health(lords[0]), before.health, 1, "his health");
    t.equal(lords[0].nameTag, "Old boss", "his name");
    // He may have walked farther than he can see
    const player = t.player(0, 0, 9), start = t.health(player), seen = [], { x, y, z } = lords[0].location;
    player.teleport({ x: x + (t.relative(lords[0].location).x > 0 ? -6 : 6), y, z });
    for (let i = 0; i < 600 && player.isValid && t.health(player) >= start; i++) {
        if (i % 40 === 0) seen.push([lords[0].getProperty(`${Q}act`), player.hasTag(`${Q}shroomlord_prey`), lords[0].location, player.location].map((part) => JSON.stringify(part)).join(" "));
        await t.wait(1);
    }
    t.log("what he does", seen);
    t.ok(!player.isValid || t.health(player) < start, "he doesn't fight any more");
    if (t.round < LAST) return { ...before, health: t.health(lords[0]) };
    lords[0].kill();
    await t.until(() => t.entities(`${Q}shroomlord`).length === 0, 200, "he dies");
    await t.wait(10);
    t.ok(t.dropped(`${Q}spore_chestplate`) === 1, "he drops no chestplate");
}, AGAIN);

restartTest("roots, smoke, TNT, gunpowder and things that fly", async (t) => {
    const player = t.player(0, 0, 16);
    t.fill(10, -1, -14, 10, -1, 8, `${M}obsidian`);
    for (let z = -12; z <= 8; z++) t.set(10, 0, z, `${Q}gunpowder_fuse`);
    t.fill(-25, 20, -6, -13, 24, 6, `${M}glass`);
    t.fill(-24, 21, -5, -14, 23, 5, `${M}air`);
    t.fill(20, 0, 30, 30, 4, 30, `${M}oak_planks`);
    const gremlin = t.spawn(`${Q}copper_gremlin`, -19, 21, 0);
    await nameIt(t, player, gremlin, "Old light");
    player.teleport(t.at(0.5, 0, 16.5));
    await t.together();
    const shoot = (type, [x, y, z], way) => t.dimension.spawnEntity(Q + type, t.at(x + 0.5, y, z + 0.5)).getComponent("minecraft:projectile").shoot(way);
    for (const [kind, x] of [["brown", -7], ["warped", 0]]) shoot(`${kind}_spore_ball`, [x, 3, -25], { x: 0, y: -0.8, z: 0 });
    shoot("smoke_bomb", [0, 2, 0], { x: 0, y: -1, z: 0 });
    t.set(10, 0, 9, `${M}fire`);
    // One in four shuriken shatters
    for (const x of [22, 25, 28]) shoot("obsidian_shuriken", [x, 2, 26], { x: 0, y: -0.1, z: 1 });
    await t.wait(CLOSING - 5);
    for (const type of ["mining", "nausea", "smoke", "fire", "soul_fire"]) t.dimension.spawnEntity(`${Q}primed_${type}_tnt`, t.at(-30.5, 0, 20.5));
    shoot("wave_ball", [-14, 30, 30], { x: 0, y: 0.5, z: 0 });
    shoot("graze_ball", [14, 30, 30], { x: 0, y: 0.5, z: 0 });
    await t.wait(5);
    return { entities: t.entities().filter((one) => one.typeId.startsWith(Q)).map((one) => one.typeId.replace(Q, "")).sort(), roots: places(t, 39, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length,
        fuses: places(t, 14, [`${Q}gunpowder_fuse`], 0, 0).length, lights: places(t, 30, [`${Q}gremlin_glow`], 21, 24).length };
}, async (t, before) => {
    const player = t.player(0, 0, 16), roots = () => places(t, 39, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length, fuses = () => places(t, 14, [`${Q}gunpowder_fuse`], 0, 0), lit = () => t.entities().filter((one) => one.typeId.startsWith(`${Q}primed_`));
    t.log("before", before, "now", { entities: t.entities().filter((one) => one.typeId.startsWith(Q)).map((one) => one.typeId.replace(Q, "")).sort(), roots: roots(), fuses: fuses().length });
    t.ok(before.roots > 10 && roots() > 10, "there are no roots");
    for (const type of ["wave_ball", "graze_ball", "primed_mining_tnt", "gas_cloud"]) t.ok(before.entities.includes(type), `there was no ${type} when the world was closed`);
    await t.until(() => lit().length === 0, 100, "the TNT goes off");
    t.ok(t.entities().some((one) => one.typeId === `${Q}copper_gremlin` && one.nameTag === "Old light"), "the gremlin is gone");
    await t.until(() => places(t, 30, [`${Q}gremlin_glow`], 21, 24).length === 1, 100, "the gremlin shines");
    await t.until(() => roots() === 0, 640, "the roots wither");
    await t.wait(300);
    t.equal(fuses().filter((place) => t.dimension.getBlock(place).permutation.getState(`${Q}burning`)).length, 0, "gunpowder that burns forever");
    t.equal(t.entities().filter((one) => /ball$|gas_|primed_/.test(one.typeId)).map((one) => one.typeId).join(), "", "what never ends");
    const stuck = t.entities(`${Q}obsidian_shuriken`);
    t.equal(stuck.length, before.entities.filter((type) => type === "obsidian_shuriken").length, "shuriken in the wall");
    for (const shuriken of stuck) {
        player.teleport({ x: shuriken.location.x, y: t.at(0, 0, 0).y, z: shuriken.location.z - 0.6 });
        await t.until(() => !shuriken.isValid, 40, "somebody can still pick it up");
    }
    t.equal(t.carried(player, `${Q}obsidian_shuriken`), stuck.length, "shuriken that were picked up");
}, { ticks: 2400 });

/** The small ones wither as soon as the world is opened again, because their time also runs out while nobody is there. */
const FIGHTERS = [`${Q}ore_jock`, `${Q}graze`, ...["red", "brown", "crimson", "warped"].map((kind) => `${Q}angry_${kind}_mushling`)];
/** Each of them stands in a yard of its own with a player. */
async function fighters(t) {
    const hurt = new Map();
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity, damagingProjectile } }) => {
        if (hurtEntity.typeId === `${M}player`) hurt.set(hurtEntity.id, (hurt.get(hurtEntity.id) ?? 0) + 1);
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    const players = [];
    for (let i = 0; i < FIGHTERS.length; i++) {
        const player = t.player((i % 3) * 20 - 20, 0, Math.floor(i / 3) * 20 - 4);
        player.addEffect("regeneration", 20000, { amplifier: 4, showParticles: false });
        player.addEffect("resistance", 20000, { amplifier: 2, showParticles: false });
        players.push(player);
    }
    return { players, hits: () => players.map(({ id }) => hurt.get(id) ?? 0) };
}
restartTest("mobs in the middle of an attack", async (t) => {
    FIGHTERS.forEach((_, i) => {
        const x = (i % 3) * 20 - 20, z = Math.floor(i / 3) * 20 - 10;
        t.fill(x - 8, 0, z - 8, x + 8, 5, z + 8, `${M}bedrock`);
        t.fill(x - 7, 0, z - 7, x + 7, 5, z + 7, `${M}air`);
    });
    const { hits, players } = await fighters(t), send = (type, i) => { const mob = t.spawn(type, (i % 3) * 20 - 20, 0, Math.floor(i / 3) * 20 - 12); mob.addTag(`fights ${i}`); return mob; };
    for (const i of [0, 1]) await nameIt(t, players[i], send(FIGHTERS[i], i), `Old ${i}`);
    await t.together();
    FIGHTERS.slice(2).forEach((type, i) => send(type, i + 2));
    await t.wait(CLOSING + 100);
    t.log("hits before", hits());
}, async (t) => {
    const left = FIGHTERS.filter((_, i) => t.dimension.getEntities({ tags: [`fights ${i}`] }).length), { hits } = await fighters(t);
    t.equal(left.join(), FIGHTERS.slice(0, 2).join(), "who is still there");
    await t.wait(300);
    t.log("hits after", hits());
    t.ok(hits()[0] > 0 && hits()[1] > 0, "one of them doesn't fight any more");
}, { ...AGAIN });
