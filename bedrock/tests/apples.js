// Purest iron apples. For now it only looks at what the game tells about chests, vaults and horses.
import { BlockPermutation, Direction, ItemStack, StructureSaveMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const TABLES = "abandoned_mineshaft ancient_city bastion_hoglin_stable bastion_other bastion_treasure desert_pyramid igloo_chest monster_room ruined_portal simple_dungeon stronghold_corridor trial_chambers/reward_ominous_rare trial_chambers/reward_ominous_unique trial_chambers/reward_unique underwater_ruin_big woodland_mansion".split(" ");
const boxOf = (block) => block.getComponent("minecraft:inventory")?.container;
const inside = (box) => box && Array.from({ length: box.size }, (_, i) => box.getItem(i)).filter(Boolean).map((s) => `${s.typeId.replace("minecraft:", "")}*${s.amount}`);
const short = (box) => box && `size ${box.size} empty ${box.emptySlotsCount} ${inside(box).join(",")}`;
/** Whether two stacks are the same for the game. */
function same(a, b) {
    const bundle = new ItemStack("minecraft:bundle"), box = bundle.getComponent("minecraft:inventory").container;
    box.setItem(0, a);
    return box.contains(b);
}

test("tables", async (t) => {
    const loot = world.getLootTableManager();
    for (const name of [...TABLES, "trial_chambers/reward", "trial_chambers/reward_ominous"]) {
        const table = loot.getLootTable(`chests/${name}`);
        if (!table) { t.log(name, "none"); continue; }
        const count = {};
        for (let i = 0; i < 1000; i++) for (const s of loot.generateLootFromTable(table) ?? []) if (/golden_apple/.test(s.typeId)) count[s.typeId] = (count[s.typeId] ?? 0) + s.amount;
        t.log(name, table.path, count);
        await t.wait(1);
    }
    for (const id of ["minecraft:golden_apple", "minecraft:enchanted_golden_apple"]) {
        const s = new ItemStack(id);
        t.log(id, s.getTags(), s.maxAmount, s.localizationKey, s.weight, s.getComponents().map((c) => c.typeId), JSON.stringify({ ...s.getComponent("minecraft:food") }), s.getComponent("minecraft:food")?.nutrition, s.getComponent("minecraft:food")?.saturationModifier, s.getComponent("minecraft:food")?.canAlwaysEat, s.getComponent("minecraft:compostable")?.compostingChance);
    }
}, { ticks: 1200 });

test("chests", async (t) => {
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-15, 0, 3));
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-15, 0, 9));
    world.structureManager.place("mystructure:apple_chests_seed", t.dimension, t.at(-15, 3, 9));
    world.structureManager.place("mystructure:apple_chests_seed", t.dimension, t.at(-15, 6, 9));
    await t.wait(3);
    const player = t.player(0, 0, 1), block = t.block(-5, 0, 3);
    const notes = [];
    const a = world.beforeEvents.playerInteractWithBlock.subscribe((e) => {
        if (e.player.id !== player.id) return;
        let text;
        try {
            const stack = e.block.getItemStack(1, true);
            text = `${short(boxOf(e.block))} stack ${stack?.typeId} lore ${stack?.getLore()}`;
        } catch (error) { text = `${error}`; }
        const tick = system.currentTick, place = e.block;
        notes.push(`before ${tick} ${text}`);
        system.run(() => notes.push(`run ${system.currentTick} ${short(boxOf(place))}`));
    });
    const b = world.afterEvents.playerInteractWithBlock.subscribe((e) => void (e.player.id === player.id && notes.push(`after ${system.currentTick} ${short(boxOf(e.block))}`)));
    t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(a), () => world.afterEvents.playerInteractWithBlock.unsubscribe(b));
    // Are unopened ones different from empty ones?
    t.set(0, 0, 6, "minecraft:chest");
    const unopened = block.getItemStack(1, true), other = t.block(-5, 0, 9).getItemStack(1, true), another = t.block(-3, 0, 9).getItemStack(1, true), empty = t.block(0, 0, 6).getItemStack(1, true), plain = new ItemStack("minecraft:chest");
    for (const [name, x, y] of [["unopened and plain", unopened, plain], ["empty and plain", empty, plain], ["unopened and empty", unopened, empty], ["unopened and the same table", unopened, other], ["unopened and another table", unopened, another],
        ["seeds", t.block(-5, 3, 9).getItemStack(1, true), t.block(-5, 6, 9).getItemStack(1, true)], ["seed and none", t.block(-5, 3, 9).getItemStack(1, true), other]]) {
        try { t.log(name, "stackable", x.isStackableWith(y), "contained", same(x, y)); } catch (error) { t.log(name, `${error}`); }
    }
    t.log("reading", short(boxOf(block)), "again", short(boxOf(block)));
    // A copy from before it is opened
    try {
        const copy = world.structureManager.createFromWorld("quality_of_life:test_chest", t.dimension, t.at(-5, 0, 3), t.at(-5, 0, 3), { includeEntities: false, saveMode: StructureSaveMode.Memory });
        for (let i = 0; i < 4; i++) world.structureManager.place(copy, t.dimension, t.at(-6 + 2 * i, 0, 5));
        world.structureManager.delete(copy);
    } catch (error) { t.log("copy", `${error}`); }
    const open = async (x, y, z) => {
        player.teleport(t.at(x + 0.5, y, z + 1.5));
        await t.wait(4);
        notes.length = 0;
        const used = player.interactWithBlock(t.at(x, y, z), Direction.South);
        const now = `now ${short(boxOf(t.block(x, y, z)))}`;
        await t.wait(4);
        t.log("opened", x, y, z, used, now, notes);
    };
    await open(-5, 0, 3);
    for (let i = 0; i < 4; i++) await open(-6 + 2 * i, 0, 5);
    await open(0, 0, 6);
    for (const x of [-15, -13, -11, 1]) await open(x, 0, 3);
    for (const y of [3, 6]) {
        for (const x of [-7, -5, -3]) t.set(x, y - 1, 10, "minecraft:glass");
        for (const x of [-7, -5, -3]) await open(x, y, 9);
    }
}, { ticks: 1200 });

