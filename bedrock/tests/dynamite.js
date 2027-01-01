import { Direction, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const BLOCKS = ["mining_tnt", "fire_tnt", "soul_fire_tnt", "smoke_tnt", "nausea_tnt"];
const STICKS = ["dynamite", "mining_dynamite", "fire_dynamite", "soul_fire_dynamite", "smoke_dynamite", "nausea_dynamite"];

/** A block of stone in the ground to blow holes into, with its top at y = -1. */
const stone = (t, type = "minecraft:stone") => {
    t.fill(-8, -4, -8, 8, 7, 8, "minecraft:air");
    t.fill(-8, -4, -8, 8, -1, 8, type);
};
const holes = (t, type = "minecraft:stone") => 17 * 17 * 4 - t.count(-8, -4, -8, 8, -1, 8, type);

/** Lets something fall down that was thrown by nobody. */
function throwDown(t, type, x = 0.5, y = 2, z = 0.5) {
    const entity = t.dimension.spawnEntity(Q + type, t.at(x, y, z));
    entity.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    return entity;
}
/** Uses what somebody holds on a block, as with one tap. */
async function use(t, player, x, y, z, face = Direction.Up) {
    // Every now and then a simulated player does nothing at first
    for (let i = 0; i < 6 && !player.useItemInSlotOnBlock(0, t.at(x, y, z), face); i++) await t.wait(4);
    await t.wait(2);
    player.stopInteracting();
    await t.wait(3);
}
/** How worn out the tool in somebody's hand is. */
const wear = (t, player) => {
    const stack = t.held(player);
    return stack?.getComponent("minecraft:durability").damage;
};
const primed = (t, type) => t.entities(`${Q}primed_${type}`);
const clouds = (t) => t.entities(`${Q}gas_cloud`).map((entity) => JSON.parse(entity.nameTag || "{}"));
const average = (list) => list.reduce((sum, n) => sum + n, 0) / list.length;

test("throwing dynamite", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack(`${Q}dynamite`, 5), 0, true);
    player.lookAtLocation(t.at(0.5, 1.62, 30));
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(1);
    const [stick] = t.entities(`${Q}dynamite`);
    t.ok(stick, "nothing was thrown");
    t.equal(t.held(player).amount, 4, "left");
    player.useItemInSlot(0);
    await t.wait(1);
    t.equal(t.held(player).amount, 4, "left after throwing again at once");
    const path = [];
    let last;
    for (let i = 0; i < 60 && stick.isValid; i++) {
        last = t.relative(stick.location);
        path.push([last.x.toFixed(2), last.y.toFixed(2), last.z.toFixed(2)].join(" "));
        await t.wait(1);
    }
    t.log("path", path.slice(0, 4), "...", path.slice(-2), path.length, "ticks");
    t.ok(!stick.isValid, "it never landed");
    await t.wait(2);
    t.ok(t.count(-10, -1, 0, 10, -1, 40, "minecraft:grass_block") < 21 * 41, "no hole");
    t.ok(t.dropped("minecraft:dirt") > 0, "nothing dropped");
    t.ok(last.z > 7 && last.z < 25, `flew ${last.z} blocks`);
    await t.wait(10);
    player.useItemInSlot(0);
    await t.wait(1);
    t.equal(t.held(player).amount, 3, "left after the cooldown");
});

test("where dynamite must not be thrown", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Adventure });
    await t.wait(10);
    for (const type of STICKS) {
        player.setItem(new ItemStack(Q + type, 2), 0, true);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(12);
        t.equal(t.held(player).amount, 2, `${type} in adventure mode`);
    }
    player.setItem(new ItemStack(`${Q}smoke_bomb`, 2), 0, true);
    await t.wait(2);
    player.lookAtLocation(t.at(0.5, 0, 6));
    await t.wait(2);
    player.useItemInSlot(0);
    await t.until(() => clouds(t).length > 0, 60, "a bomb in adventure mode");
    t.equal(t.held(player).amount, 1, "bombs left");
}, { ticks: 900 });

/** How many blocks break on average. */
async function strength(t, type, ground, rounds = 5) {
    const broken = [];
    for (let i = 0; i < rounds; i++) {
        stone(t, ground);
        await t.wait(1);
        throwDown(t, type);
        await t.until(() => t.entities(Q + type).length === 0, 40, "landing");
        await t.wait(2);
        broken.push(holes(t, ground));
    }
    return average(broken);
}

test("how much sticks break", async (t) => {
    const usual = await strength(t, "dynamite", "minecraft:stone", 8);
    const mining = await strength(t, "mining_dynamite", "minecraft:stone", 8);
    const dirt = await strength(t, "dynamite", "minecraft:dirt");
    const obsidian = await strength(t, "mining_dynamite", "minecraft:obsidian", 2);
    t.log("stone", usual, "mining", mining, "dirt", dirt, "obsidian", obsidian);
    t.ok(usual > 1 && usual < 12, `a stick breaks ${usual} stone`);
    t.ok(mining > usual * 1.6, `a mining stick breaks ${mining} instead of ${usual}`);
    t.equal(obsidian, 0, "obsidian");
}, { ticks: 1500 });

test("what sticks do to others", async (t) => {
    const player = t.player(0, 0, 10);
    const lost = [];
    for (let i = 0; i < 6; i++) {
        t.fill(-4, -3, -4, 4, -1, 4, "minecraft:stone");
        const husk = t.spawn("minecraft:husk", 0, 0, 0);
        husk.addEffect("slowness", 2000, { amplifier: 10 });
        await t.wait(5);
        const before = t.health(husk);
        const stick = t.dimension.spawnEntity(`${Q}dynamite`, t.at(0.5, 1, 3.5));
        stick.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.1, z: -1.2 });
        await t.until(() => !stick.isValid, 40, "landing");
        await t.wait(2);
        lost.push(husk.isValid ? before - t.health(husk) : before);
        if (husk.isValid) husk.remove();
    }
    t.log("direct hits", lost);
    t.ok(average(lost) > 3 && average(lost) < 19, `a direct hit takes ${average(lost)}`);
    // The one who throws it at the own feet is hurt too
    player.setItem(new ItemStack(`${Q}dynamite`, 2), 0, true);
    player.lookAtLocation(t.at(0.5, -1, 11));
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(20);
    t.log("own feet", t.health(player));
    t.ok(t.health(player) < 20, "the thrower was not hurt");
    // Items stay whole
    const item = t.dimension.spawnItem(new ItemStack("minecraft:diamond", 3), t.at(0.5, 0, -9.5));
    await t.wait(15);
    throwDown(t, "dynamite", 0.5, 2, -9.5);
    await t.wait(30);
    t.ok(item.isValid && t.dropped("minecraft:diamond") === 3, "the diamonds are gone");
    t.ok(Math.abs(t.relative(item.location).y) < 4, `the diamonds are at ${JSON.stringify(t.relative(item.location))}`);
}, { ticks: 900 });

test("sticks under water", async (t) => {
    t.fill(-6, -4, -6, 6, -1, 6, "minecraft:stone");
    t.fill(-5, 0, -5, 5, 3, 5, "minecraft:water");
    for (const type of ["dynamite", "mining_dynamite", "fire_dynamite", "smoke_dynamite"]) {
        throwDown(t, type, 0.5, 3, 0.5);
        await t.until(() => t.entities(Q + type).length === 0, 200, `landing of ${type}`);
        await t.wait(3);
    }
    t.equal(t.count(-6, -4, -6, 6, -1, 6, "minecraft:stone"), 13 * 13 * 4, "stone left");
    t.equal(clouds(t).length, 0, "clouds in water");
    t.equal(t.count(-10, 0, -10, 10, 4, 10, "minecraft:fire"), 0, "fire in water");
}, { ticks: 1000 });

