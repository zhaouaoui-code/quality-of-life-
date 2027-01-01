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

test("what hurts the dragon", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    const dragon = t.spawn("minecraft:ender_dragon", 0, 8, 16);
    const place = dragon.location;
    const hold = system.runInterval(() => dragon.isValid && dragon.teleport(place), 1);
    t.cleanup.push(() => system.clearRun(hold));
    const list = hurts(t);
    await t.wait(5);
    const arrow = t.dimension.spawnEntity("minecraft:arrow", t.at(0, 30, 0));
    const bullet = t.dimension.spawnEntity(BULLET, t.at(0, 1, -10));
    const ways = {
        plain: () => dragon.applyDamage(4),
        attack: () => dragon.applyDamage(4, { cause: "entityAttack", damagingEntity: player }),
        attackAlone: () => dragon.applyDamage(4, { cause: "entityAttack" }),
        projectile: () => dragon.applyDamage(4, { cause: "projectile", damagingEntity: player }),
        bullet: () => dragon.applyDamage(4, { damagingProjectile: bullet, damagingEntity: player }),
        arrow: () => dragon.applyDamage(4, { damagingProjectile: arrow, damagingEntity: player }),
        explosion: () => dragon.applyDamage(4, { cause: "entityExplosion", damagingEntity: player }),
        magic: () => dragon.applyDamage(4, { cause: "magic", damagingEntity: player }),
        contact: () => dragon.applyDamage(4, { cause: "contact" }),
        override: () => dragon.applyDamage(4, { cause: "override" }),
    };
    for (const [name, way] of Object.entries(ways)) {
        const before = t.health(dragon);
        let result;
        try { result = way(); } catch (error) { result = String(error); }
        await t.wait(15);
        t.log(name, result, before, t.health(dragon));
    }
    const shot = t.dimension.spawnEntity("minecraft:arrow", t.at(0.5, 9, 4)).getComponent("minecraft:projectile");
    shot.owner = player;
    const before = t.health(dragon);
    shot.shoot({ x: 0, y: 0, z: 2.5 });
    await t.wait(20);
    t.log("a real arrow", before, t.health(dragon), list);
    dragon.remove();
}, { dimension: "the_end", alone: true });
