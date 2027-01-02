import { Difficulty, Direction, EnchantmentType, EnchantmentTypes, EntityDamageCause as Cause, EquipmentSlot, GameMode, InputPermissionCategory, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", Q = "quality_of_life:", SLASH = `${Q}katana`, DASH = `${Q}dash_katana`, SWORD = `${M}iron_sword`, COOLDOWN = "quality_of_life_dash_katana";
/** When the way begins, how long it takes, how long one is unhurt after it, and how long the recharge is, in ticks. */
const CROSSING = 2, RUSH = 6, AFTER = 2, REST = 200, FAR = 7;
const { Mainhand, Offhand } = EquipmentSlot;
const round = (n) => Math.round(n * 100) / 100;
const spot = ({ x, y, z }) => [x, y, z].map(round).join(" ");
const handOf = (player, slot = Mainhand) => player.getComponent("minecraft:equippable").getEquipment(slot);
const wearOf = (player) => [Mainhand, Offhand].map((slot) => {
    const katana = handOf(player, slot);
    return katana?.getComponent("minecraft:durability")?.damage;
});
const healthOf = (e) => e.getComponent("minecraft:health");
const lossOf = (e) => round(healthOf(e).effectiveMax - healthOf(e).currentValue);
const hungerOf = (player) => player.getComponent("minecraft:player.hunger");
const foodOf = (player) => hungerOf(player).currentValue;
const same = (t, value, expected, message) => t.equal(JSON.stringify(value), JSON.stringify(expected), message);

/** @param {string} type @param {number} damage how far it is worn out @param {Record<string, number>} enchantments such as { sharpness: 5 } */
function made(type = DASH, damage = 0, enchantments = {}) {
    const stack = new ItemStack(type);
    if (damage) stack.getComponent("minecraft:durability").damage = damage;
    for (const [name, level] of Object.entries(enchantments)) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(name), level });
    return stack;
}
/** @param {any} player @param {ItemStack | null} [main] null for nothing @param {ItemStack | null} [off] */
function arm(player, main = made(), off = made()) {
    player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, main ?? undefined);
    player.getComponent("minecraft:equippable").setEquipment(Offhand, off ?? undefined);
}

/** What the add-on says about somebody. */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life_test:dash" && id !== "quality_of_life_test:guard") return;
    const answer = JSON.parse(message);
    answers.set(answer.player, { ...answers.get(answer.player), ...answer });
});
async function look(t, player) {
    answers.delete(player.id);
    player.runCommand("scriptevent quality_of_life:dash_look");
    player.runCommand("scriptevent quality_of_life:guard_look");
    await t.until(() => answers.get(player.id)?.dashes !== undefined && answers.get(player.id)?.guards !== undefined, 10, "an answer about the dash");
    return answers.get(player.id);
}
/** Uses the katana. Simulated players can't do that right after a click, and real ones can. */
const use = (player) => player.runCommand("scriptevent quality_of_life:guard_use");
const rest = (player, ticks) => player.runCommand(`scriptevent quality_of_life:dash_rest ${ticks}`);

