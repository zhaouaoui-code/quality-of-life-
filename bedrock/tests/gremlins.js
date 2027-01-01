// world: normal
import { BlockPermutation, BlockTypes, BlockVolume, Difficulty, Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const ID = "quality_of_life:";
const GLOW = `${ID}gremlin_glow`;
const KINDS = { coal: 8, copper: 8, iron: 10, gold: 8, redstone: 8, lapis: 8, emerald: 10, diamond: 12, amethyst: 8, nether_gold: 8, nether_quartz: 8, ancient_debris: 20 };
const SKY = 200;

// Questions to the add-on

let asked = 0;
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== `${ID}gremlins_answer`) return;
    const answer = JSON.parse(message);
    answers.set(answer.number, answer);
}, { namespaces: ["quality_of_life"] });

async function ask(t, what, question = {}) {
    const number = ++asked;
    system.sendScriptEvent(`${ID}gremlins_ask`, JSON.stringify({ number, what, dimension: t.dimension.id.replace("minecraft:", ""), ...question }));
    await t.until(() => answers.has(number), question.patience ?? 1200, `an answer to ${what}`);
    const answer = answers.get(number);
    if (answer.error) throw new Error(`${what}: ${answer.error}`);
    return answer;
}

// Places

/** A floor high up in the air, where nothing else is. Somebody watches, because mobs vanish where nobody is. */
async function high(t, size = 20, floor = "minecraft:stone") {
    t.origin.y = SKY;
    t.fill(-size, -1, -size, size, -1, size, floor);
    t.set(size - 1, 6, size - 1, "minecraft:glass");
    t.player(size - 1, 7, size - 1, { mode: GameMode.Creative });
    await t.wait(2);
}

/** A dark room of 79 blocks with a floor of deepslate, deep below the sea. Other caves around are filled. */
async function cave(t, { size = 39, height = 4 } = {}) {
    t.origin.y = -38;
    for (let x = -41; x <= 41; x += 21) for (let z = -41; z <= 41; z += 21) {
        t.fill(x, -25, z, Math.min(x + 20, 41), 32, Math.min(z + 20, 41), "minecraft:deepslate");
        t.fill(Math.max(x, -size), 0, Math.max(z, -size), Math.min(x + 20, size), height - 1, Math.min(z + 20, size), "minecraft:air");
        await t.wait(2);
    }
    await t.wait(10);
}

const gremlins = (t, distance = 70) => t.dimension.getEntities({ families: ["gremlin"], location: t.at(0, 0, 0), maxDistance: distance });
const removeAll = (t) => t.dimension.getEntities({ families: ["shining"], location: t.at(0, 0, 0), maxDistance: 90 }).forEach((e) => e.remove());
const glows = (t, size = 20) => t.count(-size, -1, -size, size, 6, size, GLOW);

/** Loads land somewhere else. */
async function visit(t, x, z, look, radius = 4) {
    const d = t.dimension;
    const name = `visit${t.index}`;
    const far = radius * 16 - 9;
    // There are never more than ten of them.
    await t.until(() => d.runCommand(`tickingarea add circle ${x} 0 ${z} ${radius} ${name} true`).successCount > 0, 9000, "no room for a ticking area");
    try {
        await t.until(() => [-far, 0, far].every((dx) => [-far, 0, far].every((dz) => Math.hypot(dx, dz) > far * 1.1 || d.isChunkLoaded({ x: x + dx, y: 0, z: z + dz }))), 3000, `land at ${x} ${z}`);
        await t.wait(5);
        return await look();
    } finally {
        d.runCommand(`tickingarea remove ${name}`);
    }
}

// How they are

test("gremlins have health, names and drops", async (t) => {
    await high(t);
    const drops = { coal: ["coal", 2, 2], copper: ["raw_copper", 2, 2], iron: ["raw_iron", 1, 2], gold: ["raw_gold", 1, 2], redstone: ["redstone", 1, 2], lapis: ["lapis_lazuli", 1, 2], emerald: ["emerald", 1, 2], diamond: ["diamond", 1, 2], amethyst: ["amethyst_shard", 1, 2], nether_gold: ["gold_nugget", 1, 9], nether_quartz: ["quartz", 1, 2], ancient_debris: ["ancient_debris", 1, 2] };
    const N = 12;
    for (const [kind, health] of Object.entries(KINDS)) {
        const all = Array.from({ length: N }, (_, i) => t.spawn(`${ID}${kind}_gremlin`, i % 4, 0, Math.floor(i / 4)));
        t.equal(t.health(all[0]), health, `health of ${kind}`);
        await t.wait(1);
        all.forEach((g) => g.kill());
        await t.wait(3);
        const [item, least, most] = drops[kind];
        const n = t.dropped(`minecraft:${item}`);
        t.ok(n >= N * least && n <= N * most, `${kind} dropped ${n} ${item}`);
        if (most > least) t.ok(n > N * least && n < N * most, `${kind} always drops the same: ${n}`);
        t.equal(t.entities("minecraft:item").reduce((sum, e) => sum + e.getComponent("minecraft:item").itemStack.amount, 0), n, `other things of ${kind}`);
        t.equal(t.entities("minecraft:xp_orb").length, 0, "experience without a player");
        t.entities("minecraft:item").forEach((e) => e.remove());
    }
    const player = t.player(8, 0, 8);
    await t.wait(5);
    const g = t.spawn(`${ID}diamond_gremlin`, 6, 0, 8);
    g.applyDamage(50, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    await t.wait(30);
    t.log("orbs", t.entities("minecraft:xp_orb").length, "experience", player.getTotalXp());
    t.ok(t.entities("minecraft:xp_orb").length > 0 || player.getTotalXp() > 0, "no experience for a player");
}, { ticks: 1200 });

test("jocks have health and drops", async (t) => {
    await high(t);
    const drops = { ore_jock: ["raw_copper", "raw_iron", "raw_gold", "redstone", "lapis_lazuli", "emerald", "diamond", "amethyst_shard"], nether_ore_jock: ["quartz", "gold_nugget", "ancient_debris"] };
    for (const [jock, items] of Object.entries(drops)) {
        const counts = {};
        for (let i = 0; i < 12; i++) {
            const j = t.spawn(`${ID}${jock}`, 0, 0, 0);
            t.equal(t.health(j), 120, "health");
            await t.wait(1);
            j.kill();
            await t.wait(3);
            const all = t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack);
            for (const s of all) counts[s.typeId.slice(10)] = (counts[s.typeId.slice(10)] ?? 0) + s.amount;
            t.entities("minecraft:item").forEach((e) => e.remove());
        }
        t.log(jock, counts);
        t.ok(Object.keys(counts).every((item) => items.includes(item)), `${jock} dropped something else`);
        if (jock === "ore_jock") t.equal(Object.values(counts).reduce((a, b) => a + b), 60, "things from 12 jocks");
        t.ok(items.slice(0, 2).every((item) => counts[item] > 0), "something is never dropped");
    }
});