test("sticks against slabs and through ladders", async (t) => {
    // A slab is half as high as a block, and the explosion must not be swallowed by it
    const broken = [];
    for (let i = 0; i < 5; i++) {
        stone(t);
        t.fill(-3, 0, -3, 3, 0, 3, "minecraft:smooth_stone_slab");
        await t.wait(1);
        throwDown(t, "dynamite");
        await t.until(() => t.entities(`${Q}dynamite`).length === 0, 40, "landing");
        await t.wait(2);
        broken.push(49 - t.count(-3, 0, -3, 3, 0, 3, "minecraft:smooth_stone_slab"));
    }
    t.log("slabs", broken);
    t.ok(average(broken) >= 1, `only ${broken} slabs broke`);
});

test("fire sticks", async (t) => {
    for (const [type, fire] of [["fire_dynamite", "minecraft:fire"], ["soul_fire_dynamite", `${Q}fading_soul_fire`]]) {
        t.fill(-8, 0, -8, 8, 3, 8, "minecraft:air");
        t.fill(-8, -4, -8, 8, -1, 8, "minecraft:stone");
        await t.wait(1);
        throwDown(t, type);
        await t.until(() => t.entities(Q + type).length === 0, 40, "landing");
        await t.wait(3);
        const flames = t.count(-8, -4, -8, 8, 3, 8, fire);
        t.log(type, "flames", flames);
        t.ok(flames >= 2 && flames < 25, `${flames} flames of ${type}`);
    }
    // It goes out by itself
    await t.wait(290);
    t.ok(t.count(-8, -4, -8, 8, 3, 8, `${Q}fading_soul_fire`) >= 2, "it went out too early");
    await t.until(() => t.count(-8, -4, -8, 8, 3, 8, `${Q}fading_soul_fire`) === 0, 230, "the soul fire goes out");
}, { ticks: 1000 });

test("soul fire that fades", async (t) => {
    t.player(0, 0, 8);
    await t.wait(5);
    t.fill(-2, -1, -2, 2, -1, 2, "minecraft:stone");
    t.set(0, 0, 0, `${Q}fading_soul_fire`);
    const cow = t.spawn("minecraft:cow", 0, 0, 0);
    cow.addEffect("slowness", 400, { amplifier: 10 });
    const before = t.health(cow);
    await t.wait(12);
    const first = before - t.health(cow);
    await t.wait(20);
    t.log("cow lost", first, before - t.health(cow), "burns", cow.hasComponent("minecraft:onfire"));
    t.ok(before - t.health(cow) >= 2, "it does not hurt");
    t.ok(cow.hasComponent("minecraft:onfire"), "it sets nobody on fire");
    cow.remove();
    t.set(0, -1, 0, "minecraft:air");
    await t.wait(3);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:air", "fire over a hole");
    t.set(1, 0, 1, `${Q}fading_soul_fire`);
    const drop = (type) => t.dimension.spawnItem(new ItemStack(type), t.at(1.5, 0.2, 1.5)).clearVelocity();
    const burns = ["minecraft:stick", "minecraft:diamond", `${Q}spore_heart`];
    const stays = ["minecraft:netherite_ingot", "minecraft:netherite_sword", "minecraft:ancient_debris", `${Q}thors_hammer`, `${Q}thors_hammer_charged`, `${Q}thors_hammer_broken`, `${Q}spore_chestplate`, `${Q}fireproof_netherite_ingot`, `${Q}aether_netherite_chestplate`];
    for (const type of [...burns, ...stays]) drop(type);
    await t.wait(25);
    for (const type of burns) t.equal(t.dropped(type), 0, `${type} in the fire`);
    for (const type of stays) t.equal(t.dropped(type), 1, `${type} in the fire`);
});

test("mining TNT", async (t) => {
    const drops = [];
    const round = async (type, ground, rounds) => {
        const broken = [];
        for (let i = 0; i < rounds; i++) {
            stone(t, ground);
            await t.wait(1);
            const tnt = t.dimension.spawnEntity(type, t.at(0.5, 0, 0.5));
            if (type !== "minecraft:tnt") t.ok(tnt.getProperty(`${Q}fuse`) !== undefined, "no fuse");
            await t.until(() => !tnt.isValid, 100, `explosion of ${type}`);
            await t.wait(3);
            broken.push(holes(t, ground));
            drops.push(t.entities("minecraft:item").reduce((sum, item) => sum + item.getComponent("minecraft:item").itemStack.amount, 0));
            for (const item of t.entities("minecraft:item")) item.remove();
        }
        return average(broken);
    };
    const result = {};
    for (const [ground, rounds] of [["stone", 3], ["deepslate", 2], ["stone_bricks", 3], ["oak_planks", 2], ["obsidian", 1], ["diamond_ore", 1]]) {
        result[ground] = [await round("minecraft:tnt", `minecraft:${ground}`, rounds), await round(`${Q}primed_mining_tnt`, `minecraft:${ground}`, rounds)];
        t.log(ground, result[ground], "drops", drops.splice(0));
    }
    const factor = result.stone[1] / result.stone[0];
    t.ok(factor > 2 && factor < 5, `mining TNT breaks ${factor} times as much stone`);
    t.ok(result.deepslate[1] / result.deepslate[0] > 2, "deepslate");
    t.near(result.stone_bricks[1] / result.stone_bricks[0], 1, 0.4, "stone bricks");
    t.near(result.oak_planks[1] / result.oak_planks[0], 1, 0.4, "planks");
    t.equal(result.obsidian[1], 0, "obsidian");
    t.equal(result.diamond_ore[1], 0, "ores");
}, { ticks: 5000 });

test("mining TNT leaves ores", async (t) => {
    stone(t);
    const ores = ["iron_ore", "deepslate_diamond_ore", "nether_gold_ore", "quartz_ore", "ancient_debris", "amethyst_block", "raw_gold_block", "gilded_blackstone", "copper_ore"];
    ores.forEach((ore, i) => t.set((i % 3) - 1, -2, Math.floor(i / 3) - 1, `minecraft:${ore}`));
    const item = t.dimension.spawnItem(new ItemStack("minecraft:diamond", 2), t.at(2.5, 0, 0.5));
    t.set(0, 0, 0, `${Q}mining_tnt`);
    const player = t.player(0, 0, 6);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:flint_and_steel"), 0, true);
    await t.wait(2);
    await use(t, player, 0, 0, 0);
    await t.wait(2);
    t.equal(t.block(0, 0, 0).typeId, "minecraft:air", "the block of TNT");
    t.equal(primed(t, "mining_tnt").length, 1, "lit TNT");
    t.equal(wear(t, player), 1, "wear of flint and steel");
    await t.until(() => primed(t, "mining_tnt").length === 0, 100, "explosion");
    await t.wait(3);
    for (const [i, ore] of ores.entries()) t.equal(t.block((i % 3) - 1, -2, Math.floor(i / 3) - 1).typeId, `minecraft:${ore}`, "ore");
    t.ok(t.dropped("minecraft:cobblestone") > 20, `${t.dropped("minecraft:cobblestone")} cobblestone`);
    t.ok(item.isValid, "the diamonds are gone");
    t.log("player", t.health(player), "holes", holes(t));
});

