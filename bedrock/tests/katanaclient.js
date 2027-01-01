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
    real.addEffect("saturation", 20000, { amplifier: 5, showParticles: false });
    // How one runs
    const ways = {};
    const wall = (on) => { for (const x of [-1, 0, 1]) t.dimension.setBlockType(t.at(x, 0, 1), on ? "minecraft:stone" : "minecraft:air"); };
    for (const way of ["flags", "forward", "wall"]) {
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        wall(way === "wall");
        await t.wait(10);
        real.sendMessage(`DO run ${way === "wall" ? "forward" : way}`);
        let sprints = 0;
        for (let i = 0; i < 40; i++) { await t.wait(1); if (real.isSprinting) sprints++; }
        ways[way] = { sprints, at: Object.values(t.relative(real.location)).map(round) };
        real.sendMessage("DO run false");
        await t.wait(5);
    }
    wall(false);
    t.log("RUNS", ways);
    const way = ways.flags.sprints > 30 ? "flags" : "forward";
    // What everybody hears of somebody who is hit
    for (const [main, off] of [[SWORD], [KATANA, KATANA]]) for (let i = 0; i < 2; i++) {
        arm(real, main, off);
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        const cow = spawn(`${M}cow`, 0, 2), start = cow.location;
        await t.wait(30);
        real.sendMessage(`DO watch ${cow.id}`);
        hit(real, cow);
        const path = [];
        for (let j = 0; j < 12; j++) { await t.wait(1); path.push(`${round(cow.location.z - start.z)}/${round(cow.location.y - start.y)}`); }
        await t.wait(20);
        t.log("PATH", main, path.join(" "));
        cow.remove();
    }
    for (const kind of ["simulated", "area", "delay"]) {
        arm(simulated, KATANA, KATANA);
        simulated.teleport(t.at(20.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        const cow = spawn(`${M}cow`, 20, 2), start = cow.location;
        await t.wait(30);
        simulated.addTag("katana_clicks");
        cow.addTag("katana_clicked");
        begin = system.currentTick;
        events = [];
        try {
            if (kind === "simulated") simulated.attackEntity(cow);
            else simulated.runCommand(kind === "area" ? "schedule on_area_loaded add circle ~ ~ ~ 1 katana_click" : "schedule delay add katana_click 1 append");
        } catch (e) { t.log(kind, String(e)); }
        const path = [];
        for (let j = 0; j < 12; j++) { await t.wait(1); path.push(`${round(cow.location.z - start.z)}/${round(cow.location.y - start.y)}`); }
        t.log("PATH", kind, path.join(" "), events);
        cow.remove();
        await t.wait(40);
    }
    // What a real player hears who is hit
    for (const [main, off] of [[SWORD], [KATANA, KATANA]]) {
        arm(simulated, main, off);
        real.removeEffect("resistance");
        real.addEffect("health_boost", 20000, { amplifier: 24, showParticles: false });
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
        simulated.teleport(t.at(0.5, 0, 2.5), { rotation: { x: 10, y: 180 } });
        await t.wait(30);
        real.addTag("katana_clicked");
        simulated.addTag("katana_clicks");
        real.sendMessage("DO watch self");
        simulated.runCommand("schedule delay add katana_click 1 append");
        await t.wait(1);
        real.removeTag("katana_clicked");
        await t.wait(40);
        t.log("HEARS", main);
    }
    real.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    // Riders and leads
    arm(real, KATANA, KATANA);
    for (const [below, above] of [["horse", "player"], ["cow", "lead"], ["cow", "lead with a sword"], ["cow", "lead"]]) {
        arm(real, ...above.includes("sword") ? [SWORD] : [KATANA, KATANA]);
        const mob = spawn(M + below, 0, 2), rider = above === "player" ? simulated : undefined;
        if (below === "horse") mob.getComponent("minecraft:tamemount").tameToPlayer(false, simulated);
        if (above === "player") rider.teleport(t.at(0.5, 0, 4.5));
        const added = rider ? mob.getComponent("minecraft:rideable").addRider(rider) : (simulated.teleport(t.at(2.5, 0, 2.5)), await t.wait(5), mob.getComponent("minecraft:leashable").leashTo(simulated));
        await t.wait(20);
        const riders = () => above.startsWith("lead") ? mob.getComponent("minecraft:leashable").isLeashed : mob.getComponent("minecraft:rideable").getRiders().length;
        const before = riders(), from = mob.location, found = [];
        for (let i = 0; i < 2; i++) { hit(real, mob); await t.wait(12); found.push(riders(), ["x", "y", "z"].map((a) => round(mob.location[a] - from[a])).join("/"), JSON.stringify(t.relative(simulated.location))); }
        t.log("RIDES", below, above, added, before, found);
        if (above === "player") mob.getComponent("minecraft:rideable").ejectRiders();
        else rider?.remove();
        mob.remove();
        await t.wait(5);
    }
    simulated.teleport(t.at(20.5, 0, 0.5));
    // 2. How far clicks that come too early push
    for (const [who, { player, x }] of Object.entries({ real: kinds.real })) for (const type of ["husk", "zombie", "spider", "cow", "player"]) for (const runs of [false, true]) for (const [main, off] of [[SWORD], [KATANA, KATANA]]) {
        if (main === SWORD && !["husk", "player"].includes(type)) continue;
        arm(player, main, off);
        const found = {};
        wall(runs && way === "forward");
        for (const gap of runs ? [1, 3, 5, 7, 8, 10, 60] : [3, 10, 60]) {
            const mob = type === "player" ? t.player(x, 0, 2) : spawn(M + type, x, 2);
            if (type === "player") mob.addEffect("health_boost", 20000, { amplifier: 24, showParticles: false });
            player.teleport(t.at(x + 0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
            await t.wait(12);
            spot(mob, x, 2);
            full(mob);
            if (who === "real") player.sendMessage(`DO run ${runs && way}`);
            await t.wait(5);
            let far = 0, high = 0, sprints = 0, away = 0;
            const start = healthOf(mob);
            for (let i = 0; i < 60; i++) {
                if (runs) player.teleport(t.at(x + 0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
                if (i % gap === 0) hit(player, mob);
                await t.wait(1);
                if (player.isSprinting) sprints++;
                const at = t.relative(mob.location);
                far = Math.max(far, Math.hypot(at.x - x - 0.5, at.z - 2.5));
                high = Math.max(high, at.y);
                const { center, extent } = mob.getAABB(), eyes = player.getHeadLocation();
                away = Math.max(away, Math.hypot(...["x", "y", "z"].map((axis) => Math.max(Math.abs(center[axis] - eyes[axis]) - extent[axis], 0))));
            }
            found[gap] = `${round(far)} far, ${round(high)} high, ${round(away)} away, lost ${round(start - healthOf(mob))}, ran ${sprints}, he is at ${JSON.stringify(Object.values(t.relative(player.location)).map(round))}`;
            if (who === "real") player.sendMessage("DO run false");
            if (who !== "real") player.isSprinting = false;
            if (type === "player") mob.disconnect();
            else mob.remove();
        }
        t.log("PUSH", who, type, runs ? "running" : "standing", main.split(":")[1], found);
    }
    wall(false);
    // 3. What a player sees whose clicks come unevenly, and what they do
    arm(real, KATANA, KATANA);
    const cow = spawn(`${M}cow`, 0, 2);
    cow.addEffect("health_boost", 20000, { amplifier: 59, showParticles: false });
    const GAPS = [9, 11, 10, 9, 11, 8, 12, 9, 10, 11], TEN = Array(10).fill(10);
    real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 10, y: 0 } });
    for (const [name, gaps, up, down] of [
        ["every 10, near", TEN, Array(10).fill(0), 0], ["every 10, 1 tick each way", TEN, Array(10).fill(1), 1], ["every 10, 2 ticks each way", TEN, Array(10).fill(2), 2],
        ["every 10, some lose 1 or 2 ticks", TEN, [2, 1, 2, 2, 1, 2, 0, 2, 1, 1], 0], ["the same from further away", TEN, [3, 2, 3, 3, 2, 3, 1, 3, 2, 2], 1],
        ["clicks at 9 to 12", GAPS, Array(10).fill(0), 0], ["every 8", Array(13).fill(8), Array(13).fill(0), 0], ["every 7", Array(15).fill(7), Array(15).fill(0), 0], ["every 5", Array(21).fill(5), Array(21).fill(0), 0], ["every 3", Array(35).fill(3), Array(35).fill(0), 0],
        ["around the end of the patience", [32, 10, 31, 10, 30, 10, 29, 10, 33, 10, 34, 10], Array(12).fill(0), 0], ["the same from further away", [32, 10, 31, 10, 30, 10, 29, 10, 33, 10, 34, 10], Array(12).fill(1), 1],
    ]) {
        spot(cow, 0, 2);
        full(cow);
        await t.wait(40);
        begin = system.currentTick;
        events = [];
        real.sendMessage(`DO clicks ${JSON.stringify({ id: cow.id, gaps, up, down })}`);
        let lost = 0, before = healthOf(cow), last = 0;
        const list = [], total = gaps.reduce((a, b) => a + b, 0) + 12, look = system.runInterval(() => {
            const health = healthOf(cow);
            if (health < before) { list.push(`${system.currentTick - begin}:-${round(before - health)}`); lost += before - health; }
            before = health;
        });
        for (let i = 0; i < total; i += 5) { await t.wait(5); spot(cow, 0, 2); }
        system.clearRun(look);
        t.log("CLICKS", name, "lost", round(lost), "hits", list.length, list.join(" "), "| clicks at", events.filter((one) => one.endsWith("hit")).map((one) => parseInt(one)).join());
    }
    real.sendMessage("DO leave");
    await t.wait(20);
}, { ticks: 18000 });
