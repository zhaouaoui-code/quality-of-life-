// Purest iron apples. For now it only looks at what the game tells about chests, vaults and horses.
import { ItemStack, ScreenDisplay, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const boxOf = (block) => block.getComponent("minecraft:inventory")?.container;
const inside = (box) => box && Array.from({ length: box.size }, (_, i) => box.getItem(i)).filter(Boolean).map((s) => `${s.typeId.replace("minecraft:", "")}*${s.amount}`);
const short = (box) => box && `size ${box.size} empty ${box.emptySlotsCount} ${inside(box).join(",")}`;
/** Whether two stacks are the same for the game. */
function same(a, b) {
    const bundle = new ItemStack("minecraft:bundle"), box = bundle.getComponent("minecraft:inventory").container;
    box.setItem(0, a);
    return box.contains(b);
}


/** Gives golden apples to a horse until it doesn't take one, and tells how many it took. */
async function feed(t, player, horse, most, item = "minecraft:golden_apple") {
    let taken = 0;
    for (let i = 0; i < most; i++) {
        player.setItem(new ItemStack(item, 10), 0, true);
        player.teleport({ x: horse.location.x + 1.5, y: horse.location.y, z: horse.location.z });
        await t.wait(3);
        player.interactWithEntity(horse);
        await t.wait(3);
        if (t.held(player)?.amount !== 9) break;
        taken++;
    }
    return taken;
}
const pen = (t) => { t.fill(-9, 0, -9, 9, 1, -9, "minecraft:glass"), t.fill(-9, 0, 9, 9, 1, 9, "minecraft:glass"), t.fill(-9, 0, -9, -9, 1, 9, "minecraft:glass"), t.fill(9, 0, -9, 9, 1, 9, "minecraft:glass"); };
const tell = (h) => h.isValid && { health: h.getComponent("minecraft:health")?.currentValue, max: h.getComponent("minecraft:health")?.effectiveMax, speed: h.getComponent("minecraft:movement")?.currentValue, tamed: h.hasComponent("minecraft:is_tamed"), baby: h.hasComponent("minecraft:is_baby"), mark: h.getComponent("minecraft:mark_variant")?.value, variant: h.getComponent("minecraft:variant")?.value };
for (const [kind, other] of [["horse", "horse"], ["horse", "donkey"], ["donkey", "donkey"]]) test(`breeding ${kind} ${other}`, async (t) => {
    pen(t);
    const player = t.player(0, 0, 0), notes = [], a = t.spawn(`minecraft:${kind}`, 2, 0, 2, { spawnEvent: "minecraft:spawn_tame_adult" }), b = t.spawn(`minecraft:${other}`, 4, 0, 2, { spawnEvent: "minecraft:spawn_tame_adult" });
    a.triggerEvent("minecraft:make_white"), b.triggerEvent("minecraft:make_black");
    const s = world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => void (entity.isValid && /horse|mule|donkey|xp/.test(entity.typeId) && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 30 && notes.push(`${system.currentTick - start} ${entity.typeId} ${cause}`)));
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(s));
    await t.wait(5);
    a.getComponent("minecraft:health").setCurrentValue(a.getComponent("minecraft:health").effectiveMax - 3);
    let start = system.currentTick;
    t.log("hurt by 3: takes", await feed(t, player, a, 1), tell(a), "the other one", await feed(t, player, b, 1), tell(b));
    player.teleport(t.at(-7, 0, -7));
    await t.wait(300);
    t.log("after one each", notes.splice(0));
    start = system.currentTick;
    t.log("more: takes", await feed(t, player, a, 5), "and", await feed(t, player, b, 5));
    player.teleport(t.at(-7, 0, -7));
    await t.wait(300);
    t.log("after that", notes.splice(0));
    const foal = t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 20 }).find((h) => h.hasComponent("minecraft:is_baby"));
    if (foal) {
        t.log("foal", foal.typeId, tell(foal), foal.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" "));
        foal.getComponent("minecraft:health").setCurrentValue(3);
        t.log("hurt foal takes", await feed(t, player, foal, 1), tell(foal));
        t.log("and then", await feed(t, player, foal, 6), tell(foal), foal.isValid && foal.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" "));
    }
    const since = system.currentTick;
    for (let i = 0; i < 20; i++) {
        const taken = await feed(t, player, a, 1);
        if (taken) { t.log("takes again after", system.currentTick - since + 300, "ticks at least"); break; }
        await t.wait(95);
    }
}, { ticks: 3600 });
test("taming", async (t) => {
    pen(t);
    const player = t.player(0, 0, 0);
    for (const kind of ["horse", "donkey", "mule"]) {
        const wild = t.spawn(`minecraft:${kind}`, 2, 0, 2, { spawnEvent: "minecraft:spawn_adult" });
        await t.wait(5);
        t.log(kind, tell(wild), "takes", await feed(t, player, wild, 14), wild.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" "));
        const notes = [], start = system.currentTick;
        for (let i = 0; i < 4 && !wild.hasComponent("minecraft:is_tamed"); i++) {
            wild.getComponent("minecraft:rideable")?.addRider(player);
            for (let j = 0; j < 400 && player.getComponent("minecraft:riding"); j++) await t.wait(1);
            notes.push(`${system.currentTick - start} tamed ${wild.hasComponent("minecraft:is_tamed")} rides ${Boolean(player.getComponent("minecraft:riding"))}`);
            await t.wait(5);
        }
        t.log(kind, "rides", notes);
        wild.remove();
    }
    const wild = t.spawn("minecraft:horse", 2, 0, 2, { spawnEvent: "minecraft:spawn_adult" }), notes = [];
    let start = system.currentTick;
    for (let i = 0; i < 12 && !wild.hasComponent("minecraft:is_tamed"); i++) {
        wild.getComponent("minecraft:rideable")?.addRider(player);
        for (let j = 0; j < 400 && player.getComponent("minecraft:riding"); j++) await t.wait(1);
        notes.push(`${system.currentTick - start} tamed ${wild.hasComponent("minecraft:is_tamed")} rides ${Boolean(player.getComponent("minecraft:riding"))}`);
        await t.wait(5);
    }
    t.log("without any apple", notes);
}, { ticks: 5000 });

