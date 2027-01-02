import { EnchantmentType, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const GRAZE = "quality_of_life:graze", WAVE = "quality_of_life:wave", GRAZE_BALL = "quality_of_life:graze_ball", WAVE_BALL = "quality_of_life:wave_ball", QUAKE = "quality_of_life:earthquake";
const STUCK = { amplifier: 250, showParticles: false };
const short = (v) => [v.x, v.y, v.z].map((n) => Math.round(n * 100) / 100);
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

/** Somebody who stays where they are. */
function still(t, type, x, y, z) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, STUCK);
    return mob;
}

/** Mobs like these vanish when no player is near. This one only watches. */
const watcher = (t) => t.player(20, 0, 20, { mode: "Creative" });

/** Writes down everybody who is hurt on the land of this test. */
function hurts(t) {
    const list = [];
    const listener = world.afterEvents.entityHurt.subscribe((e) => {
        if (e.hurtEntity.isValid && flat(e.hurtEntity.location, t.at(0, 0, 0)) < 60) list.push({ who: e.hurtEntity.id, type: e.hurtEntity.typeId, damage: Math.round(e.damage * 100) / 100, cause: e.damageSource.cause, by: e.damageSource.damagingEntity?.typeId, tick: system.currentTick });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    return list;
}

/** The cells of ground that an earthquake shows, as "x,z" with their height in half blocks. */
function shown(quake) {
    const cells = {};
    let i = 0;
    for (let x = -5; x <= 5; x++) for (let z = -5; z <= 5; z++) {
        if (Math.hypot(Math.max(Math.abs(x) - 0.5, 0), Math.max(Math.abs(z) - 0.5, 0)) > 5.5) continue;
        const height = Math.floor(quake.getProperty(`quality_of_life:ground${Math.floor(i / 5)}`) / 22 ** (i % 5)) % 22;
        if (height) cells[`${x},${z}`] = height - 11;
        i++;
    }
    return cells;
}

/** Throws an item. Simulated players look straight ahead again soon, so this turns them at the last moment. */
async function toss(t, player, type, pitch, yaw = 0, amount = 8) {
    player.setItem(new ItemStack(type, amount), 0, true);
    await t.wait(3);
    player.setRotation({ x: pitch, y: yaw });
    player.useItemInSlot(0);
    await t.wait(1);
}

// --- Grazes ---

test("a graze crouches, leaps and lets the ground shake", async (t) => {
    const player = t.player(0, 0, 7);
    await t.wait(20);
    const list = hurts(t);
    const graze = t.spawn(GRAZE, 0, 0, 0);
    t.equal(graze.getProperty("quality_of_life:pale"), false, "green outside of pale gardens");
    await t.until(() => graze.getProperty("quality_of_life:stance") === "crouch", 120, "it crouches");
    const crouched = system.currentTick, from = graze.location;
    t.near(graze.getComponent("minecraft:movement").currentValue, 0, 0.001, "it stands still");
    await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 40, "it leaps");
    t.near(system.currentTick - crouched, 14, 2, "time of crouching");
    let highest = 0;
    await t.until(() => {
        highest = Math.max(highest, graze.location.y - from.y);
        return graze.getProperty("quality_of_life:stance") === "stand";
    }, 80, "it lands");
    t.near(highest, 3.9, 0.4, "height of the jump");
    t.near(flat(graze.location, player.location), 1.3, 0.8, "it lands right before its enemy");
    t.near(graze.getComponent("minecraft:movement").currentValue, 0.27, 0.001, "it can walk again");
    t.equal(t.health(graze), 30, "falling does it no harm");
    const quakes = t.entities(QUAKE);
    t.ok(quakes.length >= 1, "the ground moves");
    const grass = quakes.find((quake) => quake.getProperty("quality_of_life:look") === 0);
    t.ok(grass && grass.getProperty("quality_of_life:ready") && !grass.getProperty("quality_of_life:small"), "grass is thrown up");
    t.log("quake", quakes.length, [0, 5, 10, 21].map((i) => grass.getProperty(`quality_of_life:ground${i}`)), ["x", "z", "red", "green", "blue"].map((n) => grass.getProperty(`quality_of_life:${n}`)));
    await t.until(() => list.length, 20, "the player is hurt");
    t.equal(list[0].by, GRAZE, "whose attack it is");
    await t.until(() => player.location.y > t.at(0, 1, 0).y, 15, "the player is thrown up");
    await t.wait(25);
    t.equal(list.filter((hurt) => hurt.who === player.id).length, 1, "only once for each quake");
    t.log("damage", list);
    await t.wait(20);
    t.equal(t.entities(QUAKE).length, 0, "nothing of it is left");
});

test("a graze comes closer first", async (t) => {
    const player = t.player(0, 0, 20);
    await t.wait(10);
    const graze = t.spawn(GRAZE, 0, 0, 0);
    await t.until(() => flat(graze.location, player.location) <= 9.5, 200, "it comes closer");
    await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 60, "it leaps");
    await t.until(() => graze.getProperty("quality_of_life:stance") === "stand", 80, "it lands");
    // And again after a rest
    const landed = system.currentTick;
    await t.until(() => graze.getProperty("quality_of_life:stance") === "crouch", 120, "it leaps again");
    t.ok(system.currentTick - landed >= 34, `it rests for ${system.currentTick - landed} ticks`);
});

