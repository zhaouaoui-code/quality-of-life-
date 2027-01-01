import { GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const GOAT = "minecraft:goat", BERRIES = "quality_of_life:coffee_berries";

/** Some are young when they appear. */
const growUp = (one) => one.hasComponent("minecraft:is_baby") && one.triggerEvent("minecraft:ageable_grow_up");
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
        list.push({ tick: system.currentTick, entity: hurtEntity, who: hurtEntity.typeId.replace("minecraft:", ""), damage, by: damageSource.damagingEntity?.typeId.replace("minecraft:", "") });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    return list;
}
const rams = (list) => list.filter((hurt) => hurt.by === "goat");

/** Writes down what a goat hits, how far that flies, and when it lowers its head. */
async function fight(t, one, other, ticks) {
    const list = hurts(t), log = [], heads = [], start = system.currentTick;
    const listener = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity }) => void (entity.id === one.id && heads.push(system.currentTick - start)), { eventTypes: ["quality_of_life:goat_lowers_head"] });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listener));
    for (let i = 0, seen = 0; i < ticks; i++) {
        await t.wait(1);
        for (; seen < list.length; seen++) {
            if (list[seen].by !== "goat") continue;
            log.push({ tick: list[seen].tick - start, who: list[seen].who, damage: +list[seen].damage.toFixed(2), from: other.isValid ? other.location : undefined, flew: 0 });
        }
        const last = log[log.length - 1];
        if (last?.from && other.isValid) last.flew = Math.max(last.flew, +Math.hypot(other.location.x - last.from.x, other.location.z - last.from.z).toFixed(1));
    }
    for (const entry of log) delete entry.from;
    return { log, heads, health: one.isValid ? t.health(one) : 0 };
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
    lead.unleash();
    q.teleport({ ...one.location, x: one.location.x + 2 });
    await t.wait(5);
    lead.leashTo(q);
    p.teleport(t.at(-30, 0, -20));
    await t.wait(100);
    t.log("on the lead of somebody else", lead.isLeashed, "away from", distance(one, q), "and its owner", distance(one, p));
}, { ticks: 1600 });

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

for (const [name, type, x, screams] of /** @type {[string, string, number, boolean?][]} */ ([["a husk", "husk", 8], ["a husk near by", "husk", 2], ["a creeper", "creeper", 8], ["a zombie", "zombie", 8, true]])) test(`ramming ${name}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    if (type === "zombie") t.fill(-20, 6, -20, 20, 6, 20, "minecraft:stone");
    const one = await own(t, p, screams ? await goat(t, -2, 0, "minecraft:born_screamer") : await goat(t, -2, 0));
    protect(p);
    const other = t.spawn(`minecraft:${type}`, x, 0, 0, type === "creeper" ? undefined : { spawnEvent: "minecraft:as_adult" });
    const { log, heads, health } = await fight(t, one, other, 600);
    t.log("hits", log, "lowers its head", heads, "health", health, "experience", t.entities("minecraft:xp_orb").length);
    t.ok(!other.isValid, "it doesn't win");
    t.ok(log.length === 4 && log.every((ram) => ram.who === type), "four rams are enough");
    t.ok(log.every((ram) => ram.damage > 3 && ram.damage <= 6), "damage");
    t.ok(log.slice(1).every((ram, i) => ram.tick - log[i].tick >= 80), "it rests for four seconds");
    t.ok(log.slice(0, 3).every((ram) => ram.flew >= 4.5), "they fly far away");
    t.ok(log.every((ram) => heads.some((tick) => tick < ram.tick && tick > ram.tick - 60)), "it lowers its head");
    t.ok(health >= 15, `its health: ${health}`);
}, { ticks: 900 });

for (const [n, type, roof, screams] of [[1, "zombie", "stone", true], [2, "zombie", "stone", false], [3, "husk", "stone", false], [4, "husk", "glass", true], [5, "husk", "air", false], [6, "husk", "air", true]]) test(`try ${n}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    t.fill(-20, 6, -20, 20, 6, 20, `minecraft:${roof}`);
    const one = await own(t, p, screams ? await goat(t, -2, 0, "minecraft:born_screamer") : await goat(t, -2, 0));
    protect(p);
    const other = t.spawn(`minecraft:${type}`, 8, 0, 0, { spawnEvent: "minecraft:as_adult" });
    const list = hurts(t), way = [];
    for (let i = 0; i < 360 && other.isValid && one.isValid; i++) {
        if (i % 10 === 0) way.push(`${i}:${distance(one, other).toFixed(1)}${state(one)[1]}${one.getVelocity().x.toFixed(1)}`);
        await t.wait(1);
    }
    t.log(type, roof, screams ? "screams" : "", one.isValid && t.health(one), "hit at", list.filter((hurt) => hurt.who === "goat").map((hurt) => hurt.tick - system.currentTick + 360).join(" "), way.join(" "));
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
        cow.remove();
        growUp(one);
        await t.wait(100);
        t.equal(ownerOf(one), p.id, "its owner when it is grown");
    }
    await use(t, p, one);
    t.equal(state(one), "stays", "after an empty hand");
}, { ticks: 1200 });