/** Somebody with two Dash Katanas who looks to +z, fed and healthy. */
async function fighter(t, { x = 0, y = 0, z = 0, mode = GameMode.Survival } = {}) {
    const player = t.player(x, y, z, { mode });
    await t.wait(12);
    arm(player);
    player.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
    player.teleport(t.at(x + 0.5, y, z + 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(3);
    return player;
}
/** Somebody dashes from a place, and stands there first. Tells where they were in each tick. */
async function dash(t, player, { x = 0.5, y = 0, z = 0.5, yaw = 0, pitch = 0, main = made(), off = made(), food = 20, ticks = 20, each = (/** @type {number} */ _) => {}, wait = 6, goes = true } = {}) {
    rest(player, 0);
    for (const { typeId } of player.getEffects()) if (!/resistance|health_boost|levitation|strength|weakness/.test(typeId)) player.removeEffect(typeId);
    player.extinguishFire();
    healthOf(player).resetToMaxValue();
    hungerOf(player)?.setCurrentValue(food);
    arm(player, main, off);
    player.teleport(t.at(x, y, z), { rotation: { x: pitch, y: yaw } });
    await t.wait(wait);
    player.teleport(t.at(x, y, z), { rotation: { x: pitch, y: yaw } });
    return rush(t, player, { ticks, each, goes });
}
/** The dash itself, from where somebody is. */
async function rush(t, player, { ticks = 20, each = (/** @type {number} */ _) => {}, goes = true } = {}) {
    const from = t.relative(player.location), way = player.getRotation().y * Math.PI / 180, path = [];
    player.useItemInSlot(player.selectedSlotIndex);
    await t.wait(1);
    const seen = goes ? look(t, player) : undefined;
    for (let i = 0; i < ticks; i++) {
        const at = t.relative(player.location), dx = at.x - from.x, dz = at.z - from.z;
        path.push({ far: round(-Math.sin(way) * dx + Math.cos(way) * dz), aside: round(Math.cos(way) * dx + Math.sin(way) * dz), up: round(at.y - from.y), on: player.isOnGround });
        each(i);
        await t.wait(1);
    }
    const now = await seen;
    if (now) t.ok(now.dashes, `there is no dash: ${JSON.stringify({ ...now, cooldown: player.getItemCooldown(COOLDOWN), food: foodOf(player), lost: lossOf(player), on: player.isOnGround, at: t.relative(player.location) })}`);
    return { from, path, far: path.at(-1).far, aside: path.at(-1).aside, up: path.at(-1).up };
}
const drawn = (path) => path.map(({ far, up, on }) => `${far}${up ? `/${up}` : ""}${on ? "" : "~"}`).join(" ");
/** Whether the body of somebody is inside of a solid block. */
function isInside(t, player) {
    const { x, y, z } = player.location;
    return [-0.28, 0.28].some((dx) => [-0.28, 0.28].some((dz) => [0.1, 0.9, 1.7].some((dy) => {
        const block = player.dimension.getBlock({ x: x + dx, y: y + dy, z: z + dz });
        return block?.typeId === "minecraft:stone";
    })));
}
/** Some husks come with armor. */
const undress = (mob) => ["head", "chest", "legs", "feet"].forEach((slot) => void mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`));
/** Somebody who stands there and does nothing by themselves. */
function still(t, type, x, z, y = 0) {
    // A young hoglin drops nothing, and a young husk gives more xp
    const spawnEvent = { hoglin: "spawn_adult", husk: "minecraft:as_adult", piglin: "spawn_adult", zombie_pigman: "spawn_adult" }[type], mob = t.spawn(type.includes(":") ? type : M + type, x, y, z, spawnEvent && { spawnEvent });
    if (type === "husk") undress(mob);
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    mob.addEffect("weakness", 20000, { amplifier: 250, showParticles: false });
    return mob;
}
const hit = (player, damage, cause, by) => player.applyDamage(damage, { cause, damagingEntity: by });

test("a dash on flat ground", async (t) => {
    const player = await fighter(t);
    const { path, far, up } = await dash(t, player);
    t.log("way", drawn(path));
    t.near(far, FAR, 0.3, "how far it goes");
    t.equal(up, 0, "how high it ends");
    const there = path.findIndex((at) => at.far > FAR - 0.4), begins = path.findIndex((at) => at.far > 0.3);
    t.ok(there - begins <= RUSH, `it takes ${there - begins} ticks`);
    t.ok(path.every((at, i) => !i || at.far >= path[i - 1].far - 0.02), "it goes back");
    t.equal(20 - foodOf(player), 1, "food");
    same(t, wearOf(player), [2, 2], "how much the katanas are worn");
    const { dashes, guards, waits } = await look(t, player);
    t.ok(!dashes && !guards, "it goes on");
    t.near(waits, REST - 12, 6, "how long it rests");
    t.near(player.getItemCooldown(COOLDOWN), waits, 2, "what the katanas show");
    t.equal(player.getItemCooldown("quality_of_life_katana"), 0, "the Slash Katana rests too");
    // At a block the game lets somebody use what rests
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    t.set(0, 0, 2, "minecraft:stone");
    await t.wait(10);
    player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
    await t.wait(3);
    const early = await look(t, player);
    t.ok(!early.dashes && /^rests \d$/.test(early.says ?? ""), `too early it says ${early.says}`);
    t.set(0, 0, 2, "minecraft:air");
    await t.until(() => player.getItemCooldown(COOLDOWN) === 0, 200, "the katanas are ready again");
    await t.wait(2);
    const again = await rush(t, player);
    t.near(again.far, FAR, 0.3, "the second one");
}, { ticks: 900 });

test("only two Dash Katanas dash", async (t) => {
    const player = await fighter(t);
    for (const [name, main, off, dashes, guards] of /** @type {[string, string, string, boolean, boolean][]} */ ([["dash and slash", DASH, SLASH, false, false], ["slash and dash", SLASH, DASH, false, false], ["two slash", SLASH, SLASH, false, true], ["two dash", DASH, DASH, true, false]])) {
        rest(player, 0);
        player.runCommand("scriptevent quality_of_life:guard_rest 0");
        arm(player, made(main), made(off));
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(5);
        player.useItemInSlot(0);
        await t.wait(1);
        const answer = await look(t, player);
        same(t, [answer.dashes, answer.guards, answer.says], [dashes, guards, dashes || guards ? undefined : "same"], name);
        await t.wait(60);
        const after = await look(t, player);
        t.ok(!after.guards && !after.dashes, `${name}: it goes on`);
        same(t, [after.rests > 0, after.waits > 0], [guards, dashes], `${name}: what rests`);
        t.log(name, "rests", after.rests, after.waits, t.relative(player.location).z);
    }
    for (const [name, main, off] of [["one", made(), undefined], ["with a sword", made(), new ItemStack("minecraft:iron_sword")], ["in the other hand", undefined, made()]]) {
        rest(player, 0);
        player.getComponent("minecraft:inventory").container.setItem(0, main);
        player.getComponent("minecraft:equippable").setEquipment(Offhand, off);
        await t.wait(3);
        player.useItemInSlot(0);
        await t.wait(1);
        t.ok(!(await look(t, player)).dashes, name);
    }
    // Each has a recharge of its own
    rest(player, 100);
    player.runCommand("scriptevent quality_of_life:guard_rest 0");
    arm(player, made(SLASH), made(SLASH));
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(1);
    t.ok((await look(t, player)).guards, "the block waits for the dash");
    await t.wait(60);
    rest(player, 0);
    arm(player);
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(1);
    t.ok((await look(t, player)).dashes, "the dash waits for the block");
}, { ticks: 1200 });

test("what stops a dash, and what doesn't", async (t) => {
    const player = await fighter(t);
    /** A door in a wall. @param {string} way @param {boolean} open_bit */
    const door = (way, open_bit) => {
        t.fill(-3, 0, 4, -1, 2, 4, M + "stone");
        t.fill(1, 0, 4, 3, 2, 4, M + "stone");
        for (const upper_block_bit of [false, true]) t.set(0, upper_block_bit ? 1 : 0, 4, M + "wooden_door", { "minecraft:cardinal_direction": way, open_bit, upper_block_bit });
    };
    /** @type {[string, () => void, number, number][]} */
    const walls = [
        ["a wall", () => t.fill(-3, 0, 4, 3, 2, 4, M + "stone"), 3.1, 3.3], ["right in front of a wall", () => t.fill(-3, 0, 1, 3, 2, 1, M + "stone"), 0, 0.3],
        ["a fence", () => t.fill(-3, 0, 4, 3, 0, 4, M + "oak_fence"), 3.3, 3.7], ["a stone wall", () => t.fill(-3, 0, 4, 3, 0, 4, M + "cobblestone_wall"), 3.2, 3.7], ["panes", () => t.fill(-3, 0, 4, 3, 1, 4, M + "glass_pane"), 3.4, 3.8],
        // To the north and the south its way is along the wall
        ...["north", "east", "south", "west"].flatMap((way) => [false, true].map((isOpen) => /** @type {[string, () => void, number, number]} */ ([`${isOpen ? "an open" : "a closed"} door to the ${way}`, () => door(way, isOpen), .../** @type {[number, number]} */ (/north|south/.test(way) === isOpen ? [3, 4.1] : [6.9, 7.1])]))),
        ["a closed gate", () => t.fill(-3, 0, 4, 3, 0, 4, M + "fence_gate"), 3.3, 3.7], ["an open gate", () => t.fill(-3, 0, 4, 3, 0, 4, M + "fence_gate", { open_bit: true }), 6.7, 7.3],
        ["two blocks high", () => t.fill(-3, 0, 4, 3, 1, 4, M + "stone"), 3.1, 3.3], ["a low roof", () => t.fill(-3, 1, 4, 3, 1, 6, M + "stone"), 3.1, 3.3], ["a tunnel", () => t.fill(-3, 2, 3, 3, 2, 10, M + "stone"), 6.7, 7.3],
        ["grass and flowers", () => t.fill(-3, 0, 2, 3, 0, 9, M + "short_grass"), 6.7, 7.3], ["a carpet", () => t.fill(-3, 0, 3, 3, 0, 5, M + "white_carpet"), 6.7, 7.3], ["snow", () => t.fill(-3, 0, 3, 3, 0, 5, M + "snow_layer", { height: 3 }), 6.5, 7.3],
        ["a gap between two walls", () => { t.fill(-3, 0, 4, -1, 2, 6, M + "stone"); t.fill(1, 0, 4, 3, 2, 6, M + "stone"); }, 6.7, 7.3],
        ["a cobweb", () => t.fill(-3, 0, 4, 3, 1, 4, M + "web"), 3.3, 4.7], ["roots", () => t.fill(-3, 0, 4, 3, 0, 4, `${Q}slowing_roots`), 3.3, 4.7], ["thorny roots", () => t.fill(-3, 0, 4, 3, 0, 4, `${Q}thorny_roots`), 3.3, 4.7],
    ];
    let bad = "";
    for (const [name, build, least, most] of walls) {
        t.fill(-3, 0, 1, 3, 4, 12, M + "air");
        build();
        const { path, far } = await dash(t, player, { ticks: 14 });
        t.log(name, drawn(path), name.includes("door") ? t.block(0, 0, 4).typeId : "");
        if (name.includes("door") && path.some(({ up }) => up > 0.1)) bad += `up at ${name}. `;
        if (far < least || far > most) bad += `${name}: ${far}. `;
        if (isInside(t, player)) bad += `inside of ${name}. `;
    }
    t.equal(bad, "", "walls");
}, { ticks: 1500 });

test("stairs, steps and slopes", async (t) => {
    const player = await fighter(t);
    /** @type {[string, () => void, [number, number], [number, number], number?][]} */
    const ways = [
        ["one step up", () => t.fill(-2, 0, 3, 2, 0, 12, M + "stone"), [6.6, 7.4], [1, 1]],
        ["six steps up", () => { for (let i = 0; i < 6; i++) t.fill(-2, 0, 2 + i, 2, i, 12, M + "stone"); }, [5, 7.4], [4, 6]],
        ["stairs with a low roof", () => { for (let i = 0; i < 6; i++) { t.fill(-2, 0, 2 + i, 2, i, 12, M + "stone"); t.fill(-2, i + 4, 2 + i, 2, i + 4, 2 + i, M + "stone"); } }, [4, 7.4], [3, 6]],
        ["stairs up", () => { for (let i = 0; i < 6; i++) { if (i) t.fill(-2, 0, 2 + i, 2, i - 1, 2 + i, M + "stone"); t.fill(-2, i, 2 + i, 2, i, 2 + i, M + "oak_stairs", { weirdo_direction: 2 }); } t.fill(-2, 0, 8, 2, 5, 12, M + "stone"); }, [5, 7.4], [4, 6]],
        ["slabs up", () => { for (let i = 0; i < 4; i++) t.fill(-2, i, 2 + 2 * i, 2, i, 2 + 2 * i, M + "stone_block_slab"), t.fill(-2, 0, 3 + 2 * i, 2, i, 12, M + "stone"); }, [5, 7.4], [2, 4]],
        ["stairs down", () => { t.fill(-2, 0, 0, 2, 5, 0, M + "stone"); for (let i = 0; i < 6; i++) t.fill(-2, 0, 1 + i, 2, 5 - i, 1 + i, M + "stone"); }, [6.6, 7.4], [-6, -4], 6],
        ["off an edge", () => t.fill(-2, 0, 0, 2, 5, 2, M + "stone"), [7, 10], [-6, -6], 6],
        ["over a hole", () => { t.fill(-2, 0, 0, 2, 1, 2, M + "stone"); t.fill(-2, 0, 5, 2, 1, 12, M + "stone"); }, [6.6, 7.4], [0, 0], 2],
        ["a step under a low roof", () => { t.fill(-2, 0, 3, 2, 0, 12, M + "stone"); t.fill(-2, 2, 3, 2, 2, 12, M + "stone"); }, [2.1, 2.4], [0, 0]],
    ];
    let bad = "";
    for (const [name, build, far, up, y = 0] of ways) {
        t.fill(-3, 0, 0, 3, 8, 14, M + "air");
        build();
        const way = await dash(t, player, { y, ticks: 24 });
        t.log(name, drawn(way.path));
        if (way.far < far[0] || way.far > far[1] || way.up < up[0] - 0.02 || way.up > up[1] + 0.02) bad += `${name}: ${way.far} far and ${way.up} up. `;
        if (isInside(t, player)) bad += `inside of ${name}. `;
    }
    t.equal(bad, "", "steps");
}, { ticks: 1500 });

test("along walls, around corners and in water", async (t) => {
    const player = await fighter(t);
    let bad = "";
    // Along a wall that one only brushes, and straight into a corner
    for (const [name, yaw, least, most] of /** @type {[string, number, number, number][]} */ ([["along a wall", -8, 5, 7.1], ["at a slant", -30, 1, 7.1], ["steeply", -70, 0.2, 3], ["into a corner", -45, 0, 1.2]])) {
        t.fill(-4, 0, 0, 4, 3, 14, M + "air");
        t.fill(1, 0, 0, 1, 2, 14, M + "stone");
        if (name === "into a corner") t.fill(-4, 0, 1, 1, 2, 1, M + "stone");
        const way = await dash(t, player, { yaw, ticks: 14 });
        t.log(name, drawn(way.path), "aside", way.aside);
        if (way.far < least || way.far > most || isInside(t, player)) bad += `${name}: ${way.far}. `;
    }
    t.fill(-4, 0, 0, 4, 3, 14, M + "air");
    // Past a corner that is in the way with an edge of the body
    t.fill(1, 0, 4, 3, 2, 5, M + "stone");
    const past = await dash(t, player, { x: 0.75, ticks: 14 });
    t.log("past an edge", drawn(past.path), "aside", past.aside);
    t.fill(-4, 0, 0, 4, 3, 14, M + "air");
    // One deep: the feet are in water
    t.fill(-3, -1, 0, 3, -1, 12, M + "water");
    const wading = await dash(t, player, { y: -1, ticks: 20 });
    t.log("in water", drawn(wading.path));
    t.near(wading.far, FAR / 2, 0.4, "how far it goes in water");
    // From land it goes level over it, and then they fall in
    t.fill(-3, -1, 0, 3, -1, 2, M + "stone");
    const into = await dash(t, player, { ticks: 30 });
    t.log("into water", drawn(into.path));
    t.near(into.path.find(({ up }) => up < -0.05)?.far ?? 0, FAR, 0.6, "how far it goes level above water");
    t.equal(into.up, -1, "how deep they end in it");
    // Lava that meets water turns into stone
    t.fill(-3, -1, 0, 3, -1, 12, M + "stone");
    await t.wait(20);
    t.fill(-3, -1, 0, 3, -1, 12, M + "lava");
    const hot = await dash(t, player, { y: -1, ticks: 11, wait: 2 });
    t.log("in lava", drawn(hot.path));
    t.near(hot.far, FAR / 2, 0.4, "how far it goes in lava");
    t.fill(-3, -1, 0, 3, -1, 12, M + "stone");
    player.teleport(t.at(0.5, 0, 0.5));
    await t.wait(2);
    player.extinguishFire();
    // Under water there is none
    t.fill(-3, 0, 0, 3, 3, 12, M + "water");
    await dash(t, player, { ticks: 5, goes: false });
    t.ok(!(await look(t, player)).dashes, "it works under water");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge under water");
    t.fill(-3, 0, 0, 3, 3, 12, M + "air");
    t.fill(-3, -1, 0, 3, -1, 12, M + "grass_block");
    t.equal(bad, "", "walls");
}, { ticks: 1500 });

test("over water and lava", async (t) => {
    const player = await fighter(t);
    let bad = "";
    /** Ground with pools in it that are one deep, from one z to another. @param {[number, number, string][]} pools */
    const dig = async (...pools) => {
        player.teleport(t.at(0.5, 0, -4.5));
        // Lava that meets water turns into stone
        t.fill(-3, -1, -1, 3, -1, 14, M + "stone");
        await t.wait(10);
        for (const [from, to, type] of pools) t.fill(-2, -1, from, 2, -1, to, M + type);
    };
    // Right down to the bottom it only goes without water. That is a slope like any other
    for (const [name, type] of [["water", "water"], ["lava", "lava"], ["slabs in water", "stone_block_slab"]]) {
        await dig([2, 6, type]);
        if (name === "slabs in water") for (let x = -2; x < 3; x++) for (let z = 2; z < 7; z++) t.block(x, -1, z).setWaterlogged(true);
        const { path, far, up } = await dash(t, player, { ticks: 30, wait: 3 });
        t.log(name, drawn(path), "lost", lossOf(player));
        if (path.some((at) => Math.abs(at.up) > 0.05)) bad += `${name}: they go down. `;
        if (Math.abs(far - FAR) > 0.3 || up || lossOf(player) || player.hasComponent("minecraft:onfire")) bad += `${name}: ${far} far, ${up} up, lost ${lossOf(player)}. `;
    }
    // Who begins in water climbs out of it, and then goes over the next pool
    await dig([-1, 0, "water"], [3, 4, "lava"]);
    const { path, far, up } = await dash(t, player, { y: -1, ticks: 30, wait: 3 });
    t.log("out of water and over lava", drawn(path), "lost", lossOf(player));
    if (path.some((at, i) => i && at.up < path[i - 1].up - 0.05) || far < 5.2 || up !== 1 || lossOf(player)) bad += `out of water: ${far} far, ${up} up, lost ${lossOf(player)}. `;
    // And who begins in lava wades through it
    await dig([-1, 9, "lava"]);
    const slow = await dash(t, player, { y: -1, ticks: 9, wait: 2 });
    t.log("from lava", drawn(slow.path));
    if (Math.abs(slow.far - FAR / 2) > 0.4 || slow.up) bad += `in lava: ${slow.far} far, ${slow.up} up. `;
    await dig();
    player.extinguishFire();
    t.equal(bad, "", "pools");
}, { ticks: 900 });

test("through the air", async (t) => {
    const player = await fighter(t, { z: -20 });
    /** @param {number} early after how many ticks of the jump */
    const jump = async (early) => {
        rest(player, 0);
        player.teleport(t.at(0.5, 4, -19.5), { rotation: { x: 0, y: 0 } });
        await t.wait(8);
        player.jump();
        await t.wait(early);
        const way = await rush(t, player, { ticks: 40 });
        return way;
    };
    t.fill(-2, 0, -22, 2, 3, -19, M + "stone");
    for (const early of [1, 4, 8]) {
        const { from, path } = await jump(early), high = path.filter(({ up }) => up >= -0.01 - (from.y - 4)).at(-1);
        t.log(`dash ${early} ticks after the jump, ${round(from.y - 4)} high:`, drawn(path.slice(0, 24)), "so far until the same height", high?.far);
        t.ok(path.slice(2, 8).every(({ up }) => Math.abs(up - path[3].up) < 0.1), "it isn't level");
    }
    // Somebody who runs and jumps at the edge, and dashes in the middle of the jump or later
    let most = 0;
    for (const early of [1, 4, 7]) {
        rest(player, 0);
        t.fill(-2, 0, -40, 2, 3, -20, M + "stone");
        t.fill(-2, 0, -19, 2, 3, -19, M + "air");
        player.teleport(t.at(0.5, 4, -30), { rotation: { x: 0, y: 0 } });
        await t.wait(5);
        player.isSprinting = true;
        player.moveRelative(0, 1, 1);
        await t.until(() => t.relative(player.location).z > -19.4, 60, "the edge");
        player.jump();
        await t.wait(early);
        player.useItemInSlot(0);
        let far = 0;
        for (let i = 0; i < 40; i++) {
            await t.wait(1);
            const at = t.relative(player.location);
            if (at.y >= 4) far = at.z + 19;
        }
        player.stopMoving();
        t.log(`over a gap with a dash ${early} ticks after the jump:`, round(far + 0.3), "blocks");
        most = Math.max(most, far + 0.3);
    }
    t.ok(most > 10 && most < 12.5, `over a gap it is ${most}`);
    player.isSprinting = false;
    t.fill(-2, 0, -40, 2, 3, -23, M + "air");
    // One until the feet are on something
    rest(player, 0);
    await t.wait(8);
    healthOf(player).resetToMaxValue();
    player.teleport(t.at(0.5, 17, -19.5), { rotation: { x: 0, y: 0 } });
    await t.wait(2);
    await rush(t, player, { ticks: 10 });
    rest(player, 0);
    await t.wait(2);
    t.ok(!player.isOnGround, "they are down already");
    await rush(t, player, { ticks: 2, goes: false });
    t.ok(!(await look(t, player)).dashes, "a second one in the air");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge of the second one");
    await t.until(() => player.isOnGround, 60, "the ground");
    await t.wait(3);
    await rush(t, player, { ticks: 2 });
}, { ticks: 900 });

test("falls", async (t) => {
    const player = await fighter(t);
    /** @param {number} high @param {number | undefined} wait when the dash begins */
    const fall = async (high, wait) => {
        rest(player, 0);
        healthOf(player).resetToMaxValue();
        hungerOf(player).setCurrentValue(10);
        player.teleport(t.at(0.5, high, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(1);
        if (wait !== undefined) {
            if (wait) await t.wait(wait);
            else await t.until(() => t.relative(player.location).y < 2.2, 60, "the way down");
            player.useItemInSlot(0);
        }
        await t.wait(3);
        await t.until(() => player.isOnGround, 100, "the ground");
        await t.wait(4);
        const lost = lossOf(player);
        t.log(`from ${high}`, wait === undefined ? "without a dash" : wait ? `with a dash after ${wait} ticks` : "with a dash right above the ground", "lost", lost);
        return lost;
    };
    const plain = await fall(13, undefined);
    await t.wait(15);
    const early = await fall(13, 2);
    await t.wait(15);
    const late = await fall(13, 8);
    t.ok(plain > 6, "a fall does nothing");
    t.near(early, plain, 1, "a dash at the beginning of a fall");
    t.near(late, plain, 1, "a dash in the middle of a fall");
    // Only who lands while nothing hurts them loses nothing
    await t.wait(15);
    t.equal(await fall(13, 0), 0, "landing while they dash");
    await t.wait(15);
    t.ok(await fall(7, undefined) >= 3, "and the next fall");
}, { ticks: 900 });

/** What a script can hurt somebody with. The next test has real fire, because the game doesn't tell about a burn that a script does. */
const EVERYTHING = Object.values(Cause).filter((cause) => cause !== Cause.none && cause !== Cause.fireTick && cause !== Cause.selfDestruct && cause !== Cause.void);
test("nothing hurts meanwhile, and everything does after that", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", -4, 0);
    // In each tick from the use on
    const hurt = [], moved = [], ways = [];
    for (let when = 1; when < 15; when++) {
        husk.teleport(t.at(-4, 0, 0));
        healthOf(player).resetToMaxValue();
        rest(player, 0);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(14);
        player.useItemInSlot(0);
        await t.wait(when);
        ways.push(round(t.relative(player.location).z - 0.5));
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(1);
        hurt.push(lossOf(player));
        await t.wait(9);
        moved.push(round(t.relative(player.location).z - 0.5));
    }
    const arrives = ways.findIndex((far) => far > FAR - 0.1);
    t.log("a hit 1, 2, 3 ... ticks after the use did", hurt.join(" "), "where they were", ways.join(" "), "and they got", moved.join(" "));
    t.ok(hurt.slice(0, arrives + AFTER).every((loss) => loss === 0), "a hit gets through");
    t.ok(hurt.slice(arrives + AFTER + 1).every((loss) => loss > 0), "nothing hurts them after that");
    t.ok(moved.slice(0, arrives + AFTER).every((far) => Math.abs(far - FAR) < 0.5), "a hit pushes them");
    let bad = "";
    for (const cause of EVERYTHING) {
        await dash(t, player, { ticks: 1, wait: 12 });
        await t.wait(3);
        try {
            hit(player, 4, cause, husk);
        } catch {
            await t.wait(8);
            continue;
        }
        await t.wait(1);
        if (lossOf(player)) bad += `${cause}: ${lossOf(player)}. `;
        await t.wait(6);
    }
    t.equal(bad, "", "what hurts them");
    // Who hits them doesn't stop for that either
    const stays = still(t, "ravager", 0, 4);
    await dash(t, player, { ticks: 10 });
    t.equal(lossOf(player), 0, "what a ravager did");
    stays.remove();
}, { ticks: 3000 });

test("what still gets through: the void and /kill", async (t) => {
    const player = await fighter(t), other = await fighter(t, { x: 10 });
    await dash(t, player, { ticks: 1 });
    await t.wait(3);
    hit(player, 4, Cause.void);
    await t.wait(1);
    t.equal(lossOf(player), 4, "what the void does");
    other.useItemInSlot(0);
    await t.wait(4);
    other.runCommand("kill @s");
    await t.wait(2);
    t.ok(healthOf(other).currentValue <= 0, "/kill does nothing");
});

test("effects, fire and lava", async (t) => {
    const player = await fighter(t);
    await dash(t, player, { ticks: 1 });
    await t.wait(2);
    for (const effect of ["poison", "wither", "slowness", "levitation"]) player.addEffect(effect, 100);
    player.addEffect("speed", 100);
    player.setOnFire(5, true);
    await t.wait(2);
    const effects = player.getEffects().map(({ typeId }) => typeId);
    t.log("effects", effects, "burns", player.hasComponent("minecraft:onfire"));
    t.ok(!effects.some((name) => /poison|wither|slowness|levitation/.test(name)) && effects.length === 1, "bad effects");
    t.ok(!player.hasComponent("minecraft:onfire"), "fire");
    await t.wait(20);
    t.equal(lossOf(player), 0, "what the fire did");
    // Through lava and fire
    t.fill(-1, -1, 3, 1, -1, 5, M + "lava");
    const way = await dash(t, player, { ticks: 30 });
    t.log("over lava", drawn(way.path), "lost", lossOf(player), player.hasComponent("minecraft:onfire"));
    t.equal(lossOf(player), 0, "lava that they passed");
    t.ok(way.path.every(({ up }) => Math.abs(up) < 0.05), "they go through the lava, and not over it");
    t.fill(-1, -1, 3, 1, -1, 5, M + "netherrack");
    t.fill(-1, 0, 3, 1, 0, 5, M + "fire");
    await dash(t, player, { ticks: 30 });
    t.equal(lossOf(player), 0, "fire that they passed");
    t.ok(!player.hasComponent("minecraft:onfire"), "fire lit them");
    t.fill(-1, 0, 3, 1, 0, 5, M + "air");
    // Whoever ends in lava burns
    t.fill(-1, -1, 6, 1, -1, 9, M + "lava");
    await dash(t, player, { ticks: 40 });
    t.log("in lava they lost", lossOf(player));
    t.ok(lossOf(player) > 0 || !healthOf(player), "lava does nothing");
    // Who burns already isn't hurt on the way, and goes on burning after that
    t.fill(-1, -1, 6, 1, -1, 9, M + "stone");
    player.extinguishFire();
    player.teleport(t.at(0.5, 0, 0.5));
    await t.wait(12);
    player.setOnFire(8, true);
    await t.wait(3);
    rest(player, 0);
    await t.wait(6);
    await rush(t, player, { ticks: 1 });
    healthOf(player).resetToMaxValue();
    await t.wait(RUSH);
    const onWay = lossOf(player);
    await t.wait(40);
    t.log("who burned before lost on the way", onWay, "and after that", lossOf(player));
    t.equal(onWay, 0, "what the fire did on the way");
    t.ok(lossOf(player) > 0, "the fire from before is out");
    player.extinguishFire();
}, { ticks: 900 });

test("who is hit: one, and the first five of eight", async (t) => {
    const player = await fighter(t);
    const one = still(t, "husk", 0, 3);
    await t.wait(10);
    const before = { ...one.location }, losses = [];
    await dash(t, player, { ticks: 60, each: () => losses.push(one.isValid ? lossOf(one) : "-") });
    t.log("one husk", losses.join(" "), "moved", round(Math.hypot(one.location.x - before.x, one.location.z - before.z)));
    t.near(Math.max(...losses), 5.9 + 4, 0.05, "what a husk loses in all");
    same(t, wearOf(player), [3, 3], "how much the katanas are worn with one enemy");
    t.ok(Math.hypot(one.location.x - before.x, one.location.z - before.z) < 1, "it is pushed");
    one.remove();
    const row = Array.from({ length: 8 }, (_, i) => still(t, "husk", 0, 1 + i * 0.8 - 0.5));
    await t.wait(10);
    await dash(t, player, { ticks: 70 });
    const lost = row.map(lossOf);
    t.log("eight in a row lost", lost, "worn", wearOf(player));
    t.equal(lost.filter((loss) => loss > 0).length, 5, "how many it hits");
    t.ok(lost.slice(0, 5).every((loss) => loss > 9 && loss < 10.1), "the first five");
    same(t, wearOf(player), [7, 7], "how much the katanas are worn with five");
    for (const husk of row) husk.remove();
    // To the sides: 0.3 for the body, 0.5 more, and 0.3 for the husk
    for (const [aside, isHit] of [[0.9, true], [1.3, false], [-0.9, true], [-1.3, false]]) {
        const husk = still(t, "husk", 0, 3);
        husk.teleport(t.at(0.5 + Number(aside), 0, 3.5));
        await dash(t, player, { ticks: 14 });
        t.equal(lossOf(husk) > 0, isHit, `${aside} to the side`);
        husk.remove();
    }
}, { ticks: 1500 });

test("who is spared", async (t) => {
    const player = await fighter(t), pvp = world.gameRules.pvp;
    t.cleanup.push(() => { world.gameRules.pvp = pvp; });
    world.gameRules.pvp = false;
    for (const type of ["villager_v2", "iron_golem", "cow", "wolf", "snow_golem", "armor_stand"]) {
        const mob = type === "armor_stand" ? t.spawn(M + type, 0, 0, 3) : still(t, type, 0, 3);
        if (type === "wolf") mob.getComponent("minecraft:tameable")?.tame(player);
        await dash(t, player, { ticks: 24 });
        const lost = mob.isValid ? mob.getComponent("minecraft:health") ? lossOf(mob) : 0 : "gone", { z } = t.relative(player.location);
        t.log(type, "lost", lost, "way", round(z - 0.5));
        t.equal(lost, 0, `what ${type} loses`);
        t.near(z - 0.5, FAR, 0.5, `the way past ${type}`);
        mob.remove();
    }
    const friend = await fighter(t, { x: 0, z: 3 });
    await dash(t, player, { ticks: 20 });
    t.equal(lossOf(friend), 0, "another player without PvP");
    world.gameRules.pvp = true;
    friend.teleport(t.at(0.5, 0, 3.5));
    await dash(t, player, { ticks: 60 });
    t.log("with PvP another player loses", lossOf(friend));
    t.near(lossOf(friend), 10, 1.01, "another player with PvP");
    friend.teleport(t.at(20, 0, 20));
    // Behind a wall, above and below
    const husk = still(t, "husk", 1, 3);
    t.fill(1, 0, 0, 1, 2, 8, M + "air");
    for (let z = 0; z < 9; z++) for (let y = 0; y < 3; y++) t.set(1, y, z, M + "glass");
    husk.teleport(t.at(2.35, 0, 3.5));
    await dash(t, player, { x: 0.69, ticks: 20 });
    t.log("a husk behind glass loses", lossOf(husk), t.relative(husk.location));
    t.equal(lossOf(husk), 0, "through a wall");
}, { ticks: 1200, alone: true });

test("bleeding", async (t) => {
    const player = await fighter(t);
    const course = async (target, ticks = 60) => {
        const losses = [], start = lossOf(target);
        await dash(t, player, { ticks, each: () => losses.push(target.isValid ? round(lossOf(target) - start) : "-") });
        return losses;
    };
    // Armor only counts for the cut itself
    const armored = still(t, "zombie", 0, 3);
    for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) armored.runCommand(`replaceitem entity @s slot.armor.${slot.toLowerCase()} 0 diamond_${piece}`);
    await t.wait(5);
    const iron = await course(armored), cut = iron.find((loss) => loss > 0);
    t.log("in diamond armor", iron.join(" "));
    t.near(Math.max(...iron) - cut, 4, 0.05, "what it loses by bleeding");
    armored.remove();
    // It doesn't swallow the next real hit
    const husk = still(t, "husk", 0, 3);
    await dash(t, player, { ticks: 23 });
    const before = lossOf(husk);
    husk.applyDamage(4, { cause: Cause.magic });
    await t.wait(1);
    t.log("another hit in between did", round(lossOf(husk) - before));
    t.ok(lossOf(husk) - before >= 4, "the next hit is swallowed");
    husk.remove();
    // A second dash begins it again and adds nothing
    const twice = still(t, "ravager", 0, 4);
    await dash(t, player, { ticks: 28 });
    const first = lossOf(twice);
    const second = await course(twice, 60);
    t.log("first", first, "then", second.join(" "));
    t.near(Math.max(...second) - (second.find((loss) => loss >= 5) ?? 0), 4, 1.01, "what it loses after the second one");
    twice.remove();
}, { ticks: 1500 });

test("who doesn't bleed, and how it ends", async (t) => {
    const player = await fighter(t);
    for (const type of ["warden", "elder_guardian"]) {
        const boss = still(t, type, 0, 4);
        healthOf(boss).resetToMaxValue();
        boss.teleport(t.at(0.5, 0, 4.5));
        // An elder guardian hops around on land
        await dash(t, player, { ticks: 50, each: () => boss.teleport(t.at(0.5, 0, 4.5)) });
        t.log(type, "lost", lossOf(boss));
        t.near(lossOf(boss), 6, 0.01, `what ${type} loses`);
        boss.remove();
        await t.wait(2);
    }
    const victim = await fighter(t, { x: 12 });
    const cutThem = async (ticks, food = 20) => {
        await t.wait(12);
        victim.teleport(t.at(0.5, 0, 3.5), { rotation: { x: 0, y: 0 } });
        healthOf(victim).resetToMaxValue();
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
        hungerOf(victim).setCurrentValue(food);
        await dash(t, player, { ticks });
    };
    // Milk
    arm(victim, new ItemStack("minecraft:milk_bucket"), undefined);
    hungerOf(victim).setCurrentValue(10);
    await cutThem(8, 10);
    const cut = lossOf(victim);
    t.log("PvP", world.gameRules.pvp, "they are at", t.relative(victim.location), "and the player at", t.relative(player.location));
    victim.useItemInSlot(0);
    await t.until(() => handOf(victim)?.typeId !== "minecraft:milk_bucket", 60, "the milk is drunk").catch(() => t.log("the milk wasn't drunk"));
    const drunk = lossOf(victim);
    await t.wait(30);
    t.log("cut", cut, "when the milk was drunk", drunk, "later", lossOf(victim));
    t.ok(lossOf(victim) <= drunk + 0.01, "it goes on after milk");
    victim.stopUsingItem();
    // A totem saves them, and ends it
    arm(victim, new ItemStack("minecraft:stick"), new ItemStack("minecraft:totem_of_undying"));
    await cutThem(10);
    healthOf(victim).setCurrentValue(1);
    await t.until(() => handOf(victim, Offhand)?.typeId !== "minecraft:totem_of_undying", 30, "the totem");
    await t.wait(3);
    const saved = healthOf(victim).currentValue;
    await t.wait(40);
    t.log("after the totem", saved, healthOf(victim).currentValue);
    t.ok(healthOf(victim).currentValue >= saved, "it goes on after a totem");
    // Yellow hearts go first
    for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
    await cutThem(8);
    const red = lossOf(victim);
    victim.addEffect("absorption", 400, { amplifier: 3 });
    await t.wait(50);
    t.log("with yellow hearts they lost", round(lossOf(victim) - red));
    t.ok(lossOf(victim) - red <= 1.01, "yellow hearts do nothing");
}, { ticks: 1800 });

test("the wither", async (t) => {
    const player = await fighter(t), { mobGriefing } = world.gameRules;
    t.cleanup.push(() => { world.gameRules.mobGriefing = mobGriefing; });
    world.gameRules.mobGriefing = false;
    const wither = still(t, "wither", 20, 20);
    // First it grows, and nothing hurts it
    await t.until(() => { healthOf(wither).resetToMaxValue(); return wither.applyDamage(5) && lossOf(wither) > 0; }, 500, "the wither");
    const found = [];
    for (const enchantments of /** @type {Record<string, number>[]} */ ([{}, { smite: 5, fire_aspect: 2, knockback: 2 }])) {
        healthOf(wither).resetToMaxValue();
        wither.teleport(t.at(0.5, 0, 4.5));
        await dash(t, player, { main: made(DASH, 0, enchantments), ticks: 1, wait: 12 });
        const losses = [];
        for (let i = 0; i < 50; i++) {
            wither.teleport(t.at(0.5, 0, 4.5));
            losses.push(lossOf(wither));
            await t.wait(1);
        }
        t.log("the wither lost", losses.join(" "), enchantments);
        t.ok(!wither.hasComponent("minecraft:onfire"), "the wither burns");
        found.push(Math.max(...losses));
    }
    t.ok(found[0] > 3 && found[0] <= 6, "what the wither loses");
    // Smite V is worth 12 more
    t.ok(found[1] > found[0] + 9 && found[1] <= 18, "what the wither loses with Smite V");
}, { ticks: 900, alone: true });

test("who bleeds to death", async (t) => {
    const player = await fighter(t), deaths = [];
    const listener = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => deaths.push([deadEntity.typeId, damageSource.damagingEntity?.id, damageSource.cause]));
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(listener));
    const husk = still(t, "husk", 0, 3), orbs = () => t.entities("minecraft:xp_orb").length + player.getTotalXp();
    await dash(t, player, { ticks: 12 });
    healthOf(husk).setCurrentValue(1.5);
    const before = orbs();
    await t.until(() => deaths.length > 0, 40, "its death");
    await t.wait(30);
    t.log("it died", deaths, "xp", before, orbs());
    same(t, deaths[0], ["minecraft:husk", player.id, Cause.entityAttack], "who did it");
    t.ok(orbs() > before, "there is no xp");
    // The one who did it is gone
    const other = await fighter(t, { x: 10 }), cow = still(t, "husk", 10, 3);
    other.useItemInSlot(0);
    await t.wait(12);
    other.disconnect();
    healthOf(cow).setCurrentValue(1.5);
    await t.until(() => !cow.isValid || healthOf(cow)?.currentValue <= 0, 40, "its death without the player");
});

test("what it costs", async (t) => {
    const player = await fighter(t);
    for (const [food, main, off, expected] of /** @type {any[]} */ ([[20, made(), made(), [19, 2, 2, true]], [1, made(), made(), [0, 2, 2, true]], [0, made(), made(), [0, 0, 0, false]]])) {
        player.getComponent("minecraft:player.saturation").setCurrentValue(0);
        player.addEffect("hunger", 1);
        await dash(t, player, { food, main, off, ticks: 3, goes: false });
        const { dashes, says } = await look(t, player);
        same(t, [foodOf(player), ...wearOf(player), dashes], expected, `with ${food} food`);
        t.equal(says, food ? undefined : "hungry", "what it says");
        await t.wait(10);
    }
    // One that is almost broken breaks, and the dash goes on
    const katana = made(), most = katana.getComponent("minecraft:durability").maxDurability;
    const { far } = await dash(t, player, { main: made(DASH, most - 1), ticks: 20 });
    t.log("with one that breaks", far, handOf(player)?.typeId, handOf(player, Offhand)?.typeId);
    t.near(far, FAR, 0.3, "the way with one that breaks");
    t.equal(handOf(player), undefined, "it doesn't break");
    t.near((await look(t, player)).waits, REST - 12, 8, "the recharge then");
    // Unbreaking
    let worn = 0;
    for (let i = 0; i < 15; i++) {
        await dash(t, player, { main: made(DASH, 0, { unbreaking: 3 }), off: made(DASH, 0, { unbreaking: 3 }), ticks: 12 });
        worn += wearOf(player)[0] + wearOf(player)[1];
    }
    t.log("with Unbreaking III", worn, "instead of", 15 * 4);
    t.ok(worn < 30, "Unbreaking does nothing");
    // Another slot on the way: the katanas with which it began wear out, and no other ones
    const bag = player.getComponent("minecraft:inventory").container;
    for (const [name, other] of [["an apple", new ItemStack("minecraft:apple")], ["another katana", made()], ["a Slash Katana", made(SLASH)], ["nothing", undefined]]) {
        const husk = still(t, "husk", 0, 4);
        bag.setItem(4, other);
        const turned = await dash(t, player, { ticks: 20, each: (i) => { if (i === 0) player.selectedSlotIndex = 4; } });
        const held = bag.getItem(4), wornToo = held?.getComponent("minecraft:durability")?.damage;
        player.selectedSlotIndex = 0;
        t.log(`with ${name} in the hand`, turned.far, wearOf(player), wornToo, lossOf(husk));
        t.near(turned.far, FAR, 0.3, `the way with ${name} in the hand`);
        t.ok(lossOf(husk) > 0, `it cuts nobody with ${name} in the hand`);
        same(t, wearOf(player), [3, 3], `how much the katanas are worn with ${name} in the hand`);
        t.ok(!wornToo, "another katana is worn");
        husk.remove();
    }
    // And another one in the other hand
    for (const [name, other] of [["a Slash Katana", made(SLASH)], ["nothing", undefined]]) {
        const husk = still(t, "husk", 0, 4);
        const turned = await dash(t, player, { ticks: 20, each: (i) => { if (i === 0) player.getComponent("minecraft:equippable").setEquipment(Offhand, other); } });
        t.log(`with ${name} in the other hand`, turned.far, wearOf(player), lossOf(husk));
        t.near(turned.far, FAR, 0.3, `the way with ${name} in the other hand`);
        t.ok(lossOf(husk) > 0, `it cuts nobody with ${name} in the other hand`);
        husk.remove();
    }
}, { ticks: 1200 });

test("creative and peaceful", async (t) => {
    const builder = await fighter(t, { mode: GameMode.Creative }), player = await fighter(t, { x: 10 });
    await dash(t, builder, { ticks: 12 });
    same(t, wearOf(builder), [0, 0], "the katanas in creative mode");
    const before = world.getDifficulty();
    t.cleanup.push(() => world.setDifficulty(before));
    world.setDifficulty(Difficulty.Peaceful);
    await t.wait(2);
    await dash(t, player, { x: 10.5, food: 10, ticks: 12 });
    t.ok(foodOf(player) >= 10, "food in peaceful");
    same(t, wearOf(player), [2, 2], "the katanas in peaceful");
}, { alone: true });

test("when it doesn't work", async (t) => {
    const player = await fighter(t);
    /** @param {string} name @param {() => any} ready @param {() => any} [after] */
    const not = async (name, ready, after = () => {}) => {
        rest(player, 0);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(4);
        await ready();
        await t.wait(4);
        player.useItemInSlot(0);
        await t.wait(1);
        const { dashes } = await look(t, player);
        await after();
        await t.wait(2);
        t.ok(!dashes, `it works ${name}`);
        t.equal(player.getItemCooldown(COOLDOWN), 0, `the recharge ${name}`);
    };
    const cart = t.spawn("minecraft:minecart", 5, 0, 5);
    await not("in a minecart", () => cart.getComponent("minecraft:rideable").addRider(player), () => cart.getComponent("minecraft:rideable").ejectRiders());
    await not("in a cobweb", () => t.fill(0, 0, 0, 0, 1, 0, M + "web"), () => t.fill(0, 0, 0, 0, 1, 0, M + "air"));
    await not("in roots", () => t.set(0, 0, 0, `${Q}slowing_roots`), () => t.set(0, 0, 0, M + "air"));
    t.wear(player, "Chest", "minecraft:elytra");
    await not("while gliding", async () => {
        player.teleport(t.at(0.5, 30, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(4);
        player.glide();
        await t.wait(4);
        t.log("glides", player.isGliding);
    }, () => player.stopGliding());
    t.wear(player, "Chest", undefined);
    // Who mounts something on the way ends it
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(20);
    healthOf(player).resetToMaxValue();
    await dash(t, player, { ticks: 3 });
    cart.getComponent("minecraft:rideable").addRider(player);
    await t.wait(3);
    t.ok(!(await look(t, player)).dashes, "it goes on while they ride");
    hit(player, 2, Cause.magic);
    await t.wait(1);
    t.ok(lossOf(player) > 0, "nothing hurts who rides then");
}, { ticks: 900 });

test("whoever is stunned, and whoever can't be", async (t) => {
    const player = await fighter(t), other = t.player(-3, 0, 0, { mode: GameMode.Survival });
    await t.wait(12);
    t.hold(other, "minecraft:iron_sword");
    t.set(-5, 0, 0, `${Q}tesla_coil`, { [`${Q}lit`]: true });
    await t.wait(3);
    other.useItemInSlotOnBlock(0, t.at(-5, 0, 0));
    await t.wait(3);
    t.log("the sword", JSON.stringify(t.held(other).getRawLore()));
    const isStunned = () => !player.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement);
    /** The other one comes up and hits them. */
    const blow = async () => {
        const { x, y, z } = player.location;
        other.teleport({ x: x - 1.5, y, z: z + 0.5 }, { facingLocation: player.getHeadLocation() });
        await t.wait(1);
        other.attackEntity(player);
        await t.wait(1);
    };
    await dash(t, player, { ticks: 1 });
    await t.wait(4);
    await blow();
    t.ok(lossOf(player) === 0 && !isStunned(), "who dashes is stunned");
    await t.wait(20);
    rest(player, 0);
    await t.wait(8);
    await blow();
    t.ok(lossOf(player) > 0 && isStunned(), "the blow does nothing");
    use(player);
    t.ok(!(await look(t, player)).dashes, "who is stunned dashes");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge of who is stunned");
}, { ticks: 300 });

test("no clicks and no use meanwhile", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 3);
    healthOf(husk).resetToMaxValue();
    t.set(1, 0, 1, M + "chest");
    await dash(t, player, { ticks: 1, z: -3.5 });
    const cow = still(t, "cow", 0, -3);
    player.attackEntity(cow);
    player.useItemInSlot(0);
    player.useItemInSlotOnBlock(0, t.at(1, 0, 1));
    await t.wait(1);
    t.equal(lossOf(cow), 0, "a click meanwhile");
    await t.wait(20);
    cow.teleport(t.at(0.5, 0, t.relative(player.location).z + 1.8));
    await t.wait(2);
    player.attackEntity(cow);
    await t.wait(2);
    t.log("a click after that did", lossOf(cow));
    t.ok(lossOf(cow) > 0, "a click after that");
});

test("across death, leaving and another dimension", async (t) => {
    const player = await fighter(t);
    await dash(t, player, { ticks: 15 });
    player.kill();
    await t.wait(5);
    player.respawn();
    await t.wait(20);
    const dead = (await look(t, player)).waits;
    t.log("after death", dead);
    t.ok(dead > 120 && dead < 190, `death ends the recharge: ${dead}`);
    // As if they had just joined
    player.runCommand("scriptevent quality_of_life:dash_forget");
    await t.wait(25);
    const back = (await look(t, player)).waits;
    t.ok(back > 90 && back < 185, `leaving ends the recharge: ${back}`);
    // Dying in the middle
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    arm(player);
    await t.wait(10);
    hungerOf(player).setCurrentValue(20);
    await dash(t, player, { ticks: 3 });
    player.runCommand("kill @s");
    await t.wait(3);
    player.respawn();
    await t.wait(10);
    const { dashes, guards, waits } = await look(t, player);
    t.log("after dying on the way", { dashes, guards, waits });
    t.ok(!dashes && !guards && waits > 150, "the dash goes on");
    healthOf(player).resetToMaxValue();
    hit(player, 3, Cause.magic);
    await t.wait(1);
    t.ok(lossOf(player) > 0, "nothing hurts them any more");
    player.runCommand("execute in the_end run tp @s 0 100 0");
    await t.wait(40);
    const there = (await look(t, player)).waits;
    t.log("in another dimension", there, player.dimension.id, player.getItemCooldown(COOLDOWN));
    t.ok(there > 50, "another dimension ends the recharge");
}, { ticks: 900 });

test("what is as solid as a block", async (t) => {
    const player = await fighter(t);
    for (const [type, isDead] of [["boat", false], ["chest_boat", false], ["shulker", false], ["minecart", false], ["ravager", false]]) {
        const thing = type === "ravager" ? still(t, type, 0, 4) : t.spawn(M + type, 0, 0, 3);
        await t.wait(5);
        const way = await dash(t, player, { ticks: 16 });
        t.log(type, drawn(way.path));
        t.ok(way.far > 6.4 || isDead, `${type} stops them after ${way.far}`);
        thing.remove();
        await t.wait(2);
    }
    // One with a wall behind it
    const boat = t.spawn("minecraft:boat", 0, 0, 3);
    t.fill(-2, 0, 5, 2, 2, 5, M + "stone");
    await t.wait(5);
    const way = await dash(t, player, { ticks: 16 });
    t.log("a boat at a wall", drawn(way.path));
    t.ok(!isInside(t, player) && way.far < 4.3, "behind the wall");
    boat.remove();
}, { ticks: 600 });

test("a slow connection", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", -4, 0);
    t.cleanup.push(() => world.getDimension("overworld").runCommand("scriptevent quality_of_life:dash_lag 0"));
    for (const lag of [2, 4, 6, 8, 10]) {
        const five = Array.from({ length: 3 }, (_, i) => still(t, "husk", 0, 2 + i * 1.5));
        player.runCommand(`scriptevent quality_of_life:dash_lag ${lag}`);
        let most = 0;
        const way = await dash(t, player, { ticks: 30, each: (i) => {
            if (i < CROSSING + RUSH + lag - 1) hit(player, 1, Cause.entityAttack, husk);
            most = Math.max(most, lossOf(player));
        } });
        t.log(`${lag} ticks late`, drawn(way.path), "lost on the way", most, "enemies", five.map(lossOf));
        t.equal(most, 0, `what hurt them ${lag} ticks late`);
        t.ok(way.far > 5.8 && way.far < 8.6, `the way ${lag} ticks late is ${way.far}`);
        t.ok(five.every((one) => lossOf(one) > 0), "who is hit");
        for (const one of five) one.remove();
        await t.wait(3);
        hit(player, 1, Cause.magic);
        await t.wait(1);
        t.ok(lossOf(player) > 0, `nothing hurts them any more after a dash ${lag} ticks late`);
    }
    // Nobody waits for a way that isn't there
    t.fill(-3, 0, 1, 3, 2, 1, M + "stone");
    await dash(t, player, { ticks: CROSSING + 1 + AFTER + 2 });
    hit(player, 1, Cause.magic);
    await t.wait(1);
    t.ok(lossOf(player) > 0, "nothing hurts who stands at a wall");
    // The last pushes are still on their way
    await t.wait(20);
}, { ticks: 900, alone: true });

test("the edge of the loaded land", async (t) => {
    const player = await fighter(t);
    // Nothing is loaded far up north, where nobody is
    let edge = 0;
    for (let z = 40; z < 150; z++) if (!t.dimension.isChunkLoaded(t.at(0, 0, z))) { edge = z; break; }
    t.ok(edge > 0, "the land has no end");
    const way = await dash(t, player, { z: edge - 3, ticks: 20, wait: 1, goes: false }), { dashes, guards, waits } = await look(t, player);
    t.log("the land ends", edge, "there", drawn(way.path), "now loaded", t.dimension.isChunkLoaded(t.at(0, 0, edge)), { dashes, guards, waits });
    t.ok(way.far > 0.5 && way.far < FAR + 0.3, `they get ${way.far} far`);
    t.near(way.up, 0, 0.05, "how high they end");
    t.ok(!dashes && !guards && waits > 0, "it goes on, or never was");
    hit(player, 2, Cause.magic);
    await t.wait(1);
    t.equal(lossOf(player), 2, "what hurts them after that");
    // They aren't stuck there
    const back = await dash(t, player, { z: edge - 3, yaw: 180, ticks: 14, wait: 1 });
    t.near(back.far, FAR, 0.3, "the way back");
});

test("many at once", async (t) => {
    const players = [];
    for (let i = 0; i < 12; i++) players.push(await fighter(t, { x: -18 + i * 3 }));
    for (const player of players) for (let i = 0; i < 5; i++) still(t, "husk", Math.floor(t.relative(player.location).x), 2 + i);
    await t.wait(10);
    const measure = async (ticks) => {
        const times = [];
        for (let i = 0, last = Date.now(); i < ticks; i++) {
            await t.wait(1);
            times.push(Date.now() - last);
            last = Date.now();
        }
        return times;
    };
    const before = await measure(14);
    for (const player of players) player.useItemInSlot(0);
    const during = await measure(14), sum = (times) => times.reduce((all, one) => all + one, 0);
    t.log("ticks without", before.join(" "), "and with 12 who dash through 60 husks", during.join(" "));
    // The server makes up for a slow tick with the next ones. So only what it can't make up for counts
    t.ok(sum(during) < sum(before) + 200 && Math.max(...during) < 200, "it is slow");
    t.ok(players.every((player) => t.relative(player.location).z > 6.5), "they all get there");
}, { alone: true, ticks: 900 });

test("what goes first, and what clicks do before", async (t) => {
    const player = await fighter(t);
    for (const [type, states, starts] of /** @type {[string, any, boolean][]} */ ([["stone", {}, true], ["chest", {}, false], ["lever", {}, false], ["wooden_door", {}, false]])) {
        rest(player, 0);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        t.set(0, 0, 2, M + type, states);
        await t.wait(5);
        player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
        await t.wait(4);
        t.equal((await look(t, player)).dashes, starts, `whether it starts at ${type}`);
        await t.wait(12);
        player.selectedSlotIndex = 1;
        await t.wait(2);
        player.selectedSlotIndex = 0;
        t.set(0, 0, 2, M + "air");
    }
    // The second and the third cut of a click don't come any more
    for (const dashes of [false, true]) {
        rest(player, 0);
        const husk = still(t, "husk", 0, 2);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 180 } });
        await t.wait(12);
        player.runCommand("scriptevent quality_of_life:katana_next 2");
        player.teleport(t.at(0.5, 0, 0.5), { facingLocation: husk.getHeadLocation() });
        await t.wait(2);
        player.attackEntity(husk);
        if (dashes) {
            use(player);
            t.ok((await look(t, player)).dashes, "a dash right after a click");
            player.setRotation({ x: 0, y: 180 });
        }
        await t.wait(8);
        const lost = husk.isValid ? lossOf(husk) : 20;
        t.log(dashes ? "with a dash right after the click" : "three cuts", "did", lost);
        t.ok(dashes ? lost > 0 && lost < 10 : lost > 10, "the cuts of a click");
        await t.wait(10);
    }
}, { ticks: 600 });

test("the item", async (t) => {
    const player = await fighter(t), container = player.getComponent("minecraft:inventory").container;
    container.setItem(3, made());
    await t.wait(3);
    const katana = container.getItem(3), slash = new ItemStack(SLASH), lines = JSON.stringify(katana.getRawLore());
    t.log("lines", lines);
    for (const key of ["lore", "dash", "bleed", "enchantments"]) t.ok(lines.includes(`quality_of_life.katana.${key}`), `the line ${key}`);
    same(t, katana.getTags().sort(), slash.getTags().sort(), "its tags");
    t.equal(katana.getComponent("minecraft:durability").maxDurability, slash.getComponent("minecraft:durability").maxDurability, "its durability");
    // Alone it hits like the other one
    const cow = still(t, "cow", 0, 2);
    arm(player, made(), null);
    await t.wait(3);
    player.attackEntity(cow);
    await t.wait(2);
    t.equal(lossOf(cow), 7, "what one of them does");
});

/** Somebody who fights six husks that come for them, as well as a player does who knows what the katanas can do. */
async function fight(t, main, off, { dashes = false, blocks = false } = {}) {
    const player = await fighter(t), start = system.currentTick, husks = [], [cx, cz] = [0.5, 0.5];
    arm(player, made(main), made(off));
    for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:iron_${piece}`);
    for (let i = 0; i < 6; i++) husks.push(t.spawn("minecraft:husk", Math.round(Math.sin(i * 1.05) * 7), 0, Math.round(Math.cos(i * 1.05) * 7)));
    husks.forEach(undress);
    let clicked = 0, used = 0;
    while (husks.some((husk) => husk.isValid && healthOf(husk)?.currentValue > 0) && healthOf(player).currentValue > 0 && system.currentTick - start < 900) {
        const near = husks.filter((husk) => husk.isValid && healthOf(husk)?.currentValue > 0).sort((a, b) => dist(a) - dist(b));
        function dist({ location: { x, z } }) { return Math.hypot(x - player.location.x, z - player.location.z); }
        const [next] = near, close = near.filter((husk) => dist(husk) < 3.5).length, look_ = next.getHeadLocation();
        const now = system.currentTick;
        if (dashes && player.getItemCooldown(COOLDOWN) === 0 && close >= 2 && now - used > 20) {
            player.teleport(player.location, { facingLocation: look_ });
            player.useItemInSlot(0);
            used = now;
        } else if (blocks && player.getItemCooldown("quality_of_life_katana") === 0 && close >= 3 && now - used > 60) {
            player.teleport(player.location, { facingLocation: look_ });
            player.useItemInSlot(0);
            used = now;
        } else if (dist(next) < 3 && now - clicked >= 10) {
            player.teleport(player.location, { facingLocation: look_ });
            player.attackEntity(next);
            clicked = now;
        }
        await t.wait(1);
        if (Math.hypot(t.relative(player.location).x - cx, t.relative(player.location).z - cz) > 25) break;
    }
    const left = husks.filter((husk) => husk.isValid && healthOf(husk)?.currentValue > 0).length;
    for (const husk of husks) if (husk.isValid) husk.remove();
    const result = { seconds: round((system.currentTick - start) / 20), lost: lossOf(player), left };
    // Otherwise the husks of the next fight go for this one, who no longer does anything
    player.disconnect();
    return result;
}
for (const [name, main, off, options] of /** @type {any[]} */ ([["two Slash Katanas", SLASH, SLASH, { blocks: true }], ["two Dash Katanas", DASH, DASH, { dashes: true }], ["one of each, which nobody can cross", DASH, SLASH, {}]])) {
    test(`six husks against ${name}`, async (t) => {
        const once = async () => {
            const result = await fight(t, main, off, options);
            t.log("fight:", result);
            return result.left === 0;
        };
        if (await once()) return;
        // Now and then the husks win
        t.ok(await once() && await once(), "it is lost too often");
    }, { ticks: 2900 });
}

test("looting in either hand", async (t) => {
    const player = await fighter(t), found = {};
    for (const [name, main, off, left] of /** @type {any[]} */ ([["plain", {}, {}, 5], ["by the cut, main hand", { looting: 3 }, {}, 5], ["by the cut, other hand", {}, { looting: 3 }, 5], ["plain, bleeding", {}, {}, 7], ["bleeding, other hand", {}, { looting: 3 }, 7]])) {
        player.runCommand("clear @s rotten_flesh");
        for (let i = 0; i < 12; i++) {
            const row = Array.from({ length: 5 }, (_, j) => still(t, "husk", 0, 1 + j));
            for (const husk of row) healthOf(husk).setCurrentValue(left);
            await dash(t, player, { main: made(DASH, 0, main), off: made(DASH, 0, off), ticks: left > 6 ? 24 : 10 });
            t.ok(row.every((husk) => !husk.isValid || healthOf(husk).currentValue <= 0), "some of them live");
        }
        await t.wait(30);
        found[name] = t.dropped(`${M}rotten_flesh`) + t.carried(player, `${M}rotten_flesh`);
        t.entities("minecraft:item").forEach((item) => item.remove());
    }
    t.log("rotten flesh of sixty husks", found);
    t.ok(found["by the cut, main hand"] > found.plain * 1.2 && found["by the cut, other hand"] > found.plain * 1.2, "looting for the cut");
    t.ok(found["bleeding, other hand"] > found["plain, bleeding"] * 1.2, "looting for who bleeds to death");
}, { ticks: 2800 });

// Enchantments

/** Every enchantment that fits on something, how strong it can be, and which ones go together. */
function allThatFits(type) {
    const all = EnchantmentTypes.getAll(), ableOf = (stack) => stack.getComponent("minecraft:enchantable");
    const fits = (stack, one, level) => { try { return ableOf(stack).canAddEnchantment({ type: one, level }); } catch { return false; } };
    const some = all.filter((one) => fits(new ItemStack(type), one, 1));
    const pairs = some.flatMap((one) => some.filter((other) => other.id !== one.id && fits(made(type, 0, { [one.id]: 1 }), other, other.maxLevel)).map((other) => `${one.id}+${other.id}`));
    return { some: some.filter((one) => fits(new ItemStack(type), one, one.maxLevel)).map(({ id, maxLevel }) => `${id} ${maxLevel}`).sort(), pairs: pairs.sort() };
}
test("both katanas take every enchantment that an iron sword takes", async (t) => {
    const [sword, slash, dashes] = [SWORD, SLASH, DASH].map(allThatFits);
    t.log("an iron sword takes", sword.some.join(", "), "and pairs", sword.pairs.length);
    t.ok(sword.some.length >= 9 && sword.pairs.length > 30, "what fits on a sword");
    same(t, slash, sword, "the Slash Katana");
    same(t, dashes, sword, "the Dash Katana");
    // What the enchanting table does with level 30, 600 times
    const manager = world.getLootTableManager(), table = (name) => {
        const found = {};
        for (let i = 0; i < 3; i++) for (const stack of manager.generateLootFromTable(manager.getLootTable(`tests/${name}`))) {
            for (const { type, level } of stack.getComponent("minecraft:enchantable").getEnchantments()) found[type.id] = Math.max(found[type.id] ?? 0, level);
        }
        return Object.entries(found).map(([id, level]) => `${id} ${level}`).sort();
    };
    const [plain, ...katanas] = ["iron_sword", "katana", "dash_katana"].map(table);
    t.log("with level 30 a sword gets up to", plain.join(", "));
    t.ok(plain.length >= 7, "what a table does to a sword");
    for (const katana of katanas) same(t, katana, plain, "what a table does to a katana");
});

const fireOf = (e) => e.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0;
/**
 * One hit on somebody new, who has a lot of health: with an iron sword, as the swing or the two cuts of two Dash Katanas, or as a dash with them.
 * Tells what it did, how long they burn from it and in the end, how far they were pushed along the way and to the side, and what they have lost in the end.
 * @param {"sword" | "swing" | "cuts" | "dash"} how
 */
async function hitOnce(t, player, how, type, enchantments = {}, { off = {}, x = 0.5, z = 3.5, near = 2, after = 14, health = 0, walks = false, ready = (/** @type {any} */ _) => {} } = {}) {
    const mob = still(t, type, 0, 3);
    mob.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    if (walks) mob.removeEffect("slowness");
    await ready(mob);
    await t.wait(2);
    healthOf(mob).resetToMaxValue();
    if (health) healthOf(mob).setCurrentValue(health);
    const main = made(how === "sword" ? SWORD : DASH, 0, enchantments), start = healthOf(mob).currentValue;
    let lost = 0, fire = 0, slow, from = mob.location, left = start;
    const look = () => {
        left = mob.isValid ? healthOf(mob).currentValue : 0;
        if (lost || left === start) return;
        lost = round(start - left);
        fire = mob.isValid ? fireOf(mob) : 0;
        slow = mob.isValid ? mob.getEffect("slowness")?.amplifier : undefined;
    };
    const place = () => {
        mob.teleport(t.at(x, 0, z));
        from = t.at(x, 0, z);
    };
    place();
    if (how === "dash") await dash(t, player, { main, off: made(DASH, 0, off), ticks: after + 4, each: () => {
        look();
        // Some hop around
        if (!lost) place();
    } });
    else {
        arm(player, main, how === "sword" ? null : made(DASH, 0, off));
        player.teleport(t.at(0.5, 0, z - near), { rotation: { x: 0, y: 0 } });
        await t.wait(12);
        place();
        if (how !== "sword") player.runCommand(`scriptevent quality_of_life:katana_next ${how === "swing" ? 0 : 1}`);
        player.teleport(t.at(0.5, 0, z - near), { facingLocation: mob.getHeadLocation() });
        await t.wait(2);
        player.attackEntity(mob);
        for (let i = 0; i < after; i++) {
            await t.wait(1);
            look();
        }
    }
    const moved = mob.isValid ? mob.location : from, worn = wearOf(player), burns = mob.isValid ? fireOf(mob) : 0;
    if (mob.isValid) mob.remove();
    return { lost, fire, burns, slow, worn, far: round(moved.z - from.z), aside: round(moved.x - from.x), total: round(start - left) };
}

test("enchantments that do more damage", async (t) => {
    const player = await fighter(t);
    for (const [type, enchantments] of /** @type {[string, Record<string, number>][]} */ ([
        ["vindicator", {}], ["vindicator", { sharpness: 1 }], ["vindicator", { sharpness: 5 }], ["vindicator", { smite: 5 }], ["vindicator", { bane_of_arthropods: 5 }],
        ["wither_skeleton", {}], ["wither_skeleton", { smite: 1 }], ["wither_skeleton", { smite: 5 }], ["spider", {}], ["spider", { bane_of_arthropods: 2 }], ["spider", { bane_of_arthropods: 5 }],
    ])) {
        const sword = await hitOnce(t, player, "sword", type, enchantments), swing = await hitOnce(t, player, "swing", type, enchantments), dashes = await hitOnce(t, player, "dash", type, enchantments, { after: 50 });
        t.log(type, enchantments, "sword", sword.lost, "swing", swing.lost, "dash", dashes.lost, "and with bleeding", dashes.total);
        t.near(swing.lost, sword.lost, 0.02, `a swing at a ${type} with ${JSON.stringify(enchantments)}`);
        // It does 6 where a sword does 7, and everything else is the same
        t.near(dashes.lost, sword.lost - 1, 0.02, `a dash at a ${type} with ${JSON.stringify(enchantments)}`);
        t.near(dashes.total - dashes.lost, 4, 0.02, `how much a ${type} bleeds with ${JSON.stringify(enchantments)}`);
    }
    for (const how of /** @type {const} */ (["sword", "swing", "dash"])) {
        const [{ slow }, plain] = [await hitOnce(t, player, how, "spider", { bane_of_arthropods: 3 }, { walks: true }), await hitOnce(t, player, how, "spider", {}, { walks: true })];
        same(t, [slow, plain.slow], [0, undefined], `how slow a spider is after a ${how}`);
    }
    const other = await hitOnce(t, player, "dash", "wither_skeleton", {}, { off: { sharpness: 5 } }), undead = await hitOnce(t, player, "dash", "wither_skeleton", { sharpness: 1 }, { off: { smite: 5 } });
    same(t, [other.lost, undead.lost], [6, 7], "a dash with enchantments on the other katana");
    // One that breaks at the beginning still cuts like the katana that it was
    const katana = made(), most = katana.getComponent("minecraft:durability").maxDurability, victim = still(t, "vindicator", 0, 3);
    let lost = 0;
    await dash(t, player, { main: made(DASH, most - 1, { sharpness: 5 }), each: () => { lost ||= lossOf(victim); } });
    t.equal(lost, 12, "with one that breaks");
    t.equal(handOf(player), undefined, "it doesn't break");
    victim.remove();
    for (const [effect, sword, dashes] of /** @type {[string, number, number][]} */ ([["strength", 14.13, 12.44], ["weakness", 3.58, 2.94]])) {
        player.addEffect(effect, 1000, { amplifier: 1, showParticles: false });
        const both = [(await hitOnce(t, player, "sword", "vindicator")).lost, (await hitOnce(t, player, "dash", "vindicator")).lost];
        t.log(effect, "II: sword and dash", both);
        t.near(both[0], sword, 0.02, `a sword with ${effect}`);
        t.near(both[1], dashes, 0.02, `a dash with ${effect}`);
        player.removeEffect(effect);
    }
}, { ticks: 2800 });

test("Fire Aspect", async (t) => {
    const player = await fighter(t);
    for (const level of [1, 2]) {
        const [sword, swing, dashes] = [await hitOnce(t, player, "sword", "vindicator", { fire_aspect: level }, { after: 200 }), await hitOnce(t, player, "swing", "vindicator", { fire_aspect: level }, { after: 200 }), await hitOnce(t, player, "dash", "vindicator", { fire_aspect: level }, { after: 200 })];
        t.log(`Fire Aspect ${level}`, { sword, swing, dashes });
        t.near(sword.fire, level * 80, 4, "how long they burn from a sword");
        t.near(swing.fire, sword.fire, 4, "how long they burn from a swing");
        t.near(dashes.fire, sword.fire, 4, "how long they burn from a dash");
        // A hit of the game protects them from the first tick of the fire
        t.near(dashes.total - dashes.lost - 4, sword.total - sword.lost + 1, 0.01, "what the fire does besides the bleeding");
    }
    const other = await hitOnce(t, player, "dash", "vindicator", {}, { off: { fire_aspect: 2 }, after: 60 });
    same(t, [other.fire, other.total], [0, 10], "Fire Aspect on the other katana");
    // Who dies from it drops what is roasted
    for (const [how, enchantments, meat] of /** @type {const} */ ([["sword", { fire_aspect: 2 }, "cooked_porkchop"], ["swing", { fire_aspect: 2 }, "cooked_porkchop"], ["dash", { fire_aspect: 2 }, "cooked_porkchop"], ["dash", {}, "porkchop"]])) {
        const found = () => Object.fromEntries(["porkchop", "cooked_porkchop"].map((name) => [name, t.dropped(M + name) + t.carried(player, M + name)]));
        player.runCommand("clear @s porkchop");
        player.runCommand("clear @s cooked_porkchop");
        t.entities("minecraft:item").forEach((item) => item.remove());
        await hitOnce(t, player, how, "hoglin", enchantments, { after: 40, health: 3 });
        t.log("a hoglin that dies from", how, enchantments, "drops", found());
        t.ok(found()[meat] > 0 && Object.values(found()).filter((amount) => amount).length === 1, `what a hoglin drops after a ${how}`);
    }
}, { ticks: 2600 });

test("who burns to death", async (t) => {
    const player = await fighter(t), deaths = new Map(), found = {};
    const listener = world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => void deaths.set(deadEntity.id, damageSource.cause));
    t.cleanup.push(() => world.afterEvents.entityDie.unsubscribe(listener));
    // Neither the hit nor the bleeding kills them, only the fire. The game pays for that if it knows who lit them, also if something else burnt them right before
    for (const [name, how, health, before] of /** @type {[string, "sword" | "dash" | "nobody", number, number][]} */ ([["a sword", "sword", 9.5, 0], ["a sword, burnt before", "sword", 9.5, 1], ["a dash", "dash", 13.5, 0], ["a dash, burnt before", "dash", 14.5, 1], ["nobody", "nobody", 2.5, 1]])) {
        const husk = still(t, "husk", 0, 3), { id } = husk, main = made(how === "sword" ? SWORD : DASH, 0, { fire_aspect: 2 }), xp = player.getTotalXp(), losses = [];
        const burn = () => before && hit(husk, before, Cause.fireTick), look = () => void losses.push(round(health - healthOf(husk).currentValue));
        await t.wait(3);
        healthOf(husk).setCurrentValue(health);
        if (how === "dash") await dash(t, player, { main, each: (i) => {
            if (i === 0) burn();
            look();
        } });
        else {
            arm(player, main, null);
            player.teleport(t.at(0.5, 0, 1.5), { facingLocation: husk.getHeadLocation() });
            await t.wait(12);
            burn();
            await t.wait(3);
            if (how === "sword") player.attackEntity(husk);
            else husk.setOnFire(8);
        }
        await t.until(() => deaths.has(id), 140, `the death of a husk after ${name}`);
        await t.wait(25);
        player.teleport(t.at(0.5, 0, 3.5));
        await t.until(() => !t.entities("minecraft:xp_orb").length, 100, "all of the xp");
        found[name] = [deaths.get(id), player.getTotalXp() - xp];
        // It comes so soon after the burn that the game would only count how much stronger it is
        if (how === "dash" && before) t.ok(losses[0] === 1 && losses.slice(0, 10).some((lost) => lost > 6), `what a dash does then: ${losses}`);
    }
    t.log("who did it, and the xp for it", found);
    same(t, found, { "a sword": [Cause.fireTick, 5], "a sword, burnt before": [Cause.fireTick, 5], "a dash": [Cause.fireTick, 5], "a dash, burnt before": [Cause.fireTick, 5], nobody: [Cause.fireTick, 0] }, "who did it, and the xp for it");
}, { ticks: 1200 });

