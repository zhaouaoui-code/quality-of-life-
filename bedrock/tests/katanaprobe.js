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

for (const who of ["cow", "player"]) test(`probe: what was before, a ${who}`, async (t) => {
    const { player, victim: human, third } = await two(t);
    const isPlayer = who === "player";
    if (!isPlayer) human.teleport(t.at(12.5, 0, 12.5));
    const victim = isPlayer ? human : t.spawn("minecraft:cow", 0, 0, 2);
    if (!isPlayer) victim.addEffect("slowness", 20000, { amplifier: 200, showParticles: false });
    victim.addEffect("health_boost", 20000, { amplifier: 19, showParticles: false });
    const near = () => { player.teleport(t.at(0.5, 0, 0.5)); third.teleport(t.at(2.5, 0, 2.5)); victim.teleport(t.at(0.5, 0, 2.5)); player.lookAtEntity(victim); third.lookAtEntity(victim); };
    const run = async (name, steps, { iron, yellow } = {}) => {
        victim.removeEffect("absorption");
        if (isPlayer) for (const [slot, item] of Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" })) t.wear(victim, slot, iron ? `minecraft:iron_${item}` : undefined);
        near();
        await t.wait(24);
        victim.extinguishFire();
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
        t.log("BEFORE", iron ? "iron" : "", yellow ? `yellow${yellow}` : "", name, "::", list.join(" "));
    };
    const click = () => player.attackEntity(victim);
    const other = (type, sharpness) => () => { t.hold(third, made(type, { sharpness })); return third.attackEntity(victim); };
    const sharp = other(SWORD, 5), strong = other("minecraft:netherite_sword", 5);
    const hurt = (damage, cause, change, from = player) => () => strike(victim, damage, cause, from, change);
    const set = (damage) => (event) => { event.damage = damage; }, cancel = (event) => { event.cancel = true; };
    const E = entityAttack;
    for (const how of isPlayer ? [{}, { iron: true }] : [{}]) {
        await run("click", [[0, click]], how);
        await run("strong click", [[0, strong]], how);
        for (const n of [3, 4, 6]) await run(`${n} then click`, [[0, hurt(n, E, undefined, third)], [4, click]], how);
        for (const n of [1, 2, 4]) await run(`magic ${n} then click`, [[0, hurt(n, magic)], [4, click]], how);
        // What is enough to get through
        for (const raw of [3, 3.5, 5, 6.9, 7.1, 8, 14, 14.1, 30]) await run(`click, raw ${raw}`, [[0, click], [3, hurt(raw, E)]], how);
        for (const [name, one] of [["sharp", sharp], ["strong", strong]]) {
            for (const raw of [7.1, 8.1, 12.9, 13.1, 14, 14.9, 15.1, 26.5, 30.5]) await run(`click, ${name}, raw ${raw}`, [[0, click], [1, one], [3, hurt(raw, E)]], how);
            for (const to of [3, 4.1, 6.1, 7.01, 8.01, 12.9, 13.1, 14.9, 15.1]) await run(`click, ${name}, raw 100 to ${to}`, [[0, click], [1, one], [3, hurt(100, E, set(to))]], how);
            await run(`click, ${name}, override 5`, [[0, click], [1, one], [3, hurt(5, override)]], how);
        }
        await run("click, 14 cancelled, sharp at 5, click at 10", [[0, click], [3, hurt(14, E, cancel)], [5, sharp], [10, click]], how);
        await run("click, 100 cancelled, strong at 5, click at 10", [[0, click], [3, hurt(100, E, cancel)], [5, strong], [10, click]], how);
        for (const at of [10, 11, 12, 13]) await run(`click, override 3, click at ${at}`, [[0, click], [3, hurt(3, override)], [at, click]], how);
        for (const to of [3, 6, 8]) await run(`click, override 5 set to ${to}`, [[0, click], [3, hurt(5, override, set(to))]], how);
        await run("click, override 5, sharp at 5", [[0, click], [3, hurt(5, override)], [5, sharp]], how);
        await run("click, override 5, strong at 5", [[0, click], [3, hurt(5, override)], [5, strong]], how);
        await run("click, override 30, strong at 5, click at 13", [[0, click], [3, hurt(30, override)], [5, strong], [13, click]], how);
    }
    if (isPlayer) for (const how of [{ yellow: 1 }, { yellow: 4 }, { yellow: 4, iron: true }]) {
        await run("click", [[0, click]], how);
        await run("override 5", [[0, hurt(5, override)]], how);
        await run("click, override 5", [[0, click], [3, hurt(5, override)]], how);
        await run("click, override 5, without the effect", [[0, click], [3, hurt(5, override)], [4, () => victim.removeEffect("absorption")]], how);
        await run("click, sharp, override 5", [[0, click], [1, sharp], [3, hurt(5, override)]], how);
        await run("sharp, override 7, click at 10", [[0, sharp], [3, hurt(7, override)], [10, click]], how);
        await run("sharp, override 7, click at 13", [[0, sharp], [3, hurt(7, override)], [13, click]], how);
        await run("more than there is", [[0, hurt(15, override)], [3, hurt(5, override)], [4, hurt(5, override)], [5, hurt(3, override)]], how);
    }
}, { ticks: 9000 });

test("probe: wolf armor and a totem", async (t) => {
    const { player, victim, near } = await two(t);
    for (const armored of [false, true]) {
        const wolf = t.spawn("minecraft:wolf", 8, 0, 8);
        wolf.getComponent("minecraft:tameable")?.tame(victim);
        await t.wait(5);
        if (armored) t.log("WOLF", "wears", String(wolf.runCommand("replaceitem entity @s slot.armor.body 0 wolf_armor").successCount), t.health(wolf));
        for (const [cause, damage] of [[entityAttack, 7], [override, 7], [magic, 3], [entityAttack, 7], [override, 3], [entityAttack, 7]]) {
            await t.wait(14);
            full(wolf);
            const before = t.health(wolf), list = blows(t, wolf), did = wolf.applyDamage(damage, { cause, damagingEntity: player });
            await t.wait(1);
            list.stop();
            t.log("WOLF", armored, cause, damage, did, before, t.health(wolf), list.join(" "));
        }
        wolf.remove();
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