test("chests that break or are emptied", async (t) => {
    world.structureManager.place("mystructure:apple_chests", t.dimension, t.at(-15, 1, 0));
    await t.wait(3);
    const player = t.player(0, 0, 2), seen = [];
    const spawned = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        if (entity.isValid && entity.typeId === "minecraft:item" && Math.abs(entity.location.z - t.origin.z) < 30 && Math.abs(entity.location.x - t.origin.x) < 40) seen.push(`${system.currentTick} ${entity.getComponent("minecraft:item").itemStack.typeId} ${JSON.stringify(t.relative(entity.location))} ${JSON.stringify(entity.getVelocity())}`);
    });
    const broken = world.beforeEvents.playerBreakBlock.subscribe((e) => void (e.player.id === player.id && seen.push(`before break ${system.currentTick} ${short(boxOf(e.block))}`)));
    const after = world.afterEvents.playerBreakBlock.subscribe((e) => void (e.player.id === player.id && seen.push(`after break ${system.currentTick}`)));
    const blast = world.beforeEvents.explosion.subscribe((e) => void seen.push(`explosion ${system.currentTick} ${e.getImpactedBlocks().filter((b) => b.typeId === "minecraft:chest").map((b) => short(boxOf(b)))}`));
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(spawned), () => world.beforeEvents.playerBreakBlock.unsubscribe(broken), () => world.afterEvents.playerBreakBlock.unsubscribe(after), () => world.beforeEvents.explosion.unsubscribe(blast));
    // A hopper below one
    t.set(3, 0, 0, "minecraft:hopper", { facing_direction: 0 });
    player.teleport(t.at(-3.5, 1, 1.5));
    await t.wait(5);
    t.log("break", player.breakBlock(t.at(-3, 1, 0), Direction.South));
    await t.wait(80);
    t.log("broken by hand", t.block(-3, 1, 0).typeId, seen.splice(0));
    t.dimension.runCommand(`setblock ${t.origin.x - 5} ${t.origin.y + 1} ${t.origin.z} air destroy`);
    await t.wait(3);
    t.log("setblock destroy", seen.splice(0));
    t.dimension.createExplosion(t.at(-14.5, 1.5, 1.5), 3, { breaksBlocks: true });
    await t.wait(3);
    t.log("explosion", seen.splice(0));
    await t.wait(60);
    t.log("hopper", short(boxOf(t.block(3, 0, 0))), "chest above it", short(boxOf(t.block(3, 1, 0))));
}, { ticks: 800 });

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
    for (let i = 0; i < 8 && carts[1].isValid; i++) {
        player.attackEntity(carts[1]);
        await t.wait(8);
    }
    t.log("broken cart", carts[1].isValid, seen);
}, { ticks: 800 });

