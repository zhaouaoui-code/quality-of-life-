// Only for now: how a dash of a real player looks to the server, also if somebody takes them away in the middle of it, and what their game hears.
import { EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const DASH = "quality_of_life:dash_katana", SLASH = "quality_of_life:katana", COOLDOWN = "quality_of_life_dash_katana";
const round = (n) => Math.round(n * 100) / 100, spot = ({ x, y, z }) => [x, y, z].map(round).join("/");
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life_test:dash" && id !== "quality_of_life_test:guard") return;
    const answer = JSON.parse(message);
    answers.set(answer.player, { ...answers.get(answer.player), ...answer });
});

/** What the game tells of the presses. */
const events = [], note = (name) => (event) => void events.push(`${system.currentTick % 1000} ${name}${event.isFirstEvent === undefined ? "" : ` ${event.isFirstEvent}`}${event.cancel ? " no" : ""}`);
world.beforeEvents.itemUse.subscribe(note("use"));
world.afterEvents.itemUse.subscribe(note("used"));
world.beforeEvents.playerInteractWithBlock.subscribe(note("block"));
world.afterEvents.playerInteractWithBlock.subscribe(note("blocked"));
world.afterEvents.itemStartUse.subscribe(note("start"));
world.afterEvents.itemStopUse.subscribe(note("stop"));
world.afterEvents.itemReleaseUse.subscribe(note("release"));

test("who is angry", async (t) => {
    const player = t.player(0, 0, 0), told = [];
    const listen = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity, eventId }) => { if (/angry|calm|important/.test(eventId)) told.push(`${system.currentTick - start} ${entity.typeId} ${eventId}`); });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listen));
    let start = 0;
    await t.wait(20);
    for (const type of ["enderman", "zombie_pigman", "piglin", "piglin_brute"]) for (const held of [false, true]) {
        const mob = t.spawn(`minecraft:${type}`, 0, 0, 5), other = type === "zombie_pigman" ? t.spawn(`minecraft:${type}`, 4, 0, 5) : undefined, list = [];
        if (held) mob.addEffect("slowness", 2000, { amplifier: 255 });
        start = system.currentTick;
        told.length = 0;
        player.addEffect("resistance", 2000, { amplifier: 255 });
        let last = "";
        for (let i = 0; i < 90 && mob.isValid; i++) {
            if (type === "enderman") player.teleport(t.at(0.5, 0, 0.5), { facingLocation: mob.getHeadLocation() });
            if (i % 20 === 5) other?.applyDamage(1, { cause: "entityAttack", damagingEntity: player });
            const movement = mob.getComponent("minecraft:movement"), now = `${mob.target?.typeId} ${round(movement.currentValue)} ${round(movement.defaultValue)}`;
            if (now !== last) list.push(`${i}: ${now}`);
            last = now;
            await t.wait(1);
        }
        t.log("ANGRY", type, held, list.join(", "), "|", told.join(", "));
        if (mob.isValid) mob.remove();
        other?.remove();
        await t.wait(5);
    }
}, { ticks: 1200 });

test("presses of a simulated player", async (t) => {
    const player = t.player(0, 0, 0);
    player.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(DASH));
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack(DASH));
    t.set(1, 0, 1, "minecraft:stone");
    await t.wait(20);
    for (const [name, act] of Object.entries({ air: () => player.useItemInSlot(0), block: () => player.useItemInSlotOnBlock(0, t.at(1, 0, 1)) })) for (const every of [1, 2, 5]) {
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        player.runCommand("scriptevent quality_of_life:dash_rest 25");
        await t.wait(1);
        events.length = 0;
        const path = [];
        for (let i = 0; i < 50; i++) {
            if (i % every === 0) act();
            path.push(`${round(t.relative(player.location).z)}|${player.getItemCooldown(COOLDOWN)}`);
            await t.wait(1);
        }
        t.log(name, "every", every, "ticks, now", system.currentTick % 1000, events.join(", "), "way", path.join(" "));
    }
}, { ticks: 600 });

