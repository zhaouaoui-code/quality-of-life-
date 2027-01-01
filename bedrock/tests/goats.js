import { EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const GOAT = "minecraft:goat", BERRIES = "quality_of_life:coffee_berries";

/** Some animals are young when they appear. */
const growUp = (one) => one.hasComponent("minecraft:is_baby") && !one.typeId.includes("zombie") && one.triggerEvent("minecraft:ageable_grow_up");
/** A grown goat that doesn't scream, or what the events say. */
async function goat(t, x, z, ...events) {
    const one = t.spawn(GOAT, x, 0, z);
    await t.wait(2);
    growUp(one);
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
    player.interactWithEntity(one);
    await t.wait(2);
    return item ? amount - (t.held(player)?.amount ?? 0) : 0;
}

/** Hits somebody with an empty hand, from near by. */
async function hit(t, player, other) {
    player.lookAtEntity(other);
    await t.wait(2);
    player.attackEntity(other);
}

const distance = (a, b) => Math.hypot(a.location.x - b.location.x, a.location.z - b.location.z);
const state = (one) => one.getProperty("quality_of_life:goat");
const ownerOf = (one) => one.getComponent("minecraft:tameable")?.tamedToPlayerId;
const most = (one) => one.getComponent("minecraft:health").effectiveMax;
/** Nothing hurts them, but it still counts as a hit. */
const protect = (...entities) => entities.forEach((entity) => entity.addEffect("resistance", 20000, { amplifier: 4, showParticles: false }));

/** Writes down all that gets hurt on this land. */
function hurts(t) {
    const list = [];
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => {
        if (!hurtEntity.isValid || Math.abs(hurtEntity.location.x - t.origin.x) > 70) return;
        list.push({ tick: system.currentTick, entity: hurtEntity, who: hurtEntity.typeId.replace("minecraft:", ""), damage, by: damageSource.damagingEntity?.typeId.replace("minecraft:", ""), does: hurtEntity.typeId === GOAT && state(hurtEntity) });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    return list;
}
const rams = (list) => list.filter((hurt) => hurt.by === "goat");
/** Somebody hits somebody else, without standing next to them. */
const blow = (from, to) => from.attackEntity ? from.attackEntity(to) : to.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: from });
/** When a goat lowers its head, in ticks from now on. */
function headsDown(t, one) {
    const list = [], start = system.currentTick;
    const listener = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity }) => void (entity.id === one.id && list.push(system.currentTick - start)), { eventTypes: ["quality_of_life:goat_lowers_head"] });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listener));
    return list;
}

