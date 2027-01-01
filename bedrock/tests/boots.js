import { EnchantmentType, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const BOOTS = `${Q}purest_iron_boots`, IRON = "minecraft:iron_boots", INGOT = `${Q}purest_iron_ingot`;
/** Steering: to the left, and ahead. */
const AHEAD = { x: 0, y: 1 }, NOWHERE = { x: 0, y: 0 };
/** Presses the button for jumping, which simulated players don't have. */
const press = (player, steer = AHEAD) => system.sendScriptEvent(`${Q}boots_press`, JSON.stringify({ player: player.name, steer }));
const round = (n) => Math.round(n * 1000) / 1000;
const high = (t, player) => t.relative(player.location).y;
const need = (player, name) => player.getComponent(`minecraft:player.${name}`).currentValue;

/** Water as high as the ground, three blocks deep. */
const lake = (t, x1, z1, x2, z2) => t.fill(x1, -3, z1, x2, -1, z2, "minecraft:water");
const SURFACE = -1 + 8 / 9;

/** Somebody with the boots. */
async function wearer(t, x, y, z, options) {
    const player = t.player(x, y, z, options);
    await t.wait(10);
    t.wear(player, "Feet", BOOTS);
    await t.wait(3);
    return player;
}

/** Puts somebody into the air without any speed, and waits until they have fallen for some ticks. */
async function hang(t, player, x, y, z, ticks = 3) {
    player.teleport(t.at(x, y, z), { rotation: { x: 0, y: 0 } });
    player.clearVelocity();
    await t.wait(ticks);
}

/** Puts somebody somewhere, and lets go of them as soon as they are there. A push in the same tick would get lost. */
async function put(t, player, x, y, z) {
    player.teleport(t.at(x, y, z));
    await t.wait(1);
    player.clearVelocity();
}

/** What is on the feet of somebody, and how worn out that is. */
function feetOf(player) {
    const boots = player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Feet), durability = boots?.getComponent("minecraft:durability");
    return { type: boots?.typeId, damage: durability?.damage };
}

/** How far up somebody gets from here in the next ticks. */
async function rise(t, player, ticks = 12) {
    const from = high(t, player);
    let top = from;
    for (let i = 0; i < ticks; i++) {
        await t.wait(1);
        top = Math.max(top, high(t, player));
    }
    return round(top - from);
}

/** Hangs somebody into the air, presses, and tells how far up that gets them. */
async function jumpFrom(t, player, x, y, z, steer = NOWHERE) {
    await hang(t, player, x, y, z);
    press(player, steer);
    return rise(t, player);
}

/** Lets somebody get their jumps back, on the ground. */
async function land(t, player, x = 0.5, z = -3.5) {
    player.teleport(t.at(x, 0, z));
    player.clearVelocity();
    await t.wait(6);
}

/** Runs to the lake at 0 and jumps at its bank, and presses again whenever it is that close to the surface. */
async function cross(t, player, { above = 0.3, presses = 2, sprint = true } = {}) {
    player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
    await t.wait(12);
    player.isSprinting = sprint;
    player.move(0, 1, 1);
    await t.until(() => t.relative(player.location).z > -0.5, 200, "runs to the bank");
    player.jump();
    const tops = [];
    let pressed = 0, top = -9;
    for (let i = 0; i < 120; i++) {
        await t.wait(1);
        const y = high(t, player);
        top = Math.max(top, y);
        if (i > 2 && (player.isInWater || player.isOnGround)) break;
        // It comes a tick later
        if (i > 2 && player.getVelocity().y * 2 + y < SURFACE + above && pressed < presses) {
            press(player);
            pressed++;
            tops.push(round(top));
            top = -9;
            await t.wait(2);
            i += 2;
        }
    }
    tops.push(round(top));
    const far = round(t.relative(player.location).z);
    player.stopMoving();
    player.isSprinting = false;
    return { far, tops, ground: player.isOnGround };
}

test("running over a lake", async (t) => {
    lake(t, -6, 0, 6, 28);
    const player = await wearer(t, 0, 0, -15);
    const far = {};
    for (const above of [-0.3, 0, 0.3, 0.8]) far[`sprinting ${above}`] = await cross(t, player, { above });
    far.walking = await cross(t, player, { sprint: false });
    far.third = await cross(t, player, { presses: 3 });
    far.one = await cross(t, player, { presses: 1 });
    t.wear(player, "Feet", IRON);
    far.iron = await cross(t, player);
    t.log(far);
    for (const [name, { far: way }] of Object.entries(far).filter(([name]) => name.startsWith("sprinting"))) t.ok(way > 11.9 && way < 14.2, `${name}: ${way}`);
    t.ok(far.walking.far > 7 && far.walking.far < 9.5, `walking: ${far.walking.far}`);
    t.near(far.third.far, far["sprinting 0.3"].far, 0.5, "a third jump");
    t.ok(far.one.far > 7 && far.one.far < 9, `one jump: ${far.one.far}`);
    t.ok(far.iron.far < 4, `iron boots: ${far.iron.far}`);
}, { ticks: 1500 });

