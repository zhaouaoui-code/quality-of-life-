import { Difficulty, Direction, EnchantmentType, EntityDamageCause as Cause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", Q = "quality_of_life:", KATANA = `${Q}katana`, COOLDOWN = "quality_of_life_katana";
const TICKS = 50, REST = 300;
const round = (n) => Math.round(n * 100) / 100;
const { Mainhand, Offhand } = EquipmentSlot;
const handOf = (player, slot = Mainhand) => player.getComponent("minecraft:equippable").getEquipment(slot);
const wearOf = (player) => [Mainhand, Offhand].map((slot) => handOf(player, slot)?.getComponent("minecraft:durability")?.damage);
const healthOf = (e) => e.getComponent("minecraft:health");
const lossOf = (e) => round(healthOf(e).effectiveMax - healthOf(e).currentValue);
const hungerOf = (player) => player.getComponent("minecraft:player.hunger");
const foodOf = (player) => hungerOf(player).currentValue;
const same = (t, value, expected, message) => t.equal(JSON.stringify(value), JSON.stringify(expected), message);

/** A katana that is worn out so far, with or without an enchantment. */
function made(damage = 0, enchantment = "", level = 0) {
    const stack = new ItemStack(KATANA);
    if (damage) stack.getComponent("minecraft:durability").damage = damage;
    if (enchantment) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(enchantment), level });
    return stack;
}
function arm(player, main = made(), off = made()) {
    player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, main);
    player.getComponent("minecraft:equippable").setEquipment(Offhand, off);
}

/** What the add-on says about somebody. */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life_test:guard") return;
    const answer = JSON.parse(message);
    answers.set(answer.player, answer);
});
async function look(t, player) {
    answers.delete(player.id);
    player.runCommand("scriptevent quality_of_life:guard_look");
    await t.until(() => answers.has(player.id), 10, "an answer about the guard");
    return answers.get(player.id);
}
const rest = (player, ticks) => player.runCommand(`scriptevent quality_of_life:guard_rest ${ticks}`);