test("a graze leaves creative players alone, and fights back", async (t) => {
    t.player(0, 0, 5, { mode: "Creative" });
    const graze = t.spawn(GRAZE, 0, 0, 0);
    await t.wait(80);
    t.equal(graze.getProperty("quality_of_life:stance"), "stand", "nobody to fight with");
    const zombie = still(t, "minecraft:husk", -6, 0, 0);
    const friend = still(t, "minecraft:husk", -6, 0, 2);
    graze.applyDamage(1, { cause: "entityAttack", damagingEntity: zombie });
    await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 100, "it leaps at whoever hurt it");
    await t.until(() => t.health(zombie) < 20, 80, "the zombie is hurt");
    await t.wait(25);
    t.equal(t.health(friend), 20, "no other monster is hurt");
});

test("the ground shakes in a ring", async (t) => {
    watcher(t);
    const graze = t.spawn(GRAZE, 0, 0, 0);
    // A wall, and a step
    t.fill(-12, 0, 2, 8, 1, 2, "minecraft:stone");
    t.fill(-5, 0, -5, 0, 0, -3, "minecraft:stone");
    const near = still(t, "minecraft:cow", -1, 0, 0), far = still(t, "minecraft:cow", -4, 0, 0), outside = still(t, "minecraft:cow", -10, 0, 0), behind = still(t, "minecraft:cow", -2, 0, 4), step = still(t, "minecraft:cow", -3, 1, -4), friend = still(t, "minecraft:husk", -2, 0, -2);
    await t.wait(20);
    const list = hurts(t);
    // The second cow has annoyed it.
    graze.applyDamage(1, { cause: "entityAttack", damagingEntity: far });
    await t.until(() => t.entities(QUAKE).length, 200, "the ground moves");
    await t.wait(1);
    const looks = t.entities(QUAKE).map((quake) => [quake.getProperty("quality_of_life:look"), shown(quake), short(t.relative(quake.location))]);
    t.log("ground", looks);
    const grass = looks.find(([look]) => look === 0)?.[1] ?? {};
    t.ok(Object.keys(grass).length > 30 && Object.keys(grass).every((cell) => Number(cell.split(",")[1]) < 2), "nothing behind the wall moves");
    t.ok(looks.some(([, cells]) => Object.values(cells).includes(2)), "the step moves, one block higher");
    await t.until(() => list.some((hurt) => hurt.who === far.id), 20, "the cow is hurt");
    await t.wait(15);
    const ticks = (mob) => list.find((hurt) => hurt.who === mob.id)?.tick;
    t.log("hurt", list.map((hurt) => [hurt.type, hurt.damage, hurt.cause, hurt.tick]), "graze at", short(t.relative(graze.location)));
    t.ok(ticks(near) !== undefined && ticks(step) !== undefined, "everybody around is hurt, also one step higher");
    t.ok(ticks(behind) === undefined, "a wall stops it");
    t.ok(ticks(near) < ticks(step), "those who are further away are hurt later");
    t.ok(ticks(outside) === undefined, "it ends somewhere");
    t.ok(ticks(friend) === undefined, "no other monster is hurt");
    t.near(list.find((hurt) => hurt.who === far.id).damage, 6, 0.01, "damage");
});

test("a graze jumps low below a ceiling", async (t) => {
    t.fill(-4, 3, -4, 4, 3, 10, "minecraft:stone");
    const player = t.player(0, 0, 5);
    await t.wait(10);
    const graze = t.spawn(GRAZE, 0, 0, 0);
    await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 120, "it leaps");
    let highest = 0;
    const from = graze.location.y;
    await t.until(() => {
        highest = Math.max(highest, graze.location.y - from);
        return graze.getProperty("quality_of_life:stance") === "stand";
    }, 60, "it lands");
    t.ok(highest > 0.5 && highest < 1.21, `it jumps ${highest} blocks high`);
    t.near(flat(graze.location, player.location), 1.3, 0.9, "it still gets there");
});

test("what a graze drops", async (t) => {
    for (const mob of [GRAZE, WAVE]) {
        const rod = `${mob}_rod`;
        const counts = [];
        for (let i = 0; i < 12; i++) {
            const before = t.dropped(rod);
            t.dimension.spawnEntity(mob, t.at(0.5, 0, 0.5)).kill();
            await t.wait(3);
            counts.push(t.dropped(rod) - before);
        }
        t.log(rod, counts);
        t.ok(counts.every((n) => n >= 1 && n <= (mob === GRAZE ? 2 : 1)), `${rod}: ${counts}`);
        if (mob === GRAZE) t.ok(counts.includes(1) && counts.includes(2), `one or two: ${counts}`);
    }
    await t.wait(20);
});

