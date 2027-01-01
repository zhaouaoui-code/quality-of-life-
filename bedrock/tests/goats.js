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
            void (async () => { await t.wait(40); if (other.isValid) entry.flew = +Math.hypot(t.relative(other.location).x - from.x, t.relative(other.location).z - from.z).toFixed(1); })();
        }
        if (i % 20 === 0 && one.isValid && other.isValid) way.push(`${i}: ${distance(one, other).toFixed(1)}`);
    }
    return { log, way, health: about(one).health };
}

for (const kind of ["a", "b", "c", "d", "m", "n"]) test(`ramming ${kind}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0));
    one.triggerEvent(`try_${kind}`);
    p.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    const husk = t.spawn("minecraft:husk", 9, 0, 0);
    husk.addEffect("resistance", 20000, { amplifier: 2, showParticles: false });
    t.log("husk", await rams(t, one, husk, 600));
    husk.remove();
    p.teleport(t.at(0.5, 0, 0.5));
    const cow = t.spawn("minecraft:iron_golem", 4, 0, 0);
    cow.remove();
    const standing = t.spawn("minecraft:cow", 2, 0, 0);
    standing.addEffect("slowness", 20000, { amplifier: 255, showParticles: false });
    standing.addEffect("resistance", 20000, { amplifier: 2, showParticles: false });
    await t.wait(3);
    p.lookAtEntity(standing);
    await t.wait(2);
    t.log("struck", p.attackEntity(standing));
    t.log("cow", await rams(t, one, standing, 400));
}, { ticks: 1400 });

test("what the owner attacks", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["minecraft:wolf", "minecraft:goat", "minecraft:armor_stand", "minecraft:cat", "minecraft:horse"]) {
        list.length = 0;
        const other = t.spawn(type, 2, 0, 0);
        await t.wait(3);
        if (!type.includes("stand")) (other.getComponent("minecraft:tameable") ?? other.getComponent("minecraft:tamemount"))?.[type.includes("horse") ? "tameToPlayer" : "tame"](...(type.includes("horse") ? [false, p] : [p]));
        await t.wait(3);
        p.lookAtEntity(other);
        await t.wait(2);
        const did = p.attackEntity(other);
        const seen = new Set();
        for (let i = 0; i < 200; i++) { await t.wait(1); if (one.target) seen.add(one.target.typeId); }
        t.log(type, "struck", did, "hits", list, "targets", [...seen], other.isValid && about(other).owner);
        other.applyDamage(1, { cause: "entityAttack", damagingEntity: p });
        seen.clear();
        for (let i = 0; i < 200; i++) { await t.wait(1); if (one.target) seen.add(one.target.typeId); }
        t.log(type, "struck again", "hits", list, "targets", [...seen]);
        if (other.isValid) other.remove();
        p.teleport(t.at(0.5, 0, 0.5));
        await t.wait(5);
    }
}, { ticks: 3000 });

test("kids", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(-9, 0, 0);
    await t.wait(20);
    for (const [a, b] of [[p, p], [p, q], [p, undefined], [undefined, p]]) {
        const one = await goat(t, 3, 0), two = await goat(t, 5, 0);
        if (a) await own(t, a, one);
        if (b) await own(t, b, two);
        one.triggerEvent("quality_of_life:goat_stays");
        two.triggerEvent("quality_of_life:goat_stays");
        t.log("wheat", await use(t, p, one, "minecraft:wheat"), await use(t, p, two, "minecraft:wheat"));
        one.triggerEvent("quality_of_life:goat_follows");
        two.triggerEvent("quality_of_life:goat_follows");
        let kid;
        for (let i = 0; i < 300 && !kid; i++) {
            await t.wait(1);
            kid = t.entities(GOAT).find((e) => e.id !== one.id && e.id !== two.id);
        }
        t.log(a?.id, b?.id, kid ? about(kid) : "no kid");
        await t.wait(3);
        t.log(a?.id, b?.id, kid ? about(kid) : "no kid");
        for (const e of t.entities(GOAT)) e.remove();
    }
}, { ticks: 2600 });