test("what lights TNT", async (t) => {
    const player = t.player(0, 0, 12);
    await t.wait(10);
    const expectLit = async (type, how) => {
        await t.until(() => primed(t, type).length === 1, 60, `${type} lit by ${how}`);
        t.equal(t.block(0, 0, 0).typeId, "minecraft:air", "the block");
        for (const entity of primed(t, type)) entity.remove();
        t.fill(-3, 0, -3, 3, 3, 3, "minecraft:air");
        await t.wait(2);
    };
    for (const type of BLOCKS) {
        t.set(0, 0, 0, Q + type);
        player.setItem(new ItemStack("minecraft:flint_and_steel"), 0, true);
        await t.wait(3);
        await use(t, player, 0, 0, 0);
        await expectLit(type, "flint and steel");
    }
    t.set(0, 0, 0, `${Q}fire_tnt`);
    player.setItem(new ItemStack("minecraft:fire_charge", 2), 0, true);
    await t.wait(3);
    await use(t, player, 0, 0, 0);
    await expectLit("fire_tnt", "a fire charge");
    t.equal(t.held(player)?.amount, 1, "fire charges left");

    t.set(0, 0, 0, `${Q}fire_tnt`);
    await t.wait(2);
    t.set(1, 0, 0, "minecraft:redstone_block");
    await expectLit("fire_tnt", "a block of redstone");
    t.set(1, 0, 0, "minecraft:redstone_block");
    await t.wait(2);
    t.set(0, 0, 0, `${Q}smoke_tnt`);
    await expectLit("smoke_tnt", "redstone that was there before");
    t.set(0, 0, 0, `${Q}smoke_tnt`);
    t.set(1, 0, 0, "minecraft:redstone_wire");
    t.set(2, 0, 0, "minecraft:redstone_wire");
    await t.wait(2);
    t.set(3, 0, 0, "minecraft:lever", { lever_direction: "up_north_south", open_bit: true });
    await t.wait(4);
    if (primed(t, "smoke_tnt").length === 0) t.log("the lever did nothing, now a block");
    t.set(3, 0, 0, "minecraft:redstone_block");
    await expectLit("smoke_tnt", "redstone wire");

    t.set(0, 0, 0, `${Q}fire_tnt`);
    await t.wait(1);
    t.dimension.createExplosion(t.at(2.5, 0.5, 0.5), 2, { breaksBlocks: true });
    await t.until(() => primed(t, "fire_tnt").length === 1, 10, "lit by an explosion");
    const fuse = primed(t, "fire_tnt")[0].getProperty(`${Q}fuse`);
    t.ok(fuse >= 10 && fuse < 30, `a fuse of ${fuse}`);
    t.equal(t.dropped(`${Q}fire_tnt`), 0, "dropped TNT");
    await expectLit("fire_tnt", "an explosion");
    // And the other way round
    t.fill(-4, 0, -4, 4, 0, 4, "minecraft:air");
    t.set(2, 0, 0, "minecraft:tnt");
    t.dimension.spawnEntity(`${Q}primed_mining_tnt`, t.at(0.5, 0, 0.5));
    await t.until(() => t.entities("minecraft:tnt").length === 1, 100, "normal TNT lit by our explosion");
    t.entities("minecraft:tnt")[0].remove();
    t.fill(-6, -3, -6, 6, -1, 6, "minecraft:stone");

    t.set(0, 0, 0, `${Q}mining_tnt`);
    const shoot = (burning) => {
        const arrow = t.dimension.spawnEntity("minecraft:arrow", t.at(0.5, 0.5, 5.5));
        if (burning) arrow.setOnFire(20, true);
        arrow.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.1, z: -2 });
        return arrow;
    };
    shoot(false);
    await t.wait(15);
    t.equal(primed(t, "mining_tnt").length, 0, "lit by a normal arrow");
    shoot(true);
    await expectLit("mining_tnt", "a burning arrow");
}, { ticks: 1500 });

