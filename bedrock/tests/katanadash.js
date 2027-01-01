import { EntityDamageCause as Cause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 1000) / 1000;
const spot = ({ x, y, z }) => [x, y, z].map(round).join(" ");
const healthOf = (e) => e.getComponent("minecraft:health");

/** Pushes somebody like a dash would, and writes down where they are. */
async function push(t, name, player, { ticks = 6, way = { x: 0, z: 1 }, speed = 7 / 6, up = () => 0, how = "knock", after = 8 } = {}) {
    const start = t.relative(player.location), lines = [];
    for (let i = 0; i < ticks + after; i++) {
        if (i < ticks) {
            if (how !== "bare") player.clearVelocity();
            if (how === "impulse") player.applyImpulse({ x: way.x * speed, y: up(i), z: way.z * speed });
            else player.applyKnockback({ x: way.x * speed / 0.4, z: way.z * speed / 0.4 }, up(i));
        }
        const set = player.getVelocity();
        await t.wait(1);
        const at = t.relative(player.location);
        lines.push(`${i}: set ${spot(set)} | moved ${round(at.x - start.x)} ${round(at.y - start.y)} ${round(at.z - start.z)}${player.isOnGround ? " g" : ""}`);
    }
    t.log(name, "\n" + lines.join("\n"));
}