/** Writes down what a goat hits, how far that flies, and when it lowers its head. Ends when the other one is gone. */
async function fight(t, one, other, ticks) {
    const list = hurts(t), log = [], heads = headsDown(t, one), start = system.currentTick;
    for (let i = 0, seen = 0; i < ticks && other.isValid; i++) {
        await t.wait(1);
        for (; seen < list.length; seen++) {
            if (list[seen].by !== "goat") continue;
            log.push({ tick: list[seen].tick - start, who: list[seen].who, damage: +list[seen].damage.toFixed(2), from: other.isValid ? other.location : undefined, flew: 0 });
        }
        const last = log[log.length - 1];
        if (last?.from && other.isValid) last.flew = Math.max(last.flew, +Math.hypot(other.location.x - last.from.x, other.location.z - last.from.z).toFixed(1));
    }
    for (const entry of log) delete entry.from;
    return { log, heads, health: one.isValid ? t.health(one) : 0, blows: list.filter((hurt) => hurt.entity.id === one.id).map((hurt) => `${hurt.tick - start}: ${hurt.damage} by ${hurt.by}, ${hurt.does}`) };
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
    const goats = 20;
    let fed = 0;
    for (let i = 0; i < goats; i++) {
        const one = await goat(t, 5 + (i % 4) * 3, Math.floor(i / 4) * 3 - 8);
        for (; fed < 200 && state(one) === "wild"; fed++) t.equal(await use(t, p, one, BERRIES), 1, "berries for one try");
        t.equal(ownerOf(one), p.id, "its owner");
        t.equal(t.health(one), 30, "health when it is tame");
        if (i === 0) {
            const says = told(t, one);
            t.equal(await use(t, p, one, BERRIES), 0, "berries for one that is well");
            one.getComponent("minecraft:health").setCurrentValue(23);
            t.equal(await use(t, p, one, BERRIES), 1, "berries for a hurt one");
            t.equal(t.health(one), 27, "health after one berry");
            t.equal(await use(t, p, one, BERRIES), 1, "berries for a hurt one");
            t.equal(t.health(one), 30, "health after two berries");
            t.equal(says.length, 2, "how often there are hearts");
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
    one.getComponent("minecraft:health").setCurrentValue(20);
    await use(t, q, one, BERRIES);
    t.equal(t.health(one), 24, "health after a berry of somebody else");
    one.getComponent("minecraft:health").setCurrentValue(30);
    for (let i = 0; i < 15; i++) t.equal(await use(t, q, one, BERRIES), 0, "berries of somebody else for one that is well");
    t.equal(ownerOf(one), p.id, "its owner");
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
    const tag = new ItemStack("minecraft:name_tag");
    tag.nameTag = "Espresso";
    await use(t, p, one, tag, 1);
    t.equal(one.nameTag, "Espresso", "its name");
    await use(t, p, one);
    t.equal(state(one), "follows", "after an empty hand");
    p.teleport(t.at(30, 0, 20));
    await t.until(() => distance(one, p) < 5, 100, "it follows");
    t.equal(says.flatMap((s) => s.says?.split(".").pop() ?? []).join(" "), "stays follows", "what the owner reads");
    t.ok(says.every((s) => !s.says || s.to === p.id), "who reads it");

    await use(t, p, one, "minecraft:lead", 1);
    const lead = one.getComponent("minecraft:leashable");
    t.ok(lead.isLeashed, "it takes no lead");
    t.equal(state(one), "follows", "after a lead");
    await use(t, p, one);
    t.ok(!lead.isLeashed, "an empty hand doesn't take off the lead");
    t.equal(state(one), "follows", "after the lead came off");
    q.teleport({ ...one.location, x: one.location.x + 2 });
    await t.wait(5);
    lead.leashTo(q);
    p.teleport(t.at(-30, 0, -20));
    await t.wait(100);
    t.ok(lead.isLeashed && distance(one, q) < 5, "it runs away from who holds its lead");
}, { ticks: 1600 });

for (const number of [0, 1, 2, 3, 4, 5, 6, 7]) test(`TRIAL along ${number}`, async (t) => {
    const p = t.player(0, 0, 0), q = t.player(10, 0, 10), old = number % 2 === 1, times = [];
    await t.wait(20);
    for (let i = 0; i < 9; i++) {
        p.teleport(t.at(0.5, 0, 0.5));
        q.teleport(t.at(10.5, 0, 10.5));
        await t.wait(5);
        const one = await own(t, p, await goat(t, 3, 0));
        if (old) one.triggerEvent("quality_of_life:trial_old");
        await use(t, q, one);
        one.getComponent("minecraft:health").setCurrentValue(20);
        await use(t, q, one, BERRIES);
        one.getComponent("minecraft:health").setCurrentValue(30);
        for (let k = 0; k < 15; k++) await use(t, q, one, BERRIES);
        await use(t, p, one, "minecraft:iron_sword", 1);
        await use(t, p, one);
        p.teleport(t.at(30, 0, 20));
        await t.wait(300);
        await use(t, q, one);
        await use(t, p, one, "minecraft:bucket", 1);
        const tag = new ItemStack("minecraft:name_tag");
        tag.nameTag = "Espresso";
        await use(t, p, one, tag, 1);
        await use(t, p, one);
        const now = state(one), from = distance(one, p);
        p.teleport(t.at(30, 0, 20));
        const way = [], start = system.currentTick, at = ({ x, y, z }) => `[${(x - t.origin.x).toFixed(1)} ${y.toFixed(1)} ${(z - t.origin.z).toFixed(1)}]`;
        let j = 0;
        for (; j < 300 && distance(one, p) >= 5; j++) {
            if (j < 4 || j % 20 === 0) way.push(`${j} ${distance(one, p).toFixed(1)} ${state(one)} ${one.target?.typeId ?? "-"} ${Math.hypot(one.getVelocity().x, one.getVelocity().z).toFixed(2)} ${at(one.location)} p${at(p.location)} ${p.isOnGround} q${at(q.location)}`);
            await t.wait(1);
        }
        times.push(system.currentTick - start);
        if (j > 20) t.log("LATE", old ? "old" : "new", i, now, from.toFixed(1), j, way);
        one.remove();
        await t.wait(5);
    }
    t.log("AWAY", old ? "old" : "new", "late", times.filter((n) => n > 90).length, times.join(" "));
}, { ticks: 9000 });

test("following on foot", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    p.isSprinting = true;
    p.moveToLocation(t.at(36, 0, 0), { speed: 1 });
    let jump = 0;
    for (let i = 0; i < 200; i++) {
        const before = one.location.x;
        await t.wait(1);
        jump = Math.max(jump, Math.abs(one.location.x - before));
    }
    t.near(t.relative(p.location).x, 36, 1, "where the player is");
    t.ok(distance(one, p) < 11, `it is near: ${distance(one, p)}`);
    t.ok(jump < 2, `it walks: ${jump} blocks at once`);
}, { ticks: 600 });

