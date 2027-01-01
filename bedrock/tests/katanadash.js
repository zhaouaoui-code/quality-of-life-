import { EntityDamageCause as Cause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const round = (n) => Math.round(n * 1000) / 1000;
const spot = ({ x, y, z }) => [x, y, z].map(round).join(" ");
const healthOf = (e) => e.getComponent("minecraft:health");

/** Pushes somebody like a dash would, and writes down where they are. */
async function push(t, name, player, { ticks = 6, way = { x: 0, z: 1 }, speed = 7 / 6, up = () => 0, how = "knock", after = 8 } = {}) {
    const start = t.relative(player.location), lines = [];
    for (let i = 0; i < ticks + after; i++) {
        if (i < ticks) {
            if (how !== "bare") player.clearVelocity();
            if (how === "impulse") player.applyImpulse({ x: way.x * speed, y: up(i), z: way.z * speed });
            else player.applyKnockback({ x: way.x * speed / 0.4, z: way.z * speed / 0.4 }, up(i));
        }
        const set = player.getVelocity();
        await t.wait(1);
        const at = t.relative(player.location);
        lines.push(`${i}: set ${spot(set)} | moved ${round(at.x - start.x)} ${round(at.y - start.y)} ${round(at.z - start.z)}${player.isOnGround ? " g" : ""}`);
    }
    t.log(name, "\n" + lines.join("\n"));
}

async function somebody(t, x = 0, y = 0, z = 0, options) {
    const player = t.player(x, y, z, options);
    await t.wait(15);
    player.teleport(t.at(x + 0.5, y, z + 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(5);
    return player;
}

test("probe: flat", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    const back = async (x = 0, y = 0) => { player.clearVelocity(); player.teleport(t.at(x + 0.5, y, -19.5), { rotation: { x: 0, y: 0 } }); await t.wait(10); };
    await push(t, "knock, up 0", player);
    await back();
    await push(t, "knock, up -0.08", player, { up: () => -0.08 });
    await back();
    await push(t, "impulse, up 0", player, { how: "impulse" });
    await back();
    await push(t, "impulse, up -0.08", player, { how: "impulse", up: () => -0.08 });
    await back();
    await push(t, "knock without clearing", player, { how: "bare" });
    await back();
    player.isSprinting = true;
    player.moveRelative(0, 1, 1);
    await t.wait(6);
    t.log("input while sprinting", player.inputInfo.getMovementVector(), player.isSprinting, player.getVelocity(), player.getComponent("minecraft:movement").currentValue);
    await push(t, "sprinting, knock, up 0", player);
    await t.wait(1);
    player.stopMoving();
    await back();
    for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:netherite_${piece}`);
    await t.wait(3);
    await push(t, "netherite, knock", player, { up: () => 0.1 });
    await back();
    await push(t, "netherite, impulse", player, { how: "impulse", up: () => 0.1 });
}, { ticks: 1500 });

test("probe: in the air and falls", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    for (const how of ["knock", "impulse"]) {
        for (const wait of [0, 8, 14]) {
            healthOf(player).resetToMaxValue();
            player.teleport(t.at(0.5, 12, -19.5), { rotation: { x: 0, y: 0 } });
            await t.wait(1 + wait);
            const from = t.relative(player.location).y;
            if (wait) await push(t, `${how} after falling to ${round(from)}`, player, { how, after: 1 });
            await t.until(() => player.isOnGround, 100, "the ground");
            await t.wait(5);
            t.log(how, "after", wait, "from", from, "lost", 20 - healthOf(player).currentValue);
        }
    }
}, { ticks: 1500 });

test("probe: steps", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    const back = async () => { player.clearVelocity(); player.teleport(t.at(0.5, 0, -19.5), { rotation: { x: 0, y: 0 } }); await t.wait(10); };
    t.fill(-1, 0, -17, 1, 0, -5, "minecraft:stone");
    for (const how of ["knock", "impulse"]) for (const k of [1, 2]) {
        await push(t, `${how}: a whole block, up 1.05 in tick ${k}`, player, { how, up: (i) => (i === k ? 1.05 : 0), after: 4 });
        await back();
    }
    await push(t, "a whole block, up half in ticks 1 and 2", player, { up: (i) => (i === 1 || i === 2 ? 0.52 : 0), after: 4 });
    await back();
    t.fill(-1, 0, -17, 1, 0, -5, "minecraft:air");
    for (let i = 0; i < 6; i++) {
        t.fill(-1, 0, -17 + i, 1, i, -17 + i, "minecraft:stone");
        t.fill(-1, i, -17 + i, 1, i, -17 + i, "minecraft:stone_stairs", { weirdo_direction: 2 });
    }
    for (const up of [0, -0.08, -0.3]) {
        await push(t, `stairs, up ${up}`, player, { up: () => up, after: 4 });
        await back();
    }
    t.fill(-1, 0, -17, 1, 6, -5, "minecraft:air");
    t.fill(-1, 0, -17, 1, 0, -5, "minecraft:stone_block_slab");
    for (const up of [0, -0.08]) {
        await push(t, `a slab, up ${up}`, player, { up: () => up, after: 4 });
        await back();
    }
    t.fill(-1, 0, -17, 1, 0, -5, "minecraft:air");
    // Down
    t.fill(-1, 0, -20, 1, 2, -18, "minecraft:stone");
    player.teleport(t.at(0.5, 3, -19.5));
    await t.wait(10);
    await push(t, "off an edge three blocks high", player, { after: 10 });
}, { ticks: 1500 });

test("probe: in the way", async (t) => {
    const player = await somebody(t, 0, 0, -20);
    const back = async () => { player.clearVelocity(); player.teleport(t.at(0.5, 0, -19.5), { rotation: { x: 0, y: 0 } }); await t.wait(10); };
    for (const type of ["oak_fence", "cobblestone_wall", "glass_pane", "stone", "iron_bars"]) {
        t.fill(-3, 0, -16, 3, 1, -16, `minecraft:${type}`);
        await t.wait(2);
        await push(t, type, player, { after: 2 });
        await back();
        t.fill(-3, 0, -16, 3, 1, -16, "minecraft:air");
    }
    for (const type of ["husk", "iron_golem", "boat", "shulker", "minecart", "ravager"]) {
        const ones = [-17, -16, -15].map((z) => t.spawn(`minecraft:${type}`, 0, 0, z));
        for (const one of ones) try { one.addEffect("slowness", 2000, { amplifier: 250 }); one.addEffect("weakness", 2000, { amplifier: 250 }); } catch { /* not for it */ }
        await t.wait(5);
        healthOf(player).resetToMaxValue();
        await push(t, `three ${type}`, player, { after: 2 });
        for (const one of ones) one.remove();
        await back();
    }
    t.fill(-1, -1, -20, 1, -1, -8, "minecraft:water");
    t.fill(-1, -2, -20, 1, -2, -8, "minecraft:stone");
    await back();
    await push(t, "in water one block deep", player, { after: 4 });
}, { ticks: 1500 });

test("probe: what rays find", async (t) => {
    const look = (x, z, name) => {
        const row = [];
        for (const dx of [0.02, 0.25, 0.5, 0.75, 0.98]) {
            const hit = t.dimension.getBlockFromRay(t.at(x + dx, 2.5, z + 0.5), { x: 0, y: -1, z: 0 }, { maxDistance: 6, includePassableBlocks: false, includeLiquidBlocks: false });
            row.push(hit ? round(hit.block.y - t.at(0, 0, 0).y + (hit.faceLocation.y < 0.001 ? 1 : hit.faceLocation.y)) : "-");
        }
        const side = t.dimension.getBlockFromRay(t.at(x + 0.5, 0.1, z - 0.7), { x: 0, y: 0, z: 1 }, { maxDistance: 3, includePassableBlocks: false, includeLiquidBlocks: false });
        t.log(name, "tops", row.join(" "), "from the side", side ? `${side.block.typeId} ${round(side.block.z + side.faceLocation.z - t.at(0, 0, z).z)}` : "-");
    };
    for (const [name, states] of [["stone"], ["stone_block_slab"], ["stone_stairs", { weirdo_direction: 2 }], ["oak_fence"], ["cobblestone_wall"], ["fence_gate"], ["fence_gate", { open_bit: true }], ["glass_pane"], ["iron_bars"], ["wooden_door"], ["wooden_door", { open_bit: true }],
        ["trapdoor"], ["trapdoor", { open_bit: true }], ["trapdoor", { upside_down_bit: true }], ["white_carpet"], ["snow_layer", { height: 3 }], ["chest"], ["short_grass"], ["web"], ["ladder", { facing_direction: 2 }], ["cactus"], ["farmland"], ["soul_sand"], ["bed"], ["lantern"], ["scaffolding"], ["waterlily"], ["water"], ["enchanting_table"],
        ["brewing_stand"], ["cauldron"], ["hopper"], ["end_rod"], ["powder_snow"], ["sweet_berry_bush"], ["quality_of_life:pan"], ["cake"], ["daylight_detector"], ["lectern"], ["composter"], ["border_block"], ["bamboo"], ["pointed_dripstone"], ["azalea"], ["candle"], ["sea_pickle"], ["turtle_egg"], ["flower_pot"], ["skeleton_skull"], ["bell"], ["anvil"], ["chain"], ["dragon_egg"], ["conduit"]]) {
        try {
            t.set(0, 0, 0, name.includes(":") ? name : `minecraft:${name}`, states);
        } catch (e) { t.log("no", name, String(e)); continue; }
        look(0, 0, name + (states ? JSON.stringify(states) : ""));
        t.set(0, 0, 0, "minecraft:air");
        await t.wait(1);
    }
    for (let i = 0; i < 500; i++) t.dimension.getBlockFromRay(t.at(0.5, 2.5, 0.5), { x: 0, y: -1, z: 0 }, { maxDistance: 6, includePassableBlocks: false, includeLiquidBlocks: false });
    const start = Date.now();
    for (let i = 0; i < 5000; i++) t.dimension.getBlockFromRay(t.at(0.5, 2.5, 0.5), { x: 0, y: -1, z: 0 }, { maxDistance: 4, includePassableBlocks: false, includeLiquidBlocks: false });
    t.log("5000 rays take", Date.now() - start, "ms");
    const again = Date.now();
    for (let i = 0; i < 5000; i++) t.dimension.getBlock(t.at(0.5, 2.5, 0.5))?.isAir;
    t.log("5000 blocks take", Date.now() - again, "ms");
}, { ticks: 800 });

/** Who can't be hurt right now. */
const safe = new Set(), seen = [];
world.beforeEvents.entityHurt.subscribe((event) => {
    const { hurtEntity, damageSource: { cause, damagingProjectile: shot }, damage } = event;
    if (!safe.has(hurtEntity.id)) return;
    seen.push(`${system.currentTick} ${cause} ${damage} ${shot?.isValid ? `${shot.typeId} v ${spot(shot.getVelocity())} at ${spot(shot.location)}` : ""}`);
    event.cancel = true;
});
test("probe: arrows, death and the void", async (t) => {
    const player = await somebody(t, 0, 0, 0);
    safe.add(player.id);
    for (const type of ["arrow", "thrown_trident", "snowball", "small_fireball", "fireball", "wither_skull", "shulker_bullet"]) {
        const shot = t.dimension.spawnEntity(`minecraft:${type}`, t.at(0.5, 1, 5.5));
        try { shot.getComponent("minecraft:projectile").shoot({ x: 0, y: 0, z: -1.5 }); } catch { shot.applyImpulse({ x: 0, y: 0, z: -1.5 }); }
        const lines = [];
        for (let i = 0; i < 10; i++) {
            await t.wait(1);
            lines.push(shot.isValid ? `${spot(t.relative(shot.location))} v ${spot(shot.getVelocity())}` : "gone");
        }
        t.log(type, "events", seen.splice(0).join(" / "), "\n" + lines.join("\n"));
        for (const e of t.dimension.getEntities({ location: player.location, maxDistance: 30, excludeTypes: ["minecraft:player"] })) e.remove();
    }
    player.runCommand("kill @s");
    await t.wait(3);
    t.log("killed", seen.splice(0).join(" / "), healthOf(player)?.currentValue);
    safe.delete(player.id);
}, { ticks: 800 });

test("probe: a click after a scratch", async (t) => {
    const player = await somebody(t, 0, 0, 0);
    for (const [name, before] of /** @type {[string, (husk: any) => void][]} */ ([
        ["nothing", () => {}], ["a scratch by magic", (husk) => husk.applyDamage(0.001, { cause: Cause.magic })], ["a scratch by override", (husk) => husk.applyDamage(0.001, { cause: Cause.override })], ["a scratch by wither", (husk) => husk.applyDamage(0.001, { cause: Cause.wither })],
        ["a scratch without anything", (husk) => husk.applyDamage(0.001)], ["a loss of health", (husk) => healthOf(husk).setCurrentValue(healthOf(husk).currentValue - 1)], ["1 damage by magic", (husk) => husk.applyDamage(1, { cause: Cause.magic })]])) {
        for (const wait of [1, 5]) {
            const husk = t.spawn("minecraft:husk", 0, 0, 2);
            husk.addEffect("slowness", 2000, { amplifier: 250 });
            await t.wait(20);
            const health = healthOf(husk), from = husk.location;
            player.lookAtEntity(husk);
            await t.wait(2);
            before(husk);
            const scratched = health.currentValue;
            await t.wait(wait);
            const moved = t.relative(husk.location).z;
            player.attackEntity(husk);
            await t.wait(1);
            const left = health.currentValue;
            await t.wait(15);
            t.log(name, wait, "ticks before the click: lost", round(20 - scratched), round(scratched - left), "moved", round(moved - (from.z - t.origin.z)), round(husk.location.z - from.z));
            husk.remove();
            await t.wait(3);
        }
    }
}, { ticks: 1500 });