test("from one bank to the other one", async (t) => {
    lake(t, -6, 0, 6, 11);
    const player = await wearer(t, 0, 0, -15);
    const way = await cross(t, player, { above: 0.2 });
    t.log(way);
    t.ok(way.ground && way.far > 11.9, `12 blocks of water: ${JSON.stringify(way)}`);
}, { ticks: 400 });

test("as high as a normal jump", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9), results = {};
    const measure = async (name) => {
        await land(t, player, 0.5, -9.5);
        player.jump();
        const normal = await rise(t, player);
        results[name] = [normal, await jumpFrom(t, player, 0.5, 1.5, 0.5)];
    };
    await measure("plain");
    for (const amplifier of [0, 1]) {
        player.addEffect("jump_boost", 400, { amplifier });
        await measure(`jump boost ${amplifier + 1}`);
        player.removeEffect("jump_boost");
    }
    t.wear(player, "Head", `${Q}leaping_diamond_helmet`);
    t.wear(player, "Legs", `${Q}leaping_diamond_leggings`);
    await t.wait(10);
    await measure("leaping");
    for (const [slot, piece] of [["Head", "helmet"], ["Legs", "leggings"], ["Chest", "chestplate"]]) t.wear(player, slot, `minecraft:netherite_${piece}`);
    await t.wait(10);
    await measure("netherite");
    for (const [slot, piece] of [["Head", "helmet"], ["Legs", "leggings"], ["Chest", "chestplate"]]) t.wear(player, slot, `${Q}fireproof_netherite_${piece}`);
    await t.wait(10);
    await measure("netherite with an alloy");
    for (const slot of ["Head", "Legs", "Chest"]) t.wear(player, slot, undefined);
    t.log(results);
    for (const [name, [normal, water]] of Object.entries(results)) t.near(water, normal, 0.02, name);
}, { ticks: 800 });

test("two and not three, and how they come back", async (t) => {
    lake(t, -6, -6, 6, 6);
    t.set(5, 0, 5, "minecraft:waterlily");
    t.set(-5, -1, 5, "minecraft:ice");
    const player = await wearer(t, 0, 0, -9);
    const jumps = async () => [await jumpFrom(t, player, 0.5, 1.5, 0.5), await jumpFrom(t, player, 0.5, 1.5, 0.5), await jumpFrom(t, player, 0.5, 1.5, 0.5)].map((n) => (n > 1 ? 1 : 0)).join("");
    await land(t, player, 0.5, -9.5);
    t.equal(await jumps(), "110", "two jumps");
    for (const [name, x, z] of [["the ground", 0.5, -9.5], ["a lily pad", 5.5, 5.5], ["ice", -4.5, 5.5]]) {
        player.teleport(t.at(x, 0.2, z));
        player.clearVelocity();
        await t.until(() => player.isOnGround, 20, `lands on ${name}`);
        await t.wait(1);
        t.equal(await jumps(), "110", `back on ${name}`);
    }
    // In the water
    const swim = async (ticks) => {
        for (let i = 0; i < ticks; i += 10) {
            player.teleport(t.at(0.5, -1.4, 0.5));
            await t.wait(10);
        }
    };
    await swim(40);
    press(player);
    t.ok(await rise(t, player) < 0.2, "not after two seconds in water");
    await swim(20);
    press(player);
    t.ok(await rise(t, player) > 1, "after three seconds in water");
    // Everybody has their own
    const other = await wearer(t, 3, 0, -9);
    t.ok(await jumpFrom(t, other, 2.5, 1.5, 0.5) > 1, "somebody else");
    t.equal(feetOf(player).damage, 0, "they don't wear out");
}, { ticks: 1500 });

test("in the water", async (t) => {
    lake(t, -6, -6, 6, 6);
    t.fill(4, -2, -6, 6, -2, 6, "minecraft:grass_block");
    const player = await wearer(t, 0, 0, -9), results = {};
    for (const [name, x, y] of [["floating", 0.5, -1.45], ["floating higher", 0.5, -1], ["right at the surface", 0.5, -0.3], ["under water", 0.5, -2.2], ["standing in shallow water", 5.5, -1]]) {
        await land(t, player, 0.5, -9.5);
        await hang(t, player, x, y, 0.5, 5);
        await put(t, player, x, y, 0.5);
        const from = high(t, player), { isOnGround } = player;
        press(player, NOWHERE);
        const up = await rise(t, player, 14);
        results[name] = { from: round(from), up, over: round(from + up - SURFACE), isOnGround };
    }
    t.log(results);
    for (const name of ["floating", "floating higher", "right at the surface"]) t.near(results[name].over, 1.25, 0.1, `${name}, above the water`);
    for (const name of ["under water", "standing in shallow water"]) t.ok(results[name].up < 0.1, `${name}: ${JSON.stringify(results[name])}`);
}, { ticks: 600 });

