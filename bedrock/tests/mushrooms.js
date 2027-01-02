import { Difficulty, Direction, EnchantmentType, EquipmentSlot, GameMode, ItemStack, world } from "@minecraft/server";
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
/** Waits until all of the land is there, not only its corners and the middle. */
const wholeLand = (t) => t.until(() => {
    for (let x = -40; x <= 40; x += 8) for (let z = -40; z <= 40; z += 8) if (!t.dimension.isChunkLoaded(t.at(x, 0, z))) return false;
    return true;
}, 200, "some of the land is not loaded");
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

test("mushlings run away from everybody, also in creative mode", async (t) => {
    for (const mode of [GameMode.Survival, GameMode.Creative, GameMode.Spectator]) {
        const player = t.player(0, 0, 0, { mode });
        const mob = t.spawn("quality_of_life:red_mushling", 3, 0, 0);
        await t.wait(80);
        const far = flat(t.relative(mob.location), { x: 0.5, z: 0.5 });
        t.log(mode, "distance", r(far));
        if (mode !== GameMode.Spectator) t.ok(far > 6, `it only got ${r(far)} blocks away from a player in ${mode} mode`);
        // It is there up to ten blocks away, and looks twice a second
        if (mode !== GameMode.Creative || Math.abs(far - 10) > 1.5) t.equal(t.entities("quality_of_life:mushling_scare").length, mode === GameMode.Creative && far < 10 ? 1 : 0, `helpers in ${mode} mode`);
        mob.remove();
        await t.wait(12);
        t.equal(t.entities("quality_of_life:mushling_scare").length, 0, "helpers that stay");
        player.disconnect();
        t.players.pop();
        await t.wait(5);
    }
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

test("a broken mushroom turns into a mushling 1 time in 5", async (t) => {
    const player = t.player(0, 0, -2, { mode: GameMode.Survival });
    t.set(0, -1, 0, "minecraft:mycelium");
    await t.wait(10);
    const kinds = Object.entries(KINDS);
    const made = { brown: 0, red: 0, warped: 0, crimson: 0 };
    const rounds = 500;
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
    t.ok(all >= 70 && all <= 135, `${all} of ${rounds} turned into mushlings`);
    t.equal(items, rounds - all, "the others dropped their item");
}, { ticks: 2400 });

test("mushlings drop spore balls, and sometimes caps and tissue", async (t) => {
    const player = t.player(0, 0, -2);
    const kinds = Object.keys(KINDS);
    const drops = (what) => kinds.map((kind) => t.dropped(`quality_of_life:${kind}_${what}`));
    for (const [i, kind] of kinds.entries()) {
        for (let n = 0; n < 40; n++) t.spawn(`quality_of_life:${kind}_mushling`, n % 5 - 2, 0, 4).kill();
        await t.wait(30);
        t.equal(drops("spore_ball").join(), kinds.map((_, other) => (other <= i ? 40 : 0)).join(), `balls after 40 ${kind} ones`);
    }
    const caps = drops("mushroom_cap").reduce((a, b) => a + b);
    const tissue = t.dropped("quality_of_life:mushroom_tissue");
    t.equal(drops("spores").join(), "0,0,0,0", "spores");
    t.log("of 160: caps", drops("mushroom_cap"), "tissue", tissue);
    t.ok(caps >= 4 && caps <= 35, `${caps} caps`);
    t.ok(tissue >= 4 && tissue <= 35, `${tissue} pieces of tissue`);
    for (const item of t.entities("minecraft:item")) item.remove();
    const sword = new ItemStack("minecraft:netherite_sword");
    sword.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("looting"), level: 3 });
    player.setItem(sword, 0, true);
    for (let i = 0; i < 20; i++) {
        const mob = t.spawn(`quality_of_life:${kinds[i % 4]}_mushling`, 0, 0, 0);
        await t.wait(1);
        player.attackEntity(mob);
        await t.wait(12);
        if (mob.isValid) mob.remove();
    }
    const more = drops("spore_ball").map((n, i) => n + t.carried(player, `quality_of_life:${kinds[i]}_spore_ball`)), all = more.reduce((a, b) => a + b);
    t.log("balls of 20 with Looting III", more);
    t.ok(all > 28 && all <= 80 && more.every((n) => n >= 5 && n <= 20), `${more} balls of 20 mushlings with Looting III`);
}, { ticks: 900 });

