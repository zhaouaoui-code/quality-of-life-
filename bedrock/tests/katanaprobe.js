// Only tries out how the game behaves
import { EnchantmentType, EntityDamageCause, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const SWORD = "minecraft:iron_sword";
const { entityAttack, override, magic, fireTick } = EntityDamageCause;
const round = (n) => Math.round(n * 1000) / 1000;
function made(type, enchantments = {}, damage = 0) {
    const stack = new ItemStack(type);
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    if (damage) stack.getComponent("minecraft:durability").damage = damage;
    return stack;
}
const gear = (e, slot) => e.getComponent("minecraft:equippable").getEquipment(EquipmentSlot[slot]);
const wearOf = (stack) => stack?.getComponent("minecraft:durability")?.damage;
const full = (e) => e.getComponent("minecraft:health").resetToMaxValue();
const armor = (t, who, enchantments = {}) => Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" }).forEach(([slot, item]) => t.wear(who, slot, enchantments && made(`minecraft:iron_${item}`, enchantments)));

/** Writes down every blow on somebody, with the health at that moment. */
function blows(t, victim) {
    const list = [], start = system.currentTick;
    const note = (kind) => ({ hurtEntity, damage, damageSource: { cause, damagingEntity } }) => {
        if (hurtEntity.isValid && hurtEntity.id === victim.id) list.push(`${system.currentTick - start}${kind}${round(damage)}${cause === entityAttack ? "" : cause}${damagingEntity ? "" : "!"}(${round(t.health(hurtEntity))})`);
    };
    const before = world.beforeEvents.entityHurt.subscribe(note("?")), after = world.afterEvents.entityHurt.subscribe(note("="));
    const stop = () => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); };
    t.cleanup.push(stop);
    list.stop = stop;
    return list;
}
/** applyDamage, while a listener changes the event. */
function strike(victim, damage, cause, from, change) {
    const listener = change && world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === victim.id) change(event); });
    try { return victim.applyDamage(damage, { cause, damagingEntity: from }); } finally { if (listener) world.beforeEvents.entityHurt.unsubscribe(listener); }
}
async function two(t) {
    const player = t.player(0, 0, 0), victim = t.player(0, 0, 2), third = t.player(2, 0, 2);
    await t.wait(20);
    for (const one of [player, third]) t.hold(one, new ItemStack(SWORD));
    const near = () => { player.teleport(t.at(0.5, 0, 0.5)); third.teleport(t.at(2.5, 0, 2.5)); victim.teleport(t.at(0.5, 0, 2.5)); player.lookAtEntity(victim); third.lookAtEntity(victim); victim.lookAtEntity(player); };
    return { player, victim, third, near };
}

test("probe: a shield", async (t) => {
    const { player, victim, near } = await two(t);
    const ready = async (up) => {
        victim.isSneaking = false;
        full(victim);
        near();
        await t.wait(20);
        t.wear(victim, "Offhand", "minecraft:shield");
        victim.isSneaking = up;
        await t.wait(up ? 15 : 2);
        near();
        await t.wait(1);
    };
    const tell = (list) => ({ health: round(t.health(victim)), shield: wearOf(gear(victim, "Offhand")), list: list.join(" ") });
    for (const delay of [0, 1, 2, 3, 4, 5, 6, 8, 10]) {
        await ready(false);
        const list = blows(t, victim);
        victim.isSneaking = true;
        if (delay) await t.wait(delay);
        player.attackEntity(victim);
        await t.wait(2);
        list.stop();
        t.log("UP", delay, tell(list));
    }
    for (const damage of [3, 7, 14, 35, 119, 455]) for (const [how, change] of [["plain", undefined], ["cancelled", (event) => { event.cancel = true; }], ["set", (event) => { event.damage = 9; }]]) {
        await ready(true);
        const list = blows(t, victim), did = strike(victim, damage, entityAttack, player, change);
        await t.wait(2);
        list.stop();
        t.log("SHIELD", damage, how, { did }, tell(list));
    }
    // Hurt by something that goes past it first
    for (const damage of [7, 14, 35]) {
        await ready(true);
        const list = blows(t, victim), first = strike(victim, 7, magic, undefined);
        await t.wait(3);
        const between = tell(list), did = strike(victim, damage, entityAttack, player);
        await t.wait(1);
        list.stop();
        t.log("SHIELD after magic", damage, { first, between, did }, tell(list));
    }
    // From behind, and it turns around then
    await ready(true);
    victim.lookAtLocation(t.at(0.5, 1, 9));
    await t.wait(3);
    const list = blows(t, victim);
    player.attackEntity(victim);
    await t.wait(1);
    victim.lookAtEntity(player);
    await t.wait(2);
    const between = tell(list), did = strike(victim, 14, entityAttack, player);
    await t.wait(1);
    list.stop();
    t.log("SHIELD turned", { between, did }, tell(list));
    for (const wait of [0, 1, 2, 3]) {
        await ready(false);
        const list = blows(t, victim);
        player.attackEntity(victim);
        if (wait) await t.wait(wait);
        victim.isSneaking = true;
        await t.wait(3 - wait);
        const did = strike(victim, 14, entityAttack, player);
        await t.wait(1);
        const a = tell(list);
        await t.wait(4);
        list.stop();
        t.log("SHIELD raised between, tick", wait, { did }, a);
    }
}, { ticks: 3000 });

