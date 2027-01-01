// The world is closed in the middle of everything, and opened again. This needs the whole add-on.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { CLOSING, restartTest } from "./harness.js";

const Q = "quality_of_life:";
const STAGES = `${Q}burning`;
const places = (t, size, types, low = -1, high = 40) => [...t.dimension.getBlocks(new BlockVolume(t.at(-size, low, -size), t.at(size, high, size)), { includeTypes: types }, true).getBlockLocationIterator()];

restartTest("a tree that grows", async (t) => {
    const player = t.player(0, 0, 12);
    const birch = t.spawn(`${Q}birch_saplinger`, 0, 0, 0);
    await t.wait(10);
    await t.together();
    player.teleport(t.at(0.5, 0, 4.5), { facingLocation: birch.location });
    t.hold(player, "minecraft:carrot", 3);
    await t.wait(2);
    t.ok(player.interactWithEntity(birch), "it takes no carrot");
    await t.wait(1);
    player.teleport(t.at(0.5, 0, 12.5));
    await t.until(() => !birch.isValid, 200, "it turns into a tree");
    await t.wait(28);
    return places(t, 16, ["minecraft:birch_log", "minecraft:birch_leaves"]).length;
}, async (t, before) => {
    t.player(0, 0, 12);
    let last = -1, now = 0;
    for (let i = 0; i < 20 && now !== last; i++) {
        last = now;
        await t.wait(30);
        now = places(t, 16, ["minecraft:birch_log", "minecraft:birch_leaves"]).length;
    }
    t.log("blocks before and after", before, now);
    t.ok(before < 600, "it was ready already");
    t.ok(now > 600, "the rest never grew");
}, { ticks: 1000 });

restartTest("a battery and its floor", async (t) => {
    t.fill(0, -1, 0, 5, -1, 5, "minecraft:iron_block");
    for (let x = -2; x <= 0; x++) t.set(x, 0, 2, `${Q}copper_wire`);
    t.set(-3, 0, 2, `${Q}battery`);
    t.set(-3, 0, 12, `${Q}tesla_coil`);
    await t.wait(4);
    for (const [x, z] of [[-3, 2]]) system.sendScriptEvent(`${Q}lightning_set`, JSON.stringify({ dimension: t.dimension.id, ...t.at(x, 0, z), charge: 100000 }));
    t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(-2.5, 1, 12.5));
    t.player(-12, 0, 2);
    const husk = t.spawn("minecraft:husk", 2, 0, 2);
    husk.nameTag = "held";
    husk.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.together();
    await t.wait(CLOSING);
    const block = t.block(-3, 0, 2);
    return { bars: block.permutation.getState(`${Q}charge`), lit: t.block(-3, 0, 12).permutation.getState(`${Q}lit`), speed: husk.isValid && husk.getComponent("minecraft:movement").currentValue };
}, async (t, before) => {
    t.player(-12, 0, 2);
    await t.wait(30);
    const cow = t.spawn("minecraft:cow", 3, 0, 3), health = t.health(cow);
    await t.wait(60);
    t.log("before", before, "the cow lost", cow.isValid ? health - t.health(cow) : "all");
    t.ok(!cow.isValid || t.health(cow) < health, "the floor is not electrified any more");
    t.equal(t.block(-3, 0, 2).permutation.getState(`${Q}charge`), before.bars, "bars of the battery");
    t.equal(t.block(-3, 0, 12).permutation.getState(`${Q}lit`), before.lit, "the coil");
    // Without the floor, whoever was held can walk
    t.fill(0, -1, 0, 5, -1, 5, "minecraft:stone");
    await t.wait(40);
    const husk = t.entities("minecraft:husk").find((entity) => entity.nameTag === "held");
    t.ok(husk, "the husk is gone");
    const from = husk.location;
    const bait = t.player(12, 0, 12);
    await t.until(() => Math.hypot(husk.location.x - from.x, husk.location.z - from.z) > 2, 200, `the husk walks again, ${husk.getComponent("minecraft:movement").currentValue}`);
    bait.disconnect();
});

restartTest("a fight with the Shroomlord", async (t) => {
    const lord = t.spawn(`${Q}shroomlord`, 0, 0, 0);
    await t.wait(2);
    lord.runCommand(`scriptevent ${Q}shroomlord_act 0`);
    lord.getComponent("minecraft:health").setCurrentValue(100);
    const player = t.player(0, 0, 9);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.together();
    await t.wait(CLOSING);
    return t.health(lord);
}, async (t, before) => {
    await t.wait(20);
    const lords = t.entities(`${Q}shroomlord`);
    t.equal(lords.length, 1, "bosses");
    t.near(t.health(lords[0]), before, 1, "his health");
    const player = t.player(0, 0, 9);
    const start = t.health(player);
    await t.until(() => !player.isValid || t.health(player) < start, 500, "he fights on");
    lords[0].kill();
    await t.until(() => t.entities(`${Q}shroomlord`).length === 0, 200, "he dies");
    await t.wait(10);
    t.ok(t.dropped(`${Q}spore_chestplate`) === 1, "he drops no chestplate");
}, { ticks: 900 });