test("Knockback", async (t) => {
    const player = await fighter(t);
    const found = {};
    for (const type of ["husk", "vindicator", "ravager"]) for (const level of [0, 1, 2]) {
        const enchantments = level ? { knockback: level } : {}, one = found[`${type} ${level}`] = { sword: (await hitOnce(t, player, "sword", type, enchantments, { after: 24 })).far, swing: (await hitOnce(t, player, "swing", type, enchantments, { after: 24 })).far, dash: [] };
        for (const x of [0.2, 0.5, 0.8]) {
            const { far, aside } = await hitOnce(t, player, "dash", type, enchantments, { x, after: 24 });
            one.dash.push([far, aside]);
        }
    }
    const other = await hitOnce(t, player, "dash", "husk", {}, { off: { knockback: 2 }, x: 0.8, after: 24 });
    t.log("pushed: sword and swing away from the player, a dash along the way and to the side", found, "by the other katana", other.far, other.aside);
    for (const type of ["husk", "vindicator"]) {
        const [plain, one, two] = [0, 1, 2].map((level) => found[`${type} ${level}`].dash);
        t.ok(plain.every(([far, aside]) => Math.hypot(far, aside) < 0.4), `a ${type} without Knockback`);
        for (const [some, least, most] of [[one, 0.6, 1.5], [two, 1.4, 2.8]]) {
            t.ok(some.every(([far, aside]) => Math.abs(far) < 0.5 && Math.abs(aside) >= least && Math.abs(aside) <= most), `a ${type} with Knockback: ${JSON.stringify(some)}`);
            // Who stands on the left goes to the left
            t.ok(some[0][1] < 0 && some[2][1] > 0, `to which side a ${type} goes`);
        }
    }
    t.ok(Math.hypot(other.far, other.aside) < 0.4, "Knockback on the other katana");
}, { ticks: 2800 });