test("floating where one could stand", async (t) => {
    // Two blocks deep, and somebody is 1.8 tall. So the feet are close to the ground as soon as the head is out of the water.
    lake(t, -6, -6, 6, 6);
    t.fill(-6, -3, -6, 2, -3, 6, "minecraft:stone");
    const player = await wearer(t, 0, 0, -9), results = {};
    for (const [name, x, above] of [["0.2 above the ground", 0.5, 0.2], ["0.3 above it", 0.5, 0.3], ["0.4 above it", 0.5, 0.4], ["0.7 above it", 0.5, 0.7], ["with one foot above a step", 3.2, 0.3]]) {
        await land(t, player, 0.5, -9.5);
        await hang(t, player, x, -2 + above, 0.5, 5);
        await put(t, player, x, -2 + above, 0.5);
        const from = high(t, player), { isOnGround } = player;
        press(player, NOWHERE);
        results[name] = { from: round(from), over: round(from + await rise(t, player, 14) - SURFACE), isOnGround };
    }
    t.log(results);
    for (const [name, { over }] of Object.entries(results)) t.near(over, 1.25, 0.1, `${name}, above the water`);
}, { ticks: 600 });

test("a press close to the ground gives nothing back", async (t) => {
    lake(t, -6, -6, 6, 6);
    t.fill(-6, -3, -6, 6, -3, 6, "minecraft:stone");
    t.set(1, 0, 0, "minecraft:waterlily");
    const player = await wearer(t, 0, 0, -9), results = {};
    const both = async () => {
        await land(t, player, 0.5, -9.5);
        return [await jumpFrom(t, player, -3.5, 1.5, 0.5) > 1, await jumpFrom(t, player, -3.5, 1.5, 0.5) > 1].join();
    };
    // Two places that they only come close to, without standing on anything
    for (const [name, x, y] of [["a lily pad below one foot", 0.8, 0.4], ["a lily pad far below one foot", 0.8, 1.2], ["in the water", -3.5, -1.7]]) {
        t.equal(await both(), "true,true", "two jumps");
        await put(t, player, x, y, 0.5);
        press(player, NOWHERE);
        await t.wait(1);
        results[name] = [round(high(t, player)), player.isOnGround, await jumpFrom(t, player, -3.5, 1.5, 0.5) > 1];
    }
    t.log(results);
    for (const [name, [, , third]] of Object.entries(results)) t.ok(!third, `a third jump after a press: ${name}`);
    // But somebody can land and jump off again before anybody has looked
    t.equal(await both(), "true,true", "two jumps");
    await put(t, player, 0.5, 0.3, -8.5);
    press(player, NOWHERE);
    player.applyKnockback({ x: 0, z: 0 }, 0.42);
    await t.wait(4);
    t.log("jumped off", round(high(t, player)), player.isOnGround);
    t.ok(await jumpFrom(t, player, -3.5, 1.5, 0.5) > 1, "back after a jump off the ground");
}, { ticks: 800 });

test("above water with something beside it", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9), results = {};
    const below = { "a lily pad": [0.094, () => t.set(1, 0, 0, "minecraft:waterlily")], "a slab in the water": [-0.5, () => { t.set(1, -1, 0, "minecraft:oak_slab"); t.block(1, -1, 0).setWaterlogged(true); }], "a slab": [0.5, () => t.set(1, 0, 0, "minecraft:oak_slab")] };
    for (const [name, [top, place]] of Object.entries(below)) {
        t.fill(1, -1, 0, 1, -1, 0, "minecraft:water");
        t.set(1, 0, 0, "minecraft:air");
        place();
        await t.wait(2);
        for (const far of [0.3, 0.45, 0.6, 0.8, 0.95, 1.1, 1.2, 1.4]) {
            await land(t, player, 0.5, -9.5);
            // The middle of them is above the water
            await hang(t, player, 0.8, top + far + 1, 0.5);
            await put(t, player, 0.8, top + far, 0.5);
            const from = high(t, player) - top;
            press(player, NOWHERE);
            results[`${far} above ${name}`] = [round(from), await rise(t, player)];
        }
    }
    t.log(results);
    for (const [name, [from, up]] of Object.entries(results)) t.ok(from > 0.5 ? up > 1 : up < 0.1, `${name}: ${up}`);
}, { ticks: 1200 });