test("players can hit them, and Looting brings more rods", async (t) => {
    const player = t.player(0, 0, 0, { mode: "Creative" });
    const sword = new ItemStack("minecraft:netherite_sword");
    sword.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("looting"), level: 3 });
    t.hold(player, sword);
    await t.wait(20);
    for (const [mob, most] of [["minecraft:husk", 0], [GRAZE, 5], [WAVE, 4]]) {
        const counts = [], hits = [];
        for (let i = 0; i < 12; i++) {
            const before = t.dropped(`${mob}_rod`) + t.carried(player, `${mob}_rod`);
            const victim = still(t, mob, 0, 0, 2);
            await t.wait(2);
            const first = player.attackEntity(victim);
            await t.wait(12);
            hits.push([first, victim.isValid && t.health(victim), victim.isValid && short(t.relative(victim.location))]);
            for (let j = 0; j < 8 && victim.isValid && t.health(victim) > 0; j++) {
                victim.teleport(t.at(0.5, 0, 2.5));
                player.lookAtEntity(victim);
                await t.wait(1);
                player.attackEntity(victim);
                await t.wait(11);
            }
            await t.wait(3);
            counts.push(t.dropped(`${mob}_rod`) + t.carried(player, `${mob}_rod`) - before);
            if (victim.isValid) victim.remove();
            if (!most && i === 2) break;
        }
        t.log(mob, counts, hits);
        if (most) t.ok(counts.every((n) => n >= 1 && n <= most) && Math.max(...counts) > 2, `more of them: ${counts}`);
    }
}, { ticks: 2400 });

test("a graze survives falling, and jumps in shallow water", async (t) => {
    const player = t.player(0, 0, 6);
    await t.wait(10);
    t.fill(-6, 0, -6, 6, 0, 12, "minecraft:water");
    const graze = t.spawn(GRAZE, 0, 14, 0);
    await t.until(() => graze.location.y < t.at(0, 2, 0).y, 80, "it falls");
    await t.until(() => t.entities(QUAKE).length, 200, "it jumps");
    t.equal(t.health(graze), 30, "its health");
    await t.until(() => t.health(player) < 20, 30, "the player is hurt");
});

// --- Graze balls ---

test("a graze ball cracks the ground and shakes it a little", async (t) => {
    t.fill(-4, 0, 1, 4, 0, 9, "minecraft:short_grass");
    const player = t.player(0, 0, 0);
    await t.wait(10);
    // No monsters, because some of those wear armor.
    const cow = still(t, "minecraft:cow", 0, 0, 5), far = still(t, "minecraft:cow", 0, 0, 10);
    const list = hurts(t);
    const grass = () => t.count(-4, -1, 1, 4, -1, 9, "minecraft:dirt"), plants = () => t.count(-4, 0, 1, 4, 0, 9, "minecraft:short_grass");
    const before = plants();
    await toss(t, player, GRAZE_BALL, 20);
    t.equal(t.held(player).amount, 7, "it is used up");
    await t.until(() => t.entities(QUAKE).length, 40, "the ground moves");
    t.ok(t.entities(QUAKE).every((quake) => quake.getProperty("quality_of_life:small")), "a small one");
    t.log("quake at", short(t.relative(t.entities(QUAKE)[0].location)));
    await t.until(() => list.length, 20, "the cow is hurt");
    t.equal(list[0].who, cow.id, "who is hurt");
    t.near(list[0].damage, 4, 0.01, "damage");
    await t.wait(20);
    t.equal(t.health(far), 10, "only close to it");
    t.equal(t.health(player), 20, "not the one who threw it");
    for (let i = 0; i < 5; i++) await toss(t, player, GRAZE_BALL, 30), await t.wait(20);
    t.log("cracks", grass(), "plants gone", before - plants());
    t.ok(grass() > 0, "the grass cracks");
    t.ok(before - plants() > 0, "plants are shaken off");
});

test("a graze ball leaves everything alone in adventure mode", async (t) => {
    const player = t.player(0, 0, 0, { mode: "Adventure" });
    await t.wait(10);
    const husk = still(t, "minecraft:husk", 0, 0, 4);
    for (let i = 0; i < 5; i++) {
        await toss(t, player, GRAZE_BALL, 30);
        await t.wait(20);
    }
    t.equal(t.count(-6, -1, -6, 6, -1, 10, "minecraft:dirt"), 0, "no cracks");
    t.ok(t.health(husk) < 20, "but it still hurts");
});