test("probe: what was before", async (t) => {
    const { player, victim, third, near } = await two(t);
    const run = async (name, steps, { iron, yellow } = {}) => {
        victim.removeEffect("absorption");
        armor(t, victim, iron ? {} : undefined);
        if (!iron) for (const slot of ["Head", "Chest", "Legs", "Feet"]) t.wear(victim, slot, undefined);
        near();
        victim.extinguishFire();
        await t.wait(24);
        full(victim);
        if (yellow) victim.addEffect("absorption", 2000, { amplifier: yellow });
        near();
        await t.wait(1);
        const list = blows(t, victim), start = system.currentTick;
        for (const [tick, step] of steps) {
            while (system.currentTick - start < tick) await t.wait(1);
            const before = t.health(victim), did = step();
            list.push(`[${tick}: ${did} ${round(before)}>${round(t.health(victim))}]`);
        }
        await t.wait(2);
        list.stop();
        t.log("BEFORE", name, iron ? "iron" : "", yellow ? "yellow" : "", list.join(" "));
    };
    const click = () => player.attackEntity(victim);
    const sharp = () => { t.hold(third, made(SWORD, { sharpness: 5 })); third.attackEntity(victim); };
    const hurt = (damage, cause, change, from = player) => () => strike(victim, damage, cause, from, change);
    const set = (damage) => (event) => { event.damage = damage; }, cancel = (event) => { event.cancel = true; };
    for (const how of [{}, { iron: true }]) {
        await run("click", [[0, click]], how);
        await run("sharp click", [[0, sharp]], how);
        await run("4 then click", [[0, hurt(4, entityAttack, undefined, third)], [4, click]], how);
        await run("6 then click", [[0, hurt(6, entityAttack, undefined, third)], [4, click]], how);
        await run("magic 2 then click", [[0, hurt(2, magic)], [4, click]], how);
        await run("magic 4 then click", [[0, hurt(4, magic)], [4, click]], how);
        await run("fire 1 then click, same tick", [[0, hurt(1, fireTick, undefined, undefined)], [0, click]], how);
        await run("click then sharp", [[0, click], [1, sharp]], how);
        await run("click, sharp, 100 to 7", [[0, click], [1, sharp], [3, hurt(100, entityAttack, set(7))]], how);
        await run("click, sharp, 100 to 7.01", [[0, click], [1, sharp], [3, hurt(100, entityAttack, set(7.01))]], how);
        await run("click, sharp, 100 to 7.6", [[0, click], [1, sharp], [3, hurt(100, entityAttack, set(7.6))]], how);
        await run("click, sharp, 100 to 12.9", [[0, click], [1, sharp], [3, hurt(100, entityAttack, set(12.9))]], how);
        await run("click, sharp, 100 to 13.1", [[0, click], [1, sharp], [3, hurt(100, entityAttack, set(13.1))]], how);
        await run("click, 14 cancelled, sharp at 5, click at 10", [[0, click], [3, hurt(14, entityAttack, cancel)], [5, sharp], [10, click]], how);
        await run("click, 100 cancelled, sharp at 5, click at 15", [[0, click], [3, hurt(100, entityAttack, cancel)], [5, sharp], [15, click]], how);
        for (const at of [10, 11, 12, 13]) await run(`click, override 3, click at ${at}`, [[0, click], [3, hurt(3, override)], [at, click]], how);
        await run("click, sharp, override 5", [[0, click], [1, sharp], [3, hurt(5, override)]], how);
        await run("click, override 5 set to 6", [[0, click], [3, hurt(5, override, set(6))]], how);
        await run("click, override 5 set to 8", [[0, click], [3, hurt(5, override, set(8))]], how);
        await run("sharp, override 5, sharp at 5", [[0, click], [3, hurt(5, override)], [5, sharp]], how);
    }
    for (const how of [{ yellow: 1 }, { yellow: 4 }, { yellow: 4, iron: true }]) {
        await run("click", [[0, click]], how);
        await run("override 5", [[0, hurt(5, override)]], how);
        await run("click, override 5", [[0, click], [3, hurt(5, override)]], how);
        await run("click, override 5, without the effect", [[0, click], [3, hurt(5, override)], [4, () => victim.removeEffect("absorption")]], how);
        await run("click, sharp, override 5", [[0, click], [1, sharp], [3, hurt(5, override)]], how);
        await run("sharp, override 7, click at 10", [[0, sharp], [3, hurt(7, override)], [10, click]], how);
        await run("sharp, override 7, click at 13", [[0, sharp], [3, hurt(7, override)], [13, click]], how);
        await run("more than there is", [[0, hurt(15, override)], [3, hurt(5, override)], [4, hurt(5, override)], [5, hurt(3, override)]], how);
    }
}, { ticks: 6000 });

