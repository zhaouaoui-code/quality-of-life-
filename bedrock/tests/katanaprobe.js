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
const health = (e) => e.getComponent("minecraft:health");
const arm = (player, main) => player.getComponent("minecraft:inventory").container.setItem(0, main);

test("when the game tells about a click", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    arm(player, new ItemStack(KATANA));
    const cow = t.spawn("minecraft:cow", 0, 0, 2), beside = t.spawn("minecraft:cow", 1, 0, 2);
    for (const one of [cow, beside]) { one.addEffect("slowness", 20000, { amplifier: 200 }); one.addEffect("health_boost", 20000, { amplifier: 20 }); }
    await t.wait(20);
    const seen = [];
    let start = 0;
    const note = (what) => seen.push(`${what} +${system.currentTick - start}`);
    let echo = true;
    const before = world.beforeEvents.entityHurt.subscribe(({ hurtEntity, damage }) => {
        if (hurtEntity.id !== cow.id) return note(`before beside ${damage}`);
        note(`before ${damage}`);
        system.run(() => note("run"));
    });
    const after = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => {
        if (hurtEntity.id !== cow.id) return note(`after beside ${damage}`);
        note(`after ${damage}`);
        if (echo) note(`echo ${beside.applyDamage(7, { cause: entityAttack, damagingEntity: player })}`);
    });
    const hits = world.afterEvents.entityHitEntity.subscribe(({ hitEntity }) => note(`hit ${hitEntity.id === cow.id}`));
    t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); world.afterEvents.entityHitEntity.unsubscribe(hits); });
    for (const gap of [8, 9, 10, 11]) {
        health(cow).resetToMaxValue(); health(beside).resetToMaxValue();
        cow.teleport(t.at(0.5, 0, 2.5)); beside.teleport(t.at(1.5, 0, 2.5));
        player.lookAtEntity(cow);
        await t.wait(15);
        seen.length = 0;
        start = system.currentTick;
        echo = true;
        player.attackEntity(cow);
        note("clicked");
        await t.wait(gap);
        echo = false;
        player.lookAtEntity(beside);
        player.attackEntity(beside);
        note("clicked beside");
        await t.wait(5);
        t.log("gap", gap, seen);
    }
});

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
            t.log(type, name, { speeds, places, lost: health(mob).effectiveMax - health(mob).currentValue, fire: mob.getComponent("minecraft:onfire")?.onFireTicksRemaining, worn: player.getComponent("minecraft:inventory").container.getItem(0).getComponent("minecraft:durability").damage });
        }
        if (type !== "minecraft:player") mob.remove();
    }
}, { ticks: 1500 });

test("what scripts do to somebody with armor", async (t) => {
    const player = t.player(0, 0, 0), friend = t.player(0, 0, 2);
    await t.wait(20);
    arm(player, new ItemStack(KATANA));
    const slots = { Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" };
    const worn = () => Object.keys(slots).map((slot) => friend.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[slot])?.getComponent("minecraft:durability")?.damage);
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

test("what burns when it dies", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    for (const [name, act] of [["click", (cow) => player.attackEntity(cow)], ["fire and damage", (cow) => { cow.setOnFire(8); cow.applyDamage(7, { cause: entityAttack, damagingEntity: player }); }], ["damage and fire", (cow) => { cow.applyDamage(7, { cause: entityAttack, damagingEntity: player }); try { cow.setOnFire(8); } catch (e) { t.log(String(e)); } }]]) {
        arm(player, made(KATANA, { fire_aspect: 2 }));
        for (let i = 0; i < 4; i++) {
            const cow = t.spawn("minecraft:cow", 0, 0, 2);
            await t.wait(5);
            player.lookAtEntity(cow);
            health(cow).setCurrentValue(3);
            await t.wait(1);
            act(cow);
            t.log(name, { valid: cow.isValid, left: health(cow)?.currentValue });
            await t.wait(3);
        }
        await t.wait(30);
        t.log(name, { beef: t.dropped("minecraft:beef") + t.carried(player, "minecraft:beef"), cooked: t.dropped("minecraft:cooked_beef") + t.carried(player, "minecraft:cooked_beef") });
        player.runCommand("clear @s beef"); player.runCommand("clear @s cooked_beef");
    }
});

test("who they are", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    for (const type of ["minecraft:ender_dragon", "minecraft:wither", "minecraft:slime", "minecraft:magma_cube", "minecraft:ghast", "minecraft:happy_ghast", "minecraft:villager", "minecraft:villager_v2", "minecraft:wandering_trader", "minecraft:iron_golem", "minecraft:snow_golem", "minecraft:copper_golem", "minecraft:npc", "minecraft:ender_crystal", "minecraft:horse", "minecraft:allay", "minecraft:armor_stand", "minecraft:boat", "minecraft:fireball", "minecraft:evocation_fang", "minecraft:shulker", "minecraft:mannequin", "quality_of_life:barista", "quality_of_life:spore_heart"]) {
        try {
            const mob = t.spawn(type, 0, 0, 6);
            await t.wait(3);
            const { center, extent } = mob.getAABB(), relative = t.relative(center);
            t.log(type, { extent: Object.values(extent).map(round), center: Object.values(relative).map(round), at: Object.values(t.relative(mob.location)).map(round), health: health(mob)?.currentValue, families: mob.getComponent("minecraft:type_family")?.getTypeFamilies(), leash: mob.getComponent("minecraft:leashable")?.isLeashed, tamed: [mob.hasComponent("minecraft:is_tamed"), mob.getComponent("minecraft:tameable")?.isTamed] });
            mob.remove();
        } catch (error) { t.log(type, String(error)); }
    }
    const cow = t.spawn("minecraft:cow", 0, 0, 2), wolf = t.spawn("minecraft:wolf", 1, 0, 2), goat = t.spawn("minecraft:goat", 2, 0, 2);
    await t.wait(3);
    cow.getComponent("minecraft:leashable").leashTo(player);
    wolf.getComponent("minecraft:tameable").tame(player);
    await t.wait(2);
    t.log("on a lead", cow.getComponent("minecraft:leashable").isLeashed, "a wolf", [wolf.hasComponent("minecraft:is_tamed"), wolf.getComponent("minecraft:tameable")?.isTamed], "a goat", goat.getComponent("minecraft:type_family")?.getTypeFamilies());
    t.log("events", Object.keys(world.afterEvents).filter((name) => name.startsWith("player")).join());
});