test("they are made of what they came out of", async (t) => {
    await high(t);
    for (const [floor, isDeep] of [["deepslate", true], ["tuff", true], ["stone", false], ["grass_block", false]]) {
        t.fill(-20, -1, -20, 20, -1, 20, `minecraft:${floor}`);
        for (const name of ["iron_gremlin", "amethyst_gremlin", "nether_gold_gremlin", "ore_jock", "nether_ore_jock"]) {
            const e = t.spawn(ID + name, 0, 0, 0);
            await t.wait(2);
            const expected = name === "iron_gremlin" || name === "ore_jock" ? isDeep : undefined;
            t.equal(e.getProperty(`${ID}deepslate`), expected, `${name} on ${floor}`);
            if (name === "iron_gremlin" && isDeep) {
                t.fill(-20, -1, -20, 20, -1, 20, "minecraft:stone");
                await t.wait(40);
                t.equal(e.getProperty(`${ID}deepslate`), true, "it changed later");
                t.fill(-20, -1, -20, 20, -1, 20, `minecraft:${floor}`);
            }
            e.remove();
        }
    }
});

test("a light follows them", async (t) => {
    await high(t);
    t.fill(-4, 0, -4, 4, 2, 4, "minecraft:stone");
    t.fill(-3, 0, -3, 3, 1, 3, "minecraft:air");
    t.fill(-4, 3, -4, 4, 3, 4, "minecraft:stone");
    const g = t.spawn(`${ID}copper_gremlin`, 0, 0, 0);
    const places = new Set();
    for (let i = 0; i < 100; i++) {
        await t.wait(4);
        t.ok(g.isValid, "it is gone");
        t.equal(glows(t), 1, "lights");
        const p = t.relative(g.location);
        places.add(`${Math.floor(p.x)} ${Math.floor(p.z)}`);
        const near = [...t.dimension.getBlocks(new BlockVolume(t.at(-4, 0, -4), t.at(4, 3, 4)), { includeTypes: [GLOW] }).getBlockLocationIterator()][0];
        t.ok(Math.hypot(near.x + 0.5 - g.location.x, near.z + 0.5 - g.location.z) < 1.6, `the light is far behind: ${JSON.stringify(t.relative(near))} ${JSON.stringify(p)}`);
    }
    t.log("places", places.size, "light", t.dimension.getLightLevel(g.location));
    t.ok(places.size > 3, "it doesn't walk through its light");
    t.ok(t.dimension.getLightLevel(g.location) >= 4, "it is dark");
    // Two at one place share a light
    const other = t.spawn(`${ID}gold_gremlin`, 0, 0, 0);
    other.teleport(g.location);
    await t.wait(6);
    other.remove();
    await t.wait(6);
    t.equal(glows(t), 1, "lights after another one left");
    g.kill();
    await t.wait(8);
    t.equal(glows(t), 0, "lights that stayed");
    const jock = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(8);
    t.equal(glows(t), 1, "lights of a jock");
    jock.remove();
    await t.wait(8);
    t.equal(glows(t), 0, "lights of a jock that stayed");
}, { ticks: 900 });

test("the light is like air", async (t) => {
    await high(t);
    const cage = (x) => { t.fill(x - 1, 0, -1, x + 1, 1, 1, "minecraft:glass"); t.fill(x, 0, 0, x, 1, 0, "minecraft:air"); };
    // Something like a plant stays, and the light is above
    cage(0);
    t.set(0, -1, 0, "minecraft:grass_block");
    t.set(0, 0, 0, "minecraft:short_grass");
    const g = t.spawn(`${ID}coal_gremlin`, 0, 0, 0);
    await t.wait(8);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:short_grass", "the plant");
    t.equal(t.block(0, 1, 0).typeId, GLOW, "the place above");
    // Water
    cage(6);
    const w = t.spawn(`${ID}coal_gremlin`, 6, 0, 0);
    await t.wait(8);
    t.equal(t.block(6, 0, 0).typeId, GLOW, "a light before the water comes");
    cage(9);
    t.set(6, 1, 0, "minecraft:water");
    t.set(9, 1, 0, "minecraft:water");
    t.fill(-16, 0, 8, -10, 0, 12, "minecraft:glass");
    t.fill(-15, 0, 9, -11, 0, 11, "minecraft:air");
    t.set(-13, 0, 10, GLOW);
    t.set(-15, 0, 10, "minecraft:water");
    for (let i = 0; i < 8; i++) {
        await t.wait(5);
        t.log("water", i, t.block(6, 0, 0).typeId, t.block(6, 1, 0).typeId, w.isValid, "control", t.block(9, 0, 0).typeId, "beside", [-15, -14, -13, -12].map((x) => t.block(x, 0, 10).typeId));
    }
    t.ok(t.block(6, 0, 0).isLiquid, "water doesn't flow into the light");
    // A player can build there
    const player = t.player(12, 0, 3, { mode: GameMode.Creative });
    await t.wait(5);
    t.set(12, 0, 0, GLOW);
    t.hold(player, "minecraft:dirt", 8);
    player.useItemOnBlock(t.held(player), t.at(12, -1, 0), Direction.Up, { x: 0.5, y: 1, z: 0.5 });
    await t.wait(5);
    t.equal(t.block(12, 0, 0).typeId, "minecraft:dirt", "what a player built into it");
    // Explosions and nobody inside
    t.set(-8, 0, 0, GLOW);
    t.dimension.createExplosion(t.at(-7, 1, 0), 2, { breaksBlocks: true });
    await t.wait(5);
    t.equal(t.entities("minecraft:item").filter((e) => e.getComponent("minecraft:item").itemStack.typeId.startsWith(ID)).length, 0, "light as an item");
    for (const x of [-12, -14, -16]) t.set(x, 3, 0, GLOW);
    await t.wait(40);
    t.equal(t.count(-20, 0, -4, -10, 6, 4, GLOW), 0, "forgotten lights");
    t.ok(g.isValid, "the gremlin in the grass");
});