for (const [name, type, x, screams] of /** @type {[string, string, number, boolean?][]} */ ([["a husk", "husk", 8], ["a husk near by", "husk", 2], ["a zombie", "zombie", 8, true]])) test(`ramming ${name}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    if (type === "zombie") t.fill(-20, 6, -20, 20, 6, 20, "minecraft:stone");
    const one = await own(t, p, screams ? await goat(t, -2, 0, "minecraft:born_screamer") : await goat(t, -2, 0));
    protect(p);
    const other = t.spawn(`minecraft:${type}`, x, 0, 0, { spawnEvent: "minecraft:as_adult" });
    // Some of them wear armor, and take longer
    const { log, heads, health, blows } = await fight(t, one, other, 900);
    t.log("hits", log, "lowers its head", heads, "health", health, blows, "experience", t.entities("minecraft:xp_orb").length);
    t.ok(!other.isValid, "it doesn't win");
    t.ok(log.length && log.length <= 7 && log.every((ram) => ram.who === type), "a few rams are enough");
    t.ok(log.every((ram) => ram.damage > 3 && ram.damage <= 6), "damage");
    t.ok(log.slice(1).every((ram, i) => ram.tick - log[i].tick >= 80), "it rests for four seconds");
    t.ok(log.slice(0, 3).every((ram) => ram.flew >= 4.5 && ram.flew <= 8), "they fly far away");
    t.ok(log.every((ram) => heads.some((tick) => tick < ram.tick && tick > ram.tick - 60)), "it lowers its head");
    t.ok(health > 0, "it doesn't survive");
}, { ticks: 1200 });

test("ramming creepers", async (t) => {
    const p = t.player(0, 0, 0), killers = [], start = system.currentTick;
    // Nothing else explodes in these tests, and who explodes is gone already
    const bangs = [], explosion = world.afterEvents.explosion.subscribe(() => void bangs.push(system.currentTick - start));
    const death = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => void (deadEntity.typeId === "minecraft:creeper" && killers.push(damageSource.damagingEntity?.typeId)));
    t.cleanup.push(() => world.afterEvents.explosion.unsubscribe(explosion), () => world.afterEvents.entityDie.unsubscribe(death));
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0));
    protect(p);
    for (const x of [8, 4, 8, 4, 8, 4]) {
        p.teleport(t.at(0.5, 0, 0.5));
        const creeper = t.spawn("minecraft:creeper", x, 0, 0);
        const { log, health, blows } = await fight(t, one, creeper, 600);
        t.log("hits", log, "health", health, blows, "killed by", killers, "explosions", bangs, creeper.isValid ? `gone away, ${distance(creeper, p)} blocks` : "");
        // One that flew out of sight sometimes goes away. It would come back together with the next one
        if (creeper.isValid) {
            t.ok(distance(creeper, p) > 12, "one is still there");
            creeper.remove();
        }
        await t.wait(100);
    }
    t.equal(bangs.length, 0, "explosions");
    t.ok(killers.length >= 2 && killers.every((killer) => killer === GOAT), `who kills them: ${killers}`);
    t.ok(t.health(one) >= 20, "it is hurt");
}, { ticks: 4600 });

// An enemy that the goat notices from too far away to find a way there must not count as out of reach for long
test("somebody who comes near when the goat comes back", async (t) => {
    const p = t.player(0, 0, 0), times = [];
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    protect(p, one);
    for (let i = 0; i < 9; i++) {
        await t.until(() => state(one) === "follows", 200, "it is ready again");
        p.teleport(t.at(0.5, 0, 0.5));
        one.teleport(t.at(-10 - i % 3, 0, 0));
        const husk = t.spawn("minecraft:husk", 8, 0, 0, { spawnEvent: "minecraft:as_adult" }), start = system.currentTick;
        list.length = 0;
        for (let j = 0; j < 100 && !rams(list).length; j++) await t.wait(1);
        times.push(system.currentTick - start);
        husk.remove();
    }
    t.log("ticks until it rams", times);
    t.ok(times.every((ticks) => ticks <= 60), `it takes too long: ${times}`);
}, { ticks: 2400 });

test("enemies always fly as far", async (t) => {
    const p = t.player(4, 0, -2);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -8, 0)), flew = { before: [], alone: [] };
    for (let i = 0; i < 6; i++) {
        const when = i % 2 ? "before" : "alone";
        await t.until(() => state(one) === "follows", 200, "it is ready again");
        one.teleport(t.at(-7.5, 0, 0.5));
        const cow = t.spawn("minecraft:cow", 4, 0, 0);
        cow.addEffect("slowness", 2000, { amplifier: 10, showParticles: false });
        await t.wait(5);
        growUp(cow);
        await hit(t, p, cow);
        if (when === "before") {
            await t.wait(12);
            await t.until(() => distance(one, cow) < 4, 200, "it comes near");
            p.attackEntity(cow);
        }
        const { log } = await fight(t, one, cow, 60);
        t.log(when, log);
        t.equal(log.length, 1, "rams");
        flew[when].push(log[0].flew);
        cow.remove();
    }
    t.ok([...flew.before, ...flew.alone].every((far) => far >= 4.5 && far <= 8), `how far they fly: ${JSON.stringify(flew)}`);
}, { ticks: 1800 });

// They only fight back when somebody attacks them, and hit hard
for (const type of ["enderman", "polar_bear", "zombie_pigman"]) test(`ramming a provoked ${type}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), other = t.spawn(`minecraft:${type}`, 3, 0, 0);
    protect(p);
    // Angry zombified piglins are faster than a goat, and can kill it
    const faster = type === "zombie_pigman";
    if (faster) protect(one);
    await t.wait(5);
    growUp(other);
    await hit(t, p, other);
    // Then only the goat is left to fight back against. An enderman would just leave
    if (type !== "enderman") p.setGameMode(GameMode.Creative);
    const way = [], from = system.currentTick;
    const watch = system.runInterval(() => other.isValid && one.isValid && way.push(`${system.currentTick - from}: ${distance(one, other).toFixed(1)} ${state(one)}`), 10);
    t.cleanup.push(() => system.clearRun(watch));
    const { log, health, blows } = await fight(t, one, other, 1000);
    t.log("hits", log, "health", health, blows);
    t.log("how near", way);
    t.ok(log.length > 1, "it rams");
    // They can still hit it when it comes running
    const resting = blows.filter((text) => text.endsWith("rests") && text.includes(type)).map((text) => parseInt(text)).filter((tick) => !log.some((ram) => Math.abs(ram.tick - tick) <= 3));
    if (faster) return;
    t.ok(resting.length <= 1, `they hit it while it rests: ${resting}`);
    t.ok(health >= 10, `its health is ${health}`);
}, { ticks: 1300 });

