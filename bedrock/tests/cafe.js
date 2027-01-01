// The cafe and its barista.
import { BlockVolume, GameMode, ItemStack, StructureRotation, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", BARISTA = `${Q}barista`;
const r = (n) => Math.round(n * 100) / 100;
const short = (v) => v && [r(v.x), r(v.y), r(v.z)];
const about = (e) => ({ id: e.id, at: short(e.location), name: e.nameTag, health: e.getComponent("minecraft:health")?.currentValue, family: ["villager", "barista"].filter((f) => e.getComponent("minecraft:type_family")?.hasTypeFamily(f)),
    home: short(e.getDynamicProperty(`${Q}home`)), work: e.getDynamicProperty(`${Q}at_work`) });
const look = async (t, e) => { e.triggerEvent(`${Q}examine`); await t.wait(2); return e.getProperty(`${Q}sold_out`); };
const TYPES = ["coffee_fence_gate", "coffee_door", "coffee_stairs", "french_press", "pan", "stripped_coffee_log", "coffee_fence", "coffee_log"].map((n) => Q + n).concat("minecraft:glass_pane", "minecraft:jungle_wall_sign", "minecraft:jungle_shelf", "minecraft:chest", "minecraft:campfire", "minecraft:furnace");

test("X four ways", async (t) => {
    let i = 0;
    for (const rotation of [StructureRotation.None, StructureRotation.Rotate90, StructureRotation.Rotate180, StructureRotation.Rotate270]) {
        const at = t.at(-30 + 16 * i++, -1, 0);
        world.structureManager.place(`${Q}cafe`, t.dimension, at, { rotation, includeEntities: true });
        await t.wait(2);
        for (const type of TYPES) for (const p of t.dimension.getBlocks(new BlockVolume(at, { x: at.x + 9, y: at.y + 6, z: at.z + 9 }), { includeTypes: [type] }).getBlockLocationIterator()) {
            const b = t.dimension.getBlock(p);
            t.log(rotation, type.split(":")[1], [p.x - at.x, p.y - at.y, p.z - at.z], Object.entries(b.permutation.getAllStates()).map(([k, v]) => `${k.split(":").at(-1)}=${v}`).join(" "), b.hasScheduledNamedTick?.(`${Q}dry`) ?? "");
        }
    }
    await t.wait(120);
    t.log("baristas", t.entities(BARISTA).map((e) => [about(e), short(t.relative(e.location))]));
}, { ticks: 800 });

const shown = (e) => { const s = e.getComponent("minecraft:equippable")?.getEquipment("Mainhand"); return s && `${s.amount} ${s.typeId}`; };
world.beforeEvents.playerInteractWithEntity.subscribe(({ player, target, itemStack, cancel }) => console.info(`[TEST] note EVENT before ${player.name} ${target.typeId} ${itemStack?.typeId} ${cancel}`));
world.afterEvents.playerInteractWithEntity.subscribe(({ player, target, itemStack }) => console.info(`[TEST] note EVENT after ${player.name} ${target.typeId} ${itemStack?.typeId}`));

test("X jigsaw", async (t) => {
    for (let i = 0; i < 4; i++) {
        const at = t.at(-34 + 20 * i, 160, 0);
        t.log("placed", world.structureManager.placeJigsawStructure(`${Q}cafe`, t.dimension, at, { ignoreStartHeight: true, includeEntities: true }));
    }
    await t.wait(120);
    t.log("baristas", t.dimension.getEntities({ type: BARISTA, location: t.at(0, 160, 0), maxDistance: 80 }).map((e) => [about(e), short(t.relative(e.location))]));
    const all = new BlockVolume(t.at(-45, 158, -12), t.at(45, 170, 12));
    t.log("doors", [...t.dimension.getBlocks(all, { includeTypes: [`${Q}coffee_door`, `${Q}pan`, `${Q}french_press`] }, true).getBlockLocationIterator()].map((p) => { const b = t.dimension.getBlock(p); return [short(t.relative(p)), b.typeId, Object.values(b.permutation.getAllStates()).join(), b.hasScheduledNamedTick?.(`${Q}dry`)]; }));
}, { ticks: 800 });

test("X trades", async (t) => {
    const player = t.player(0, 0, 3);
    const one = t.spawn(BARISTA, 0, 0, 0);
    await t.wait(110);
    for (const [item, amount] of [["minecraft:emerald", 10], [`${Q}coffee_berries`, 12], [`${Q}coffee_berries`, 3], [`${Q}mid_roast_beans`, 20], ["minecraft:dirt", 1]]) {
        t.hold(player, item, amount);
        for (let i = 0; i < 4; i++) { await t.wait(20); t.log("fresh sees", item, amount, "shows", shown(one)); }
    }
    t.hold(player, "minecraft:emerald", 10);
    t.log("click", player.interactWithEntity(one));
    await t.wait(10);
    player.teleport(t.at(0.5, 0, 2), { facingLocation: one.getHeadLocation() });
    await t.wait(3);
    t.log("crosshair", player.getEntitiesFromViewDirection().map((e) => e.entity.typeId), player.interact());
    await t.wait(10);
    t.log("sold", await look(t, one));
}, { ticks: 1200 });

test("X supplies", async (t) => {
    const player = t.player(0, 0, 3);
    world.structureManager.place("mystructure:sold_out_barista", t.dimension, t.at(0, 0, 0), { includeEntities: true });
    await t.wait(110);
    const [rosa] = t.entities(BARISTA);
    for (const item of ["minecraft:emerald", `${Q}mid_roast_beans`]) { t.hold(player, item, 20); for (let i = 0; i < 3; i++) { await t.wait(20); t.log("rosa sees", item, "shows", shown(rosa)); } }
    t.log("sold", await look(t, rosa));
    rosa.triggerEvent(`${Q}get_supplies`);
    for (let i = 0; i < 6; i++) { await t.wait(20); t.log("supplied", i, await look(t, rosa), shown(rosa)); }
    rosa.triggerEvent(`${Q}got_supplies`);
    await t.wait(5);
    t.log("supplied", await look(t, rosa));
    for (const item of ["minecraft:emerald", `${Q}mid_roast_beans`]) { t.hold(player, item, 20); for (let i = 0; i < 3; i++) { await t.wait(20); t.log("rosa sees", item, "shows", shown(rosa)); } }
}, { ticks: 1200 });

test("X bucket", async (t) => {
    const player = t.player(0, 0, 3);
    world.structureManager.place("mystructure:sold_out_barista", t.dimension, t.at(0, 0, 0), { includeEntities: true });
    await t.wait(110);
    const rosa = t.entities(BARISTA)[0];
    rosa.getComponent("minecraft:health").setCurrentValue(13);
    t.log("rosa", about(rosa), await look(t, rosa));
    t.hold(player, "minecraft:bucket");
    player.teleport(t.at(0.5, 0, 2), { facingLocation: rosa.getHeadLocation() });
    await t.wait(5);
    t.log("interact", player.interact());
    await t.wait(5);
    if (t.held(player)?.typeId === "minecraft:bucket") t.log("interactWithEntity", player.interactWithEntity(rosa));
    await t.wait(5);
    t.log("held", t.held(player)?.typeId, t.held(player)?.getLore(), t.held(player)?.getDynamicPropertyIds(), "left", t.entities(BARISTA, 500).map((e) => e.nameTag));
    t.log("structures", world.structureManager.getWorldStructureIds?.());
    await t.wait(10);
    t.log("put down", player.useItemOnBlock(t.held(player), t.at(8, -1, 3), "Up"));
    await t.wait(5);
    const again = t.entities(BARISTA)[0];
    t.log("again", again && about(again), again && await look(t, again), t.held(player)?.typeId, "structures", world.structureManager.getWorldStructureIds?.());
    for (let i = 0; i < 10; i++) { await t.wait(60); t.log("walks", again && short(t.relative(again.location))); }
}, { ticks: 1400 });

test("X home", async (t) => {
    t.player(0, 0, 9);
    const one = t.spawn(BARISTA, 0, 0, 0);
    await t.wait(110);
    for (const [x, event] of [[14, undefined], [-14, "stroll"]]) {
        one.teleport(t.at(x, 0, 0));
        if (event) { one.triggerEvent(`${Q}move_out`); one.triggerEvent(`${Q}${event}`); }
        for (let i = 0; i < 12; i++) { await t.wait(40); t.log("home", x, event ?? "", short(t.relative(one.location))); }
    }
}, { ticks: 1400 });

test("X cafe", async (t) => {
    world.structureManager.place(`${Q}cafe`, t.dimension, t.at(-4, -1, -3), { includeEntities: true });
    t.player(1, 0, 9);
    await t.wait(110);
    const [one] = t.entities(BARISTA);
    const where = {};
    for (let i = 0; i < 100; i++) { await t.wait(20); const { x, z } = t.relative(one.location); const key = `${Math.floor(x)},${Math.floor(z)}`; where[key] = (where[key] ?? 0) + 1; }
    t.log("where", where, about(one));
    t.log("light", [-2, 0, 2].map((z) => [-2, 0, 2].map((x) => t.dimension.getLightLevel(t.at(x, 0, z)))), "roof", [-3, -1, 0, 1, 2].map((z) => [-4, -2, 0, 2, 4].map((x) => t.dimension.getLightLevel(t.at(x, 4, z)))));
}, { ticks: 2400 });
