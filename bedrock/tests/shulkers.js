import { ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const BULLET = "quality_of_life:shulker_bullet", CARTRIDGE = "quality_of_life:shulker_cartridge";
const short = (v) => [v.x, v.y, v.z].map((n) => Math.round(n * 100) / 100);

/** Somebody who stays where they are. */
function still(t, type, x, y, z) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    return mob;
}

/** Writes down everybody who is hurt on the land of this test. */
function hurts(t) {
    const list = [];
    const listener = world.afterEvents.entityHurt.subscribe((e) => {
        if (e.hurtEntity.isValid && Math.hypot(e.hurtEntity.location.x - t.origin.x, e.hurtEntity.location.z - t.origin.z) < 60) list.push({ who: e.hurtEntity.id, type: e.hurtEntity.typeId, damage: e.damage, cause: e.damageSource.cause, by: e.damageSource.damagingEntity?.typeId });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    return list;
}

/** Throws a bullet into a direction and returns it. Simulated players look straight ahead again soon, so this turns them at the last moment. */
async function toss(t, player, pitch, yaw) {
    player.setItem(new ItemStack(BULLET, 16), 0, true);
    await t.wait(3);
    player.setRotation({ x: pitch, y: yaw });
    player.useItemInSlot(0);
    await t.wait(1);
    return t.entities(BULLET)[0];
}

test("shulkers drop cartridges, and shells as before", async (t) => {
    const counts = [];
    let shells = 0;
    for (let i = 0; i < 14; i++) {
        const before = t.dropped(CARTRIDGE);
        t.spawn("minecraft:shulker", 0, 0, 0).kill();
        await t.wait(4);
        counts.push(t.dropped(CARTRIDGE) - before);
        shells = t.dropped("minecraft:shulker_shell");
    }
    t.log("cartridges", counts, "shells", shells);
    t.ok(counts.every((n) => n === 1 || n === 2) && counts.includes(1) && counts.includes(2), `one or two each time: ${counts}`);
    t.ok(shells > 0, "shells");
});

test("a bullet follows a monster around", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const husk = still(t, "minecraft:husk", 1, 0, 14);
    const cow = still(t, "minecraft:cow", -2, 0, 12);
    await t.wait(5);
    const list = hurts(t);
    // A little beside both of them. The cow is closer to the crosshair, but it doesn't do anything.
    const bullet = await toss(t, player, 0, 3);
    t.ok(bullet, "it flies");
    t.equal(t.held(player).amount, 15, "it is used up");
    const way = [];
    for (let i = 0; i < 40 && bullet.isValid; i++, await t.wait(1)) way.push(short(t.relative(bullet.location)));
    t.log("way", way.filter((_, i) => i % 3 === 0));
    await t.until(() => list.length, 20, "the husk is hit");
    t.equal(list[0].who, husk.id, "who is hit");
    // Husks are a little protected.
    t.near(list[0].damage, 4, 0.5, "damage");
    t.equal(list[0].by, "minecraft:player", "whose attack it is");
    t.near(husk.getEffect("levitation")?.duration ?? 0, 200, 5, "it floats up for ten seconds");
    t.equal(husk.getEffect("levitation")?.amplifier, 0, "strength");
    await t.wait(40);
    t.ok(t.relative(husk.location).y > 1, `it is ${t.relative(husk.location).y} blocks up`);
    t.equal(t.health(cow), 10, "the cow is safe");
    t.equal(list.length, 1, "nobody else is hurt");
});

test("a bullet turns around for somebody who moves", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const husk = still(t, "minecraft:husk", 0, 0, 12);
    await t.wait(3);
    const bullet = await toss(t, player, 0, 0);
    await t.wait(5);
    husk.teleport(t.at(8.5, 3, 2.5));
    husk.addEffect("slow_falling", 200);
    await t.until(() => t.health(husk) < 20, 60, "it still gets there");
    t.ok(!bullet.isValid, "it is used up");
});

test("a bullet hits what it is thrown at, and flies through friends", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const wolf = still(t, "minecraft:wolf", 0, 0, 4), cow = still(t, "minecraft:cow", 0, 0, 9);
    wolf.getComponent("minecraft:tameable").tame(player);
    await t.wait(5);
    await toss(t, player, 5, 0);
    await t.until(() => t.health(cow) < 10, 40, "the cow is hit");
    t.ok(cow.getEffect("levitation"), "and floats");
    t.equal(wolf.getEffect("levitation"), undefined, "the pet doesn't");
});