test("TNT hears redstone while land with redstone on it is unloaded", async (t) => {
    // If that happens just when a block is placed, the game never tells this block about redstone again. TNT has to look for itself
    const all = [], ways = ["a block", "a lever behind a stone", "dust", "a short signal"];
    for (let x = -30; x <= 30; x += 5) for (let z = -32; z <= 30; z += 5) all.push([x, z]);
    const kindOf = (i) => (i % 5 === 4 ? "minecraft:tnt" : Q + BLOCKS[i % 5]), way = (i) => ways[Math.floor(i / 5) % 4];
    all.forEach(([x, z], i) => {
        if (way(i) === ways[1]) t.set(x, 0, z + 1, "minecraft:stone");
        if (way(i) === ways[2]) t.set(x, 0, z + 1, "minecraft:redstone_wire");
    });
    // Whether the game forgets blocks at all meanwhile
    const control = [];
    for (let x = -32; x <= 32; x += 4) control.push([x, 34], [x, 38]);
    let forgotten = 0;
    let over = false, unloaded = 0;
    const unload = async (lane) => {
        for (let n = 0; !over; n++) {
            const x = 60000 + lane * 20000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 tnt${lane}_${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            for (let dx = -16; dx <= 16; dx += 4) {
                for (let dz = -16; dz <= 16 && t.dimension.isChunkLoaded(at(dx, dz)); dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                }
            }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove tnt${lane}_${n}`);
            unloaded++;
            await t.wait(1 + n % 5);
        }
    };
    const lanes = [unload(0), unload(1), unload(2)], missed = {}, late = {};
    let early = 0, longest = 0;
    const clear = () => { for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 60, excludeTypes: ["minecraft:player"] })) entity.remove(); };
    try {
        for (let round = 0; round < 40; round++) {
            all.forEach(([x, z], i) => t.set(x, 0, z, kindOf(i)));
            for (const [x, z] of control) { t.set(x, 0, z, `${Q}resistor`); t.set(x, 0, z + 1, "minecraft:air"); }
            await t.wait(3 + round % 9);
            early += all.filter(([x, z], i) => t.block(x, 0, z).typeId !== kindOf(i)).length;
            const signal = (on) => all.forEach(([x, z], i) => {
                if (way(i) === ways[1]) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
                else t.set(x, 0, z + (way(i) === ways[2] ? 2 : 1), on ? "minecraft:redstone_block" : "minecraft:air");
            });
            signal(true);
            const left = () => all.filter(([x, z], i) => t.block(x, 0, z).typeId === kindOf(i)), start = system.currentTick;
            for (const [x, z] of control) t.set(x, 0, z + 1, "minecraft:redstone_block");
            await t.wait(2 + round % 3);
            all.forEach(([x, z], i) => { if (way(i) === ways[3]) t.set(x, 0, z + 1, "minecraft:air"); });
            await t.wait(6);
            forgotten += control.filter(([x, z]) => !t.block(x, 0, z).getRedstonePower()).length;
            for (const at of left()) {
                const name = `${kindOf(all.indexOf(at)) === "minecraft:tnt" ? "that of the game" : "ours"} beside ${way(all.indexOf(at))}`;
                late[name] = (late[name] ?? 0) + 1;
            }
            while (left().length && system.currentTick - start < 60) await t.wait(1);
            longest = Math.max(longest, system.currentTick - start);
            for (const at of left()) {
                const name = `${kindOf(all.indexOf(at)) === "minecraft:tnt" ? "that of the game" : "ours"} beside ${way(all.indexOf(at))}`;
                missed[name] = (missed[name] ?? 0) + 1;
            }
            signal(false);
            all.forEach(([x, z]) => t.set(x, 0, z, "minecraft:air"));
            clear();
            await t.wait(2);
        }
    } finally {
        over = true;
        await Promise.all(lanes);
    }
    t.log("of", all.length * 40, "signals, while land was unloaded", unloaded, "times, late:", late, "never:", missed, "lit without one:", early, "the longest took", longest, "resistors without power:", forgotten, "of", control.length * 40);
    t.equal(early, 0, "lit without a signal");
    t.equal(Object.keys(missed).filter((name) => name.startsWith("ours")).join(), "", "what never heard its signal");
}, { ticks: 5000, alone: true });

test("fire next to TNT", async (t) => {
    t.fill(-3, -1, -3, 3, -1, 3, "minecraft:netherrack");
    // Soul fire does not spread
    t.set(20, -1, 0, "minecraft:soul_sand");
    t.set(20, 0, 0, "minecraft:soul_fire");
    t.set(21, 0, 0, `${Q}smoke_tnt`);
    t.set(22, 0, 0, `${Q}fading_soul_fire`);
    for (let round = 0; round < 3; round++) {
        t.set(0, 0, 0, `${Q}smoke_tnt`);
        for (const [x, z] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) t.set(x, 0, z, "minecraft:fire");
        const ticks = await t.until(() => t.block(0, 0, 0).typeId !== `${Q}smoke_tnt`, 900, "fire reaches the TNT");
        await t.wait(4);
        t.log("burned after", ticks, "now", t.block(0, 0, 0).typeId, "lit", primed(t, "smoke_tnt").length);
        t.equal(primed(t, "smoke_tnt").length, 1, "lit by fire");
        primed(t, "smoke_tnt")[0].remove();
    }
    await t.wait(150);
    t.equal(t.block(20, 0, 0).typeId, "minecraft:soul_fire", "soul fire");
    t.equal(t.block(21, 0, 0).typeId, `${Q}smoke_tnt`, "TNT beside soul fire");
}, { ticks: 3000 });

test("fire does not spread", async (t) => {
    world.gameRules.doFireTick = false;
    t.cleanup.push(() => { world.gameRules.doFireTick = true; });
    t.fill(-3, -1, -3, 3, -1, 3, "minecraft:netherrack");
    t.set(0, 0, 0, `${Q}smoke_tnt`);
    for (const [x, z] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) t.set(x, 0, z, "minecraft:fire");
    await t.wait(200);
    t.equal(t.block(0, 0, 0).typeId, `${Q}smoke_tnt`, "TNT if fire does not spread");
    world.gameRules.doFireTick = true;
    await t.until(() => primed(t, "smoke_tnt").length === 1, 600, "TNT once fire spreads");
}, { alone: true, ticks: 1200 });

test("TNT in adventure mode", async (t) => {
    const player = t.player(0, 0, 3, { mode: GameMode.Adventure });
    await t.wait(10);
    t.set(0, 0, 0, `${Q}fire_tnt`);
    t.set(2, 0, 0, `${Q}gunpowder_fuse`);
    player.setItem(new ItemStack("minecraft:flint_and_steel"), 0, true);
    await t.wait(2);
    await use(t, player, 0, 0, 0);
    await t.wait(3);
    await use(t, player, 2, 0, 0);
    await t.wait(3);
    t.equal(t.block(0, 0, 0).typeId, `${Q}fire_tnt`, "TNT");
    t.equal(t.block(2, 0, 0).permutation.getState(`${Q}burning`), 0, "gunpowder");
    player.setItem(new ItemStack("minecraft:gunpowder", 2), 0, true);
    await t.wait(2);
    await use(t, player, 4, -1, 0);
    await t.wait(3);
    t.equal(t.block(4, 0, 0).typeId, "minecraft:air", "poured gunpowder");
});

test("all TNT goes off", async (t) => {
    const ends = [];
    for (const type of BLOCKS) {
        stone(t);
        for (const item of t.entities("minecraft:item")) item.remove();
        await t.wait(1);
        const tnt = t.dimension.spawnEntity(`${Q}primed_${type}`, t.at(0.5, 0, 0.5));
        const start = system.currentTick;
        await t.until(() => !tnt.isValid, 100, `explosion of ${type}`);
        const ticks = system.currentTick - start;
        await t.wait(3);
        const fire = t.count(-10, -3, -10, 10, 4, 10, "minecraft:fire");
        const soul = t.count(-10, -3, -10, 10, 4, 10, `${Q}fading_soul_fire`);
        ends.push([type, ticks, holes(t), fire, soul, clouds(t), t.dropped("minecraft:cobblestone")]);
        t.near(ticks, 80, 3, `ticks until ${type} goes off`);
        t.ok(holes(t) >= 6, `${type} made no hole`);
        // Fire burns some of it
        if (!type.includes("fire")) t.ok(t.dropped("minecraft:cobblestone") >= holes(t) * 0.9, `${type} dropped ${t.dropped("minecraft:cobblestone")} of ${holes(t)}`);
        if (type === "fire_tnt") t.ok(fire >= 6 && fire < 60, `${fire} flames`);
        if (type === "soul_fire_tnt") t.ok(soul >= 6 && soul < 60, `${soul} blue flames`);
        t.fill(-10, -3, -10, 10, 4, 10, "minecraft:air");
        for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
    }
    for (const end of ends) t.log(end);
}, { ticks: 1200 });

test("many at once", async (t) => {
    t.player(0, 0, 20);
    const field = async (how, light) => {
        stone(t);
        // So that nothing falls out of the world
        t.fill(-8, -4, -8, 8, -4, 8, "minecraft:obsidian");
        for (let x = -4; x <= 4; x += 2) for (let z = -4; z <= 4; z += 2) t.set(x, 0, z, `${Q}mining_tnt`);
        await t.wait(5);
        const times = [];
        let last = Date.now();
        /** Where each of them was first and last. */
        const places = new Map();
        const clock = system.runInterval(() => {
            times.push(Date.now() - last);
            last = Date.now();
            for (const entity of primed(t, "mining_tnt")) places.set(entity.id, { first: t.relative(entity.location), ...places.get(entity.id), last: t.relative(entity.location) });
        }, 1);
        /** In which tick each of them went off. */
        const gone = new Map();
        const counter = world.afterEvents.explosion.subscribe((event) => { if (event.source) gone.set(event.source.id, system.currentTick); });
        const stop = () => {
            system.clearRun(clock);
            world.afterEvents.explosion.unsubscribe(counter);
        };
        t.cleanup.push(stop);
        light();
        await t.until(() => places.size === 25, 150, `all 25 are lit by ${how}`);
        await t.until(() => primed(t, "mining_tnt").length === 0, 150, `all of them go off, lit by ${how}`);
        await t.wait(5);
        stop();
        t.equal([...places.keys()].filter((id) => gone.has(id)).length, 25, "explosions");
        const ticks = [...new Set(gone.values())].sort((a, b) => a - b).map((tick) => [...gone.values()].filter((n) => n === tick).length);
        t.log(how, "explosions in each tick", ticks, "slowest ticks", times.sort((a, b) => b - a).slice(0, 12), "items", t.entities("minecraft:item").length, "holes", holes(t));
        t.ok(Math.max(...ticks) <= 2, `${Math.max(...ticks)} explosions in one tick`);
        for (const item of t.entities("minecraft:item")) item.remove();
        return { ticks, places: [...places.values()] };
    };
    await field("each other", () => t.set(1, 0, 0, "minecraft:redstone_block"));
    const { ticks, places } = await field("one signal", () => t.fill(-4, 1, -4, 4, 1, 4, "minecraft:redstone_block"));
    t.ok(ticks.length < 20, `one after the other in ${ticks.length} ticks`);
    // Those that wait are not thrown away by the others
    const moved = places.map(({ first, last }) => Math.hypot(first.x - last.x, first.z - last.z));
    t.log("moved", Math.max(...moved), "heights", places.map(({ last }) => last.y.toFixed(1)).join(" "));
    t.ok(Math.max(...moved) < 1, `one was thrown ${Math.max(...moved)} blocks away`);
}, { alone: true, ticks: 900 });

test("sticks that fall out of the world", async (t) => {
    t.player(0, 0, 0);
    t.fill(-20, -1, -20, 20, -1, 20, "minecraft:air");
    for (let y = -2; y > -120; y--) if (!t.block(0, y, 0).isAir) return t.log("there is land below");
    t.set(0, -1, 0, "minecraft:stone");
    const stick = throwDown(t, "dynamite", 5.5, 2, 5.5);
    const ticks = await t.until(() => !stick.isValid, 500, "it is gone");
    t.log("gone after", ticks);
}, { dimension: "the_end", ticks: 900 });

test("what explosions drop", async (t) => {
    t.player(0, 0, 14);
    stone(t, "minecraft:dirt");
    t.set(1, 0, 0, "minecraft:chest");
    t.block(1, 0, 0).getComponent("minecraft:inventory").container.setItem(0, new ItemStack("minecraft:diamond", 5));
    t.fill(-2, 0, -2, 2, 0, -2, "minecraft:snow");
    t.fill(-2, 0, 2, 2, 0, 2, "minecraft:glass");
    t.set(-1, 0, 0, "minecraft:wooden_door", { door_hinge_bit: false, open_bit: false, upper_block_bit: false });
    t.set(-1, 1, 0, "minecraft:wooden_door", { door_hinge_bit: false, open_bit: false, upper_block_bit: true });
    t.set(0, 0, 1, "minecraft:short_grass");
    t.set(0, 0, -1, `${Q}gunpowder_fuse`);
    await t.wait(2);
    const tnt = t.dimension.spawnEntity(`${Q}primed_smoke_tnt`, t.at(0.5, 0, 0.5));
    await t.until(() => !tnt.isValid, 100, "explosion");
    await t.wait(3);
    const found = {};
    for (const item of t.entities("minecraft:item")) {
        const { typeId, amount } = item.getComponent("minecraft:item").itemStack;
        found[typeId.split(":")[1]] = (found[typeId.split(":")[1]] ?? 0) + amount;
    }
    t.log("drops", found, "items", t.entities("minecraft:item").length, "door", t.block(-1, 0, 0).typeId, t.block(-1, 1, 0).typeId, "holes", holes(t, "minecraft:dirt"));
    t.equal(found.diamond, 5, "what was in the chest");
    t.equal(found.chest, 1, "the chest");
    t.equal(found.wooden_door, 1, "the door");
    t.equal(found.gunpowder, 1, "the gunpowder");
    t.ok(found.snowball >= 4, "the snow");
    t.ok(!found.glass, "the glass");
    t.ok(t.entities("minecraft:item").length < 30, "too many items");
});

test("breaking TNT", async (t) => {
    const player = t.player(0, 0, 2);
    await t.wait(10);
    t.set(0, 0, 0, `${Q}nausea_tnt`);
    player.breakBlock(t.at(0, 0, 0), Direction.Up);
    await t.until(() => t.block(0, 0, 0).typeId === "minecraft:air", 20, "breaking");
    await t.wait(3);
    t.equal(t.dropped(`${Q}nausea_tnt`) + t.carried(player, `${Q}nausea_tnt`), 1, "dropped");
    t.equal(primed(t, "nausea_tnt").length, 0, "lit");
});

// Gunpowder

const shape = (t, x, y, z) => {
    const states = t.block(x, y, z).permutation.getAllStates();
    return ["north", "east", "south", "west"].map((side) => ({ none: "-", side: "s", up: "u" })[states[Q + side]]).join("") + (states[`${Q}burning`] || "");
};
const powder = (t, ...places) => places.forEach(([x, y, z]) => t.set(x, y, z, `${Q}gunpowder_fuse`));
const isPowder = (t, x, y, z) => t.block(x, y, z).typeId === `${Q}gunpowder_fuse`;

test("pouring gunpowder", async (t) => {
    const player = t.player(0, 0, 3);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:gunpowder", 10), 0, true);
    await t.wait(2);
    const pour = (x, y, z) => use(t, player, x, y, z);
    await pour(0, -1, 0);
    t.ok(isPowder(t, 0, 0, 0), "no powder on the ground");
    t.equal(t.held(player).amount, 9, "left");
    await pour(1, -1, 0);
    t.equal(shape(t, 0, 0, 0), "-s--", "shape");
    t.equal(shape(t, 1, 0, 0), "---s", "shape of the other");
    // Not on top of powder, a torch or glass panes, not into water
    t.set(4, 0, 0, "minecraft:glass_pane");
    await pour(4, 0, 0);
    t.equal(t.block(4, 1, 0).typeId, "minecraft:air", "on a pane");
    t.set(3, 0, 1, "minecraft:water");
    await t.wait(1);
    await pour(3, -1, 1);
    t.ok(!isPowder(t, 3, 0, 1), "in water");
    t.set(3, 0, 1, "minecraft:air");
    await t.wait(10);
    t.equal(t.held(player).amount, 8, "left after trying");
    // A block with a use of its own is used
    t.set(-2, 0, 0, "minecraft:crafting_table");
    await pour(-2, 0, 0);
    t.ok(!isPowder(t, -2, 1, 0), "on a crafting table");
    t.set(-1, 0, 3, `${Q}french_press`);
    await pour(-1, 0, 3);
    t.ok(!isPowder(t, -1, 1, 3), "on a French press");
    // and nothing lies on what is no full block
    player.isSneaking = true;
    for (const low of ["french_press", "pan", "pan_with_metal"]) {
        t.set(-1, 0, 3, Q + low);
        await pour(-1, 0, 3);
        t.ok(!isPowder(t, -1, 1, 3), `in the air above a ${low}`);
    }
    player.isSneaking = false;
    // A pan with something in it is used, too
    t.set(-1, 0, 3, `${Q}pan`);
    player.setItem(new ItemStack(`${Q}coffee_berries`), 0, true);
    await pour(-1, 0, 3);
    t.ok(!t.held(player), "the berry went into the pan");
    player.setItem(new ItemStack("minecraft:gunpowder", 8), 0, true);
    await t.wait(4);
    await use(t, player, -1, 0, 3, Direction.North);
    t.ok(!isPowder(t, -1, 0, 2), "beside a pan that is used");
    t.set(-1, 0, 3, "minecraft:air");
    t.equal(t.held(player).amount, 8, "left after trying at a press and pans");
    t.set(-3, 0, 2, "minecraft:hopper");
    player.isSneaking = true;
    await t.wait(2);
    await pour(-3, 0, 2);
    player.isSneaking = false;
    t.ok(isPowder(t, -3, 1, 2), "on a hopper");
    // Broken by hand it is gunpowder again
    player.breakBlock(t.at(0, 0, 0), Direction.Up);
    await t.until(() => !isPowder(t, 0, 0, 0), 20, "breaking");
    await t.wait(4);
    t.log("gunpowder", t.dropped("minecraft:gunpowder"), t.carried(player, "minecraft:gunpowder"));
    t.equal(t.dropped("minecraft:gunpowder") + t.carried(player, "minecraft:gunpowder"), 8, "gunpowder in all");
    t.equal(shape(t, 1, 0, 0), "----", "shape of what is left");
    // Into a fire
    t.set(5, -1, 2, "minecraft:netherrack");
    t.set(5, 0, 2, "minecraft:fire");
    await t.wait(1);
    await pour(5, -1, 2);
    await t.until(() => isPowder(t, 5, 0, 2) && shape(t, 5, 0, 2).length === 5, 10, "powder in a fire burns");
    // Without ground it falls
    for (const item of t.entities("minecraft:item")) item.remove();
    t.set(1, -1, 0, "minecraft:air");
    await t.wait(4);
    t.ok(!isPowder(t, 1, 0, 0), "powder in the air");
    t.equal(t.dropped("minecraft:gunpowder"), 1, "dropped without ground");
});

test("how gunpowder connects", async (t) => {
    t.set(1, 0, 0, "minecraft:stone");
    powder(t, [0, 0, 0], [1, 1, 0], [0, 0, 1], [0, 0, 2]);
    t.set(-1, 0, 2, "minecraft:tnt");
    t.set(0, 0, 3, `${Q}fire_tnt`);
    await t.wait(4);
    t.equal(shape(t, 0, 0, 0), "-us-", "at the step");
    t.equal(shape(t, 1, 1, 0), "---s", "on the step");
    t.equal(shape(t, 0, 0, 1), "s-s-", "in the line");
    t.equal(shape(t, 0, 0, 2), "s-ss", "beside TNT");
    // Something solid over the lower one cuts it
    t.set(0, 1, 0, "minecraft:stone");
    await t.wait(4);
    t.equal(shape(t, 0, 0, 0), "--s-", "under a block");
    t.equal(shape(t, 1, 1, 0), "----", "on the step, cut off");
    t.set(0, 1, 0, "minecraft:glass");
    await t.wait(4);
    t.equal(shape(t, 0, 0, 0), "-us-", "under glass");
    t.set(0, 1, 0, "minecraft:air");
    // Water and pistons
    for (const item of t.entities("minecraft:item")) item.remove();
    powder(t, [5, 0, 0]);
    t.set(7, 0, 0, "minecraft:flowing_water");
    await t.wait(30);
    t.ok(!isPowder(t, 5, 0, 0), "powder in water");
    t.log("washed away", t.dropped("minecraft:gunpowder"));
});

test("how gunpowder burns", async (t) => {
    const player = t.player(0, 0, 4);
    await t.wait(10);
    for (let x = 0; x <= 12; x++) powder(t, [x, 0, 0]);
    t.set(13, 0, 0, `${Q}mining_tnt`);
    t.set(0, 0, 1, "minecraft:oak_planks");
    await t.wait(3);
    t.equal(shape(t, 12, 0, 0), "-s-s", "next to the TNT");
    player.setItem(new ItemStack("minecraft:flint_and_steel"), 0, true);
    await t.wait(2);
    await use(t, player, 0, 0, 0);
    const start = system.currentTick;
    await t.until(() => shape(t, 0, 0, 0).endsWith("1"), 5, "lit by flint and steel");
    t.equal(wear(t, player), 1, "wear");
    await t.until(() => shape(t, 4, 0, 0).length === 5, 40, "the flame runs");
    const four = system.currentTick - start;
    await t.until(() => primed(t, "mining_tnt").length === 1, 80, "the TNT at the end");
    const all = system.currentTick - start;
    t.log("4 blocks in", four, "13 in", all);
    t.near(four, 20, 4, "ticks for 4 blocks");
    t.near(all, 65, 8, "ticks for 13 blocks");
    primed(t, "mining_tnt")[0].remove();
    await t.wait(25);
    t.equal(t.count(-1, 0, -1, 14, 2, 2, `${Q}gunpowder_fuse`), 0, "powder left");
    t.equal(t.count(-1, 0, -1, 14, 2, 2, "minecraft:fire"), 0, "fire");
    t.equal(t.dropped("minecraft:gunpowder"), 0, "dropped");
});

test("gunpowder up and down", async (t) => {
    // Up a stair, over TNT, and down again
    t.set(1, 0, 0, "minecraft:stone");
    t.fill(2, 0, 0, 2, 1, 0, "minecraft:stone");
    t.set(3, 0, 0, "minecraft:stone");
    t.set(3, 1, 0, `${Q}smoke_tnt`);
    t.set(4, 0, 0, "minecraft:stone");
    powder(t, [0, 0, 0], [1, 1, 0], [2, 2, 0], [3, 2, 0], [4, 1, 0], [5, 0, 0], [6, 0, 0]);
    t.set(7, 0, 0, "minecraft:tnt");
    await t.wait(3);
    t.log("shapes", [0, 1, 2, 3, 4, 5, 6].map((x, i) => shape(t, x, [0, 1, 2, 2, 1, 0, 0][i], 0)));
    t.set(-1, 0, 0, "minecraft:fire");
    await t.until(() => shape(t, 0, 0, 0).length === 5, 6, "lit by fire beside it");
    await t.until(() => primed(t, "smoke_tnt").length === 1, 60, "the TNT in the middle");
    await t.until(() => t.entities("minecraft:tnt").length === 1, 60, "the TNT at the end");
    t.equal(t.dropped("minecraft:gunpowder"), 0, "dropped");
    for (const tnt of [...primed(t, "smoke_tnt"), ...t.entities("minecraft:tnt")]) tnt.remove();
});

test("what lights gunpowder", async (t) => {
    const player = t.player(0, 0, 12);
    await t.wait(10);
    const lit = async (how, ticks = 10) => {
        await t.until(() => shape(t, 0, 0, 0).length === 5 || !isPowder(t, 0, 0, 0), ticks, `lit by ${how}`);
        await t.until(() => !isPowder(t, 0, 0, 0), 30, `burned after ${how}`);
        t.fill(-2, 0, -2, 2, 2, 2, "minecraft:air");
        await t.wait(2);
    };
    for (const type of ["minecraft:lava", "minecraft:soul_fire", `${Q}fading_soul_fire`]) {
        t.set(1, -1, 0, type === "minecraft:soul_fire" ? "minecraft:soul_sand" : "minecraft:stone");
        powder(t, [0, 0, 0]);
        await t.wait(1);
        t.set(1, 0, 0, type);
        await lit(type);
    }
    // Put beside it or into it
    t.set(1, 0, 0, "minecraft:fire");
    powder(t, [0, 0, 0]);
    await lit("fire that was there before");
    t.set(0, 0, 0, "minecraft:fire");
    await t.wait(1);
    powder(t, [0, 0, 0]);
    await lit("fire in its place");
    for (const type of ["minecraft:torch", "minecraft:redstone_block", "minecraft:glowstone"]) {
        powder(t, [0, 0, 0]);
        t.set(1, 0, 0, type);
        await t.wait(8);
        t.ok(isPowder(t, 0, 0, 0) && shape(t, 0, 0, 0).length === 4, `lit by ${type}`);
    }
    t.fill(-2, 0, -2, 2, 2, 2, "minecraft:air");
    powder(t, [0, 0, 0]);
    player.setItem(new ItemStack("minecraft:fire_charge", 2), 0, true);
    await t.wait(2);
    await use(t, player, 0, 0, 0);
    await lit("a fire charge");
    t.equal(t.held(player)?.amount, 1, "fire charges left");
    powder(t, [0, 0, 0]);
    const shoot = (burning) => {
        const arrow = t.dimension.spawnEntity("minecraft:arrow", t.at(0.5, 4, 0.5));
        if (burning) arrow.setOnFire(20, true);
        arrow.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
        return arrow;
    };
    const arrow = shoot(false);
    await t.wait(12);
    t.equal(shape(t, 0, 0, 0).length, 4, "lit by a normal arrow");
    if (arrow.isValid) arrow.remove();
    shoot(true);
    await lit("a burning arrow", 20);
    powder(t, [0, 0, 0]);
    const husk = t.spawn("minecraft:husk", 0, 0, 0);
    husk.addEffect("slowness", 400, { amplifier: 10 });
    await t.wait(10);
    t.equal(shape(t, 0, 0, 0).length, 4, "lit by a husk that does not burn");
    husk.setOnFire(8, true);
    await lit("a burning husk", 40);
    husk.remove();
    // By a command
    t.set(0, 0, 0, `${Q}gunpowder_fuse`, { [`${Q}burning`]: 1 });
    await lit("nobody");
}, { ticks: 1200 });

test("a cloud of smoke", async (t) => {
    throwDown(t, "smoke_bomb");
    await t.until(() => clouds(t).length === 1, 30, "the cloud");
    await t.wait(25);
    let [cloud] = clouds(t);
    t.log("in the open", cloud);
    t.equal(cloud.gas, "smoke", "gas");
    t.ok(cloud.cells > 150 && cloud.cells < 420, `${cloud.cells} blocks of smoke`);
    throwDown(t, "smoke_bomb", 1.5, 2, 0.5);
    await t.wait(20);
    t.equal(clouds(t).length, 1, "clouds after the second bomb");
    [cloud] = clouds(t);
    t.near(cloud.radius, 5, 0.01, "radius after the second bomb");
    throwDown(t, "nausea_bomb", 1.5, 2, 0.5);
    await t.wait(20);
    t.equal(clouds(t).length, 2, "clouds with different gas");
    await t.until(() => clouds(t).length === 0, 340, "the clouds are gone");
}, { ticks: 800 });

test("a cloud in a room", async (t) => {
    t.fill(-3, 0, -3, 3, 4, 3, "minecraft:stone_bricks");
    t.fill(-2, 0, -2, 2, 3, 2, "minecraft:air");
    throwDown(t, "nausea_bomb");
    await t.wait(40);
    const [cloud] = clouds(t);
    t.equal(cloud.cells, 100, "blocks of fumes in the room");
    // Through a hole in the wall
    t.fill(3, 0, 0, 3, 1, 0, "minecraft:air");
    await t.until(() => clouds(t)[0].cells > 104, 120, "through the hole");
    t.log("with a hole", clouds(t));
    t.fill(3, 0, 0, 3, 1, 0, "minecraft:stone_bricks");
    await t.until(() => clouds(t)[0].cells === 100, 120, "closed again");
    // An explosion opens it at once
    t.dimension.createExplosion(t.at(4.5, 1, 0.5), 4, { breaksBlocks: true });
    const ticks = await t.until(() => clouds(t)[0].cells > 110, 20, "through the wall that was blown up");
    t.log("blown up", ticks, clouds(t));
});

test("what gas does", async (t) => {
    const inside = t.player(0, 0, 0);
    const outside = t.player(14, 0, 0);
    await t.wait(10);
    const view = (player) => player.fogSettings.getStack().map((entry) => JSON.stringify(entry)).join(" ");
    throwDown(t, "smoke_bomb", 2.5, 2, 0.5);
    await t.wait(30);
    t.log("fog inside", view(inside), "outside", view(outside), "effects", inside.getEffects().map((e) => [e.typeId, e.duration, e.amplifier]));
    t.ok(view(inside).includes("fog_smoke_3"), "no fog in the smoke");
    t.ok(!view(outside).includes("fog_"), "fog outside");
    t.ok(!inside.getEffect("nausea"), "smoke makes dizzy");
    inside.teleport(t.at(14.5, 0, 3.5));
    await t.wait(15);
    t.ok(!view(inside).includes("fog_"), "fog after leaving");
    await t.wait(40);
    t.ok(!inside.getEffect("invisibility"), "still hidden");
    for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
    inside.teleport(t.at(0.5, 0, 0.5));
    throwDown(t, "nausea_bomb", 2.5, 2, 0.5);
    await t.wait(30);
    t.log("fumes", view(inside), inside.getEffects().map((e) => [e.typeId, e.duration, e.amplifier]), t.health(inside));
    t.ok(inside.getEffect("nausea"), "not dizzy");
    t.ok(view(inside).includes("fog_fumes"), "no fog in the fumes");
    t.equal(t.health(inside), 20, "health");
    t.ok(!outside.getEffect("nausea"), "dizzy outside");
    for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
    await t.wait(20);
    t.ok(!view(inside).includes("fog_"), "fog after the fumes");
    await t.wait(80);
    t.ok(!inside.getEffect("nausea"), "dizzy forever");
}, { ticks: 900 });

const ARMOR = { Head: "helmet", Chest: "chestplate", Legs: "leggings", Feet: "boots" };

test("clouds and lit TNT are not hurt", async (t) => {
    t.player(0, 0, 9);
    stone(t, "minecraft:obsidian");
    throwDown(t, "smoke_bomb");
    await t.until(() => clouds(t).length === 1, 30, "the cloud");
    const tnt = t.dimension.spawnEntity(`${Q}primed_nausea_tnt`, t.at(2.5, 0, 0.5));
    t.dimension.createExplosion(t.at(1.5, 1, 0.5), 4, { breaksBlocks: false });
    await t.wait(5);
    t.log("after an explosion", clouds(t));
    // Something is put where the smoke came from
    t.set(0, 0, 0, "minecraft:stone");
    await t.wait(25);
    t.log("with a stone in it", clouds(t));
    await t.wait(40);
    t.log("later", clouds(t), t.relative(t.entities(`${Q}gas_cloud`)[0].location));
    t.ok(tnt.isValid, "the lit TNT is gone");
    await t.until(() => !tnt.isValid, 20, "the lit TNT goes off");
    await t.wait(130);
    t.log(clouds(t));
    t.equal(clouds(t).filter((cloud) => cloud.gas === "smoke").length, 1, "smoke in the end");
    for (const cloud of t.entities(`${Q}gas_cloud`)) t.ok(Math.abs(t.relative(cloud.location).x) < 6, `a cloud was blown to ${JSON.stringify(t.relative(cloud.location))}`);
});

test("mobs lose players in smoke", async (t) => {
    const player = t.player(0, 0, 0);
    player.addEffect("resistance", 4000, { amplifier: 4, showParticles: false });
    await t.wait(10);
    for (const armor of [false, true]) {
        for (const slot of Object.keys(ARMOR)) player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], armor ? new ItemStack(`minecraft:iron_${ARMOR[slot]}`) : undefined);
        for (const type of ["husk", "skeleton"]) {
            player.teleport(t.at(0.5, 0, 0.5));
            const mob = t.spawn(`minecraft:${type}`, 0, 0, 14);
            mob.addEffect("slowness", 4000, { amplifier: 10 });
            mob.addEffect("fire_resistance", 4000);
            await t.until(() => mob.target?.id === player.id, 100, `${type} sees the player`);
            throwDown(t, "smoke_bomb", 1.5, 2, 0.5);
            const lost = await t.until(() => mob.target?.id !== player.id, 100, `${type} loses the player, armor ${armor}`);
            let seen = 0;
            for (let i = 0; i < 100; i++) {
                await t.wait(1);
                if (mob.target?.id === player.id) seen++;
            }
            t.log(type, "armor", armor, "lost after", lost, "then seen for", seen, "target", mob.target?.typeId, "decoys", t.entities(`${Q}gas_decoy`).length, "health", t.health(mob), "invisible", player.getEffect("invisibility")?.duration, "mob", t.relative(mob.location), "player", t.relative(player.location), clouds(t));
            t.equal(seen, 0, `ticks that ${type} saw the player in the smoke, armor ${armor}`);
            for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
            const again = await t.until(() => mob.target?.id === player.id, 100, `${type} sees the player again, armor ${armor}`);
            t.log(type, "sees again after", again);
            t.equal(t.entities(`${Q}gas_decoy`).length, 0, "decoys left");
            mob.remove();
            await t.wait(3);
        }
    }
    // Nobody hides from bosses
    for (const slot of Object.keys(ARMOR)) player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], undefined);
    await t.until(() => !player.getEffect("invisibility"), 40, "the player is visible again");
    const boss = t.spawn("minecraft:warden", 0, 0, 20);
    throwDown(t, "smoke_bomb", 1.5, 2, 0.5);
    await t.until(() => clouds(t).length === 1, 40, "the smoke");
    await t.wait(40);
    t.equal(player.getEffect("invisibility"), undefined, "invisible for a boss");
    boss.remove();
    await t.until(() => player.getEffect("invisibility"), 20, "invisible without a boss");
    for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
    // Fumes hide nobody
    const mob = t.spawn("minecraft:husk", 0, 0, 14);
    mob.addEffect("slowness", 4000, { amplifier: 10 });
    throwDown(t, "nausea_bomb", 1.5, 2, 0.5);
    await t.until(() => mob.target?.id === player.id, 100, "a husk sees the player through fumes");
    await t.wait(80);
    t.equal(mob.target?.id, player.id, "the target of the husk in fumes");
}, { ticks: 3000 });

test("many monsters lose a player in smoke", async (t) => {
    const player = t.player(0, 0, 0);
    player.addEffect("resistance", 4000, { amplifier: 4, showParticles: false });
    // In full armor they would notice an invisible player too, so each of them has to be looked at
    for (const slot of Object.keys(ARMOR)) player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], new ItemStack(`minecraft:iron_${ARMOR[slot]}`));
    await t.wait(10);
    const mobs = [];
    for (let i = 0; i < 40; i++) {
        const mob = t.spawn(i % 4 === 0 ? "minecraft:creeper" : "minecraft:husk", (i % 10) - 5, 0, 11 + Math.floor(i / 10));
        mob.addEffect("slowness", 4000, { amplifier: 10 });
        mobs.push(mob);
    }
    const husks = mobs.filter((mob) => mob.typeId === "minecraft:husk");
    const after = (list) => list.filter((mob) => mob.target?.id === player.id).length;
    await t.until(() => after(husks) === husks.length, 100, "all husks see the player");
    throwDown(t, "smoke_bomb", 0.5, 2, 0.5);
    await t.until(() => clouds(t).length === 1, 40, "the smoke");
    const lost = await t.until(() => after(husks) === 0, 120, "all husks lose the player");
    t.ok(t.entities(`${Q}gas_decoy`).length > 6, "more of them are fooled than are looked at in one tick");
    let seen = 0;
    for (let i = 0; i < 60; i++, await t.wait(1)) seen += after(husks);
    t.log("all lost after", lost, "then seen for", seen, "decoys", t.entities(`${Q}gas_decoy`).length);
    t.equal(seen, 0, "ticks that husks saw the player in the smoke");
    for (const cloud of t.entities(`${Q}gas_cloud`)) cloud.remove();
    await t.until(() => t.entities(`${Q}gas_decoy`).length === 0, 40, "decoys vanish with the smoke");
    await t.until(() => after(husks) === husks.length, 200, "all husks see the player again");
}, { ticks: 1500 });

test("dispensers", async (t) => {
    const clear = async () => {
        t.fill(-3, 0, -3, 3, 4, 3, "minecraft:air");
        for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 30, excludeTypes: ["minecraft:player"] })) entity.remove();
        await t.wait(1);
    };
    /** Puts something into a dispenser and sets it off. */
    const dispense = async (item, facing = 3, front) => {
        await clear();
        t.set(0, 1, 0, "minecraft:dispenser", { facing_direction: facing, triggered_bit: false });
        front?.();
        t.block(0, 1, 0).getComponent("minecraft:inventory").container.setItem(0, item);
        await t.wait(3);
        t.set(-1, 1, 0, "minecraft:redstone_block");
    };
    const left = () => t.block(0, 1, 0).getComponent("minecraft:inventory").container.getItem(0);
    for (const type of [...STICKS, "smoke_bomb", "nausea_bomb"]) {
        await dispense(new ItemStack(Q + type, 4));
        await t.until(() => t.entities(Q + type).length === 1, 12, `${type} is thrown`);
        t.equal(left()?.amount, 3, `${type} left`);
        t.entities(Q + type)[0].remove();
    }
    for (const facing of [3, 5, 1, 0]) {
        await dispense(new ItemStack(`${Q}fire_tnt`, 4), facing);
        await t.until(() => primed(t, "fire_tnt").length === 1, 12, `TNT comes out lit, facing ${facing}`);
        t.equal(t.dropped(`${Q}fire_tnt`), 0, "TNT as an item");
        t.equal(left()?.amount, 3, "TNT left");
        t.log("facing", facing, "at", t.relative(primed(t, "fire_tnt")[0].location));
    }
    await dispense(new ItemStack("minecraft:flint_and_steel"), 3, () => { t.set(0, 0, 1, "minecraft:stone"); powder(t, [0, 1, 1]); });
    await t.until(() => shape(t, 0, 1, 1).length === 5, 12, "powder is lit");
    await t.wait(4);
    const flint = left();
    t.equal(flint.getComponent("minecraft:durability").damage, 1, "wear in the dispenser");
    await dispense(new ItemStack("minecraft:flint_and_steel"), 3, () => t.set(0, 1, 1, `${Q}smoke_tnt`));
    await t.until(() => primed(t, "smoke_tnt").length === 1, 12, "TNT is lit by a dispenser");
    await clear();
    // Something that only lies beside a dispenser stays an item
    t.set(0, 1, 0, "minecraft:dispenser", { facing_direction: 3, triggered_bit: true });
    t.dimension.spawnItem(new ItemStack(`${Q}fire_tnt`), t.at(1.5, 1.2, 0.5));
    await t.wait(5);
    t.equal(t.dropped(`${Q}fire_tnt`), 1, "TNT beside a dispenser");
}, { ticks: 900 });

test("after unloading the land", async (t) => {
    // Far away from everybody, with land that is only loaded for this test
    const far = { x: t.origin.x, y: t.origin.y, z: t.origin.z + 600 };
    const load = async () => {
        t.dimension.runCommand(`tickingarea add circle ${far.x} ${far.y} ${far.z} 2 dynamite_far true`);
        await t.until(() => t.dimension.isChunkLoaded(far), 200, "loading");
        await t.wait(10);
    };
    const unload = async () => {
        t.dimension.runCommand("tickingarea remove dynamite_far");
        await t.until(() => !t.dimension.isChunkLoaded(far), 400, "unloading");
        await t.wait(20);
    };
    t.cleanup.push(() => t.dimension.runCommand("tickingarea remove dynamite_far"));
    await load();
    const bomb = t.dimension.spawnEntity(`${Q}smoke_bomb`, { ...far, y: far.y + 2 });
    bomb.getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
    await t.wait(30);
    const find = (type) => t.dimension.getEntities({ type: Q + type, location: far, maxDistance: 30 });
    t.equal(find("gas_cloud").length, 1, "clouds before");
    const tnt = t.dimension.spawnEntity(`${Q}primed_mining_tnt`, { ...far, x: far.x + 12 });
    await t.wait(20);
    await unload();
    t.ok(!tnt.isValid, "it is still loaded");
    await load();
    t.log("after loading", find("gas_cloud").map((e) => e.nameTag), find("primed_mining_tnt").length);
    t.equal(find("gas_cloud").length, 1, "clouds after");
    t.equal(find("primed_mining_tnt").length, 1, "TNT after");
    await t.until(() => find("primed_mining_tnt").length === 0, 80, "the TNT goes off");
    await t.until(() => find("gas_cloud").length === 0, 320, "the cloud goes away");
}, { ticks: 2000 });

test("explosives are switched off", async (t) => {
    world.gameRules.tntExplodes = false;
    t.cleanup.push(() => { world.gameRules.tntExplodes = true; });
    const player = t.player(0, 0, 6);
    await t.wait(10);
    for (const type of STICKS) {
        player.setItem(new ItemStack(Q + type, 2), 0, true);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(12);
        t.equal(t.held(player).amount, 2, type);
    }
    t.set(0, 0, 0, `${Q}fire_tnt`);
    player.setItem(new ItemStack("minecraft:flint_and_steel"), 0, true);
    await t.wait(2);
    await use(t, player, 0, 0, 0);
    await t.wait(3);
    t.set(1, 0, 0, "minecraft:redstone_block");
    await t.wait(5);
    t.equal(t.block(0, 0, 0).typeId, `${Q}fire_tnt`, "TNT");
    t.equal(wear(t, player), 0, "wear");
    powder(t, [0, 0, 1], [0, 0, 2]);
    await t.wait(2);
    await use(t, player, 0, 0, 2);
    await t.until(() => !isPowder(t, 0, 0, 1), 60, "the powder burns away");
    t.equal(t.block(0, 0, 0).typeId, `${Q}fire_tnt`, "TNT after the powder");
    // One that is in the air already becomes an item
    throwDown(t, "fire_dynamite", 5.5, 3, 0.5);
    await t.wait(20);
    t.equal(t.dropped(`${Q}fire_dynamite`), 1, "the stick as an item");
    // Not how much grass is left, because that turns into dirt below other blocks
    t.equal(t.count(-10, -1, -10, 10, -1, 10, "minecraft:air"), 0, "holes");
    // And lit TNT does nothing
    const tnt = t.dimension.spawnEntity(`${Q}primed_fire_tnt`, t.at(-5.5, 0, 0.5));
    await t.until(() => !tnt.isValid, 100, "the end of the lit TNT");
    await t.wait(3);
    t.equal(t.count(-10, 0, -10, 10, 3, 10, "minecraft:fire"), 0, "fire");
    throwDown(t, "nausea_bomb", 5.5, 3, 5.5);
    await t.until(() => clouds(t).length === 1, 40, "a bomb works");
}, { alone: true, ticks: 900 });