test("a mushroom cap goes onto the head", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const kind of Object.keys(KINDS)) {
        player.setItem(new ItemStack(`quality_of_life:${kind}_mushroom_cap`), 0, true);
        await t.wait(3);
        player.useItemInSlot(0);
        await t.wait(3);
        t.equal(player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Head)?.typeId, `quality_of_life:${kind}_mushroom_cap`, "on the head");
        t.wear(player, EquipmentSlot.Head, undefined);
        // the game lets nobody change clothes faster than this
        await t.wait(20);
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

test("roots cover whole blocks, built ones too, but nothing else", async (t) => {
    const rows = [["stone", 9], ["oak_planks", 9], ["glass", 9], ["crafting_table", 9], ["barrel", 9], ["farmland", 9], ["soul_sand", 9], ["grass_path", 9], ["smooth_stone_slab", 9, { "minecraft:vertical_half": "top" }], ["oak_stairs", 9, { upside_down_bit: true }],
        ["smooth_stone_slab", 0], ["oak_stairs", 0], ["chest", 0], ["oak_fence", 0], ["glass_pane", 0], ["iron_bars", 0], ["cobblestone_wall", 0], ["cauldron", 0], ["enchanting_table", 0], ["oak_leaves", 0, { persistent_bit: true }], ["hopper", 0], ["water", 0]];
    for (const [i, [type, , states]] of rows.entries()) {
        const x = i % 6 * 8 - 20;
        const z = Math.floor(i / 6) * 8 - 12;
        t.fill(x - 2, 0, z - 2, x + 2, 0, z + 2, "minecraft:stone");
        t.fill(x - 1, 1, z - 1, x + 1, 1, z + 1, `minecraft:${type}`, states);
        if (type === "water") t.fill(x - 3, 0, z - 3, x + 3, 1, z + 3, "minecraft:water");
        dropBall(t, "warped", x, z, 4);
    }
    await t.wait(30);
    const wrong = [];
    for (const [i, [type, wanted]] of rows.entries()) {
        const x = i % 6 * 8 - 20;
        const z = Math.floor(i / 6) * 8 - 12;
        const top = t.count(x - 1, 2, z - 1, x + 1, 2, z + 1, THORNY);
        if (top !== wanted) wrong.push(`${top} roots on ${type}`);
        t.equal(t.count(x - 3, 0, z - 3, x + 3, 3, z + 3, THORNY), type === "water" ? 0 : top + 4, `all roots around ${type}`);
    }
    t.equal(wrong.join(), "", "roots on other blocks");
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
    for (const { x, name } of [{ x: -12, name: "ground" }, { x: 0, name: "water" }, { x: 12, name: "lava" }]) {
        t.fill(x - 2, 0, -2, x + 2, 0, 2, THORNY);
        if (name === "ground") t.set(x, -1, 0, "minecraft:air");
        else t.set(x, 1, 0, `minecraft:flowing_${name}`);
    }
    await t.wait(10);
    t.ok(t.block(-12, 0, 0).isAir, "roots stay without ground");
    t.equal(t.count(-14, 0, -2, -10, 0, 2, THORNY), 24, "the other roots stay");
    await t.wait(60);
    t.log("left in water", t.count(-2, 0, -2, 2, 0, 2, THORNY), "left in lava", t.count(10, 0, -2, 14, 0, 2, THORNY), census(t, 10, 0, -2, 14, 1, 2));
    t.equal(t.count(-2, 0, -2, 2, 0, 2, THORNY), 0, "roots in water");
    await t.until(() => t.count(10, 0, -2, 14, 0, 2, THORNY) < 15, 200, "roots in lava");
    t.equal(t.entities("minecraft:item").length, 0, "items");
});

