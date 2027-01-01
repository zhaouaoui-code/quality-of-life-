import { ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

const GOAT = "minecraft:goat", BERRIES = "quality_of_life:coffee_berries";

/** A grown goat that doesn't scream, or what the events say. */
async function goat(t, x, z, ...events) {
    const one = t.spawn(GOAT, x, 0, z);
    await t.wait(2);
    for (const event of events) one.triggerEvent(event);
    await t.wait(2);
    return one;
}

/** Makes a goat belong to somebody at once. */
async function own(t, player, one) {
    t.ok(one.getComponent("minecraft:tameable").tame(player), "it can't be tamed");
    await t.wait(3);
    return one;
}

/** Uses an item on a goat, from near by. @returns how many were used up */
async function use(t, player, one, item, amount = 16) {
    const { x, y, z } = one.location;
    player.teleport({ x: x + 1.5, y, z }, { facingLocation: one.getHeadLocation() });
    if (item) t.hold(player, item, amount);
    else player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, undefined);
    await t.wait(2);
    const did = player.interactWithEntity(one);
    await t.wait(2);
    return { did, used: item ? amount - (t.held(player)?.amount ?? 0) : 0 };
}

const distance = (a, b) => Math.hypot(a.location.x - b.location.x, a.location.z - b.location.z);
const about = (one) => ({ parts: one.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" "), health: one.getComponent("minecraft:health").currentValue, max: one.getComponent("minecraft:health").effectiveMax,
    speed: one.getComponent("minecraft:movement").currentValue, tamed: one.getComponent("minecraft:tameable")?.isTamed, owner: one.getComponent("minecraft:tameable")?.tamedToPlayerId, owner2: one.getComponent("minecraft:is_tamed")?.tamedToPlayerId });

/** Writes down all that gets hurt on this land. */
function hurts(t) {
    const list = [];
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => {
        if (!hurtEntity.isValid || Math.abs(hurtEntity.location.x - t.origin.x) > 70) return;
        list.push({ tick: t.now, who: hurtEntity.typeId.replace("minecraft:", ""), damage: +damage.toFixed(2), by: damageSource.damagingEntity?.typeId.replace("minecraft:", ""), cause: damageSource.cause, at: t.relative(hurtEntity.location) });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    return list;
}
const short = ({ x, z }) => `${x.toFixed(1)} ${z.toFixed(1)}`;

/** Watches for a while who is where. */
async function watch(t, ticks, step, ...entities) {
    const lines = [];
    for (let i = 0; i < ticks; i++) {
        t.now = i;
        if (i % step === 0) lines.push(`${i}: ${entities.map((e) => (e.isValid ? short(t.relative(e.location)) + (e.target ? `>${e.target.typeId.slice(10)}` : "") : "gone")).join(" | ")}`);
        await t.wait(1);
    }
    return lines;
}

test("taming", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const tries = [];
    let fed = 0;
    for (let i = 0; i < 12; i++) {
        const one = await goat(t, 5 + (i % 4) * 3, Math.floor(i / 4) * 3 - 4);
        if (i === 0) t.log("wild", about(one));
        let n = 0;
        for (; n < 30 && !one.getComponent("minecraft:tameable")?.isTamed; n++) {
            const { did, used } = await use(t, p, one, BERRIES);
            fed += used;
            if (i === 0) t.log("fed", did, used);
        }
        tries.push(n);
        if (i === 0) {
            await t.wait(3);
            t.log("tame", about(one));
            t.log("again", await use(t, p, one, BERRIES));
            one.getComponent("minecraft:health").setCurrentValue(20);
            t.log("hurt", await use(t, p, one, BERRIES), about(one).health);
        }
        one.remove();
    }
    t.log("tries", tries, "berries", fed);
}, { ticks: 2400 });

test("staying", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(10, 0, 10);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    t.log("follows", about(one));
    t.log("empty hand", await use(t, p, one), about(one).speed);
    t.log("another player", await use(t, q, one), about(one).speed);
    t.log("with a sword", await use(t, p, one, "minecraft:iron_sword", 1), about(one).speed);
    p.teleport(t.at(20, 0, 20));
    t.log(await watch(t, 400, 40, one, p));
    t.log("bucket", await use(t, p, one, "minecraft:bucket", 1), t.held(p)?.typeId);
    t.log("empty hand", await use(t, p, one), about(one).speed);
    p.teleport(t.at(20, 0, 20));
    t.log(await watch(t, 300, 10, one, p));
    t.log("bucket", await use(t, p, one, "minecraft:bucket", 1), t.held(p)?.typeId);
}, { ticks: 1400 });