test("goats on a lead", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 2, 0)), lead = one.getComponent("minecraft:leashable"), list = hurts(t), began = system.currentTick, heads = headsDown(t, one);
    const husk = (x) => {
        const other = t.spawn("minecraft:husk", x, 0, 0, { spawnEvent: "minecraft:as_adult" });
        protect(other);
        other.addEffect("slowness", 20000, { amplifier: 10, showParticles: false });
        return other;
    };
    /** Watches them for a while. */
    const look = async (ticks, what, other) => {
        heads.length = list.length = 0;
        const way = [];
        for (let i = 0; i < ticks; i++) {
            await t.wait(1);
            if (i % 20 === 0) way.push(`${distance(one, p).toFixed(1)} ${distance(one, other).toFixed(1)} ${state(one)}`);
        }
        t.log(what, "rams", rams(list).map((ram) => ram.tick - began), "heads down", heads, "lead", lead.isLeashed, "from its owner and from the husk", way);
        t.ok(lead.isLeashed, "the lead tears");
    };
    protect(p);
    lead.leashTo(p);
    for (const x of [5, 9]) {
        const other = husk(x);
        if (x === 5) await t.until(() => rams(list).length, 200, "it rams somebody near by");
        await look(300, `a husk ${x} blocks away`, other);
        t.ok(heads.every((tick) => rams(list).some((ram) => ram.tick - began > tick && ram.tick - began < tick + 40)), "it lowers its head for somebody that it can't reach");
        other.remove();
    }
    const far = husk(11);
    await look(300, "a husk far away", far);
    t.equal(heads.length + rams(list).length, 0, "it goes for somebody far away");
    for (const [from, to] of [[far, p], [p, far], [far, one]]) {
        far.teleport(t.at(11.5, 0, 0.5));
        blow(from, to);
        await look(100, `a blow of a ${from.typeId} for a ${to.typeId}`, far);
        t.equal(heads.length + rams(list).length, 0, "it goes for somebody who is far away and hit somebody");
    }
    lead.unleash();
    far.teleport(t.at(9.5, 0, 0.5));
    await t.until(() => rams(list).length, 200, "it rams the same one without a lead");
}, { ticks: 2200 });

