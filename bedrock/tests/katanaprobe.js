// Only tries out how the game behaves
import { EnchantmentType, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 100) / 100;
const katana = (enchantments) => {
    const stack = new ItemStack("quality_of_life:katana");
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    return stack;
};
for (const type of ["husk", "spider"]) for (const [name, enchantments] of Object.entries({ plain: {}, fire: { fire_aspect: 2 }, both: { fire_aspect: 2, knockback: 1 }, knockback: { knockback: 1 } })) test(`pushed ${type} ${name}`, async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    t.hold(player, katana(enchantments));
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, katana(enchantments));
    for (let i = 0; i < 8; i++) {
        const mobs = [[0, 2], [1.5, 1.5]].map(([x, z]) => {
            const mob = t.dimension.spawnEntity(`minecraft:${type}`, t.at(0.5 + x, 0, 0.5 + z));
            mob.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
            mob.addEffect("health_boost", 20000, { amplifier: 12, showParticles: false });
            return mob;
        });
        // The same as in the test: a new mob is hit soon, or an old one
        await t.wait(i < 4 ? 14 : 40);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        mobs.forEach((mob, k) => mob.teleport(t.at(0.5 + [0, 1.5][k], 0, 0.5 + [2, 1.5][k])));
        player.runCommand("scriptevent quality_of_life:katana_next 1");
        await t.wait(1);
        player.attackEntity(mobs[0]);
        const way = [];
        for (let k = 0; k < 12; k++) {
            await t.wait(1);
            way.push(mobs.map((mob) => { const { x, y, z } = t.relative(mob.location); return `${round(Math.hypot(x - 0.5, z - 0.5))}^${round(y)}`; }).join(" "));
        }
        t.log(i, way.join(" | "));
        mobs.forEach((mob) => mob.remove());
        await t.wait(4);
    }
}, { ticks: 1500 });