restartTest("roots", async (t) => {
    t.player(0, 0, 14);
    await t.together();
    for (const [kind, x] of [["brown", -7], ["warped", 7]]) {
        const ball = t.dimension.spawnEntity(`${Q}${kind}_spore_ball`, t.at(x + 0.5, 3, 0.5));
        ball.getComponent("minecraft:projectile").shoot({ x: 0, y: -0.8, z: 0 });
    }
    await t.wait(CLOSING);
    return places(t, 14, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length;
}, async (t, before) => {
    t.player(0, 0, 14);
    const count = () => places(t, 14, [`${Q}slowing_roots`, `${Q}thorny_roots`], 0, 2).length;
    t.log("before", before, "after", count());
    t.ok(before > 10 && count() > 10, "there are no roots");
    await t.until(() => count() === 0, 640, "they wither");
}, { ticks: 900 });

restartTest("the light of a gremlin", async (t) => {
    t.fill(-6, 20, -6, 6, 20, 6, "minecraft:stone");
    t.fill(-6, 21, -6, 6, 24, 6, "minecraft:glass");
    t.fill(-5, 21, -5, 5, 24, 5, "minecraft:air");
    t.player(0, 0, 0, { mode: GameMode.Creative });
    for (const x of [-3, 3]) t.spawn(`${Q}copper_gremlin`, x, 21, 0).nameTag = x < 0 ? "named" : "";
    await t.together();
    await t.wait(CLOSING);
    return places(t, 6, [`${Q}gremlin_glow`], 21, 24).length;
}, async (t, before) => {
    t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(40);
    const lights = places(t, 6, [`${Q}gremlin_glow`], 21, 24).length, left = t.entities(`${Q}copper_gremlin`).length;
    t.log("lights before", before, "after", lights, "gremlins", left);
    t.ok(left >= 1, "the one with a name is gone");
    t.ok(lights >= 1 && lights <= left, "lights that belong to nobody");
    for (const gremlin of t.entities(`${Q}copper_gremlin`)) gremlin.remove();
    await t.wait(20);
    t.equal(places(t, 6, [`${Q}gremlin_glow`], 21, 24).length, 0, "lights that stayed");
});

restartTest("smoke, lit TNT and gunpowder", async (t) => {
    t.player(0, 0, 16);
    t.fill(10, -1, -14, 10, -1, 8, "minecraft:obsidian");
    for (let z = -12; z <= 8; z++) t.set(10, 0, z, `${Q}gunpowder_fuse`);
    await t.together();
    const bomb = t.dimension.spawnEntity(`${Q}smoke_bomb`, t.at(0.5, 2, 0.5));
    bomb.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    t.set(10, 0, 9, "minecraft:fire");
    await t.wait(CLOSING - 5);
    t.dimension.spawnEntity(`${Q}primed_mining_tnt`, t.at(-20.5, 0, 0.5));
    await t.wait(5);
    return places(t, 14, [`${Q}gunpowder_fuse`], 0, 0).length;
}, async (t, before) => {
    t.player(0, 0, 16);
    const fuses = () => places(t, 14, [`${Q}gunpowder_fuse`], 0, 0);
    t.log("powder before", before, "after", fuses().length, "clouds", t.entities(`${Q}gas_cloud`).length, "TNT", t.entities(`${Q}primed_mining_tnt`).length);
    await t.until(() => t.entities(`${Q}primed_mining_tnt`).length === 0, 100, "the TNT goes off");
    await t.until(() => t.entities(`${Q}gas_cloud`).length === 0, 400, "the smoke goes away");
    await t.wait(100);
    const burning = fuses().filter((place) => t.dimension.getBlock(place).permutation.getState(STAGES));
    t.log("powder at the end", fuses().length, "that still burns", burning.length);
    t.equal(burning.length, 0, "gunpowder that burns forever");
}, { ticks: 900 });

restartTest("things that fly", async (t) => {
    const player = t.player(0, 0, -20, { name: "flyer" });
    t.fill(-3, 0, 2, 3, 4, 2, "minecraft:oak_planks");
    await t.wait(5);
    system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 0, charge: 3, damage: 7 }));
    await t.wait(5);
    player.setRotation({ x: -30, y: 180 });
    await t.together();
    // One in four shuriken shatters.
    for (const [type, x] of [["obsidian_shuriken", -2], ["obsidian_shuriken", 0], ["obsidian_shuriken", 2], ["graze_ball", 14], ["wave_ball", -14]]) {
        const ball = t.dimension.spawnEntity(Q + type, t.at(x + 0.5, 2, -2));
        ball.getComponent("minecraft:projectile").shoot({ x: 0, y: -0.1, z: 1 });
    }
    const wall = t.spawn(`${Q}shulker_bullet`, 20, 3, -10);
    wall.getComponent("minecraft:projectile")?.shoot({ x: 0, y: 0, z: 0.1 });
    await t.wait(CLOSING - 8);
    t.spawn(`${Q}wave_ball`, -14, 30, 10);
    player.useItemInSlot(0);
    await t.wait(1);
    player.stopUsingItem();
    await t.wait(7);
    return { id: player.id, flying: t.entities(`${Q}thors_hammer`).length, left: t.entities().map((entity) => entity.typeId) };
}, async (t, before) => {
    const player = t.player(0, 0, -20, { name: "flyer" });
    await t.wait(60);
    const inventory = player.getComponent("minecraft:inventory").container;
    const held = [];
    for (let i = 0; i < inventory.size; i++) if (inventory.getItem(i)) held.push(inventory.getItem(i).typeId);
    t.log("before", before, "the same player", player.id === before.id, "has", held, "left", t.entities().map((entity) => entity.typeId));
    t.ok(before.flying === 1, "no hammer was in the air");
    for (const type of ["wave_ball", "shulker_bullet"]) t.ok(before.left.includes(Q + type), `no ${type} was in the air`);
    t.equal(t.entities(`${Q}thors_hammer`).length, 0, "hammers in the air without an owner");
    if (player.id === before.id) t.ok(held.some((type) => type.startsWith(`${Q}thors_hammer`)), "the hammer is lost");
    await t.wait(200);
    // Shuriken stay where they stick until somebody picks them up.
    const left = (list) => list.filter((type) => type.startsWith(Q)).join(" "), stuck = t.entities(`${Q}obsidian_shuriken`);
    t.equal(left(t.entities().map((entity) => entity.typeId)), left(before.left.filter((type) => type.endsWith("shuriken"))), "what stays");
    for (const shuriken of stuck) {
        player.teleport({ x: shuriken.location.x, y: t.at(0, 0, 0).y, z: shuriken.location.z - 0.6 });
        await t.until(() => !shuriken.isValid, 40, "somebody can still pick it up");
    }
    t.equal(t.carried(player, `${Q}obsidian_shuriken`), stuck.length, "shuriken that were picked up");
});

