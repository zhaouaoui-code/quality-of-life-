// Only tries out how the game behaves
import { EntityDamageCause, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 1000) / 1000;
const { entityAttack } = EntityDamageCause;
const KINDS = [["7, 14 as it is", 7, 14], ["7, 14 to 14", 7, 14, 14], ["7, 14 to 7.01", 7, 14, 7.01], ["7, 14 to 8.5", 7, 14, 8.5], ["7, 14 to 9.5", 7, 14, 9.5], ["7, 100 as it is", 7, 100], ["7, 100 to 100", 7, 100, 100], ["7, 7.01 to 14", 7, 7.01, 14], ["25 as it is", 0, 25], ["25 to 25", 0, 25, 25], ["25 to 24", 0, 25, 24], ["25 to 26", 0, 25, 26], ["3 to 25", 0, 3, 25], ["12 to 11", 0, 12, 11]];
test("probe: a totem", async (t) => {
    const player = t.player(0, 0, 0);
    await Promise.all(KINDS.map(async ([name, first, raw, to], i) => {
        const victim = t.player(i * 4 - 26, 0, 6), health = victim.getComponent("minecraft:health");
        await t.wait(30);
        victim.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack("minecraft:totem_of_undying"));
        const list = [], start = system.currentTick;
        const note = (kind) => (e) => { if (e.hurtEntity.id === victim.id) list.push(`${system.currentTick - start}${kind}${round(e.damage)}(${round(health.currentValue)})`); };
        const before = world.beforeEvents.entityHurt.subscribe(note("?")), after = world.afterEvents.entityHurt.subscribe(note("=")), die = world.afterEvents.entityDie.subscribe(({ deadEntity }) => { if (deadEntity.id === victim.id) list.push("died"); });
        t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); world.afterEvents.entityDie.unsubscribe(die); });
        health.setCurrentValue(10);
        if (first) victim.applyDamage(first, { cause: entityAttack, damagingEntity: player });
        await t.wait(3);
        const change = to && world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === victim.id) event.damage = to; });
        victim.applyDamage(raw, { cause: entityAttack, damagingEntity: player });
        if (change) world.beforeEvents.entityHurt.unsubscribe(change);
        list.push(`now ${round(health.currentValue)}`);
        await t.wait(1);
        list.push(`then ${round(health.currentValue)} ${victim.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Offhand)?.typeId} ${victim.getEffects().map((e) => e.typeId)}`);
        await t.wait(20);
        list.push(`later ${round(health.currentValue)}`);
        t.log("TOTEM", name, list.join(" "));
    }));
}, { ticks: 600 });
