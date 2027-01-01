import { world } from "@minecraft/server";
import { test } from "./harness.js";

test("hard spiders", async (t) => {
    t.dimension.runCommand("difficulty hard");
    const raw = [];
    const before = world.beforeEvents.entityHurt.subscribe((event) => {
        const by = event.damageSource.damagingEntity;
        raw.push([event.damageSource.cause, by?.typeId.slice(10), event.damage, by?.getEffects?.().map((e) => `${e.typeId} ${e.amplifier}`).join("+"), by?.isOnGround]);
    });
    const after = world.afterEvents.entityHurt.subscribe((event) => raw.push(["after", event.damage]));
    t.cleanup.push(() => { world.beforeEvents.entityHurt.unsubscribe(before); world.afterEvents.entityHurt.unsubscribe(after); t.dimension.runCommand("difficulty normal"); });
    t.fill(-5, 0, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-4, 0, -4, 4, 3, 4, "minecraft:air");
    const p = t.player(0, 0, 0);
    await t.wait(20);
    for (let n = 0; n < 40; n++) {
        const spider = t.spawn("minecraft:cave_spider", 2, 0, 0);
        raw.length = 0;
        for (let i = 0; i < 400 && !raw.length; i++) await t.wait(1);
        await t.wait(3);
        t.log(String(n), "lost", String(20 - t.health(p)), JSON.stringify(raw), "spider", spider.getEffects().map((e) => `${e.typeId} ${e.amplifier}`).join("+"));
        spider.remove();
        p.getComponent("minecraft:health").resetToMaxValue();
        await t.wait(12);
    }
}, { ticks: 20000 });
