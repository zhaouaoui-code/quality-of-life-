import { EnchantmentType, EntityDamageCause, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const KATANA = "quality_of_life:katana";
const round = (n) => Math.round(n * 1000) / 1000;
const { entityAttack } = EntityDamageCause;
function made(type, enchantments = {}) {
    const stack = new ItemStack(type);
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    return stack;
}
const wearOf = (stack) => stack?.getComponent("minecraft:durability")?.damage;
const health = (e) => e.getComponent("minecraft:health");
const arm = (player, main) => player.getComponent("minecraft:inventory").container.setItem(0, main);

test("how far things are pushed", async (t) => {
    const player = t.player(0, 0, 0), friend = t.player(8, 0, 8);
    await t.wait(20);
    for (const type of ["minecraft:cow", "minecraft:husk", "minecraft:player"]) {
        const mob = type === "minecraft:player" ? friend : t.spawn(type, 0, 0, 2);
        if (type !== "minecraft:player") mob.addEffect("slowness", 20000, { amplifier: 200 });
        mob.addEffect("health_boost", 20000, { amplifier: 20 });
        for (const [name, enchantments, act] of [
            ["click", {}, () => player.attackEntity(mob)], ["click kb1", { knockback: 1 }, () => player.attackEntity(mob)], ["click kb2", { knockback: 2 }, () => player.attackEntity(mob)],
            ["sprint click", {}, () => player.attackEntity(mob)],
            ["damage", {}, () => mob.applyDamage(7, { cause: entityAttack, damagingEntity: player })], ["damage kb2", { knockback: 2 }, () => mob.applyDamage(7, { cause: entityAttack, damagingEntity: player })],
            ["damage fire", { fire_aspect: 2 }, () => mob.applyDamage(7, { cause: entityAttack, damagingEntity: player })],
            ["applyKnockback .5", {}, () => { mob.applyDamage(7, { cause: entityAttack, damagingEntity: player }); mob.applyKnockback({ x: 0, z: 0.5 }, 0.1); }],
            ["applyKnockback 1", {}, () => { mob.applyDamage(7, { cause: entityAttack, damagingEntity: player }); mob.applyKnockback({ x: 0, z: 1 }, 0.1); }],
            ["only applyKnockback 1", {}, () => mob.applyKnockback({ x: 0, z: 1 }, 0.4)],
        ]) {
            mob.teleport(t.at(0.5, 0, 2.5));
            player.teleport(t.at(0.5, 0, 0.5));
            arm(player, made(KATANA, enchantments));
            health(mob).resetToMaxValue();
            mob.extinguishFire();
            await t.wait(20);
            player.lookAtEntity(mob);
            await t.wait(1);
            if (name.startsWith("sprint")) player.isSprinting = true;
            act();
            const speeds = [], places = [];
            for (let i = 0; i < 14; i++) {
                const v = mob.getVelocity();
                if (i < 3) speeds.push([v.x, v.y, v.z].map(round));
                places.push(round(mob.location.z - t.at(0, 0, 2.5).z));
                await t.wait(1);
            }
            player.isSprinting = false;
            t.log(type, name, { speeds, places, lost: health(mob).effectiveMax - health(mob).currentValue, fire: mob.getComponent("minecraft:onfire")?.onFireTicksRemaining, worn: wearOf(player.getComponent("minecraft:inventory").container.getItem(0)) });
        }
        if (type !== "minecraft:player") mob.remove();
    }
}, { ticks: 1500 });

test("what scripts do to somebody with armor", async (t) => {
    const player = t.player(0, 0, 0), friend = t.player(0, 0, 2);
    await t.wait(20);
    arm(player, new ItemStack(KATANA));
    const slots = { Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" };
    const worn = () => Object.keys(slots).map((slot) => wearOf(friend.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[slot])));
    for (const [name, act] of [["click", () => player.attackEntity(friend)], ["damage", () => friend.applyDamage(7, { cause: entityAttack, damagingEntity: player })]]) {
        for (const thorns of [0, 3]) {
            let stings = 0, lost = 0;
            for (const slot of Object.keys(slots)) t.wear(friend, slot, made(`minecraft:iron_${slots[slot]}`, thorns ? { thorns } : {}));
            for (let i = 0; i < (thorns ? 15 : 1); i++) {
                health(player).resetToMaxValue(); health(friend).resetToMaxValue();
                player.teleport(t.at(0.5, 0, 0.5)); friend.teleport(t.at(0.5, 0, 2.5));
                player.lookAtEntity(friend);
                await t.wait(12);
                const before = health(friend).currentValue;
                act();
                lost = before - health(friend).currentValue;
                await t.wait(1);
                if (health(player).currentValue < 20) stings++;
            }
            t.log(name, { thorns, stings, lost, worn: worn() });
        }
    }
}, { ticks: 900 });

test("what the game tells before the damage", async (t) => {
    const player = t.player(0, 0, 0), friend = t.player(0, 0, 2);
    await t.wait(20);
    arm(player, new ItemStack(KATANA));
    const seen = [];
    const before = world.beforeEvents.entityHurt.subscribe(({ hurtEntity, damage }) => { if (hurtEntity.id === friend.id || hurtEntity.id === cow.id) seen.push(["before", damage, health(hurtEntity).currentValue]); });
    const after = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => { if (hurtEntity.id === friend.id || hurtEntity.id === cow.id) seen.push(["after", damage, health(hurtEntity).currentValue]); });
    t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); });
    const cow = t.spawn("minecraft:cow", 0, 0, 2);
    cow.addEffect("slowness", 20000, { amplifier: 200 });
    for (const [name, who, act, yellow] of [["click", friend, 0], ["damage", friend, 1], ["click yellow", friend, 0, 3], ["damage yellow", friend, 1, 3], ["click a little yellow", friend, 0, 0], ["damage a little yellow", friend, 1, 0], ["click a cow", cow, 0], ["damage a cow", cow, 1]]) {
        friend.teleport(t.at(who === friend ? 0.5 : 9.5, 0, 2.5)); cow.teleport(t.at(who === cow ? 0.5 : 9.5, 0, 2.5));
        for (const one of [friend, cow]) { one.removeEffect("absorption"); health(one).resetToMaxValue(); }
        await t.wait(13);
        if (yellow !== undefined) who.addEffect("absorption", 400, { amplifier: yellow });
        player.lookAtEntity(who);
        await t.wait(2);
        seen.length = 0;
        if (act) seen.push(["damaged", who.applyDamage(7, { cause: entityAttack, damagingEntity: player }), health(who).currentValue]);
        else { player.attackEntity(who); seen.push(["clicked", 0, health(who).currentValue]); }
        await t.wait(2);
        t.log(name, seen);
    }
    t.wear(friend, "Offhand", "minecraft:shield");
    friend.isSneaking = true;
    friend.teleport(t.at(0.5, 0, 2.5)); cow.teleport(t.at(9.5, 0, 9.5));
    await t.wait(15);
    friend.lookAtEntity(player);
    await t.wait(5);
    seen.length = 0;
    seen.push(["damaged", friend.applyDamage(7, { cause: entityAttack, damagingEntity: player }), health(friend).currentValue]);
    await t.wait(2);
    t.log("damage on a shield", seen);
});