test("nobody leaps", async (t) => {
    const p = t.player(0, 7, 0), goats = [];
    t.fill(-15, 0, -15, 15, 12, 15, "minecraft:air");
    for (let x = -12; x <= 12; x += 6) for (let z = -12; z <= 12; z += 6) t.fill(x - 1, 0, z - 1, x + 1, 6, z + 1, "minecraft:stone");
    p.teleport(t.at(0.5, 7, 0.5));
    await t.wait(20);
    for (const [kind, x, z] of [["follows", 6, 0], ["follows", -6, 0], ["stays", 0, 6], ["stays", 0, -6], ["wild", 12, 12], ["wild", -12, 12], ["wild", 12, -12], ["wild", -12, -12]]) {
        const one = t.spawn(GOAT, x, 7, z);
        goats.push({ kind, one, x, z });
        await t.wait(2);
        growUp(one);
        if (kind === "wild") continue;
        await own(t, p, one);
        one.triggerEvent(`quality_of_life:goat_${kind}`);
    }
    const from = system.currentTick, leaps = [];
    await t.wait(20);
    for (let i = 0; i < 2000; i++) {
        await t.wait(1);
        for (const each of goats) {
            const { x, y, z } = t.relative(each.one.location);
            if (each.gone || Math.max(Math.abs(x - each.x - 0.5), Math.abs(z - each.z - 0.5)) < 2.2 && y < 8.5) continue;
            each.gone = true;
            leaps.push(`${system.currentTick - from}: ${each.kind} ${x.toFixed(1)} ${y.toFixed(1)} ${z.toFixed(1)}`);
        }
    }
    t.log("who left the place", leaps);
    t.ok(leaps.some((leap) => leap.includes("wild")), "wild goats don't leap here either");
    t.equal(goats.filter((each) => each.gone && each.kind !== "wild").length, 0, "tame goats that leapt");
}, { ticks: 2400 });

test("somebody out of reach", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    t.fill(-25, 14, -25, 25, 14, 25, "minecraft:stone");
    t.fill(4, 0, 0, 4, 5, 0, "minecraft:stone");
    const one = await own(t, p, await goat(t, -2, 0)), skeleton = t.spawn("minecraft:skeleton", 4, 6, 0), heads = headsDown(t, one);
    p.addEffect("resistance", 20000, { amplifier: 3, showParticles: false });
    p.addEffect("regeneration", 20000, { amplifier: 2, showParticles: false });
    skeleton.addEffect("slowness", 20000, { amplifier: 10, showParticles: false });
    const way = [], from = system.currentTick;
    const note = async (ticks) => {
        for (let i = 0; i < ticks; i += 10) {
            if (i % 50 === 0) blow(skeleton, p);
            await t.wait(10);
            way.push(`${system.currentTick - from}: ${distance(one, p).toFixed(1)} ${distance(one, skeleton).toFixed(1)} ${state(one)}`);
        }
    };
    await note(200);
    p.moveToLocation(t.at(-14, 0, 0), { speed: 1 });
    await note(200);
    t.log("from its owner and from the skeleton", way, "heads down", heads);
    t.ok(distance(one, p) < 9, "it stays behind");
    t.equal(heads.length, 0, "it lowers its head");
}, { ticks: 900 });

