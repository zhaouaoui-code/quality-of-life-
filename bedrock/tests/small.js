import { ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

/** Puts somebody into a dark room with a cave spider, and waits for the first bite. Spiders only attack in the dark. @returns how much health it took */
async function bite(t) {
    t.fill(-5, 0, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-4, 0, -4, 4, 3, 4, "minecraft:air");
    const p = t.player(0, 0, 0);
    await t.wait(5);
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

test("hoglins keep away from a warped fungus in the hand", async (t) => {
    const p = t.player(0, 0, 0);
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(5);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    const distance = () => { const at = t.relative(hoglin.location); return Math.hypot(at.x - 0.5, at.z - 0.5); };
    await t.until(() => distance() > 7, 400, "it goes away");
    await t.wait(100);
    t.ok(distance() > 6, `it stays away: ${distance()}`);
    t.equal(hoglin.target, undefined, "whom it attacks");
    t.equal(t.health(p), 20, "health");
}, { dimension: "nether", ticks: 600 });
