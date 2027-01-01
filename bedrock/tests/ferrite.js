// The blocks of the ferrite caves, and thermite that burns.
import { BlockPermutation, BlockVolume, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:", FERRITE = `${Q}ferrite`, IRON = `${Q}iron_ferrite`, THERMITE = `${Q}thermite`, BURNING = `${Q}burning_thermite`, POWDER = `${Q}gunpowder_fuse`;
const LAVA = new Set(["minecraft:lava", "minecraft:flowing_lava"]);
const SIDES = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];

const typeAt = (t, x, y, z) => t.block(x, y, z).typeId;
/** Whether there is a full source of lava. */
const isSource = (t, x, y, z) => LAVA.has(typeAt(t, x, y, z)) && t.block(x, y, z).permutation.getState("liquid_depth") === 0;
/** A hole in the ground with a wall, so that lava stays where it is. */
function basin(t, size = 6) {
    t.fill(-size, -1, -size, size, 8, size, "minecraft:air");
    t.fill(-size, -2, -size, size, -2, size, "minecraft:stone");
}
const click = (p, t, x, y, z, item, face = "Up") => {
    t.hold(p, item);
    p.useItemInSlotOnBlock(p.selectedSlotIndex, t.at(x, y, z), face, { x: 0.5, y: face === "Up" ? 1 : 0.5, z: 0.5 });
};
/** Lights the thermite from burning powder on top of it. */
const lightFromAbove = (t, x, y, z) => t.set(x, y + 1, z, POWDER, { [`${Q}burning`]: 1 });

test("the blocks are mined with a pickaxe and drop themselves", async (t) => {
    const p = t.player(0, 0, -2);
    for (const [type, other] of [[FERRITE, "minecraft:tuff"], [IRON, "minecraft:iron_ore"], [THERMITE, "minecraft:tuff"]]) {
        /** @param {string} block @param {string} [tool] */
        const mine = async (block, tool) => {
            t.set(0, 0, 0, block);
            p.getComponent("minecraft:inventory").container.clearAll();
            if (tool) t.hold(p, tool);
            p.lookAtBlock(t.at(0, 0, 0));
            await t.wait(2);
            p.breakBlock(t.at(0, 0, 0));
            const ticks = await t.until(() => t.block(0, 0, 0).isAir, 400, `${block} is mined with ${tool}`);
            await t.wait(20);
            const count = t.dropped(block) + t.carried(p, block);
            for (const item of t.entities("minecraft:item")) item.remove();
            return { ticks, count };
        };
        const hand = await mine(type), wooden = await mine(type, "minecraft:wooden_pickaxe"), stone = await mine(type, "minecraft:stone_pickaxe");
        const like = [await mine(other), await mine(other, "minecraft:wooden_pickaxe"), await mine(other, "minecraft:stone_pickaxe")].map(({ ticks }) => ticks);
        t.log(type, { hand, wooden, stone }, "and", other, like);
        t.equal(hand.count, 0, `${type} by hand`);
        t.equal(wooden.count, type === IRON ? 0 : 1, `${type} with a wooden pickaxe`);
        t.equal(stone.count, 1, `${type} with a stone pickaxe`);
        // With the wrong tool it goes faster than in the normal game, which add-ons can't change
        for (const [i, { ticks, count }] of [wooden, stone].entries()) if (count) t.near(ticks, like[i + 1], 3, `how long ${type} takes`);
    }
}, { ticks: 4000 });

test("iron ferrite is smelted into the purest iron", async (t) => {
    for (const [x, type] of [[0, "minecraft:furnace"], [2, "minecraft:blast_furnace"]]) {
        t.set(x, 0, 0, type);
        const slots = t.block(x, 0, 0).getComponent("minecraft:inventory").container;
        slots.setItem(0, new ItemStack(IRON, 2));
        slots.setItem(1, new ItemStack("minecraft:coal"));
        const ticks = await t.until(() => slots.getItem(2)?.typeId === `${Q}purest_iron_ingot`, 300, `${type} smelts it`);
        t.log(type, "takes", ticks);
        t.near(ticks, x ? 100 : 200, 10, `how long ${type} takes`);
        t.equal(slots.getItem(2)?.amount, 1, "ingots");
    }
}, { ticks: 700 });