test("they come back with their light", async (t) => {
    await high(t);
    t.fill(-2, 0, -2, 2, 2, 2, "minecraft:glass");
    t.fill(-1, 0, -1, 1, 1, 1, "minecraft:air");
    const g = t.spawn(`${ID}lapis_gremlin`, 0, 0, 0);
    g.nameTag = "Blue";
    g.setProperty(`${ID}deepslate`, true);
    await t.wait(10);
    t.equal(glows(t), 1, "lights at first");
    t.set(5, 0, 5, GLOW);
    t.players[0].teleport(t.at(0, 20, 400));
    t.dimension.runCommand(`tickingarea remove ${t.area}`);
    await t.until(() => !t.dimension.isChunkLoaded(t.at(0, 0, 0)), 400, "the land is still loaded");
    await t.wait(20);
    await t.until(() => t.dimension.runCommand(`tickingarea add circle ${t.origin.x} 0 ${t.origin.z} 4 ${t.area} true`).successCount > 0, 600, "no room for a ticking area");
    await t.until(() => t.dimension.isChunkLoaded(t.at(0, 0, 0)) && gremlins(t).length > 0, 400, "nobody came back");
    await t.wait(40);
    t.equal(glows(t), 1, "lights later");
    t.equal(gremlins(t)[0].nameTag, "Blue", "the name");
    t.equal(gremlins(t)[0].getProperty(`${ID}deepslate`), true, "what it is made of");
    gremlins(t)[0].remove();
    await t.wait(10);
    t.equal(glows(t), 0, "lights in the end");
}, { ticks: 1500 });

test("they flee when they are hurt", async (t) => {
    await high(t);
    const g = t.spawn(`${ID}iron_gremlin`, 0, 0, 0);
    await t.wait(30);
    let walked = 0;
    let last = g.location;
    for (let i = 0; i < 10; i++) {
        await t.wait(4);
        walked += Math.hypot(g.location.x - last.x, g.location.z - last.z);
        last = g.location;
    }
    g.applyDamage(1);
    let fled = 0;
    for (let i = 0; i < 10; i++) {
        await t.wait(4);
        fled += Math.hypot(g.location.x - last.x, g.location.z - last.z);
        last = g.location;
    }
    t.log("walked", walked, "fled", fled);
    t.ok(fled > 4 && t.health(g) === 9, `it does not flee: ${fled}`);
});

test("lava and fire only hurt those of the Overworld", async (t) => {
    await high(t);
    t.fill(-3, -1, -3, 3, 1, 3, "minecraft:stone");
    t.fill(-2, 0, -2, 2, 0, 2, "minecraft:lava");
    /** @type {Record<string, any>} */
    const inLava = { coal_gremlin: 0, nether_gold_gremlin: 0, ore_jock: 0, nether_ore_jock: 0 };
    for (const name of Object.keys(inLava)) inLava[name] = t.spawn(ID + name, 0, 1, 0);
    await t.wait(60);
    for (const [name, e] of Object.entries(inLava)) inLava[name] = e.isValid ? t.health(e) : "gone";
    t.log(inLava);
    t.ok(inLava.coal_gremlin === "gone" || inLava.coal_gremlin < 8, "a coal gremlin likes lava");
    t.equal(inLava.nether_gold_gremlin, 8, "a gremlin from the Nether");
    t.ok(inLava.ore_jock < 120, "an ore jock likes lava");
    t.equal(inLava.nether_ore_jock, 120, "a jock from the Nether");
});

test("names and leads keep them", async (t) => {
    await high(t);
    const player = t.players[0];
    const wild = { initialPersistence: false };
    const cow = t.spawn("minecraft:cow", 5, 0, 5);
    const all = {
        wild: t.spawn(`${ID}coal_gremlin`, 0, 0, 0, wild), wild2: t.spawn(`${ID}emerald_gremlin`, 2, 0, 0, wild), named: t.spawn(`${ID}coal_gremlin`, 4, 0, 0, wild), leashed: t.spawn(`${ID}coal_gremlin`, 5, 0, 4, wild),
        released: t.spawn(`${ID}coal_gremlin`, 8, 0, 0, wild), jock: t.spawn(`${ID}ore_jock`, -6, 0, 0, wild), namedJock: t.spawn(`${ID}ore_jock`, -9, 0, 0, wild),
    };
    all.named.nameTag = "Kohle";
    all.namedJock.nameTag = "Rocky";
    all.leashed.getComponent("minecraft:leashable").leashTo(cow);
    all.released.getComponent("minecraft:leashable").leashTo(cow);
    await t.wait(10);
    t.ok(all.leashed.getComponent("minecraft:leashable").isLeashed, "it can't be leashed");
    t.ok(!all.jock.getComponent("minecraft:leashable"), "a jock can be leashed");
    all.released.getComponent("minecraft:leashable").unleash();
    await t.wait(20);
    t.log("near", Object.entries(all).filter(([, e]) => e.isValid).map(([n]) => n));
    player.teleport(t.at(0, 20, 300));
    await t.wait(100);
    const left = Object.entries(all).filter(([, e]) => e.isValid).map(([n]) => n).sort().join(" ");
    t.log("left", left);
    t.equal(left, "leashed named namedJock", "who stays");
}, { ticks: 900 });

