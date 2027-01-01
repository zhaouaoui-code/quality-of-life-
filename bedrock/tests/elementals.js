import { Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const short = (v) => (v ? [v.x, v.y, v.z].map((n) => Math.round(n * 1000) / 1000) : v);

test("damage", async (t) => {
    const player = t.player(0, 0, 0);
    const graze = t.spawn("quality_of_life:graze", 0, 0, 6);
    await t.wait(10);
    const listener = world.afterEvents.entityHurt.subscribe((e) => { if (e.hurtEntity.dimension.id === t.dimension.id && Math.abs(e.hurtEntity.location.x - t.origin.x) < 30) t.log("hurt", e.hurtEntity.typeId, e.damage, e.damageSource.cause, e.damageSource.damagingEntity?.typeId, e.damageSource.damagingProjectile?.typeId); });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    const causes = [["entityAttack and push!", { cause: EntityDamageCause.entityAttack, damagingEntity: graze }], ["blockExplosion with", { cause: EntityDamageCause.blockExplosion, damagingEntity: graze }], ["sonicBoom with", { cause: EntityDamageCause.sonicBoom, damagingEntity: graze }], ["thorns with", { cause: EntityDamageCause.thorns, damagingEntity: graze }], ["stalagmite with", { cause: EntityDamageCause.stalagmite, damagingEntity: graze }], ["entityAttack with", { cause: EntityDamageCause.entityAttack, damagingEntity: graze }], ["entityAttack without", { cause: EntityDamageCause.entityAttack }], 
        ["magic with", { cause: EntityDamageCause.magic, damagingEntity: graze }], ["magic without", { cause: EntityDamageCause.magic }], ["drowning with", { cause: EntityDamageCause.drowning, damagingEntity: graze }], ["override", { cause: EntityDamageCause.override, damagingEntity: graze }],
        ["fallingBlock", { cause: EntityDamageCause.fallingBlock, damagingEntity: graze }], ["none with", { cause: EntityDamageCause.none, damagingEntity: graze }], ["entityExplosion with", { cause: EntityDamageCause.entityExplosion, damagingEntity: graze }], ["contact with", { cause: EntityDamageCause.contact, damagingEntity: graze }]];
    for (const [name, options] of causes) {
        const ball = t.dimension.spawnEntity("quality_of_life:test_ignore", t.at(0.5, 5, 9));
        for (const victim of [player, t.spawn("minecraft:cow", 4, 0, 0), t.spawn("minecraft:husk", -4, 0, 0)]) {
            const health = t.health(victim);
            const at = victim.location;
            const result = victim.applyDamage(4, options);
            if (name.endsWith("!")) { victim.clearVelocity(); victim.applyImpulse({ x: 0, y: 0.2, z: 0.1 }); }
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
    for (const [name, options] of [["entity", { cause: EntityDamageCause.entityAttack, damagingEntity: graze }], ["projectile", { damagingProjectile: ball, damagingEntity: graze }], ["only projectile", { damagingProjectile: ball }]]) {
        const result = player.applyDamage(4, options);
        await t.wait(2);
        t.log("shield", name, result, "health", t.health(player), "sneaks", player.isSneaking);
        await t.wait(18);
        player.getComponent("minecraft:health").resetToMaxValue();
    }
});


test("stopping a bullet", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const way of ["attackEntity", "attack", "arrow", "damage"]) {
        const ball = t.dimension.spawnEntity("quality_of_life:test_hurt", t.at(0.5, 1, 2.5));
        const shot = ball.getComponent("minecraft:projectile");
        shot.owner = player;
        shot.shoot({ x: 0, y: 0, z: 0.001 });
        await t.wait(8);
        const events = [];
        const a = world.afterEvents.entityHitEntity.subscribe((e) => events.push(["hit", e.hitEntity?.typeId]));
        const b = world.afterEvents.entityHurt.subscribe((e) => events.push(["hurt", e.hurtEntity?.typeId, e.damage]));
        const c = world.afterEvents.projectileHitEntity.subscribe((e) => events.push(["projectile", e.projectile?.typeId, e.getEntityHit()?.entity?.typeId]));
        let result;
        if (way === "arrow") {
            const arrow = t.dimension.spawnEntity("minecraft:arrow", t.at(0.5, 1.1, -2));
            arrow.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: 1 });
        } else if (way === "damage") result = ball.applyDamage(1);
        else {
            player.lookAtEntity(ball);
            await t.wait(2);
            result = way === "attack" ? player.attack() : player.attackEntity(ball);
        }
        await t.wait(6);
        t.log(way, result, "still there", ball.isValid, events);
        world.afterEvents.entityHitEntity.unsubscribe(a);
        world.afterEvents.entityHurt.unsubscribe(b);
        world.afterEvents.projectileHitEntity.unsubscribe(c);
        if (ball.isValid) ball.remove();
    }
});

test("hard", async (t) => {
    t.cleanup.push(() => world.setDifficulty("Normal"));
    for (const difficulty of ["Easy", "Normal", "Hard"]) {
        world.setDifficulty(difficulty);
        const player = t.player(0, 0, 0);
        const graze = t.spawn("quality_of_life:graze", 0, 0, 6);
        await t.wait(15);
        player.applyDamage(6, { cause: EntityDamageCause.entityAttack, damagingEntity: graze });
        await t.wait(2);
        t.log(difficulty, world.getDifficulty(), "lost", 20 - t.health(player));
        player.disconnect();
        graze.remove();
    }
}, { alone: true });
