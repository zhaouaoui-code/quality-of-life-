// Only for one run: what the game remembers of a hit that hardly does anything.
import { EntityDamageCause as Cause, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const SCRATCH = 0.001, round = (n) => Math.round(n * 1000) / 1000;
const healthOf = (e) => e.getComponent("minecraft:health");
const lossOf = (e) => round(healthOf(e).effectiveMax - healthOf(e).currentValue);
function husk(t, x, z, isStill = true) {
    const mob = t.spawn("minecraft:husk", x, 0, z, { spawnEvent: "minecraft:as_adult" });
    for (const slot of ["head", "chest", "legs", "feet"]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`);
    if (isStill) mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    mob.addEffect("weakness", 20000, { amplifier: 250, showParticles: false });
    return mob;
}
/** @type {Record<string, (player: any, mob: any) => void>} */
const WAYS = {
    nothing: () => {},
    "a scratch by nobody": (_, mob) => mob.applyDamage(SCRATCH, { cause: Cause.override }),
    "a scratch by the player": (player, mob) => mob.applyDamage(SCRATCH, { cause: Cause.override, damagingEntity: player }),
    "a blow that is stronger": (player, mob) => mob.applyDamage(3.75, { cause: Cause.entityAttack, damagingEntity: player }),
    "a scratch of a blow": (player, mob) => mob.applyDamage(SCRATCH, { cause: Cause.entityAttack, damagingEntity: player }),
};

for (const [name, way] of Object.entries(WAYS)) test(`protection: ${name}`, async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    for (const after of [0, 6, 8, 9, 10, 11, 12, 13, 14]) {
        const mob = husk(t, 0, 3);
        await t.wait(5);
        mob.applyDamage(3, { cause: Cause.entityAttack });
        await t.wait(3);
        const before = lossOf(mob), from = { ...mob.location }, speed = mob.getVelocity();
        way(player, mob);
        const did = round(lossOf(mob) - before), pushed = mob.getVelocity();
        if (!after) {
            await t.wait(8);
            const { x, y, z } = mob.location;
            t.log("speed before", speed, "after", pushed, "moved", [x - from.x, y - from.y, z - from.z].map(round), "target", mob.target?.typeId);
        } else {
            await t.wait(after - 3);
            const left = lossOf(mob);
            mob.applyDamage(7, { cause: Cause.entityAttack });
            t.log(`it did ${did}, and a hit of 7 comes ${after} ticks after the first one and does`, round(lossOf(mob) - left));
        }
        mob.remove();
        await t.wait(2);
    }
}, { ticks: 1200 });

// Who does the last hit, and what the player gets for it
const HITS = { ...WAYS, "a sword": null };
for (const [name, way] of Object.entries(HITS)) test(`xp: ${name}`, async (t) => {
    const player = t.player(0, 0, 0), died = [];
    const listener = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => died.push([deadEntity.id, damageSource.cause, damageSource.damagingEntity?.typeId]));
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(listener));
    await t.wait(20);
    for (const [isHurt, later] of [[false, 30], [true, 30], [true, 30], [false, 80], [false, 130]]) {
        const mob = husk(t, 0, 2);
        t.entities("minecraft:xp_orb").forEach((orb) => orb.remove());
        await t.wait(5);
        const xp = player.getTotalXp();
        if (isHurt) mob.applyDamage(3, { cause: Cause.entityAttack });
        await t.wait(3);
        if (way) way(player, mob);
        else {
            t.hold(player, new ItemStack("minecraft:iron_sword"));
            player.teleport(t.at(0.5, 0, 0.5), { facingLocation: mob.getHeadLocation() });
            await t.wait(12);
            player.attackEntity(mob);
        }
        const start = system.currentTick;
        await t.wait(Math.max(later - 20, 1));
        healthOf(mob).setCurrentValue(1);
        mob.setOnFire(10);
        await t.until(() => !mob.isValid || healthOf(mob).currentValue <= 0, 60, "its death");
        const ticks = system.currentTick - start;
        await t.wait(30);
        t.log(isHurt ? "hurt before," : "", `dead after ${ticks} ticks:`, died.at(-1)?.slice(1), "xp", player.getTotalXp() - xp + t.entities("minecraft:xp_orb").length);
    }
}, { ticks: 1500 });