test("hunger", async (t) => {
    // How the game takes food
    const player = t.player(0, 0, 0), of = (need) => player.getComponent(`minecraft:player.${need}`), now = () => ["hunger", "saturation", "exhaustion"].map((n) => Math.round(of(n).currentValue * 100) / 100);
    await t.wait(20);
    for (const [hunger, saturation, exhaustion] of [[20, 5, 3.9], [20, 0.4, 3.9], [10, 0, 3.9], [10, 2, 11]]) {
        of("hunger").setCurrentValue(hunger), of("saturation").setCurrentValue(saturation), of("exhaustion").setCurrentValue(exhaustion);
        const list = [now()];
        player.jump();
        for (let i = 0; i < 14; i++) { await t.wait(1); list.push(now()); }
        t.log("from", hunger, saturation, exhaustion, list.join(" | "));
    }
    of("hunger").setCurrentValue(20), of("saturation").setCurrentValue(5), of("exhaustion").setCurrentValue(0);
    player.getComponent("minecraft:health").setCurrentValue(10);
    let last = "";
    const list = [];
    for (let i = 0; i < 200; i++) { await t.wait(1); const text = `${now()} health ${t.health(player)}`; if (text !== last) list.push(`${i}: ${text}`); last = text; }
    t.log("healing", list);
    of("hunger").setCurrentValue(18), of("saturation").setCurrentValue(0), of("exhaustion").setCurrentValue(0);
    player.getComponent("minecraft:health").setCurrentValue(10);
    for (let i = 0; i < 200; i++) { await t.wait(1); const text = `${now()} health ${t.health(player)}`; if (text !== last) list.push(`${i}: ${text}`); last = text; }
    t.log("healing with 18", list.slice(-12));
    // Eating a real one
    player.removeEffect("regeneration");
    of("hunger").setCurrentValue(10), of("saturation").setCurrentValue(0), of("exhaustion").setCurrentValue(0);
    for (const item of ["minecraft:golden_apple", "minecraft:enchanted_golden_apple"]) {
        player.setItem(new ItemStack(item, 3), 0, true);
        await t.wait(2);
        const start = system.currentTick, was = now();
        player.useItemInSlot(0);
        for (let i = 0; i < 60 && t.held(player)?.amount === 3; i++) await t.wait(1);
        t.log(item, "ticks", system.currentTick - start, was, now(), t.held(player)?.amount, player.getEffects().map((e) => [e.typeId, e.amplifier, e.duration]));
    }
    // A weaker effect on a stronger one
    for (const [amp, ticks] of [[1, 200], [0, 2400], [1, 100], [1, 300], [2, 50]]) {
        player.addEffect("strength", ticks, { amplifier: amp });
        t.log("strength", amp, ticks, "gives", player.getEffect("strength")?.amplifier, player.getEffect("strength")?.duration);
    }
}, { ticks: 900 });