test("a bullet bursts at walls and after five seconds", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    t.fill(-2, 0, 8, 2, 4, 8, "minecraft:glass");
    await t.wait(2);
    let bullet = await toss(t, player, 0, 0);
    const places = [bullet.location];
    for (let i = 0; i < 5; i++) await t.wait(1), places.push(bullet.location);
    t.near((places[5].z - places[1].z) / 4, 0.8, 0.01, "speed");
    t.near(places[5].y, places[0].y, 0.01, "it doesn't fall");
    await t.until(() => !bullet.isValid, 20, "it bursts at the wall");
    t.equal(t.count(-2, 0, 8, 2, 4, 8, "minecraft:glass"), 25, "the wall is still there");
    bullet = await toss(t, player, -60, 180);
    const start = system.currentTick;
    await t.until(() => !bullet.isValid, 130, "it bursts by itself");
    t.near(system.currentTick - start, 100, 3, "time");
});

test("bullets need a little time in between", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    await toss(t, player, -60, 180);
    for (let i = 0; i < 4; i++) player.useItemInSlot(0), await t.wait(1);
    t.equal(t.entities(BULLET).length, 1, "only one");
    await t.wait(10);
    player.useItemInSlot(0);
    await t.wait(2);
    t.equal(t.entities(BULLET).length, 2, "and then another one");
});

test("one hit stops a bullet, and a shield too", async (t) => {
    const player = t.player(0, 0, 0), other = t.player(0, 0, 9);
    await t.wait(10);
    t.wear(other, "Offhand", "minecraft:shield");
    other.lookAtEntity(player);
    other.isSneaking = true;
    await t.wait(15);
    const first = await toss(t, player, 0, 0);
    await t.until(() => !first.isValid, 30, "it gets there");
    t.log("with a shield", t.health(other), other.getEffect("levitation")?.duration);
    t.equal(t.health(other), 20, "the shield stops it");
    t.equal(other.getEffect("levitation"), undefined, "nobody floats");
    other.isSneaking = false;
    await t.wait(20);
    const second = await toss(t, player, 0, 0);
    await t.wait(7);
    const before = second.isValid && short(t.relative(second.location));
    second.applyDamage(1);
    await t.wait(2);
    t.log("stopped at", before);
    t.ok(!second.isValid, "a hit stops it");
    t.equal(t.health(other), 20, "nobody is hurt");
});

test("a bullet doesn't make more shulkers", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const shulker = t.spawn("minecraft:shulker", 0, 0, 8);
    await t.wait(10);
    for (let i = 0; i < 4; i++) {
        await toss(t, player, 5, 0);
        await t.wait(25);
    }
    t.log("shulkers", t.entities("minecraft:shulker").length, "health", shulker.isValid && t.health(shulker));
    t.ok(t.entities("minecraft:shulker").length <= 1, "still one");
});

test("a bullet needs a line of sight and no wall", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const husk = still(t, "minecraft:husk", 3, 0, 14);
    t.fill(1, 0, 10, 6, 4, 10, "minecraft:stone");
    await t.wait(5);
    const bullet = await toss(t, player, 0, 0);
    await t.wait(10);
    t.near(bullet.location.x, player.location.x, 0.05, "it flies straight ahead");
    await t.wait(20);
    t.equal(t.health(husk), 20, "nobody is hurt");
});

test("a breeze throws bullets back", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const breeze = still(t, "minecraft:breeze", 0, 0, 9);
    await t.wait(5);
    player.setItem(new ItemStack(BULLET, 16), 0, true);
    await t.wait(3);
    player.lookAtEntity(breeze);
    player.useItemInSlot(0);
    const way = [];
    for (let i = 0; i < 25; i++) {
        await t.wait(1);
        const [bullet] = t.entities(BULLET);
        if (bullet) way.push(Math.round(t.relative(bullet.location).z * 10) / 10);
    }
    t.log("way", way, "health", t.health(breeze));
    t.ok(way.some((z, i) => i && z < way[i - 1] - 0.2), "it flies back");
    t.equal(t.health(breeze), 30, "the breeze is not hurt");
});