test("enemies fly past the owner", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 9, 0.2)), cow = t.spawn("minecraft:cow", 2, 0, 0);
    cow.addEffect("slowness", 2000, { amplifier: 10, showParticles: false });
    await t.wait(5);
    await hit(t, p, cow);
    const list = hurts(t);
    await t.until(() => rams(list).length, 100, "it rams the cow");
    const from = distance(cow, p);
    let near = from;
    for (let i = 0; i < 20; i++) {
        await t.wait(1);
        near = Math.min(near, distance(cow, p));
    }
    t.log("the goat is", distance(one, p), "the cow was", from, "never nearer than", near, "and is", distance(cow, p));
    t.ok(near > from - 0.5 && distance(cow, p) > from + 2, "the cow flies at the owner");
});

test("a young one", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = t.spawn(GOAT, -2, 0, 0, { spawnEvent: "minecraft:entity_born" });
    await t.wait(5);
    for (let i = 0; i < 40 && state(one) === "wild"; i++) t.equal(await use(t, p, one, BERRIES), 1, "berries for one try");
    t.ok(one.hasComponent("minecraft:is_baby"), "berries make it grow");
    t.equal(most(one), 30, "health");
    protect(p, one);
    for (const [damage, far] of [[3, 1], [6, 4.5]]) {
        const cow = t.spawn("minecraft:cow", 2, 0, 0);
        cow.addEffect("slowness", 2000, { amplifier: 10, showParticles: false });
        await t.wait(5);
        growUp(cow);
        p.teleport(t.at(0.5, 0, 0.5));
        await hit(t, p, cow);
        const { log } = await fight(t, one, cow, 60);
        t.log(log);
        t.ok(log.length === 1 && log[0].damage <= damage && log[0].damage >= damage - 1 && log[0].flew > far, `a ram with a damage of ${damage}`);
        t.equal(t.health(one), 30, "its health after a ram");
        cow.remove();
        growUp(one);
        await t.wait(100);
        t.equal(ownerOf(one), p.id, "its owner when it is grown");
    }
    await use(t, p, one);
    t.equal(state(one), "stays", "after an empty hand");
}, { ticks: 1200 });

/** Whom it rams when its owner hit them. */
const ATTACKED = { cow: true, hoglin: true, shulker: true, slime: true, zombie_pigman: true, goat: true, villager_v2: false, iron_golem: false, wolf: false, "goat of its owner": false, cat: false, horse: false, player: true };
test("what the owner attacks", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(-15, 0, -15);
    await t.wait(20);
    // The game hurts nobody again within half a second, so a ram right after the blow of the owner doesn't show in hurts()
    const list = [], listener = world.afterEvents.entityHitEntity.subscribe(({ damagingEntity, hitEntity }) => void (ownerOf(damagingEntity) === p.id && list.push(hitEntity.id)), { entityTypes: [GOAT] });
    t.cleanup.push(() => world.afterEvents.entityHitEntity.unsubscribe(listener));
    for (const [name, rammed] of Object.entries(ATTACKED)) {
        const one = await own(t, p, await goat(t, -2, 0)), type = name.split(" ")[0];
        const other = type === "player" ? q : t.spawn(`minecraft:${type}`, 2, 0, 0);
        if (other === q) q.teleport(t.at(2, 0, 0));
        // It doesn't wait for its owner with some of them
        list.length = 0;
        await t.wait(3);
        if (other !== q) growUp(other);
        await t.wait(3);
        if (!rammed) other.getComponent("minecraft:tameable")?.tame(p);
        other.getComponent("minecraft:tamemount")?.tameToPlayer(false, p);
        protect(p, other);
        await t.wait(3);
        await hit(t, p, other);
        for (let i = 0; i < 100 && !list.includes(other.id); i++) await t.wait(1);
        t.equal(list.includes(other.id), rammed, `it rams a ${name}`);
        t.ok(list.every((id) => id === other.id), `it hits others than the ${name}`);
        if (other !== q) other.remove();
        one.remove();
        p.teleport(t.at(0.5, 0, 0.5));
        await t.wait(20);
    }
}, { ticks: 4200 });

