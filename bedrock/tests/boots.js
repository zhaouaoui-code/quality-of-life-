import { BlockPermutation, Direction, EnchantmentType, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const BOOTS = Q + "purest_iron_boots", IRON = "minecraft:iron_boots";
const press = (player) => system.sendScriptEvent(`${Q}boots_press`, player.name);
const round = (n) => Math.round(n * 1000) / 1000;
const speed = (e) => { const { x, y, z } = e.getVelocity(); return [round(x), round(y), round(z)]; };
const place = (t, e) => { const { x, y, z } = t.relative(e.location); return [round(x), round(y), round(z)]; };

/** A lake of three blocks of water, as high as the ground. */
function lake(t, x1, z1, x2, z2, type = "minecraft:water") {
    t.fill(x1, -3, z1, x2, -1, z2, type);
}

/** Runs from -15 to the lake at 0 and jumps at its bank, and presses again whenever it is that close to the water. */
async function cross(t, player, { at = 0.3, presses = 2, sprint = true, each = () => {} } = {}) {
    player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
    await t.wait(12);
    player.isSprinting = sprint;
    player.move(0, 1, 1);
    await t.until(() => t.relative(player.location).z > -0.5, 200, "runs to the bank");
    player.jump();
    const way = [], tops = [];
    let pressed = 0, top = -9;
    for (let i = 0; i < 100; i++) {
        await t.wait(1);
        const [, y, z] = place(t, player), [, vy, vz] = speed(player);
        top = Math.max(top, y);
        way.push(`${y}/${z} ${vy}/${vz}${player.isSprinting ? "s" : ""}${player.isOnGround ? "g" : ""}${player.isInWater ? "w" : ""}`);
        if (i > 2 && vy < 0 && y < at && pressed < presses && !player.isInWater) {
            press(player);
            pressed++;
            tops.push(top);
            top = -9;
            way.push("PRESS");
        }
        each(i);
        if (i > 2 && (player.isInWater || player.isOnGround)) break;
    }
    tops.push(top);
    player.stopMoving();
    player.isSprinting = false;
    return { far: t.relative(player.location).z, tops, way };
}

test("research: buttons", async (t) => {
    const player = t.player(0, 0, 0);
    const events = [];
    const note = world.afterEvents.playerButtonInput.subscribe((e) => { if (e.player.id === player.id) events.push(`${e.button} ${e.newButtonState}`); });
    t.cleanup.push(() => world.afterEvents.playerButtonInput.unsubscribe(note));
    await t.wait(10);
    t.log("jump", player.jump(), speed(player), player.isOnGround, player.getAABB());
    for (let i = 0; i < 14; i++) { await t.wait(1); t.log(i, speed(player), place(t, player), player.isOnGround, player.isJumping); }
    for (const [name, ...args] of [["north", 0, 1], ["west", 1, 0]]) { player.move(...args, 1); await t.wait(6); t.log("move", name, args, player.inputInfo.getMovementVector(), speed(player), player.getRotation()); player.stopMoving(); await t.wait(5); }
    for (const [name, ...args] of [["forward", 0, 1], ["left", 1, 0]]) { player.moveRelative(...args, 1); await t.wait(6); t.log("relative", name, args, player.inputInfo.getMovementVector(), speed(player), player.getRotation()); player.stopMoving(); await t.wait(5); }
    t.log("events", events);
});

test("research: crossing", async (t) => {
    lake(t, -6, 0, 6, 25);
    const player = t.player(0, 0, -15);
    await t.wait(10);
    for (const sprint of [true, false]) {
        t.wear(player, "Feet", IRON);
        t.log("without", sprint, await cross(t, player, { sprint }));
        t.wear(player, "Feet", BOOTS);
        for (const at of [0.05, 0.3, 0.8]) t.log("with", sprint, at, await cross(t, player, { sprint, at }));
    }
}, { ticks: 1500 });

test("research: what is below", async (t) => {
    const player = t.player(8, 0, 8);
    await t.wait(5);
    const from = t.at(0.5, 2.3, 0.5);
    const look = async (name) => {
        await t.wait(3);
        const block = t.block(0, 0, 0), ray = (passable, liquid) => {
            const hit = t.dimension.getBlockFromRay(from, { x: 0, y: -1, z: 0 }, { maxDistance: 6, includePassableBlocks: passable, includeLiquidBlocks: liquid });
            return hit ? [hit.block.typeId.slice(10), t.relative(hit.block.location).y, hit.face, round(hit.faceLocation.y)].join(" ") : "nothing";
        };
        t.log(name, block.typeId, { liquid: block.isLiquid, logged: block.isWaterlogged, solid: block.isSolid, air: block.isAir }, block.permutation.getAllStates(), "none", ray(false, false), "liquid", ray(false, true), "both", ray(true, true));
    };
    await look("ground");
    t.fill(-1, 0, -1, 1, 0, 1, "minecraft:stone");
    for (const [type, states] of [["water"], ["seagrass"], ["kelp"], ["bubble_column"], ["ice"], ["lava"], ["air"], ["short_grass"], ["web"], ["snow_layer"], ["carpet"], ["sea_pickle"], ["tube_coral"]]) {
        try { t.set(0, 0, 0, `minecraft:${type}`, states); } catch (error) { t.log(type, String(error)); continue; }
        if (type !== "ice" && type !== "lava") try { t.block(0, 0, 0).setWaterlogged(true); } catch { /* it can't be */ }
        await look(type);
    }
    for (const [type, states] of [["oak_slab", { "minecraft:vertical_half": "bottom" }], ["oak_slab", { "minecraft:vertical_half": "top" }], ["oak_fence"], ["iron_chain"], ["oak_stairs"], ["standing_sign"], ["oak_leaves"]]) {
        try { t.set(0, 0, 0, `minecraft:${type}`, states); t.block(0, 0, 0).setWaterlogged(true); } catch (error) { t.log(type, String(error)); continue; }
        await look(`${type} ${JSON.stringify(states ?? "")}`);
    }
    t.set(0, 0, 0, "minecraft:water");
    t.set(0, 1, 0, "minecraft:waterlily");
    await look("lily pad");
    t.set(0, 1, 0, "minecraft:air");
    t.set(0, 1, 0, "minecraft:flowing_water", { liquid_depth: 3 });
    await look("flowing");
    t.log("above", t.block(0, 1, 0).typeId, t.block(0, 1, 0).permutation.getAllStates());
});

test("research: floating", async (t) => {
    t.fill(-3, 0, -3, 3, 4, 3, "minecraft:stone");
    t.fill(-2, 0, -2, 2, 3, 2, "minecraft:water");
    const player = t.player(0, 3, 0);
    t.wear(player, "Feet", BOOTS);
    const state = () => [place(t, player), speed(player), round(t.relative(player.getHeadLocation()).y), player.isInWater, player.isSwimming, player.isOnGround].join(" ");
    for (let i = 0; i < 30; i++) { await t.wait(1); if (i % 3 === 0) t.log("sinks", i, state()); }
    for (const from of [2.0, 2.4, 2.6, 2.8, 3.2, 3.7]) {
        player.teleport(t.at(0.5, from, 0.5));
        await t.wait(1);
        player.clearVelocity();
        press(player);
        const way = [];
        for (let i = 0; i < 24; i++) { await t.wait(1); way.push(`${place(t, player)[1]}${player.isInWater ? "w" : ""}`); }
        t.log("press at", from, way);
        player.teleport(t.at(6.5, 0, 6.5));
        await t.wait(5);
    }
    player.teleport(t.at(0.5, 2, 0.5));
    await t.wait(2);
    player.swim();
    await t.wait(3);
    t.log("swims", state());
    t.log("jump in water", player.jump(), state());
    await t.wait(2);
    t.log("later", state());
}, { ticks: 800 });

test("research: hunger, flying and pushes", async (t) => {
    const player = t.player(0, 0, 0), need = (name) => player.getComponent(`minecraft:player.${name}`);
    await t.wait(10);
    for (const name of ["exhaustion", "saturation", "hunger"]) t.log(name, need(name).currentValue, need(name).effectiveMin, need(name).effectiveMax);
    for (const value of [3.9, 4, 4.2]) { need("exhaustion").setCurrentValue(value); await t.wait(3); t.log("exhaustion", value, ["exhaustion", "saturation", "hunger"].map((name) => need(name).currentValue)); }
    player.setGameMode(GameMode.Creative);
    await t.wait(2);
    try { t.log("fly", player.fly(), player.isFlying); await t.wait(2); t.log("flies", player.isFlying, place(t, player)); player.stopFlying(); t.log("stopped", player.isFlying); } catch (error) { t.log(String(error)); }
    player.setGameMode(GameMode.Survival);
    for (const armor of [undefined, "netherite"]) {
        for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"]]) if (armor) t.wear(player, slot, `minecraft:${armor}_${piece}`);
        player.teleport(t.at(0.5, 0, 0.5));
        await t.wait(10);
        player.applyKnockback({ x: 0, z: 1 }, 0.42);
        const now = speed(player), way = [];
        for (let i = 0; i < 12; i++) { await t.wait(1); way.push(place(t, player).slice(1).join("/")); }
        t.log("knockback", armor, now, way);
    }
});

test("research: the item", async (t) => {
    for (const item of [BOOTS, IRON]) {
        const stack = new ItemStack(item), able = stack.getComponent("minecraft:enchantable"), durability = stack.getComponent("minecraft:durability");
        const can = ["protection", "fire_protection", "blast_protection", "projectile_protection", "feather_falling", "depth_strider", "frost_walker", "soul_speed", "swift_sneak", "respiration", "aqua_affinity", "thorns", "unbreaking", "mending", "binding", "vanishing", "sharpness"].filter((name) => able.canAddEnchantment({ type: new EnchantmentType(name), level: 1 }));
        t.log(item, can, able.slots, durability.maxDurability, [0, 1, 2, 3].map((level) => durability.getDamageChance(level)), stack.getTags(), stack.getComponents().map((c) => c.typeId));
    }
    const player = t.player(0, 0, 2);
    const stand = t.spawn("minecraft:armor_stand", 4, 0, 0);
    await t.wait(10);
    for (const [name, x, z] of [["player", 0, 0], ["stand", 4, 2]]) {
        t.set(x, 0, z, "minecraft:dispenser", { facing_direction: x ? 2 : 3 });
        t.block(x, 0, z).getComponent("minecraft:inventory").container.setItem(0, new ItemStack(BOOTS));
        t.set(x + 1, 0, z, "minecraft:redstone_block");
        await t.wait(10);
        const wearer = x ? stand : player;
        t.log("dispenser", name, wearer.getComponent("minecraft:equippable")?.getEquipment(EquipmentSlot.Feet)?.typeId, t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId), t.block(x, 0, z).getComponent("minecraft:inventory").container.getItem(0)?.typeId);
    }
});