test("a graze ball spares buildings and fields", async (t) => {
    const kinds = { "minecraft:oak_planks": [-3, -1], "minecraft:torch": [-3, 0], "minecraft:stone_bricks": [-1, -1], "minecraft:red_carpet": [-1, 0], "minecraft:farmland": [1, -1], "minecraft:wheat": [1, 0], "minecraft:cherry_sapling": [3, 0], "minecraft:smooth_stone": [5, -1] };
    for (const [type, [x, y]] of Object.entries(kinds)) t.fill(x, y, 1, x + 1, y, 8, type, type.endsWith("wheat") ? { growth: 7 } : undefined);
    const player = t.player(0, 0, -3);
    await t.wait(10);
    const count = () => Object.fromEntries(Object.entries(kinds).map(([type, [x, y]]) => [type, t.count(x, y, 1, x + 1, y, 8, type)]));
    const before = count();
    let quakes = 0;
    for (let i = 0; i < 12; i++) {
        await toss(t, player, GRAZE_BALL, 12 + i % 3 * 4, 20 - i * 4);
        await t.wait(12);
        quakes += t.entities(QUAKE).length;
    }
    const after = count();
    t.log("before", before, "after", after, "looks shown", quakes);
    t.ok(quakes > 10, "the ground shakes");
    t.ok(Object.values(before).every((n) => n === 16), "everything was there");
    t.equal(JSON.stringify(after), JSON.stringify(before), "everything is still there");
});

test("a graze ball finds the ground below a wall", async (t) => {
    t.fill(-3, 0, 6, 3, 8, 6, "minecraft:stone");
    const player = t.player(0, 0, 0);
    await t.wait(5);
    await toss(t, player, GRAZE_BALL, -20);
    await t.until(() => t.entities(QUAKE).length, 40, "the ground moves");
    t.near(t.relative(t.entities(QUAKE)[0].location).y, 0, 0.01, "height");
    await t.until(() => !t.entities(QUAKE).length, 60, "it is over");
    await toss(t, player, GRAZE_BALL, -45);
    let some = false;
    for (let i = 0; i < 40; i++, await t.wait(1)) some ||= t.entities(QUAKE).length > 0;
    t.ok(!some, "nothing happens high above the ground");
});

// --- Wave balls ---

test("a wave ball drenches everybody around", async (t) => {
    const player = t.player(0, 0, -3);
    await t.wait(10);
    t.fill(-4, 0, 8, 4, 3, 8, "minecraft:stone");
    const hit = still(t, "minecraft:cow", 0, 0, 3), beside = still(t, "minecraft:cow", 4, 0, 3), behind = still(t, "minecraft:cow", 0, 0, 10);
    const wolf = still(t, "minecraft:wolf", -3, 0, 3);
    wolf.getComponent("minecraft:tameable").tame(player);
    await t.wait(10);
    const list = hurts(t);
    const from = beside.location;
    await toss(t, player, WAVE_BALL, 10);
    await t.until(() => list.length, 30, "the cow is hit");
    t.log("first", list[0]);
    t.equal(list[0].who, hit.id, "who is hit first");
    t.near(list[0].damage, 4, 0.01, "damage of the ball");
    await t.wait(15);
    t.log("all", list);
    const of = (mob) => list.filter((hurt) => hurt.who === mob.id);
    t.equal(of(hit).length, 1, "the cow that was hit is not hurt again");
    t.equal(of(beside).length, 1, "the other cow is hurt");
    t.equal(of(beside)[0].damage, 4, "damage of the splash");
    t.near(flat(beside.location, from), 0, 0.1, "it isn't pushed");
    t.equal(of(behind).length, 0, "a wall keeps it out");
    t.equal(of(wolf).length, 0, "pets are safe");
    t.equal(of(player).length, 1, "the one who threw it is wet as well");
    t.equal(t.entities(WAVE_BALL).length, 0, "the ball is gone");
    t.equal(t.count(-8, 0, -8, 8, 4, 12, "minecraft:water") + t.count(-8, 0, -8, 8, 4, 12, "minecraft:flowing_water"), 0, "no water is left");
});