test("explosions break them like tuff and iron ore", async (t) => {
    /** @param {string} type */
    const blow = async (type) => {
        let left = 0;
        for (let i = 0; i < 6; i++) {
            t.fill(-4, 0, -4, 4, 8, 4, type);
            t.set(0, 4, 0, "minecraft:air");
            t.dimension.createExplosion(t.at(0.5, 4.5, 0.5), 4, { breaksBlocks: true });
            await t.wait(2);
            left += t.count(-4, 0, -4, 4, 8, 4, type);
            for (const item of t.entities("minecraft:item")) item.remove();
        }
        t.fill(-4, 0, -4, 4, 8, 4, "minecraft:air");
        return 6 * 728 - left;
    };
    const broken = { tuff: await blow("minecraft:tuff"), ferrite: await blow(FERRITE), thermite: await blow(THERMITE), ore: await blow("minecraft:iron_ore"), iron: await blow(IRON) };
    t.log("blocks broken", broken);
    t.near(broken.ferrite / broken.tuff, 1, 0.15, "ferrite and tuff");
    t.near(broken.thermite / broken.tuff, 1, 0.15, "thermite and tuff");
    t.near(broken.iron / broken.ore, 1, 0.15, "iron ferrite and iron ore");
}, { ticks: 1200 });

test("mining TNT and mining dynamite leave iron ferrite and the ores in cobblestone whole", async (t) => {
    const COBBLES = ["minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:cobbled_deepslate"], ORES = ["minecraft:coal_ore", "minecraft:emerald_ore", "minecraft:deepslate_diamond_ore"];
    for (const kind of ["primed_mining_tnt", "mining_dynamite"]) {
        t.fill(-4, 0, -4, 4, 8, 4, FERRITE);
        for (const [x, y, z] of [[1, 4, 0], [0, 4, 1], [0, 5, 0]]) t.set(x, y, z, IRON);
        for (const [x, y, z] of [[-1, 4, 0], [0, 4, -1], [0, 3, 0]]) t.set(x, y, z, THERMITE);
        // A patch of cobblestone beside them
        for (const [i, [x, z]] of [[1, 1], [-1, 1], [-1, -1]].entries()) t.set(x, 4, z, COBBLES[i]);
        for (const [i, [x, z]] of [[1, 0], [-1, 0], [0, -1]].entries()) t.set(x, 5, z, ORES[i]);
        t.set(0, 4, 0, "minecraft:air");
        t.dimension.spawnEntity(/** @type {any} */ (Q + kind), t.at(0.5, 4.1, 0.5));
        await t.until(() => !t.entities(Q + kind).length, 200, `${kind} goes off`);
        await t.wait(10);
        t.log(kind, "left", t.count(-4, 0, -4, 4, 8, 4, FERRITE), "ferrite", t.count(-4, 0, -4, 4, 8, 4, THERMITE), "thermite");
        t.equal(t.count(-4, 0, -4, 4, 8, 4, IRON), 3, `iron ferrite after ${kind}`);
        t.equal(t.count(-4, 0, -4, 4, 8, 4, THERMITE), 0, `thermite after ${kind}`);
        t.ok(COBBLES.reduce((sum, type) => sum + t.count(-4, 0, -4, 4, 8, 4, type), 0) <= 1, `cobblestone after ${kind}`);
        for (const type of ORES) t.equal(t.count(-4, 0, -4, 4, 8, 4, type), 1, `${type} after ${kind}`);
        t.equal(t.count(-4, 0, -4, 4, 8, 4, BURNING), 0, `thermite that burns after ${kind}`);
        t.fill(-4, 0, -4, 4, 8, 4, "minecraft:air");
        for (const item of t.entities("minecraft:item")) item.remove();
    }
}, { ticks: 800 });