/** Somebody with two katanas who looks to +z, fed and healthy. */
async function fighter(t, { x = 0, z = 0, mode = GameMode.Survival } = {}) {
    const player = t.player(x, 0, z, { mode });
    await t.wait(12);
    arm(player);
    player.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
    player.teleport(t.at(x + 0.5, 0, z + 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(3);
    return player;
}
/** Everything as at the beginning, and the katanas are crossed. */
async function cross(t, player, { main, off, food = 20 } = {}) {
    rest(player, 0);
    for (const { typeId } of player.getEffects()) if (!/resistance/.test(typeId)) player.removeEffect(typeId);
    player.extinguishFire();
    healthOf(player).resetToMaxValue();
    hungerOf(player).setCurrentValue(food);
    player.teleport(player.location, { rotation: { x: 0, y: 0 } });
    arm(player, main, off);
    // Somebody who was just hurt isn't hurt by everything
    await t.wait(12);
    player.useItemInSlot(player.selectedSlotIndex);
    await t.wait(1);
    t.ok((await look(t, player)).guards, "the katanas aren't crossed");
}
const isOn = async (t, player) => (await look(t, player)).guards;
/** Somebody who stands there and does nothing by themselves. */
function still(t, type, x, z) {
    const mob = t.spawn(type.includes(":") ? type : M + type, x, 0, z);
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    mob.addEffect("weakness", 20000, { amplifier: 250, showParticles: false });
    return mob;
}
/** What a hit costs: health, food and how much each katana wears out. */
const costs = (player) => [lossOf(player), 20 - foodOf(player), ...wearOf(player)];
const hit = (player, damage, cause, by) => player.applyDamage(damage, { cause, damagingEntity: by });

test("crossing them, half a minute of it", async (t) => {
    const player = await fighter(t);
    player.useItemInSlot(0);
    const start = system.currentTick;
    await t.wait(1);
    t.ok(await isOn(t, player), "not at once");
    await t.wait(20);
    player.useItemInSlot(0);
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    const end = system.currentTick;
    t.near(end - start, TICKS, 2, "how long it lasts");
    t.near(player.getItemCooldown(COOLDOWN), REST, 2, "how long the katanas rest");
    same(t, costs(player), [0, 0, 0, 0], "what it cost without a hit");
    t.near((await look(t, player)).rests, REST, 4, "how long the player rests");
    await t.wait(160);
    // In the air the game itself says no to an item that rests, so it is only heard at a block
    player.useItemInSlot(0);
    await t.wait(2);
    t.ok(!(await isOn(t, player)), "it starts while they rest");
    t.set(0, 1, 2, "minecraft:stone");
    player.useItemInSlotOnBlock(0, t.at(0, 1, 2));
    await t.wait(3);
    const { guards, says } = await look(t, player);
    t.log("after", system.currentTick - end, "ticks it says", says);
    t.ok(!guards, "it starts at a block while they rest");
    t.ok(/^rests [67]$/.test(says), `it says ${says}`);
    await t.until(() => player.getItemCooldown(COOLDOWN) === 0, 200, "the katanas are ready again");
    t.near(system.currentTick - end, REST, 2, "the recharge");
    await t.wait(2);
    player.useItemInSlot(0);
    await t.wait(1);
    t.ok(await isOn(t, player), "it doesn't start again");
}, { ticks: 900 });

test("what else one can hold", async (t) => {
    const player = await fighter(t), none = undefined;
    for (const [name, main, off] of [["one katana", made(), none], ["only in the other hand", none, made()], ["with a shield", made(), new ItemStack("minecraft:shield")], ["a sword and a katana", new ItemStack("minecraft:iron_sword"), made()], ["a katana and a totem", made(), new ItemStack("minecraft:totem_of_undying")]]) {
        arm(player, main, off);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(2);
        const { guards, says } = await look(t, player);
        t.ok(!guards, name);
        t.equal(says, undefined, `what it says with ${name}`);
        t.equal(player.getItemCooldown(COOLDOWN), 0, `the recharge with ${name}`);
    }
    // The shield of the game works as always beside one katana
    const husk = still(t, "husk", 0, 2);
    arm(player, made(), new ItemStack("minecraft:shield"));
    player.isSneaking = true;
    await t.wait(20);
    hit(player, 5, Cause.entityAttack, husk);
    await t.wait(2);
    t.log("with a shield", costs(player));
    t.equal(lossOf(player), 0, "the shield of the game stops it");
});

test("what goes first", async (t) => {
    const player = await fighter(t);
    for (const [type, states, starts] of [["stone", {}, true], ["grass_block", {}, true], ["chest", {}, false], ["lever", {}, false], ["stone_button", { facing_direction: 1 }, false], ["wooden_door", {}, false], ["wooden_button", { facing_direction: 1 }, false], ["iron_door", {}, true], [`${Q}battery`, {}, false]]) {
        rest(player, 0);
        t.set(0, 0, 2, type.includes(":") ? type : M + type, states);
        await t.wait(3);
        const used = player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
        await t.wait(4);
        const guards = await isOn(t, player);
        t.log(type, { used, guards });
        t.equal(guards, starts, `whether it starts at ${type}`);
        player.selectedSlotIndex = 1;
        await t.wait(2);
        player.selectedSlotIndex = 0;
        t.set(0, 0, 2, "minecraft:air");
    }
    // A chest doesn't open while somebody sneaks
    rest(player, 0);
    t.set(0, 0, 2, "minecraft:chest");
    player.isSneaking = true;
    await t.wait(3);
    player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
    await t.wait(4);
    t.log("a chest while sneaking", await isOn(t, player));
}, { ticks: 900 });

/** Everything that the game knows, and whether a shield stops it. */
const CAUSES = {
    entityAttack: true, projectile: true, entityExplosion: true, blockExplosion: true, ramAttack: true, maceSmash: true, fireworks: true,
    anvil: false, campfire: false, contact: false, drowning: false, fall: false, fallingBlock: false, fire: false, fireTick: false, flyIntoWall: false, freezing: false, lava: false, lightning: false, magic: false, magma: false,
    override: false, piston: false, sonicBoom: false, soulCampfire: false, stalactite: false, stalagmite: false, starve: false, suffocation: false, temperature: false, thorns: false, void: false, wither: false,
};
test("everything that hurts", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    await cross(t, player);
    for (const [cause, stopped] of Object.entries(CAUSES)) {
        if (!(cause in Cause)) { t.log("there is no", cause); continue; }
        // One that lasts long enough for all of them
        if (!(await isOn(t, player)) || stopped) await cross(t, player);
        healthOf(player).resetToMaxValue();
        husk.teleport(t.at(0.5, 0, 2.5));
        hit(player, 4, cause, husk);
        await t.wait(2);
        const lost = lossOf(player), paid = costs(player).slice(1);
        if (stopped) same(t, [lost, ...paid], [0, 1, 2, 2], `${cause} from the front`);
        else if (lost === 0) t.log(cause, "does nothing at all to them");
        if (!stopped) same(t, paid, [0, 0, 0], `what ${cause} costs`);
        await t.wait(10);
    }
    for (const cause of Object.values(Cause)) if (!(cause in CAUSES)) t.log("another one:", cause);
}, { ticks: 3000 });

test("only from the front", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    for (const [angle, stopped] of [[0, true], [45, true], [85, true], [-85, true], [95, false], [-95, false], [135, false], [180, false]]) {
        await cross(t, player);
        const way = angle * Math.PI / 180;
        husk.teleport({ x: player.location.x - Math.sin(way) * 2, y: player.location.y, z: player.location.z + Math.cos(way) * 2 });
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(2);
        same(t, costs(player), stopped ? [0, 1, 2, 2] : [4, 0, 0, 0], `from ${angle} degrees`);
    }
    // Where they look counts, also up and down, and also if they turn meanwhile
    for (const [pitch, yaw, stopped] of [[-89, 0, true], [89, 0, true], [0, 180, false], [0, 90, true]]) {
        await cross(t, player);
        player.teleport(player.location, { rotation: { x: pitch, y: yaw } });
        await t.wait(1);
        husk.teleport(t.at(0.4, 0, 2.5));
        const view = player.getRotation();
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(2);
        t.log("looking", view, costs(player));
        if (yaw !== 90) t.equal(lossOf(player) === 0, stopped, `looking ${pitch} ${yaw}`);
    }
}, { ticks: 1500 });

