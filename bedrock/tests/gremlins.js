// world: normal
import { BlockTypes, BlockVolume, Difficulty, Direction, EnchantmentType, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { ask } from "./gremlintools.js";
import { test } from "./harness.js";

const ID = "quality_of_life:";
const GLOW = `${ID}gremlin_glow`;
const KINDS = { coal: 8, copper: 8, iron: 10, gold: 8, redstone: 8, lapis: 8, emerald: 10, diamond: 12, amethyst: 8, nether_gold: 8, nether_quartz: 8, ancient_debris: 20, purest_iron: 12 };
const SKY = 200;

// Places

/** A floor high up in the air, where nothing else is. Somebody watches, because mobs vanish where nobody is. */
async function high(t, size = 20, floor = "minecraft:stone") {
    t.origin.y = SKY;
    t.fill(-size, -1, -size, size, -1, size, floor);
    t.set(size - 1, 6, size - 1, "minecraft:glass");
    t.player(size - 1, 7, size - 1, { mode: GameMode.Creative });
    await t.wait(2);
}

/** A dark room of 77 blocks with a floor of deepslate, deep below the sea. Other caves around are filled. Somebody is in the middle. */
async function cave(t, { size = 38, height = 4 } = {}) {
    t.origin.y = -38;
    const rock = (x1, z1, x2, z2) => t.fill(x1, -25, z1, x2, 32, z2, "minecraft:deepslate");
    for (let x = -39; x <= 39; x += 20) for (let z = -39; z <= 39; z += 20) {
        rock(x, z, Math.min(x + 19, 39), Math.min(z + 19, 39));
        t.fill(Math.max(x, -size), 0, Math.max(z, -size), Math.min(x + 19, size), height - 1, Math.min(z + 19, size), "minecraft:air");
        await t.wait(2);
    }
    // They come up to 41 blocks away, so there are no other caves there either. The corners are further away than that.
    for (const side of [-43, 40]) for (let along = -39; along <= 39; along += 20) {
        const end = Math.min(along + 19, 39);
        rock(side, along, side + 3, end);
        rock(along, side, end, side + 3);
        await t.wait(1);
    }
    t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    t.log("blocks of the floor that are not deepslate", foreign(t, size));
}

/** The game may still add things like gravel to new land after it was filled. */
function foreign(t, size = 38) {
    const types = {};
    for (let x = -size; x <= size; x += 20) for (let z = -size; z <= size; z += 20) {
        const part = new BlockVolume(t.at(x, -1, z), t.at(Math.min(x + 19, size), -1, Math.min(z + 19, size)));
        for (const at of t.dimension.getBlocks(part, { excludeTypes: ["minecraft:deepslate"] }, true).getBlockLocationIterator()) {
            const type = t.dimension.getBlock(at).typeId;
            types[type] = (types[type] ?? 0) + 1;
        }
    }
    return types;
}

/** Those of them that are in the cave of the test. The game has made caves around it, and some come there. */
const inCave = (t, made) => made.filter(({ at }) => { const { x, y, z } = t.relative(at); return Math.abs(x) < 38 && Math.abs(z) < 38 && Math.abs(y) < 1; });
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
    const drops = { coal: ["coal", 2, 2], copper: ["raw_copper", 2, 2], iron: ["raw_iron", 1, 2], gold: ["raw_gold", 1, 2], redstone: ["redstone", 1, 2], lapis: ["lapis_lazuli", 1, 2], emerald: ["emerald", 1, 2], diamond: ["diamond", 1, 2], amethyst: ["amethyst_shard", 1, 2], nether_gold: ["gold_nugget", 1, 9], nether_quartz: ["quartz", 1, 2], ancient_debris: ["ancient_debris", 1, 2], purest_iron: [`${ID}purest_iron_nugget`, 3, 6] };
    const N = 20;
    for (const [kind, health] of Object.entries(KINDS)) {
        const all = Array.from({ length: N }, (_, i) => t.spawn(`${ID}${kind}_gremlin`, i % 4, 0, Math.floor(i / 4)));
        t.equal(t.health(all[0]), health, `health of ${kind}`);
        await t.wait(1);
        all.forEach((g) => g.kill());
        await t.wait(3);
        const [item, least, most] = drops[kind];
        const n = t.dropped(item.includes(":") ? item : `minecraft:${item}`);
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

test("Looting brings no more nuggets", async (t) => {
    await high(t);
    const player = t.player(0, 0, -2), nugget = `${ID}purest_iron_nugget`, all = () => t.dropped(nugget) + t.carried(player, nugget);
    await t.wait(5);
    for (const level of [0, 3]) {
        const sword = new ItemStack("minecraft:netherite_sword");
        sword.getComponent("minecraft:enchantable").addEnchantments([{ type: new EnchantmentType("sharpness"), level: 5 }, ...(level ? [{ type: new EnchantmentType("looting"), level }] : [])]);
        player.setItem(sword, 0, true);
        const each = [];
        for (let i = 0; i < 30; i++) {
            const g = t.spawn(`${ID}purest_iron_gremlin`, 0, 0, 0), before = all();
            g.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
            g.getComponent("minecraft:health").setCurrentValue(1);
            await t.wait(12);
            t.ok(player.attackEntity(g), `blow ${i} does nothing`);
            await t.until(() => all() > before, 60, `what number ${i} drops, which has ${g.isValid ? t.health(g) : "no"} health`);
            await t.wait(2);
            each.push(all() - before);
        }
        t.log("Looting", level, each.join(" "), "on average", each.reduce((a, b) => a + b) / each.length);
        t.ok(each.every((n) => n >= 3 && n <= 6), `${each.filter((n) => n < 3 || n > 6)} nuggets`);
        t.ok([3, 4, 5, 6].filter((n) => each.includes(n)).length >= 3, "always the same");
    }
}, { ticks: 4000 });

test("they are made of what they came out of", async (t) => {
    await high(t);
    for (const [floor, isDeep] of [["deepslate", true], ["tuff", true], ["stone", false], ["grass_block", false]]) {
        t.fill(-20, -1, -20, 20, -1, 20, `minecraft:${floor}`);
        for (const name of ["iron_gremlin", "amethyst_gremlin", "purest_iron_gremlin", "nether_gold_gremlin", "ore_jock", "nether_ore_jock"]) {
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
    t.fill(-20, -1, -20, 20, -1, 20, "minecraft:deepslate");
    const [player] = t.players;
    player.teleport(t.at(0, 0, 3));
    await t.wait(5);
    for (const name of ["iron_gremlin", "nether_quartz_gremlin", "purest_iron_gremlin", "ore_jock"]) {
        t.hold(player, `${ID}${name}_spawn_egg`);
        await t.wait(10);
        player.useItemOnBlock(t.held(player), t.at(0, -1, 0), Direction.Up, { x: 0.5, y: 1, z: 0.5 });
        await t.wait(3);
        const [one] = t.entities(ID + name);
        t.ok(one, `nothing came out of the egg of ${name}`);
        t.equal(one.getProperty(`${ID}deepslate`), /^(nether|purest)/.test(name) ? undefined : true, `${name} out of an egg`);
        one.remove();
    }
});

test("a light follows them", async (t) => {
    await high(t, 12);
    const g = t.spawn(`${ID}copper_gremlin`, 0, 0, 0);
    await t.wait(10);
    const places = new Set(), lights = new Set();
    // They start to walk at random, so this may take a while
    for (let i = 0; i < 100 || i < 900 && lights.size <= 3; i++) {
        await t.wait(4);
        t.ok(g.isValid, "it is gone");
        t.equal(glows(t), 1, "lights");
        const p = t.relative(g.location);
        places.add(`${Math.floor(p.x)} ${Math.floor(p.z)}`);
        const near = [...t.dimension.getBlocks(new BlockVolume(t.at(-20, 0, -20), t.at(20, 3, 20)), { includeTypes: [GLOW] }).getBlockLocationIterator()][0];
        lights.add(`${near.x} ${near.z}`);
        t.ok(Math.hypot(near.x + 0.5 - g.location.x, near.z + 0.5 - g.location.z) < 3.2, `the light is far behind: ${JSON.stringify(t.relative(near))} ${JSON.stringify(p)}`);
    }
    t.log("places", places.size, "of its light", lights.size, "light", t.dimension.getLightLevel(g.location));
    t.ok(lights.size > 3, "its light stays behind");
    t.ok(lights.size < places.size, "its light moves with every step");
    t.ok(t.dimension.getLightLevel(g.location) >= 2, "it is dark");
    // Two at one place share a light
    g.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    g.teleport(t.at(-5.5, 0, -5.5));
    await t.wait(10);
    const other = t.spawn(`${ID}gold_gremlin`, -6, 0, -6);
    other.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    await t.wait(10);
    t.equal(glows(t), 1, "lights of two");
    other.remove();
    await t.wait(10);
    t.equal(glows(t), 1, "lights after another one left");
    // Nobody sees the light of those who are far away from all players
    const [player] = t.players, place = player.location;
    player.teleport(t.at(0, 50, 0));
    await t.wait(10);
    t.equal(glows(t), 0, "lights that nobody sees");
    player.teleport(place);
    await t.wait(10);
    t.equal(glows(t), 1, "lights when somebody is near again");
    g.kill();
    await t.wait(8);
    t.equal(glows(t), 0, "lights that stayed");
    const jock = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(8);
    t.equal(glows(t), 1, "lights of a jock");
    jock.remove();
    await t.wait(8);
    t.equal(glows(t), 0, "lights of a jock that stayed");
}, { ticks: 4000 });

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
    t.set(6, 1, 0, "minecraft:flowing_water");
    t.set(9, 1, 0, "minecraft:flowing_water");
    t.fill(-16, 0, 8, -10, 0, 12, "minecraft:glass");
    t.fill(-15, 0, 9, -11, 0, 11, "minecraft:air");
    t.set(-13, 0, 10, GLOW);
    t.set(-15, 0, 10, "minecraft:flowing_water");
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
    t.set(15, 0, 0, GLOW);
    t.set(15, 2, 0, "minecraft:sand");
    await t.wait(15);
    t.equal(t.block(15, 0, 0).typeId, "minecraft:sand", "sand that fell into it");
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
    const tag = new ItemStack("minecraft:name_tag", 1);
    tag.nameTag = "Blue";
    const [player] = t.players;
    player.teleport(t.at(0, 3, 0));
    t.hold(player, tag);
    await t.wait(3);
    player.interactWithEntity(g);
    await t.wait(2);
    t.equal(g.nameTag, "Blue", "a name");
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
    t.equal(glows(t), 0, "the old light without anybody near");
    t.players[0].teleport(t.at(0, 20, 0));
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
    const all = [-9, -3, 3, 9].flatMap((x) => [-6, 6].map((z) => t.spawn(`${ID}iron_gremlin`, x, 0, z)));
    await t.wait(30);
    const walk = async () => {
        let far = 0;
        for (let i = 0; i < 15; i++) {
            const before = all.map((g) => g.location);
            await t.wait(4);
            all.forEach((g, n) => { far += Math.hypot(g.location.x - before[n].x, g.location.z - before[n].z); });
        }
        return far / all.length;
    };
    const walked = await walk();
    for (const g of all) g.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: t.players[0] });
    const fled = await walk();
    t.log("walked", walked, "fled", fled, "left", all.filter((g) => g.isValid).length, "health", t.health(all[0]));
    t.ok(fled > 5 && fled > walked * 2, `they do not flee: ${fled}`);
});

