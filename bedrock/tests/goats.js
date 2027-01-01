import { GameMode, system, world } from "@minecraft/server";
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

const state = (one) => one.getProperty("quality_of_life:goat");
const ownerOf = (one) => one.getComponent("minecraft:tameable")?.tamedToPlayerId;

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

/** What a goat does to those that it hits. */
async function rams(t, one, other, ticks, extra) {
    const list = hurts(t), log = [], way = [];
    for (let i = 0; i < ticks; i++) {
        t.now = i;
        const before = list.length;
        await t.wait(1);
        extra?.(i);
        for (const hit of list.slice(before)) if (hit.by === "goat") {
            const from = other.isValid ? t.relative(other.location) : hit.at, v = other.isValid ? other.getVelocity() : undefined;
            const entry = { tick: i, damage: hit.damage, cause: hit.cause, at: short(from), v: v && [v.x, v.y, v.z].map((n) => +n.toFixed(2)) };
            log.push(entry);
            void (async () => {
                for (let j = 0; j < 30; j++) {
                    await t.wait(1);
                    if (!other.isValid) return;
                    const now = t.relative(other.location);
                    entry.flew = Math.max(entry.flew ?? 0, +Math.hypot(now.x - from.x, now.z - from.z).toFixed(1));
                }
                entry.angry = other.target?.typeId;
            })();
        }
        if (i % 10 === 0 && one.isValid && other.isValid) way.push(`${i}: ${distance(one, other).toFixed(1)} ${state(one)} ${t.health(one)}`);
    }
    return { log, way, health: one.isValid ? t.health(one) : "dead", hurt: list.filter((hit) => hit.who === "goat").length, xp: t.entities("minecraft:xp_orb").length };
}

/** What the add-on tells about a goat, such as what its owner reads. */
function told(t, one) {
    const list = [];
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== "quality_of_life_test:goats") return;
        const said = JSON.parse(message);
        if (said.goat === one.id) list.push(said);
    }, { namespaces: ["quality_of_life_test"] });
    t.cleanup.push(() => system.afterEvents.scriptEventReceive.unsubscribe(listener));
    return list;
}

test("taming, feeding and healing", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    let fed = 0;
    const goats = 20;
    for (let i = 0; i < goats; i++) {
        const one = await goat(t, 5 + (i % 4) * 3, Math.floor(i / 4) * 3 - 8);
        let n = 0;
        for (; n < 40 && state(one) === "wild"; n++) t.equal((await use(t, p, one, BERRIES)).used, 1, "berries for one try");
        t.equal(ownerOf(one), p.id, "its owner");
        t.equal(t.health(one), 30, "health when it is tame");
        fed += n;
        if (i === 0) {
            const says = told(t, one);
            t.equal((await use(t, p, one, BERRIES)).used, 0, "berries for one that is well");
            one.getComponent("minecraft:health").setCurrentValue(23);
            t.equal((await use(t, p, one, BERRIES)).used, 1, "berries for a hurt one");
            t.equal(t.health(one), 27, "health after one berry");
            t.equal((await use(t, p, one, BERRIES)).used, 1, "berries for a hurt one");
            t.equal(t.health(one), 30, "health after two berries");
            t.log("told", says);
        }
        one.remove();
    }
    t.log("berries for", goats, "goats", fed);
    t.ok(fed >= 32 && fed <= 110, `a third of a chance: ${fed} berries for ${goats} goats`);
}, { ticks: 2400 });

test("staying and following", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(10, 0, 10);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0)), says = told(t, one);
    t.equal(state(one), "follows", "after taming");
    await use(t, q, one);
    await use(t, p, one, "minecraft:iron_sword", 1);
    t.equal(state(one), "follows", "after the hand of somebody else, and a sword");
    await use(t, p, one);
    t.equal(state(one), "stays", "after an empty hand");
    const { x, z } = one.location;
    p.teleport(t.at(30, 0, 20));
    await t.wait(300);
    t.near(Math.hypot(one.location.x - x, one.location.z - z), 0, 0.5, "it stays");
    await use(t, q, one);
    t.equal(state(one), "stays", "after the hand of somebody else");
    await use(t, p, one, "minecraft:bucket", 1);
    t.equal(t.held(p)?.typeId, "minecraft:milk_bucket", "milk");
    await use(t, p, one);
    t.equal(state(one), "follows", "after an empty hand");
    p.teleport(t.at(30, 0, 20));
    await t.until(() => distance(one, p) < 5, 100, "it follows");
    t.log("says", says);
    t.equal(says.map((s) => s.says.split(".").pop()).join(" "), "stays follows", "what the owner reads");
    t.ok(says.every((s) => s.to === p.id), "who reads it");
}, { ticks: 1200 });

test("following on foot", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    p.isSprinting = true;
    p.moveToLocation(t.at(36, 0, 0), { speed: 1 });
    t.log("walks", await watch(t, 200, 10, one, p));
    t.ok(distance(one, p) < 11, `it is near: ${distance(one, p)}`);
}, { ticks: 600 });