async function somebody(t, x = 0, y = 0, z = 0, options) {
    const player = t.player(x, y, z, options);
    await t.wait(15);
    player.teleport(t.at(x + 0.5, y, z + 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(5);
    return player;
}


/** Who can't be hurt right now. */
const safe = new Set(), seen = [];
world.beforeEvents.entityHurt.subscribe((event) => {
    const { hurtEntity, damageSource: { cause, damagingProjectile: shot }, damage } = event;
    if (!safe.has(hurtEntity.id)) return;
    seen.push(`${system.currentTick} ${cause} ${damage} ${shot?.isValid ? `${shot.typeId} v ${spot(shot.getVelocity())} at ${spot(shot.location)}` : ""}`);
    event.cancel = true;
});

const M = "minecraft:";
/** Falls from 12 blocks up, and after some ticks goes level for 6 ticks. */
async function fall(t, name, { wait = 8, up, how = "clear", ticks = 6 }) {
    const player = await somebody(t, 0, 0, -20);
    healthOf(player).resetToMaxValue();
    player.teleport(t.at(0.5, 12, -19.5), { rotation: { x: 0, y: 0 } });
    await t.wait(1 + wait);
    const from = t.relative(player.location).y, lines = [];
    for (let i = 0; i < ticks; i++) {
        const now = player.getVelocity();
        if (how === "clear") player.clearVelocity();
        player.applyImpulse({ x: how === "clear" ? 0 : -now.x, y: how === "clear" ? up : up - now.y, z: 7 / 6 - (how === "clear" ? 0 : now.z) });
        await t.wait(1);
        lines.push(round(t.relative(player.location).y));
    }
    const low = t.relative(player.location).y;
    await t.until(() => player.isOnGround, 100, "the ground");
    await t.wait(5);
    t.log(name, "from", round(from), "to", round(low), lines.join(" "), "lost", 20 - healthOf(player).currentValue);
    player.disconnect();
    await t.wait(2);
}
test("probe: falls that go on", async (t) => {
    await fall(t, "no dash", { ticks: 0, up: 0 });
    for (const up of [0, -0.0001, -0.001, -0.01, -0.05, -0.1]) await fall(t, `cleared, up ${up}`, { up });
    for (const up of [0, -0.001, -0.01]) await fall(t, `impulse only, up ${up}`, { up, how: "impulse" });
}, { ticks: 1500 });
test("probe: falls by a script", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    for (const [name, boots] of [["bare", undefined], ["iron", new ItemStack(`${M}iron_boots`)]]) for (const cause of [Cause.fall, Cause.override, Cause.magic]) {
        t.wear(player, "Feet", boots);
        healthOf(player).resetToMaxValue();
        await t.wait(15);
        player.applyDamage(8, { cause });
        await t.wait(2);
        t.log(name, cause, "lost", 20 - healthOf(player).currentValue);
    }
}, { ticks: 600 });

world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource: { cause, damagingEntity } }) => {
    if (deadEntity.isValid) console.info(`[TEST] note died: ${deadEntity.typeId} ${cause} by ${damagingEntity?.typeId}`);
});
test("probe: who killed it", async (t) => {
    const player = await somebody(t, 0, 0, 0);
    for (const cause of [Cause.entityAttack, Cause.magic, Cause.override, Cause.wither, Cause.contact, Cause.none]) for (const by of [player, undefined]) {
        const husk = t.spawn(`${M}blaze`, 3, 0, 6);
        await t.wait(5);
        healthOf(husk).setCurrentValue(0.5);
        husk.applyDamage(10000, by ? { cause, damagingEntity: by } : { cause });
        await t.wait(25);
        t.log(cause, by ? "by a player" : "by nobody", "alive", husk.isValid && healthOf(husk).currentValue, "experience", t.entities(`${M}xp_orb`).length, "things", t.entities(`${M}item`).length);
        for (const e of [...t.entities(`${M}xp_orb`), ...t.entities(`${M}item`)]) e.remove();
        player.teleport(t.at(0.5, 0, 0.5));
    }
    for (const cause of [Cause.entityAttack, Cause.magic, Cause.override, Cause.wither, Cause.contact]) {
        const victim = t.player(4, 0, 0, { name: `v_${cause}` });
        await t.wait(15);
        t.wear(victim, "Offhand", `${M}totem_of_undying`);
        healthOf(victim).setCurrentValue(0.5);
        await t.wait(2);
        victim.applyDamage(10000, { cause, damagingEntity: player });
        await t.wait(2);
        t.log("totem,", cause, "alive", healthOf(victim)?.currentValue, "effects", victim.getEffects().map(({ typeId, amplifier, duration }) => `${typeId} ${amplifier} ${duration}`).join(", "), "totem", victim.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Offhand)?.typeId);
        victim.disconnect();
    }
}, { ticks: 1500 });
test("probe: rays that begin inside", async (t) => {
    const ray = (y, z, dy, dz, far = 3) => {
        const hit = t.dimension.getBlockFromRay(t.at(0.5, y, z), { x: 0, y: dy, z: dz }, { maxDistance: far, includePassableBlocks: false, includeLiquidBlocks: false });
        return hit ? `${hit.block.typeId} at ${spot(t.relative(hit.block.location))} ${hit.face} ${spot(hit.faceLocation)}` : "-";
    };
    for (const [name, states] of [["stone"], ["stone_block_slab"], ["oak_fence"], ["glass_pane"], ["stone_stairs", { weirdo_direction: 2 }]]) {
        t.fill(0, 0, 0, 0, 2, 0, `${M}${name}`, states);
        await t.wait(1);
        t.log(name, "down from inside", ray(1.5, 0.5, -1, 0), "| down from inside below", ray(1.2, 0.5, -1, 0), "| ahead from inside", ray(1.3, 0.2, 0, 1), "| ahead", ray(0.3, -0.5, 0, 1), "| 1 step ahead", ray(0.3, -0.5, 0, 1, 1), "| 0 steps", ray(0.3, -0.5, 0, 1, 0));
    }
    try { t.log("unloaded", t.dimension.getBlockFromRay({ x: 30000, y: -50, z: 30000 }, { x: 0, y: -1, z: 0 }, { maxDistance: 20 })?.block.typeId); } catch (e) { t.log("unloaded", String(e)); }
});
test("probe: nothing but the void", async (t) => {
    const player = await somebody(t, 0, 0, 0);
    safe.add(player.id);
    seen.length = 0;
    player.runCommand("kill @s");
    await t.wait(3);
    t.log("killed", seen.splice(0).join(" / "), healthOf(player)?.currentValue);
    safe.delete(player.id);
    const other = t.player(5, 0, 0);
    await t.wait(15);
    safe.add(other.id);
    other.teleport({ ...other.location, y: -120 });
    for (let i = 0; i < 10; i++) { await t.wait(10); t.log("void", round(other.location.y), seen.splice(0).join(" / "), healthOf(other)?.currentValue); }
    safe.delete(other.id);
}, { ticks: 800 });
test("probe: how far a hit pushes", async (t) => {
    const player = await somebody(t, 0, 0, 0);
    for (const way of ["as it is", "cleared"]) for (const type of ["husk", "spider", "cow"]) {
        const mob = t.spawn(M + type, 0, 0, 2);
        mob.addEffect("slowness", 2000, { amplifier: 250 });
        await t.wait(15);
        const from = mob.location, before = mob.getVelocity();
        mob.applyDamage(0.001, { cause: Cause.entityAttack, damagingEntity: player });
        const pushed = mob.getVelocity();
        if (way === "cleared") { mob.clearVelocity(); mob.applyImpulse(before); }
        await t.wait(15);
        t.log(type, way, "was", spot(before), "pushed", spot(pushed), "moved", spot({ x: mob.location.x - from.x, y: mob.location.y - from.y, z: mob.location.z - from.z }));
        mob.remove();
    }
}, { ticks: 800 });
test("probe: past a shulker", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    for (const how of ["teleport", "tryTeleport"]) {
        const ones = [-16, -14].map((z) => t.spawn(`${M}shulker`, 0, 0, z));
        await t.wait(5);
        for (let i = 0; i < 6; i++) {
            player.clearVelocity();
            const { z } = t.relative(player.location);
            const shulker = ones.find((one) => { const far = t.relative(one.location).z - z; return far > 0 && far < 7 / 6 + 0.9; });
            if (shulker) {
                const to = t.at(0.5, 0, t.relative(shulker.location).z + 0.85);
                t.log(how, "over", how === "teleport" ? player.teleport(to, { keepVelocity: true }) : player.tryTeleport(to, { keepVelocity: true, checkForBlocks: true }));
            }
            player.applyImpulse({ x: 0, y: 0, z: 7 / 6 });
            await t.wait(1);
            t.log(how, i, spot(t.relative(player.location)));
        }
        for (const one of ones) one.remove();
        player.clearVelocity();
        player.teleport(t.at(0.5, 0, -19.5), { rotation: { x: 0, y: 0 } });
        await t.wait(10);
    }
}, { ticks: 800 });
test("probe: a running jump", async (t) => {
    const player = await somebody(t, 0, 0, -30);
    player.isSprinting = true;
    for (const [name, at] of [["as it is", 99], ["level at the top", 6], ["level later", 10]]) {
        player.moveRelative(0, 1, 1);
        await t.wait(8);
        const from = t.relative(player.location).z, lines = [];
        player.jump();
        for (let i = 0; i < 40; i++) {
            if (i >= at && i < at + 6) { player.clearVelocity(); player.applyImpulse({ x: 0, y: 0, z: 7 / 6 }); }
            if (i === at + 6) { player.clearVelocity(); player.applyImpulse({ x: 0, y: 0, z: 0.28 }); }
            await t.wait(1);
            const { y, z } = t.relative(player.location);
            lines.push(`${round(z - from)} ${round(y)}`);
            if (i > 3 && player.isOnGround) break;
        }
        t.log(name, lines.join(" | "));
        player.stopMoving();
        player.clearVelocity();
        player.teleport(t.at(0.5, 0, -29.5), { rotation: { x: 0, y: 0 } });
        await t.wait(10);
    }
}, { ticks: 800 });
