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

test("minecart", async (t) => {
    for (let i = 0; i < 3; i++) world.structureManager.place("mystructure:apple_minecart", t.dimension, t.at(3 * i, 0, 3), { includeEntities: true });
    await t.wait(5);
    const carts = t.entities("minecraft:chest_minecart"), player = t.player(0, 0, 1), notes = [];
    t.log("carts", carts.length, carts.map((c) => short(boxOf(c))));
    if (!carts.length) return;
    const a = world.beforeEvents.playerInteractWithEntity.subscribe((e) => {
        if (e.player.id !== player.id) return;
        notes.push(`before ${system.currentTick} ${short(boxOf(e.target))}`);
        system.run(() => notes.push(`run ${system.currentTick} ${short(boxOf(e.target))}`));
    });
    const b = world.afterEvents.playerInteractWithEntity.subscribe((e) => void (e.player.id === player.id && notes.push(`after ${system.currentTick} ${short(boxOf(e.target))}`)));
    t.cleanup.push(() => world.beforeEvents.playerInteractWithEntity.unsubscribe(a), () => world.afterEvents.playerInteractWithEntity.unsubscribe(b));
    t.log("used", player.interactWithEntity(carts[0]), "now", short(boxOf(carts[0])));
    await t.wait(5);
    t.log("cart", short(boxOf(carts[0])), notes.splice(0));
    const seen = [];
    const spawned = world.afterEvents.entitySpawn.subscribe(({ entity }) => void (entity.isValid && entity.typeId === "minecraft:item" && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 30 && seen.push(`${system.currentTick} ${entity.getComponent("minecraft:item").itemStack.typeId} ${JSON.stringify(t.relative(entity.location))}`)));
    const removed = world.beforeEvents.entityRemove.subscribe((e) => void (e.removedEntity.typeId === "minecraft:chest_minecart" && seen.push(`removed ${system.currentTick} ${short(boxOf(e.removedEntity))}`)));
    const died = world.afterEvents.entityDie.subscribe((e) => void (e.deadEntity?.typeId === "minecraft:chest_minecart" && seen.push(`died ${system.currentTick}`)));
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(spawned), () => world.beforeEvents.entityRemove.unsubscribe(removed), () => world.afterEvents.entityDie.unsubscribe(died));
    player.teleport({ x: carts[1].location.x, y: carts[1].location.y, z: carts[1].location.z - 1.5 });
    await t.wait(5);
    for (let i = 0; i < 12 && carts[1].isValid; i++) {
        player.lookAtEntity(carts[1]);
        seen.push(`hit ${system.currentTick} ${player.attackEntity(carts[1])}`);
        await t.wait(3);
    }
    t.log("broken cart", carts[1].isValid, seen.splice(0));
    carts[2].kill();
    await t.wait(3);
    t.log("killed cart", carts[2].isValid, seen.splice(0));
}, { ticks: 800 });