test("following", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    p.teleport(t.at(35, 0, 0));
    t.log("far", await watch(t, 200, 10, one, p));
    p.lookAtLocation?.(t.at(-30, 0, 0));
    p.teleport(t.at(-20, 0, 0));
    t.log("far back", await watch(t, 200, 10, one, p));
}, { ticks: 800 });

for (const [name, x, resist] of [["far", 9, 0], ["near", 3, 0]]) test(`ramming a husk ${name}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const husk = t.spawn("minecraft:husk", x, 0, 0);
    husk.addEffect("instant_damage", 1, { amplifier: 4 });
    t.log(await watch(t, 500, 3, one, husk, p));
    t.log("hits", list);
    t.log("goat", about(one).health);
}, { ticks: 900 });

test("ramming a screamer's way", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await goat(t, -2, 0, "minecraft:born_screamer");
    t.log("variant", one.getComponent("minecraft:variant")?.value);
    await own(t, p, one);
    const list = hurts(t);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    t.spawn("minecraft:creeper", 9, 0, 0);
    await watch(t, 400, 3, one);
    t.log("hits", list);
}, { ticks: 900 });

test("a young one", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = t.spawn(GOAT, -2, 0, 0, { spawnEvent: "minecraft:entity_born" });
    await t.wait(5);
    t.log("baby", about(one));
    await own(t, p, one);
    t.log("tame baby", about(one));
    const list = hurts(t);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    t.spawn("minecraft:husk", 9, 0, 0);
    await watch(t, 300, 3, one);
    one.triggerEvent("minecraft:ageable_grow_up");
    await t.wait(3);
    t.log("grown", about(one));
    list.push("grown");
    t.spawn("minecraft:husk", 9, 0, 0);
    await watch(t, 300, 3, one);
    t.log("hits", list);
}, { ticks: 1200 });

test("what the owner attacks", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["minecraft:cow", "minecraft:villager_v2", "minecraft:iron_golem", "minecraft:wolf", "minecraft:goat"]) {
        list.length = 0;
        const other = t.spawn(type, 2, 0, 0);
        await t.wait(3);
        const mine = type === "minecraft:wolf" || type === "minecraft:goat";
        if (mine) await own(t, p, other);
        if (type.includes("golem")) p.teleport(t.at(0, 0, 0));
        p.lookAtEntity(other);
        await t.wait(2);
        p.attackEntity(other);
        const way = await watch(t, 250, 10, one, other);
        t.log(type, "hits", list, way.slice(0, 8));
        if (other.isValid) other.remove();
        p.teleport(t.at(0.5, 0, 0.5));
        await t.wait(5);
    }
}, { ticks: 2400 });

test("who is left alone", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["minecraft:cow", "minecraft:zombie_pigman", "minecraft:enderman", "minecraft:spider", "minecraft:bee", "minecraft:iron_golem", "minecraft:villager_v2"]) {
        list.length = 0;
        const other = t.spawn(type, 6, 0, 0);
        const way = await watch(t, 250, 25, one, other);
        t.log(type, "hits", list, way);
        if (other.isValid) other.remove();
    }
}, { ticks: 2400 });

test("kids", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    for (const [a, b] of [[true, true], [true, false], [false, false]]) {
        const one = await goat(t, 3, 0), two = await goat(t, 5, 0);
        if (a) await own(t, p, one);
        if (b) await own(t, p, two);
        t.log("wheat", await use(t, p, one, "minecraft:wheat"), await use(t, p, two, "minecraft:wheat"));
        let kid;
        for (let i = 0; i < 300 && !kid; i++) {
            await t.wait(1);
            kid = t.entities(GOAT).find((e) => e.id !== one.id && e.id !== two.id);
        }
        await t.wait(3);
        t.log(a, b, kid ? about(kid) : "no kid");
        for (const e of t.entities(GOAT)) e.remove();
    }
}, { ticks: 1600 });

test("the wild ones", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await goat(t, 3, 0), list = hurts(t);
    t.log("empty hand", await use(t, p, one), "bucket", await use(t, p, one, "minecraft:bucket", 1), t.held(p)?.typeId);
    p.teleport(t.at(30, 0, 30));
    const husk = t.spawn("minecraft:cow", 8, 0, 0);
    t.log(await watch(t, 500, 20, one, husk));
    t.log("hits", list);
}, { ticks: 900 });
