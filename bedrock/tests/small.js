import { EntityDamageCause, ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

/** Puts somebody into a dark room with a cave spider, and waits for the first bite. Spiders only attack in the dark. @returns how much health it took */
async function bite(t) {
    t.fill(-5, 0, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-4, 0, -4, 4, 3, 4, "minecraft:air");
    const p = t.player(0, 0, 0);
    await t.wait(20);
    // Hoglins of an earlier test that ran away can come back with the land
    for (const other of t.dimension.getEntities({ location: p.location, maxDistance: 24, excludeTypes: ["minecraft:player"] })) { t.log("somebody else is here:", other.typeId); other.remove(); }
    const spider = t.spawn("minecraft:cave_spider", 2, 0, 0), hits = [];
    const listener = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => { if (hurtEntity.id === p.id) hits.push(`${damage} by ${damageSource.damagingEntity?.typeId ?? damageSource.cause}`); });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(listener));
    let lost = 0, ticks = 0;
    for (; ticks < 1500 && lost === 0; ticks++) {
        await t.wait(1);
        lost = 20 - t.health(p);
    }
    await t.wait(3);
    t.log("first bite after", ticks, hits);
    spider.remove();
    t.equal(p.getEffect("poison"), undefined, "poison");
    return lost;
}

test("cave spiders don't poison and bite for three", async (t) => {
    t.equal(await bite(t), 3, "health lost");
}, { ticks: 1700 });

test("a bite right after a weaker hit", async (t) => {
    const player = t.player(0, 0, 0), spider = t.spawn("minecraft:cave_spider", 20, 0, 0);
    await t.wait(10);
    player.applyDamage(2, { cause: EntityDamageCause.entityAttack });
    await t.wait(2);
    player.applyDamage(2, { cause: EntityDamageCause.entityAttack, damagingEntity: spider });
    await t.wait(1);
    t.equal(t.health(player), 18, "a bite that is as strong as the hit does nothing by itself, and nobody hears of it");
    player.applyDamage(4, { cause: EntityDamageCause.entityAttack, damagingEntity: spider });
    await t.wait(3);
    t.equal(20 - t.health(player), 6, "health lost");
});

for (const [difficulty, damage] of /** @type {[string, number][]} */ ([["easy", 2.5], ["hard", 4.5]])) {
    test(`cave spiders on ${difficulty}`, async (t) => {
        t.dimension.runCommand(`difficulty ${difficulty}`);
        try {
            t.equal(await bite(t), damage, "health lost");
        } finally {
            t.dimension.runCommand("difficulty normal");
        }
    }, { ticks: 1700, alone: true });
}

const AROUND = [[4, 0], [-4, 0], [0, 4], [0, -4], [3, 3], [-3, 3], [3, -3], [-3, -3]];

/**
 * Puts eight hoglins around the middle of the land, and looks at them for a while.
 * @returns when the last of them was gone, and how often one was close again in the ten seconds after that
 */
async function scare(t) {
    const hoglins = AROUND.map(([x, z]) => t.spawn("minecraft:hoglin", x, 0, z));
    // one that ran too far is not there any more
    const distance = (hoglin) => { if (!hoglin.isValid) return 99; const at = t.relative(hoglin.location); return Math.hypot(at.x - 0.5, at.z - 0.5); };
    const gone = [];
    let close = 0, angry = 0;
    for (let n = 1; n <= 300 && Object.keys(gone).length < hoglins.length; n++) {
        await t.wait(1);
        for (const [i, hoglin] of hoglins.entries()) if (distance(hoglin) > 7) gone[i] ??= n;
    }
    for (let n = 0; n < 200; n++) {
        await t.wait(1);
        for (const hoglin of hoglins) {
            if (distance(hoglin) > 7) continue;
            close++;
            if (hoglin.target) angry++;
        }
    }
    t.log("gone after", gone, "close", close, "angry", angry, "in the end", hoglins.map((hoglin) => Math.round(distance(hoglin))));
    t.equal(Object.keys(gone).length, hoglins.length, "hoglins that went away");
    // Now and then one may walk back by chance, before it runs away again.
    t.ok(close < 200 * hoglins.length / 10, `they stay away: ${close}`);
}

test("hoglins keep away from a warped fungus in the hand", async (t) => {
    const p = t.player(0, 0, 0);
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(20);
    await scare(t);
    t.equal(t.health(p), 20, "health");
}, { dimension: "nether", ticks: 700 });

// This is the game itself, to compare.
test("hoglins keep away from a warped fungus that grows", async (t) => {
    t.player(0, 0, 17);
    t.set(0, -1, 0, "minecraft:warped_nylium");
    t.set(0, 0, 0, "minecraft:warped_fungus");
    await t.wait(20);
    await scare(t);
}, { dimension: "nether", ticks: 700 });

/** Waits until somebody gets hurt. @returns after how many ticks, or 0 if nothing happened */
async function hurt(t, p) {
    for (let n = 1; n <= 900; n++) {
        await t.wait(1);
        if (t.health(p) < 20) return n;
    }
    return 0;
}

test("hoglins attack those without a warped fungus, and calm down when they see one", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    const hit = await hurt(t, p);
    t.ok(hit > 0, "it attacks");
    t.equal(hoglin.target?.id, p.id, "whom it attacks");
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(20);
    const health = t.health(p);
    const apart = () => Math.hypot(hoglin.location.x - p.location.x, hoglin.location.z - p.location.z);
    await t.until(() => apart() > 7, 300, "it backs off");
    await t.wait(60);
    t.log("hit after", hit, "health", health, t.health(p), "apart", apart());
    t.ok(apart() > 6, `it stays away: ${apart()}`);
    t.ok(t.health(p) >= health, "no more hits");
}, { dimension: "nether", ticks: 1500 });

test("zoglins don't care about a warped fungus", async (t) => {
    const p = t.player(0, 0, 0);
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(20);
    t.spawn("minecraft:zoglin", 4, 0, 0);
    t.ok(await hurt(t, p) > 0, "it attacks");
}, { dimension: "nether", ticks: 1200 });