test("lava and fire only hurt those of the Overworld", async (t) => {
    await high(t);
    t.fill(-3, -1, -3, 3, 1, 3, "minecraft:stone");
    t.fill(-2, 0, -2, 2, 0, 2, "minecraft:lava");
    t.fill(-2, 1, -2, 2, 1, 2, "minecraft:air");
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
    const cow = t.spawn("minecraft:cow", 5, 0, 5, { initialPersistence: true });
    const all = {
        wild: t.spawn(`${ID}coal_gremlin`, 0, 0, 0, wild), wild2: t.spawn(`${ID}emerald_gremlin`, 2, 0, 0, wild), named: t.spawn(`${ID}coal_gremlin`, 4, 0, 0, wild), leashed: t.spawn(`${ID}coal_gremlin`, 5, 0, 4, wild),
        released: t.spawn(`${ID}coal_gremlin`, 8, 0, 0, wild), purest: t.spawn(`${ID}purest_iron_gremlin`, 2, 0, 3, wild), purestNamed: t.spawn(`${ID}purest_iron_gremlin`, -3, 0, 3, wild),
        purestLeashed: t.spawn(`${ID}purest_iron_gremlin`, 6, 0, 6, wild), jock: t.spawn(`${ID}ore_jock`, -6, 0, 0, wild), namedJock: t.spawn(`${ID}ore_jock`, -9, 0, 0, wild),
    };
    const tag = new ItemStack("minecraft:name_tag", 1);
    for (const [one, name] of /** @type {[any, string][]} */ ([[all.named, "Kohle"], [all.purestNamed, "Silver"], [all.namedJock, "Rocky"]])) {
        player.teleport({ ...one.location, z: one.location.z + 2 });
        tag.nameTag = name;
        t.hold(player, tag);
        await t.wait(3);
        player.lookAtEntity(one);
        player.interactWithEntity(one);
        await t.wait(3);
        t.equal(one.nameTag, name, "the name");
    }
    all.leashed.getComponent("minecraft:leashable").leashTo(cow);
    all.released.getComponent("minecraft:leashable").leashTo(cow);
    all.purestLeashed.getComponent("minecraft:leashable").leashTo(cow);
    await t.wait(10);
    t.ok(all.leashed.getComponent("minecraft:leashable").isLeashed, "it can't be leashed");
    t.ok(!all.jock.getComponent("minecraft:leashable"), "a jock can be leashed");
    all.released.getComponent("minecraft:leashable").unleash();
    await t.wait(20);
    t.log("near", Object.entries(all).filter(([, e]) => e.isValid).map(([n]) => n));
    player.teleport(t.at(0, 20, 300));
    await t.wait(100);
    t.log("is loaded", t.dimension.isChunkLoaded(t.at(0, 0, 0)), "cow", cow.isValid, "leashed", all.leashed.isValid && all.leashed.getComponent("minecraft:leashable").isLeashed);
    const left = Object.entries(all).filter(([, e]) => e.isValid).map(([n]) => n).sort().join(" ");
    t.log("left", left);
    t.equal(left, "leashed named namedJock purestLeashed purestNamed", "who stays");
}, { ticks: 900 });