test("jumping off the ground in shallow water", async (t) => {
    lake(t, -2, -2, 2, 2);
    const player = await wearer(t, 0, 0, -9), results = {};
    for (const [name, y, type] of [["one block deep", -1, "minecraft:stone"], ["on a slab", -0.5, "minecraft:oak_slab"]]) {
        t.fill(-2, -2, -2, 2, -2, 2, "minecraft:stone");
        if (type === "minecraft:oak_slab") for (let x = -2; x <= 2; x++) for (let z = -2; z <= 2; z++) { t.set(x, -1, z, type); t.block(x, -1, z).setWaterlogged(true); }
        // So many ticks after they have left the ground
        for (const late of [undefined, 0, 1, 2]) {
            await land(t, player, 0.5, -9.5);
            player.teleport(t.at(0.5, y, 0.5));
            await t.wait(5);
            const way = [[round(high(t, player)), player.isOnGround, player.isInWater].join(" ")];
            way.push(String(player.jump()));
            for (let i = 0; i < 12; i++) {
                if (i === late) press(player, NOWHERE);
                await t.wait(1);
                way.push([round(high(t, player)), round(player.getVelocity().y), player.isInWater ? "w" : ""].join(" "));
            }
            t.log(name, String(late), way);
            results[`${name} ${late}`] = round(Math.max(...way.slice(2).map(parseFloat)) - y);
        }
    }
    t.log(results);
    for (const name of ["one block deep", "on a slab"]) for (const late of [0, 1, 2]) t.near(results[`${name} ${late}`], results[`${name} undefined`], 0.05, `${name}, pressed after ${late} ticks`);
}, { ticks: 600 });

test("the leap of Thor's Hammer", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9), results = {};
    const { container } = player.getComponent("minecraft:inventory");
    for (const [name, hammer, y, mode] of [["the last charge", { charge: 1 }, 2, "Survival"], ["two charges", { charge: 2 }, 2, "Survival"], ["it breaks", { charge: 3, damage: 998 }, 2, "Survival"], ["floating", { charge: 1 }, -1, "Survival"], ["creative mode", { charge: 1 }, 2, "Creative"]]) {
        player.setGameMode(mode);
        await land(t, player, 0.5, -9.5);
        system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 0, charge: 0, damage: 0, ...hammer }));
        player.selectedSlotIndex = 0;
        await t.wait(4);
        await hang(t, player, 0.5, y + 1, 0.5);
        await put(t, player, 0.5, y, 0.5);
        const from = high(t, player);
        player.isSneaking = true;
        // One press of the button, and both of them hear it
        system.sendScriptEvent(`${Q}hammer_leap`, player.name);
        press(player, NOWHERE);
        await t.wait(1);
        player.isSneaking = false;
        press(player, NOWHERE);
        const up = round(high(t, player) + await rise(t, player, 30) - from), left = container.getItem(0)?.typeId;
        container.clearAll();
        const jumps = [];
        for (let i = 0; i < 3; i++) jumps.push(await jumpFrom(t, player, 0.5, 1.5, 0.5) > 1);
        results[name] = { up, left, jumps: jumps.join() };
    }
    t.log(results);
    for (const [name, { up, jumps }] of Object.entries(results)) {
        t.ok(up > (name === "floating" ? 6 : 11.5), `${name}: ${up}`);
        t.equal(jumps, "true,true,false", `${name}, the jumps after it`);
    }
}, { ticks: 1200 });

test("what has to be below", async (t) => {
    const player = await wearer(t, 0, 0, -9), results = {};
    // How high the feet are above the water when it is pressed
    lake(t, -2, -2, 2, 2);
    for (const far of [7.9, 8.3]) {
        await land(t, player, 0.5, -9.5);
        await hang(t, player, 0.5, SURFACE + far + 1, 0.5);
        await put(t, player, 0.5, SURFACE + far, 0.5);
        t.log(`${far} blocks`, round(high(t, player) - SURFACE));
        press(player, NOWHERE);
        results[`${far} blocks`] = await rise(t, player) > 1;
    }
    const pit = async (name, type, states, above) => {
        t.fill(-1, 0, -1, 1, 3, 1, "minecraft:air");
        t.fill(-1, -2, -1, 1, -1, 1, "minecraft:stone");
        t.set(0, -1, 0, type, states);
        if (!/water|lava|air/.test(type)) t.block(0, -1, 0).setWaterlogged(true);
        above?.();
        await land(t, player, 0.5, -9.5);
        results[name] = await jumpFrom(t, player, 0.5, 2, 0.5) > 1;
    };
    await pit("water", "minecraft:water");
    await pit("seagrass", "minecraft:seagrass");
    await pit("kelp", "minecraft:kelp");
    await pit("a bubble column", "minecraft:bubble_column");
    await pit("a slab in water", "minecraft:oak_slab", { "minecraft:vertical_half": "bottom" });
    await pit("coral", "minecraft:tube_coral");
    await pit("a plant above it", "minecraft:water", undefined, () => t.set(0, 0, 0, "minecraft:glow_lichen", { multi_face_direction_bits: 4 }));
    // Water runs down here from four blocks away
    t.fill(-1, -2, -1, 1, -1, 5, "minecraft:stone");
    t.fill(0, -1, 0, 0, -1, 4, "minecraft:air");
    t.set(0, -1, 4, "minecraft:flowing_water", { liquid_depth: 0 });
    await t.wait(60);
    await land(t, player, 0.5, -9.5);
    results["flowing water"] = await jumpFrom(t, player, 0.5, 2, 0.5) > 1;
    t.log("it flows", t.block(0, -1, 0).typeId, t.block(0, -1, 0).permutation.getAllStates());
    t.set(0, -1, 4, "minecraft:stone");
    const yes = Object.entries(results).filter(([name]) => name !== "8.3 blocks");
    await pit("lava", "minecraft:lava");
    await pit("lava above water", "minecraft:water", undefined, () => t.set(0, 0, 0, "minecraft:lava"));
    await pit("an upper slab in water", "minecraft:oak_slab", { "minecraft:vertical_half": "top" });
    await pit("a lily pad", "minecraft:water", undefined, () => t.set(0, 0, 0, "minecraft:waterlily"));
    await pit("stone", "minecraft:air", undefined, () => t.set(0, -1, 0, "minecraft:stone"));
    t.log(results);
    for (const [name, works] of yes) t.ok(works, name);
    for (const [name, works] of Object.entries(results)) if (!yes.some(([other]) => other === name)) t.ok(!works, name);
}, { ticks: 1200 });