test("what is thrown at somebody small bursts above the ground", async (t) => {
    const player = watcher(t);
    /** How high the game says that the calf was hit. @type {number[]} */
    const heights = [];
    const hits = world.afterEvents.projectileHitEntity.subscribe((event) => {
        if (event.getEntityHit().entity?.typeId === "minecraft:cow" && flat(event.location, t.at(0, 0, 0)) < 4) heights.push(Math.round((event.location.y - t.origin.y) * 100) / 100);
    });
    t.cleanup.push(() => world.afterEvents.projectileHitEntity.unsubscribe(hits));
    const list = hurts(t), wrong = [], seen = [];
    // From here they just come to its feet.
    // The one beside is small too: somebody tall is seen even from just below the ground.
    for (const [type, aside, nearest] of [[WAVE_BALL, 4, 8], [GRAZE_BALL, 2, 8], ["quality_of_life:dynamite", 2, 6]]) for (let far = nearest; far <= nearest + 2; far += 0.125) {
        t.fill(-4, -3, -4, 4, -1, 4, "minecraft:stone");
        const calf = t.dimension.spawnEntity("minecraft:cow", t.at(0.5, 0, 0.5), { spawnEvent: "minecraft:entity_born" }), beside = still(t, "quality_of_life:ancient_debris_gremlin", aside, 0, 0);
        calf.addEffect("slowness", 20000, STUCK);
        await t.wait(5);
        list.length = heights.length = 0;
        // As a player throws it who aims at the middle
        const { y } = t.relative(calf.getAABB().center), from = 1.62, long = Math.hypot(from - y, far);
        const projectile = t.dimension.spawnEntity(type, t.at(0.5, from, 0.5 - far)).getComponent("minecraft:projectile");
        projectile.owner = player;
        projectile.shoot({ x: 0, y: 1.5 * (y - from) / long, z: 1.5 * far / long });
        await t.wait(20);
        if (heights.length) {
            const low = `${type.slice(16)} from ${far} at ${heights[0]}`, hurt = list.filter((one) => one.who === beside.id).reduce((sum, one) => sum + one.damage, 0);
            seen.push(`${low}: ${hurt}`);
            if (hurt < 1) wrong.push(low);
        }
        for (const mob of [calf, beside]) if (mob.isValid) mob.remove();
        for (const ball of t.entities(type)) ball.remove();
    }
    t.log("hits", seen);
    t.equal(wrong.join(), "", "what reached nobody beside the calf");
}, { ticks: 2000 });

test("a wave ball flies through friends and under water", async (t) => {
    t.fill(-3, -1, -3, 3, -1, 45, "minecraft:stone");
    t.fill(-3, 0, -3, 3, 5, 38, "minecraft:stone");
    t.fill(-2, 0, -2, 2, 4, 37, "minecraft:water");
    const player = t.player(0, 2, -1);
    player.addEffect("slow_falling", 2000);
    await t.wait(10);
    await toss(t, player, WAVE_BALL, 0);
    const [ball] = t.entities(WAVE_BALL);
    t.ok(ball, "it flies");
    await t.wait(3);
    const a = ball.location;
    await t.wait(8);
    const b = ball.isValid ? ball.location : undefined;
    t.ok(b, "it still flies");
    t.log("under water", short(t.relative(a)), short(t.relative(b)), ball.getVelocity());
    t.near((b.z - a.z) / 8, 1.5, 0.05, "speed under water");
    t.near(b.y, a.y, 0.05, "it doesn't sink");
});

test("a wave ball bursts after three seconds", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(5);
    await toss(t, player, WAVE_BALL, -89);
    const [ball] = t.entities(WAVE_BALL);
    const start = system.currentTick;
    await t.until(() => !ball.isValid, 80, "it bursts");
    t.near(system.currentTick - start, 60, 3, "time");
});

// --- Waves ---

/** A tank full of water around the middle, with a floor at the height of the ground. */
function tank(t, x, y, z) {
    t.fill(-x - 1, 0, -z - 1, x + 1, y, z + 1, "minecraft:glass");
    for (let from = 0; from < y; from += 4) t.fill(-x, from, -z, x, Math.min(from + 3, y - 1), z, "minecraft:water");
}

test("a wave shoots three balls at a time", async (t) => {
    tank(t, 5, 8, 12);
    const player = t.player(0, 2, -6);
    for (const effect of ["water_breathing", "slow_falling", "regeneration"]) player.addEffect(effect, 2000, { amplifier: effect === "regeneration" ? 4 : 0 });
    await t.wait(10);
    const list = hurts(t);
    const shot = [];
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => { if (entity.isValid && entity.typeId === WAVE_BALL && flat(entity.location, t.at(0, 0, 0)) < 40) shot.push(system.currentTick); });
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(listener));
    const wave = t.spawn(WAVE, 0, 3, 4);
    await t.until(() => wave.getProperty("quality_of_life:charged"), 60, "it gets ready");
    const charged = system.currentTick;
    await t.until(() => shot.length >= 3, 80, "it shoots");
    t.log("shots after", shot.map((tick) => tick - charged));
    t.near(shot[0] - charged, 30, 2, "time to get out of the way");
    t.near(shot[2] - shot[0], 12, 2, "one after the other");
    await t.until(() => list.length, 60, "the player is hurt");
    t.equal(list[0].by, WAVE, "whose attack it is");
    await t.until(() => shot.length >= 4, 180, "it shoots again");
    t.log("pause", shot[3] - shot[2], "hurt", list.map((hurt) => [hurt.type, hurt.damage, hurt.cause]));
    t.near(shot[3] - shot[2], 6 + 80 + 30, 4, "pause");
    t.equal(t.health(wave), 20, "its own balls do it no harm");
    t.ok(wave.isInWater, "it stays in the water");
});