test("sculk does not hear them and wardens leave them alone", async (t) => {
    await high(t);
    const phases = async (x, type) => {
        t.set(x, 0, 0, "minecraft:sculk_sensor");
        await t.wait(10);
        const e = t.spawn(type, x + 1, 0, 0);
        let heard = 0;
        for (let i = 0; i < 40; i++) {
            if (i % 8 === 0) e.applyImpulse({ x: 0, y: 0.4, z: 0 });
            await t.wait(2);
            if (t.block(x, 0, 0).permutation.getState("sculk_sensor_phase") !== 0) heard++;
        }
        e.remove();
        t.set(x, 0, 0, "minecraft:air");
        return heard;
    };
    const gremlin = await phases(0, `${ID}copper_gremlin`);
    const pig = await phases(0, "minecraft:pig");
    t.log("gremlin", gremlin, "pig", pig);
    t.ok(pig > 0, "the sensor hears nobody");
    t.fill(-5, 0, -5, 5, 2, 5, "minecraft:glass");
    t.fill(-4, 0, -4, 4, 2, 4, "minecraft:air");
    t.fill(-5, 3, -5, 5, 3, 5, "minecraft:glass");
    const warden = t.spawn("minecraft:warden", 2, 0, 2);
    const g = t.spawn(`${ID}iron_gremlin`, -2, 0, -2);
    await t.wait(300);
    t.ok(g.isValid && t.health(g) === 10, "the warden attacked a gremlin");
    const control = t.spawn("minecraft:chicken", -2, 0, 0);
    await t.wait(300);
    t.log("chicken", control.isValid, "warden", t.relative(warden.location), g.isValid);
    t.ok(g.isValid && t.health(g) === 10, "the warden attacked a gremlin later");
    t.equal(gremlin, 0, "times that sculk heard it");
}, { ticks: 1200 });

// How jocks fight

test("a jock smashes with 6 damage and pushes", async (t) => {
    await high(t, 30);
    world.setDifficulty(Difficulty.Normal);
    const j = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(5);
    for (const [damage, expected] of [[10, 10 * (1 - 0.8 / 25)], [2, 2 * (1 - 3 / 25)]]) {
        const before = t.health(j);
        j.applyDamage(damage, { cause: EntityDamageCause.projectile });
        await t.wait(12);
        t.near(before - t.health(j), expected, 0.02, `${damage} damage through its stone`);
    }
    const before = t.health(j);
    j.applyDamage(5, { cause: EntityDamageCause.magic });
    t.near(before - t.health(j), 5, 0.01, "magic");
    j.remove();
    for (const [difficulty, damage] of /** @type {[Difficulty, number][]} */ ([[Difficulty.Normal, 6], [Difficulty.Easy, 4], [Difficulty.Hard, 9]])) {
        world.setDifficulty(difficulty);
        const player = t.player(0, 0, 8);
        const jock = t.spawn(`${ID}ore_jock`, 0, 0, 0);
        await t.wait(1);
        let hits = 0;
        let last = 20;
        const times = [];
        let fastest = { x: 0, y: 0, z: 0 };
        for (let i = 0; i < 300 && hits < 2; i++) {
            await t.wait(1);
            const health = t.health(player);
            const v = player.getVelocity();
            if (Math.hypot(v.x, v.z) > Math.hypot(fastest.x, fastest.z)) fastest = v;
            if (health < last) {
                hits++;
                times.push([i, last - health]);
            }
            last = health;
        }
        t.log(difficulty, "hits", times, "fastest", fastest, "at", t.relative(player.location));
        t.ok(hits === 2, `it only hit ${hits} times`);
        t.near(times[0][1], damage, 0.01, `damage on ${difficulty}`);
        t.ok(times[1][0] - times[0][0] >= 20, "it hits too fast");
        jock.remove();
        player.disconnect();
        await t.wait(10);
    }
    world.setDifficulty(Difficulty.Normal);
    const golem = t.spawn("minecraft:iron_golem", 4, 0, 0);
    const victim = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(160);
    t.log("golem", t.health(golem), "jock", t.health(victim));
    t.ok(t.health(victim) < 120, "golems leave it alone");
    world.setDifficulty(Difficulty.Peaceful);
    const g = t.spawn(`${ID}coal_gremlin`, 10, 0, 0);
    await t.wait(20);
    t.ok(!victim.isValid, "a jock in a peaceful world");
    t.ok(g.isValid, "no gremlin in a peaceful world");
    removeAll(t);
    world.setDifficulty(Difficulty.Peaceful);
    await cave(t, { height: 5 });
    t.equal((await ask(t, "jock", { at: t.at(0, 0, 0), times: 3 })).made.length, 0, "jocks that appear in a peaceful world");
    world.setDifficulty(Difficulty.Normal);
    const { made, time } = await ask(t, "jock", { at: t.at(0, 0, 0), times: 3 });
    t.log("jocks", made, time);
    t.equal(made.length, 1, "jocks in one cave");
    t.equal(made[0].type, `${ID}ore_jock`, "the jock of the caves");
    t.equal(world.getEntity(made[0].id).getProperty(`${ID}deepslate`), true, "it is of deepslate");
}, { ticks: 4000, alone: true });