test("sculk does not hear them and wardens leave them alone", async (t) => {
    await high(t);
    // In a cage beside the sensor, because anybody who steps right onto it sets it off
    t.fill(2, 0, -1, 4, 2, 1, "minecraft:glass");
    t.fill(3, 0, 0, 3, 2, 0, "minecraft:air");
    const heard = async (type, x) => {
        t.set(0, 0, 0, "minecraft:sculk_sensor");
        await t.wait(10);
        const e = t.spawn(type, x, 0, 0);
        let times = 0;
        for (let i = 0; i < 40; i++) {
            if (i % 8 === 0) e.applyImpulse({ x: 0, y: 0.4, z: 0 });
            await t.wait(2);
            if (t.block(0, 0, 0).permutation.getState("sculk_sensor_phase") !== 0) times++;
        }
        e.remove();
        t.set(0, 0, 0, "minecraft:air");
        return times;
    };
    const gremlin = await heard(`${ID}copper_gremlin`, 3) + await heard(`${ID}copper_gremlin`, 3);
    const pig = await heard("minecraft:pig", 3);
    t.log("gremlin", gremlin, "pig", pig, "gremlin on the sensor", await heard(`${ID}copper_gremlin`, 0));
    t.ok(pig > 0, "the sensor hears nobody");
    t.fill(-5, 0, -5, 5, 2, 5, "minecraft:glass");
    t.fill(-4, 0, -4, 4, 2, 4, "minecraft:air");
    t.fill(-5, 3, -5, 5, 3, 5, "minecraft:glass");
    const warden = t.spawn("minecraft:warden", 2, 0, 2);
    const g = t.spawn(`${ID}iron_gremlin`, -2, 0, -2);
    const bounce = async (one, rounds) => {
        for (let i = 0; i < rounds && one.isValid; i++) {
            one.applyImpulse({ x: 0, y: 0.35, z: 0 });
            await t.wait(20);
        }
    };
    await bounce(g, 20);
    t.ok(g.isValid && t.health(g) === 10, "the warden attacked a gremlin");
    const pigNear = t.spawn("minecraft:pig", -2, 0, 0);
    await bounce(pigNear, 25);
    t.log("pig", pigNear.isValid && t.health(pigNear), "warden", warden.isValid && t.relative(warden.location), "gremlin", g.isValid && t.health(g));
    t.ok(!pigNear.isValid || t.health(pigNear) < 10, "the warden attacks nobody at all");
    t.ok(g.isValid, "the warden killed a gremlin later");
    t.equal(gremlin, 0, "times that sculk heard it");
}, { ticks: 1600 });