test("vault", async (t) => {
    for (const [i, ominous] of [false, true].entries()) t.set(4 * i, 0, 3, "minecraft:vault", { ominous });
    t.log("states", t.block(0, 0, 3).permutation.getAllStates());
    const player = t.player(0, 0, 1), seen = [];
    const spawned = world.afterEvents.entitySpawn.subscribe(({ entity }) => void (entity.isValid && entity.typeId === "minecraft:item" && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 30 && seen.push(`${system.currentTick} ${entity.getComponent("minecraft:item").itemStack.typeId}*${entity.getComponent("minecraft:item").itemStack.amount} ${JSON.stringify(t.relative(entity.location))} ${JSON.stringify(entity.getVelocity())}`)));
    const b = world.afterEvents.playerInteractWithBlock.subscribe((e) => void (e.player.id === player.id && seen.push(`after ${system.currentTick} ${e.beforeItemStack?.typeId} ${e.itemStack?.typeId} ${JSON.stringify(e.block.permutation.getAllStates())}`)));
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(spawned), () => world.afterEvents.playerInteractWithBlock.unsubscribe(b));
    for (const [i, key] of ["minecraft:trial_key", "minecraft:ominous_trial_key"].entries()) {
        player.teleport(t.at(4 * i + 0.5, 0, 1.5));
        player.setItem(new ItemStack(key, 2), 0, true);
        await t.wait(40);
        t.log("state", t.block(4 * i, 0, 3).permutation.getAllStates());
        t.log("used", player.useItemInSlotOnBlock(0, t.at(4 * i, 0, 3), Direction.North));
        for (let n = 0; n < 12; n++) {
            await t.wait(20);
            seen.push(`${system.currentTick} ${t.block(4 * i, 0, 3).permutation.getState("vault_state")}`);
        }
        t.log(key, seen.splice(0));
    }
}, { ticks: 900 });

test("horses", async (t) => {
    const player = t.player(0, 0, 0), notes = [];
    t.fill(-12, 0, -12, 12, 1, -12, "minecraft:glass"), t.fill(-12, 0, 12, 12, 1, 12, "minecraft:glass"), t.fill(-12, 0, -12, -12, 1, 12, "minecraft:glass"), t.fill(12, 0, -12, 12, 1, 12, "minecraft:glass");
    const b = world.afterEvents.playerInteractWithEntity.subscribe((e) => void (e.player.id === player.id && notes.push(`${system.currentTick} after ${e.target.typeId} ${e.beforeItemStack?.amount} ${e.itemStack?.amount}`)));
    const s = world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => void (entity.isValid && /horse|mule|donkey|xp/.test(entity.typeId) && Math.hypot(entity.location.x - t.origin.x, entity.location.z - t.origin.z) < 30 && notes.push(`${system.currentTick} spawned ${entity.typeId} ${cause} baby ${entity.hasComponent("minecraft:is_baby")}`)));
    t.cleanup.push(() => world.afterEvents.playerInteractWithEntity.unsubscribe(b), () => world.afterEvents.entitySpawn.unsubscribe(s));
    const tell = (h) => ({ type: h.typeId, health: [h.getComponent("minecraft:health")?.currentValue, h.getComponent("minecraft:health")?.effectiveMax, h.getComponent("minecraft:health")?.defaultValue], speed: [h.getComponent("minecraft:movement")?.currentValue, h.getComponent("minecraft:movement")?.defaultValue, h.getComponent("minecraft:movement")?.effectiveMax],
        variant: h.getComponent("minecraft:variant")?.value, mark: h.getComponent("minecraft:mark_variant")?.value, all: h.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" ") });
    const a = t.spawn("minecraft:horse<minecraft:spawn_tame_adult>", 2, 0, 2), c = t.spawn("minecraft:horse<minecraft:spawn_tame_adult>", 4, 0, 2);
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

test("zombie villagers", async (t) => {
    t.dimension.runCommand("time set 18000");
    const player = t.player(0, 0, 0);
    const list = ["minecraft:golden_apple", "minecraft:enchanted_golden_apple", "event", "not weak"].map((how, i) => ({ how, mob: t.spawn("minecraft:zombie_villager_v2", 4 * i - 6, 0, 5) }));
    for (const { how, mob } of list) {
        if (how !== "not weak") mob.addEffect("weakness", 2400);
        mob.addEffect("slowness", 2400, { amplifier: 10 });
    }
    await t.wait(5);
    for (const { how, mob } of list) {
        if (how === "event" || how === "not weak") mob.triggerEvent("villager_converted");
        else {
            player.setItem(new ItemStack(how, 3), 0, true);
            player.teleport({ x: mob.location.x, y: mob.location.y, z: mob.location.z - 1.5 });
            await t.wait(3);
            t.log(how, player.interactWithEntity(mob), t.held(player)?.amount);
        }
        await t.wait(5);
        t.log(how, mob.getEffects().map((e) => [e.typeId, e.amplifier, e.duration]), mob.getComponents().map((c) => c.typeId.replace("minecraft:", "")).join(" "));
    }
}, { ticks: 400, alone: true });