test("whoever jumps from the ground jumps normally", async (t) => {
    lake(t, -6, 0, 6, 6);
    const player = await wearer(t, 0, 0, -3);
    // The middle of them is above the water, but they still stand on the bank
    player.teleport(t.at(0.5, 0, 0.2));
    await t.wait(5);
    t.ok(player.isOnGround, "stands at the edge");
    player.jump();
    press(player);
    const normal = await rise(t, player);
    await hang(t, player, 0.5, 1.5, 2.5);
    t.near(normal, 1.25, 0.05, "the jump");
    const after = [await jumpFrom(t, player, 0.5, 1.5, 2.5), await jumpFrom(t, player, 0.5, 1.5, 2.5), await jumpFrom(t, player, 0.5, 1.5, 2.5)].map((n) => (n > 1 ? 1 : 0)).join("");
    t.equal(after, "110", "it didn't use one up");
});

test("it keeps the way, and turns to where one steers", async (t) => {
    lake(t, -12, -12, 12, 12);
    const player = await wearer(t, 0, 0, -14), results = {};
    for (const [name, yaw, steer] of /** @type {[string, number, {x: number, y: number}][]} */ ([["nowhere", 0, NOWHERE], ["ahead", 0, AHEAD], ["left", 0, { x: 1, y: 0 }], ["right", 0, { x: -1, y: 0 }], ["back", 0, { x: 0, y: -1 }], ["ahead, looking to the left", -90, AHEAD]])) {
        await land(t, player, 0.5, -13.5);
        player.teleport(t.at(0.5, 2.5, -3.5), { rotation: { x: 0, y: yaw } });
        player.clearVelocity();
        await t.wait(1);
        player.applyImpulse({ x: 0, y: 0, z: 0.35 });
        await t.wait(3);
        const before = player.getVelocity();
        player.isSprinting = true;
        press(player, steer);
        await t.wait(2);
        const now = player.getVelocity();
        results[name] = [round(before.z), round(now.x), round(now.y), round(now.z)];
        player.isSprinting = false;
        await t.wait(3);
    }
    t.log(results);
    const [, x, , z] = results.nowhere;
    t.ok(Math.abs(x) < 0.02 && z > results.nowhere[0] * 0.8, "it keeps the speed");
    t.ok(results.ahead[3] > z + 0.07 && results.back[3] < z - 0.07, "ahead and back");
    t.ok(results.left[1] > 0.07 && results.right[1] < -0.07 && results["ahead, looking to the left"][1] > 0.07, "to the sides");
});

test("falling from high up", async (t) => {
    lake(t, -6, -6, 6, 0);
    const player = await wearer(t, 0, 0, 5);
    const fall = async (z, presses) => {
        player.getComponent("minecraft:health").resetToMaxValue();
        await hang(t, player, 0.5, 22, z, 1);
        await t.until(() => high(t, player) < 5, 60, "falls");
        const from = high(t, player);
        if (presses) {
            press(player, NOWHERE);
            await t.wait(3);
            // onto the bank
            player.applyImpulse({ x: 0, y: 0, z: 0.5 });
        }
        await t.until(() => player.isOnGround || player.isInWater, 60, "lands");
        await t.wait(3);
        return { from: round(from), ground: player.isOnGround, lost: 20 - t.health(player) };
    };
    const without = await fall(5, false), jumped = await fall(0.4, true);
    t.log({ without, jumped });
    t.ok(without.ground && without.lost > 12, "a fall without it hurts");
    t.ok(jumped.ground && jumped.lost <= 4, "the fall begins anew");
});