test("every weapon hits them", async (t) => {
    await high(t);
    const player = t.player(0, 0, -6);
    await t.wait(10);
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource: { cause, damagingEntity } }) => hurt.push({ who: hurtEntity.id, damage, cause, by: damagingEntity?.id }));
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    /** @type {any[]} */
    let hurt = [];
    /** Somebody who stays there, and what happens to them. */
    const fresh = async (x = 0, z = 0) => {
        gremlins(t).forEach((g) => g.remove());
        const g = t.spawn(`${ID}ancient_debris_gremlin`, x, 0, z);
        g.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
        await t.wait(5);
        hurt = [];
        return g;
    };
    /** Aims and uses what the player holds. */
    const use = async (g, ticks = 1) => {
        player.lookAtLocation(g.getAABB().center);
        await t.wait(4);
        player.useItemInSlot(0);
        await t.wait(ticks);
        player.stopUsingItem();
    };
    const hold = async (type) => {
        player.setItem(new ItemStack(ID + type, 1), 0, true);
        await t.wait(3);
    };
    const hammer = async () => {
        system.sendScriptEvent(`${ID}hammer_give`, JSON.stringify({ player: player.name, slot: 0, charge: 3, damage: 0 }));
        await t.wait(4);
    };
    const wounds = (g) => hurt.filter((one) => one.who === g.id);
    /** Waits until one is hurt, and says how. */
    const wound = async (g, what) => {
        await t.until(() => wounds(g).length, 50, `${what} hits a gremlin`);
        const [first] = wounds(g);
        t.log(what, first);
        t.equal(first.by, player.id, `whose attack ${what} is`);
        return first;
    };

    let g = await fresh();
    await hold("graze_ball");
    await use(g);
    t.near((await wound(g, "a graze ball")).damage, 4, 0.01, "damage of a graze ball");
    g = await fresh();
    await hold("wave_ball");
    await use(g);
    t.equal((await wound(g, "a wave ball")).cause, EntityDamageCause.projectile, "what a wave ball does");
    await t.wait(15);
    g = await fresh(4, 0);
    const other = t.spawn("minecraft:cow", 0, 0, 0);
    // So that the ball doesn't fly past it
    other.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    await t.wait(3);
    await hold("wave_ball");
    await use(other);
    t.near((await wound(g, "the splash of a wave ball")).damage, 4, 0.01, "damage of the splash");
    other.remove();
    await t.wait(15);
    g = await fresh(3, 2);
    await hold("shulker_bullet");
    await use(g);
    await t.wait(4);
    // It has to turn.
    g.teleport(t.at(0.5, 0, 2.5));
    await wound(g, "a shulker bullet");
    t.ok((g.getEffect("levitation")?.duration ?? 0) > 150, "it floats");

    g = await fresh();
    await hammer();
    await use(g);
    await wound(g, "the hammer");
    await t.until(() => t.entities(`${ID}thors_hammer`).length === 0, 100, "the hammer comes back");
    await t.wait(40);
    g = await fresh();
    await hammer();
    await use(g, 42);
    await wound(g, "a lightning bolt");
    await t.wait(40);
    g = await fresh(2, -6);
    await hammer();
    player.teleport(t.at(0.5, 2.2, -5.5));
    await t.wait(3);
    player.isSneaking = true;
    t.near((await wound(g, "a ground slam")).damage, 10, 0.01, "damage of a slam");
    player.isSneaking = false;
    await t.wait(40);

    g = await fresh(2, -6);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    t.set(-2, 0, -6, `${ID}tesla_coil`, { [`${ID}lit`]: true });
    await t.wait(3);
    player.lookAtBlock(t.at(-2, 0, -6));
    await t.wait(2);
    for (let i = 0; i < 20 && !t.held(player).getRawLore().length; i++) {
        player.useItemInSlotOnBlock(0, t.at(-2, 0, -6), Direction.Up);
        await t.wait(1);
    }
    player.stopUsingItem();
    t.ok(t.held(player).getRawLore().length, "the sword is charged");
    g.removeEffect("slowness");
    for (let i = 0; i < 20 && !wounds(g).length; i++) {
        player.lookAtEntity(g);
        await t.wait(1);
        player.attackEntity(g);
    }
    await t.wait(2);
    await wound(g, "a charged sword");
    t.ok((g.getEffect("slowness")?.amplifier ?? 0) >= 200, "it is stunned");
    t.set(-2, 0, -6, "minecraft:air");

    // Those of the Nether don't burn.
    gremlins(t).forEach((one) => one.remove());
    g = t.spawn(`${ID}iron_gremlin`, 5, 0, 5);
    t.set(5, 0, 5, `${ID}fading_soul_fire`);
    await t.until(() => wounds(g).length, 60, "soul fire burns a gremlin");
}, { ticks: 1600 });

