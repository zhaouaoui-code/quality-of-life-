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

const WARES = ["minecraft:emerald", `${Q}light_roast_coffee`, `${Q}mid_roast_coffee`, `${Q}dark_roast_coffee`, `${Q}coffee_sapling`, `${Q}light_roast_beans`, `${Q}mid_roast_beans`, `${Q}dark_roast_beans`, `${Q}pan`, `${Q}french_press`, `${Q}coffee_berries`, "minecraft:bread", "minecraft:wheat", "minecraft:carrot", "minecraft:potato", "minecraft:beetroot"];
const shown = (e) => WARES.filter((item) => { e.addTag("asked"); const n = e.dimension.runCommand(`testfor @e[tag=asked,hasitem={item=${item},location=slot.weapon.mainhand}]`).successCount; e.removeTag("asked"); return n; }).join();
world.beforeEvents.playerInteractWithEntity.subscribe(({ player, target, itemStack, cancel }) => console.info(`[TEST] note EVENT before ${player.name} ${target.typeId} ${itemStack?.typeId} ${cancel}`));
world.afterEvents.playerInteractWithEntity.subscribe(({ player, target, itemStack }) => console.info(`[TEST] note EVENT after ${player.name} ${target.typeId} ${itemStack?.typeId}`));

for (const [who, place] of [["fresh", 0], ["villager", 1], ["rosa", 2]]) test(`X trades ${who}`, async (t) => {
    const player = t.player(0, 0, 3);
    if (place === 2) world.structureManager.place("mystructure:sold_out_barista", t.dimension, t.at(0, 0, 0), { includeEntities: true });
    const one = place === 2 ? t.entities(BARISTA)[0] : t.spawn(place ? "minecraft:villager_v2" : BARISTA, 0, 0, 0);
    if (place === 1) { t.set(0, 0, -2, "minecraft:composter"); }
    await t.wait(110);
    player.lookAtEntity(one);
    const see = async (when) => {
        for (const [item, amount] of [["minecraft:emerald", 30], ["minecraft:wheat", 40], [`${Q}coffee_berries`, 30], [`${Q}mid_roast_beans`, 30], ["minecraft:dirt", 1]]) {
            t.hold(player, item, amount);
            const all = [];
            for (let i = 0; i < 8; i++) { await t.wait(10); all.push(shown(one)); }
            t.log(when, item, amount, "shows", all.join("|"), "looks", r(one.getRotation().y));
        }
    };
    await see("first");
    if (place === 2) {
        t.log("sold", await look(t, one));
        one.triggerEvent(`${Q}get_supplies`);
        await t.wait(40);
        one.triggerEvent(`${Q}got_supplies`);
        await t.wait(5);
        t.log("sold after supplies", await look(t, one));
        await see("supplied");
    }
    t.hold(player, "minecraft:emerald", 30);
    t.log("click", player.interactWithEntity(one));
    await t.wait(10);
    await see("after the click");
}, { ticks: 2400 });

test("X bucket", async (t) => {
    const player = t.player(0, 0, 3);
    const one = t.spawn(BARISTA, 0, 0, 0);
    await t.wait(110);
    for (const item of [undefined, "minecraft:bucket", "minecraft:emerald"]) {
        if (item) t.hold(player, item); else player.getComponent("minecraft:inventory").container.setItem(0, undefined);
        await t.wait(3);
        t.log(item, "interactWithEntity", player.interactWithEntity(one));
        await t.wait(5);
        player.teleport(t.at(0.5, 0, 2), { facingLocation: one.getHeadLocation() });
        await t.wait(3);
        t.log(item, "interact", player.interact(), player.getEntitiesFromViewDirection().map((e) => e.entity.typeId));
        await t.wait(5);
    }
}, { ticks: 1400 });

for (const [which, place] of [["e", "stroll"], ["f", "stroll"], ["g", "stroll"], ["h", "stroll"], ["e", "work"], ["h", "work"]]) test(`X walks ${which} ${place}`, async (t) => {
    if (place === "work") world.structureManager.place(`${Q}cafe`, t.dimension, t.at(-4, -1, -3), { includeEntities: false });
    if (place === "work") t.fill(-1, 0, 1, -1, 0, 1, "minecraft:air");
    t.player(1, 0, 9);
    const one = t.spawn(BARISTA + "_" + which, -1, 0, 1);
    await t.wait(20);
    one.triggerEvent(Q + place);
    for (let part = 0; part < 8; part++) {
        if (part === 3) one.teleport(place === "work" ? t.at(0, 0, 0) : t.at(14, 0, 1));
        if (part === 6) one.triggerEvent(Q + place);
        const where = {};
        for (let i = 0; i < 40; i++) { await t.wait(10); const { x, z } = t.relative(one.location); const key = `${Math.floor(x)},${Math.floor(z)}`; where[key] = (where[key] ?? 0) + 1; }
        t.log("part", part, JSON.stringify(where), short(t.relative(one.location)));
    }
}, { ticks: 3600 });
