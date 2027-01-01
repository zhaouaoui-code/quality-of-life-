// Only tries out how the game behaves
import { system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 1000) / 1000;
for (const type of ["spider", "husk", "zombie_villager_v2"]) for (const touched of [false, true]) test(`probe: how a ${type} hurts somebody, ${touched ? "changed" : "as it is"}`, async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    const start = system.currentTick, list = [];
    const before = world.beforeEvents.entityHurt.subscribe((event) => {
        if (event.hurtEntity.id !== player.id) return;
        list.push(`${system.currentTick - start}?${round(event.damage)}`);
        if (touched) event.damage = event.damage;
    });
    const after = world.afterEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === player.id) list.push(`${system.currentTick - start}=${round(event.damage)}${event.damageSource.cause}`); });
    t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); });
    const mob = t.spawn(`minecraft:${type}`, 0, 0, 2);
    mob.addEffect("resistance", 20000, { amplifier: 10 });
    mob.applyDamage(1, { damagingEntity: player, cause: "entityAttack" });
    for (let i = 0; i < 60; i++) {
        await t.wait(5);
        if (i % 12 === 0) { player.attackEntity(mob); }
        if (t.health(player) < 8) { list.push(`full`); player.getComponent("minecraft:health").resetToMaxValue(); }
    }
    t.log(list.join(" "));
}, { ticks: 600 });