// How jocks fight

test("a jock smashes with 6 damage and pushes", async (t) => {
    await high(t);
    world.setDifficulty(Difficulty.Normal);
    const j = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(5);
    for (const [damage, expected] of [[10, 10 * (1 - 0.8 / 25)], [2, 2 * (1 - 3 / 25)]]) {
        const before = t.health(j);
        j.applyDamage(damage, { cause: EntityDamageCause.entityExplosion });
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
    const victimPlayer = t.player(0, 0, 4);
    const pusher = t.spawn(`${ID}ore_jock`, 0, 0, 2);
    await t.until(() => t.health(victimPlayer) < 20, 200, "no hit");
    pusher.remove();
    const from = t.relative(victimPlayer.location);
    const way = [];
    for (let i = 0; i < 25; i++) {
        const p = t.relative(victimPlayer.location);
        way.push([+(p.z - from.z).toFixed(2), +p.y.toFixed(2)]);
        await t.wait(1);
    }
    t.log("flight", way);
    t.ok(way.at(-1)[0] > 1.4 && Math.max(...way.map(([, y]) => y)) > 1, "a player does not fly");
    victimPlayer.disconnect();
    const golem = t.spawn("minecraft:iron_golem", 4, 0, 0);
    const victim = t.spawn(`${ID}ore_jock`, 0, 0, 0);
    await t.wait(160);
    t.log("golem", t.health(golem), "jock", t.health(victim));
    t.ok(t.health(victim) < 120, "golems leave it alone");
    // It would kill the jock right now, and somebody who dies still counts as being there for a while
    golem.remove();
    world.setDifficulty(Difficulty.Peaceful);
    const g = t.spawn(`${ID}coal_gremlin`, 10, 0, 0);
    await t.wait(25);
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
    await t.wait(2);
    t.equal(world.getEntity(made[0].id).getProperty(`${ID}deepslate`), true, "it is of deepslate");
}, { ticks: 4000, alone: true });

test("they come by themselves", async (t) => {
    await cave(t);
    const rule = (on) => t.dimension.runCommand(`gamerule domobspawning ${on}`);
    t.cleanup.push(() => rule(false));
    await t.wait(450);
    t.equal(gremlins(t).length, 0, "gremlins that come although mobs should not");
    rule(true);
    const ticks = await t.until(() => gremlins(t).length >= 3, 1500, "three gremlins");
    rule(false);
    t.log("ticks for three", ticks, gremlins(t).map((g) => g.typeId.slice(16)).join(" "));
}, { ticks: 2600, alone: true });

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
    t.equal(await share("amethyst", { y: 20 }) + await share("emerald", { y: 20 }) + await share("nether_gold", { y: 20 }) + await share("purest_iron", { y: 20 }) + await share("purest_iron", { y: 20, homes: ["mineshaft", "mountain"] }), 0, "others in caves");
    await check("copper", 0.7, { y: -60, homes: ["trial_chambers"] });
    await check("diamond", 0.12 + 0.88 * 40 / 3530, { y: -60, homes: ["ancient_city"] });
    await check("iron", 0.7 + 0.3 * 2730 / 6560, { y: 15, homes: ["mineshaft"] });
    await check("gold", 0.6 + 0.4 * 400 / 6564, { y: 15, homes: ["mesa"] });
    await check("iron", 0.7 + 0.3 * 0.4 * 2730 / 6564, { y: 15, homes: ["mineshaft", "mesa"] });
    await check("emerald", 0.05, { y: 15, homes: ["mountain"] });
    for (const y of [-60, 15, 80]) await check("purest_iron", 0.1, { y, homes: ["ferrite_cave", "mountain"] });
    await check("emerald", 0.9 * 0.05, { y: 15, homes: ["ferrite_cave", "mountain"] });
    await check("iron", 0.9 * 0.95 * 2730 / 6564, { y: 15, homes: ["ferrite_cave", "mountain"] });
    await check("iron", 0.9 * (0.7 + 0.3 * 2730 / 6564), { y: 15, homes: ["ferrite_cave", "mineshaft"] });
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
    // Each is made of what it stands on. A property that was changed has its new value one tick later.
    const ground = (e) => t.dimension.getBlock({ ...e.location, y: e.location.y - 0.5 })?.typeId;
    const wrongOnes = (made) => made.map((m) => world.getEntity(m.id)).filter((e) => e.getProperty(`${ID}deepslate`) !== ["minecraft:deepslate", "minecraft:tuff"].includes(ground(e)))
        .map((e) => `${e.typeId} ${JSON.stringify(t.relative(e.location))} on ${ground(e)}`);
    await t.wait(2);
    const wrong = wrongOnes(first.made);
    for (let i = 0; i < 25; i++) {
        removeAll(t);
        const { made } = await ask(t, "near", { at: center, times: 8 });
        await t.wait(2);
        wrong.push(...wrongOnes(made));
    }
    t.log("after 200 of them, blocks of the floor that are not deepslate", foreign(t));
    t.equal(wrong.join(), "", "made of something else");
    removeAll(t);
    first.made = (await ask(t, "near", { at: center, times: 12 })).made;
    t.equal(first.made.length, 8, "how many come again");
    world.getEntity(first.made[0].id).nameTag = "Eins";
    world.getEntity(first.made[1].id).nameTag = "Zwei";
    await t.wait(2);
    t.equal((await ask(t, "near", { at: center, times: 4 })).made.length, 2, "new ones while two are kept");
    removeAll(t);
    // Natural light does not matter
    for (let x = -32; x <= 32; x += 16) for (let z = -32; z <= 32; z += 16) t.set(x, 0, z, "minecraft:glow_lichen", { multi_face_direction_bits: 1 });
    t.set(0, -1, 0, "minecraft:lava");
    await t.wait(10);
    t.ok((await ask(t, "near", { at: center, times: 6 })).made.length >= 3, "nobody beside natural light");
    removeAll(t);
    // Not in front of a player
    const [player] = t.players;
    player.teleport(t.at(25, 0, 0));
    await t.wait(10);
    for (let i = 0; i < 8; i++) {
        const { made } = await ask(t, "near", { at: center });
        for (const { at } of made) t.ok(Math.hypot(at.x - player.location.x, at.z - player.location.z) > 11, "right in front of a player");
        removeAll(t);
    }
    for (let x = -36; x <= 36; x += 18) for (let z = -36; z <= 36; z += 18) t.set(x, 0, z, "minecraft:torch", { torch_facing_direction: "top" });
    await t.wait(10);
    t.equal(inCave(t, (await ask(t, "near", { at: center, times: 3 })).made).length, 0, "beside torches");
}, { ticks: 2500 });