test("the rest of the add-on takes ferrite for natural rock", async (t) => {
    // Roots and plants
    t.fill(-14, -1, -14, 14, -1, 14, FERRITE);
    const drop = (kind, x) => t.dimension.spawnEntity(/** @type {any} */ (`${Q}${kind}_spore_ball`), t.at(x + 0.5, 3, 0.5)).getComponent("minecraft:projectile")?.shoot({ x: 0, y: -0.8, z: 0 });
    drop("brown", -10);
    drop("red", 8);
    await t.until(() => t.count(-14, 0, -4, -5, 1, 4, `${Q}slowing_roots`) > 8, 100, "roots on ferrite");
    await t.wait(80);
    const plants = (t.dimension.getBlocks(new BlockVolume(t.at(1, 0, -7), t.at(14, 20, 7)), { excludeTypes: ["minecraft:air"] }, true)).getCapacity();
    t.log("blocks of plants", plants);
    t.ok(plants > 10, "nothing grows on ferrite");
    t.fill(-14, 0, -14, 14, 24, 14, "minecraft:air");
    // A gremlin that stands on it is as dark as one of deepslate
    t.fill(-14, -1, -14, 14, -1, 14, FERRITE);
    const player = t.player(0, 0, 4), gremlin = t.spawn(/** @type {any} */ (`${Q}iron_gremlin`), 0, 0, 0);
    await t.wait(2);
    t.equal(gremlin.getProperty(`${Q}deepslate`), true, "the look of a gremlin");
    gremlin.remove();
    // Saplingers don't grow on it, just as on stone, and a giant plant leaves it where it is
    const saplinger = t.spawn(/** @type {any} */ (`${Q}oak_saplinger`), 0, 0, 0);
    t.hold(player, "minecraft:carrot", 3);
    await t.wait(10);
    player.teleport(t.at(0, 0, 4), { facingLocation: saplinger.location });
    await t.wait(2);
    player.interactWithEntity(saplinger);
    await t.wait(60);
    t.ok(saplinger.isValid, "a saplinger grows on ferrite");
    t.fill(-2, -1, -2, 2, -1, 2, "minecraft:grass_block");
    player.teleport(t.at(0, 0, 4), { facingLocation: saplinger.location });
    await t.wait(2);
    player.interactWithEntity(saplinger);
    await t.wait(2);
    player.teleport(t.at(0, 0, 12));
    await t.until(() => !saplinger.isValid, 200, "the saplinger eats");
    await t.wait(300);
    const logs = t.count(-14, 0, -14, 14, 30, 14, "minecraft:oak_log"), left = t.count(-14, -1, -14, 14, -1, 14, FERRITE);
    t.log("logs", logs, "ferrite left", left);
    t.ok(logs > 50, "no giant tree");
    t.ok(left > 800, "the tree eats up the ferrite");
}, { ticks: 1200 });

test("gremlins appear on ferrite in the dark", async (t) => {
    t.origin.y = -38;
    for (let x = -39; x <= 39; x += 20) for (let z = -39; z <= 39; z += 20) {
        t.fill(x, -25, z, Math.min(x + 19, 39), 32, Math.min(z + 19, 39), FERRITE);
        t.fill(Math.max(x, -36), 0, Math.max(z, -36), Math.min(x + 19, 36), 3, Math.min(z + 19, 36), "minecraft:air");
        await t.wait(2);
    }
    t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    /** @type {any} */
    let answer;
    const heard = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === `${Q}gremlins_answer` && JSON.parse(message).number === 7007) answer = JSON.parse(message);
    }, { namespaces: ["quality_of_life"] });
    system.sendScriptEvent(`${Q}gremlins_ask`, JSON.stringify({ number: 7007, what: "near", dimension: "overworld", at: t.at(0, 0, 0), times: 12 }));
    await t.until(() => answer, 1200, "an answer");
    system.afterEvents.scriptEventReceive.unsubscribe(heard);
    t.log("gremlins", answer.made?.map((/** @type {any} */ made) => made.type).join(" "), answer.error);
    t.ok(answer.made?.length >= 4, "too few gremlins");
}, { ticks: 1600 });

test("burning powder lights thermite from every side, and it becomes lava after two seconds", async (t) => {
    basin(t);
    t.fill(-5, -1, -5, 5, -1, 5, "minecraft:stone");
    // Powder beside it, above it, and on the way past it
    t.set(0, 0, 0, THERMITE);
    t.set(-1, 0, 0, POWDER);
    t.set(-2, 0, 0, POWDER);
    t.set(4, 0, 4, THERMITE);
    t.set(-4, 0, 4, THERMITE);
    await t.wait(2);
    t.equal(t.block(-1, 0, 0).permutation.getState(/** @type {any} */ (`${Q}east`)), "side", "how powder joins it");
    const p = t.player(-2, 0, -3);
    click(p, t, -2, 0, 0, "minecraft:flint_and_steel", "North");
    for (const [x, y, z] of [[4, 1, 4], [-4, 0, 3]]) t.set(x, y, z, POWDER, { [`${Q}burning`]: 1 });
    await t.until(() => typeAt(t, 0, 0, 0) === BURNING, 60, "it burns");
    const start = system.currentTick;
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 0)), 60, "it becomes lava");
    const ticks = system.currentTick - start;
    t.log("lava after", ticks);
    t.near(ticks, 43, 5, "how long it burns");
    t.ok(isSource(t, 0, 0, 0), "it is no source");
    await t.until(() => LAVA.has(typeAt(t, 4, 0, 4)) && LAVA.has(typeAt(t, -4, 0, 4)), 100, "the others");
    await t.until(() => LAVA.has(typeAt(t, 1, 0, 0)), 100, "the lava flows");
    t.ok(isSource(t, 0, 0, 0), "the source is gone");
}, { ticks: 800 });

