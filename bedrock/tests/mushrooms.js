import { BlockPermutation, Direction, EntityDamageCause, GameMode, ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

const KINDS = { brown: "brown_mushroom", red: "red_mushroom", warped: "warped_fungus", crimson: "crimson_fungus" };
const SLOWING = "quality_of_life:slowing_roots";
const THORNY = "quality_of_life:thorny_roots";
const r = (n) => Math.round(n * 1000) / 1000;
const short = (v) => (v ? [r(v.x), r(v.y), r(v.z)] : v);
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);

/** Lets a ball fall onto a block. */
function dropBall(t, kind, x, z, y = 3) {
    const ball = t.dimension.spawnEntity(`quality_of_life:${kind}_spore_ball`, t.at(x + 0.5, y, z + 0.5));
    ball.getComponent("minecraft:projectile").shoot({ x: 0, y: -0.8, z: 0 });
    return ball;
}
/** How many blocks there are of each type, without air. */
function census(t, x1, y1, z1, x2, y2, z2) {
    const found = {};
    for (let x = x1; x <= x2; x++) for (let y = y1; y <= y2; y++) for (let z = z1; z <= z2; z++) {
        const type = t.block(x, y, z).typeId.replace("minecraft:", "");
        if (type !== "air") found[type] = (found[type] ?? 0) + 1;
    }
    return found;
}
const stay = (entity) => entity.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });

test("measure: mushlings run away", async (t) => {
    for (const how of ["survival", "scare", "scare with health", "creative"]) {
        const player = how === "scare" || how === "scare with health" ? undefined : t.player(0, 0, 0, { mode: how === "survival" ? GameMode.Survival : GameMode.Creative });
        const mob = t.spawn("quality_of_life:red_mushling", 3, 0, 0);
        const scare = player ? undefined : t.spawn("quality_of_life:mushling_scare", 0, 0, 0);
        if (how === "scare with health") scare.triggerEvent("quality_of_life:alive");
        const way = [];
        for (let i = 0; i < 8; i++) { way.push(short(t.relative(mob.location))); await t.wait(10); }
        t.log(how, way, t.entities("quality_of_life:mushling_scare").map((e) => short(t.relative(e.location))));
        mob.remove();
        await t.wait(12);
        t.log(how, "left", t.entities("quality_of_life:mushling_scare").length);
        if (scare?.isValid) scare.remove();
        if (player) { player.disconnect(); t.players.pop(); }
        await t.wait(5);
    }
});

test("measure: what lives where", async (t) => {
    const plants = ["short_grass", "fern", "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower", "allium", "sweet_berry_bush", "crimson_roots", "crimson_fungus", "nether_sprouts", "warped_roots", "warped_fungus", "nether_wart", "wheat", "melon_stem"];
    const grounds = ["grass_block", "dirt", "coarse_dirt", "podzol", "mycelium", "dirt_with_roots", "moss_block", "pale_moss_block", "mud", "muddy_mangrove_roots", "farmland", "crimson_nylium", "warped_nylium", "soul_soil", "soul_sand", "stone", "sand"];
    t.fill(-20, -1, -20, 20, -1, 20, "minecraft:stone");
    for (const [x, p] of plants.entries()) for (const [z, g] of grounds.entries()) {
        t.set(x * 2 - 17, 0, z * 2 - 17, `minecraft:${g}`);
        t.set(x * 2 - 17, 1, z * 2 - 17, `minecraft:${p}`);
    }
    await t.wait(5);
    for (const [x] of plants.entries()) for (const [z] of grounds.entries()) t.set(x * 2 - 16, 1, z * 2 - 17, "minecraft:stone");
    await t.wait(40);
    for (const [x, p] of plants.entries()) t.log(p, "dies on", grounds.filter((g, z) => t.block(x * 2 - 17, 1, z * 2 - 17).typeId !== `minecraft:${p}`));
    t.log("grounds that changed", grounds.filter((g, z) => plants.some((p, x) => t.block(x * 2 - 17, 0, z * 2 - 17).typeId !== `minecraft:${g}`)));
});

