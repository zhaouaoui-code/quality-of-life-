// Only for now: what a click of a real player does that comes too early.
import { EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", KATANA = "quality_of_life:katana", SWORD = `${M}iron_sword`;
const round = (n) => Math.round(n * 100) / 100;
const full = (e) => e.getComponent("minecraft:health").resetToMaxValue();
const healthOf = (e) => e.getComponent("minecraft:health").currentValue;

test("a real player clicks", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node samurai.js Samurai");
    const find = () => world.getAllPlayers().find((one) => one.name === "Samurai");
    await t.until(find, 3000, "joining");
    const real = find(), simulated = t.player(20, 0, 0);
    await t.wait(40);
    const kinds = { real: { player: real, x: 0 }, simulated: { player: simulated, x: 20 } };
    const arm = (player, main, off) => {
        player.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(main));
        player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, off && new ItemStack(off));
    };
    const spot = (mob, x, z) => { mob.teleport(t.at(x + 0.5, 0, z + 0.5), { rotation: { x: 0, y: 180 } }); mob.clearVelocity(); };
    const spawn = (type, x, z) => {
        const mob = t.dimension.spawnEntity(type, t.at(x + 0.5, 0, z + 0.5));
        for (const [name, amplifier] of [["slowness", 200], ["health_boost", 24], ["weakness", 100], ["fire_resistance", 0]]) mob.addEffect(name, 20000, { amplifier, showParticles: false });
        return mob;
    };
    for (const { player, x } of Object.values(kinds)) {
        player.selectedSlotIndex = 0;
        player.teleport(t.at(x + 0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    }
    await t.wait(40);
    const hit = (player, mob) => player === real ? player.sendMessage(`DO hit ${mob.id}`) : player.attackEntity(mob);
    let begin = 0, events = [];
    const note = (who, what) => events.push(`${system.currentTick - begin}${what}`);
    const mine = (e) => e === real || e?.id === real.id || e?.id === simulated.id;
    world.beforeEvents.entityHurt.subscribe((e) => { if (mine(e.damageSource.damagingEntity)) note(0, `?${round(e.damage)}`); });
    world.afterEvents.entityHurt.subscribe((e) => { if (mine(e.damageSource.damagingEntity)) note(0, `hurt${round(e.damage)}`); });
    world.afterEvents.entityHitEntity.subscribe((e) => { if (mine(e.damagingEntity)) note(0, "hit"); });
    world.afterEvents.playerSwingStart.subscribe((e) => { if (mine(e.player)) note(0, `swing:${e.swingSource}`); });
    // 1. What the game says about a second click
    for (const [who, { player, x }] of Object.entries(kinds)) {
        const cow = spawn(`${M}cow`, x, 2);
        await t.wait(20);
        for (const [main, off] of [[SWORD], [KATANA, KATANA]]) {
            arm(player, main, off);
            for (const ago of [1, 3, 6, 7, 8, 9, 10, 11]) {
                spot(cow, x, 2);
                full(cow);
                await t.wait(25);
                spot(cow, x, 2);
                full(cow);
                await t.wait(2);
                begin = system.currentTick;
                events = [];
                hit(player, cow);
                await t.wait(ago);
                const before = healthOf(cow);
                hit(player, cow);
                for (let i = 0; i < 3; i++) {
                    await t.wait(1);
                    const v = cow.getVelocity();
                    note(0, ` ${round(healthOf(cow))} v${round(v.x)},${round(v.y)},${round(v.z)}`);
                }
                t.log(who, main.split(":")[1], "again after", ago, "had", before, events.join("; "));
            }
        }
        cow.remove();
    }
    // 2. How far clicks that come too early push
    for (const [who, { player, x }] of Object.entries(kinds)) for (const type of ["husk", "cow"]) for (const runs of [false, true]) for (const [main, off] of [[SWORD], [KATANA, KATANA]]) {
        arm(player, main, off);
        const found = {};
        for (const gap of [1, 3, 5, 7, 8, 60]) {
            const mob = spawn(M + type, x, 2);
            player.teleport(t.at(x + 0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
            await t.wait(30);
            spot(mob, x, 2);
            full(mob);
            if (who === "real") player.sendMessage(`DO run ${runs}`);
            await t.wait(5);
            let far = 0, high = 0, sprints = 0;
            const start = healthOf(mob);
            for (let i = 0; i < 60; i++) {
                if (who !== "real") player.isSprinting = runs;
                if (i % gap === 0) hit(player, mob);
                await t.wait(1);
                if (player.isSprinting) sprints++;
                const at = t.relative(mob.location);
                far = Math.max(far, Math.hypot(at.x - x - 0.5, at.z - 2.5));
                high = Math.max(high, at.y);
            }
            found[gap] = `${round(far)} far, ${round(high)} high, lost ${round(start - healthOf(mob))}, ran ${sprints}, he is at ${JSON.stringify(Object.values(t.relative(player.location)).map(round))}`;
            if (who === "real") player.sendMessage("DO run false");
            player.isSprinting = false;
            mob.remove();
        }
        t.log("PUSH", who, type, runs ? "running" : "standing", main.split(":")[1], found);
    }
    real.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 9000 });
