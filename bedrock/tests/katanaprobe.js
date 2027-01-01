// Only tries out how the game behaves
import { EntityDamageCause, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const SWORD = "minecraft:iron_sword";
const { entityAttack } = EntityDamageCause;
const round = (n) => Math.round(n * 10000) / 10000;
const full = (e) => e.getComponent("minecraft:health").resetToMaxValue();
const armor = (t, who, on) => Object.entries({ Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" }).forEach(([slot, item]) => t.wear(who, slot, on ? new ItemStack(`minecraft:iron_${item}`) : undefined));
const worn = (who) => ["Head", "Chest", "Legs", "Feet"].map((slot) => who.getComponent("minecraft:equippable")?.getEquipment(EquipmentSlot[slot])?.getComponent("minecraft:durability")?.damage);

/** applyDamage, while a listener changes the event. */
function strike(victim, damage, from, change) {
    const listener = change && world.beforeEvents.entityHurt.subscribe((event) => { if (event.hurtEntity.id === victim.id) change(event); });
    try { return victim.applyDamage(damage, { cause: entityAttack, damagingEntity: from }); } finally { if (listener) world.beforeEvents.entityHurt.unsubscribe(listener); }
}
const HOWS = {
    "0.001": (victim, from) => strike(victim, 0.001, from),
    "0.01": (victim, from) => strike(victim, 0.01, from),
    "0.1": (victim, from) => strike(victim, 0.1, from),
    "7 set to 0.001": (victim, from) => strike(victim, 7, from, (event) => { event.damage = 0.001; }),
    "7 set to 0.01": (victim, from) => strike(victim, 7, from, (event) => { event.damage = 0.01; }),
    "7 set to 0.1": (victim, from) => strike(victim, 7, from, (event) => { event.damage = 0.1; }),
};

async function measure(t, kinds) {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    t.hold(player, new ItemStack(SWORD));
    for (const [type, iron] of kinds) {
        const victim = type === "player" ? t.player(0, 0, 2) : t.spawn(`minecraft:${type}`, 0, 0, 2);
        if (type !== "player") victim.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
        await t.wait(20);
        for (const [how, hit] of Object.entries(HOWS)) for (const gap of [1, 4, 9]) {
            if (!victim.isValid) { t.log("gone", type, how, gap); return; }
            if (type === "player") armor(t, victim, iron);
            else if (iron) for (const [slot, piece] of [["head", "helmet"], ["chest", "chestplate"], ["legs", "leggings"], ["feet", "boots"]]) victim.runCommand(`replaceitem entity @s slot.armor.${slot} 0 iron_${piece}`);
            full(victim);
            full(player);
            player.teleport(t.at(0.5, 0, 0.5));
            victim.teleport(t.at(0.5, 0, 2.5));
            await t.wait(12);
            victim.teleport(t.at(0.5, 0, 2.5));
            player.lookAtEntity(victim);
            await t.wait(1);
            full(victim);
            const list = [], after = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => { if (hurtEntity.id === victim.id) list.push(round(damage)); });
            const before = t.health(victim), did = hit(victim, player), left = t.health(victim), angry = victim.target?.id === player.id;
            await t.wait(gap);
            const far = round(victim.location.z - t.at(0, 0, 2.5).z), then = t.health(victim), calls = list.length;
            if (gap < 9) { victim.teleport(t.at(0.5, 0, 2.5)); player.lookAtEntity(victim); }
            player.attackEntity(victim);
            await t.wait(1);
            world.afterEvents.entityHurt.unsubscribe(after);
            t.log("TINY", type, iron ? "iron" : "", how, "click after", gap, { did, lost: round(before - left), later: round(left - then), list, calls, click: round(then - t.health(victim)), far, angry, angryLater: victim.target?.id === player.id, worn: type === "player" ? worn(victim) : undefined });
        }
        if (type === "player") armor(t, victim, false);
        victim.teleport(t.at(20, 0, 20));
        if (type !== "player") victim.remove();
    }
}
test("probe: tiny hits on mobs", (t) => measure(t, [["cow", false], ["husk", false], ["husk", true]]), { ticks: 4000 });
test("probe: tiny hits on more mobs", (t) => measure(t, [["zombie_pigman", false], ["wolf", false], ["spider", false]]), { ticks: 4000 });
test("probe: tiny hits on players", (t) => measure(t, [["player", false], ["player", true]]), { ticks: 4000 });

test("probe: a tiny hit and the health goes down by itself", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(20);
    t.hold(player, new ItemStack(SWORD));
    for (const type of ["player", "cow", "magma_cube", "wither", "ender_dragon", "warden"]) {
        const victim = type === "player" ? t.player(0, 0, 2) : t.spawn(`minecraft:${type}`, 0, 0, 2);
        await t.wait(type === "wither" ? 240 : 20);
        if (!victim.isValid) { t.log("DOWN", type, "gone"); continue; }
        full(victim);
        player.teleport(t.at(0.5, 0, 0.5));
        full(player);
        const health = victim.getComponent("minecraft:health"), list = [], note = () => list.push(`${system.currentTick - start}:${round(health.currentValue)}`);
        const start = system.currentTick;
        note();
        const did = strike(victim, 0.01, player);
        note();
        health.setCurrentValue(health.currentValue - 7);
        note();
        for (let i = 0; i < 4 && victim.isValid; i++) { await t.wait(1); note(); }
        t.log("DOWN", type, { did, list });
        if (type === "player") victim.teleport(t.at(20, 0, 20)); else victim.remove();
    }
}, { ticks: 2000 });

test("probe: animations for one player only", async (t) => {
    const player = t.player(0, 0, 0), other = t.player(0, 0, 3);
    await t.wait(20);
    const start = Date.now();
    for (let i = 0; i < 1000; i++) player.playAnimation("animation.player.attack.positions", { controller: "quality_of_life.probe", stopExpression: "0", players: [player] });
    const middle = Date.now();
    for (let i = 0; i < 1000; i++) player.getEntitiesFromViewDirection({ maxDistance: 3 });
    t.log("COST of 1000", { play: middle - start, ray: Date.now() - middle, seen: player.getEntitiesFromViewDirection({ maxDistance: 5 }).map((hit) => [hit.entity.typeId, round(hit.distance)]), other: other.name.length });
    const swings = [], hook = world.afterEvents.playerSwingStart?.subscribe(({ player: who, swingSource }) => swings.push([system.currentTick, who.id === player.id, swingSource]));
    const hurts = [], hurt = world.beforeEvents.entityHurt.subscribe(() => hurts.push(system.currentTick));
    player.lookAtEntity(other);
    await t.wait(2);
    t.hold(player, new ItemStack(SWORD));
    for (let i = 0; i < 3; i++) { player.attackEntity(other); await t.wait(12); }
    player.attack();
    await t.wait(3);
    if (hook) world.afterEvents.playerSwingStart.unsubscribe(hook);
    world.beforeEvents.entityHurt.unsubscribe(hurt);
    t.log("SWINGS", swings, hurts);
});
