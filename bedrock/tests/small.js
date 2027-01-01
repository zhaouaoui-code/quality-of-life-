import { ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

test("cave spiders don't poison and bite for three", async (t) => {
    // they only attack in the dark
    t.fill(-5, 0, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-4, 0, -4, 4, 3, 4, "minecraft:air");
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const spider = t.spawn("minecraft:cave_spider", 2, 0, 0);
    let lost = 0;
    for (let i = 0; i < 200 && lost === 0; i++) {
        await t.wait(1);
        lost = 20 - t.health(p);
    }
    t.log("first bite", lost, "effects", p.getEffects().map((e) => e.typeId));
    await t.wait(3);
    t.equal(lost, 3, "health lost");
    t.equal(p.getEffect("poison"), undefined, "poison");
    spider.remove();
}, { ticks: 400 });

test("look: hoglins and a fungus that grows", async (t) => {
    t.player(0, 0, 0);
    t.set(0, -1, 2, "minecraft:warped_nylium");
    t.set(0, 0, 2, "minecraft:warped_fungus");
    await t.wait(5);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    for (let i = 0; i < 10; i++) {
        await t.wait(20);
        t.log("at", t.relative(hoglin.location), "target", hoglin.target?.typeId);
    }
}, { dimension: "nether", ticks: 400 });

test("look: hoglins without any fungus", async (t) => {
    t.player(0, 0, 0);
    await t.wait(5);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    for (let i = 0; i < 10; i++) {
        await t.wait(20);
        t.log("at", t.relative(hoglin.location), "target", hoglin.target?.typeId);
    }
}, { dimension: "nether", ticks: 400 });

test("hoglins keep away from a warped fungus in the hand", async (t) => {
    const p = t.player(0, 0, 0);
    p.setItem(new ItemStack("minecraft:warped_fungus"), 0, true);
    await t.wait(5);
    const hoglin = t.spawn("minecraft:hoglin", 4, 0, 0);
    for (let i = 0; i < 10; i++) {
        await t.wait(20);
        const at = t.relative(hoglin.location);
        t.log("distance", Math.hypot(at.x - 0.5, at.z - 0.5), "target", hoglin.target?.typeId, "health", t.health(p));
    }
    t.equal(t.health(p), 20, "health");
}, { dimension: "nether", ticks: 400 });