test("powder below burns under thermite", async (t) => {
    basin(t);
    t.set(0, -1, 0, POWDER);
    t.set(0, 0, 0, THERMITE);
    t.set(0, -1, 0, POWDER, { [`${Q}burning`]: 1 });
    await t.until(() => typeAt(t, 0, 0, 0) === BURNING, 60, "it burns");
});

test("burning thermite lights powder", async (t) => {
    t.set(0, 0, 0, THERMITE);
    t.set(1, 0, 0, POWDER);
    t.set(2, 0, 0, POWDER);
    t.set(3, 0, 0, THERMITE);
    t.set(0, 1, 0, "minecraft:lava");
    await t.until(() => typeAt(t, 3, 0, 0) === BURNING, 100, "the fire goes over the powder to the next one");
});

test("thermite lights all thermite that it touches, and nothing farther away", async (t) => {
    const at = [0, 3, 0];
    t.set(...at, THERMITE);
    for (const [x, y, z] of SIDES) t.set(x, 3 + y, z, THERMITE);
    for (const [x, y, z] of [[1, 4, 0], [1, 3, 1], [-1, 2, 0]]) t.set(x, y, z, THERMITE);
    // Only a corner apart from one of them
    t.set(3, 3, 0, THERMITE);
    const count = (type) => t.count(-5, 0, -5, 5, 8, 5, type);
    lightFromAbove(t, 0, 4, 0);
    await t.until(() => typeAt(t, 0, 4, 0) === BURNING, 60, "the first one");
    const start = system.currentTick;
    await t.until(() => count(BURNING) > 1, 30, "the next ones");
    t.near(system.currentTick - start, 10, 1, "when it goes on");
    await t.until(() => count(THERMITE) === 1, 60, "all that touch each other");
    t.equal(typeAt(t, 3, 3, 0), THERMITE, "the one that is apart");
});

test("lava lights it at once", async (t) => {
    const p = t.player(0, 0, -4, { mode: GameMode.Creative });
    // A source beside it
    t.set(0, 0, 0, THERMITE);
    t.set(1, 0, 0, "minecraft:lava");
    await t.wait(2);
    t.equal(typeAt(t, 0, 0, 0), BURNING, "beside a source");
    // Put beside lava
    t.fill(4, 0, 0, 8, 0, 2, "minecraft:stone");
    t.set(6, 0, 1, "minecraft:lava");
    await t.wait(2);
    t.set(7, 0, 1, THERMITE);
    await t.wait(2);
    t.equal(typeAt(t, 7, 0, 1), BURNING, "put beside a source");
    // From a bucket
    t.set(-6, 0, 0, THERMITE);
    click(p, t, -6, -1, 1, "minecraft:lava_bucket");
    await t.until(() => typeAt(t, -6, 0, 0) === BURNING, 10, "beside a bucket that is poured out");
    // From a dispenser
    t.set(-12, 0, 0, "minecraft:dispenser", { facing_direction: 5 });
    t.block(-12, 0, 0).getComponent("minecraft:inventory").container.setItem(0, new ItemStack("minecraft:lava_bucket"));
    t.set(-11, 1, 0, THERMITE);
    t.set(-13, 0, 0, "minecraft:redstone_block");
    await t.until(() => typeAt(t, -11, 1, 0) === BURNING, 20, "beside a dispenser");
    // Lava that flows there
    t.fill(0, 0, 8, 8, 0, 10, "minecraft:stone");
    t.fill(1, 0, 9, 7, 0, 9, "minecraft:air");
    t.set(5, 0, 9, THERMITE);
    t.set(1, 0, 9, "minecraft:flowing_lava");
    await t.wait(10);
    t.equal(typeAt(t, 5, 0, 9), THERMITE, "before the lava is there");
    await t.until(() => typeAt(t, 5, 0, 9) === BURNING, 200, "when lava flows there");
}, { ticks: 800 });