test("what each hit costs", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1, 2, -2, 3].map((x) => still(t, "husk", x, 3)), [husk] = husks;
    await cross(t, player);
    hit(player, 9.5, Cause.entityAttack, husk);
    await t.wait(2);
    same(t, costs(player), [0, 1, 2, 2], "a hit with 9.5");
    hit(player, 10, Cause.entityAttack, husks[1]);
    await t.wait(2);
    same(t, costs(player), [0, 4, 8, 8], "and one with 10");
    hit(player, 30, Cause.entityAttack, husks[2]);
    await t.wait(2);
    same(t, costs(player), [0, 6, 14, 14], "and one with 30: no more food than 6");
    hit(player, 30, Cause.entityAttack, husks[3]);
    await t.wait(2);
    same(t, costs(player), [0, 6, 20, 20], "and another one");
    // Several in one tick are all stopped
    await cross(t, player);
    for (const one of husks.slice(0, 4)) hit(player, 3, Cause.entityAttack, one);
    await t.wait(2);
    same(t, costs(player), [0, 4, 8, 8], "four in one tick");
    // Whoever hits again and again only counts twice in a second, as it would hurt
    await cross(t, player);
    for (let i = 0; i < 20; i++) {
        hit(player, 3, Cause.entityAttack, husk);
        await t.wait(1);
    }
    await t.wait(2);
    same(t, costs(player), [0, 2, 4, 4], "the same one in each of 20 ticks");
    // It is hidden nowhere: the saturation is full and stays so
    await cross(t, player);
    const saturation = player.getComponent("minecraft:player.saturation");
    saturation.setCurrentValue(10);
    hit(player, 3, Cause.entityAttack, husk);
    await t.wait(2);
    t.equal(foodOf(player), 19, "food with saturation");
    t.equal(saturation.currentValue, 10, "the saturation");
    // The armor doesn't make it cheaper
    for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:netherite_${piece}`);
    for (const [damage, food] of [[9, 1], [11, 3]]) {
        await cross(t, player);
        hit(player, damage, Cause.entityAttack, husk);
        await t.wait(2);
        t.equal(20 - foodOf(player), food, `food for ${damage} with netherite armor`);
    }
    for (const slot of ["Head", "Chest", "Legs", "Feet"]) player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], undefined);
    // Unbreaking
    let worn = 0;
    for (let i = 0; i < 6; i++) {
        await cross(t, player, { main: made(0, "unbreaking", 3), off: made(0, "unbreaking", 3) });
        for (const one of husks) hit(player, 20, Cause.entityAttack, one);
        await t.wait(2);
        worn += wearOf(player)[0] + wearOf(player)[1];
    }
    t.log("with Unbreaking III it is worn by", worn, "instead of", 6 * 6 * 6 * 2);
    t.near(worn / (6 * 6 * 6 * 2), 0.25, 0.1, "how much Unbreaking III leaves");
}, { ticks: 3000 });

test("with little food and with none", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1].map((x) => still(t, "husk", x, 3));
    const saturation = player.getComponent("minecraft:player.saturation");
    saturation.setCurrentValue(0);
    await cross(t, player, { food: 1 });
    saturation.setCurrentValue(0);
    for (const one of husks) hit(player, 3, Cause.entityAttack, one);
    await t.wait(2);
    t.equal(foodOf(player), 0, "the last food");
    t.equal(lossOf(player), 0, "it still stops everything without food");
    same(t, wearOf(player), [6, 6], "the katanas");
    rest(player, 0);
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    rest(player, 0);
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(2);
    const { guards, says } = await look(t, player);
    t.ok(!guards, "it starts without food");
    t.equal(says, "hungry", "what it says then");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge then");
});

test("without hunger and wear: creative and peaceful", async (t) => {
    const builder = await fighter(t, { mode: GameMode.Creative }), player = await fighter(t, { x: 10 }), husk = still(t, "husk", 0, 2);
    builder.useItemInSlot(0);
    await t.wait(1);
    t.ok(await isOn(t, builder), "not in creative mode");
    hit(builder, 5, Cause.entityAttack, husk);
    await t.wait(2);
    same(t, wearOf(builder), [0, 0], "the katanas in creative mode");
    const before = world.getDifficulty();
    t.cleanup.push(() => world.setDifficulty(before));
    world.setDifficulty(Difficulty.Peaceful);
    await t.wait(2);
    await cross(t, player, { food: 10 });
    const food = foodOf(player), cow = still(t, "cow", 10, 2);
    hit(player, 5, Cause.entityAttack, cow);
    await t.wait(2);
    t.log("in peaceful", lossOf(player), food, foodOf(player), wearOf(player));
    t.ok(foodOf(player) >= food, "food in peaceful");
    same(t, wearOf(player), [2, 2], "the katanas in peaceful");
}, { alone: true });

test("when a katana breaks", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1].map((x) => still(t, "husk", x, 3));
    for (const [main, off, left] of [[made(249), made(), [undefined, 2]], [made(), made(249), [2, undefined]], [made(249), made(249), [undefined, undefined]]]) {
        await cross(t, player, { main, off });
        hit(player, 5, Cause.entityAttack, husks[0]);
        await t.wait(2);
        t.equal(lossOf(player), 0, "the hit that broke it is stopped");
        same(t, wearOf(player), left, "what is left of them");
        t.ok(!(await isOn(t, player)), "it goes on with one katana");
        t.near(player.getItemCooldown(COOLDOWN), REST, 5, "the recharge");
        hit(player, 5, Cause.entityAttack, husks[1]);
        await t.wait(2);
        t.equal(lossOf(player), 5, "the next hit isn't");
    }
});

test("an axe", async (t) => {
    const player = await fighter(t), other = t.player(0, 0, 2, { mode: GameMode.Survival });
    await t.wait(15);
    for (const [item, ends] of [["minecraft:iron_sword", false], ["minecraft:iron_axe", true], ["minecraft:netherite_axe", true], ["minecraft:iron_pickaxe", false]]) {
        t.hold(other, item);
        await cross(t, player);
        other.teleport(t.at(0.5, 0, 2.5));
        other.lookAtEntity(player);
        await t.wait(2);
        const answer = other.attackEntity(player);
        await t.wait(3);
        t.log(item, { answer, cost: costs(player) });
        same(t, costs(player), [0, 1, 2, 2], `a hit with ${item}`);
        t.equal(!(await isOn(t, player)), ends, `whether ${item} ends it`);
        if (ends) t.near(player.getItemCooldown(COOLDOWN), REST, 6, "the recharge after an axe");
    }
    const vindicator = still(t, "vindicator", 2, 2);
    await cross(t, player);
    hit(player, 13, Cause.entityAttack, vindicator);
    await t.wait(2);
    same(t, costs(player), [0, 3, 6, 6], "a vindicator");
    t.ok(!(await isOn(t, player)), "a vindicator doesn't end it");
}, { ticks: 900 });

test("they can't do anything else", async (t) => {
    const player = await fighter(t), cow = still(t, "cow", 0, 2);
    t.set(2, 0, 1, "minecraft:dirt");
    t.set(-2, 0, 1, "minecraft:chest");
    t.set(-2, 1, 1, "minecraft:air");
    t.set(-2, 0, 2, "minecraft:stone");
    t.set(-2, 1, 2, "minecraft:lever", { lever_direction: "up_north_south" });
    await cross(t, player);
    player.lookAtEntity(cow);
    await t.wait(1);
    player.attackEntity(cow);
    await t.wait(2);
    t.equal(lossOf(cow), 0, "they hit somebody");
    same(t, wearOf(player), [0, 0], "the katanas wear out from a hit that does nothing");
    player.breakBlock(t.at(2, 0, 1), Direction.Up);
    player.useItemInSlotOnBlock(0, t.at(-2, 1, 2));
    await t.wait(18);
    t.equal(t.block(-2, 1, 2).permutation.getState("open_bit"), false, "the lever");
    t.equal(t.block(2, 0, 1).typeId, "minecraft:dirt", "the block that they dig");
    t.ok(await isOn(t, player), "something ended it");
    player.stopBreakingBlock();
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    // The recharge has nothing to do with attacking
    player.lookAtEntity(cow);
    await t.wait(2);
    player.attackEntity(cow);
    await t.wait(2);
    t.equal(lossOf(cow), 7, "a hit afterwards");
    player.useItemInSlotOnBlock(0, t.at(-2, 1, 2));
    await t.wait(2);
    t.equal(t.block(-2, 1, 2).permutation.getState("open_bit"), true, "the lever afterwards");
    player.breakBlock(t.at(2, 0, 1), Direction.Up);
    await t.until(() => t.block(2, 0, 1).typeId === "minecraft:air", 60, "they can dig again");
});

test("a click right before it", async (t) => {
    const player = await fighter(t), cow = still(t, "cow", 0, 2), next = (step) => player.runCommand(`scriptevent quality_of_life:katana_next ${step}`);
    cow.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    await t.wait(2);
    /** What the cow loses from a click and the cuts after it. */
    const click = async (then) => {
        healthOf(cow).resetToMaxValue();
        player.teleport(t.at(0.5, 0, 0.5));
        cow.teleport(t.at(0.5, 0, 2.5));
        player.lookAtEntity(cow);
        await t.wait(12);
        next(2);
        await t.wait(1);
        player.attackEntity(cow);
        await then?.();
        await t.wait(12);
        return lossOf(cow);
    };
    const whole = await click(), first = await click(async () => {
        await t.wait(1);
        player.useItemInSlot(0);
        await t.wait(1);
        t.ok(await isOn(t, player), "it doesn't start after a click");
    });
    t.log("a click does", whole, "and", first, "if they cross them then");
    t.ok(whole > 7, "the click alone has no cuts");
    t.equal(first, 7, "the cuts that were still to come");
}, { ticks: 400 });

test("as fast as always, but they can't run", async (t) => {
    const player = await fighter(t, { z: -14 }), movement = player.getComponent("minecraft:movement");
    const speed = async () => {
        const from = player.location.z;
        await t.wait(10);
        return round((player.location.z - from) / 10 * 1000) / 1000;
    };
    /** @param {boolean} runs @param {boolean} guards */
    const walk = async (runs, guards) => {
        rest(player, 0);
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        player.isSprinting = runs;
        await t.wait(3);
        player.moveRelative(0, 1, 1);
        await t.wait(10);
        if (guards) player.useItemInSlot(0);
        await t.wait(4);
        const made = { speed: await speed(), movement: round(movement.currentValue * 1000) / 1000, sprints: player.isSprinting };
        return made;
    };
    const walking = await walk(false, false), running = await walk(true, false);
    t.log("walking", walking, "running", running);
    for (const armor of [undefined, `${Q}swift_iron_leggings`]) {
        if (armor) t.wear(player, "Legs", armor);
        await t.wait(10);
        const walks = await walk(false, false), runs = await walk(true, false), guards = await walk(true, true);
        // To the end, and some time longer
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.wait(6);
        const after = await speed(), slow = await walk(false, true);
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.wait(6);
        const end = await speed();
        t.log(armor ?? "no armor", { walks, runs, guards, after, slow, end });
        t.near(guards.speed, walks.speed, 0.012, "running while they are crossed");
        t.near(after, runs.speed, 0.012, "running on after the end");
        t.near(slow.speed, walks.speed, 0.012, "walking while they are crossed");
        t.near(end, walks.speed, 0.012, "walking after the end");
        // They stop running in the middle of it, and go on walking
        await walk(true, true);
        player.isSprinting = false;
        await t.wait(4);
        t.near(movement.currentValue, walks.movement, 0.0005, "the speed of somebody who stops running meanwhile");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        await t.wait(6);
        t.near(movement.currentValue, walks.movement, 0.0005, "and after the end");
    }
    player.stopMoving();
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Legs, undefined);
    await t.wait(10);
    t.near(movement.currentValue, walking.movement, 0.0005, "the speed in the end");
}, { ticks: 3000 });

test("what ends it", async (t) => {
    const player = await fighter(t), container = player.getComponent("minecraft:inventory").container;
    const ways = {
        "another slot": () => void (player.selectedSlotIndex = 3),
        "a swap to another katana": () => { container.setItem(4, made()); player.selectedSlotIndex = 4; },
        "nothing in the other hand": () => player.getComponent("minecraft:equippable").setEquipment(Offhand, undefined),
        "dropping it": () => void player.dropSelectedItem(),
        "sleeping soundly": undefined,
    };
    for (const [name, act] of Object.entries(ways)) {
        if (!act) continue;
        player.selectedSlotIndex = 0;
        await cross(t, player);
        await t.wait(8);
        act();
        await t.wait(2);
        t.ok(!(await isOn(t, player)), `${name} doesn't end it`);
        t.near(player.getItemCooldown(COOLDOWN), REST, 5, `the recharge after ${name}`);
        // New katanas are no way around it
        player.selectedSlotIndex = 0;
        arm(player);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(2);
        t.ok(!(await isOn(t, player)), `others start it again after ${name}`);
    }
}, { ticks: 900 });