test("horses", async (t) => {
    const player = t.player(0, 0, 0), notes = [];
    t.fill(-12, 0, -12, 12, 1, -12, "minecraft:glass"), t.fill(-12, 0, 12, 12, 1, 12, "minecraft:glass"), t.fill(-12, 0, -12, -12, 1, 12, "minecraft:glass"), t.fill(12, 0, -12, 12, 1, 12, "minecraft:glass");
    const b = world.afterEvents.playerInteractWithEntity.subscribe((e) => void (e.player.id === player.id && notes.push(`${system.currentTick} after ${e.target.typeId} ${e.beforeItemStack?.amount} ${e.itemStack?.amount}`)));
    const s = world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => void (entity.isValid && /horse|mule|donkey|xp/.test(entity.typeId) && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 30 && notes.push(`${system.currentTick} spawned ${entity.typeId} ${cause} baby ${entity.hasComponent("minecraft:is_baby")}`)));
    t.cleanup.push(() => world.afterEvents.playerInteractWithEntity.unsubscribe(b), () => world.afterEvents.entitySpawn.unsubscribe(s));
    const tell = (h) => ({ type: h.typeId, health: [h.getComponent("minecraft:health")?.currentValue, h.getComponent("minecraft:health")?.effectiveMax, h.getComponent("minecraft:health")?.defaultValue], speed: [h.getComponent("minecraft:movement")?.currentValue, h.getComponent("minecraft:movement")?.defaultValue, h.getComponent("minecraft:movement")?.effectiveMax],
        variant: h.getComponent("minecraft:variant")?.value, mark: h.getComponent("minecraft:mark_variant")?.value, all: h.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" ") });
    const a = t.spawn("minecraft:horse", 2, 0, 2, { spawnEvent: "minecraft:spawn_tame_adult" }), c = t.spawn("minecraft:horse", 4, 0, 2, { spawnEvent: "minecraft:spawn_tame_adult" });
    a.triggerEvent("minecraft:make_white"), c.triggerEvent("minecraft:make_black");
    await t.wait(5);
    t.log("first", tell(a), "second", tell(c));
    t.log("feeds", a.getComponent("minecraft:healable")?.getFeedItems().map((f) => [f.item, f.healAmount]));
    for (const h of [a, c]) {
        h.getComponent("minecraft:health").setCurrentValue(5);
        player.setItem(new ItemStack("minecraft:golden_apple", 10), 0, true);
        for (let i = 0; i < 5; i++) {
            player.teleport({ x: h.location.x + 1.5, y: h.location.y, z: h.location.z });
            await t.wait(3);
            const used = player.interactWithEntity(h);
            await t.wait(12);
            t.log("fed", used, t.held(player)?.amount, tell(h).health);
        }
    }
    const start = system.currentTick;
    for (let i = 0; i < 40; i++) {
        await t.wait(10);
        if (i % 4 === 0) t.log(system.currentTick - start, "apart", Math.hypot(a.location.x - c.location.x, a.location.z - c.location.z).toFixed(2), notes.splice(0));
    }
    const foal = t.entities("minecraft:horse").find((h) => h.hasComponent("minecraft:is_baby"));
    if (foal) {
        t.log("foal", tell(foal), "grows", foal.getComponent("minecraft:ageable")?.duration, foal.getComponent("minecraft:ageable")?.getFeedItems().map((f) => [f.item, f.growth]));
        for (let i = 0; i < 8 && foal.hasComponent("minecraft:is_baby"); i++) {
            player.setItem(new ItemStack("minecraft:golden_apple", 10), 0, true);
            player.teleport({ x: foal.location.x + 1.5, y: foal.location.y, z: foal.location.z });
            await t.wait(3);
            const used = player.interactWithEntity(foal);
            await t.wait(12);
            t.log("fed the foal", used, t.held(player)?.amount, "baby", foal.hasComponent("minecraft:is_baby"), notes.splice(0));
        }
    }
}, { ticks: 1500 });


test("what was made for tests", async (t) => {
    // Can a loot table give a chest that is not opened yet?
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-15, 0, 3));
    await t.wait(3);
    const loot = world.getLootTableManager(), made = loot.generateLootFromTable(loot.getLootTable("quality_of_life/test_chest")) ?? [];
    const real = t.block(-15, 0, 3).getItemStack(1, true);
    t.log("made", made.map((s) => [s.typeId, s.isStackableWith(real), same(s, real), s.getTags()]));
    // May the bar be changed?
    const d = Object.getOwnPropertyDescriptor(ScreenDisplay.prototype, "setActionBar");
    t.log("bar", d, Object.isFrozen(ScreenDisplay.prototype), Object.isExtensible(ScreenDisplay.prototype));
    try {
        const before = ScreenDisplay.prototype.setActionBar;
        ScreenDisplay.prototype.setActionBar = function (text) { t.log("through mine", text); return before.call(this, text); };
        t.player(0, 0, 0).onScreenDisplay.setActionBar("hello");
        ScreenDisplay.prototype.setActionBar = before;
    } catch (error) { t.log("not", `${error}`); }
    const player = t.players[0];
    for (const need of ["hunger", "saturation", "exhaustion"]) { const c = player.getComponent(`minecraft:player.${need}`); t.log(need, c.currentValue, c.effectiveMin, c.effectiveMax, c.defaultValue); }
});
test("hunger", async (t) => {
    // How the game takes food
    const player = t.player(0, 0, 0), of = (need) => player.getComponent(`minecraft:player.${need}`), now = () => ["hunger", "saturation", "exhaustion"].map((n) => Math.round(of(n).currentValue * 100) / 100);
    await t.wait(20);
    for (const [hunger, saturation, exhaustion] of [[20, 5, 3.9], [20, 0.4, 3.9], [10, 0, 3.9], [10, 2, 11], [20, 2, 40]]) {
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