test("nothing else lights it", async (t) => {
    const p = t.player(0, 0, -3);
    t.set(0, 0, 0, THERMITE);
    for (const item of ["minecraft:flint_and_steel", "minecraft:fire_charge"]) {
        click(p, t, 0, 0, 0, item, "North");
        await t.wait(4);
        t.equal(typeAt(t, 0, 0, 0), THERMITE, `after ${item}`);
        t.ok(t.block(0, 0, -1).isAir, `${item} makes fire`);
        t.equal(t.held(p)?.typeId, item, "what is in the hand");
    }
    t.set(1, 0, 0, "minecraft:fire");
    t.set(0, 1, 0, "minecraft:fire");
    t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(0.5, 1, 0.5));
    await t.wait(40);
    t.equal(typeAt(t, 0, 0, 0), THERMITE, "after fire and lightning");
    t.fill(-1, 0, -1, 1, 1, 1, "minecraft:air");
    t.set(0, 0, 0, THERMITE);
    t.set(1, 0, 0, "minecraft:magma");
    t.set(-1, 0, 0, "minecraft:campfire");
    t.fill(6, 0, 0, 8, 2, 2, THERMITE);
    t.dimension.createExplosion(t.at(9.5, 1, 1), 2, { breaksBlocks: true, causesFire: true });
    await t.wait(60);
    t.equal(t.count(-10, 0, -10, 12, 5, 12, BURNING), 0, "thermite that burns");
    t.ok(t.count(6, 0, 0, 8, 2, 2, THERMITE) < 27, "the explosion broke nothing");
}, { alone: true });

test("whoever touches or stands on burning thermite is hurt", async (t) => {
    t.fill(-1, -1, -1, 1, -1, 1, "minecraft:stone");
    // Mobs vanish where nobody is
    t.player(8, 0, 0, { mode: GameMode.Creative });
    // Burns for the whole test, as the lava would hide it
    const burn = () => t.set(0, 0, 0, BURNING);
    burn();
    const on = t.spawn("minecraft:cow", 0, 1, 0), beside = t.spawn("minecraft:pig", 3, 0, 0), full = [t.health(on), t.health(beside)];
    let hits = 0, fire = 0;
    const heard = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => {
        if (hurtEntity.id !== on.id) return;
        t.log("hurt", damage, damageSource.cause, "tick", system.currentTick);
        if (damageSource.cause === EntityDamageCause.magma) { hits++; t.near(damage, 2, 0.01, "damage"); }
        else fire++;
    });
    try {
        await t.until(() => hits >= 2, 40, "the cow is hurt twice");
        t.ok(on.getComponent("minecraft:onfire"), "the cow doesn't burn");
        t.equal(t.health(beside), full[1], "the pig that stands away");
        t.log("hits", hits, "by fire", fire, "health", t.health(on), "of", full[0]);
    } finally {
        world.afterEvents.entityHurt.unsubscribe(heard);
    }
});

test("water around the lava makes obsidian", async (t) => {
    t.fill(-4, 0, -4, 4, 4, 4, "minecraft:stone");
    t.fill(-2, 1, -2, 2, 4, 2, "minecraft:water");
    t.set(0, 1, 0, THERMITE);
    t.set(0, 0, 0, THERMITE);
    t.set(0, 0, 0, BURNING);
    await t.until(() => typeAt(t, 0, 1, 0) === BURNING, 40, "it burns under water");
    await t.until(() => typeAt(t, 0, 1, 0) === "minecraft:obsidian", 120, "obsidian under water");
    await t.wait(40);
    t.equal(t.count(-4, 0, -4, 4, 4, 4, BURNING) + t.count(-4, 0, -4, 4, 4, 4, THERMITE), 0, "thermite left");
}, { ticks: 800 });