test("a real player dashes", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node dasher.js Dasher");
    const find = () => world.getAllPlayers().find((one) => one.name === "Dasher");
    await t.until(find, 3000, "joining");
    await t.wait(60);
    let real = find();
    const tell = (text) => real.sendMessage(`DO ${text}`);
    const arm = (main = DASH, off = DASH) => {
        real.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(main));
        real.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack(off));
    };
    const look = async () => {
        answers.delete(real.id);
        real.runCommand("scriptevent quality_of_life:dash_look");
        real.runCommand("scriptevent quality_of_life:guard_look");
        await t.until(() => answers.get(real.id)?.dashes !== undefined && answers.get(real.id)?.guards !== undefined, 20, "an answer");
        const { dashes, guards, waits, rests, says } = answers.get(real.id);
        return { dashes, guards, waits, rests, says, cooldown: real.getItemCooldown(COOLDOWN), block: real.getItemCooldown("quality_of_life_katana") };
    };
    real.selectedSlotIndex = 0;
    real.addEffect("saturation", 20000, { amplifier: 5, showParticles: false });
    const friend = t.player(0, 0, 3);
    friend.addEffect("resistance", 20000, { amplifier: 5 });
    await t.wait(20);
    const eyes = real.getHeadLocation().y - real.location.y;
    const start = async () => {
        real.runCommand("scriptevent quality_of_life:dash_rest 0");
        arm();
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        tell(`floor ${t.at(0, 0, 0).y + 1.62001}`);
        await t.wait(30);
    };
    t.log("eyes", eyes, real.getHeadLocation());
    const rush = async (name, take, { at = 1.6, walks = false, ms = 0 } = {}) => {
        friend.teleport(t.at(0.5, 0, 3.5));
        tell(`late ${ms}`);
        await start();
        if (walks) { tell("walk true"); await t.wait(10); }
        const path = [];
        let taken = -1;
        tell("listen");
        events.length = 0;
        await t.wait(2);
        const from = t.relative(real.location).z;
        tell("use");
        for (let i = 0; i < 36; i++) {
            const here = t.relative(real.location);
            path.push(`${i}: ${spot(here)} v ${spot(real.getVelocity())}`);
            if (taken < 0 && take && here.z - from > at) { taken = i; take(); }
            await t.wait(1);
        }
        tell("walk false");
        tell(`tell ${name}`);
        t.log("PATH", name, "taken", taken, path.join(", "));
        t.log("AFTER", name, await look(), events.join(", "));
        await t.wait(10);
    };
    for (const ms of [0, 100, 250]) {
        await rush(`plain, ${ms} ms late`, undefined, { ms });
        await rush(`running, ${ms} ms late`, undefined, { ms, walks: true });
        const command = (x, y, z) => () => { const at = t.at(x, y, z); real.runCommand(`tp @s ${at.x} ${at.y} ${at.z}`); };
        await rush(`a command back, ${ms} ms late`, command(0.5, 0, -6.5), { ms });
        await rush(`a command ahead, ${ms} ms late`, command(0.5, 0, 7.2), { ms });
        await rush(`a script ahead, ${ms} ms late`, () => real.teleport(t.at(0.5, 0, 7.2)), { ms });
        friend.teleport(t.at(0.5, 0, 3.5), { rotation: { x: -90, y: 0 } });
        friend.useItem(new ItemStack("minecraft:ender_pearl"));
        await rush(`a pearl ahead, ${ms} ms late`, () => {
            const [ball] = t.entities("minecraft:ender_pearl");
            if (!ball) return t.log("no pearl");
            ball.getComponent("minecraft:projectile").owner = real;
            ball.teleport(t.at(0.5, 0.6, 7.2));
            ball.clearVelocity();
            ball.applyImpulse({ x: 0, y: -1.5, z: 0 });
        }, { ms });
    }
    tell("late 0");

    // What a message does when it begins, and what they see of friends
    for (const pvp of [false, true]) {
        world.gameRules.pvp = pvp;
        await start();
        friend.teleport(t.at(0.5, 0, 3.5));
        arm(DASH, SLASH);
        tell("listen");
        await t.wait(4);
        tell("use");
        await t.wait(8);
        arm();
        await t.wait(4);
        tell("use");
        await t.wait(24);
        tell(`tell one of each, then a dash, pvp ${pvp}`);
        await t.wait(4);
    }
    // A press at a block while it recharges, and one in the air right after that
    real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    t.set(1, 0, 1, "minecraft:stone");
    const { x, y, z } = t.at(1, 0, 1);
    for (const wait of [1, 4, 8, 12]) {
        real.runCommand("scriptevent quality_of_life:dash_rest 20");
        await t.wait(3);
        events.length = 0;
        tell(`block ${x} ${y} ${z}`);
        await t.wait(5);
        real.runCommand("scriptevent quality_of_life:dash_rest 0");
        const before = real.location.z;
        await t.wait(wait);
        tell("use");
        await t.wait(20);
        t.log("BLOCK", wait, "ticks later", events.join(", "), "way", round(real.location.z - before));
        real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(10);
    }
    t.set(1, 0, 1, "minecraft:air");
    // Early presses
    tell("listen");
    real.runCommand("scriptevent quality_of_life:dash_rest 30");
    real.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    const path = [];
    for (let i = 0; i < 60; i++) { if (i % 2) tell("use"); await t.wait(1); path.push(round(t.relative(real.location).z)); }
    t.log("EARLY", path.join(" "), await look());
    tell("tell early presses");
    await t.wait(4);

    // Where the recharge goes with them
    const end = world.getDimension("the_end");
    for (const [name, go] of [["the End", () => real.teleport({ x: 30.5, y: 100, z: 0.5 }, { dimension: end })], ["back", () => real.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension })], ["death", () => real.kill()]]) {
        real.runCommand("scriptevent quality_of_life:dash_rest 190");
        real.runCommand("scriptevent quality_of_life:guard_rest 190");
        tell("listen");
        await t.wait(5);
        go();
        const list = [];
        for (let i = 0; i < 16; i++) { await t.wait(8); if (!real.isValid) break; const { waits, rests, cooldown, block } = await look(); list.push(`${waits}=${cooldown} ${rests}=${block}`); }
        t.log("RECHARGE", name, real.isValid, real.dimension.id, spot(real.location), list.join(", "));
        tell(`tell ${name}`);
        await t.wait(5);
    }
    real.runCommand("scriptevent quality_of_life:dash_rest 190");
    real.runCommand("scriptevent quality_of_life:guard_rest 190");
    await t.wait(30);
    tell("leave");
    await t.until(() => !find(), 200, "leaving");
    await t.wait(40);
    console.info("[RUN] cd tools/client && node dasher.js Dasher");
    await t.until(find, 1500, "coming back");
    real = find();
    const list = [];
    for (let i = 0; i < 16; i++) { await t.wait(8); const { waits, rests, cooldown, block } = await look(); list.push(`${waits}=${cooldown} ${rests}=${block}`); }
    t.log("RECHARGE", "coming back", list.join(", "));
    tell("tell coming back");
    await t.wait(10);
    tell("leave");
    await t.wait(20);
}, { ticks: 12000 });