test("dying and other dimensions", async (t) => {
    const player = await fighter(t);
    await cross(t, player);
    await t.wait(5);
    player.applyDamage(1000, { cause: Cause.void });
    await t.until(() => healthOf(player).currentValue <= 0 || !player.isValid, 20, "they die");
    await t.wait(20);
    player.respawn();
    await t.wait(20);
    const back = await look(t, player);
    t.log("after death", back, "shown", player.getItemCooldown(COOLDOWN));
    t.ok(!back.guards, "it goes on after death");
    t.near(back.rests, REST - 42, 12, "the recharge after death");
    t.near(player.getItemCooldown(COOLDOWN), back.rests, 4, "what is shown of it");
    arm(player);
    await t.wait(3);
    player.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension });
    await t.wait(5);
    await cross(t, player);
    await t.wait(5);
    const end = world.getDimension("the_end");
    player.teleport({ x: 0.5, y: 100, z: 0.5 }, { dimension: end });
    await t.wait(10);
    const there = await look(t, player);
    t.log("in the end", there, "shown", player.getItemCooldown(COOLDOWN), player.dimension.id);
    t.ok(!there.guards, "it goes on in another dimension");
    t.near(there.rests, REST - 10, 6, "the recharge there");
    t.near(player.getItemCooldown(COOLDOWN), there.rests, 4, "what is shown of it there");
    player.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension });
    await t.wait(10);
    t.near((await look(t, player)).rests, REST - 22, 8, "the recharge back here");
}, { ticks: 900 });

test("leaving in the middle of it", async (t) => {
    const player = await fighter(t), { name } = player;
    await cross(t, player);
    await t.wait(5);
    player.disconnect();
    await t.wait(20);
    const again = t.player(0, 0, 0, { name });
    await t.wait(20);
    const back = await look(t, again);
    t.log("the same one:", again.id === player.id, "after coming back", back, "shown", again.getItemCooldown(COOLDOWN));
    t.ok(!back.guards, "it goes on after coming back");
});