const GROWN = /_log$|_leaves$|^(short_grass|fern|dandelion|poppy|azure_bluet|oxeye_daisy|cornflower|allium|sweet_berry_bush|wheat|carrots|potatoes|beetroot|melon_stem|pumpkin_stem)$/;
for (const ground of ["grass_block", "sand", "stone"]) {
    test(`red balls grow trees and crops on ${ground}`, async (t) => {
        await wholeLand(t);
        t.fill(-36, -1, -36, 36, -1, 36, `minecraft:${ground}`);
        if (ground === "sand") t.fill(-36, -2, -36, 36, -2, 36, "minecraft:stone");
        for (const x of [-24, 0, 24]) for (const z of [-24, 0, 24]) dropBall(t, "red", x, z);
        await t.wait(80);
        const all = census(t, -38, 0, -38, 38, 32, 38);
        const floor = census(t, -38, -1, -38, 38, -1, 38);
        t.log(all);
        // A leaf that is too far from the wood withers now and then, as it does on other trees, and can leave something.
        const items = t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack.typeId).filter((type) => !/_sapling$|:stick$|:apple$/.test(type));
        t.log("ground", floor, "items", items);
        t.equal(Object.keys(all).filter((type) => !GROWN.test(type)).join(), "", "what else is there");
        const sum = (test) => Object.entries(all).reduce((n, [type, count]) => n + (test.test(type) ? count : 0), 0);
        t.ok(sum(/_log$/) > 40, `${sum(/_log$/)} logs of 18 trees`);
        t.ok(sum(/^(wheat|carrots|potatoes|beetroot|melon_stem|pumpkin_stem)$/) > 50, "crops");
        t.ok((floor.farmland ?? 0) > 50, "farmland");
        t.equal(items.join(), "", "items that popped off");
    });
}