test("who can't", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9), results = {};
    const jump = async (name) => { results[name] = await jumpFrom(t, player, 0.5, 1.5, 0.5) > 1; };
    const equipment = player.getComponent("minecraft:equippable");
    t.wear(player, "Feet", undefined);
    await jump("no boots");
    t.wear(player, "Feet", IRON);
    await jump("iron boots");
    t.wear(player, "Feet", undefined);
    t.hold(player, BOOTS);
    await jump("boots in the hand");
    player.getComponent("minecraft:inventory").container.clearAll();
    t.wear(player, "Feet", BOOTS);
    t.wear(player, "Chest", "minecraft:elytra");
    await jump("an elytra in the air");
    await land(t, player, 0.5, -9.5);
    await hang(t, player, 0.5, -1.2, 0.5, 5);
    press(player, NOWHERE);
    results["an elytra in the water works"] = await rise(t, player) > 1;
    await land(t, player, 0.5, -9.5);
    await hang(t, player, 0.5, 5, 0.5, 6);
    t.log("glides", player.glide(), player.isGliding);
    await t.wait(1);
    const gliding = player.isGliding;
    press(player, NOWHERE);
    results.gliding = await rise(t, player, 8) > 0.5;
    player.stopGliding();
    const broken = new ItemStack("minecraft:elytra"), { maxDurability } = broken.getComponent("minecraft:durability");
    broken.getComponent("minecraft:durability").damage = maxDurability - 1;
    equipment.setEquipment(EquipmentSlot.Chest, broken);
    await land(t, player, 0.5, -9.5);
    await jump("a broken elytra works");
    t.wear(player, "Chest", undefined);
    await land(t, player, 0.5, -9.5);
    // Thor's Hammer
    system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 0, kind: "thors_hammer_charged", charge: 6, damage: 0 }));
    await t.wait(4);
    t.log("hammer", t.held(player)?.typeId);
    player.isSneaking = true;
    await jump("sneaking with a charged hammer");
    player.isSneaking = false;
    const after = [];
    for (let i = 0; i < 3; i++) after.push(await jumpFrom(t, player, 0.5, 1.5, 0.5) > 1);
    t.equal(after.join(), "true,true,false", "the hammer didn't use one up");
    player.getComponent("minecraft:inventory").container.clearAll();
    await land(t, player, 0.5, -9.5);
    const pig = t.spawn("minecraft:boat", 0, 0, 0);
    await t.wait(3);
    t.log("rides", pig.getComponent("minecraft:rideable")?.addRider(player));
    await t.wait(5);
    const from = high(t, player);
    press(player, NOWHERE);
    await t.wait(6);
    results["in a boat"] = high(t, player) > from + 0.5;
    pig.remove();
    await t.wait(3);
    t.fill(0, 0, 1, 0, 3, 1, "minecraft:stone");
    t.fill(0, 0, 0, 0, 3, 0, "minecraft:ladder", { facing_direction: 2 });
    await land(t, player, 0.5, -9.5);
    await hang(t, player, 0.5, 1.5, 0.6, 2);
    t.log("climbs", player.isClimbing);
    press(player, NOWHERE);
    results["on a ladder"] = await rise(t, player) > 1;
    t.fill(0, 0, 0, 0, 3, 1, "minecraft:air");
    player.setGameMode(GameMode.Spectator);
    await t.wait(2);
    await jump("as a spectator");
    player.setGameMode(GameMode.Survival);
    await land(t, player, 0.5, -9.5);
    player.inputPermissions.setPermissionCategory(2, false);
    await jump("while stunned");
    player.inputPermissions.setPermissionCategory(2, true);
    await land(t, player, 0.5, -9.5);
    await jump("everybody else works");
    t.log(results, { gliding });
    for (const [name, works] of Object.entries(results)) t.equal(works, name.endsWith("works"), name);
}, { ticks: 1500 });

test("creative mode", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9);
    player.setGameMode(GameMode.Creative);
    await t.wait(3);
    const before = need(player, "exhaustion");
    const up = await jumpFrom(t, player, 0.5, 2, 0.5);
    t.log({ up });
    t.ok(up > 0.9, `works in creative mode: ${up}`);
    t.equal(need(player, "exhaustion"), before, "nobody gets hungry there");
    await land(t, player, 0.5, -9.5);
    // The second of two quick presses starts flying
    await hang(t, player, 0.5, 2, 0.5, 2);
    press(player, NOWHERE);
    player.fly();
    const flown = await rise(t, player);
    t.ok(player.isFlying && flown < 0.1, `flying starts: ${flown}`);
    press(player, NOWHERE);
    await t.wait(4);
    const second = high(t, player);
    // and ends with two quick presses too
    press(player, NOWHERE);
    player.stopFlying();
    const fallen = await rise(t, player);
    t.ok(!player.isFlying && fallen < 0.1, `flying ends: ${fallen}, ${second}`);
}, { ticks: 400 });

