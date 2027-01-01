// Only for now: how much the clicks of a real player wear the katanas, and how far a real player flies who is hit by another one.
import { EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", KATANA = "quality_of_life:katana", SWORD = `${M}iron_sword`;
const round = (n) => Math.round(n * 100) / 100;
const full = (e) => e.getComponent("minecraft:health").resetToMaxValue();
const healthOf = (e) => e.getComponent("minecraft:health").currentValue;
const handOf = (player, slot) => player.getComponent("minecraft:equippable").getEquipment(slot);

test("real players click", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node samurai.js Samurai");
    const find = (name) => world.getAllPlayers().find((one) => one.name === name);
    await t.until(() => find("Samurai"), 3000, "joining");
    await t.wait(40);
    console.info("[RUN] cd tools/client && node samurai.js Target");
    await t.until(() => find("Target"), 1500, "joining");
    const real = find("Samurai"), target = find("Target");
    await t.wait(60);
    const say = (player, text) => player.sendMessage(`DO ${text}`);
    const arm = (player, main, off) => {
        player.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(main));
        player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, off && new ItemStack(off));
    };
    const wear = () => [EquipmentSlot.Mainhand, EquipmentSlot.Offhand].map((slot) => {
        // The item has to stay there as long as one reads it
        const katana = handOf(real, slot);
        return katana?.getComponent("minecraft:durability")?.damage;
    });
    for (const [player, z] of [[real, 0.5], [target, 20.5]]) {
        player.selectedSlotIndex = 0;
        player.teleport(t.at(0.5, 0, z), { rotation: { x: 10, y: 0 } });
        player.addEffect("saturation", 20000, { amplifier: 5, showParticles: false });
        player.addEffect("health_boost", 20000, { amplifier: 59, showParticles: false });
    }
    await t.wait(40);

    // 1. What clicks cost
    const cow = t.dimension.spawnEntity(`${M}cow`, t.at(0.5, 0, 2.5));
    for (const [name, amplifier] of [["slowness", 200], ["health_boost", 59]]) cow.addEffect(name, 20000, { amplifier, showParticles: false });
    const spot = () => { cow.teleport(t.at(0.5, 0, 2.5), { rotation: { x: 0, y: 180 } }); cow.clearVelocity(); };
    const TEN = Array(10).fill(10), none = (n) => Array(n).fill(0);
    for (const [name, hands, gaps, up] of [
        ["one iron sword, every 10", [SWORD], TEN, none(10)], ["one iron sword, every 3", [SWORD], Array(20).fill(3), none(20)], ["one katana, every 3", [KATANA], Array(20).fill(3), none(20)],
        ["two, every 10", [KATANA, KATANA], TEN, none(10)], ["two, every 10, some come early", [KATANA, KATANA], TEN, [2, 1, 2, 2, 1, 2, 0, 2, 1, 1]], ["the same again", [KATANA, KATANA], TEN, [0, 2, 1, 0, 2, 1, 0, 2, 1, 0]],
        ["two, every 3", [KATANA, KATANA], Array(20).fill(3), none(20)], ["two, every 5", [KATANA, KATANA], Array(20).fill(5), none(20)],
    ]) {
        spot();
        arm(real, ...hands);
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        full(cow);
        await t.wait(40);
        const start = healthOf(cow), hits = [], heard = [];
        const hook = world.afterEvents.entityHitEntity.subscribe(({ damagingEntity }) => { if (damagingEntity.id === real.id) heard.push(wear()[0]); });
        let before = start;
        const look = system.runInterval(() => { const now = healthOf(cow); if (now < before) hits.push(round(before - now)); before = now; });
        say(real, `clicks ${JSON.stringify({ id: cow.id, gaps, up, down: 0 })}`);
        const total = gaps.reduce((a, b) => a + b, 0) + 15;
        for (let i = 0; i < total; i += 5) { await t.wait(5); spot(); }
        system.clearRun(look);
        world.afterEvents.entityHitEntity.unsubscribe(hook);
        t.log("WEAR", name, "clicks", gaps.length, "heard", heard.length, "hits", hits.length, "lost", round(start - healthOf(cow)), "worn", wear(), "main hand when the add-on hears of each click", heard.join());
    }
    cow.remove();

    // What one click on another player looks and sounds like, on the ground and out of a jump
    for (const [name, hands] of [["an iron sword", [SWORD]], ["two katanas", [KATANA, KATANA]]]) for (const falls of [false, true]) {
        arm(real, ...hands);
        target.teleport(t.at(0.5, 0, 2.5), { rotation: { x: 10, y: 180 } });
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        full(target);
        await t.wait(35);
        if (falls) real.applyKnockback({ x: 0, z: 0 }, 0.5);
        await t.wait(falls ? 9 : 1);
        const ticks = [], hooks = [world.afterEvents.entityHitEntity.subscribe(() => ticks.push(`hit ${system.currentTick}`)), world.afterEvents.entityHurt.subscribe(({ damage }) => ticks.push(`hurt ${system.currentTick} ${round(damage)}`))];
        say(real, `noise ${name}${falls ? ", falling" : ""}`);
        say(target, `noise ${name}${falls ? ", falling" : ""}`);
        say(real, `hit ${target.id}`);
        const state = [];
        for (let i = 0; i < 6; i++) { state.push([real.isFalling, real.isOnGround, round(t.relative(real.location).y)].join("/")); await t.wait(1); }
        await t.wait(15);
        world.afterEvents.entityHitEntity.unsubscribe(hooks[0]);
        world.afterEvents.entityHurt.unsubscribe(hooks[1]);
        t.log("ONE", name, falls ? "falling" : "", ticks.join(", "), state.join(" "));
    }

    // 2. How far a real player flies
    for (const turn of [1, 2, 3]) for (const [name, hands] of [["two katanas", [KATANA, KATANA]], ["an iron sword", [SWORD]]]) for (const runs of [false, true]) for (const gap of turn === 1 || hands.length === 2 ? [1, 3, 5, 8, 10, 100] : []) {
        say(real, "run false");
        arm(real, ...hands);
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        target.teleport(t.at(0.5, 0, 2.5), { rotation: { x: 10, y: 180 } });
        full(target);
        await t.wait(35);
        say(target, "fly");
        say(real, `run ${runs ? "flags" : "false"}`);
        await t.wait(3);
        let far = 0, high = 0, away = 0, sprints = 0, health = healthOf(target);
        const first = health, path = [], start = t.relative(target.location);
        say(real, `clicks ${JSON.stringify({ id: target.id, gaps: Array(Math.ceil(100 / gap)).fill(gap), up: none(Math.ceil(100 / gap)), down: 0 })}`);
        for (let i = 0; i < 110; i++) {
            // One who runs stays where they are
            if (runs) real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
            await t.wait(1);
            if (real.isSprinting) sprints++;
            health = healthOf(target);
            const at = t.relative(target.location), { center, extent } = target.getAABB(), eyes = real.getHeadLocation();
            far = Math.max(far, Math.hypot(at.x - start.x, at.z - start.z));
            high = Math.max(high, at.y);
            away = Math.max(away, Math.hypot(...["x", "y", "z"].map((axis) => Math.max(Math.abs(center[axis] - eyes[axis]) - extent[axis], 0))));
            if (i < 16) path.push(`${round(at.z - start.z)}/${round(at.y)}`);
        }
        const what = `${name}, ${runs ? "running" : "standing"}, every ${gap}`;
        say(target, `land ${what}`);
        await t.wait(3);
        t.log("PUSH", what, `: ${round(far)} far, ${round(high)} high, ${round(away)} away, lost ${round(first - health)}, ran ${sprints}`, path.join(" "));
    }
    for (const player of [target, real]) say(player, "leave");
    await t.wait(40);
}, { ticks: 18000 });