test("measure: light", async (t) => {
    t.fill(-5, 4, -5, 5, 4, 5, "minecraft:stone");
    t.fill(-5, 0, -5, 5, 3, -5, "minecraft:stone");
    t.fill(-5, 0, 5, 5, 3, 5, "minecraft:stone");
    t.fill(-5, 0, -5, -5, 3, 5, "minecraft:stone");
    t.fill(5, 0, -5, 5, 3, 5, "minecraft:stone");
    t.set(0, -1, 0, "minecraft:farmland");
    t.set(0, 0, 0, "minecraft:wheat");
    await t.wait(40);
    t.log("outside", t.dimension.getLightLevel(t.at(10, 0, 0)), t.dimension.getSkyLightLevel(t.at(10, 0, 0)), "in the dark", t.dimension.getLightLevel(t.at(0, 0, 0)), t.dimension.getSkyLightLevel(t.at(0, 0, 0)), "wheat there", t.block(0, 0, 0).typeId);
    t.set(1, 0, 0, "minecraft:stone");
    await t.wait(20);
    t.log("wheat after a change beside it", t.block(0, 0, 0).typeId);
});

test("mushlings have the health, the size and the babies of a chicken", async (t) => {
    const player = t.player(0, 0, -3);
    for (const kind of Object.keys(KINDS)) {
        const mob = t.spawn(`quality_of_life:${kind}_mushling`, 0, 0, 0);
        stay(mob);
        t.equal(t.health(mob), 4, `health of ${kind}`);
        t.near(mob.getComponent("minecraft:movement").defaultValue, 0.25, 0.001, `speed of ${kind}`);
        t.near(mob.getAABB().extent.y, 0.45, 0.01, `height of ${kind}`);
        player.setItem(new ItemStack(`quality_of_life:${kind}_mushling_spawn_egg`, 2), 0, true);
        await t.wait(5);
        player.interactWithEntity(mob);
        await t.wait(5);
        const all = t.entities(`quality_of_life:${kind}_mushling`);
        const babies = all.filter((e) => e.hasComponent("minecraft:is_baby"));
        t.equal(all.length, 2, `${kind} mushlings after using the egg on one`);
        t.equal(babies.length, 1, `small ${kind} mushlings`);
        t.near(babies[0].getAABB().extent.y, 0.225, 0.01, "height of a small one");
        babies[0].kill();
        await t.wait(25);
        t.equal(t.entities("minecraft:item").length, 0, `what a small ${kind} one drops`);
        mob.remove();
    }
});

test("a broken mushroom turns into a mushling 1 time in 10", async (t) => {
    const player = t.player(0, 0, -2, { mode: GameMode.Survival });
    t.set(0, -1, 0, "minecraft:mycelium");
    await t.wait(10);
    const kinds = Object.entries(KINDS);
    const made = { brown: 0, red: 0, warped: 0, crimson: 0 };
    const rounds = 260;
    for (let i = 0; i < rounds; i++) {
        const [, mushroom] = kinds[i % 4];
        t.set(0, 0, 0, `minecraft:${mushroom}`);
        await t.wait(1);
        player.breakBlock(t.at(0, 0, 0));
        await t.until(() => t.block(0, 0, 0).isAir, 20, `${mushroom} did not break`);
        for (const [kind] of kinds) for (const mob of t.entities(`quality_of_life:${kind}_mushling`, 6)) {
            t.equal(kind, kinds[i % 4][0], "kind of mushling");
            t.ok(flat(t.relative(mob.location), { x: 0.5, z: 0.5 }) < 0.3, `it came out in the middle, ${short(t.relative(mob.location))}`);
            made[kind]++;
            mob.remove();
        }
    }
    await t.wait(5);
    const all = Object.values(made).reduce((a, b) => a + b);
    const items = Object.values(KINDS).reduce((n, type) => n + t.dropped(`minecraft:${type}`) + t.carried(player, `minecraft:${type}`), 0);
    t.log("mushlings", made, "items", items);
    t.ok(all >= 8 && all <= 50, `${all} of ${rounds} turned into mushlings`);
    t.equal(items, rounds - all, "the others dropped their item");
}, { ticks: 2400 });