for (const ground of ["grass_block", "netherrack"]) {
    test(`crimson balls grow plants of the Nether on ${ground}`, async (t) => {
        await wholeLand(t);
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

/** The blocks that somebody is stuck in. */
function stuckIn(t, entity) {
    const { center, extent } = entity.getAABB();
    const found = [];
    for (let x = Math.floor(center.x - extent.x + 0.01); x <= Math.floor(center.x + extent.x - 0.01); x++)
        for (let y = Math.floor(center.y - extent.y + 0.15); y <= Math.floor(center.y + extent.y - 0.01); y++)
            for (let z = Math.floor(center.z - extent.z + 0.01); z <= Math.floor(center.z + extent.z - 0.01); z++) {
                const type = t.dimension.getBlock({ x, y, z }).typeId;
                if (/_log$|_leaves$|_stem$|wart_block|shroomlight|dirt|grass_block|nylium|stone|farmland/.test(type) && !/melon|pumpkin/.test(type)) found.push(type);
            }
    return found;
}

test("nobody gets stuck in what grows", async (t) => {
    t.fill(-20, -1, -8, 20, -1, 8, "minecraft:grass_path");
    const cows = [];
    for (const x of [-12, 12]) for (const [dx, dz] of [[-3, -3], [0, -3], [3, -3], [-3, 0], [3, 0], [-3, 3], [0, 3], [3, 3]]) cows.push(t.spawn("minecraft:cow", x + dx, 0, dz));
    const player = t.player(-12, 0, 2);
    await t.wait(20);
    for (let round = 0; round < 3; round++) {
        dropBall(t, "red", -12, 0, 5);
        dropBall(t, "crimson", 12, 0, 5);
        const seen = new Set();
        for (let i = 0; i < 40; i++) {
            await t.wait(1);
            for (const one of [...cows, player]) if (one.isValid) for (const type of stuckIn(t, one)) seen.add(`${one.typeId} in ${type}`);
        }
        t.log("round", round, [...seen]);
        t.equal([...seen].join(), "", "stuck");
        t.fill(-20, 0, -8, 20, 20, 8, "minecraft:air");
        t.fill(-20, -1, -8, 20, -1, 8, "minecraft:grass_path");
        for (const item of t.entities("minecraft:item")) item.remove();
        await t.wait(5);
    }
});

test("nothing grows through a ceiling", async (t) => {
    t.fill(-20, 5, -8, 20, 5, 8, "minecraft:stone_bricks");
    for (let round = 0; round < 4; round++) { dropBall(t, "red", -12, 0); dropBall(t, "crimson", 12, 0); await t.wait(30); }
    t.equal(t.count(-20, 5, -8, 20, 5, 8, "minecraft:stone_bricks"), 41 * 17, "bricks of the ceiling");
    t.log("below the ceiling", census(t, -20, 0, -8, 20, 4, 8));
    t.equal(Object.keys(census(t, -24, 6, -12, 24, 24, 12)).join(), "", "above the ceiling");
});

test("built floors and suspicious sand are left alone", async (t) => {
    await wholeLand(t);
    const floors = ["oak_planks", "stone_bricks", "barrel", "suspicious_sand"];
    for (const [i, name] of floors.entries()) for (const z of [-12, 12]) {
        const x = i * 18 - 27;
        t.fill(x - 7, -1, z - 7, x + 7, -1, z + 7, `minecraft:${name}`);
        dropBall(t, z < 0 ? "red" : "crimson", x, z);
    }
    await t.wait(40);
    for (const [i, name] of floors.entries()) for (const z of [-12, 12]) {
        const x = i * 18 - 27;
        const found = census(t, x - 7, 0, z - 7, x + 7, 12, z + 7);
        t.log(name, z < 0 ? "red" : "crimson", found);
        // the flames may burn some of the planks
        t.ok(t.count(x - 7, -1, z - 7, x + 7, -1, z + 7, `minecraft:${name}`) >= (z > 0 && name === "oak_planks" ? 200 : 225), `the floor of ${name} has changed`);
        if (z > 0) t.ok(name === "oak_planks" ? found.fire > 0 : found.fire >= 3 && found.fire <= 5, `${found.fire} flames on ${name}`);
        delete found.fire;
        t.equal(Object.keys(found).join(), "", `what grew on ${name}`);
    }
});

test("crops need light, but something grows in the dark too", async (t) => {
    t.fill(-8, 5, -8, 8, 5, 8, "minecraft:stone_bricks");
    for (const z of [-8, 8]) t.fill(-8, 0, z, 8, 4, z, "minecraft:stone_bricks");
    for (const x of [-8, 8]) t.fill(x, 0, -8, x, 4, 8, "minecraft:stone_bricks");
    await t.wait(20);
    dropBall(t, "red", 0, 0);
    await t.wait(40);
    const found = census(t, -7, 0, -7, 7, 4, 7);
    t.log(found, census(t, -7, -1, -7, 7, -1, 7));
    t.ok(!["wheat", "carrots", "potatoes", "beetroot"].some((name) => found[name]), "crops in the dark");
    t.ok(Object.keys(found).some((name) => /stem|grass|fern|poppy|dandelion|bush|daisy|bluet|allium|flower/.test(name)), "nothing grew in the dark");
});

test("plants grow in place of roots", async (t) => {
    dropBall(t, "warped", 0, 0);
    await t.wait(20);
    for (let i = 0; i < 4; i++) { dropBall(t, i % 2 ? "red" : "crimson", 0, 0); await t.wait(30); }
    const left = t.count(-2, 0, -2, 2, 0, 2, THORNY);
    t.log("roots left of 13", left);
    t.ok(left < 13, "roots block everything");
});

test("in adventure mode balls change nothing, in creative mode they last", async (t) => {
    for (const mode of [GameMode.Adventure, GameMode.Creative]) {
        const player = t.player(0, 0, 0, { mode });
        await t.wait(5);
        player.setItem(new ItemStack("quality_of_life:brown_spore_ball", 3), 0, true);
        player.setRotation({ x: 30, y: 0 });
        await t.wait(3);
        player.useItemInSlot(0);
        await t.until(() => t.entities("quality_of_life:brown_spore_ball").length, 10, `no ball in ${mode} mode`);
        await t.until(() => !t.entities("quality_of_life:brown_spore_ball").length, 60, "it flies on");
        await t.wait(5);
        t.equal(t.carried(player, "quality_of_life:brown_spore_ball"), mode === GameMode.Creative ? 3 : 2, `balls left in ${mode} mode`);
        t.equal(t.count(-10, -1, -10, 10, 2, 20, SLOWING), mode === GameMode.Creative ? 13 : 0, `roots in ${mode} mode`);
        player.disconnect();
        t.players.pop();
    }
});

test("balls burst on mobs and don't hurt them", async (t) => {
    const cow = t.spawn("minecraft:iron_golem", 0, 0, 0);
    stay(cow);
    await t.wait(5);
    const before = t.health(cow);
    dropBall(t, "brown", 0, 0, 5);
    await t.wait(20);
    t.equal(t.count(-4, 0, -4, 4, 0, 4, SLOWING), 13, "roots below it");
    t.equal(t.health(cow), before, "its health");
});

test("dispensers shoot balls and put caps on heads", async (t) => {
    t.set(0, 0, 0, "minecraft:dispenser", { facing_direction: 3 });
    t.block(0, 0, 0).getComponent("minecraft:inventory").container.setItem(0, new ItemStack("quality_of_life:brown_spore_ball", 2));
    t.set(1, 0, 0, "minecraft:redstone_block");
    await t.wait(40);
    t.ok(t.count(-10, 0, -10, 10, 0, 20, SLOWING) > 5, "no roots from a dispenser");
    const player = t.player(10, 0, 1);
    t.set(10, 0, 0, "minecraft:dispenser", { facing_direction: 3 });
    t.block(10, 0, 0).getComponent("minecraft:inventory").container.setItem(0, new ItemStack("quality_of_life:brown_mushroom_cap"));
    await t.wait(15);
    player.teleport(t.at(10.5, 0, 1.5));
    await t.wait(3);
    const where = short(t.relative(player.location));
    t.set(11, 0, 0, "minecraft:redstone_block");
    await t.wait(20);
    t.log("player", where, short(t.relative(player.location)), "caps on the ground", t.dropped("quality_of_life:brown_mushroom_cap"), "carried", t.carried(player, "quality_of_life:brown_mushroom_cap"),
        "in the dispenser", t.block(10, 0, 0).getComponent("minecraft:inventory").container.getItem(0)?.typeId);
    t.equal(player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Head)?.typeId, "quality_of_life:brown_mushroom_cap", "on the head of somebody in front of a dispenser");
});

test("a bucket of water washes roots away", async (t) => {
    t.fill(-2, 0, -2, 2, 0, 2, SLOWING);
    const player = t.player(0, 0, -4);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:water_bucket"), 0, true);
    t.set(3, 0, 0, "minecraft:stone");
    player.useItemInSlotOnBlock(0, t.at(3, 0, 0), Direction.Up);
    await t.wait(60);
    t.log("roots left", t.count(-2, 0, -2, 2, 0, 2, SLOWING), "water on top", t.block(3, 1, 0).typeId);
    t.ok(t.count(-2, 0, -2, 2, 0, 2, SLOWING) < 8, "water leaves the roots");
    t.equal(t.entities("minecraft:item").length, 0, "items");
});

test("each old spore turns into a ball, and the old recipes are gone", async (t) => {
    const player = t.player(0, 0, 6);
    await t.wait(5);
    const beside = { brown: "apple", red: "apple", warped: "copper_ingot", crimson: "gunpowder" };
    /** Puts things into a crafter and lets it work. */
    const craft = async (x, items) => {
        const at = t.at(x, 0, 0);
        t.set(x, 0, 0, "minecraft:crafter", { orientation: "north_up" });
        await t.wait(2);
        items.forEach((item, slot) => t.equal(t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${slot} ${item} 1`).successCount, 1, `${item} in the crafter`));
        await t.wait(2);
        t.set(x, 1, 0, "minecraft:redstone_block");
    };
    for (const [i, [kind, item]] of Object.entries(beside).entries()) {
        const balls = () => t.dropped(`quality_of_life:${kind}_spore_ball`);
        await craft(i * 8 - 14, [`quality_of_life:${kind}_spores`]);
        await t.until(() => balls() === 1, 60, `no ball out of a ${kind} spore`);
        await craft(i * 8 - 10, [`quality_of_life:${kind}_spores`, item]);
        await t.wait(30);
        t.equal(balls(), 1, `${kind} balls after ${item} beside a spore too`);
    }
    const knows = (recipe) => { try { return player.runCommand(`recipe take @s quality_of_life:${recipe}`).successCount === 1; } catch { return false; } };
    for (const [kind, item] of Object.entries(beside)) {
        const recipes = [`${kind}_spore_ball`, `${kind}_spore_ball_from_spores`];
        player.setItem(new ItemStack(`minecraft:${item}`), 0);
        await t.wait(10);
        t.equal(recipes.map(knows).join(), "false,false", `recipes of the ${kind} ball in the book of somebody with ${item}`);
        player.setItem(new ItemStack(`quality_of_life:${kind}_spores`), 0);
        await t.wait(10);
        t.equal(recipes.map(knows).join(), "false,true", `recipes of the ${kind} ball in the book of somebody with spores`);
    }
});

test("small mushlings follow a big one", async (t) => {
    const big = t.spawn("quality_of_life:brown_mushling", 0, 0, 0);
    stay(big);
    const small = t.spawn("quality_of_life:brown_mushling", 7, 0, 0);
    small.triggerEvent("minecraft:entity_born");
    await t.wait(5);
    const way = [];
    for (let i = 0; i < 10; i++) { way.push(r(flat(big.location, small.location))); await t.wait(20); }
    t.log("distance", way);
    t.ok(way[9] < 4, `it is ${way[9]} blocks away`);
});

test("leaves and hats wait until nobody is in their way", async (t) => {
    // somebody on a pole next to where the ball lands
    const poles = [[2, 1], [-2, -1], [1, -2], [-1, 2]];
    let waited = 0;
    let came = 0;
    for (let round = 0; round < 6; round++) {
        const golems = poles.map(([x, z]) => {
            t.fill(x, 0, z, x, 2, z, "minecraft:stone_bricks");
            const one = t.spawn("minecraft:villager_v2", x, 3, z);
            stay(one);
            return one;
        });
        await t.wait(10);
        dropBall(t, "red", 0, 0, 3);
        dropBall(t, "crimson", 0, 0, 5);
        await t.wait(40);
        const free = [];
        for (const one of golems) {
            t.equal(stuckIn(t, one).join(), "", "stuck");
            const { x, y, z } = t.relative(one.location);
            for (const up of [0, 1]) free.push([Math.floor(x), Math.floor(y + 0.01) + up, Math.floor(z)]);
            one.remove();
        }
        const before = free.filter(([x, y, z]) => t.block(x, y, z).isAir);
        await t.wait(15);
        const now = before.filter(([x, y, z]) => !t.block(x, y, z).isAir);
        waited += before.length;
        came += now.length;
        for (const y of [0, 12, 24]) t.fill(-24, y, -24, 24, y + 11, 24, "minecraft:air");
        t.fill(-24, -1, -24, 24, -1, 24, "minecraft:grass_block");
        for (const item of t.entities("minecraft:item")) item.remove();
    }
    t.log("free places", waited, "filled after they left", came);
    t.ok(came > 0, "nothing grew where they had been");
});

test("balls work in the Nether", async (t) => {
    t.fill(-12, -1, -12, 12, -1, 12, "minecraft:netherrack");
    t.fill(-12, 0, -12, 12, 24, 12, "minecraft:air");
    dropBall(t, "crimson", -6, 0);
    dropBall(t, "warped", 7, 0);
    await t.wait(30);
    t.equal(t.count(4, 0, -3, 10, 0, 3, THORNY), 13, "thorny roots");
    const found = census(t, -12, 0, -6, 2, 24, 6);
    t.log(found);
    t.ok(found.crimson_stem && found.crimson_roots, "nothing grew");
}, { dimension: "nether" });

test("how long the server thinks about a ball", async (t) => {
    for (const kind of ["brown", "red", "red", "red", "crimson", "crimson"]) {
        dropBall(t, kind, 0, 0);
        let last = Date.now();
        let longest = 0;
        for (let i = 0; i < 40; i++) {
            await t.wait(1);
            longest = Math.max(longest, Date.now() - last);
            last = Date.now();
        }
        t.log(kind, "longest tick", longest, "ms");
        t.ok(longest < 250, `the server stands still for ${longest} ms`);
    }
}, { alone: true });

test("mushlings run away on peaceful difficulty too", async (t) => {
    const before = world.getDifficulty();
    world.setDifficulty(Difficulty.Peaceful);
    t.cleanup.push(() => world.setDifficulty(before));
    t.player(0, 0, 0);
    const mob = t.spawn("quality_of_life:warped_mushling", 3, 0, 0);
    await t.wait(80);
    t.ok(flat(t.relative(mob.location), { x: 0.5, z: 0.5 }) > 6, "it stays");
}, { alone: true });