test("probe: an elytra", async (t) => {
    const { player, victim, near } = await two(t);
    for (const damage of [0, 100, 430, 431]) {
        armor(t, victim, {});
        t.wear(victim, "Chest", made("minecraft:elytra", {}, damage));
        for (let i = 0; i < 4; i++) {
            full(victim);
            near();
            await t.wait(13);
            near();
            player.attackEntity(victim);
        }
        await t.wait(2);
        t.log("ELYTRA", damage, ["Head", "Chest", "Legs", "Feet"].map((slot) => [gear(victim, slot)?.typeId, wearOf(gear(victim, slot))]), gear(victim, "Chest")?.getTags(), gear(victim, "Head")?.getTags());
    }
}, { ticks: 600 });

test("probe: wolf armor and a totem", async (t) => {
    const { player, victim, near } = await two(t);
    const wolf = t.spawn("minecraft:wolf", 8, 0, 8);
    wolf.getComponent("minecraft:tameable")?.tame(victim);
    await t.wait(5);
    t.log("WOLF", "wears", String(wolf.runCommand("replaceitem entity @s slot.armor.body 0 wolf_armor").successCount), gear(wolf, "Body")?.typeId, t.health(wolf));
    for (const [cause, damage] of [[entityAttack, 7], [override, 7], [magic, 3], [entityAttack, 7], [override, 3]]) {
        await t.wait(14);
        const before = t.health(wolf), did = wolf.applyDamage(damage, { cause, damagingEntity: player });
        t.log("WOLF", cause, damage, did, before, t.health(wolf), wearOf(gear(wolf, "Body")));
    }
    for (const cause of [entityAttack, override]) {
        t.wear(victim, "Offhand", "minecraft:totem_of_undying");
        full(victim);
        near();
        await t.wait(14);
        const list = blows(t, victim);
        victim.applyDamage(25, { cause, damagingEntity: player });
        await t.wait(1);
        t.log("TOTEM", cause, t.health(victim), gear(victim, "Offhand")?.typeId, list.join(" "));
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
        list.stop();
    }
}, { ticks: 600 });