// Where they appear

test("they are as rare as their ore", async (t) => {
    const N = 20000;
    const share = async (kind, question) => ((await ask(t, "pick", { times: N, homes: [], where: "caves", ...question })).counts[kind] ?? 0) / N;
    const check = async (kind, expected, question) => t.near(await share(kind, question), expected, Math.max(0.15 * expected, 0.003), `${kind} ${JSON.stringify(question)}`);
    await check("redstone", 2230 / 3530, { y: -60 });
    await check("diamond", 40 / 3530, { y: -60 });
    await check("iron", 2730 / 6560, { y: 15 });
    await check("coal", 960 / 1650, { y: 200 });
    await check("ancient_debris", 10 / 3750, { y: 15, where: "nether" });
    await check("nether_gold", 1000 / 3901, { y: 100, where: "nether" });
    t.equal(await share("amethyst", { y: 20 }) + await share("emerald", { y: 20 }) + await share("nether_gold", { y: 20 }), 0, "others in caves");
    await check("copper", 0.7, { y: -60, homes: ["trial_chambers"] });
    await check("diamond", 0.12 + 0.88 * 40 / 3530, { y: -60, homes: ["ancient_city"] });
    await check("iron", 0.7 + 0.3 * 2730 / 6560, { y: 15, homes: ["mineshaft"] });
    await check("gold", 0.6 + 0.4 * 400 / 6564, { y: 15, homes: ["mesa"] });
    await check("iron", 0.7 + 0.3 * 0.4 * 2730 / 6564, { y: 15, homes: ["mineshaft", "mesa"] });
    await check("emerald", 0.05, { y: 15, homes: ["mountain"] });
    await check("nether_gold", 0.25 + 0.75 * 930 / 3750, { y: 15, homes: ["fortress"], where: "nether" });
    await check("ancient_debris", 0.015 + 0.985 * 10 / 3750, { y: 15, homes: ["bastion"], where: "nether" });
    await check("coal", 0.99, { onTop: "mountain" });
    await check("emerald", 0.01, { onTop: "mountain" });
    t.equal(await share("gold", { onTop: "mesa" }), 1, "on mesas");
}, { ticks: 3000 });