test("whom it only passes", async (t) => {
    const player = await fighter(t), all = { sharpness: 5, fire_aspect: 2, knockback: 2 }, seen = {};
    for (const [name, enchantments] of /** @type {[string, Record<string, number>][]} */ ([["plain", {}], ["with everything", all]])) {
        const cow = still(t, "cow", 0, 1), villager = still(t, "villager_v2", 1, 1), row = [2.5, 3.5, 4.5, 5.5, 6.5, 7.5].map((z) => still(t, "husk", 0, Math.floor(z)));
        const everybody = [cow, villager, ...row], burnt = everybody.map(() => 0);
        await t.wait(10);
        const before = everybody.map((one) => ({ ...one.location }));
        await dash(t, player, { main: made(DASH, 0, enchantments), off: made(DASH, 0, enchantments), ticks: 16, each: () => everybody.forEach((one, i) => { if (one.isValid) burnt[i] = Math.max(burnt[i], fireOf(one)); }) });
        seen[name] = { lost: everybody.map(lossOf), burnt, moved: everybody.map(({ location: { x, z } }, i) => round(Math.hypot(x - before[i].x, z - before[i].z))), worn: wearOf(player) };
        t.log(name, "a cow, a villager and six husks", seen[name]);
        everybody.forEach((one) => one.remove());
        await t.wait(2);
    }
    const { lost, burnt, moved, worn } = seen["with everything"], passed = [0, 1, 7];
    same(t, passed.map((i) => [lost[i], burnt[i]]), passed.map(() => [0, 0]), "what those lose whom it passes");
    for (const i of passed) t.ok(moved[i] < seen.plain.moved[i] + 0.3, `they are pushed: ${moved}`);
    t.ok([2, 3, 4, 5, 6].every((i) => lost[i] > 11 && burnt[i] > 100), "the five whom it cuts");
    same(t, worn, [7, 7], "how much the katanas are worn");
}, { ticks: 400 });