test("purest iron ones are some of the eight, and nobody finds them in rooms of ferrite or cobblestone", async (t) => {
    await cave(t);
    const center = t.at(0, 0, 0), floor = (type) => { for (const x of [-38, 0]) for (const z of [-38, 0]) t.fill(x, -1, z, x + 38, -1, z + 38, type); };
    for (let i = 0; i < 8; i++) t.spawn(`${ID}purest_iron_gremlin`, i * 2 - 8, 0, 3, { initialPersistence: false });
    await t.wait(2);
    t.equal((await ask(t, "near", { at: center, times: 4 })).made.length, 0, "a ninth one");
    removeAll(t);
    for (const [type, isGround] of [[`${ID}ferrite`, true], [`${ID}iron_ferrite`, false], [`${ID}thermite`, false], ["minecraft:cobblestone", false], ["minecraft:mossy_cobblestone", false], ["minecraft:cobbled_deepslate", false], ["minecraft:pale_moss_block", false]]) {
        floor(type);
        await t.wait(4);
        const counts = {};
        for (let i = 0; i < (isGround ? 30 : 2); i++) {
            const made = inCave(t, (await ask(t, "near", { at: center, times: 8 })).made);
            for (const { type: kind } of made) counts[kind.slice(16)] = (counts[kind.slice(16)] ?? 0) + 1;
            removeAll(t);
        }
        t.log("on", type, counts);
        t.equal(Object.keys(counts).length > 0, isGround, `whether anybody comes onto ${type}`);
        t.equal(counts.purest_iron_gremlin, undefined, "purest iron ones in a room that somebody built");
    }
}, { ticks: 3000 });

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
    const [player] = t.players;
    player.teleport(t.at(0, 0, -3));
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

test("rock above makes a cave, but no roof that somebody built", async (t) => {
    await high(t);
    for (const [roof, isCave] of [["air", false], ["oak_planks", false], ["stone", true]]) {
        t.fill(-20, 4, -20, 20, 4, 20, `minecraft:${roof}`);
        await t.wait(30);
        const { made } = await ask(t, "near", { at: t.at(0, 1, 0), times: 25 });
        t.log(roof, made.length, "sky", t.dimension.getSkyLightLevel(t.at(18, 0, 0)), made.map((m) => t.relative(m.at).y));
        t.ok(isCave ? made.length > 0 && made.every((m) => t.relative(m.at).y === 0) : made.length === 0, `${made.length} below ${roof}`);
        removeAll(t);
    }
    // A dark house is no mineshaft
    for (const [roof, isMineshaft] of [["oak_planks", false], ["stone", true]]) {
        t.fill(-20, 4, -20, 20, 4, 20, `minecraft:${roof}`);
        t.fill(-20, -1, -20, 20, -1, 20, "minecraft:oak_planks");
        for (let x = -18; x <= 18; x += 4) for (let z = -18; z <= 18; z += 4) t.set(x, 0, z, "minecraft:oak_fence");
        await t.wait(10);
        const { made } = await ask(t, "structure", { at: t.at(0, 1, 0), times: 25 });
        t.log("fences below", roof, made.length);
        t.ok(isMineshaft === made.length > 0, `${made.length} between fences below ${roof}`);
        removeAll(t);
    }
}, { ticks: 1200 });