test("bullets work in peaceful worlds", async (t) => {
    t.cleanup.push(() => t.dimension.runCommand("difficulty normal"));
    t.dimension.runCommand("difficulty peaceful");
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const cow = still(t, "minecraft:cow", 0, 0, 8);
    await t.wait(5);
    await toss(t, player, 3, 0);
    await t.until(() => t.health(cow) < 10, 40, "the cow is hit");
    t.near(t.health(cow), 6, 0.1, "its health");
    t.ok(cow.getEffect("levitation"), "it floats");
}, { alone: true });

test("a bullet knows who attacked the player", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const calm = still(t, "minecraft:enderman", 1, 0, 9), angry = still(t, "minecraft:iron_golem", -2, 0, 12);
    await t.wait(3);
    const list = hurts(t);
    const first = await toss(t, player, 0, 0);
    await t.wait(8);
    t.near(first.location.x, player.location.x, 0.05, "nobody has done anything yet");
    await t.wait(40);
    const hurt = player.applyDamage(1, { cause: "entityAttack", damagingEntity: angry });
    await t.wait(10);
    t.log("hurt", hurt, list, "player", short(t.relative(player.location)), "golem", short(t.relative(angry.location)), short(angry.getAABB().extent), "enderman", short(t.relative(calm.location)));
    const second = await toss(t, player, 0, 0);
    const way = [];
    for (let i = 0; i < 40 && second.isValid; i++, await t.wait(1)) if (i % 2 === 0) way.push(short(t.relative(second.location)));
    t.log("way", way, "golem", t.health(angry), angry.getEffect("levitation")?.duration);
    t.ok(t.health(angry) < 100, "it follows whoever hurt the player");
    t.equal(t.health(calm), 40, "the other one is safe");
});

test("a bullet follows the dragon", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    const dragon = t.spawn("minecraft:ender_dragon", 0, 8, 16);
    await t.wait(3);
    // It never stays anywhere.
    const place = dragon.location;
    const hold = system.runInterval(() => dragon.isValid && dragon.teleport(place), 1);
    t.cleanup.push(() => system.clearRun(hold));
    const before = t.health(dragon);
    const { center, extent } = dragon.getAABB();
    player.setItem(new ItemStack(BULLET, 16), 0, true);
    await t.wait(3);
    const eye = { x: player.location.x, y: player.location.y + 1.62, z: player.location.z };
    player.setRotation({ x: -Math.atan2(center.y - eye.y, Math.hypot(center.x - eye.x, center.z - eye.z)) * 180 / Math.PI, y: -Math.atan2(center.x - eye.x, center.z - eye.z) * 180 / Math.PI });
    player.useItemInSlot(0);
    const way = [], events = [];
    const a = world.afterEvents.entityHurt.subscribe((e) => events.push(["hurt", e.hurtEntity.isValid && e.hurtEntity.typeId, e.damage, e.damageSource.cause, e.damageSource.damagingEntity?.typeId]));
    const b = world.afterEvents.projectileHitEntity.subscribe((e) => events.push(["hit", e.projectile?.typeId, e.getEntityHit().entity?.typeId, short(t.relative(e.location))]));
    const c = world.beforeEvents.entityRemove.subscribe((e) => events.push(["remove", e.removedEntity.typeId, short(t.relative(e.removedEntity.location))]));
    const d = world.afterEvents.projectileHitBlock.subscribe((e) => events.push(["block", e.projectile?.typeId, e.getBlockHit().block.typeId]));
    t.cleanup.push(() => { world.afterEvents.entityHurt.unsubscribe(a); world.afterEvents.projectileHitEntity.unsubscribe(b); world.beforeEvents.entityRemove.unsubscribe(c); world.afterEvents.projectileHitBlock.unsubscribe(d); });
    for (let i = 0; i < 40; i++) {
        await t.wait(1);
        const [bullet] = t.entities(BULLET);
        if (bullet) way.push(short(t.relative(bullet.location)));
    }
    t.log("events", events);
    t.log("dragon", short(t.relative(center)), short(extent), before, t.health(dragon), "way", way);
    t.ok(t.health(dragon) < before, "it is hurt");
    dragon.remove();
}, { dimension: "the_end", alone: true });

test("the recipe is there", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(5);
    t.equal(player.runCommand(`recipe give @s ${BULLET}`).successCount, 1, "recipe");
});