test("a wave fights back against monsters", async (t) => {
    watcher(t);
    tank(t, 4, 6, 9);
    const enemy = still(t, "minecraft:guardian", 0, 2, 5), friend = still(t, "minecraft:guardian", 2, 2, 5), wave = t.spawn(WAVE, 0, 2, -5);
    await t.wait(10);
    const list = hurts(t);
    wave.applyDamage(1, { cause: "entityAttack", damagingEntity: enemy });
    await t.until(() => list.some((hurt) => hurt.who === enemy.id), 160, "its balls hit who hurt it");
    await t.wait(30);
    t.log(list.map((hurt) => [hurt.type, hurt.damage, hurt.cause, hurt.by]));
    t.ok(!list.some((hurt) => hurt.who === friend.id), "no other monster is hurt");
});

test("a wave keeps its distance", async (t) => {
    tank(t, 5, 8, 30);
    const player = t.player(0, 2, -14);
    for (const effect of ["water_breathing", "slow_falling", "resistance"]) player.addEffect(effect, 2000, { amplifier: effect === "resistance" ? 4 : 0 });
    await t.wait(10);
    const wave = t.spawn(WAVE, 0, 3, 7);
    const far = [];
    for (let i = 0; i < 30; i++) {
        far.push(Math.round(flat(wave.location, player.location) * 10) / 10);
        await t.wait(5);
    }
    t.log("it comes closer", far);
    t.ok(far.at(-1) < 15, `it comes closer: ${far.at(-1)}`);
    player.teleport({ x: wave.location.x, y: wave.location.y, z: wave.location.z - 3 });
    const away = [];
    for (let i = 0; i < 20; i++) {
        away.push(Math.round(flat(wave.location, player.location) * 10) / 10);
        await t.wait(5);
    }
    t.log("it swims away", away);
    t.ok(away.at(-1) > 5, `it swims away: ${away.at(-1)}`);
});

test("a wave leaves players alone who are not in the water", async (t) => {
    tank(t, 5, 5, 5);
    t.player(0, 5, 7).addEffect("slow_falling", 2000);
    t.fill(-3, 4, 7, 3, 4, 9, "minecraft:stone");
    const wave = t.spawn(WAVE, 0, 2, 0);
    const places = [];
    for (let i = 0; i < 24; i++) {
        t.ok(!wave.getProperty("quality_of_life:charged"), "it doesn't shoot");
        places.push(short(t.relative(wave.location)));
        await t.wait(5);
    }
    t.log("it swims around", places.filter((_, i) => i % 4 === 0));
});

test("a wave dries out", async (t) => {
    watcher(t);
    const wave = t.spawn(WAVE, 0, 0, 0);
    await t.wait(30);
    t.equal(t.health(wave), 20, "not at once");
    let highest = 0;
    for (let i = 0; i < 70; i++, await t.wait(1)) highest = Math.max(highest, t.relative(wave.location).y);
    const health = t.health(wave);
    t.log("health after 5 seconds", health, "it hops", highest);
    t.near(health, 14, 2, "it dries out");
    t.ok(highest > 0.5, "it jumps around like a fish");
    const { x, y, z } = t.relative(wave.location);
    t.fill(Math.floor(x) - 2, 0, Math.floor(z) - 2, Math.floor(x) + 2, 3, Math.floor(z) + 2, "minecraft:water");
    await t.wait(20);
    const then = t.health(wave);
    await t.wait(40);
    t.equal(t.health(wave), then, "the water saves it");
});

test("smoke hides from a graze", async (t) => {
    const player = t.player(0, 0, 8);
    await t.wait(10);
    const smoke = t.dimension.spawnEntity("quality_of_life:smoke_bomb", t.at(0.5, 2, 2.5));
    smoke.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    await t.until(() => t.entities("quality_of_life:gas_cloud").length, 20, "there is smoke");
    await t.wait(20);
    // This one can leap, but not walk through the smoke.
    const graze = still(t, GRAZE, 0, 0, 0);
    for (let i = 0; i < 60; i++, await t.wait(2)) t.equal(graze.getProperty("quality_of_life:stance"), "stand", `it sees through smoke after ${i * 2} ticks`);
    t.equal(t.entities("quality_of_life:gas_cloud").length, 1, "the smoke is still there");
    t.equal(player.getEffect("invisibility"), undefined, "the player is not in it");
    for (const cloud of t.entities("quality_of_life:gas_cloud")) cloud.remove();
    await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 80, "it leaps when the smoke is gone");
});