test("nothing goes wrong at the edges of the world", async (t) => {
    for (const at of [t.at(0, 0, 0), { ...t.at(0, 0, 0), y: -64 }, { ...t.at(0, 0, 0), y: 318 }, { ...t.at(0, 0, 0), y: 400 }, { ...t.at(0, 0, 0), y: -100 }, t.at(50, 40, 0), t.at(0, 60, 2000)]) {
        for (const what of ["all", "jock", "structure", "crowd", "top", "geode"]) await ask(t, what, { at, times: 2 });
    }
    removeAll(t);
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
    // The box that it looks at is a little bigger than the cave
    const outside = (await ask(t, "structure", { at: center, times: 2 })).made.map((m) => t.relative(m.at));
    t.ok(outside.every((p) => Math.max(Math.abs(p.x), Math.abs(p.z)) > 38), `no structure here: ${JSON.stringify(outside)}`);
    removeAll(t);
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
            const { made: big } = await ask(t, "jock", { at: { x, y, z } });
            const { made, time } = await ask(t, "near", { at: { x, y, z }, times: 9 });
            for (const m of made) counts[m.type.slice(16)] = (counts[m.type.slice(16)] ?? 0) + 1;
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
    await high(t);
    for (const [biome, what, kind, most] of [["jagged_peaks", "crowd", "coal_gremlin", 10], ["mesa", "top", "gold_gremlin", 3]]) {
        const near = d.calculateClosestBiomeFromSeed({ x: 0, y: 100, z: 0 }, `minecraft:${biome}`, { boundingSize: { x: 6400, y: 400, z: 6400 } });
        await visit(t, near.x, near.z, async () => {
            const top = d.getTopmostBlock(near);
            const at = { x: near.x, y: top.y + 1, z: near.z };
            t.log(biome, at, top.typeId, "sky", d.getSkyLightLevel(at));
            t.players[0].teleport({ ...at, y: at.y + 3 });
            await t.wait(20);
            const { made, time } = await ask(t, what, { at, times: 30 });
            t.log(biome, made.length, "in", time, made.map((m) => `${m.type.slice(16, -8)} ${m.at.y} on ${d.getBlock({ ...m.at, y: m.at.y - 0.5 }).typeId.slice(10)}`).join(", "));
            t.ok(made.length > 0 && made.length <= most, `${made.length} on ${biome}`);
            t.ok(made.every((m) => m.type === ID + kind || m.type === `${ID}emerald_gremlin`), "others on top");
            if (biome === "jagged_peaks") t.ok(made.every((m) => m.at.y >= 100), "too far down");
            t.equal((await ask(t, what === "top" ? "crowd" : "top", { at, times: 3 })).made.length, 0, "the other way");
            const { made: below } = await ask(t, "near", { at: { ...at, y: 20 }, times: 8 });
            const { time: all } = await ask(t, "all", { at: { ...at, y: 20 }, times: 20 });
            t.log("20 times everything takes", all);
            t.log("below", below.map((m) => `${m.type.slice(16, -8)} ${m.at.y}`).join(", "));
            d.getEntities({ families: ["shining"], location: at, maxDistance: 100 }).forEach((e) => e.remove());
        });
    }
}, { ticks: 8000 });

// Real places

const LIGHTS = ["torch", "soul_torch", "lantern", "soul_lantern", "redstone_torch", "redstone_lamp", "lit_redstone_lamp", "candle", "white_candle", "red_candle", "copper_bulb", "waxed_copper_bulb", "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb", "glowstone", "shroomlight", "campfire", "end_rod", "sea_lantern", "ender_chest", "enchanting_table"];

/** Whether the add-on finds a structure, and its favorite kind is there. The game itself says which structure is where. */
async function checkStructure(t, name, kind, at) {
    const d = t.dimension;
    const made = [];
    let time = 0;
    // No more than eight come at a time, which is too few to say how many are inside
    for (let i = 0; i < 10 && made.length < 40; i++) {
        const round = await ask(t, "structure", { at, times: 40 });
        made.push(...round.made);
        time += round.time;
        d.getEntities({ families: ["shining"], location: at, maxDistance: 100 }).forEach((e) => e.remove());
    }
    const counts = {};
    let right = 0;
    for (const m of made) {
        counts[m.type.slice(16)] = (counts[m.type.slice(16)] ?? 0) + 1;
        if (d.getGeneratedStructures(m.at).some((s) => s.replace("minecraft:", "").startsWith(name))) right++;
    }
    const box = new BlockVolume({ x: at.x - 40, y: at.y - 20, z: at.z - 40 }, { x: at.x + 40, y: at.y + 20, z: at.z + 40 });
    const lights = [...d.getBlocks(box, { includeTypes: LIGHTS.map((l) => `minecraft:${l}`) }, true).getBlockLocationIterator()];
    let wrong = 0;
    for (let i = 0; i < 20 && lights.length; i++) {
        const light = lights[Math.floor(Math.random() * lights.length)];
        if ((await ask(t, "light", { at: light })).isLight) wrong++;
    }
    t.log(name, at, "made", made.length, "inside", right, counts, "time", time, "lights", lights.length, "that count", wrong, "on", [...new Set(made.map((m) => d.getBlock({ ...m.at, y: m.at.y - 0.5 })?.typeId.slice(10)))].join(" "));
    t.ok(made.length >= 40, `only ${made.length} in ${name}`);
    // The others are right beside it, because the add-on only knows the blocks that it is built of
    t.ok(right >= made.length * 0.7, `${made.length - right} of ${made.length} are not in ${name}`);
    t.ok(!kind || (counts[kind] ?? 0) >= made.length * 0.4, `too few of ${kind}`);
    t.equal(wrong, 0, "lights that belong to the structure but count");
}