test("they appear in the dark and not near lights", async (t) => {
    await cave(t);
    const center = t.at(0, 0, 0);
    const first = await ask(t, "near", { at: center, times: 12 });
    t.log("time for 12", first.time, first.made.map((m) => m.type.slice(16, -8)).join(" "));
    t.equal(first.made.length, 8, "how many come");
    for (const { at } of first.made) {
        const p = t.relative(at);
        t.ok(p.y === 0 && Math.hypot(p.x - 0.5, p.z - 0.5) > 15 && Math.hypot(p.x - 0.5, p.z - 0.5) < 41, `a place at ${JSON.stringify(p)}`);
    }
    t.ok(first.made.every((m) => world.getEntity(m.id).getProperty(`${ID}deepslate`) === true), "not of deepslate");
    world.getEntity(first.made[0].id).nameTag = "Eins";
    world.getEntity(first.made[1].id).nameTag = "Zwei";
    await t.wait(2);
    t.equal((await ask(t, "near", { at: center, times: 4 })).made.length, 2, "new ones while two are kept");
    removeAll(t);
    // Natural light does not matter
    for (let x = -32; x <= 32; x += 16) for (let z = -32; z <= 32; z += 16) t.set(x, 0, z, "minecraft:glow_lichen", { multi_face_direction_bits: 1 });
    t.set(0, -1, 0, "minecraft:lava");
    await t.wait(10);
    t.equal((await ask(t, "near", { at: center, times: 3 })).made.length, 3, "beside natural light");
    removeAll(t);
    // Not in front of a player
    const player = t.player(25, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    for (let i = 0; i < 8; i++) {
        const { made } = await ask(t, "near", { at: center });
        for (const { at } of made) t.ok(Math.hypot(at.x - player.location.x, at.z - player.location.z) > 11, "right in front of a player");
        removeAll(t);
    }
    for (let x = -36; x <= 36; x += 18) for (let z = -36; z <= 36; z += 18) t.set(x, 0, z, "minecraft:torch", { torch_facing_direction: "top" });
    await t.wait(10);
    t.equal((await ask(t, "near", { at: center, times: 3 })).made.length, 0, "beside torches");
}, { ticks: 2500 });

test("every light that people make counts", async (t) => {
    await cave(t, { size: 20 });
    const look = async (x = 0) => (await ask(t, "light", { at: t.at(x, 0, 0) })).isLight;
    t.equal(await look(), false, "no light");
    const on = [["torch", {}], ["soul_torch", {}], ["copper_torch", {}], ["redstone_torch", {}], ["lantern", {}], ["soul_lantern", {}], ["waxed_exposed_copper_lantern", {}], ["campfire", { extinguished: false }], ["soul_campfire", { extinguished: false }],
        ["candle", { lit: true }], ["light_blue_candle", { lit: true }], ["candle_cake", { lit: true }], ["lit_pumpkin", {}], ["glowstone", {}], ["shroomlight", {}], ["sea_lantern", {}], ["ochre_froglight", {}], ["lit_redstone_lamp", {}],
        ["copper_bulb", { lit: true }], ["waxed_oxidized_copper_bulb", { lit: true }], ["end_rod", {}], ["beacon", {}], ["conduit", {}], ["light_block_3", {}], ["cauldron", { cauldron_liquid: "lava", fill_level: 6 }], ["lit_furnace", {}],
        ["enchanting_table", {}], ["ender_chest", {}], ["respawn_anchor", { respawn_anchor_charge: 1 }]];
    const off = [["campfire", { extinguished: true }], ["candle", { lit: false }], ["candle_cake", { lit: false }], ["copper_bulb", { lit: false }], ["cauldron", { cauldron_liquid: "water", fill_level: 6 }], ["cauldron", {}], ["furnace", {}], ["redstone_lamp", {}],
        ["respawn_anchor", { respawn_anchor_charge: 0 }], ["glow_lichen", { multi_face_direction_bits: 1 }], ["lava", {}], ["crying_obsidian", {}], ["magma", {}], ["sculk_catalyst", {}], ["brown_mushroom", {}], ["amethyst_cluster", {}]];
    for (const [list, expected] of /** @type {[any[], boolean][]} */ ([[on, true], [off, false]])) for (const [name, states] of list) {
        t.set(0, 0, 3, `minecraft:${name}`, states);
        t.equal(await look(), expected, `${name} ${JSON.stringify(states)}`);
    }
    t.set(0, 0, 3, "minecraft:air");
    t.set(-16, 0, 0, "minecraft:torch", { torch_facing_direction: "top" });
    t.equal(await look(0), true, "16 blocks away");
    t.equal(await look(1), false, "17 blocks away");
    t.set(-16, 0, 0, "minecraft:air");
    // Torches on the wooden supports of mineshafts, and lights in trial chambers
    t.set(0, 1, 5, "minecraft:oak_planks");
    t.set(1, 1, 5, "minecraft:torch", { torch_facing_direction: "west" });
    await t.wait(2);
    t.log("torch", t.block(1, 1, 5).typeId);
    t.equal(await look(), true, "a torch on planks");
    t.set(0, 0, 5, "minecraft:oak_fence");
    t.equal(await look(), false, "a torch in a mineshaft");
    t.fill(0, 0, 5, 1, 1, 5, "minecraft:air");
    t.set(0, 0, 5, "minecraft:waxed_copper_bulb", { lit: true });
    t.equal(await look(), true, "a copper bulb");
    t.set(0, -1, 5, "minecraft:tuff_bricks");
    t.equal(await look(), false, "a copper bulb in trial chambers");
}, { ticks: 2500 });

test("lights that a player placed are remembered", async (t) => {
    await cave(t, { size: 20 });
    const look = async () => (await ask(t, "light", { at: t.at(0, 0, 0) })).isLight;
    const player = t.player(0, 0, -3, { mode: GameMode.Creative });
    await t.wait(10);
    const use = async (item, x, y, z, side = Direction.Up) => {
        t.hold(player, item, item.includes("bucket") ? 1 : 16);
        player.lookAtBlock(t.at(x, y, z));
        await t.wait(2);
        const used = player.useItemOnBlock(t.held(player), t.at(x, y, z), side, { x: 0.5, y: 0.5, z: 0.5 });
        await t.wait(5);
        return used;
    };
    t.equal(await look(), false, "no light at first");
    for (const [item, x, y, z, side, type] of /** @type {any[]} */ ([["glow_lichen", 3, -1, 0, Direction.Up], ["lava_bucket", 3, -1, 2, Direction.Up, "lava"], ["crying_obsidian", 3, -1, 0, Direction.Up], ["sculk_catalyst", 3, -1, 0, Direction.Up]])) {
        const used = await use(`minecraft:${item}`, x, y, z, side);
        const at = t.block(x, y + 1, z);
        t.log(item, used, at.typeId);
        t.equal(at.typeId.replace("flowing_", ""), `minecraft:${type ?? item}`, "what was placed");
        t.equal(await look(), true, item);
        at.setType("minecraft:air");
        await t.wait(15);
        t.equal(await look(), false, `${item} is gone`);
    }
    // Vines with berries
    t.set(2, 3, 0, "minecraft:stone");
    t.log("berries", await use("minecraft:glow_berries", 2, 3, 0, Direction.Down), t.block(2, 2, 0).typeId);
    t.equal(await look(), false, "vines without berries");
    t.set(2, 1, 0, "minecraft:cave_vines_head_with_berries");
    t.equal(await look(), true, "vines with berries");
    t.fill(2, 1, 0, 2, 2, 0, "minecraft:air");
    // In a structure, and lit later
    t.fill(4, -1, 4, 6, -1, 6, "minecraft:tuff_bricks");
    await use("minecraft:candle", 5, -1, 5);
    t.equal(t.block(5, 0, 5).typeId, "minecraft:candle", "a candle");
    t.equal(await look(), false, "a candle that is not lit");
    t.set(5, 0, 5, "minecraft:candle", { lit: true });
    t.equal(await look(), true, "a candle that a player brought into trial chambers");
    t.set(4, 0, 4, "minecraft:candle", { lit: true });
    t.set(5, 0, 5, "minecraft:air");
    t.equal(await look(), false, "a candle that was always in trial chambers");
}, { ticks: 1500 });

test("places that they love", async (t) => {
    await cave(t, { height: 5 });
    const center = t.at(0, 0, 0);
    const kinds = async (what, times) => {
        const counts = {};
        for (let i = 0; i < times; i++) {
            const { made } = await ask(t, what, { at: center });
            for (const m of made) counts[m.type.slice(16)] = (counts[m.type.slice(16)] ?? 0) + 1;
            removeAll(t);
        }
        return counts;
    };
    t.equal((await ask(t, "structure", { at: center, times: 2 })).made.length, 0, "no structure");
    t.equal((await ask(t, "geode", { at: center, times: 2 })).made.length, 0, "no geode");
    t.fill(16, -1, -8, 32, -1, 8, "minecraft:tuff_bricks");
    const trial = await kinds("structure", 20);
    t.log("trial chambers", trial);
    t.ok(trial.copper_gremlin >= 8, "copper ones in trial chambers");
    t.fill(16, -1, -8, 32, -1, 8, "minecraft:deepslate");
    for (let x = 16; x <= 32; x += 5) { t.fill(x, 0, 0, x, 1, 0, "minecraft:oak_fence"); t.fill(x, 2, 0, x, 2, 2, "minecraft:oak_planks"); t.fill(x, 0, 2, x, 1, 2, "minecraft:oak_fence"); }
    const mineshaft = await kinds("structure", 20);
    t.log("mineshaft", mineshaft);
    t.ok(mineshaft.iron_gremlin >= 8, "iron ones in mineshafts");
    t.fill(16, 0, 0, 32, 2, 2, "minecraft:air");
    t.fill(18, -1, -2, 22, -1, 2, "minecraft:budding_amethyst");
    await t.wait(5);
    const around = await ask(t, "geode", { at: center, times: 8 });
    t.log("geode", around.made.map((m) => t.relative(m.at)), around.time);
    t.equal(around.made.length, 4, "amethyst ones around a geode");
    t.ok(around.made.every((m) => m.type === `${ID}amethyst_gremlin`), "others around a geode");
    t.equal((await ask(t, "near", { at: center, times: 10 })).made.length, 8, "amethyst ones don't count for the others");
}, { ticks: 4000 });

test("the Nether has its own", async (t) => {
    const counts = {};
    let jocks = 0;
    for (const [x, z] of [[0, 0], [-249, -154]]) await visit(t, x, z, async () => {
        for (const y of [40, 60, 90]) {
            const { made, time } = await ask(t, "near", { at: { x, y, z }, times: 9 });
            for (const m of made) counts[m.type.slice(16)] = (counts[m.type.slice(16)] ?? 0) + 1;
            const { made: big } = await ask(t, "jock", { at: { x, y, z } });
            jocks += big.length;
            if (big.length) t.equal(big[0].type, `${ID}nether_ore_jock`, "the jock of the Nether");
            t.log("at", x, y, z, made.length, time, big.length, "sky", t.dimension.getSkyLightLevel({ x, y, z }));
            t.dimension.getEntities({ families: ["shining"] }).forEach((e) => e.remove());
        }
    });
    t.log(counts, "jocks", jocks);
    t.ok(Object.keys(counts).every((k) => ["nether_gold_gremlin", "nether_quartz_gremlin", "ancient_debris_gremlin"].includes(k)), "others in the Nether");
    t.ok(counts.nether_quartz_gremlin > 0 && jocks > 0, "nobody in the Nether");
}, { ticks: 6000, dimension: "nether" });

test("mountain tops and mesas", async (t) => {
    const d = t.dimension;
    for (const [biome, what, kind, most] of [["jagged_peaks", "crowd", "coal_gremlin", 10], ["mesa", "top", "gold_gremlin", 3]]) {
        const near = d.calculateClosestBiomeFromSeed({ x: 0, y: 100, z: 0 }, `minecraft:${biome}`, { boundingSize: { x: 6400, y: 400, z: 6400 } });
        await visit(t, near.x, near.z, async () => {
            const top = d.getTopmostBlock(near);
            const at = { x: near.x, y: top.y + 1, z: near.z };
            t.log(biome, at, top.typeId, "sky", d.getSkyLightLevel(at));
            const { made, time } = await ask(t, what, { at, times: 30 });
            t.log(biome, made.length, "in", time, made.map((m) => `${m.type.slice(16, -8)} ${m.at.y} on ${d.getBlock({ ...m.at, y: m.at.y - 0.5 }).typeId.slice(10)}`).join(", "));
            t.ok(made.length > 0 && made.length <= most, `${made.length} on ${biome}`);
            t.ok(made.every((m) => m.type === ID + kind || m.type === `${ID}emerald_gremlin`), "others on top");
            if (biome === "jagged_peaks") t.ok(made.every((m) => m.at.y >= 100), "too far down");
            t.equal((await ask(t, what === "top" ? "crowd" : "top", { at, times: 3 })).made.length, 0, "the other way");
            const { made: below } = await ask(t, "near", { at: { ...at, y: 20 }, times: 8 });
            t.log("below", below.map((m) => `${m.type.slice(16, -8)} ${m.at.y}`).join(", "));
            d.getEntities({ families: ["shining"], location: at, maxDistance: 100 }).forEach((e) => e.remove());
        });
    }
}, { ticks: 8000 });

// What the land is like

const MARKS = {
    ancient_city: ["deepslate_tiles", "cracked_deepslate_tiles", "deepslate_bricks", "cracked_deepslate_bricks", "chiseled_deepslate", "polished_deepslate", "reinforced_deepslate", "gray_wool"],
    trial_chambers: ["tuff_bricks", "chiseled_tuff_bricks", "chiseled_tuff", "polished_tuff", "trial_spawner", "vault"],
    mineshaft: ["oak_fence", "dark_oak_fence", "rail", "web"],
    fortress: ["nether_brick", "nether_brick_fence", "nether_brick_stairs"],
    bastion: ["polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "chiseled_polished_blackstone", "gilded_blackstone"],
};
const LIGHTS = ["torch", "soul_torch", "lantern", "soul_lantern", "redstone_torch", "redstone_lamp", "lit_redstone_lamp", "candle", "white_candle", "red_candle", "copper_bulb", "waxed_copper_bulb", "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb", "glowstone", "shroomlight", "campfire", "end_rod", "sea_lantern", "ender_chest", "enchanting_table"];

function survey(name, dimension, from, count, step) {
    test(name, async (t) => {
        const d = t.dimension;
        const tally = {};
        const seen = {};
        const add = (key, n = 1) => { tally[key] = (tally[key] ?? 0) + n; };
        const at = (place) => { try { return d.getGeneratedStructures(place).map((s) => s.replace("minecraft:", "")); } catch { return ["?"]; } };
        const start = system.currentTick;
        try {
        for (let i = 0; i < count && system.currentTick - start < 8200; i++) {
            const angle = i * 2.4;
            const far = step * Math.sqrt(i);
            const x = Math.round(from.x + Math.cos(angle) * far);
            const z = Math.round(from.z + Math.sin(angle) * far);
            await visit(t, x, z, async () => {
                const box = new BlockVolume({ x: x - 40, y: d.heightRange.min, z: z - 40 }, { x: x + 40, y: Math.min(d.heightRange.max - 1, 200), z: z + 40 });
                for (const [home, marks] of Object.entries(MARKS)) {
                    const places = [...d.getBlocks(box, { includeTypes: marks.map((m) => `minecraft:${m}`) }, true).getBlockLocationIterator()];
                    for (let n = 0; n < Math.min(60, places.length); n++) {
                        const place = places[Math.floor(Math.random() * places.length)];
                        const here = at(place).sort().join("+") || "nothing";
                        add(`${home} marks in ${here}`);
                        if (!here.includes(home) && !seen[home + here]) {
                            seen[home + here] = true;
                            t.log("marks of", home, "in", here, place, d.getBlock(place).typeId, "biome", d.getBiome(place).id, "top", d.getTopmostBlock(place).typeId, d.getTopmostBlock(place).y);
                        }
                    }
                    await t.wait(1);
                }
                const lights = [...d.getBlocks(box, { includeTypes: LIGHTS.map((m) => `minecraft:${m}`) }, true).getBlockLocationIterator()];
                for (const place of lights.slice(0, 200)) {
                    const block = d.getBlock(place);
                    const { lit, torch_facing_direction } = block.permutation.getAllStates();
                    const sides = block.typeId === "minecraft:torch" ? [block.north(), block.south(), block.east(), block.west(), block.below()].map((b) => b?.typeId.slice(10)).filter((n) => n && n !== "air").join("/") : "";
                    add(`light ${block.typeId.slice(10)}${lit === undefined ? "" : lit} ${torch_facing_direction ?? ""} ${sides} in ${at(place).join("+") || "nothing"}`);
                }
                for (let dx = -40; dx <= 40; dx += 8) for (let dz = -40; dz <= 40; dz += 8) for (let y = d.heightRange.min + 8; y < 112; y += 8) for (const s of at({ x: x + dx, y, z: z + dz })) {
                    if (s === "?") continue;
                    const list = seen[s] ??= [];
                    if (list.length < 4 && !list.some((p) => Math.abs(p[0] - x - dx) + Math.abs(p[2] - z - dz) < 100)) {
                        list.push([x + dx, y, z + dz]);
                        t.log(s, "at", [x + dx, y, z + dz], d.getBiome({ x: x + dx, y, z: z + dz }).id);
                    }
                    const home = Object.keys(MARKS).find((h) => s.startsWith(h));
                    if (!home) continue;
                    add(`${home} air`);
                    const marks = { includeTypes: MARKS[home].map((m) => `minecraft:${m}`) };
                    for (const r of [3, 5, 8]) if (d.containsBlock(new BlockVolume({ x: x + dx - r, y: y - r, z: z + dz - r }, { x: x + dx + r, y: y + r, z: z + dz + r }), marks, true)) add(`${home} has marks in ${r}`);
                }
                const buds = d.getBlocks(box, { includeTypes: ["minecraft:budding_amethyst"] }, true).getBlockLocationIterator().next();
                if (!buds.done) t.log("geode at", buds.value);
            }, 3);
        }
        } finally {
        t.log("ticks", system.currentTick - start);
        const lines = Object.entries(tally).sort(([a], [b]) => (a < b ? -1 : 1)).map(([k, v]) => `${k}: ${v}`);
        for (let i = 0; i < lines.length; i += 15) t.log("tally", lines.slice(i, i + 15).join(" | "));
        }
    }, { ticks: 9500, dimension });
}
survey("survey of the west", "overworld", { x: -380, z: -290 }, 30, 90);
survey("survey of the south", "overworld", { x: 1500, z: 1500 }, 30, 90);
survey("survey of the Nether", "nether", { x: -240, z: -130 }, 40, 90);

test("every block that shines is known", async (t) => {
    const d = t.dimension;
    t.origin.y = SKY;
    const types = BlockTypes.getAll().map((b) => b.id).filter((id) => !id.startsWith("quality"));
    const glowing = [];
    const spots = [];
    for (let x = -33; x <= 33; x += 4) for (let z = -33; z <= 33; z += 3) spots.push([x, z]);
    const solid = (type) => { for (const x of [-35, 1]) for (const z of [-35, 1]) t.fill(x, -1, z, x + 35, 1, z + 35, type); };
    const light = ([x, z]) => Math.max(d.getLightLevel(t.at(x, 0, z)), d.getLightLevel(t.at(x + 1, 0, z)));
    while (types.length) {
        solid("minecraft:stone");
        const now = types.splice(0, spots.length);
        spots.forEach(([x, z]) => t.fill(x, 0, z, x + 1, 0, z, "minecraft:air"));
        await t.wait(20);
        const stale = spots.filter((s) => light(s) > 0).length;
        if (stale) t.log("still bright", stale);
        now.forEach((id, i) => { try { t.block(spots[i][0], 0, spots[i][1]).setType(id); } catch (e) { t.log("can't", id, String(e)); } });
        await t.wait(20);
        now.forEach((id, i) => { if (light(spots[i]) > 0) glowing.push([id, light(spots[i]), t.block(spots[i][0], 0, spots[i][1]).typeId === id]); });
    }
    for (let i = 0; i < glowing.length; i += 25) t.log("glow", glowing.slice(i, i + 25).map(([id, n, is]) => `${id.slice(10)}:${n}${is ? "" : "!"}`).join(" "));
    const { types: unknown } = await ask(t, "unknown", { types: glowing.filter(([, n]) => n >= 4).map(([id]) => id) });
    t.log("unknown", unknown);
}, { ticks: 1500 });