test("mushlings drop spores, and sometimes caps and tissue", async (t) => {
    const player = t.player(0, 0, -2);
    for (let i = 0; i < 160; i++) t.spawn("quality_of_life:warped_mushling", i % 5 - 2, 0, 4).kill();
    await t.wait(40);
    const caps = t.dropped("quality_of_life:warped_mushroom_cap");
    const tissue = t.dropped("quality_of_life:mushroom_tissue");
    t.equal(t.dropped("quality_of_life:warped_spores"), 160, "spores");
    t.log("of 160: caps", caps, "tissue", tissue);
    t.ok(caps >= 4 && caps <= 35, `${caps} caps`);
    t.ok(tissue >= 4 && tissue <= 35, `${tissue} pieces of tissue`);
    for (const item of t.entities("minecraft:item")) item.remove();
    const sword = new ItemStack("minecraft:netherite_sword");
    sword.getComponent("minecraft:enchantable").addEnchantment({ type: "looting", level: 3 });
    player.setItem(sword, 0, true);
    for (let i = 0; i < 20; i++) {
        const mob = t.spawn("quality_of_life:warped_mushling", 0, 0, 0);
        await t.wait(1);
        player.attackEntity(mob);
        await t.wait(12);
        if (mob.isValid) mob.remove();
    }
    const more = t.dropped("quality_of_life:warped_spores") + t.carried(player, "quality_of_life:warped_spores");
    t.log("spores of 20 with Looting III", more);
    t.ok(more > 28 && more <= 80, `${more} spores of 20 mushlings with Looting III`);
}, { ticks: 900 });

test("a mushroom cap goes onto the head", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const kind of Object.keys(KINDS)) {
        player.setItem(new ItemStack(`quality_of_life:${kind}_mushroom_cap`), 0, true);
        await t.wait(3);
        player.useItemInSlot(0);
        await t.wait(3);
        t.equal(player.getComponent("minecraft:equippable").getEquipment("Head")?.typeId, `quality_of_life:${kind}_mushroom_cap`, "on the head");
        t.wear(player, "Head", undefined);
    }
});

test("a thrown brown ball covers the ground with roots, which wither", async (t) => {
    t.fill(-4, 0, -4, 4, 0, 4, "minecraft:tall_grass");
    t.fill(-4, 1, -4, 4, 1, 4, "minecraft:tall_grass", { upper_block_bit: true });
    const player = t.player(0, 0, -10);
    const used = [];
    const listener = world.afterEvents.itemUse.subscribe((e) => { if (e.source.id === player.id) used.push(e.itemStack.typeId); });
    t.cleanup.push(() => world.afterEvents.itemUse.unsubscribe(listener));
    await t.wait(10);
    player.setItem(new ItemStack("quality_of_life:brown_spore_ball", 8), 0, true);
    player.setRotation({ x: 12, y: 0 });
    await t.wait(3);
    player.useItemInSlot(0);
    await t.until(() => t.entities("quality_of_life:brown_spore_ball").length, 10, "no ball");
    await t.until(() => t.count(-20, -1, -20, 20, 3, 20, SLOWING) === 13, 80, "no 13 roots");
    t.equal(used.length, 1, "uses of the item, which make the sound");
    t.equal(t.carried(player, "quality_of_life:brown_spore_ball"), 7, "balls left");
    t.equal(t.entities("quality_of_life:brown_spore_ball").length, 0, "balls that are left in the world");
    const upper = t.count(-4, 1, -4, 4, 1, 4, "minecraft:tall_grass");
    const lower = t.count(-4, 0, -4, 4, 0, 4, "minecraft:tall_grass");
    t.equal(upper, lower, "upper halves of tall grass");
    const counts = [];
    let first;
    let last;
    for (let i = 1; i <= 640; i++) {
        await t.wait(1);
        const n = t.count(-20, -1, -20, 20, 3, 20, SLOWING);
        if (n < 13 && first === undefined) first = i;
        if (!n) { last = i; break; }
        if (i % 20 === 0) counts.push(n);
    }
    t.log("withered from", first, "to", last, counts);
    t.ok(first >= 395 && first < 560, `the first withered after ${first} ticks`);
    t.ok(last > 480 && last <= 612, `the last withered after ${last} ticks`);
    t.equal(t.entities("minecraft:item").filter((e) => e.getComponent("minecraft:item").itemStack.typeId.includes("roots")).length, 0, "items of roots");
}, { ticks: 900 });

