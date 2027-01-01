import { ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

/** Puts somebody into a dark room with a cave spider, and waits for the first bite. Spiders only attack in the dark. @returns how much health it took */
async function bite(t) {
    t.fill(-5, 0, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-4, 0, -4, 4, 3, 4, "minecraft:air");
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const spider = t.spawn("minecraft:cave_spider", 2, 0, 0);
    let lost = 0;
    for (let i = 0; i < 600 && lost === 0; i++) {
        await t.wait(1);
        lost = 20 - t.health(p);
    }
    await t.wait(3);
    spider.remove();
    t.equal(p.getEffect("poison"), undefined, "poison");
    return lost;
}

test("cave spiders don't poison and bite for three", async (t) => {
    t.equal(await bite(t), 3, "health lost");
}, { ticks: 700 });

for (const [difficulty, damage] of /** @type {[string, number][]} */ ([["easy", 2.5], ["hard", 4.5]])) {
    test(`cave spiders on ${difficulty}`, async (t) => {
        t.dimension.runCommand(`difficulty ${difficulty}`);
        try {
            t.equal(await bite(t), damage, "health lost");
        } finally {
            t.dimension.runCommand("difficulty normal");
        }
    }, { ticks: 700, alone: true });
}

/** Puts four hoglins around the middle of the land, and waits until all of them went away. @returns the hoglins, how far away one is, and when each of them was gone */
async function scare(t, type = "minecraft:hoglin", places = [[4, 0], [-4, 0], [0, 4], [0, -4]]) {
    const hoglins = places.map(([x, z]) => t.spawn(type, x, 0, z));
    const distance = (hoglin) => { const at = t.relative(hoglin.location); return Math.hypot(at.x - 0.5, at.z - 0.5); };
    const moved = [], gone = [];
    let angry = 0;
    for (let n = 1; n <= 900 && hoglins.some((_, i) => gone[i] === undefined); n++) {
        await t.wait(1);
        for (const [i, hoglin] of hoglins.entries()) {
            if (Math.abs(distance(hoglin) - 4) > 0.05) moved[i] ??= n;
            if (distance(hoglin) > 7) gone[i] ??= n;
            if (hoglin.target && distance(hoglin) < 8) angry++;
        }
    }
    t.log("moved after", moved, "gone after", gone, "angry", angry);
    return { hoglins, distance, gone };
}

test("hoglins keep away from a warped fungus in the hand", async (t) => {
    const p = t.player(0, 0, 0);
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(20);
    const { hoglins, distance, gone } = await scare(t);
    t.equal(Object.keys(gone).length, 4, "hoglins that went away");
    await t.wait(100);
    for (const hoglin of hoglins) {
        t.ok(distance(hoglin) > 6, `it stays away: ${distance(hoglin)}`);
        t.equal(hoglin.target, undefined, "whom it attacks");
    }
    t.equal(t.health(p), 20, "health");
}, { dimension: "nether", ticks: 1200 });

// This is the game itself, to compare how long it takes.
test("hoglins keep away from a warped fungus that grows", async (t) => {
    t.player(0, 0, 17);
    t.set(0, -1, 0, "minecraft:warped_nylium");
    t.set(0, 0, 0, "minecraft:warped_fungus");
    await t.wait(20);
    const { gone } = await scare(t);
    t.equal(Object.keys(gone).length, 4, "hoglins that went away");
}, { dimension: "nether", ticks: 1200 });

test("hoglins attack those without a warped fungus", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(20);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    let hit = 0;
    for (let n = 1; n <= 900 && hit === 0; n++) {
        await t.wait(1);
        if (t.health(p) < 20) hit = n;
    }
    t.log("hit after", hit, "at", t.relative(hoglin.location));
    t.ok(hit > 0, "it attacks");
}, { dimension: "nether", ticks: 1200 });

for (const name of "abcdefgijk") {
    test(`trying ${name}`, async (t) => {
        const p = t.player(0, 0, 0);
        p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
        await t.wait(20);
        const places = [[4, 0], [-4, 0], [0, 4], [0, -4], [3, 3], [-3, 3], [3, -3], [-3, -3]];
        const { hoglins, distance } = await scare(t, `quality_of_life:try_${name}`, places);
        let near = 0, angry = 0;
        for (let n = 0; n < 200; n++) {
            await t.wait(1);
            for (const hoglin of hoglins) if (distance(hoglin) < 7) { near++; if (hoglin.target) angry++; }
        }
        t.log("later near", near, "angry", angry, "health", t.health(p), hoglins.map((h) => Math.round(distance(h))));
    }, { dimension: "nether", ticks: 1400 });
}