test("burning thermite can't be stopped, moved or taken", async (t) => {
    const p = t.player(0, 0, -3);
    t.set(0, 0, 0, BURNING);
    t.hold(p, "minecraft:netherite_pickaxe");
    p.lookAtBlock(t.at(0, 0, 0));
    p.breakBlock(t.at(0, 0, 0));
    t.set(4, 0, 0, BURNING);
    t.set(3, 0, 0, "minecraft:piston", { facing_direction: 4 });
    t.set(3, 0, 1, "minecraft:redstone_block");
    t.set(8, 0, 0, BURNING);
    t.dimension.createExplosion(t.at(8.5, 1.2, 0.5), 5, { breaksBlocks: true });
    await t.wait(12);
    t.equal(typeAt(t, 0, 0, 0), BURNING, "the one that is mined");
    t.equal(typeAt(t, 4, 0, 0), BURNING, "the one that is pushed");
    t.equal(typeAt(t, 8, 0, 0), BURNING, "the one that is blown up");
    // Or it would reach into the lava later
    t.set(3, 0, 1, "minecraft:air");
    try {
        await t.until(() => [0, 4, 8].every((x) => LAVA.has(typeAt(t, x, 0, 0))), 60, "all are lava");
    } finally {
        t.log("in the end", ...[0, 4, 8].map((x) => `${typeAt(t, x, 0, 0)} ${JSON.stringify(t.block(x, 0, 0).permutation.getAllStates())}`));
    }
    t.equal(t.dropped(THERMITE) + t.dropped(BURNING) + t.carried(p, THERMITE) + t.carried(p, BURNING), 0, "what one gets");
});

test("a chain of a thousand", async (t) => {
    // A long snake that goes over many chunks, and a big heap
    const snake = [];
    for (let z = -36; z <= 36; z += 4) for (let i = -36; i <= 36; i++) snake.push([i, z]);
    for (let z = -36; z < 36; z += 4) for (let k = 1; k < 4; k++) snake.push([(z + 36) % 8 ? -36 : 36, z + k]);
    for (const [x, z] of snake) t.set(x, 0, z, THERMITE);
    t.fill(-5, 1, -5, 4, 10, 4, THERMITE);
    const all = snake.length + 1000;
    t.log("blocks", all);
    lightFromAbove(t, 0, 10, 0);
    let slowest = 0, most = 0, last = Date.now();
    const count = (type) => t.count(-38, 0, -38, 38, 12, 38, type);
    for (let i = 0; i < 2400; i++) {
        await t.wait(1);
        const now = Date.now();
        slowest = Math.max(slowest, now - last);
        last = now;
        if (i % 20) continue;
        most = Math.max(most, count(BURNING));
        if (i > 100 && count(BURNING) === 0) break;
        last = Date.now();
    }
    t.log("most at once", most, "slowest tick", slowest, "ms, left", count(THERMITE));
    t.equal(count(THERMITE), 0, "thermite left");
    t.equal(count(BURNING), 0, "thermite that burns for ever");
}, { ticks: 4000, alone: true });

test("powder, TNT and thermite side by side", async (t) => {
    basin(t);
    t.fill(-6, -1, -6, 6, -1, 6, "minecraft:stone");
    // Two lines of powder to the same one
    t.set(0, 0, 0, THERMITE);
    for (const x of [-3, -2, -1, 1, 2, 3]) t.set(x, 0, 0, POWDER);
    t.set(-3, 0, 0, POWDER, { [`${Q}burning`]: 1 });
    t.set(3, 0, 0, POWDER, { [`${Q}burning`]: 1 });
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 0)), 120, "lava after two flames");
    t.fill(-6, 0, -6, 6, 3, 6, "minecraft:air");
    // TNT beside it isn't lit by thermite, but by the powder
    t.set(0, 0, 0, THERMITE);
    t.set(1, 0, 0, "minecraft:tnt");
    t.set(0, 0, 1, POWDER);
    t.set(1, 0, 1, POWDER);
    t.set(0, 0, 1, POWDER, { [`${Q}burning`]: 1 });
    await t.until(() => t.entities("minecraft:tnt").length === 1, 60, "the TNT is lit");
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 0)) || typeAt(t, 0, 0, 0) === BURNING, 60, "the thermite too");
    await t.until(() => t.entities("minecraft:tnt").length === 0, 120, "it goes off");
    await t.wait(60);
    t.equal(t.count(-6, -2, -6, 6, 3, 6, BURNING), 0, "thermite that burns for ever");
}, { ticks: 800 });

test("in the Nether too", async (t) => {
    t.set(0, 0, 0, THERMITE);
    t.set(0, 1, 0, "minecraft:lava");
    await t.until(() => typeAt(t, 0, 0, 0) === BURNING, 10, "it burns in the Nether");
    await t.wait(2);
    t.equal(t.block(1, 0, 0).getLightLevel(), 14, "its light");
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 0)), 80, "lava in the Nether");
}, { dimension: "nether" });