/** Whom it rams when its owner hit them. */
const ATTACKED = { cow: true, zombie_pigman: true, goat: true, villager_v2: false, iron_golem: false, wolf: false, "goat of its owner": false, cat: false, horse: false, player: true };
test("what the owner attacks", async (t) => {
    const p = t.player(0, 0, 0), q = t.player(-15, 0, -15);
    await t.wait(20);
    const list = hurts(t);
    for (const [name, rammed] of Object.entries(ATTACKED)) {
        const one = await own(t, p, await goat(t, -2, 0)), type = name.split(" ")[0];
        const other = type === "player" ? q : t.spawn(`minecraft:${type}`, 2, 0, 0);
        if (other === q) q.teleport(t.at(2, 0, 0));
        await t.wait(3);
        if (other !== q) growUp(other);
        await t.wait(3);
        if (!rammed) other.getComponent("minecraft:tameable")?.tame(p);
        other.getComponent("minecraft:tamemount")?.tameToPlayer(false, p);
        protect(p, other);
        await t.wait(3);
        list.length = 0;
        await hit(t, p, other);
        await t.wait(rammed ? 60 : 100);
        t.equal(rams(list).some((ram) => ram.entity.id === other.id), rammed, `it rams a ${name}`);
        t.ok(rams(list).every((ram) => ram.entity.id === other.id), `it hits others than the ${name}`);
        if (other !== q) other.remove();
        one.remove();
        p.teleport(t.at(0.5, 0, 0.5));
        await t.wait(20);
    }
}, { ticks: 3600 });

test("who is left alone", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    t.wear(p, "Feet", "minecraft:golden_boots");
    const one = await own(t, p, await goat(t, -2, 0)), list = hurts(t);
    for (const type of ["cow", "goat", "zombie_pigman", "enderman", "spider", "piglin", "bee", "iron_golem", "villager_v2", "wolf"]) {
        const other = t.spawn(`minecraft:${type}`, 6, 0, 0);
        await t.wait(100);
        t.equal(list.map(({ who, by }) => `${by} > ${who}`).join(), "", `fights with a ${type}`);
        other.remove();
    }
    p.setGameMode(GameMode.Creative);
    const named = t.spawn("minecraft:husk", 6, 0, 0);
    named.nameTag = "Husky";
    await t.wait(100);
    t.equal(rams(list).length, 0, "rams of somebody with a name");
    named.nameTag = "";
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
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const one = await own(t, p, await goat(t, 3, 0));
    one.triggerEvent("quality_of_life:goat_stays");
    p.disconnect();
    await t.wait(40);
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
    one.triggerEvent("quality_of_life:goat_stays");
    await t.wait(20);
    list.length = 0;
    const { x, z } = one.location;
    await t.wait(200);
    t.ok(list.some((hurt) => hurt.entity.id === one.id), "nobody hits it");
    t.equal(rams(list).length, 0, "rams while it stays");
    t.log("hit", list.length, "times, and pushed", Math.hypot(one.location.x - x, one.location.z - z));
    t.near(Math.hypot(one.location.x - x, one.location.z - z), 0, 5, "where it stays");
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