test("smoke hides from a wave", async (t) => {
    // Two shallow pools, so that the eyes of both are above the water
    t.fill(-4, 0, -4, 4, 0, 16, "minecraft:stone");
    for (const z of [-3, 11]) t.fill(-3, 0, z, 3, 0, z + 4, "minecraft:water");
    const player = t.player(0, 0, 13);
    player.addEffect("regeneration", 2000, { amplifier: 4 });
    await t.wait(10);
    const wave = still(t, WAVE, 0, 0, -1);
    await t.until(() => wave.getProperty("quality_of_life:charged"), 100, "it sees the player");
    const smoke = t.dimension.spawnEntity("quality_of_life:smoke_bomb", t.at(0.5, 3, 6.5));
    smoke.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    await t.until(() => t.entities("quality_of_life:gas_cloud").length, 20, "there is smoke");
    // What it has begun it only stops when the next ball would come.
    await t.wait(40);
    for (let i = 0; i < 70; i++, await t.wait(2)) t.ok(!wave.getProperty("quality_of_life:charged"), `it sees through smoke after ${i * 2} ticks`);
    t.equal(t.entities("quality_of_life:gas_cloud").length, 1, "the smoke is still there");
    for (const cloud of t.entities("quality_of_life:gas_cloud")) cloud.remove();
    await t.until(() => wave.getProperty("quality_of_life:charged"), 120, "it gets ready when the smoke is gone");
});

test("the ground doesn't shake below a stunned graze", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    t.set(-2, 0, 0, "quality_of_life:tesla_coil", { "quality_of_life:lit": true });
    player.lookAtBlock(t.at(-2, 0, 0));
    await t.wait(3);
    await t.until(() => {
        player.useItemInSlotOnBlock(0, t.at(-2, 0, 0), "Up");
        return t.held(player).getRawLore().length;
    }, 20, "the sword is charged");
    player.stopUsingItem();
    t.set(-2, 0, 0, "minecraft:air");
    for (const stance of ["crouch", "leap"]) {
        const graze = t.spawn(GRAZE, 0, 0, 2);
        graze.addEffect("resistance", 20000, { amplifier: 2, showParticles: false });
        await t.until(() => graze.getProperty("quality_of_life:stance") === stance, 120, stance);
        // Those who leap are still close for a moment.
        for (let i = 0; i < 10 && !(graze.getEffect("slowness")?.amplifier === 255); i++) {
            player.lookAtEntity(graze);
            player.attackEntity(graze);
            await t.wait(1);
        }
        t.equal(graze.getEffect("slowness")?.amplifier, 255, `it is stunned while it does this: ${stance}`);
        const stunned = system.currentTick, place = graze.location;
        for (let i = 0; i < 33; i++, await t.wait(1)) {
            t.equal(t.entities(QUAKE).length, 0, `the ground shakes ${i} ticks later`);
            if (i < 28) t.ok(flat(graze.location, place) < 0.3, `it walks ${i} ticks later`);
            if (i > 1) t.equal(graze.getProperty("quality_of_life:stance"), "stand", `what it does ${i} ticks later`);
        }
        t.log(stance, "up", graze.location.y - t.at(0, 0, 0).y);
        await t.until(() => graze.getProperty("quality_of_life:stance") === "crouch", 60, "it starts anew");
        t.ok(system.currentTick - stunned >= 34, "after a rest");
        graze.remove();
        await t.wait(10);
    }
});

test("a graze that is slow stays slow after it has jumped", async (t) => {
    const player = t.player(0, 0, 3);
    player.addEffect("resistance", 20000, { amplifier: 4, showParticles: false });
    await t.wait(10);
    const graze = t.spawn(GRAZE, 0, 0, 0);
    const speed = () => graze.getComponent("minecraft:movement").currentValue, normal = graze.getComponent("minecraft:movement").defaultValue;
    graze.addEffect("slowness", 20000, { amplifier: 2, showParticles: false });
    for (const expected of [normal * 0.55, normal]) {
        await t.until(() => graze.getProperty("quality_of_life:stance") === "leap", 120, "it jumps");
        t.equal(speed(), 0, "it doesn't walk then");
        await t.until(() => graze.getProperty("quality_of_life:stance") === "stand", 60, "it lands");
        await t.wait(2);
        t.near(speed(), expected, 0.001, "its speed after that");
        graze.removeEffect("slowness");
        await t.wait(2);
        t.near(speed(), normal, 0.001, "its speed without the effect");
    }
});

test("balls that got lost are gone in the end", async (t) => {
    // One floats in water and one in the air, where they hit nothing. The script forgets those of all tests, so this one is alone.
    tank(t, 2, 4, 2);
    const balls = [t.spawn("quality_of_life:wave_ball", 0, 2, 0), t.spawn("quality_of_life:shulker_bullet", 8, 2, 0)];
    await t.wait(5);
    system.sendScriptEvent("quality_of_life:forget_flying", "");
    await t.wait(110);
    t.ok(balls.every((ball) => ball.isValid), `scripts know nothing of them: ${balls.map((ball) => ball.isValid)}`);
    await t.until(() => !balls.some((ball) => ball.isValid), 320, "they are gone");
}, { alone: true });