test("a second ball renews roots, and another kind replaces them", async (t) => {
    dropBall(t, "warped", 0, 0);
    await t.until(() => t.count(-4, 0, -4, 4, 0, 4, THORNY) === 13, 30, "no roots");
    await t.wait(350);
    dropBall(t, "warped", 0, 0);
    await t.wait(300);
    t.equal(t.count(-4, 0, -4, 4, 0, 4, THORNY), 13, "roots 300 ticks after the second ball");
    dropBall(t, "brown", 0, 0);
    await t.wait(20);
    t.equal(t.count(-4, 0, -4, 4, 0, 4, THORNY), 0, "thorny roots after a brown ball");
    t.equal(t.count(-4, 0, -4, 4, 0, 4, SLOWING), 13, "slowing roots after a brown ball");
}, { ticks: 900 });

test("measure: where roots go", async (t) => {
    const rows = [["minecraft:stone", {}], ["minecraft:smooth_stone_slab", {}], ["minecraft:smooth_stone_slab", { "minecraft:vertical_half": "top" }], ["minecraft:oak_stairs", {}], ["minecraft:oak_stairs", { upside_down_bit: true }], ["minecraft:chest", {}],
        ["minecraft:oak_fence", {}], ["minecraft:glass_pane", {}], ["minecraft:glass", {}], ["minecraft:oak_leaves", {}], ["minecraft:farmland", {}], ["minecraft:soul_sand", {}], ["minecraft:hopper", {}], ["minecraft:crafting_table", {}], ["minecraft:water", {}]];
    for (const [i, [type, states]] of rows.entries()) {
        const x = i % 5 * 8 - 16;
        const z = Math.floor(i / 5) * 8 - 8;
        t.fill(x - 2, 0, z - 2, x + 2, 0, z + 2, "minecraft:stone");
        t.fill(x - 1, 1, z - 1, x + 1, 1, z + 1, type, states);
        if (type === "minecraft:water") t.fill(x - 3, 0, z - 3, x + 3, 1, z + 3, type);
        dropBall(t, "warped", x, z, 4);
    }
    const hits = [];
    world.afterEvents.projectileHitBlock.subscribe((e) => { if (Math.abs(e.location.x - t.origin.x) < 60) hits.push([e.projectile.typeId, e.projectile.isValid, e.getBlockHit().block.typeId, e.getBlockHit().face]); });
    await t.wait(30);
    for (const [i, [type, states]] of rows.entries()) {
        const x = i % 5 * 8 - 16;
        const z = Math.floor(i / 5) * 8 - 8;
        t.log(type, states, "on it", t.count(x - 1, 2, z - 1, x + 1, 2, z + 1, THORNY), "beside", t.count(x - 2, 1, z - 2, x + 2, 1, z + 2, THORNY), "on the ground", t.count(x - 3, 0, z - 3, x + 3, 0, z + 3, THORNY));
    }
    t.log("hits", hits.length, hits.slice(0, 3));
});