test("whom a cut doesn't hurt", async (t) => {
    const player = await fighter(t), victim = await fighter(t, { x: 12 }), all = { sharpness: 5, fire_aspect: 2, knockback: 2 };
    const husk = await hitOnce(t, player, "dash", "husk", all, { ready: (mob) => void mob.addEffect("resistance", 20000, { amplifier: 4 }) });
    t.log("a husk that nothing hurts", husk);
    t.ok(Math.hypot(husk.far, husk.aside) < 0.4, "a husk that nothing hurts is pushed");
    same(t, [husk.lost, husk.total, husk.worn], [0, 0, [2, 2]], "a husk with Resistance V");
    /** What a dash does to another player. @param {() => void} ready */
    const cut = async (ready, ticks = 14) => {
        // Until the last one is over
        await t.wait(50);
        for (const { typeId } of victim.getEffects()) victim.removeEffect(typeId);
        victim.extinguishFire();
        victim.teleport(t.at(0.5, 0, 3.5), { rotation: { x: 0, y: 0 } });
        healthOf(victim).resetToMaxValue();
        arm(victim, null, null);
        ready();
        await t.wait(12);
        let fire = 0;
        const from = t.at(0.5, 0, 3.5);
        await dash(t, player, { main: made(DASH, 0, all), ticks, each: () => { fire = Math.max(fire, fireOf(victim)); } });
        return { fire, left: round(healthOf(victim).currentValue), moved: round(Math.hypot(victim.location.x - from.x, victim.location.z - from.z)), worn: wearOf(player) };
    };
    const plain = await cut(() => {});
    t.log("another player", plain);
    t.ok(plain.fire > 120 && plain.left <= 8 && plain.moved > 1, "what it does to another player");
    const resists = await cut(() => void victim.addEffect("resistance", 200, { amplifier: 4 }));
    t.log("one with Resistance V", resists);
    same(t, [resists.fire, resists.left, resists.worn], [0, 20, [2, 2]], "a player with Resistance V");
    t.ok(resists.moved < 0.4, "a player with Resistance V is pushed");
    const saved = await cut(() => {
        arm(victim, null, new ItemStack("minecraft:totem_of_undying"));
        healthOf(victim).setCurrentValue(5);
    });
    t.log("one with a totem", saved, handOf(victim, Offhand)?.typeId, victim.getEffects().map(({ typeId }) => typeId));
    t.ok(saved.fire === 0 && saved.left > 0 && !handOf(victim, Offhand), "a player with a totem");
    victim.setGameMode(GameMode.Creative);
    const builder = await cut(() => {});
    t.log("one in creative mode", builder);
    t.ok(builder.fire === 0 && builder.moved < 0.4, "a player in creative mode");
    same(t, builder.worn, [2, 2], "the katanas then");
}, { ticks: 900 });