test("who is left alone", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    t.wear(p, "Feet", "minecraft:golden_boots");
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const [type, spawnEvent] of [["cow"], ["goat"], ["zombie_pigman", "spawn_adult"], ["zombie_pigman", "spawn_baby"], ["enderman"], ["spider"], ["piglin"], ["bee"], ["iron_golem"], ["villager_v2"], ["wolf"]]) {
        const other = t.spawn(`minecraft:${type}`, 6, 0, 0, spawnEvent ? { spawnEvent } : undefined);
        if (spawnEvent) t.equal(other.hasComponent("minecraft:is_baby"), spawnEvent === "spawn_baby", "how old it is");
        await t.wait(100);
        t.equal(list.map(({ who, by }) => `${by} > ${who}`).join(), "", `fights with a ${type} ${spawnEvent ?? ""}`);
        other.remove();
    }
    p.setGameMode(GameMode.Creative);
    const named = t.spawn("minecraft:husk", 6, 0, 0);
    named.nameTag = "Husky";
    await t.wait(100);
    t.equal(rams(list).length, 0, "rams of somebody with a name");
    named.nameTag = "";
    named.teleport(t.at(6, 0, 0));
    await t.until(() => rams(list).length, 100, "it rams the same one without a name");
    named.remove();
    list.length = 0;
    t.fill(-20, 6, -20, 20, 6, 20, "minecraft:stone");
    t.spawn("minecraft:spider", 6, 0, 0);
    await t.until(() => rams(list).length, 200, "it rams spiders in the dark");
}, { ticks: 2400 });

test("other players", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(3, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    protect(p, q);
    for (const other of [p, one]) {
        q.teleport({ ...other.location, x: other.location.x + 1.5 });
        await t.wait(2);
        await hit(t, q, other);
        await t.wait(100);
        t.ok(list.some((hurt) => hurt.entity.id === other.id && hurt.by === "player"), "nobody was hit");
    }
    await hit(t, p, one);
    await t.wait(100);
    t.equal(rams(list).length, 0, "it rams players");
}, { ticks: 900 });

test("an owner who leaves", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(10, 0, 10);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    one.triggerEvent("quality_of_life:goat_stays");
    p.disconnect();
    await t.wait(40);
    let berries = 0;
    for (let i = 0; i < 15; i++) berries += await use(t, q, one, BERRIES);
    t.log("berries of somebody else", berries);
    t.equal(ownerOf(one) === q.id, false, "it belongs to somebody else now");
    t.equal(berries, 0, "berries of somebody else for one that is well");
    one.getComponent("minecraft:health").setCurrentValue(20);
    t.equal(await use(t, q, one, BERRIES), 1, "berries of somebody else for a hurt one");
    t.equal(state(one), "stays", "what it does");
    t.log("tameable", one.getComponent("minecraft:tameable").isTamed, ownerOf(one), "is_tamed", one.hasComponent("minecraft:is_tamed"), one.getComponent("minecraft:is_tamed")?.tamedToPlayerId, state(one));
    one.triggerEvent("minecraft:born_default");
    await t.wait(3);
    t.equal(state(one), "follows", "it is still tame for the game");
});

test("no fights between players", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(2, 0, 0);
    await t.wait(20);
    await own(t, p, await goat(t, -2, 0));
    const list = hurts(t);
    world.gameRules.pvp = false;
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    await hit(t, p, q);
    await t.wait(100);
    t.equal(list.length, 0, "who is hurt");
}, { alone: true });

test("kids", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0)), two = await own(t, p, await goat(t, 5, 0));
    t.equal(await use(t, p, one, "minecraft:wheat") + await use(t, p, two, "minecraft:wheat"), 2, "wheat");
    let kid;
    await t.until(() => (kid = t.entities(GOAT).find((other) => other.id !== one.id && other.id !== two.id)), 300, "there is no kid");
    await t.wait(5);
    t.ok(kid.hasComponent("minecraft:is_baby"), "it isn't young");
    t.equal(ownerOf(kid), p.id, "its owner");
    t.equal(most(kid), 30, "health");
    t.equal(state(kid), "follows", "what it does");
    await use(t, p, kid);
    t.equal(state(kid), "stays", "after an empty hand");
}, { ticks: 900 });