test("roots slow everybody down, and nobody jumps over them", async (t) => {
    t.fill(-1, 0, -12, 1, 0, 12, SLOWING);
    const player = t.player(0, 0, -10);
    await t.wait(10);
    player.move(0, 1);
    await t.wait(20);
    let start = player.location;
    await t.wait(40);
    const walked = flat(player.location, start);
    t.log("walked in 40 ticks", r(walked));
    t.ok(walked > 1 && walked < 2.6, `walked ${r(walked)} blocks in 2 seconds, 8.6 are normal`);
    start = player.location;
    let top = 0;
    for (let i = 0; i < 40; i++) {
        if (player.isOnGround) player.jump();
        await t.wait(1);
        top = Math.max(top, player.location.y - start.y);
    }
    const jumped = flat(player.location, start);
    t.log("jumped over in 40 ticks", r(jumped), "height", r(top));
    t.ok(jumped < 3.4, `jumping got ${r(jumped)} blocks far in 2 seconds`);
    t.ok(top < 0.9, `jumped ${r(top)} blocks high`);
    t.equal(t.health(player), 20, "health in slowing roots");
    player.stopMoving();
    player.teleport(t.at(10, 0, 0));
    await t.wait(14);
    t.ok(!player.getEffect("slowness"), "slowness stayed after leaving the roots");
    const ravager = t.spawn("minecraft:ravager", 0, 0, 5);
    await t.wait(10);
    t.ok(ravager.getEffect("slowness"), "slowing roots don't slow a ravager");
});

test("thorny roots hurt a heart per second, but no bosses", async (t) => {
    t.fill(-20, 0, -3, 20, 0, 3, THORNY);
    const player = t.player(0, 0, 0);
    const cow = t.spawn("minecraft:cow", 5, 0, 0);
    const armored = t.spawn("minecraft:husk", -5, 0, 0);
    for (const [slot, item] of [["head", "helmet"], ["chest", "chestplate"], ["legs", "leggings"], ["feet", "boots"]]) armored.runCommand(`replaceitem entity @s slot.armor.${slot} 0 diamond_${item}`);
    const ravager = t.spawn("minecraft:ravager", 12, 0, 0);
    await t.wait(2);
    const start = { player: player.location, cow: cow.location };
    const before = [player, cow, armored, ravager].map((e) => t.health(e));
    await t.wait(41);
    const lost = [player, cow, armored, ravager].map((e, i) => r(before[i] - t.health(e)));
    t.log("lost in 41 ticks: player, cow, armored husk, ravager", lost, "moved", r(flat(player.location, start.player)), r(flat(cow.location, start.cow)));
    t.ok(lost[0] >= 2.5 && lost[0] <= 5, `player lost ${lost[0]}`);
    t.ok(lost[1] >= 2.5 && lost[1] <= 5, `cow lost ${lost[1]}`);
    t.ok(lost[2] < lost[1], `armor does not help: ${lost[2]}`);
    t.equal(lost[3], 0, "ravager lost");
    t.ok(!ravager.getEffect("slowness"), "thorny roots slow a ravager");
    t.ok(flat(player.location, start.player) < 0.1, "thorns push");
});

test("roots break in 4.5 seconds with any tool, and drop nothing", async (t) => {
    const player = t.player(0, 0, -2);
    await t.wait(5);
    for (const tool of [undefined, "minecraft:netherite_axe", "minecraft:shears", "minecraft:diamond_hoe"]) {
        t.set(0, 0, 0, SLOWING);
        if (tool) player.setItem(new ItemStack(tool), 0, true);
        await t.wait(3);
        player.breakBlock(t.at(0, 0, 0));
        const ticks = await t.until(() => t.block(0, 0, 0).isAir, 130, `${tool} does not break roots`);
        t.log(tool ?? "hand", ticks);
        t.near(ticks, 90, 12, `ticks with ${tool ?? "a hand"}`);
    }
    await t.wait(5);
    t.equal(t.entities("minecraft:item").length, 0, "items");
}, { ticks: 700 });

