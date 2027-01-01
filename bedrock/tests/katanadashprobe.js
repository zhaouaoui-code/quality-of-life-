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

/** Whose hits are stopped. */
const stopped = new Set();
system.run(() => system.run(() => system.run(() => world.beforeEvents.entityHurt.subscribe((event) => { if (stopped.has(event.hurtEntity.id)) event.cancel = true; }))));
WAYS["a blow that a script stops"] = (player, mob) => {
    stopped.add(mob.id);
    mob.applyDamage(6, { cause: Cause.entityAttack, damagingEntity: player });
    stopped.delete(mob.id);
};
WAYS["a blow that a script stops, and a scratch of one"] = (player, mob) => {
    WAYS["a blow that a script stops"](player, mob);
    WAYS["a scratch of a blow"](player, mob);
};
for (const name of ["a scratch by nobody", "a blow that is stronger"]) delete WAYS[name];

// What only a player gets: of many husks who die from the fire
for (const name of ["nothing", "a scratch by the player", "a blow that a script stops"]) test(`rare drops: ${name}`, async (t) => {
    const player = t.player(0, 0, -12), found = {};
    await t.wait(20);
    for (let round = 0; round < 8; round++) {
        const husks = Array.from({ length: 50 }, (_, i) => husk(t, i % 10 * 2 - 9, Math.floor(i / 10) * 2));
        await t.wait(5);
        for (const mob of husks) mob.applyDamage(1, { cause: Cause.fireTick });
        await t.wait(3);
        for (const mob of husks) {
            WAYS[name](player, mob);
            healthOf(mob).setCurrentValue(1);
            mob.setOnFire(10);
        }
        await t.until(() => husks.every((mob) => !mob.isValid || healthOf(mob).currentValue <= 0), 60, "their death");
        await t.wait(30);
        for (const item of t.entities("minecraft:item")) {
            const { typeId, amount } = item.getComponent("minecraft:item").itemStack;
            found[typeId] = (found[typeId] ?? 0) + amount;
            item.remove();
        }
        t.entities("minecraft:xp_orb").forEach((orb) => orb.remove());
    }
    t.log("four hundred husks drop", found);
}, { ticks: 1500 });