test("enchantments on somebody who was hurt a moment before", async (t) => {
    const player = await fighter(t);
    for (const [name, enchantments, expected] of /** @type {[string, Record<string, number>, number][]} */ ([["plain", {}, 6], ["with everything", { sharpness: 5, fire_aspect: 2, knockback: 2 }, 12]])) {
        const mob = still(t, "vindicator", 0, 3), losses = [];
        await t.wait(5);
        let fire = 0;
        await dash(t, player, { main: made(DASH, 0, enchantments), ticks: 20, each: (i) => {
            if (i === 0) hit(mob, 3, Cause.entityAttack);
            losses.push(lossOf(mob));
            fire = Math.max(fire, fireOf(mob));
        } });
        const aside = Math.abs(t.relative(mob.location).x - 0.5);
        t.log(name, losses.join(" "), "burns", fire, "pushed", round(aside));
        t.ok(losses[0] === 3 && losses.slice(0, 10).includes(3 + expected), `what the cut does ${name}`);
        t.equal(fire > 120, expected > 6, `whether they burn ${name}`);
        t.ok(expected > 6 ? aside > 1.4 : aside < 0.4, `how far they are pushed ${name}`);
        mob.remove();
    }
}, { ticks: 400 });

test("enchantments and bosses", async (t) => {
    const player = await fighter(t), all = { sharpness: 5, fire_aspect: 2, knockback: 2 };
    for (const [type, z, near] of /** @type {[string, number, number][]} */ ([["warden", 4, 2], ["elder_guardian", 4, 2.5], [`${Q}shroomlord`, 5, 3]])) {
        const ready = async (mob) => {
            if (!type.startsWith(Q)) return;
            await t.wait(4);
            for (const [hook, number] of [["act", 0], ["next_spores", 100000], ["next_smash", 100000]]) mob.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
        };
        const sword = await hitOnce(t, player, "sword", type, all, { z, near, ready }), plain = await hitOnce(t, player, "dash", type, {}, { z, ready, after: 50 }), dashes = await hitOnce(t, player, "dash", type, all, { z, ready, after: 50 });
        t.log(type, { sword, plain, dashes });
        t.near(dashes.lost, sword.lost - 1, 0.6, `what ${type} loses`);
        t.equal(plain.total, plain.lost, `${type} bleeds`);
        t.near(dashes.fire, sword.fire, 4, `how long ${type} burns`);
        // One of them hops around on land
        if (type !== "elder_guardian") t.ok(Math.hypot(dashes.far, dashes.aside) < 0.4, `${type} is pushed`);
    }
    // Who can't burn doesn't, and a further cut doesn't light them either
    for (const how of /** @type {const} */ (["sword", "cuts", "dash"])) {
        const { lost, fire, burns } = await hitOnce(t, player, how, "wither_skeleton", { fire_aspect: 2 }, { off: { fire_aspect: 2 } });
        t.ok(lost > 0 && !fire && !burns, `a wither skeleton burns after the ${how}`);
    }
}, { ticks: 900 });

test("Mending", async (t) => {
    const player = await fighter(t), found = {};
    for (const [name, main, off] of /** @type {[string, ItemStack, ItemStack | null][]} */ ([
        ["a sword", made(SWORD, 100, { mending: 1 }), null], ["a Dash and a Slash Katana", made(DASH, 100, { mending: 1 }), made(SLASH, 100, { mending: 1 })], ["a Slash and a Dash Katana", made(SLASH, 100, { mending: 1 }), made(DASH, 100, { mending: 1 })],
        ["only the other one", made(DASH, 100), made(DASH, 100, { mending: 1 })], ["two without it", made(DASH, 100), made(SLASH, 100)],
    ])) {
        arm(player, main, off);
        await t.wait(3);
        for (let i = 0; i < 8; i++) {
            t.dimension.spawnEntity("minecraft:xp_bottle", { ...player.location, y: player.location.y + 3 });
            await t.wait(4);
        }
        await t.wait(50);
        found[name] = wearOf(player);
        t.entities("minecraft:xp_orb").forEach((orb) => orb.remove());
    }
    t.log("worn by 100 before, and after eight bottles of xp", found);
    t.ok(found["a sword"][0] < 90, "Mending on a sword");
    for (const name of ["a Dash and a Slash Katana", "a Slash and a Dash Katana"]) t.ok(found[name][0] + found[name][1] < 190, `Mending on ${name}`);
    t.ok(found["only the other one"][0] === 100 && found["only the other one"][1] < 90, "Mending on the other one");
    same(t, found["two without it"], [100, 100], "two without it");
}, { ticks: 900 });

// What can go wrong around a dash

/** At whom the blades showed their cuts, and who made them. */
const shown = [];
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id === "quality_of_life_test:dash_cut") shown.push(JSON.parse(message));
});
const isShown = (player, target) => shown.some((cut) => cut.player === player.id && cut.target === target.id);
/** Other tests look at theirs at the same time. */
const forgetShown = (player) => shown.splice(0, Infinity, ...shown.filter((cut) => cut.player !== player.id));
const levelAway = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