test("roots go with their ground, with water and with lava", async (t) => {
    for (const [x, name] of [[-12, "ground"], [0, "water"], [12, "lava"]]) {
        t.fill(x - 2, 0, -2, x + 2, 0, 2, THORNY);
        if (name === "ground") t.set(x, -1, 0, "minecraft:air");
        else t.set(x, 1, 0, `minecraft:${name}`);
    }
    await t.wait(10);
    t.ok(t.block(-12, 0, 0).isAir, "roots stay without ground");
    t.equal(t.count(-14, 0, -2, -10, 0, 2, THORNY), 24, "the other roots stay");
    await t.wait(60);
    t.log("left in water", t.count(-2, 0, -2, 2, 0, 2, THORNY), "left in lava", t.count(10, 0, -2, 14, 0, 2, THORNY), census(t, 10, 0, -2, 14, 1, 2));
    t.equal(t.count(-2, 0, -2, 2, 0, 2, THORNY), 0, "roots in water");
    await t.wait(150);
    t.log("left in lava later", t.count(10, 0, -2, 14, 0, 2, THORNY));
    t.equal(t.entities("minecraft:item").length, 0, "items");
});

const GROWN = /_log$|_leaves$|^(short_grass|fern|dandelion|poppy|azure_bluet|oxeye_daisy|cornflower|allium|sweet_berry_bush|wheat|carrots|potatoes|beetroot|melon_stem|pumpkin_stem)$/;
for (const ground of ["grass_block", "sand", "stone"]) {
    test(`red balls grow trees and crops on ${ground}`, async (t) => {
        t.fill(-36, -1, -36, 36, -1, 36, `minecraft:${ground}`);
        if (ground === "sand") t.fill(-36, -2, -36, 36, -2, 36, "minecraft:stone");
        for (const x of [-24, 0, 24]) for (const z of [-24, 0, 24]) dropBall(t, "red", x, z);
        await t.wait(80);
        const all = census(t, -38, 0, -38, 38, 32, 38);
        const floor = census(t, -38, -1, -38, 38, -1, 38);
        t.log(all);
        t.log("ground", floor, "items", t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId));
        t.equal(Object.keys(all).filter((type) => !GROWN.test(type)).join(), "", "what else is there");
        const sum = (test) => Object.entries(all).reduce((n, [type, count]) => n + (test.test(type) ? count : 0), 0);
        t.ok(sum(/_log$/) > 40, `${sum(/_log$/)} logs of 18 trees`);
        t.ok(sum(/^(wheat|carrots|potatoes|beetroot|melon_stem|pumpkin_stem)$/) > 50, "crops");
        t.ok((floor.farmland ?? 0) > 50, "farmland");
        t.equal(t.entities("minecraft:item").length, 0, "items that popped off");
    });
}

for (const ground of ["grass_block", "netherrack"]) {
    test(`crimson balls grow plants of the Nether on ${ground}`, async (t) => {
        t.fill(-36, -1, -36, 36, -1, 36, `minecraft:${ground}`);
        for (const x of [-24, 0, 24]) for (const z of [-24, 0, 24]) dropBall(t, "crimson", x, z);
        await t.wait(60);
        const all = census(t, -38, 0, -38, 38, 32, 38);
        t.log(all);
        t.log("ground", census(t, -38, -1, -38, 38, -1, 38), "items", t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId));
        t.equal(Object.keys(all).filter((type) => !/^(crimson_stem|nether_wart_block|shroomlight|weeping_vines|crimson_roots|crimson_fungus|nether_sprouts|warped_roots|warped_fungus|nether_wart|fire|soul_fire)$/.test(type)).join(), "", "what else is there");
        t.ok(all.crimson_stem >= 30, `${all.crimson_stem} stems of 9 fungi`);
        t.ok((all.fire ?? 0) + (all.soul_fire ?? 0) >= 20, "flames");
    });
}