restartTest("tame goats", async (t) => {
    const player = t.player(0, 0, 0, { name: "goatherd" });
    for (const [name, x, health] of [["follows", 3, 17], ["stays", -3, 25]]) {
        const goat = t.spawn("minecraft:goat", x, 0, 0);
        await t.wait(3);
        goat.getComponent("minecraft:tameable").tame(player);
        await t.wait(3);
        goat.nameTag = name;
        goat.triggerEvent(`${Q}goat_${name}`);
        goat.getComponent("minecraft:health").setCurrentValue(health);
    }
    const wolf = t.spawn("minecraft:wolf", 0, 0, 3);
    await t.wait(3);
    wolf.getComponent("minecraft:tameable").tame(player);
    await t.together();
    return player.id;
}, async (t, before) => {
    const player = t.player(0, 0, 0, { name: "goatherd" });
    await t.wait(20);
    const goats = ["follows", "stays"].map((name) => t.entities("minecraft:goat").find((goat) => goat.nameTag === name));
    t.ok(goats.every((goat) => goat), "they are gone");
    for (const one of [...goats, ...t.entities("minecraft:wolf")]) t.log(one.typeId, ["tameable", "is_tamed"].map((name) => { const c = one.getComponent(`minecraft:${name}`); return [name, c?.isTamed, c?.tamedToPlayerId, c?.tamedToPlayer?.name, one.hasComponent(`minecraft:${name}`)]; }), before, player.id);
    for (const goat of goats) {
        t.equal(goat.getProperty(`${Q}goat`), goat.nameTag, "what it does");
        t.equal(goat.getComponent("minecraft:health").effectiveMax, 30, "its health at most");
    }
    t.equal(goats.map((goat) => t.health(goat)).join(), "17,25", "health");
    t.log("the same player", player.id === before);
    goats[1].triggerEvent("minecraft:born_default");
    await t.wait(3);
    t.equal(goats[1].getProperty(`${Q}goat`), "follows", "it is still tame for the game");
    // What spares pets knows that goats can be some too
    const own = t.spawn("minecraft:goat", 0, 0, 5), cow = t.spawn("minecraft:cow", 2, 0, 5), wild = t.spawn("minecraft:goat", -2, 0, 5);
    await t.wait(3);
    own.getComponent("minecraft:tameable").tame(player);
    await t.wait(3);
    own.triggerEvent(`${Q}goat_stays`);
    const ball = t.dimension.spawnEntity(`${Q}wave_ball`, t.at(1.5, 3, 5.5)), shot = ball.getComponent("minecraft:projectile");
    shot.owner = player;
    shot.shoot({ x: 0, y: -0.5, z: 0 });
    await t.wait(30);
    t.ok(t.health(cow) < 10 && t.health(wild) < 10, `a wave ball hurts others: ${t.health(cow)} ${t.health(wild)}`);
    t.equal(t.health(own), 30, "but not the goat of its owner");
    for (const other of [cow, wild]) other.remove();
    const husk = t.spawn("minecraft:husk", 8, 0, 0);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.until(() => !husk.isValid || t.health(husk) < 20, 200, "it still rams");
});