test("staying goats don't fight", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    protect(p, one);
    const husk = t.spawn("minecraft:husk", 7, 0, 0);
    await t.until(() => rams(list).length, 200, "it rams at first");
    await t.until(() => state(one) === "runs", 200, "it lowers its head");
    let up = false;
    const listener = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity }) => { up ||= entity.id === one.id; }, { eventTypes: ["quality_of_life:goat_stops_running"] });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listener));
    one.triggerEvent("quality_of_life:goat_told_to_stay");
    await t.wait(20);
    t.ok(up, "its head stays down");
    t.equal(state(one), "stays", "what it does");
    husk.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: one });
    await t.wait(2);
    list.length = 0;
    const { x, z } = one.location;
    let jump = 0;
    for (let i = 0; i < 200; i++) {
        await t.wait(1);
        jump = Math.max(jump, one.getVelocity().y);
    }
    t.ok(list.some((hurt) => hurt.entity.id === one.id), "nobody hits it");
    t.equal(rams(list).length, 0, "rams while it stays");
    t.log("hit", list.length, "times, and pushed", Math.hypot(one.location.x - x, one.location.z - z));
    // The husk leans against it all the time, which moves every animal a little
    t.equal(jump, 0, "a blow throws it back");
    t.near(Math.hypot(one.location.x - x, one.location.z - z), 0, 8, "where it stays");
    one.triggerEvent("quality_of_life:goat_follows");
    if (!husk.isValid) t.spawn("minecraft:husk", 7, 0, 0);
    await t.until(() => rams(list).length, 200, "it rams again");
    const from = one.location;
    one.applyKnockback({ x: 1, z: 0 }, 0.3);
    await t.wait(10);
    t.ok(Math.hypot(one.location.x - from.x, one.location.z - from.z) > 0.5, "one that follows can be pushed");
}, { ticks: 900 });

test("wild goats", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await goat(t, 3, 0), two = await goat(t, 5, 0), says = told(t, one);
    t.equal(most(one), 10, "health");
    await use(t, p, one);
    t.equal(state(one), "wild", "after an empty hand");
    t.equal(says.length, 0, "what players read");
    for (let i = 0; i < 5 && t.held(p)?.typeId !== "minecraft:milk_bucket"; i++) await use(t, p, one, "minecraft:bucket", 1);
    t.equal(t.held(p)?.typeId, "minecraft:milk_bucket", "milk");
    t.equal(await use(t, p, one, "minecraft:wheat") + await use(t, p, two, "minecraft:wheat"), 2, "wheat");
    let kid;
    await t.until(() => (kid = t.entities(GOAT).find((other) => other.id !== one.id && other.id !== two.id)), 300, "there is no kid");
    await t.wait(5);
    t.equal(state(kid), "wild", "the kid");
    t.equal(ownerOf(kid), undefined, "its owner");
    p.teleport(t.at(30, 0, 20));
    await t.wait(100);
    t.ok(distance(one, p) > 15, "it follows a player");
}, { ticks: 900 });

test("to the Nether and back", async (t) => {
    const p = t.player(0, 0, 0), nether = world.getDimension("nether"), there = { ...t.at(0.5, 0, 0.5), y: 70 };
    await t.wait(20);
    const ids = [(await own(t, p, await goat(t, 3, 0))).id, (await own(t, p, await goat(t, -3, 0))).id];
    world.getEntity(ids[1]).triggerEvent("quality_of_life:goat_stays");
    world.getEntity(ids[0]).getComponent("minecraft:health").setCurrentValue(21);
    await t.wait(3);
    const check = (where) => {
        const [one, two] = ids.map((id) => world.getEntity(id));
        t.ok(one && two, `they are gone ${where}`);
        t.equal([one, two].map((each) => `${state(each)} ${ownerOf(each) === p.id} ${t.health(each)}/${most(each)}`).join(), "follows true 21/30,stays true 30/30", where);
    };
    check("at first");
    nether.runCommand(`tickingarea add circle ${there.x} 70 ${there.z} 2 goats true`);
    t.cleanup.push(() => nether.runCommand("tickingarea remove goats"));
    await t.until(() => nether.isChunkLoaded(there), 600, "the Nether is there");
    nether.runCommand(`fill ${there.x - 4.5} 69 ${there.z - 4.5} ${there.x + 4.5} 69 ${there.z + 4.5} stone`);
    nether.runCommand(`fill ${there.x - 4.5} 70 ${there.z - 4.5} ${there.x + 4.5} 73 ${there.z + 4.5} air`);
    for (const id of ids) world.getEntity(id).teleport(there, { dimension: nether });
    await t.wait(40);
    check("in the Nether");
    for (const id of ids) world.getEntity(id).teleport(t.at(3, 0, 0), { dimension: t.dimension });
    await t.wait(20);
    check("back home");
}, { ticks: 1200 });