test("presses in quick succession", async (t) => {
    const player = await fighter(t);
    // Of a simulated player the game only takes one press in ten ticks, so most of them go straight to the add-on
    const press = { "in the air": () => player.useItemInSlot(0), "at a block": () => player.useItemInSlotOnBlock(0, t.at(1, 0, 1)), "in every tick": () => use(player) };
    let bad = "";
    const begin = async (left) => {
        arm(player);
        hungerOf(player).setCurrentValue(20);
        rest(player, left);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(1);
    };
    t.set(1, 0, 1, M + "stone");
    // In every tick, from before they are ready until after the dash
    for (const [name, act] of Object.entries(press)) {
        await begin(0);
        await t.wait(10);
        await begin(25);
        let started = -1, ready = -1;
        for (let i = 0; i < 60; i++) {
            if (ready < 0 && player.getItemCooldown(COOLDOWN) === 0) ready = i;
            if (started < 0 && foodOf(player) < 20) started = i;
            act();
            await t.wait(1);
        }
        const far = t.relative(player.location).z - 0.5;
        t.log(name, "in every tick: they are ready after", ready, "and the dash begins after", started, "way", round(far), "food", foodOf(player), "worn", wearOf(player));
        if (started < 0 || started - ready > (name === "in every tick" ? 2 : 10)) bad += `${name}: it begins after ${started} ticks. `;
        if (Math.abs(far - FAR) > 0.3 || foodOf(player) !== 19 || `${wearOf(player)}` !== "2,2") bad += `${name}: ${far} far for ${foodOf(player)} and ${wearOf(player)}. `;
    }
    // Early ones, then a break, and then a single one
    for (const [name, act] of Object.entries(press)) {
        await begin(0);
        await t.wait(10);
        await begin(20);
        for (let i = 0; i < 12; i++) {
            act();
            await t.wait(1);
        }
        await t.wait(12);
        t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge");
        act();
        await t.wait(16);
        const far = t.relative(player.location).z - 0.5;
        if (Math.abs(far - FAR) > 0.3) bad += `${name}: ${far} far after early ones. `;
    }
    t.set(1, 0, 1, M + "air");
    // One dash until they land, and the next one in the very tick in which they do
    const late = [];
    for (const act of [press["in the air"], press["in every tick"]]) for (const high of [5, 6.3, 7.1, 8.4]) {
        await begin(0);
        healthOf(player).resetToMaxValue();
        player.teleport(t.at(0.5, high, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(2);
        act();
        await t.wait(10);
        rest(player, 0);
        hungerOf(player).setCurrentValue(20);
        await t.wait(1);
        t.ok(!player.isOnGround, "they are down already");
        await t.until(() => player.isOnGround, 60, "the ground");
        act();
        late.push(await t.until(() => foodOf(player) < 20, 4, `a dash in the tick of landing from ${high}`));
        await t.wait(14);
    }
    t.log("after landing it begins after", late);
    t.equal(bad, "", "what goes wrong");
}, { ticks: 1500 });

test("calm endermen and piglins, and angry ones", async (t) => {
    const player = await fighter(t), types = ["enderman", "zombie_pigman", "piglin"];
    // Gold keeps piglins calm
    const dress = (item) => t.wear(player, "Feet", item && new ItemStack(item));
    /** Goes right through somebody. By day endermen teleport away now and then, and then it does so once more. */
    const pass = async (mob) => {
        for (let isStill = false, i = 0; !isStill && i < 8; i++) {
            rest(player, 0);
            arm(player);
            hungerOf(player).setCurrentValue(20);
            const at = mob.location;
            player.teleport({ ...at, z: at.z - 2.5 }, { rotation: { x: 30, y: 0 } });
            player.useItemInSlot(0);
            await t.wait(5);
            isStill = !mob.isValid || lossOf(mob) > 0 || levelAway(mob.location, at) < 0.5;
            await t.wait(9);
            if (!isStill) t.log(mob.typeId, "was gone before that");
        }
    };
    let bad = "";
    for (const type of types) {
        dress("minecraft:golden_boots");
        const mob = still(t, type, 0, 3);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 30, y: 0 } });
        await t.wait(5);
        const before = mob.target?.typeId;
        await pass(mob);
        await t.wait(20);
        const lost = lossOf(mob), after = mob.target?.typeId;
        t.log(`a calm ${type}`, "is after", before, "lost", lost, "then it is after", after, "a cut is shown", isShown(player, mob));
        if (before || lost || after || isShown(player, mob)) bad += `a calm ${type}. `;
        mob.remove();
        await t.wait(2);
    }
    // They are after the player, and nobody has hit anybody
    for (const type of types) {
        dress(undefined);
        let mob = still(t, type, 0, 5);
        const other = type === "zombie_pigman" ? still(t, type, 4, 5) : undefined;
        for (let i = 0; i < 300 && mob.target?.id !== player.id; i++) {
            // By day an enderman soon goes away, and then it doesn't see who looks at it
            if (i % 30 === 29 && type === "enderman") {
                mob.remove();
                mob = still(t, type, 0, 5);
            }
            if (type === "enderman") player.teleport(t.at(0.5, 0, 0.5), { facingLocation: mob.getHeadLocation() });
            if (i % 20 === 0) other?.applyDamage(1, { cause: Cause.entityAttack, damagingEntity: player });
            await t.wait(1);
        }
        const before = mob.target?.typeId;
        other?.remove();
        await pass(mob);
        const lost = mob.isValid ? lossOf(mob) : 20;
        t.log(`an angry ${type}`, "is after", before, "lost", lost, "the player", lossOf(player));
        if (before !== "minecraft:player" || lost < 6) bad += `an angry ${type}: ${before}, ${lost}. `;
        if (mob.isValid) mob.remove();
        t.entities("minecraft:item").forEach((item) => item.remove());
        await t.wait(5);
    }
    // Gold doesn't help against piglins whose chests somebody has opened or who saw one of them hit
    dress("minecraft:golden_boots");
    for (const [name, isCut, make] of /** @type {[string, boolean, (mob: any) => void][]} */ ([
        ["that was robbed", true, (mob) => mob.triggerEvent("important_block_destroyed_event")],
        ["that is calm again", false, (mob) => { mob.triggerEvent("important_block_destroyed_event"); mob.triggerEvent("become_calm_event"); }],
        ["whose friend was hit", true, (mob) => { hit(still(t, "piglin", 8, 5), 1, Cause.entityAttack, player); mob.triggerEvent("become_angry_event"); }],
    ])) {
        const mob = still(t, "piglin", 0, 5);
        await t.wait(2);
        make(mob);
        await t.wait(2);
        forgetShown(player);
        await pass(mob);
        t.log(`a piglin ${name}`, "lost", mob.isValid ? lossOf(mob) : 20, "a cut is shown", isShown(player, mob));
        if (isShown(player, mob) !== isCut) bad += `a piglin ${name}. `;
        t.entities("minecraft:piglin").forEach((one) => one.remove());
        await t.wait(5);
    }
    t.equal(bad, "", "whom it cuts");
}, { ticks: 1200 });

test("angry piglins and somebody who wears gold", async (t) => {
    const told = [];
    let start = 0;
    const listener = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ entity, eventId }) => void told.push(`${system.currentTick - start} ${entity.typeId.slice(M.length)} ${eventId}`), { eventTypes: ["become_angry_event", "become_calm_event", "important_block_destroyed_event"] });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listener));
    const dress = (player, item) => t.wear(player, "Feet", item && new ItemStack(item));
    const all = [true, true, true];
    /** What somebody does, and which of the three then get a cut. @type {Record<string, (player: any, row: any[], hunts: boolean) => Promise<boolean[]>>} */
    const deeds = {
        "opens a chest": async (player) => {
            t.set(1, 0, 1, M + "chest");
            arm(player, null, null);
            player.lookAtBlock(t.at(1, 0, 1));
            await t.wait(10);
            player.interactWithBlock(t.at(1, 0, 1), Direction.North);
            return all;
        },
        "breaks gold": async (player) => {
            t.set(1, 0, 1, M + "gold_block");
            arm(player, new ItemStack("minecraft:netherite_pickaxe"), null);
            player.lookAtBlock(t.at(1, 0, 1));
            await t.wait(10);
            player.breakBlock(t.at(1, 0, 1), Direction.North);
            await t.until(() => t.block(1, 0, 1).typeId === M + "air", 60, "the gold is broken");
            return all;
        },
        // Without gold for a moment, if they don't hunt anyway
        "is hit by the last of them": async (player, row, hunts) => {
            const last = row[2], at = last.location;
            if (hunts) {
                hit(player, 1, Cause.entityAttack, last);
                return all;
            }
            last.removeEffect("slowness");
            last.removeEffect("weakness");
            // Otherwise the others are in its way, and get the blows
            const others = row.slice(0, 2), places = others.map((mob) => mob.location);
            others.forEach((mob, i) => mob.teleport(t.at(0.5 + 2 * i, 0, 14.5)));
            last.teleport(t.at(2.5, 0, 0.5));
            dress(player, undefined);
            await t.until(() => lossOf(player) > 0, 200, () => `a blow, but it is after ${last.target?.typeId} at ${JSON.stringify(t.relative(last.location))}, and the events were ${told.join(", ")}`);
            others.forEach((mob, i) => mob.teleport(places[i]));
            last.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
            last.teleport(at);
            dress(player, "minecraft:golden_boots");
            // The gold calms them, but whoever has just hit somebody gets a cut all the same
            await t.until(() => row.every((mob) => !mob.target), 100, "they see the gold");
            return [false, false, true];
        },
        "does nothing": async () => [false, false, false],
    };
    let bad = "";
    for (const hunts of [true, false]) for (const [name, act] of Object.entries(deeds)) {
        // For a while they are angry with whoever did something like that
        const player = await fighter(t);
        dress(player, "minecraft:golden_boots");
        const hoglin = hunts ? still(t, "hoglin", 6, 4) : undefined, row = [2.5, 3.5, 4.5].map((z) => still(t, "piglin", 0, z));
        start = system.currentTick;
        told.length = 0;
        for (const mob of row) {
            undress(mob);
            mob.runCommand("replaceitem entity @s slot.weapon.mainhand 0 air");
            // They aren't hungry right after they came
            mob.triggerEvent("attack_cooldown_complete_event");
        }
        const targets = () => row.map((mob) => mob.target?.typeId.slice(M.length));
        for (let i = 0; i < 100 && hunts && targets().includes(undefined); i++) await t.wait(1);
        await t.wait(10);
        const before = targets();
        told.push("|");
        const isCut = await act(player, row, hunts);
        for (let i = 0; i < 60 && !hunts && isCut === all && targets().some((target) => target !== "player"); i++) await t.wait(1);
        const after = targets(), early = row.map(lossOf);
        t.set(1, 0, 1, M + "air");
        forgetShown(player);
        await dash(t, player, { ticks: 12 });
        const lost = row.map((mob) => mob.isValid ? lossOf(mob) : 16), cuts = row.map((mob) => isShown(player, mob));
        t.log(`somebody with gold ${name}${hunts ? " while they hunt" : ""}:`, "they are after", before, "and then after", after, "lost before it", early, "and in the end", lost, "shown", cuts, "events", told.join(", "));
        if (lost.some((n, i) => isCut[i] ? n < early[i] + 6 : n > early[i]) || cuts.some((is, i) => is !== isCut[i])) bad += `${name}${hunts ? " while they hunt" : ""}: ${lost}. `;
        for (const mob of [hoglin, ...row]) if (mob?.isValid) mob.remove();
        player.disconnect();
        await t.wait(5);
    }
    t.equal(bad, "", "whom it cuts");
}, { ticks: 3000, dimension: "nether" });

test("piglin brutes", async (t) => {
    const player = await fighter(t), told = [];
    const listener = world.afterEvents.dataDrivenEntityTrigger.subscribe(({ eventId }) => void told.push(eventId), { entityTypes: [M + "piglin_brute"] });
    t.cleanup.push(() => world.afterEvents.dataDrivenEntityTrigger.unsubscribe(listener));
    let bad = "";
    for (const isAfter of [false, true]) {
        const brute = still(t, "piglin_brute", 0, 4);
        brute.runCommand("replaceitem entity @s slot.weapon.mainhand 0 air");
        let waited = 0;
        while (isAfter && waited < 300 && brute.target?.id !== player.id) {
            await t.wait(1);
            waited++;
        }
        const before = brute.target?.typeId;
        forgetShown(player);
        await dash(t, player, { ticks: 12 });
        t.log("a brute", isAfter ? "that attacks" : "that has just come", "after", waited, "it is after", before, "the player", lossOf(player), "it lost", lossOf(brute), "shown", isShown(player, brute), "events", told.splice(0).join(", "));
        if (isAfter && !before) bad += "it doesn't attack. ";
        if (lossOf(brute) < 6 || !isShown(player, brute)) bad += `${isAfter ? "one that attacks" : "one that has just come"}: ${lossOf(brute)}. `;
        brute.remove();
        await t.wait(5);
    }
    t.equal(bad, "", "which brutes it cuts");
}, { dimension: "nether" });

test("out of a jump", async (t) => {
    const wall = (type, y = 0, top = y) => (x) => t.fill(x - 2, y, 4, x + 2, top, 4, type);
    /** So that one starts high up, with nothing below the way. */
    const gap = (build) => (x) => {
        t.fill(x - 2, 0, -2, x + 2, 2, 1, M + "stone");
        t.fill(x - 2, 0, 4, x + 2, 2, 4, M + "stone");
        build(x);
    };
    /** Name, how high they start, what is in the way, and how high they end if they get past it. @type {[string, number, (x: number) => void, number?][]} */
    const lanes = [
        ["nothing", 0, () => {}, 0], ["a fence", 0, wall(M + "oak_fence")], ["a fence of bricks", 0, wall(M + "nether_brick_fence")], ["a stone wall", 0, wall(M + "cobblestone_wall")], ["a gate", 0, wall(M + "fence_gate")],
        ["a coffee fence", 0, wall(`${Q}coffee_fence`)], ["a coffee gate", 0, wall(`${Q}coffee_fence_gate`)], ["a ferrite wall", 0, wall(`${Q}ferrite_wall`)],
        ["two blocks", 0, (x) => t.fill(x - 2, 0, 4, x + 2, 1, 4, M + "stone")], ["one block", 0, (x) => t.fill(x - 2, 0, 4, x + 2, 0, 14, M + "stone"), 1],
        ["stairs", 0, (x) => { for (let i = 0; i < 4; i++) { t.fill(x - 2, i, 3 + i, x + 2, i, 3 + i, M + "oak_stairs", { weirdo_direction: 2 }); t.fill(x - 2, i, 4 + i, x + 2, i, 14, M + "stone"); } }, 4],
        ["a fence behind a gap", 3, gap(wall(M + "oak_fence", 3))], ["a stone wall behind a gap", 3, gap(wall(M + "cobblestone_wall", 3))], ["a gate behind a gap", 3, gap(wall(M + "fence_gate", 3))],
        ["one block behind a gap", 3, gap((x) => t.fill(x - 2, 0, 4, x + 2, 3, 14, M + "stone")), 4], ["two blocks behind a gap", 3, gap(wall(M + "stone", 3, 4))],
    ];
    const placeOf = (i) => -35 + 5 * i, players = [];
    for (let i = 0; i < lanes.length; i++) {
        players.push(t.player(placeOf(i), lanes[i][1], 0));
        lanes[i][2](placeOf(i));
    }
    await t.wait(20);
    const bad = [], ends = new Map(lanes.map(([name]) => [name, []]));
    for (let early = 0; early <= 11; early++) {
        const from = 0.3 + (early % 3) * 0.35;
        players.forEach((player, i) => {
            arm(player);
            hungerOf(player).setCurrentValue(20);
            rest(player, 0);
            player.teleport(t.at(placeOf(i) + 0.5, lanes[i][1], from), { rotation: { x: 0, y: 0 } });
        });
        await t.wait(6);
        for (const player of players) player.jump();
        if (early) await t.wait(early);
        for (const player of players) player.useItemInSlot(0);
        await t.wait(CROSSING + 1);
        const high = players.map((player, i) => round(t.relative(player.location).y - lanes[i][1]));
        await t.wait(27);
        players.forEach((player, i) => {
            const [name, , , end] = lanes[i], at = t.relative(player.location), far = round(at.z - from);
            ends.get(name).push(`${high[i]}: ${far}/${round(at.y)}`);
            // Whoever is still in the air after it flies on a little
            const isRight = end === undefined ? at.z < 4.5 && far > 2 && at.y < lanes[i][1] + 0.05 : far > 6.5 && far < 9 && Math.abs(at.y - end) < 0.05;
            if (!isRight || isInside(t, player)) bad.push(`${name} ${early} ticks after the jump, ${high[i]} high: ${far} far, ${round(at.y)} high`);
        });
    }
    for (const [name, list] of ends) t.log(name, "- how high they dash, how far they get, and how high they end:", list.join(", "));
    same(t, bad, [], "out of a jump");
}, { ticks: 1200 });

test("what is shown of the recharge, wherever they go", async (t) => {
    const player = await fighter(t), kinds = { dash: { cooldown: COOLDOWN, set: "dash_rest", forget: "dash_forget", of: "waits" }, block: { cooldown: "quality_of_life_katana", set: "guard_rest", forget: "guard_forget", of: "rests" } };
    const end = world.getDimension("the_end"), home = t.at(0.5, 0, 0.5);
    /** @type {[string, () => any][]} */
    const ways = [
        ["nothing", () => {}],
        ["the End", () => player.teleport({ x: 30.5, y: 100, z: 0.5 }, { dimension: end })],
        ["back from the End", () => player.teleport(home, { dimension: t.dimension })],
        ["death", async () => {
            player.kill();
            await t.wait(5);
            player.respawn();
        }],
        ["coming back", () => {
            for (const kind of Object.values(kinds)) {
                player.runCommand(`scriptevent quality_of_life:${kind.forget}`);
                player.startItemCooldown(kind.cooldown, 0);
            }
        }],
    ];
    let bad = "";
    for (const [name, go] of ways) {
        for (const kind of Object.values(kinds)) player.runCommand(`scriptevent quality_of_life:${kind.set} 150`);
        await t.wait(10);
        await go();
        const list = [];
        for (let i = 0; i < 70; i++) {
            await t.wait(1);
            if (i % 5 === 4) {
                const real = await look(t, player);
                list.push(Object.values(kinds).map(({ cooldown, of }) => [real[of], player.getItemCooldown(cooldown)]));
            }
        }
        t.log(name, "- how long the dash and the block still take, and what is shown:", list.map((both) => both.map((one) => one.join("/")).join(" ")).join(", "));
        // They need a moment to get there
        const wrong = list.slice(name === "nothing" ? 0 : 5).filter((both) => both.some(([real, seen]) => Math.abs(real - seen) > 3));
        if (wrong.length) bad += `${name}: ${wrong.length} of ${list.length}. `;
    }
    t.equal(bad, "", "what is shown wrong");
}, { ticks: 1200 });

