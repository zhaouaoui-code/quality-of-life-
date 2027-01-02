// world: normal
// For one day only: where the game says that a thrown thing hit somebody, and what comes of it.
import { ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const ID = "quality_of_life:";
const SKY = 200;
const round = (p) => [p.x, p.y, p.z].map((n) => +n.toFixed(2)).join("/");
const WHAT = ["wave_ball", "graze_ball", "brown_spore_ball", "warped_spore_ball", "dynamite", "smoke_bomb", "shulker_bullet", "lightning_ball", "shuriken"];

for (const what of WHAT) for (const size of ["silverfish", "calf", "husk"]) test(`${what} at a ${size}`, async (t) => {
    t.origin.y = SKY;
    t.fill(-12, -6, -12, 12, -1, 12, "minecraft:stone");
    t.fill(-12, 0, -12, 12, 8, 12, "minecraft:air");
    const player = t.player(0, 0, -6);
    await t.wait(10);
    const type = [ID + what, `${ID}obsidian_${what}`].find((name) => { try { return new ItemStack(name, 1); } catch { return false; } });
    if (!type) { t.log("no such item"); return; }
    let hits = [], hurt = [];
    const a = world.afterEvents.projectileHitEntity.subscribe((e) => {
        const box = e.getEntityHit().entity?.getAABB();
        hits.push({ at: round(t.relative(e.location)), way: round(e.hitVector), ball: e.projectile.isValid && round(t.relative(e.projectile.location)), box: box && `${round(t.relative(box.center))} +- ${round(box.extent)}`, type: e.projectile.typeId.slice(16) });
    });
    const b = world.afterEvents.entityHurt.subscribe((e) => hurt.push(`${e.hurtEntity.typeId.slice(10)} ${e.damage.toFixed(1)}`));
    t.cleanup.push(() => { world.afterEvents.projectileHitEntity.unsubscribe(a); world.afterEvents.entityHurt.unsubscribe(b); });
    for (const from of [-2, -2.7, -3.4, -4.1, -4.8, -5.5, -6.2, -6.9, -7.6]) {
        t.fill(-12, -6, -12, 12, -1, 12, "minecraft:stone");
        player.teleport(t.at(0, 0, from));
        player.getComponent("minecraft:health").resetToMaxValue();
        player.addEffect("resistance", 400, { amplifier: 255, showParticles: false });
        player.setItem(new ItemStack(type, 1), 0, true);
        const mob = t.dimension.spawnEntity(size === "calf" ? "minecraft:cow" : `minecraft:${size}`, { x: t.origin.x + 0.5, y: SKY, z: t.origin.z + 0.5 }, size === "calf" ? { spawnEvent: "minecraft:entity_born" } : undefined);
        mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
        const beside = t.spawn("minecraft:husk", 2, 0, 0);
        beside.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
        await t.wait(6);
        hits = []; hurt = [];
        player.lookAtLocation(mob.getAABB().center);
        await t.wait(3);
        player.lookAtLocation(mob.getAABB().center);
        player.useItemInSlot(0);
        await t.wait(1);
        player.stopUsingItem();
        await t.wait(30);
        const left = t.dimension.getEntities({ type: `${ID}obsidian_shuriken` }).filter((e) => Math.abs(e.location.x - t.origin.x) < 20).map((e) => round(t.relative(e.location)));
        t.log(from, { hits, hurt, holes: 25 * 25 * 6 - t.count(-12, -6, -12, 12, -1, 12, "minecraft:stone"), onTop: 25 * 25 * 9 - t.count(-12, 0, -12, 12, 8, 12, "minecraft:air"), left });
        for (const e of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 30, excludeTypes: ["minecraft:player"] })) e.remove();
        t.fill(-12, 0, -12, 12, 8, 12, "minecraft:air");
        await t.wait(12);
    }
    system.currentTick;
}, { ticks: 1500 });