test("balls whose land is unloaded don't stay", async (t) => {
    const far = t.at(0.5, 20, 500.5), types = ["wave_ball", "shulker_bullet"];
    const load = async () => {
        await t.until(() => t.dimension.runCommand(`tickingarea add circle ${Math.floor(far.x)} 0 ${Math.floor(far.z)} 1 elementals_far true`).successCount > 0, 600, "no room for a ticking area");
        await t.until(() => t.dimension.isChunkLoaded(far), 400, "loading");
        await t.wait(20);
    };
    t.cleanup.push(() => t.dimension.runCommand("tickingarea remove elementals_far"));
    await load();
    t.dimension.setBlockType(far, "minecraft:water");
    const balls = types.map((type, i) => t.dimension.spawnEntity(`quality_of_life:${type}`, { ...far, y: far.y + i * 4 + 0.5 }));
    const start = system.currentTick;
    t.dimension.runCommand("tickingarea remove elementals_far");
    await t.until(() => !t.dimension.isChunkLoaded(far), 400, "unloading");
    const time = system.currentTick - start;
    await t.wait(20);
    await load();
    const found = () => t.dimension.getEntities({ location: far, maxDistance: 60 }).filter((entity) => balls.some((ball) => ball.id === entity.id) || types.some((type) => entity.typeId.endsWith(type))).map((entity) => entity.typeId);
    t.log("unloaded after", time, "found", found());
    // Land can be asked for again in the same tick, for example when something is built near there. Then the balls never were away for the scripts, and end like all others.
    if (balls.every((ball) => ball.isValid)) await t.until(() => !balls.some((ball) => ball.isValid), 320, "they are gone");
    t.equal(found().join(" "), "", "what came back");
}, { ticks: 2000 });

test("the balls of a wave follow the difficulty", async (t) => {
    t.cleanup.push(() => t.dimension.runCommand("difficulty normal"));
    for (const [difficulty, damage] of [["easy", 3], ["normal", 4], ["hard", 6]]) {
        t.dimension.runCommand(`difficulty ${difficulty}`);
        tank(t, 3, 6, 9);
        const player = t.player(0, 2, 5);
        for (const effect of ["water_breathing", "slow_falling"]) player.addEffect(effect, 2000);
        await t.wait(20);
        const list = hurts(t);
        const wave = t.spawn(WAVE, 0, 3, -5);
        await t.until(() => list.some((hurt) => hurt.who === player.id && hurt.cause === "projectile"), 200, `a ball hits on ${difficulty}`);
        t.log(difficulty, list);
        t.near(list.find((hurt) => hurt.cause === "projectile").damage, damage, 0.01, `damage of a ball on ${difficulty}`);
        t.equal(list.find((hurt) => hurt.cause === "projectile").by, WAVE, "whose attack it is");
        wave.remove();
        player.disconnect();
        await t.wait(10);
    }
}, { alone: true, ticks: 1200 });

test("nobody of them stays in peaceful worlds", async (t) => {
    t.fill(-2, 0, -2, 2, 2, 2, "minecraft:water");
    const mobs = [t.spawn(GRAZE, 6, 0, 6), t.spawn(WAVE, 0, 0, 0)];
    await t.wait(5);
    t.cleanup.push(() => t.dimension.runCommand("difficulty normal"));
    t.dimension.runCommand("difficulty peaceful");
    await t.wait(30);
    t.ok(mobs.every((mob) => !mob.isValid), "both are gone");
}, { alone: true });

test("a breeze throws both balls back", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const type of [WAVE_BALL, GRAZE_BALL]) {
        // It jumps around, so not every ball gets there.
        let back = false;
        for (let i = 0; i < 6 && !back; i++) {
            const breeze = still(t, "minecraft:breeze", 0, 0, 7);
            player.setItem(new ItemStack(type, 16), 0, true);
            await t.wait(3);
            const x = breeze.location.x - player.location.x, z = breeze.location.z - player.location.z, y = breeze.location.y + 1.2 - player.location.y - 1.5;
            player.setRotation({ x: -Math.atan2(y, Math.hypot(x, z)) * 180 / Math.PI, y: -Math.atan2(x, z) * 180 / Math.PI });
            player.useItemInSlot(0);
            const way = [];
            for (let i = 0; i < 20; i++) {
                await t.wait(1);
                const [ball] = t.entities(type);
                if (ball) way.push(Math.round(t.relative(ball.location).z * 10) / 10);
            }
            t.log(type, "breeze", short(t.relative(breeze.location)), way, "health", t.health(breeze));
            back = way.some((z, i) => i && z < way[i - 1] - 0.2);
            breeze.remove();
            for (const ball of t.entities(type)) ball.remove();
        }
        t.ok(back, `${type} flies back`);
    }
});

test("the recipes are there", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(5);
    for (const ball of [GRAZE_BALL, WAVE_BALL]) t.equal(player.runCommand(`recipe give @s ${ball}`).successCount, 1, ball);
});