for (const [name, type, x, screams] of [["a husk", "minecraft:husk", 9], ["a husk near by", "minecraft:husk", 2], ["a creeper", "minecraft:creeper", 9], ["a zombie", "minecraft:zombie", 9, true]]) test(`ramming ${name}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    if (type === "minecraft:zombie") t.fill(-20, 6, -20, 20, 6, 20, "minecraft:glass");
    const one = await own(t, p, screams ? await goat(t, -2, 0, "minecraft:born_screamer") : await goat(t, -2, 0));
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const other = t.spawn(type, x, 0, 0);
    other.addEffect("fire_resistance", 20000, { showParticles: false });
    t.log(await rams(t, one, other, 600));
}, { ticks: 900 });

test("what makes others angry", async (t) => {
    const p = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0));
    one.triggerEvent("quality_of_life:goat_stays");
    for (const cause of ["ramAttack", "entityAttack", "none", "contact", "ramAttack"]) {
        const husk = t.spawn("minecraft:husk", 6, 0, 0);
        await t.wait(10);
        husk.applyDamage(5, { cause, damagingEntity: one });
        await t.wait(10);
        t.log(cause, t.health(husk), "angry with", husk.target?.typeId);
        husk.applyDamage(50, { cause, damagingEntity: one });
        await t.wait(30);
        t.log("xp", t.entities("minecraft:xp_orb").length);
        for (const orb of t.entities("minecraft:xp_orb")) orb.remove();
    }
}, { ticks: 1400 });

test("a young one", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = t.spawn(GOAT, -2, 0, 0, { spawnEvent: "minecraft:entity_born" });
    await t.wait(5);
    await own(t, p, one);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const husk = t.spawn("minecraft:husk", 9, 0, 0);
    t.log("young", await rams(t, one, husk, 250));
    husk.remove();
    one.triggerEvent("minecraft:ageable_grow_up");
    await t.wait(3);
    t.log("grown", about(one));
    t.log("grown", await rams(t, one, t.spawn("minecraft:husk", 9, 0, 0), 250));
}, { ticks: 1200 });

test("what the owner attacks", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(3, 0, 3);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["cow", "villager_v2", "iron_golem", "wolf", "goat", "armor_stand", "cat", "horse", "zombie_pigman", "boat", "player"]) {
        list.length = 0;
        const other = type === "player" ? q : t.spawn(`minecraft:${type}`, 2, 0, 0);
        if (type !== "player") q.teleport(t.at(-15, 0, -15)); else q.teleport(t.at(2, 0, 0));
        await t.wait(3);
        if (["wolf", "goat", "cat"].includes(type)) other.getComponent("minecraft:tameable").tame(p);
        if (type === "horse") other.getComponent("minecraft:tamemount").tameToPlayer(false, p);
        p.addEffect("resistance", 200, { amplifier: 4, showParticles: false });
        await t.wait(3);
        p.lookAtEntity(other);
        await t.wait(2);
        p.attackEntity(other);
        const seen = new Set();
        for (let i = 0; i < 120; i++) { await t.wait(1); if (one.target) seen.add(one.target.typeId); }
        t.log(type, "hits", list.map(({ who, by, damage }) => `${by} > ${who} ${damage}`), "targets", [...seen]);
        if (other.isValid && type !== "player") other.remove();
        p.teleport(t.at(0.5, 0, 0.5));
        await t.wait(90);
    }
}, { ticks: 3600 });

test("who is left alone", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["cow", "zombie_pigman", "enderman", "spider", "piglin", "bee", "iron_golem", "villager_v2", "wolf"]) {
        list.length = 0;
        const other = t.spawn(`minecraft:${type}`, 6, 0, 0), seen = new Set();
        for (let i = 0; i < 120; i++) { await t.wait(1); if (one.target) seen.add(one.target.typeId); }
        t.log(type, "hits", list, [...seen]);
        if (other.isValid) other.remove();
    }
}, { ticks: 2400 });

test("kids", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0)), two = await own(t, p, await goat(t, 5, 0));
    t.equal((await use(t, p, one, "minecraft:wheat")).used + (await use(t, p, two, "minecraft:wheat")).used, 2, "wheat");
    let kid;
    for (let i = 0; i < 300 && !kid; i++) {
        await t.wait(1);
        kid = t.entities(GOAT).find((e) => e.id !== one.id && e.id !== two.id);
    }
    t.ok(kid, "there is no kid");
    await t.wait(5);
    t.log(about(kid), state(kid), one.getComponent("minecraft:variant")?.value, kid.getComponent("minecraft:variant")?.value);
    t.equal(ownerOf(kid), p.id, "its owner");
    t.equal(state(kid), "follows", "what it does");
    await use(t, p, kid);
    t.equal(state(kid), "stays", "after an empty hand");
}, { ticks: 1600 });

test("staying goats don't fight", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    one.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const husk = t.spawn("minecraft:husk", 7, 0, 0);
    await t.until(() => list.some((hit) => hit.by === "goat"), 200, "it rams at first");
    one.triggerEvent("quality_of_life:goat_stays");
    await t.wait(20);
    list.length = 0;
    const { x, z } = one.location;
    await t.wait(200);
    t.log("moved", Math.hypot(one.location.x - x, one.location.z - z), "target", one.target?.typeId, state(one), "husk", husk.isValid, list.length);
    t.equal(list.filter((hit) => hit.by === "goat").length, 0, "rams while it stays");
    one.triggerEvent("quality_of_life:goat_follows");
    if (!husk.isValid) t.spawn("minecraft:husk", 7, 0, 0);
    await t.until(() => list.some((hit) => hit.by === "goat"), 200, "it rams again");
}, { ticks: 900 });
