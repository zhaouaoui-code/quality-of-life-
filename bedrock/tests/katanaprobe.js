// Only tries out how the game behaves
import { EnchantmentType, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 1000) / 1000;
const flat = ({ x, y, z }) => [round(z), round(y), round(x)];
const sword = (level) => {
    const stack = new ItemStack("minecraft:iron_sword");
    if (level) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("knockback"), level });
    return stack;
};
const WAYS = {
    game: () => {},
    third: (mob) => { const v = mob.getVelocity(); mob.clearVelocity(); mob.applyImpulse({ x: v.x / 3, y: v.y / 3, z: v.z / 3 }); },
    kb: (mob) => { mob.clearVelocity(); mob.applyKnockback({ x: 0, z: 0.4 }, 0.13); },
    kb1: (mob) => { mob.clearVelocity(); mob.applyKnockback({ x: 0, z: 1 }, 0.4); },
};
const KINDS = [["husk"], ["husk", 1], ["husk", 2], ["husk", 0, true], ["husk", 2, true], ["zombie"], ["spider"], ["cow"], ["iron_golem"], ["ravager"], ["player"], ["player", 0, true], ["player", 0, false, "netherite"]];

for (const [way, change] of Object.entries(WAYS)) test(`pushes: ${way}`, async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const [type, level = 0, runs = false, armor] of KINDS) {
        const mob = type === "player" ? t.player(0, 0, 2) : t.spawn(`minecraft:${type}`, 0, 0, 2);
        if (armor) for (const [slot, item] of Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" })) t.wear(mob, slot, new ItemStack(`minecraft:${armor}_${item}`));
        mob.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
        mob.addEffect("health_boost", 20000, { amplifier: 12, showParticles: false });
        await t.wait(25);
        t.hold(player, sword(level));
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        mob.teleport(t.at(0.5, 0, 2.5));
        await t.wait(5);
        const seen = {}, hooks = [
            [world.beforeEvents.entityHurt, (e) => { if (e.hurtEntity.id === mob.id) { seen.before = flat(mob.getVelocity()); seen.tick = system.currentTick; } }],
            [world.afterEvents.entityHurt, (e) => {
                if (e.hurtEntity.id !== mob.id) return;
                seen.after = flat(mob.getVelocity());
                seen.late = system.currentTick - seen.tick;
                change(mob);
                seen.changed = flat(mob.getVelocity());
            }],
        ];
        hooks.forEach(([event, listener]) => event.subscribe(listener));
        player.isSprinting = runs;
        player.attackEntity(mob);
        player.isSprinting = false;
        const way = [];
        for (let i = 0; i < 16; i++) {
            await t.wait(1);
            const { z, y } = t.relative(mob.location);
            way.push(`${round(z - 2.5)}/${round(y)}`);
        }
        hooks.forEach(([event, listener]) => event.unsubscribe(listener));
        t.log(type, { level, runs, armor }, seen, way.join(" "));
        if (type === "player") mob.disconnect?.(); else mob.remove();
        await t.wait(3);
    }
}, { ticks: 1500 });
