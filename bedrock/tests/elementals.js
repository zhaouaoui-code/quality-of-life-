import { Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const short = (v) => (v ? [v.x, v.y, v.z].map((n) => Math.round(n * 1000) / 1000) : v);

test("rays down", async (t) => {
    const rows = [["minecraft:stone", {}], ["minecraft:white_carpet", {}], ["minecraft:smooth_stone_slab", {}], ["minecraft:oak_stairs", {}], ["minecraft:snow_layer", { height: 0 }], ["minecraft:snow_layer", { height: 6 }],
        ["minecraft:oak_fence", {}], ["minecraft:short_grass", {}], ["minecraft:water", {}], ["minecraft:farmland", {}], ["minecraft:glass_pane", {}], ["minecraft:torch", {}], ["minecraft:chest", {}], ["minecraft:oak_leaves", {}], ["minecraft:grass_path", {}], ["minecraft:pale_moss_carpet", {}], ["minecraft:moss_carpet", {}], ["minecraft:leaf_litter", {}], ["minecraft:red_mushroom", {}]];
    rows.forEach(([type, states], i) => t.set(-9 + i, 0, 0, type, states));
    t.fill(-9, 2, 2, 9, 2, 2, "minecraft:stone");
    await t.wait(3);
    const look = (x, y, z, d = 4) => {
        const hit = t.dimension.getBlockFromRay(t.at(x + 0.5, y, z + 0.5), { x: 0, y: -1, z: 0 }, { maxDistance: d, includePassableBlocks: false, includeLiquidBlocks: false });
        return hit && [hit.block.typeId.slice(10), hit.face, short(hit.faceLocation), hit.block.location.y - t.origin.y];
    };
    rows.forEach(([type], i) => t.log(type, "from 2", look(-9 + i, 2, 0), "from 1", look(-9 + i, 1, 0), "from .999", look(-9 + i, 0.999, 0), "from .3", look(-9 + i, 0.3, 0)));
    t.log("inside of stone", look(0, 2.9, 2), look(0, 2.5, 2), "from its top", look(0, 3, 2), "just above", look(0, 3.001, 2));
});

test("projectiles", async (t) => {
    const player = t.player(0, 0, -10);
    await t.wait(10);
    for (const type of ["test_empty", "test_ignore", "test_many"]) {
        const cow = t.spawn("minecraft:cow", 0, 0, 0);
        const pig = t.spawn("minecraft:pig", 0, 0, 3);
        for (const e of [cow, pig]) e.addEffect("slowness", 2000, { amplifier: 250 });
        await t.wait(5);
        const hits = [];
        const a = world.afterEvents.projectileHitEntity.subscribe((e) => hits.push(["entity", e.getEntityHit()?.entity?.typeId, short(t.relative(e.location)), e.projectile?.isValid, e.source?.typeId]));
        const b = world.afterEvents.projectileHitBlock.subscribe((e) => hits.push(["block", e.getBlockHit()?.block?.typeId, e.getBlockHit()?.face, short(e.getBlockHit()?.faceLocation), short(t.relative(e.location)), e.projectile?.isValid]));
        const ball = t.dimension.spawnEntity(`quality_of_life:${type}`, t.at(0.5, 0.6, -5));
        const shot = ball.getComponent("minecraft:projectile");
        shot.owner = player;
        shot.shoot({ x: 0, y: 0, z: 0.8 });
        const way = [];
        for (let i = 0; i < 20; i++) {
            way.push(ball.isValid ? [...short(t.relative(ball.location)), ...short(ball.getVelocity())] : "gone");
            await t.wait(1);
        }
        t.log(type, way, "hits", hits, "health", cow.isValid && t.health(cow), pig.isValid && t.health(pig));
        world.afterEvents.projectileHitEntity.unsubscribe(a);
        world.afterEvents.projectileHitBlock.unsubscribe(b);
        for (const e of [cow, pig, ball]) if (e.isValid) e.remove();
    }
    const ball = t.dimension.spawnEntity("quality_of_life:test_empty", t.at(5.5, 3, -5));
    ball.getComponent("minecraft:projectile").shoot({ x: 0, y: 0, z: 0.8 });
    await t.wait(3);
    const before = short(ball.getVelocity());
    ball.clearVelocity();
    ball.applyImpulse({ x: 0.5, y: 0.5, z: 0 });
    const after = [];
    for (let i = 0; i < 5; i++) {
        after.push([short(t.relative(ball.location)), short(ball.getVelocity())]);
        await t.wait(1);
    }
    t.log("steering", before, after);
    ball.getComponent("minecraft:projectile").shoot({ x: 0, y: 0, z: -0.8 });
    const again = [];
    for (let i = 0; i < 4; i++) {
        again.push([short(t.relative(ball.location)), short(ball.getVelocity())]);
        await t.wait(1);
    }
    t.log("shot again", again);
});

test("throwing balls", async (t) => {
    t.fill(-4, 0, -12, 4, 8, 20, "minecraft:air");
    t.fill(-4, 0, 4, 0, 6, 30, "minecraft:water");
    for (const [x, type, pitch] of [[-2, "graze_ball", 0], [-2, "wave_ball", 0], [3, "graze_ball", 0], [3, "wave_ball", 0]]) {
        const player = t.player(x, 3, x < 0 ? 6 : 0);
        player.addEffect("slow_falling", 2000);
        await t.wait(5);
        player.setItem(new ItemStack(`quality_of_life:${type}`, 8), 0, true);
        player.setRotation({ x: pitch, y: 0 });
        await t.wait(3);
        const spawned = [];
        const s = world.afterEvents.entitySpawn.subscribe((e) => { if (e.entity.typeId === `quality_of_life:${type}`) spawned.push([e.entity, e.cause, e.entity.getComponent("minecraft:projectile")?.owner?.typeId, short(e.entity.getVelocity())]); });
        const from = t.relative(player.location);
        const result = player.useItemInSlot(0);
        await t.wait(1);
        world.afterEvents.entitySpawn.unsubscribe(s);
        const ball = spawned[0]?.[0];
        const way = [];
        for (let i = 0; i < 14; i++) {
            way.push(ball?.isValid ? [...short(t.relative(ball.location)), ...short(ball.getVelocity()), ball.isInWater] : "gone");
            await t.wait(1);
        }
        t.log(type, "at", x, result, "from", short(from), "spawned", spawned.length, spawned[0]?.slice(1), "left", t.held(player)?.amount, way);
        player.disconnect();
    }
});

test("damage", async (t) => {
    const player = t.player(0, 0, 0);
    const graze = t.spawn("quality_of_life:graze", 0, 0, 6);
    await t.wait(10);
    const listener = world.afterEvents.entityHurt.subscribe((e) => { if (e.hurtEntity.dimension.id === t.dimension.id && Math.abs(e.hurtEntity.location.x - t.origin.x) < 30) t.log("hurt", e.hurtEntity.typeId, e.damage, e.damageSource.cause, e.damageSource.damagingEntity?.typeId, e.damageSource.damagingProjectile?.typeId); });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    const causes = [["entityAttack with", { cause: EntityDamageCause.entityAttack, damagingEntity: graze }], ["entityAttack without", { cause: EntityDamageCause.entityAttack }], ["projectile with", { cause: EntityDamageCause.projectile, damagingEntity: graze }],
        ["magic with", { cause: EntityDamageCause.magic, damagingEntity: graze }], ["magic without", { cause: EntityDamageCause.magic }], ["drowning with", { cause: EntityDamageCause.drowning, damagingEntity: graze }], ["override", { cause: EntityDamageCause.override, damagingEntity: graze }],
        ["fallingBlock", { cause: EntityDamageCause.fallingBlock, damagingEntity: graze }], ["none with", { cause: EntityDamageCause.none, damagingEntity: graze }], ["entityExplosion with", { cause: EntityDamageCause.entityExplosion, damagingEntity: graze }], ["contact with", { cause: EntityDamageCause.contact, damagingEntity: graze }]];
    for (const [name, options] of causes) {
        const ball = t.dimension.spawnEntity("quality_of_life:test_ignore", t.at(0.5, 5, 9));
        for (const victim of [player, t.spawn("minecraft:cow", 4, 0, 0), t.spawn("minecraft:husk", -4, 0, 0)]) {
            const health = t.health(victim);
            const at = victim.location;
            const result = victim.applyDamage(4, options);
            const v0 = short(victim.getVelocity());
            await t.wait(1);
            const v1 = short(victim.getVelocity());
            await t.wait(4);
            t.log(name, victim.typeId, result, "lost", health - t.health(victim), "velocity", v0, v1, "moved", short({ x: victim.location.x - at.x, y: victim.location.y - at.y, z: victim.location.z - at.z }));
            if (victim !== player) victim.remove();
        }
        if (ball.isValid) ball.remove();
        await t.wait(8);
        player.getComponent("minecraft:health").resetToMaxValue();
        player.teleport(t.at(0.5, 0, 0.5));
    }
    const ball = t.dimension.spawnEntity("quality_of_life:test_ignore", t.at(0.5, 1, 9));
    ball.getComponent("minecraft:projectile").owner = graze;
    player.applyDamage(4, { damagingProjectile: ball, damagingEntity: graze });
    await t.wait(5);
    t.log("with a projectile", t.health(player));
    await t.wait(15);
    player.getComponent("minecraft:health").resetToMaxValue();
    t.wear(player, "Offhand", "minecraft:shield");
    player.lookAtEntity(graze);
    player.isSneaking = true;
    await t.wait(20);
    for (const [name, options] of [["entity", { cause: EntityDamageCause.entityAttack, damagingEntity: graze }], ["projectile cause", { cause: EntityDamageCause.projectile, damagingEntity: graze }], ["projectile", { damagingProjectile: ball, damagingEntity: graze }], ["only projectile", { damagingProjectile: ball }]]) {
        const result = player.applyDamage(4, options);
        await t.wait(2);
        t.log("shield", name, result, "health", t.health(player), "sneaks", player.isSneaking);
        await t.wait(18);
        player.getComponent("minecraft:health").resetToMaxValue();
    }
});

test("pushing", async (t) => {
    for (const [type, mode] of [["player", 0], ["player", 1], ["minecraft:villager_v2", 0], ["minecraft:villager_v2", 1], ["quality_of_life:graze", 1], ["minecraft:iron_golem", 0], ["minecraft:iron_golem", 1]]) {
        const victim = type === "player" ? t.player(0, 0, 0) : t.spawn(type, 0, 0, 0);
        await t.wait(15);
        const from = victim.location;
        if (mode === 0) victim.applyKnockback({ x: 0.35, z: 0 }, 0.5);
        else {
            victim.clearVelocity();
            victim.applyImpulse({ x: 0.35, y: 0.5, z: 0 });
        }
        const way = [];
        for (let i = 0; i < 20; i++) {
            way.push(short({ x: victim.location.x - from.x, y: victim.location.y - from.y, z: victim.location.z - from.z }).slice(0, 2));
            await t.wait(1);
        }
        t.log(type, mode ? "impulse" : "knockback", "highest", Math.max(...way.map((w) => w[1])), way);
        if (type === "player") victim.disconnect();
        else victim.remove();
        await t.wait(3);
    }
});

test("jumping like a graze", async (t) => {
    for (const [forward, jump] of [[0, 0.78], [0.25, 0.78], [0.25, 0.36]]) {
        const graze = t.spawn("quality_of_life:graze", 0, 0, 0);
        await t.wait(15);
        const from = graze.location;
        graze.applyImpulse({ x: 0, y: jump, z: forward });
        const way = [];
        for (let i = 0; i < 40; i++) {
            way.push([...short({ x: 0, y: graze.location.y - from.y, z: graze.location.z - from.z }).slice(1), graze.isOnGround ? 1 : 0]);
            await t.wait(1);
        }
        t.log("jump", forward, jump, "highest", Math.max(...way.map((w) => w[0])), way);
        graze.remove();
    }
});

test("shulkers and mobs", async (t) => {
    const shulker = t.spawn("minecraft:shulker", 0, 0, 0);
    await t.wait(5);
    const spawned = [];
    const s = world.afterEvents.entitySpawn.subscribe((e) => spawned.push([e.entity.typeId, e.cause]));
    shulker.kill();
    await t.wait(30);
    t.dimension.runCommand(`summon minecraft:guardian ${t.at(3, 0, 3).x} ${t.at(3, 0, 3).y} ${t.at(3, 0, 3).z}`);
    await t.wait(3);
    world.afterEvents.entitySpawn.unsubscribe(s);
    t.log("spawned", spawned);
    for (const name of ["mansion", "minecraft:mansion", "woodland_mansion", "minecraft:woodland_mansion", "monument", "ocean_monument", "minecraft:monument"]) {
        try {
            const at = t.at(0, 0, 0);
            t.log("place", name, t.dimension.runCommand(`place structure ${name} ${at.x} ${at.y} ${at.z}`).successCount);
        } catch (error) { t.log("place", name, String(error)); }
        try { t.log("locate", name, t.dimension.runCommand(`locate structure ${name}`).successCount); } catch (error) { t.log("locate", name, String(error)); }
    }
});