test("commands that put it somewhere", async (t) => {
    const { x, y, z } = t.at(0, 0, 0);
    t.dimension.runCommand(`setblock ${x} ${y} ${z} ${BURNING} ["quality_of_life:age"=3]`);
    t.dimension.runCommand(`setblock ${x + 4} ${y} ${z} ${BURNING}`);
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 0)) && LAVA.has(typeAt(t, 4, 0, 0)), 80, "they burn away");
    t.fill(-8, 0, -8, 12, 0, 8, "minecraft:air");
    await t.wait(20);
    t.fill(-8, 0, -8, 12, 0, 8, "minecraft:air");
    t.dimension.runCommand(`fill ${x} ${y} ${z} ${x + 4} ${y} ${z} ${THERMITE}`);
    await t.wait(60);
    t.equal(t.count(0, 0, 0, 4, 0, 0, THERMITE), 5, "what doesn't burn");
    t.fill(-6, 0, -6, 10, 0, 6, "minecraft:air");
});

test("across the edge of the loaded land", async (t) => {
    // A line that starts on this land and goes on where nothing is loaded
    const { dimension } = t, [y, z] = [t.at(0, 0, 0).y, t.at(0, 0, 0).z], from = t.at(0, 0, 0).x, to = from + 110;
    const areas = world.tickingAreaManager;
    const far = { dimension, from: { x: from + 64, y, z: z - 8 }, to: { x: to, y, z: z + 8 } };
    await areas.createTickingArea("thermite_far", far);
    await t.until(() => dimension.isChunkLoaded({ x: to, y, z }), 200, "the land is loaded");
    dimension.fillBlocks(new BlockVolume({ x: from, y, z }, { x: to, y, z }), BlockPermutation.resolve(THERMITE), { ignoreChunkBoundErrors: true });
    areas.removeTickingArea("thermite_far");
    await t.until(() => !dimension.isChunkLoaded({ x: to, y, z }), 400, "the land is gone again");
    t.set(0, 1, 0, "minecraft:lava");
    await t.wait(900);
    const near = [...dimension.getBlocks(new BlockVolume({ x: from, y, z }, { x: to, y, z }), { includeTypes: [THERMITE, BURNING] }, true).getBlockLocationIterator()].length;
    t.log("left where one sees it", near);
    await areas.createTickingArea("thermite_far", { ...far, from: { ...far.from, x: from + 32 } });
    try {
        await t.until(() => dimension.isChunkLoaded({ x: to, y, z }), 200, "the land is loaded again");
        const left = () => [...dimension.getBlocks(new BlockVolume({ x: from, y, z }, { x: to, y, z }), { includeTypes: [THERMITE, BURNING] }, true).getBlockLocationIterator()].length;
        const start = left();
        t.ok(start > 20, `only ${start} are left beyond the edge`);
        const ticks = await t.until(() => left() === 0, 1600, "the fire goes on to the end");
        t.log("beyond the edge", start, "blocks in", ticks, "ticks");
    } finally {
        dimension.fillBlocks(new BlockVolume({ x: from - 8, y, z: z - 8 }, { x: to + 8, y: y + 2, z: z + 8 }), "minecraft:air", { ignoreChunkBoundErrors: true });
        areas.removeTickingArea("thermite_far");
    }
}, { ticks: 4000, alone: true });

restartTest("thermite that burns while the world is closed", async (t) => {
    basin(t, 12);
    t.fill(-12, -1, -12, 12, -1, 12, "minecraft:stone");
    t.fill(-10, 0, 0, 10, 0, 0, THERMITE);
    t.set(0, 0, 6, THERMITE);
    await t.together();
    await t.wait(CLOSING - 45);
    lightFromAbove(t, -10, 0, 0);
    await t.wait(25);
    t.set(0, 0, 6, BURNING);
}, async (t) => {
    t.log("after opening it again", t.count(-10, 0, 0, 10, 0, 0, THERMITE), "cold,", t.count(-10, 0, 0, 10, 0, 0, BURNING), "burning");
    t.ok(t.count(-10, 0, 0, 10, 0, 0, THERMITE) > 5, "it is all over already");
    await t.until(() => t.count(-10, 0, 0, 10, 0, 0, THERMITE) + t.count(-10, 0, 0, 10, 0, 0, BURNING) === 0, 400, "all burns away");
    await t.until(() => LAVA.has(typeAt(t, 0, 0, 6)), 100, "the one that was just lit");
}, { ticks: 1200 });