test("why there is no dash", async (t) => {
    const player = await fighter(t);
    t.set(1, 0, 1, M + "stone");
    const says = async (act) => {
        await look(t, player);
        await t.wait(10);
        act();
        await t.wait(3);
        const { dashes, says: words } = await look(t, player);
        return [dashes, words];
    };
    rest(player, 105);
    await t.wait(2);
    same(t, await says(() => player.useItemInSlotOnBlock(0, t.at(1, 0, 1))), [false, "rests 5"], "while it recharges");
    rest(player, 0);
    await t.wait(2);
    hungerOf(player).setCurrentValue(0);
    same(t, await says(() => player.useItemInSlot(0)), [false, "hungry"], "without food");
    hungerOf(player).setCurrentValue(20);
    player.teleport(t.at(0.5, 24, 0.5), { rotation: { x: 0, y: 0 } });
    player.addEffect("slow_falling", 200, { showParticles: false });
    await t.wait(10);
    player.useItemInSlot(0);
    await t.wait(14);
    rest(player, 0);
    await t.wait(2);
    const before = [foodOf(player), wearOf(player)];
    same(t, await says(() => player.useItemInSlot(0)), [false, "in_the_air"], "once more before they have landed");
    same(t, [foodOf(player), wearOf(player)], before, "what that costs");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge after that");
}, { ticks: 400 });

test("looting of a katana that is put away", async (t) => {
    const players = [], lucky = { looting: 3 }, most = {};
    for (const x of [-12, 0, 12]) players.push(await fighter(t, { x }));
    /** How much each husk leaves. Without Looting nobody leaves more than two. @type {number[]} */
    let left = [];
    const listener = world.afterEvents.entitySpawn.subscribe(({ entity }) => {
        const stack = entity.isValid && entity.typeId === `${M}item` && levelAway(entity.location, t.at(0, 0, 0)) < 40 ? entity.getComponent(`${M}item`).itemStack : undefined;
        if (stack?.typeId === `${M}rotten_flesh`) left.push(stack.amount);
    });
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(listener));
    const isDead = (husk) => !husk.isValid || healthOf(husk).currentValue <= 0;
    /** Name, the two katanas, whether Looting helps, how long after the last one has died the hands do something, or before the first one dies, and what. @type {[string, any, any, boolean, number?, ((player: any) => void)?][]} */
    const ways = [
        ["in the main hand", lucky, {}, true], ["in the other hand", {}, lucky, true], ["in the main hand, put away", lucky, {}, false, -1, (player) => arm(player, null, handOf(player, Offhand))], ["in the other hand, put away", {}, lucky, false, -1, (player) => arm(player, handOf(player), null)],
        ["put away after they died", lucky, {}, true, 1, (player) => arm(player, null, null)], ["taken into the hand after they died", {}, {}, false, 1, (player) => arm(player, made(DASH, 0, lucky))],
    ];
    for (const [name, main, off, , when, act = () => {}] of ways) {
        left = [];
        let acts = 0;
        for (let i = 0; i < 4; i++) await Promise.all(players.map(async (player, n) => {
            const x = 12 * n - 12, row = Array.from({ length: 5 }, (_, j) => still(t, "husk", x, 1 + j));
            for (const husk of row) healthOf(husk).setCurrentValue(7);
            let died = -1, isDone = false;
            await dash(t, player, { x: x + 0.5, main: made(DASH, 0, main), off: made(DASH, 0, off), ticks: 32, each: (tick) => {
                if (died < 0 && row.every(isDead)) died = tick;
                if (isDone || when === undefined || (when < 0 ? tick !== 9 : died < 0 || tick < died + when)) return;
                if (when < 0) t.ok(!row.some(isDead), "some of them are dead too soon");
                act(player);
                acts++;
                isDone = true;
            } });
            // The next katanas would count for whoever is still alive
            t.ok(died > 9 && died < 30, `they are dead after ${died}`);
        }));
        await t.wait(30);
        t.entities("minecraft:item").forEach((item) => item.remove());
        if (when !== undefined) t.equal(acts, 12, `how often the hands do it: ${name}`);
        most[name] = Math.max(...left);
        t.log("rotten flesh of 60 husks who bleed to death, with Looting", `${name}:`, left.reduce((sum, n) => sum + n, 0), "and the most of one", most[name]);
    }
    same(t, ways.map(([name]) => most[name] > 2), ways.map(([, , , helps]) => helps), "with which of them Looting helps");
}, { ticks: 2400 });

test("friends", async (t) => {
    const player = await fighter(t), friend = await fighter(t, { x: 0, z: 3 }), husk = still(t, "husk", 0, 5), pvp = world.gameRules.pvp;
    t.cleanup.push(() => { world.gameRules.pvp = pvp; });
    for (const isOn of [false, true]) {
        world.gameRules.pvp = isOn;
        friend.teleport(t.at(0.5, 0, 3.5), { rotation: { x: 0, y: 0 } });
        husk.teleport(t.at(0.5, 0, 5.5));
        healthOf(friend).resetToMaxValue();
        forgetShown(player);
        await dash(t, player, { ticks: 30 });
        t.log(isOn ? "with PvP" : "without PvP", "a friend loses", lossOf(friend), "a cut is shown at them", isShown(player, friend), "and at a husk", isShown(player, husk));
        t.ok(isShown(player, husk), "nobody sees the cut at a husk");
        same(t, [isShown(player, friend), lossOf(friend) > 0], [isOn, isOn], isOn ? "with PvP" : "without PvP");
    }
}, { ticks: 400, alone: true });

test("taken somewhere else in the middle of a dash", async (t) => {
    const player = await fighter(t);
    /** @param {number} x @param {number} y @param {number} z */
    const command = (x, y, z) => {
        const at = t.at(x, y, z);
        player.runCommand(`tp @s ${at.x} ${at.y} ${at.z}`);
    };
    // Thrown high up before the dash, and it comes down in the middle of it
    const pearl = (x, y, z) => {
        const [ball] = t.entities("minecraft:ender_pearl");
        ball.teleport(t.at(x, y + 0.6, z));
        ball.clearVelocity();
        ball.applyImpulse({ x: 0, y: -1.5, z: 0 });
    };
    const script = (x, y, z) => player.teleport(t.at(x, y, z));
    let bad = "";
    /** How, to where, where the husk is who must not be hurt, and how high it all begins. @type {[string, (x: number, y: number, z: number) => void, [number, number, number], [number, number], number?][]} */
    const ways = [
        ["a command, back", command, [0.5, 0, -5.5], [0, -3]], ["a command, ahead", command, [0.5, 0, 7.2], [0, 5]], ["a command, far ahead", command, [0.5, 0, 14.5], [0, 9]], ["a command, aside", command, [7.5, 0, 2.5], [4, 2]],
        ["a command, up", command, [0.5, 8, 3.5], [0, 8]], ["a script, ahead", script, [0.5, 0, 7.2], [0, 5]], ["a script, back", script, [0.5, 0, -5.5], [0, -3]],
        ["a pearl, back", pearl, [0.5, 0, -5.5], [0, -3]], ["a pearl, ahead", pearl, [0.5, 0, 7.2], [0, 5]], ["a command in the air, ahead", command, [0.5, 6, 14.5], [0, 9], 6], ["a command in the air, back", command, [0.5, 6, -5.5], [0, -3], 6],
    ];
    /** @param {(i: number, at: any) => boolean} isDue whether they are taken away now */
    const check = async (name, take, to, [x, z], y, isDue) => {
        const husk = still(t, "husk", x, z, y), path = [];
        forgetShown(player);
        let taken = -1, place = { x: 0, y: 0, z: 0 };
        if (y) husk.addEffect("slow_falling", 200);
        if (take === pearl) {
            player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: -90, y: 0 } });
            player.useItem(new ItemStack("minecraft:ender_pearl"));
            await t.wait(3);
        }
        await dash(t, player, { y, wait: 12, ticks: 20, each: (i) => {
            const at = t.relative(player.location), { x: vx, y: vy, z: vz } = player.getVelocity();
            path.push(`${spot(at)} v ${spot({ x: vx, y: vy, z: vz })}`);
            if (taken < 0 && isDue(i, at)) {
                if (y) husk.teleport(t.at(x + 0.5, y, z + 0.5));
                take(...to);
                taken = i;
            } else if (taken >= 0 && i === taken + 2) place = at;
        } });
        const end = t.relative(player.location), { waits } = await look(t, player), drift = round(levelAway(end, place)), off = round(Math.hypot(place.x - to[0], place.z - to[2]));
        t.log(name, "after", taken, "they get", spot(place), "and end", spot(end), "a husk in the way lost", lossOf(husk), "shown", isShown(player, husk), "path", path.slice(Math.max(taken - 1, 0), taken + 8).join(", "));
        if (taken < 0 || off > 0.8) bad += `${name}: it takes them to ${spot(place)}. `;
        if (lossOf(husk) || isShown(player, husk)) bad += `${name}: a husk in the way is cut. `;
        if (drift > 0.3 || levelAway(end, { x: to[0], z: to[2] }) > 0.8) bad += `${name}: they glide on to ${spot(end)}. `;
        if (waits < REST - 30) bad += `${name}: the recharge is ${waits}. `;
        hit(player, 1, Cause.magic);
        await t.wait(1);
        if (!lossOf(player)) bad += `${name}: nothing hurts them any more. `;
        husk.remove();
        await t.wait(4);
    };
    for (const [name, take, to, husk, y = 0] of ways) await check(name, take, to, husk, y, (_, { z }) => z > 1.6);
    // And while the blades still cross. There a husk stands where the dash would go on from there
    for (const tick of [0, 1]) for (const [name, take, to, husk, y = 0] of /** @type {typeof ways} */ ([
        ["a command, back", command, [0.5, 0, -9.5], [0, -7]], ["a command, far ahead", command, [0.5, 0, 9.5], [0, 12]], ["a command, aside", command, [7.5, 0, 2.5], [7, 5]], ["a script, ahead", script, [0.5, 0, 5.5], [0, 8]],
        ["a pearl, back", pearl, [0.5, 0, -9.5], [0, -7]], ["a pearl, aside", pearl, [4.5, 0, 0.5], [4, 3]], ["a command in the air, ahead", command, [0.5, 6, 9.5], [0, 12], 6],
    ])) await check(`${name}, ${tick} ticks after the blades began to cross`, take, to, husk, y, (i) => i === tick);
    // To another dimension. Without anybody else here the husk would be gone then
    await fighter(t, { x: 12, z: 12 });
    const husk = still(t, "husk", 0, 5);
    forgetShown(player);
    let taken = false;
    await dash(t, player, { ticks: 20, each: () => {
        if (!taken && t.relative(player.location).z > 1.6) taken = true, player.teleport({ x: 30.5, y: 100, z: 0.5 }, { dimension: world.getDimension("the_end") });
    } });
    const { dashes, guards, waits } = await look(t, player);
    t.log("another dimension", { dashes, guards, waits }, player.dimension.id, spot(player.location), "a husk lost", lossOf(husk));
    if (dashes || guards || waits < REST - 30 || lossOf(husk) || levelAway(player.location, { x: 30.5, z: 0.5 }) > 0.5) bad += "another dimension. ";
    t.equal(bad, "", "whoever is taken away");
}, { ticks: 2400 });

test("running, jumping and falling while the blades cross", async (t) => {
    const player = await fighter(t);
    /** How they move when they use the katanas. @type {[string, () => Promise<any>][]} */
    const ways = [
        ["running", async () => {
            player.addEffect("speed", 100, { amplifier: 4, showParticles: false });
            player.isSprinting = true;
            player.moveRelative(0, 1, 1);
            await t.wait(10);
        }],
        ["jumping while running", async () => {
            player.addEffect("speed", 100, { amplifier: 4, showParticles: false });
            player.isSprinting = true;
            player.moveRelative(0, 1, 1);
            await t.wait(10);
            player.jump();
            await t.wait(1);
        }],
        ...[9, 30, 90].map((high) => /** @type {[string, () => Promise<any>]} */ ([`landing from ${high} blocks`, async () => {
            player.teleport(t.at(0.5, high, -19.5), { rotation: { x: 0, y: 0 } });
            await t.wait(3);
            // So that they land right after the next tick
            await t.until(() => t.relative(player.location).y < -1.9 * player.getVelocity().y, 200, "the way down");
        }])),
        ["flung to the side", async () => {
            player.applyImpulse({ x: 2.5, y: 0.3, z: 0 });
            await t.wait(1);
        }],
    ];
    let bad = "";
    for (const [name, act] of ways) {
        rest(player, 0);
        arm(player);
        hungerOf(player).setCurrentValue(20);
        healthOf(player).resetToMaxValue();
        player.teleport(t.at(0.5, 0, -19.5), { rotation: { x: 0, y: 0 } });
        await t.wait(12);
        await act();
        const path = [], from = t.relative(player.location);
        player.useItemInSlot(0);
        for (let i = 0; i < 14; i++) {
            const at = t.relative(player.location);
            path.push(at);
            await t.wait(1);
            if (i === 2) player.stopMoving();
        }
        player.isSprinting = false;
        player.removeEffect("speed");
        const far = path.at(-1).z - path[2].z;
        t.log(name, "it goes", round(far), "far, from", spot(from), "path", path.slice(0, 9).map(spot).join(", "), "lost", lossOf(player));
        if (far < 6.3) bad += `${name}: ${round(far)}. `;
        if (name.startsWith("landing") && lossOf(player)) bad += `${name}: it hurts. `;
    }
    t.equal(bad, "", "how far it goes");
}, { ticks: 900 });

test("a message goes when it begins", async (t) => {
    const player = await fighter(t), says = async () => (await look(t, player)).says;
    for (const [name, katana, hook] of [["a dash", DASH, "dash_rest"], ["a block", SLASH, "guard_rest"]]) for (const why of ["same", "rests 5"]) {
        /** They can't begin, and then they can. @param {boolean} isReady */
        const change = async (isReady) => {
            arm(player, made(katana), why === "same" && !isReady ? made(katana === DASH ? SLASH : DASH) : made(katana));
            player.runCommand(`scriptevent quality_of_life:${hook} ${why === "same" || isReady ? 0 : 95}`);
            await t.wait(2);
        };
        rest(player, 0);
        player.runCommand("scriptevent quality_of_life:guard_rest 0");
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        hungerOf(player).setCurrentValue(20);
        await change(false);
        await says();
        use(player);
        await t.wait(2);
        t.equal(await says(), why, `what ${name} says first`);
        // The test only hears of it once, and they read it for three seconds
        use(player);
        await t.wait(4);
        await change(true);
        use(player);
        await t.wait(2);
        const now = await look(t, player);
        t.ok(now.dashes || now.guards, `${name} doesn't begin`);
        t.equal(now.says, undefined, `what is above the hotbar when ${name} begins after "${why}"`);
        await t.wait(60);
    }
}, { ticks: 900 });