test("real structures of the Overworld", async (t) => {
    await visit(t, -420, -282, () => checkStructure(t, "trial_chambers", "copper_gremlin", { x: -420, y: -30, z: -282 }));
    await visit(t, 1427, 1753, () => checkStructure(t, "mineshaft", "iron_gremlin", { x: 1427, y: -8, z: 1753 }));
}, { ticks: 6000 });

test("real structures of the Nether", async (t) => {
    await visit(t, 55, -591, () => checkStructure(t, "fortress", "", { x: 55, y: 64, z: -591 }));
    await visit(t, -249, -154, () => checkStructure(t, "bastion", "", { x: -249, y: 45, z: -154 }));
}, { ticks: 6000, dimension: "nether" });

test("a real ancient city", async (t) => {
    const d = t.dimension;
    await visit(t, 40, 552, async () => {
        const box = new BlockVolume({ x: 0, y: -64, z: 512 }, { x: 80, y: 0, z: 592 });
        const places = [...d.getBlocks(box, { includeTypes: ["minecraft:deepslate_tiles"] }, true).getBlockLocationIterator()];
        t.ok(places.length > 50, `this is no city: ${places.length}`);
        const { x, y, z } = places[Math.floor(places.length / 2)];
        t.log(places.length, d.getGeneratedStructures({ x, y, z }), d.getBiome({ x, y, z }).id);
        await checkStructure(t, "ancient_city", "", { x, y: y + 2, z });
    });
}, { ticks: 6000 });

test("every block that shines is known", async (t) => {
    const d = t.dimension;
    t.origin.y = SKY;
    const types = BlockTypes.getAll().map((b) => b.id).filter((id) => !id.startsWith("quality"));
    const glowing = [];
    const spots = [];
    for (let x = -33; x <= 33; x += 4) for (let z = -33; z <= 33; z += 3) spots.push([x, z]);
    // The roof is two blocks high, because the upper half of a flower that is so high takes the place of one.
    const solid = (type) => { for (const x of [-35, 1]) for (const z of [-35, 1]) t.fill(x, -1, z, x + 35, 2, z + 35, type); };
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
    const { types: unknown } = await ask(t, "unknown", { types: glowing.filter(([, n, is]) => is && n >= 4).map(([id]) => id) });
    const nature = ["lit_deepslate_redstone_ore", "lit_redstone_ore", "fire", "soul_fire", "end_portal", "end_gateway", "glowingobsidian"];
    t.equal(unknown.map((id) => id.slice(10)).filter((id) => !nature.includes(id)).join(" "), "", "lights that the add-on does not know");
}, { ticks: 1500 });

for (const part of [1, 2, 3]) test(`TEMPORARY splash again and again ${part}`, async (t) => {
    await high(t);
    const player = t.player(0, 0, -6);
    await t.wait(10);
    let hurt = [];
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource: { cause } }) => hurt.push([hurtEntity.typeId.slice(-10), hurtEntity.id, damage, cause]));
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    let bad = 0;
    for (let i = 0; i < 60; i++) {
        gremlins(t).forEach((g) => g.remove());
        player.getComponent("minecraft:health").resetToMaxValue();
        const g = t.spawn(`${ID}ancient_debris_gremlin`, 4, 0, 0);
        g.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
        await t.wait(5);
        hurt = [];
        const other = t.spawn("minecraft:cow", 0, 0, 0);
        other.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
        await t.wait(3);
        player.setItem(new ItemStack(`${ID}wave_ball`, 1), 0, true);
        await t.wait(3);
        player.lookAtLocation(other.getAABB().center);
        await t.wait(4);
        const answer = player.useItemInSlot(0);
        const way = [];
        for (let n = 0; n < 50; n++) {
            await t.wait(1);
            if (n === 0) player.stopUsingItem();
            for (const ball of t.entities(`${ID}wave_ball`)) { const { x, y, z } = t.relative(ball.location); way.push([x, y, z].map((v) => +v.toFixed(2)).join("/")); }
            if (hurt.some(([, id]) => id === g.id)) break;
        }
        if (!hurt.some(([, id]) => id === g.id)) {
            bad++;
            t.log("MISSED", i, { answer, way, hurt, cow: other.isValid && { at: t.relative(other.location), box: other.getAABB(), health: t.health(other) }, gremlin: g.isValid && { at: t.relative(g.location), health: t.health(g) }, player: t.relative(player.location), health: t.health(player), turn: player.getRotation(), held: player.getComponent("minecraft:inventory").container.getItem(0)?.typeId });
        }
        if (other.isValid) other.remove();
        await t.wait(15);
    }
    t.log("MISSED altogether", bad);
}, { ticks: 9000 });