test("hunger", async (t) => {
    lake(t, -6, -6, 6, 6);
    const player = await wearer(t, 0, 0, -9), costs = {};
    for (const sprint of [false, true]) {
        await land(t, player, 0.5, -9.5);
        await hang(t, player, 0.5, 2, 0.5);
        player.isSprinting = sprint;
        const before = need(player, "exhaustion");
        press(player, NOWHERE);
        await t.wait(2);
        costs[sprint ? "sprinting" : "otherwise"] = round(need(player, "exhaustion") - before);
        player.isSprinting = false;
    }
    t.near(costs.otherwise, 0.05, 0.001, "a jump");
    t.near(costs.sprinting, 0.2, 0.001, "a jump while sprinting");
    // Enough of it is a point of food
    await land(t, player, 0.5, -9.5);
    player.getComponent("minecraft:player.saturation").setCurrentValue(0);
    player.getComponent("minecraft:player.exhaustion").setCurrentValue(3.98);
    await jumpFrom(t, player, 0.5, 2, 0.5);
    t.equal(need(player, "hunger"), 19, "a point of food");
});

/** Puts things into a crafter and lets it work. */
async function craft(t, x, things) {
    t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, 0);
    things.forEach((thing, i) => thing && t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${thing} 1`));
    await t.wait(2);
    t.set(x, 1, 0, "minecraft:redstone_block");
    let found = [];
    for (let i = 0; i < 60 && found.length === 0; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, -1), maxDistance: 1.9 });
    }
    return found.map((e) => e.getComponent("minecraft:item").itemStack.typeId).join();
}

test("they are like iron boots", async (t) => {
    // The smithing table asks for one of them before it adds a trim
    const tags = (type) => new ItemStack(type).getTags().filter((tag) => tag !== "minecraft:iron_tier").sort().join();
    t.ok(new ItemStack(BOOTS).hasTag("minecraft:trimmable_armors"), "they take trims");
    t.equal(tags(BOOTS), tags(IRON), "tags");
    const enchantments = ["protection", "fire_protection", "blast_protection", "projectile_protection", "feather_falling", "depth_strider", "frost_walker", "soul_speed", "swift_sneak", "respiration", "thorns", "unbreaking", "mending", "binding", "vanishing", "sharpness"];
    const about = (type) => {
        const stack = new ItemStack(type), durability = stack.getComponent("minecraft:durability"), able = stack.getComponent("minecraft:enchantable");
        return JSON.stringify([stack.maxAmount, durability.maxDurability, [0, 1, 2, 3].map((level) => durability.getDamageChance(level)), enchantments.filter((name) => able.canAddEnchantment({ type: new EnchantmentType(name), level: 1 }))]);
    };
    t.equal(about(BOOTS), about(IRON), "durability and enchantments");
    t.equal(await craft(t, 10, [INGOT, null, INGOT, INGOT, null, INGOT]), BOOTS, "the recipe");
    t.equal(await craft(t, 14, Array.from("I I   I I", (c) => (c === "I" ? INGOT : null))), "", "not with a row in between");
    // Protection
    const victims = [], lost = [];
    for (const [i, outfit] of [[IRON], [BOOTS], [IRON, "swift_diamond_chestplate"], [BOOTS, "swift_diamond_chestplate"]].entries()) {
        const player = t.player(i * 3 - 6, 0, -8);
        victims.push(player);
        await t.wait(4);
        t.wear(player, "Feet", outfit[0]);
        if (outfit[1]) t.wear(player, "Chest", Q + outfit[1]);
    }
    await t.wait(10);
    for (const player of victims) {
        player.applyDamage(12, { cause: EntityDamageCause.entityAttack });
        lost.push(round(20 - t.health(player)));
    }
    t.log("lost", lost);
    t.ok(lost[0] < 12 && lost[0] === lost[1], `protection: ${lost}`);
    t.ok(lost[2] < lost[0] && lost[2] === lost[3], `protection together with an alloy: ${lost}`);
    await t.wait(1);
    t.equal(feetOf(victims[1]).damage, feetOf(victims[0]).damage, "how much a blow wears them out");
    // Alloys
    t.hold(victims[1], `${Q}speed_iron_ingot`);
    await t.wait(2);
    victims[1].useItemInSlot(victims[1].selectedSlotIndex);
    await t.wait(4);
    t.equal(feetOf(victims[1]).type, BOOTS, "no alloy goes onto them");
    t.equal(t.held(victims[1])?.typeId, `${Q}speed_iron_ingot`, "and none is used up");
}, { ticks: 600 });

test("dispensers, armor stands and the line below the name", async (t) => {
    const results = {};
    for (const [i, item] of [IRON, BOOTS].entries()) {
        const x = i * 6 - 6, player = t.player(x, 0, 1), stand = t.spawn("minecraft:armor_stand", x + 3, 0, 1);
        await t.wait(10);
        await put(t, player, x + 0.5, 0, 1.5);
        for (const at of [x, x + 3]) {
            t.set(at, 0, 0, "minecraft:dispenser", { facing_direction: 3 });
            t.block(at, 0, 0).getComponent("minecraft:inventory").container.setItem(0, new ItemStack(item));
            t.set(at, 0, -1, "minecraft:redstone_block");
        }
        await t.wait(10);
        const lying = t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId);
        results[item] = { player: feetOf(player).type === item, lying: lying.filter((type) => type === item).length };
        for (const e of t.entities("minecraft:item")) e.remove();
        results[item].left = [x, x + 3].map((at) => t.block(at, 0, 0).getComponent("minecraft:inventory").container.emptySlotsCount).join();
        const near = stand.location;
        results[item].stand = t.dimension.runCommand(`testfor @e[type=armor_stand,x=${near.x},y=${near.y},z=${near.z},r=1,hasitem={item=${item},location=slot.armor.feet}]`).successCount;
        const other = t.spawn("minecraft:armor_stand", x + 3, 0, 8), at = other.location;
        t.dimension.runCommand(`replaceitem entity @e[type=armor_stand,x=${at.x},y=${at.y},z=${at.z},r=1] slot.armor.feet 0 ${item}`);
        await t.wait(2);
        results[item].command = t.dimension.runCommand(`testfor @e[type=armor_stand,x=${at.x},y=${at.y},z=${at.z},r=1,hasitem={item=${item},location=slot.armor.feet}]`).successCount;
    }
    t.log(results);
    for (const [item, result] of Object.entries(results)) t.equal(JSON.stringify(result), JSON.stringify({ player: true, lying: 0, left: "9,9", stand: 1, command: 1 }), item);
    const player = t.player(0, 0, 12), container = player.getComponent("minecraft:inventory").container;
    await t.wait(5);
    container.setItem(3, new ItemStack(BOOTS));
    await t.wait(3);
    t.equal(container.getItem(3).getRawLore().map((line) => line.translate ?? line.rawtext?.[0]?.translate).join(), "quality_of_life.purest_iron_boots.lore", "what they say");
});


test("research", async (t) => {
    t.fill(-3, 0, -3, 3, 0, 3, "minecraft:stone");
    const look = (x, y, maxDistance) => {
        const hit = t.dimension.getBlockFromRay(t.at(x, y, 0.5), { x: 0, y: -1, z: 0 }, { maxDistance, includePassableBlocks: false, includeLiquidBlocks: false });
        return hit ? round(t.relative(hit.block.location).y + hit.faceLocation.y) + String(hit.face)[0] : "-";
    };
    t.set(0, 1, 0, "minecraft:waterlily");
    t.set(1, 1, 0, "minecraft:oak_slab");
    for (const [name, x] of [["pad", 0.5], ["pad corner", 0.09], ["slab", 1.5], ["stone", 2.5]]) t.log(name, [1.05, 1.11, 1.3, 1.45, 1.6, 1.9, 2.01, 2.21, 2.41, 2.6, 2.9, 3.05].map((y) => `${y}: ${[1, 2, 3].map((n) => look(x, y, n)).join(" ")}`));
    // How soon a script sees what it has done itself
    const player = t.player(5, 0, 5), speed = () => round(player.getVelocity().y), ways = {};
    await t.wait(10);
    for (const [name, x, y, pushes] of [["ground", 5.5, 0, [1.5]], ["air", 5.5, 4, [1.5]], ["twice", 5.5, 4, [1.5, 0.42]]]) {
        await hang(t, player, x, y + 1, 5.5);
        await put(t, player, x, y, 5.5);
        ways[name] = [speed()];
        for (const up of pushes) {
            player.clearVelocity();
            ways[name].push(speed());
            player.applyKnockback({ x: 0, z: 0 }, up);
            ways[name].push(speed());
        }
        for (let i = 0; i < 5; i++) { await t.wait(1); ways[name].push(`${round(high(t, player))} ${speed()}`); }
        await land(t, player, 5.5, 5.5);
    }
    player.teleport(t.at(5.5, 3, 5.5));
    ways.teleported = [speed()];
    for (let i = 0; i < 5; i++) { await t.wait(1); ways.teleported.push(`${round(high(t, player))} ${speed()}`); }
    t.log(ways);
    const noted = [], note = system.afterEvents.scriptEventReceive.subscribe(({ id }) => noted.push([id, system.currentTick, speed(), t.held(player)?.typeId]));
    t.cleanup.push(() => system.afterEvents.scriptEventReceive.unsubscribe(note));
    system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot: 0, charge: 1, damage: 0 }));
    await t.wait(4);
    await hang(t, player, 5.5, 4, 5.5);
    await put(t, player, 5.5, 3, 5.5);
    player.isSneaking = true;
    noted.length = 0;
    system.sendScriptEvent(`${Q}hammer_leap`, player.name);
    system.sendScriptEvent(`${Q}boots_press`, JSON.stringify({ player: player.name, steer: NOWHERE }));
    noted.push(["sent", system.currentTick, speed(), t.held(player)?.typeId]);
    await t.wait(2);
    t.log("messages", noted);
    // Below the world
    t.wear(player, "Feet", BOOTS);
    player.teleport(t.at(5.5, -9, 5.5));
    await t.wait(1);
    press(player);
    await t.wait(1);
    t.log("below the world", round(high(t, player)));
}, { ticks: 400 });
