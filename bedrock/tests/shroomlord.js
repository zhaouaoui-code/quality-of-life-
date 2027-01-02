import { BlockVolume, Difficulty, Direction, EntityDamageCause, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const LORD = "quality_of_life:shroomlord";
const HEART = "quality_of_life:spore_heart";
const STEM = "minecraft:mushroom_stem";
const CAP = "quality_of_life:red_mushroom_cap";
const CHESTPLATE = "quality_of_life:spore_chestplate";
const BROKEN = "quality_of_life:spore_chestplate_broken";
const TISSUE = "quality_of_life:mushroom_tissue";
const KINDS = ["brown", "red", "warped", "crimson"];
const r = (n) => Math.round(n * 100) / 100;
const short = (v) => (v ? [r(v.x), r(v.y), r(v.z)] : v);
const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);
/** The lines below the name of an item, as far as they come from the chestplate. */
const linesOf = (stack) => stack?.getRawLore().flatMap((line) => JSON.stringify(line).match(/spore_chestplate\.lore[\w.]*/g) ?? []).join() ?? "nothing";

/** The T of stems with a heart in it. */
function buildT(t, x, z, alongZ = false) {
    t.set(x, 0, z, STEM);
    t.set(x, 1, z, HEART);
    for (const side of [-1, 1]) t.set(alongZ ? x : x + side, 1, alongZ ? z + side : z, STEM);
}
const act = (lord) => (lord.isValid ? lord.getProperty("quality_of_life:act") : -1);
/** A hook that is only there in tests. */
const tell = (lord, hook, number) => lord.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
/** A Shroomlord who has grown already. */
async function grown(t, x, z, pause = 100000) {
    const lord = t.spawn(LORD, x, 0, z);
    await t.wait(2);
    tell(lord, "act", 0);
    lord.getComponent("minecraft:health").resetToMaxValue();
    tell(lord, "next_spores", pause);
    tell(lord, "next_smash", pause);
    return lord;
}
/** Writes down whoever is hurt. */
function watchHurt(t, entity) {
    const found = [];
    const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource }) => {
        if (hurtEntity.id === entity.id) found.push({ damage: r(damage), cause: damageSource.cause, by: damageSource.damagingEntity?.typeId, tick: system.currentTick });
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
    return found;
}
/** What the spores hit. */
function watchSpores(t) {
    const found = [];
    const body = world.afterEvents.projectileHitEntity.subscribe((e) => {
        if (e.dimension.id === t.dimension.id && Math.hypot(e.location.x - t.origin.x, e.location.z - t.origin.z) < 60) found.push([e.projectile?.typeId, "hits", e.getEntityHit()?.entity?.typeId, short(t.relative(e.location))]);
    });
    const block = world.afterEvents.projectileHitBlock.subscribe((e) => {
        if (Math.hypot(e.location.x - t.origin.x, e.location.z - t.origin.z) < 60) found.push([e.projectile?.typeId, "hits", e.getBlockHit()?.block?.typeId, short(t.relative(e.location))]);
    });
    t.cleanup.push(() => world.afterEvents.projectileHitEntity.unsubscribe(body), () => world.afterEvents.projectileHitBlock.unsubscribe(block));
    return found;
}
const keepAlive = (t, player) => {
    const id = system.runInterval(() => {
        if (player.isValid) player.getComponent("minecraft:health").resetToMaxValue();
    }, 1);
    t.cleanup.push(() => system.clearRun(id));
    return () => system.clearRun(id);
};

const SIDES = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] };
const facesInside = (chest, heart) => {
    const [x, z] = SIDES[chest.permutation.getState("minecraft:cardinal_direction")];
    return x * (heart.x - chest.location.x) + z * (heart.z - chest.location.z) > 0;
};
/** What falls out of a chest or a shelf. */
async function breakOpen(t, place) {
    const dimension = world.getDimension("overworld"), { typeId } = dimension.getBlock(place);
    dimension.runCommand(`setblock ${place.x} ${place.y} ${place.z} air destroy`);
    await t.wait(2);
    const items = dimension.getEntities({ type: "minecraft:item", location: place, maxDistance: 3 });
    const text = items.map((e) => e.getComponent("minecraft:item").itemStack).filter((s) => s.typeId !== typeId).map((s) => `${s.amount} ${s.typeId.split(":")[1]}`).sort().join(", ");
    items.forEach((e) => e.remove());
    return text;
}

test("the hut", async (t) => {
    world.structureManager.placeJigsawStructure("quality_of_life:mushroom_hut", t.dimension, t.at(0, 130, 0), { ignoreStartHeight: true });
    await t.wait(5);
    const hearts = [...t.dimension.getBlocks(new BlockVolume(t.at(-35, 110, -35), t.at(35, 180, 35)), { includeTypes: [HEART] }, true).getBlockLocationIterator()];
    t.equal(hearts.length, 1, "hearts");
    const heart = hearts[0];
    const count = (type) => [...t.dimension.getBlocks(new BlockVolume({ x: heart.x - 13, y: heart.y - 2, z: heart.z - 13 }, { x: heart.x + 13, y: heart.y + 19, z: heart.z + 13 }), { includeTypes: [type] }, true).getBlockLocationIterator()];
    const block = (place) => t.dimension.getBlock(place);
    for (const [x, y, z] of [[0, -1, 0]]) t.equal(block({ x: heart.x + x, y: heart.y + y, z: heart.z + z }).typeId, STEM, "below the heart");
    const arms = [[1, 0], [0, 1]].filter(([x, z]) => [1, -1].every((side) => block({ x: heart.x + x * side, y: heart.y, z: heart.z + z * side }).typeId === STEM));
    t.equal(arms.length, 1, "pairs of arms");
    const chests = count("minecraft:chest");
    t.equal(chests.length, 3, "chests");
    for (const place of chests) t.ok(facesInside(block(place), heart), "a chest looks at the wall");
    const loot = [];
    for (const place of chests) loot.push(await breakOpen(t, place));
    t.log("chests", loot);
    t.ok(loot.every((items) => items.split(", ").length >= 4), "a chest without loot");
    const shelves = [];
    for (const place of count("minecraft:dark_oak_shelf")) shelves.push(await breakOpen(t, place));
    t.log("shelves", shelves);
    t.equal(shelves.length, 3, "shelves");
    t.ok(![...loot, ...shelves].some((items) => items.includes("_spores")), "spores, which nobody should find any more");
    // One that is opened instead
    world.structureManager.placeJigsawStructure("quality_of_life:mushroom_hut", t.dimension, t.at(0, 200, 0), { ignoreStartHeight: true });
    await t.wait(5);
    const [other] = [...t.dimension.getBlocks(new BlockVolume(t.at(-35, 182, -35), t.at(35, 250, 35)), { includeTypes: ["minecraft:chest"] }, true).getBlockLocationIterator()];
    const thief = t.player(3, 0, 3);
    thief.teleport({ x: other.x + 0.5, y: other.y + 1, z: other.z + 0.5 });
    await t.wait(5);
    thief.interactWithBlock(other, Direction.Up);
    await t.wait(5);
    const container = block(other).getComponent("minecraft:inventory").container;
    t.log("opened", Array.from({ length: container.size }, (_, i) => container.getItem(i)).filter(Boolean).map((s) => `${s.amount} ${s.typeId.split(":")[1]}`).sort().join(", "));
    t.cleanup.push(() => t.dimension.runCommand(`fill ${t.at(-15, 198, -15).x} ${t.at(0, 198, 0).y} ${t.at(0, 0, -15).z} ${t.at(15, 0, 0).x} ${t.at(0, 210, 0).y} ${t.at(0, 0, 15).z} air`));
    for (const [type, amount] of [["minecraft:bookshelf", 6], ["minecraft:lantern", 10], ["minecraft:campfire", 1], ["minecraft:bed", 2], ["minecraft:spruce_trapdoor", 4], ["minecraft:crafting_table", 1], ["minecraft:flower_pot", 6]]) t.equal(count(type).length, amount, type);
    // The trapdoors stand around the fire of the chimney like a collar.
    const [fire] = count("minecraft:campfire");
    for (const place of count("minecraft:spruce_trapdoor")) {
        t.equal(Math.abs(place.x - fire.x) + Math.abs(place.z - fire.z), 1, "from a trapdoor to the fire");
        const hit = t.dimension.getBlockFromRay({ x: place.x + 0.5, y: place.y + 0.5, z: place.z + 0.5 }, { x: fire.x - place.x, y: 0, z: fire.z - place.z }, { maxDistance: 1 });
        t.equal(hit?.block.typeId, "minecraft:spruce_trapdoor", "what stands between a trapdoor and the fire");
    }
    // The stairs are turned around and make a table below the windows: nobody gets through at the wall, but there is a gap in front of it.
    const stairs = count("minecraft:dark_oak_stairs");
    t.equal(stairs.length, 4, "stairs");
    for (const place of stairs) {
        const way = { x: place.x - heart.x, z: place.z - heart.z };
        const out = Math.abs(way.x) > Math.abs(way.z) ? { x: Math.sign(way.x), y: 0, z: 0 } : { x: 0, y: 0, z: Math.sign(way.z) };
        const hit = t.dimension.getBlockFromRay({ x: place.x + 0.5 - 0.49 * out.x, y: place.y + 0.25, z: place.z + 0.5 - 0.49 * out.z }, out, { maxDistance: 2 });
        t.ok(hit?.block.typeId === "minecraft:dark_oak_stairs" && Math.abs(Math.abs(hit.faceLocation.x * out.x + hit.faceLocation.z * out.z) - 0.5) < 0.05, `the stairs at ${JSON.stringify(place)}: ${JSON.stringify(hit?.faceLocation)}`);
    }
    // In the hut he has room, whatever stands around.
    const player = t.player(0, 0, 0);
    player.teleport({ x: heart.x + 3.5, y: heart.y - 1, z: heart.z + 3.5 });
    player.setItem(new ItemStack(CAP), 0, true);
    await t.wait(10);
    player.useItemInSlotOnBlock(0, heart, Direction.Up);
    await t.wait(5);
    const [lord] = t.entities(LORD, 200);
    t.ok(lord, "nobody awakens in the hut");
    t.log("he stands", short(lord.location), "heart", heart);
}, { ticks: 400 });

test("the heart brings him to life", async (t) => {
    const player = t.player(0, 0, -4);
    player.setItem(new ItemStack(CAP), 0, true);
    await t.wait(10);
    const use = async () => {
        // It only works after the hand has rested for a moment.
        for (let i = 0; i < 3 && t.block(0, 1, 0).typeId === HEART && !player.useItemInSlotOnBlock(0, t.at(0, 1, 0), Direction.Up); i++) await t.wait(6);
        await t.wait(12);
    };
    const nothing = (why) => {
        t.equal(t.entities(LORD).length, 0, `Shroomlords ${why}`);
        t.equal(t.block(0, 1, 0).typeId, HEART, `the heart ${why}`);
        t.equal(t.carried(player, CAP), 1, `caps ${why}`);
        t.equal(player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Head)?.typeId, undefined, `on the head ${why}`);
    };
    t.set(0, 1, 0, HEART);
    await use();
    nothing("without stems");
    t.set(0, 0, 0, STEM);
    t.set(1, 1, 0, STEM);
    await use();
    nothing("with one arm");
    t.set(0, 1, 1, STEM);
    await use();
    nothing("with arms around the corner");
    t.set(0, 1, 1, "minecraft:air");
    t.set(-1, 1, 0, STEM);
    t.set(1, 3, 1, "minecraft:stone");
    await use();
    nothing("without room");
    t.equal(t.block(-1, 1, 0).typeId, STEM, "the arm without room");
    t.set(1, 3, 1, "minecraft:air");
    player.setGameMode(GameMode.Adventure);
    await use();
    nothing("in adventure mode");
    player.setGameMode(GameMode.Survival);
    // Flowers and leaves are no problem for him.
    t.set(1, 2, 1, "minecraft:oak_leaves");
    t.set(1, 0, 1, "minecraft:poppy");
    await use();
    const [lord] = t.entities(LORD);
    t.ok(lord, "nobody awakens");
    t.equal(t.carried(player, CAP), 0, "caps that are left");
    for (const [x, y] of [[0, 0], [0, 1], [1, 1], [-1, 1]]) t.equal(t.block(x, y, 0).typeId, "minecraft:air", `the T at ${x}, ${y}`);
    t.near(flat(t.relative(lord.location), { x: 0.5, z: 0.5 }), 0, 0.05, "where he stands");
    t.equal(t.block(1, 2, 1).typeId, "minecraft:air", "the leaves");
    const way = Math.atan2(lord.location.x - player.location.x, player.location.z - lord.location.z) * 180 / Math.PI;
    const past = () => r(((lord.getRotation().y - way) % 360 + 540) % 360 - 180);
    const looks = [];
    while (act(lord) === 1) {
        looks.push(past());
        await t.wait(1);
    }
    t.ok(looks.length > 30 && looks.every((angle) => Math.abs(angle) < 2), `he looks past the player while he grows: ${looks}`);
}, { ticks: 400 });

test("he awakens", async (t) => {
    const player = t.player(0, 0, -6);
    await t.wait(10);
    const hurt = watchHurt(t, player);
    const lord = t.spawn(LORD, 0, 0, 0);
    const mine = watchHurt(t, lord);
    const health = [];
    let acts = "";
    const start = system.currentTick;
    for (let i = 0; i < 90; i++) {
        await t.wait(1);
        if (i % 10 === 0) health.push(r(t.health(lord)));
        if (i === 20) {
            t.log("hitting him", lord.applyDamage(20, { cause: EntityDamageCause.entityAttack, damagingEntity: player }));
            lord.applyDamage(20);
        }
        const now = act(lord);
        if (!acts.endsWith(`${now}`)) acts += ` ${system.currentTick - start}:${now}`;
    }
    t.log("health", health, "acts", acts, "he was hurt", mine, "the player", hurt);
    t.equal(mine.length, 0, "times he was hurt while he grew");
    t.ok(health[2] > 20 && health[2] < 100 && health[6] >= 179, "his health does not fill while he grows");
    const box = lord.getAABB();
    t.near(box.extent.x * 2, 1.8, 0.01, "how wide he is");
    t.near(box.extent.y * 2, 3.6, 0.01, "how high he is");
    t.equal(lord.getComponent("minecraft:health").effectiveMax, 180, "his health");
});

test("he fights", async (t) => {
    const player = t.player(0, 0, -12);
    await t.wait(10);
    keepAlive(t, player);
    const hurt = watchHurt(t, player);
    const lord = t.spawn(LORD, 0, 0, 0);
    let acts = "", last;
    const start = system.currentTick, way = [], faces = [];
    for (let i = 0; i < 560; i++) {
        await t.wait(1);
        const now = act(lord);
        if (now !== last) {
            last = now;
            const to = { x: player.location.x - lord.location.x, z: player.location.z - lord.location.z };
            const yaw = Math.atan2(-to.x, to.z) * 180 / Math.PI;
            acts += ` ${system.currentTick - start}:${now}(${r(flat(player.location, lord.location))})`;
            if (now === 2 || now === 4) faces.push(r(((lord.getRotation().y - yaw) % 360 + 540) % 360 - 180));
        }
        if (i % 20 === 0) way.push(short(t.relative(lord.location)).join("/"));
    }
    t.log("acts", acts);
    t.log("way", way.join(" "));
    t.log("turned away from the player", faces);
    t.log("hurt", hurt);
    t.log("player", short(t.relative(player.location)), player.getTags());
    const hits = hurt.filter(({ by, damage }) => by === LORD && damage > 3.5);
    t.ok(hits.every(({ damage }) => damage <= 8.01), "he hits harder than 8");
    t.ok(hurt.some(({ cause }) => cause === "projectile"), "no spore hits anybody");
    t.ok(way.at(-1) !== way[4], "he does not walk");
}, { ticks: 800 });

test("his fists", async (t) => {
    const player = t.player(0, 0, -3);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    await t.wait(20);
    const hurt = watchHurt(t, player);
    for (let i = 0; i < 3; i++) {
        player.teleport({ ...lord.location, z: lord.location.z - 2.6 });
        player.getComponent("minecraft:health").resetToMaxValue();
        await t.wait(3);
        const before = lord.location;
        hurt.length = 0;
        tell(lord, "next_smash", 0);
        await t.until(() => act(lord) === 4, 20, "he does not lift his fists");
        const from = player.location;
        const start = system.currentTick;
        await t.until(() => hurt.length, 20, "his fists do not hit");
        const tick = system.currentTick - start;
        let high = 0;
        for (let k = 0; k < 30; k++) {
            high = Math.max(high, player.location.y - from.y);
            await t.wait(1);
        }
        t.log("hit", hurt, "after", tick, "thrown", r(high), "high and", r(flat(player.location, from)), "far; he moved", r(flat(before, lord.location)));
        t.ok(hurt[0].damage >= 5.99 && hurt[0].damage <= 8.01, "damage of his fists");
        t.ok(high > 1 && high < 3.5, `thrown ${r(high)} blocks high`);
        tell(lord, "next_smash", 100000);
        await t.wait(10);
    }
    // Whoever steps back in time isn't hit.
    player.teleport({ ...lord.location, z: lord.location.z - 2.6 });
    await t.wait(3);
    hurt.length = 0;
    tell(lord, "next_smash", 0);
    await t.until(() => act(lord) === 4, 20, "he does not lift his fists again");
    await t.wait(4);
    player.teleport({ ...lord.location, z: lord.location.z - 4 });
    await t.wait(20);
    t.equal(hurt.length, 0, "hits although the player stepped back");
}, { ticks: 600 });

for (const [kind, name] of KINDS.entries()) {
    test(`his ${name} spores`, async (t) => {
        const player = t.player(0, 0, -10);
        await t.wait(10);
        const lord = await grown(t, 0, 0);
        await t.wait(6);
        const hurt = watchHurt(t, player), hits = watchSpores(t);
        tell(lord, "spores", kind);
        await t.wait(13);
        const flying = t.entities("quality_of_life:shroomlord_spore");
        t.log("spores", flying.map((s) => [short(t.relative(s.location)), s.getProperty("quality_of_life:kind")]));
        t.equal(flying.length, 3, "spores in the air");
        for (let i = 0; i < 30 && !hurt.length; i++) await t.wait(1);
        await t.wait(3);
        t.log("hits", hits);
        const first = hurt.find(({ cause }) => cause === "projectile");
        t.log("hurt", hurt, "player", short(t.relative(player.location)), player.getEffects().map((e) => [e.typeId, e.duration, e.amplifier]), "fire", player.getComponent("minecraft:onfire")?.onFireTicksRemaining);
        t.near(first?.damage ?? 0, 3, 0.01, "damage of a spore");
        if (name === "brown") t.ok((player.getEffect("poison")?.duration ?? 0) > 60, "no poison");
        if (name === "crimson") t.ok((player.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0) > 20, "no fire");
        if (name === "warped") {
            await t.wait(25);
            const now = t.relative(player.location), far = -9.5 - now.z;
            t.log("pushed", r(far), "blocks back and", r(now.x - 0.5), "to the side");
            t.ok(far > 6 && far < 8.5 && Math.abs(now.x - 0.5) < 1.5 && Math.abs(now.y) < 0.1, `pushed to ${short(now)}`);
            t.near(t.health(player), 17, 0.01, "health after the push");
        }
        if (name === "red") {
            await t.wait(10);
            const stems = t.count(-6, 0, -16, 6, 4, -4, STEM), roots = t.count(-6, 0, -16, 6, 4, -4, "quality_of_life:slowing_roots");
            t.log("stems", stems, "roots", roots);
            // Four columns at least, two blocks high. The one behind him may not find room, because the spore pushes him a little
            t.ok(stems >= 6 && roots >= 6, "he is not locked in");
            const columns = [];
            for (let x = -3; x <= 3; x++) for (let z = -13; z <= -7; z++) if (t.block(x, 0, z).typeId === STEM) columns.push([x, z]);
            t.ok(columns.every(([x, z]) => !columns.some(([a, b]) => Math.abs(a - x) + Math.abs(b - z) === 1)), "columns without a gap in between");
            await t.wait(195);
            t.equal(t.count(-6, 0, -16, 6, 4, -4, STEM), 0, "stems after ten seconds");
        }
        await t.wait(20);
        t.equal(t.entities("quality_of_life:shroomlord_spore").length, 0, "spores that stay");
    }, { ticks: 500 });
}

test("spores burst at a wall", async (t) => {
    const player = t.player(0, 0, -10);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    tell(lord, "spores", 0);
    await t.wait(6);
    t.fill(-6, 0, -8, 6, 5, -8, "minecraft:stone");
    const hurt = watchHurt(t, player);
    await t.wait(40);
    t.equal(hurt.length, 0, "hits through a wall");
    t.equal(player.getEffect("poison"), undefined, "poison through a wall");
    t.equal(t.entities("quality_of_life:shroomlord_spore").length, 0, "spores that stay");
});

test("he calls mushlings", async (t) => {
    const player = t.player(0, 0, -9);
    await t.wait(10);
    keepAlive(t, player);
    const hurt = watchHurt(t, player);
    const lord = await grown(t, 0, 0);
    const all = () => KINDS.flatMap((kind) => t.entities(`quality_of_life:angry_${kind}_mushling`));
    await t.wait(8);
    tell(lord, "call", 0);
    await t.until(() => act(lord) === 7, 20, "he does not call");
    t.equal(all().length, 0, "mushlings before his arms are up");
    await t.wait(16);
    const called = all();
    t.log("called", called.map((m) => [m.typeId, r(flat(m.location, lord.location)), m.getProperty("quality_of_life:grown")]));
    t.ok(called.length >= 3 && called.length <= 4, `${called.length} mushlings`);
    t.ok(called.every((m) => flat(m.location, lord.location) >= 1.9 && flat(m.location, lord.location) <= 4.2), "where they grow");
    t.equal(t.health(called[0]), 6, "their health");
    await t.wait(20);
    t.ok(called.every((m) => m.getProperty("quality_of_life:grown")), "they are not awake");
    await t.until(() => hurt.some(({ by }) => by?.includes("angry")), 150, "they attack nobody");
    t.log("hurt", hurt);
    t.near(hurt.find(({ by }) => by?.includes("angry")).damage, 2, 0.01, "their damage");
    called[0].kill();
    await t.wait(25);
    t.equal(t.entities("minecraft:item").length, 0, "what they drop");
    t.equal(t.entities("minecraft:xp_orb").length, 0, "experience from them");
    // When he dies the others wither.
    lord.applyDamage(1000);
    await t.wait(3);
    t.equal(act(lord), 9, "what he does after a deadly hit");
    t.ok(all().every((m) => m.getProperty("quality_of_life:withering")), "they do not wither");
    await t.wait(25);
    t.equal(all().length, 0, "mushlings after he has lost");
}, { ticks: 700 });

test("angry mushlings wither by themselves", async (t) => {
    const mob = t.spawn("quality_of_life:angry_red_mushling", 0, 0, 0);
    await t.wait(590);
    t.ok(mob.isValid && !mob.getProperty("quality_of_life:withering"), "gone too early");
    await t.wait(40);
    t.ok(!mob.isValid, "still there");
}, { ticks: 800 });

test("warped spores take somebody out of a boat", async (t) => {
    const player = t.player(0, 0, -10);
    await t.wait(10);
    const boat = t.spawn("minecraft:boat", 0, 0, -10);
    await t.wait(5);
    t.ok(boat.getComponent("minecraft:rideable").addRider(player), "the player does not get in");
    const lord = await grown(t, 0, 0);
    await t.wait(6);
    tell(lord, "spores", 2);
    await t.until(() => flat(player.location, boat.location) > 3, 60, "the player stays in the boat");
    await t.wait(20);
    t.log("boat", short(t.relative(boat.location)), "player", short(t.relative(player.location)), player.getComponent("minecraft:riding")?.entityRidingOn?.typeId);
    t.ok(!player.hasComponent("minecraft:riding") && flat(player.location, boat.location) > 3, "the boat comes along");
}, { ticks: 300 });

test("the wind of warped spores", async (t) => {
    // One after the other. The shield stops the damage, but not the wind
    const armor = { none: "", shield: "", netherite: "minecraft:netherite_", alloyed: "quality_of_life:fireproof_netherite_" };
    const far = {};
    for (const [name, type] of Object.entries(armor)) {
        const player = t.player(0, 0, -7);
        if (name === "shield") {
            t.wear(player, "Offhand", "minecraft:shield");
            player.isSneaking = true;
        }
        if (type) for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, type + piece);
        await t.wait(25);
        keepAlive(t, player);
        const lord = await grown(t, 0, 0);
        await t.wait(6);
        const from = player.location, hurt = watchHurt(t, player);
        tell(lord, "spores", 2);
        let fast = 0, high = 0;
        for (let i = 0; i < 70; i++) {
            await t.wait(1);
            const { x, z } = player.getVelocity();
            fast = Math.max(fast, Math.hypot(x, z));
            high = Math.max(high, player.location.y - from.y);
        }
        far[name] = from.z - player.location.z;
        t.log(name, "flew", r(far[name]), "blocks far and", r(high), "high, at most", r(fast), "blocks a tick, hurt", hurt.length);
        t.ok(fast < 1, `too fast: ${r(fast)}`);
        t.ok(high > 0.4 && high < 1.6, `too high: ${r(high)}`);
        lord.remove();
        player.teleport(t.at(14, 0, 14));
        player.disconnect?.();
        await t.wait(5);
    }
    t.ok(far.none > 6 && far.none < 8, `without armor ${r(far.none)}`);
    t.near(far.shield, far.none, 1, "behind a shield");
    t.ok(far.netherite < 0.8 * far.none && far.netherite > 1.5, `netherite armor ${r(far.netherite)}`);
    t.near(far.alloyed, far.netherite, 0.6, "alloyed netherite armor");
}, { ticks: 1200 });

test("spores fly past other monsters", async (t) => {
    const player = t.player(0, 0, -12);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    await t.wait(6);
    const husk = t.spawn("minecraft:husk", 0, 0, -5), cow = t.spawn("minecraft:cow", 0, 0, -8);
    husk.triggerEvent("minecraft:as_adult");
    const hurt = watchHurt(t, player), passed = watchHurt(t, husk), stopped = watchHurt(t, cow);
    await t.wait(2);
    tell(lord, "spores", 0);
    await t.wait(40);
    t.log("monster", passed, t.health(husk), "cow", stopped, "player", hurt);
    t.equal(passed.length, 0, "times the monster was hurt");
    t.ok(hurt.some(({ cause }) => cause === "projectile") || stopped.some(({ cause }) => cause === "projectile"), "nobody behind it was hit");
}, { ticks: 300 });

test("he digs to whoever hides", async (t) => {
    const player = t.player(0, 0, -16);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    // Four walls and a roof of stone
    t.fill(-4, 0, -4, 4, 6, 4, "minecraft:stone", undefined);
    t.fill(-3, 0, -3, 3, 5, 3, "minecraft:air");
    const start = system.currentTick;
    await t.until(() => act(lord) === 5, 200, "he does not dig");
    const tick = system.currentTick - start;
    await t.until(() => act(lord) === 6, 30, "he does not come out");
    await t.wait(1);
    t.log("after", tick, "he comes out", short(t.relative(lord.location)), r(flat(lord.location, player.location)), "blocks away");
    // He walks to the wall first, and only counts from there.
    t.ok(tick >= 95 && tick <= 150, `${tick} ticks until he digs`);
    t.ok(flat(lord.location, player.location) < 7.5 && flat(lord.location, player.location) > 2.5, "where he comes out");
    lord.applyDamage(20);
    await t.wait(4);
    t.equal(t.health(lord), 180, "his health in the ground");
    await t.wait(20);
    lord.applyDamage(10);
    await t.wait(2);
    t.near(t.health(lord), 170, 0.5, "his health when he is out again");
}, { ticks: 500 });

test("he tears down plants", async (t) => {
    const player = t.player(0, 0, -11);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    t.fill(-4, 0, -4, 4, 6, 4, "minecraft:oak_leaves", { persistent_bit: true });
    t.fill(-3, 0, -3, 3, 5, 3, "minecraft:air");
    t.fill(-4, 0, -5, 4, 6, -5, "minecraft:brown_mushroom_block");
    const way = [];
    for (let i = 0; i < 160 && t.relative(lord.location).z > -6; i += 10) {
        await t.wait(10);
        way.push(short(t.relative(lord.location)).join("/"));
    }
    t.log("way", way.join(" "), "act", act(lord));
    t.ok(t.relative(lord.location).z <= -6, "he does not get through leaves and mushrooms");
    t.equal(t.entities("minecraft:item").length, 0, "items from what he tore down");
}, { ticks: 400 });

test("he walks around, up steps, and through roots", async (t) => {
    const player = t.player(0, 2, -16);
    t.fill(-6, 0, -20, 6, 0, -5, "minecraft:stone");
    t.fill(-6, 1, -20, 6, 1, -9, "minecraft:stone");
    t.fill(-6, 0, -4, 6, 0, -2, "quality_of_life:slowing_roots");
    t.fill(-6, 0, -1, 6, 0, -1, "minecraft:web");
    await t.wait(10);
    const lord = await grown(t, 0, 2);
    const way = [];
    for (let i = 0; i < 200 && flat(lord.location, player.location) > 4; i += 10) {
        await t.wait(10);
        way.push(short(t.relative(lord.location)).join("/"));
    }
    t.log("way", way.join(" "), "act", act(lord));
    t.ok(flat(lord.location, player.location) <= 4.2, "he does not get there");
    t.near(t.relative(lord.location).y, 2, 0.01, "how high he is");
}, { ticks: 400 });

test("a fall does not hurt him", async (t) => {
    const lord = await grown(t, 0, 0);
    const hurt = watchHurt(t, lord);
    lord.teleport(t.at(0.5, 25, 0.5));
    await t.wait(5);
    await t.until(() => lord.isOnGround, 100, "he does not come down");
    await t.wait(3);
    t.near(t.relative(lord.location).y, 0, 0.01, "where he lands");
    t.equal(`${hurt.length} ${t.health(lord)}`, "0 180", "how often he was hurt, and his health");
});

test("no minecart catches him", async (t) => {
    const player = t.player(0, 0, -16);
    for (const x of [-1, 0, 1]) t.set(x, 0, -5, "minecraft:rail", { rail_direction: 1 });
    await t.wait(10);
    const carts = [-1, 0, 1].map((x) => t.spawn("minecraft:minecart", x, 0, -5));
    const lord = await grown(t, 0, 0);
    let caught = 0, row = 0, longest = 0;
    const way = [];
    for (let i = 0; i < 300 && flat(lord.location, player.location) > 4; i++) {
        await t.wait(1);
        if (i % 20 === 0) way.push(short(t.relative(lord.location)));
        row = lord.hasComponent("minecraft:riding") ? row + 1 : 0;
        if (row) caught++;
        longest = Math.max(longest, row);
    }
    t.log("in a minecart for", caught, "ticks,", longest, "at once; his way", way, "carts", carts.map((cart) => cart.isValid && short(t.relative(cart.location))));
    t.ok(longest <= 2, `${longest} ticks in a minecart`);
    t.ok(flat(lord.location, player.location) <= 4.2, "he does not get past them");
}, { ticks: 400 });

test("the lightning bolt of the hammer", async (t) => {
    const player = t.player(0, 0, -12);
    await t.wait(10);
    const lord = t.spawn(LORD, 0, 0, 0);
    /** The same as in scripts/hammer/bolt.js. */
    const strike = () => lord.applyDamage(25, { cause: EntityDamageCause.override, damagingEntity: player });
    const hurt = watchHurt(t, lord);
    await t.wait(6);
    const young = t.health(lord);
    strike();
    await t.wait(3);
    t.ok(lord.isValid && act(lord) === 1 && t.health(lord) >= young, `while he grows: ${lord.isValid && [act(lord), young, t.health(lord)]}`);
    t.equal(hurt.length, 0, "times he was hurt while he grew");
    await t.until(() => act(lord) === 0, 100, "he does not awaken");
    tell(lord, "next_spores", 100000);
    await t.wait(2);
    // With a real hammer
    player.setItem(new ItemStack("quality_of_life:thors_hammer_charged"), 0, true);
    await t.wait(5);
    player.lookAtEntity(lord);
    await t.wait(4);
    player.useItemInSlot(0);
    await t.wait(42);
    player.stopUsingItem();
    await t.wait(3);
    t.log("hurt", hurt);
    t.equal(`${hurt.length} ${r(t.health(lord))}`, "1 155", "how often he was hurt, and his health after a bolt");
    tell(lord, "act", 5);
    await t.wait(1);
    strike();
    await t.wait(2);
    t.near(t.health(lord), 155, 0.1, "his health after a bolt while he digs");
    await t.until(() => act(lord) === 0, 100, "he stays in the ground");
    // The last one
    lord.getComponent("minecraft:health").setCurrentValue(20);
    strike();
    await t.wait(2);
    t.ok(lord.isValid, "gone at once");
    t.equal(act(lord), 9, "what he does after the last bolt");
    strike();
    await t.wait(20);
    t.ok(lord.isValid && t.health(lord) > 0, "gone while he falls apart");
    await t.until(() => !lord.isValid || t.health(lord) <= 0, 60, "he never falls apart");
    await t.wait(5);
    t.equal(t.carried(player, CHESTPLATE) + t.dropped(CHESTPLATE), 1, "chestplates");
}, { ticks: 500 });

test("a command ends everything", async (t) => {
    const player = t.player(0, 0, -8);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    await t.wait(6);
    t.ok(player.hasTag("quality_of_life:shroomlord_prey"), "he is after nobody");
    tell(lord, "spores", 0);
    await t.wait(2);
    lord.runCommand("kill @s");
    await t.wait(2);
    t.ok(!player.hasTag("quality_of_life:shroomlord_prey"), "he is still after somebody");
    for (let i = 0; i < 20; i++) {
        t.equal(t.entities("quality_of_life:shroomlord_spore").length, 0, "spores of a dead one");
        await t.wait(1);
    }
    t.ok(!lord.isValid || t.health(lord) <= 0, "he still lives");
});

test("angry mushlings push only half", async (t) => {
    const ways = [];
    for (const [i, type] of ["minecraft:cow", "quality_of_life:angry_brown_mushling"].entries()) {
        const player = t.player(i * 12 - 6, 0, 0), mob = t.spawn(type, i * 12 - 6, 0, 3);
        await t.wait(8);
        const before = player.location;
        player.applyDamage(2, { cause: EntityDamageCause.entityAttack, damagingEntity: mob });
        await t.wait(1);
        const first = player.getVelocity();
        let high = 0;
        for (let k = 0; k < 15; k++) {
            await t.wait(1);
            high = Math.max(high, player.location.y - before.y);
        }
        mob.remove();
        ways.push([Math.hypot(first.x, first.z), first.y, flat(player.location, before), high].map(r));
    }
    t.log("how fast a cow and a mushling push, and how far", ways);
    for (const i of [0, 1]) t.near(ways[1][i] / ways[0][i], 0.5, 0.05, i ? "the push upwards" : "the push away");
});

test("the green spores", async (t) => {
    const near = t.player(0, 0, -3), far = t.player(0, 0, 7), safe = t.player(7, 0, 0), away = t.player(-11, 0, 0);
    await t.wait(10);
    t.fill(5, 0, -3, 5, 4, 3, "minecraft:stone");
    const lord = await grown(t, 0, 0);
    const hurt = [near, far, safe, away].map((player) => watchHurt(t, player));
    lord.getComponent("minecraft:health").setCurrentValue(46);
    await t.wait(10);
    t.equal(act(lord), 0, "what he does with a bit more than a quarter");
    lord.applyDamage(3);
    await t.wait(3);
    t.equal(act(lord), 8, "what he does with less than a quarter");
    t.equal(lord.getProperty("quality_of_life:kind"), 4, "what he is full of");
    const start = system.currentTick;
    await t.until(() => hurt[0].length, 60, "nobody is hurt");
    const tick = system.currentTick - start;
    await t.wait(10);
    t.log("after", tick, "hurt", hurt);
    t.near(tick, 38, 3, "ticks until they burst out");
    t.near(hurt[0][0].damage, 5, 0.9, "damage near him");
    t.near(hurt[1][0]?.damage ?? 0, 2.7, 0.5, "damage further away");
    t.equal(hurt[2].length + hurt[3].length, 0, "hits behind the wall and further away");
    t.ok((near.getEffect("nausea")?.duration ?? 0) > 170, "no nausea");
    await t.wait(15);
    t.equal(act(lord), 0, "what he does afterwards");
    lord.applyDamage(3);
    await t.wait(10);
    t.ok(act(lord) !== 8, "they burst out of him twice");
}, { ticks: 400 });

test("when he is angry", async (t) => {
    const player = t.player(0, 0, -14);
    await t.wait(10);
    keepAlive(t, player);
    const lord = await grown(t, 0, 0);
    lord.getComponent("minecraft:health").setCurrentValue(85);
    await t.wait(25);
    t.equal(lord.getProperty("quality_of_life:angry"), true, "angry");
    t.near(lord.getComponent("minecraft:movement").currentValue, 0.3, 0.001, "his speed");
    tell(lord, "spores", 0);
    await t.wait(13);
    t.equal(t.entities("quality_of_life:shroomlord_spore").length, 5, "spores at once");
});

test("no hit that is weaker than his health kills him", async (t) => {
    const wrong = [], left = (damage) => damage * (1 - Math.max(4 / 5, 4 - damage / 2) / 25);
    // What he had before, and how hard he is hit. Magic gets past armor
    const tries = [[10, 6, "entityAttack"], [10, 9, "entityAttack"], [10, 9.5, "magic"], [20, 12, "entityAttack"], [20, 19, "entityAttack"], [20, 20, "entityAttack"], [60, 50, "entityExplosion"], [5, 4, "contact"], [10, 11, "entityAttack"], [10, 10.5, "magic"]];
    for (const [i, [health, damage, cause]] of tries.entries()) {
        const lord = await grown(t, 0, 0);
        // At first nothing can hurt him
        await t.wait(5);
        const attacker = t.spawn("minecraft:cow", 0, 0, -8);
        lord.getComponent("minecraft:health").setCurrentValue(health);
        lord.applyDamage(damage, { cause: EntityDamageCause[cause], ...(cause === "contact" ? {} : { damagingEntity: attacker }) });
        const at = t.health(lord), rest = health - (cause === "magic" ? damage : left(damage));
        await t.wait(3);
        t.log(health, "health,", damage, cause, "leaves", r(at), "then", r(t.health(lord)), "act", act(lord), "and it should be", r(rest));
        if (rest > 0 ? act(lord) === 9 || Math.abs(t.health(lord) - rest) > 0.05 : act(lord) !== 9) wrong.push(`${i}: ${health} health, ${damage} ${cause}`);
        lord.remove();
        if (attacker.isValid) attacker.remove();
        await t.wait(2);
    }
    t.equal(wrong.join("; "), "", "how he takes it");
});

test("a stronger hit right after a weaker one counts for him too", async (t) => {
    const lord = await grown(t, 0, 0), left = (damage) => damage * (1 - Math.max(4 / 5, 4 - damage / 2) / 25), lost = [];
    await t.wait(10);
    for (const damage of [6, 7, 5, 20]) {
        const before = t.health(lord);
        lord.applyDamage(damage, { cause: EntityDamageCause.entityAttack });
        await t.wait(3);
        lost.push(before - t.health(lord));
    }
    t.log("lost", lost.map(r));
    [left(6), left(7) - left(6), 0, left(20) - left(7)].forEach((expected, i) => t.near(lost[i], expected, 0.05, `what hit ${i + 1} does`));
});

test("how he dies", async (t) => {
    const player = t.player(0, 0, -5);
    await t.wait(10);
    keepAlive(t, player);
    const lord = await grown(t, 0, 0);
    await t.wait(5);
    const mine = watchHurt(t, lord);
    const before = t.health(lord);
    lord.applyDamage(10, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    await t.wait(2);
    t.near(before - t.health(lord), 10 * (1 - 0.8 / 25), 0.05, "what armor leaves of 10 damage");
    t.log("hurt", mine);
    await t.wait(12);
    const effects = [];
    const hook = world.beforeEvents.effectAdd.subscribe((e) => void (e.entity.id === lord.id && effects.push([e.effectType, e.duration])));
    t.cleanup.push(() => world.beforeEvents.effectAdd.unsubscribe(hook));
    lord.addEffect("poison", 100);
    lord.addEffect("slowness", 10, { amplifier: 4 });
    await t.wait(3);
    t.log("effects", effects, lord.getEffects().map((e) => e.typeId));
    t.equal(lord.getEffect("poison"), undefined, "poison");
    t.equal(lord.getEffect("slowness"), undefined, "what roots do to him");
    lord.addEffect("slowness", 20, { amplifier: 1 });
    await t.wait(2);
    t.ok(lord.getEffect("slowness"), "slowness from a potion does nothing");
    lord.applyDamage(5, { cause: EntityDamageCause.fire });
    await t.wait(2);
    t.log("after fire", t.health(lord));
    lord.applyDamage(5000, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    await t.wait(3);
    t.equal(act(lord), 9, "what he does then");
    lord.applyDamage(5000, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    const yaw = lord.getRotation().y, looks = [];
    for (let i = 0; i < 30; i++) {
        await t.wait(1);
        looks.push(r((lord.getRotation().y - yaw + 540) % 360 - 180));
    }
    t.ok(looks.every((angle) => Math.abs(angle) < 2), `he looks around while he dies: ${looks}`);
    t.ok(lord.isValid, "gone too early");
    t.equal(t.entities("minecraft:item").length, 0, "loot before he has fallen apart");
    await t.wait(15);
    t.ok(!lord.isValid || t.health(lord) <= 0, "still there");
    await t.wait(5);
    const items = Object.fromEntries(t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack).map((s) => [s.typeId.split(":")[1], s.amount]));
    const carried = (type) => t.carried(player, type) + t.dropped(type);
    t.log("loot", items, "experience", t.entities("minecraft:xp_orb").length, player.getTotalXp());
    t.equal(carried(CHESTPLATE), 1, "chestplates");
    for (const kind of KINDS) {
        t.ok(carried(`quality_of_life:${kind}_spore_ball`) >= 2 && carried(`quality_of_life:${kind}_spore_ball`) <= 4, `${kind} spore balls`);
        t.equal(carried(`quality_of_life:${kind}_spores`), 0, `${kind} spores`);
    }
    for (const kind of ["red", "brown"]) t.ok(carried(`minecraft:${kind}_mushroom`) >= 3 && carried(`minecraft:${kind}_mushroom`) <= 6, `${kind} mushrooms`);
    await t.wait(60);
    t.ok(player.getTotalXp() > 0 || t.entities("minecraft:xp_orb").length, "no experience");
}, { ticks: 500 });

// Somebody who only stands there and strikes: he never steps back, has no shield and no bow.
for (const fight of [1, 2, 3]) test(`he can be beaten in iron armor, fight ${fight}`, async (t) => {
    const player = t.player(0, 0, -6);
    for (const [slot, part] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:iron_${part}`);
    t.hold(player, "minecraft:iron_sword");
    await t.wait(10);
    const hurt = watchHurt(t, player);
    const lord = t.spawn(LORD, 0, 0, 0);
    await t.wait(70);
    const start = system.currentTick;
    let healed = 0;
    for (let i = 0; i < 1600 && lord.isValid && act(lord) !== 9; i++) {
        await t.wait(1);
        if (!lord.isValid) break;
        if (i % 12 === 0) {
            // Like anybody would, he first strikes the small ones around him.
            const near = t.entities().filter((e) => e.typeId.includes("angry") && flat(e.location, player.location) < 3)[0] ?? (flat(player.location, lord.location) < 4 ? lord : undefined);
            if (near) {
                player.lookAtEntity(near);
                player.attackEntity(near);
            }
        }
        // The next blow could kill him, and a dead one can't go on. Others would eat something now.
        if (t.health(player) <= 5) {
            healed++;
            player.getComponent("minecraft:health").resetToMaxValue();
        }
    }
    const beaten = !lord.isValid || act(lord) === 9;
    t.log(beaten ? "beaten after" : `${t.health(lord)} health left after`, system.currentTick - start, "ticks, healed", healed, "times, damage taken", r(hurt.reduce((n, h) => n + h.damage, 0)), hurt.map((h) => `${h.damage}${h.cause[0]}`).join(" "));
    t.ok(beaten, "he is not beaten");
    t.ok(healed <= 4, `healed ${healed} times`);
    t.ok(hurt.every((hit) => hit.damage <= 5), "he hits too hard");
    t.equal(t.carried(player, "minecraft:iron_sword"), 1, "the sword");
}, { ticks: 2000 });

test("he waits until somebody comes back", async (t) => {
    const lord = t.spawn(LORD, 0, 0, 0);
    await t.wait(70);
    t.equal(act(lord), 0, "what he does alone");
    const start = [lord.location.x, lord.location.z, lord.getRotation().y].join();
    await t.until(() => [lord.location.x, lord.location.z, lord.getRotation().y].join() !== start, 400, "he never looks or walks around");
    const cow = t.spawn("minecraft:cow", 3, 0, 0);
    const hurt = watchHurt(t, cow);
    await t.wait(80);
    t.equal(hurt.length, 0, "times he hurt a cow");
    const golem = t.spawn("minecraft:iron_golem", 0, 0, 6);
    await t.wait(200);
    t.log("golem", golem.isValid ? t.health(golem) : "dead", "lord", t.health(lord), golem.isValid ? golem.getTags() : "");
    t.ok(t.health(lord) < 180, "a golem does not attack him");
    t.ok(!golem.isValid || t.health(golem) < 100, "he does not hit back");
}, { ticks: 1000 });

test("he remembers everything while nobody is near", async (t) => {
    const far = { x: 3000, y: 0, z: 0 }, areas = world.tickingAreaManager, name = "far_shroomlord";
    const place = t.at(far.x, 0, 0), area = { dimension: t.dimension, from: { ...place, x: place.x - 24, z: place.z - 24 }, to: { ...place, x: place.x + 24, z: place.z + 24 } };
    const load = async () => {
        await areas.createTickingArea(name, area);
        await t.until(() => t.dimension.isChunkLoaded(place) && t.block(far.x, -1, 0), 300, "no land there");
    };
    t.cleanup.push(() => areas.hasTickingArea(name) && areas.removeTickingArea(name));
    await load();
    const player = t.player(0, 0, 0);
    await t.wait(10);
    player.teleport(t.at(far.x + 0.5, 0, -9.5));
    await t.wait(20);
    const lord = await grown(t, far.x, 0);
    const id = lord.id;
    await t.wait(4);
    lord.applyDamage(60);
    tell(lord, "spores", 1);
    const stems = () => t.count(far.x - 6, 0, -16, far.x + 6, 4, -4, STEM);
    await t.until(() => stems() > 6, 60, "no stems");
    const before = t.health(lord), grew = stems();
    player.teleport(t.at(0.5, 0, 0.5));
    areas.removeTickingArea(name);
    await t.until(() => !lord.isValid, 600, "he is never put away");
    await t.wait(60);
    await load();
    const find = () => t.dimension.getEntities({ type: LORD, location: place, maxDistance: 30 })[0];
    await t.until(find, 200, "he is gone");
    const back = find();
    await t.wait(5);
    t.log("before", before, grew, "stems, now", t.health(back), stems(), "stems, act", act(back));
    t.equal(back.id, id, "who came back");
    t.equal(act(back), 0, "what he does then");
    t.near(t.health(back), before, 0.1, "his health");
    await t.wait(200);
    t.equal(stems(), 0, "stems that stay forever");
    back.remove();
}, { ticks: 2400 });

test("peaceful", async (t) => {
    const player = t.player(0, 0, -4);
    player.setItem(new ItemStack(CAP), 0, true);
    buildT(t, 0, 0, true);
    const lord = t.spawn(LORD, 8, 0, 8);
    await t.wait(10);
    const before = world.getDifficulty();
    t.cleanup.push(() => world.setDifficulty(before));
    world.setDifficulty(Difficulty.Peaceful);
    await t.wait(5);
    t.ok(!lord.isValid, "he stays");
    player.useItemInSlotOnBlock(0, t.at(0, 1, 0), Direction.Up);
    await t.wait(5);
    t.equal(t.entities(LORD).length, 0, "Shroomlords");
    t.equal(t.block(0, 1, 0).typeId, HEART, "the heart");
    world.setDifficulty(Difficulty.Normal);
    await t.wait(5);
    player.useItemInSlotOnBlock(0, t.at(0, 1, 0), Direction.Up);
    await t.wait(5);
    t.equal(t.entities(LORD).length, 1, "Shroomlords on normal");
}, { alone: true });

test("his damage on other difficulties", async (t) => {
    const before = world.getDifficulty();
    t.cleanup.push(() => world.setDifficulty(before));
    const player = t.player(0, 0, -2.6);
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    tell(lord, "call", 100000);
    const hurt = watchHurt(t, player);
    const found = {};
    for (const difficulty of [Difficulty.Easy, Difficulty.Normal, Difficulty.Hard]) {
        world.setDifficulty(difficulty);
        found[difficulty] = [];
        for (const act of ["next_smash", "spores"]) {
            // Only the attacks that are asked for, two blows on hard would be the end of the player. And he comes closer all the time.
            for (const attack of ["next_smash", "next_spores"]) tell(lord, attack, 100000);
            await t.wait(40);
            // Right after poison a blow only takes what it does more than that.
            player.removeEffect("poison");
            player.getComponent("minecraft:health").resetToMaxValue();
            lord.teleport(t.at(0.5, 0, 0.5), { facingLocation: t.at(0.5, 0, -9.5) });
            player.teleport(t.at(0.5, 0, act === "spores" ? -9.5 : -2.1));
            await t.wait(2);
            hurt.length = 0;
            tell(lord, act, 0);
            const cause = act === "spores" ? EntityDamageCause.projectile : EntityDamageCause.entityAttack;
            const find = () => hurt.find((hit) => hit.cause === cause)?.damage;
            for (let i = 0; i < 60 && find() === undefined; i++) await t.wait(1);
            t.log(difficulty, act, "hurt", hurt.map((hit) => [hit.damage, hit.cause]), "health", r(t.health(player)));
            found[difficulty].push(find());
        }
    }
    t.log("fists and spores", found);
    const fits = (difficulty, low, high, spore) => t.ok(found[difficulty][0] >= low - 0.01 && found[difficulty][0] <= high + 0.01 && Math.abs(found[difficulty][1] - spore) < 0.01, `on ${difficulty}: ${found[difficulty]}`);
    fits(Difficulty.Normal, 6, 8, 3);
    fits(Difficulty.Easy, 4, 5, 2.5);
    fits(Difficulty.Hard, 9, 12, 4.5);
}, { ticks: 900, alone: true });

test("without mob griefing", async (t) => {
    const player = t.player(0, 0, -10);
    t.cleanup.push(() => (world.gameRules.mobGriefing = true));
    world.gameRules.mobGriefing = false;
    await t.wait(10);
    const lord = await grown(t, 0, 0);
    tell(lord, "spores", 1);
    await t.wait(40);
    t.equal(t.count(-6, 0, -16, 6, 4, 6, STEM), 0, "stems");
    t.equal(t.count(-6, 0, -16, 6, 4, 6, "quality_of_life:slowing_roots"), 0, "roots");
    t.log("player", t.health(player));
}, { alone: true });

test("the heart as a block", async (t) => {
    const player = t.player(0, 0, -2);
    t.set(0, 0, 0, HEART);
    player.setItem(new ItemStack("minecraft:iron_axe"), 0, true);
    await t.wait(5);
    t.near(t.block(0, 1, 0).getLightLevel(), 15, 15, "light");
    const start = system.currentTick;
    player.breakBlock(t.at(0, 0, 0));
    await t.until(() => t.block(0, 0, 0).typeId === "minecraft:air", 120, "it does not break");
    await t.wait(20);
    t.log("broken after", system.currentTick - start);
    t.equal(t.dropped(HEART) + t.carried(player, HEART), 1, "what it drops");
});

/** What the chestplate gave to somebody. */
const effects = (player) => player.getEffects().map((e) => `${e.typeId.replace("minecraft:", "")} ${e.duration} ${e.amplifier}`);

test("the chestplate helps", async (t) => {
    const given = {};
    for (let round = 0; round < 12; round++) {
        const player = t.player(round % 4 * 2, 0, Math.floor(round / 4) * 2);
        t.wear(player, "Chest", CHESTPLATE);
        player.getComponent("minecraft:health").setCurrentValue(5);
        await t.wait(4);
        t.equal(effects(player).length, 0, `effects with 5 health: ${effects(player)}`);
        player.getComponent("minecraft:health").setCurrentValue(3);
        await t.wait(4);
        const first = player.getEffects().map((e) => e.typeId);
        if (t.health(player) < 4) t.equal(first.length, 1, `effects with 3 health: ${effects(player)}`);
        player.getComponent("minecraft:health").setCurrentValue(1);
        await t.wait(4);
        const both = player.getEffects().map((e) => e.typeId);
        for (const type of both) given[type] = (given[type] ?? 0) + 1;
        t.ok(both.length <= 2, `effects with 1 health: ${effects(player)}`);
        if (round === 0) {
            t.log("first", first, "both", effects(player));
            player.getComponent("minecraft:health").setCurrentValue(1);
            await t.wait(190);
            player.getComponent("minecraft:health").setCurrentValue(1);
            await t.wait(6);
            t.equal(player.getEffects().length, 0, `it helps again too early: ${effects(player)}`);
        }
        player.disconnect();
    }
    t.log("given", given);
}, { ticks: 1200 });

test("the chestplate recovers", async (t) => {
    const player = t.player(0, 0, 0);
    t.wear(player, "Chest", CHESTPLATE);
    const set = (health) => player.getComponent("minecraft:health").setCurrentValue(health);
    // Instant health leaves no effect behind, but 4 more health. That comes twice in a hundred times.
    const helped = (from) => t.ok(player.getEffects().length === 1 || t.health(player) >= from + 3.9, `no help: ${effects(player)}, health ${t.health(player)}`);
    set(2.5);
    await t.wait(4);
    helped(2.5);
    player.removeEffect("regeneration");
    // A minute isn't enough, one has to feel better too.
    for (let i = 0; i < 1240; i++) {
        set(2.5);
        await t.wait(1);
    }
    t.equal(player.getEffects().length, 0, "effects after a minute without getting better");
    set(10);
    await t.wait(6);
    set(3);
    await t.wait(6);
    t.log("after a minute", effects(player), "health", r(t.health(player)));
    helped(3);
    // Without it nothing happens.
    const other = t.player(3, 0, 0), creative = t.player(6, 0, 0, { mode: GameMode.Creative });
    t.wear(creative, "Chest", CHESTPLATE);
    other.getComponent("minecraft:health").setCurrentValue(1);
    await t.wait(8);
    t.equal(other.getEffects().length, 0, "effects without it");
}, { ticks: 1700 });

test("the chestplate breaks and is repaired", async (t) => {
    const player = t.player(0, 0, 0);
    const stack = new ItemStack(CHESTPLATE);
    const durability = stack.getComponent("minecraft:durability");
    t.equal(durability.maxDurability, 592, "durability");
    t.log("can be enchanted", stack.hasComponent("minecraft:enchantable"), "tags", stack.getTags(), "components", stack.getComponents().map((c) => c.typeId));
    stack.nameTag = "Old friend";
    durability.damage = 588;
    t.wear(player, "Chest", stack);
    await t.wait(5);
    const worn = () => player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Chest);
    const states = [];
    for (let i = 0; i < 12 && worn(); i++) {
        player.getComponent("minecraft:health").resetToMaxValue();
        player.applyDamage(i === 3 ? 12 : 4, { cause: EntityDamageCause.entityAttack });
        await t.wait(12);
        const now = worn();
        states.push(now ? now.getComponent("minecraft:durability").damage : "gone");
    }
    t.log("damage of it", states);
    t.equal(worn(), undefined, "what is worn");
    t.equal(t.carried(player, BROKEN), 1, "broken ones");
    const bag = player.getComponent("minecraft:inventory").container;
    const at = Array.from({ length: bag.size }, (_, i) => i).find((i) => bag.getItem(i)?.typeId === BROKEN);
    const broken = bag.getItem(at);
    const inside = broken.getComponent("minecraft:inventory")?.container;
    const kept = inside?.getItem(0);
    t.log("broken", broken.nameTag, broken.getComponent("minecraft:durability").damage, "inside", inside ? [inside.size, kept?.typeId, kept?.nameTag, kept?.getComponent("minecraft:durability").damage] : "nothing");
    t.equal(kept?.typeId, CHESTPLATE, "what it was before");
    t.equal(broken.nameTag, "Old friend", "its name");
    t.equal(broken.getComponent("minecraft:durability").damage, 591, "its damage");
    t.equal(linesOf(broken), "spore_chestplate.lore.broken", "what the broken one says");
    // Nobody can wear it.
    player.setItem(broken, 0, true);
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(5);
    t.equal(worn(), undefined, "what is worn after using the broken one");
    // What an anvil makes of it.
    broken.getComponent("minecraft:durability").damage = 591 - 148;
    for (let i = 0; i < bag.size; i++) bag.setItem(i, undefined);
    await t.wait(2);
    bag.setItem(4, broken);
    await t.wait(4);
    const whole = bag.getItem(4);
    t.equal(whole?.typeId, CHESTPLATE, "the repaired one");
    t.equal(whole.nameTag, "Old friend", "its name");
    t.equal(whole.getComponent("minecraft:durability").damage, 443, "its damage");
    t.equal(linesOf(whole), "spore_chestplate.lore", "what the repaired one says");
}, { ticks: 600 });

test("the chestplate says what it does", async (t) => {
    const player = t.player(0, 0, 0), bag = player.getComponent("minecraft:inventory").container;
    await t.wait(5);
    t.equal(linesOf(new ItemStack(CHESTPLATE)), "", "what a new one says");
    player.runCommand(`give @s ${CHESTPLATE}`);
    const old = new ItemStack(BROKEN);
    old.getComponent("minecraft:durability").damage = 591;
    bag.setItem(5, old);
    const mine = new ItemStack(CHESTPLATE);
    mine.setLore(["Mine"]);
    bag.setItem(6, mine);
    await t.wait(3);
    const at = Array.from({ length: bag.size }, (_, i) => i).find((i) => bag.getItem(i)?.typeId === CHESTPLATE);
    t.equal(linesOf(bag.getItem(at)), "spore_chestplate.lore", "one from a command");
    t.equal(linesOf(bag.getItem(5)), "spore_chestplate.lore.broken", "a broken one");
    t.equal(`${linesOf(bag.getItem(6))} ${bag.getItem(6).getRawLore().length} ${JSON.stringify(bag.getItem(6).getRawLore()).includes("Mine")}`, "spore_chestplate.lore 2 true", "one with a line of its own");
    bag.moveItem(at, 7, bag);
    await t.wait(3);
    t.equal(linesOf(bag.getItem(7)), "spore_chestplate.lore", "one that is somewhere else now");
    // From the ground, like that of the Shroomlord
    t.dimension.spawnItem(new ItemStack(CHESTPLATE), player.location);
    await t.until(() => t.carried(player, CHESTPLATE) === 3, 60, "nobody picks it up");
    await t.wait(2);
    for (let i = 0; i < bag.size; i++) if (bag.getItem(i)?.typeId === CHESTPLATE) t.equal(linesOf(bag.getItem(i)), "spore_chestplate.lore", `the one in slot ${i}`);
});

/** The same things as soon as they belong to a player, with what the add-on writes below their names. */
async function owned(t, bag, ...stacks) {
    stacks.forEach((stack, i) => bag.setItem(20 + i, stack));
    await t.wait(3);
    return stacks.map((_, i) => {
        const stack = bag.getItem(20 + i);
        bag.setItem(20 + i, undefined);
        return stack;
    });
}

test("the trim of a chestplate that breaks and is repaired", async (t) => {
    // Scripts can't read trims, but a container can tell whether two things are the same.
    world.structureManager.place("mystructure:trimmed_chestplate", t.dimension, t.at(0, 0, 3));
    await t.wait(2);
    const chest = t.block(0, 0, 3).getComponent("minecraft:inventory").container;
    const [before, trimmed, plain] = [0, 1, 2].map((i) => chest.getItem(i));
    t.equal(trimmed.getComponent("minecraft:durability").damage, 443, "the one with a trim");
    chest.clearAll();
    chest.setItem(0, trimmed);
    t.ok(chest.contains(trimmed) && !chest.contains(plain), "the chest can't tell them apart");
    const player = t.player(0, 0, 0);
    const bag = player.getComponent("minecraft:inventory").container;
    const [trimmedOne, plainOne] = await owned(t, bag, trimmed, plain);
    t.wear(player, "Chest", before);
    await t.wait(5);
    player.applyDamage(4, { cause: EntityDamageCause.entityAttack });
    await t.wait(4);
    const at = Array.from({ length: bag.size }, (_, i) => i).find((i) => bag.getItem(i)?.typeId === BROKEN);
    t.ok(at !== undefined, "it does not break");
    const broken = bag.getItem(at);
    broken.getComponent("minecraft:durability").damage = 443;
    bag.setItem(at, undefined);
    await t.wait(2);
    bag.setItem(at, broken);
    await t.wait(4);
    const whole = bag.getItem(at);
    t.equal(whole.typeId, CHESTPLATE, "the repaired one");
    chest.clearAll();
    chest.setItem(0, whole);
    t.ok(chest.contains(trimmedOne), "its trim is gone");
    t.ok(!chest.contains(plainOne), "it is like one without a trim");
}, { ticks: 300 });

test("a chestplate never gets more expensive in an anvil", async (t) => {
    world.structureManager.place("mystructure:trimmed_chestplate", t.dimension, t.at(0, 0, 3));
    t.set(2, 0, 0, "minecraft:anvil");
    await t.wait(2);
    const chest = t.block(0, 0, 3).getComponent("minecraft:inventory").container;
    // The same ones, as they are and as they come out of an anvil
    const player = t.player(0, 0, 0);
    const bag = player.getComponent("minecraft:inventory").container;
    await t.wait(10);
    const [trimmed, plain, trimmedUsed, plainUsed] = await owned(t, bag, ...[1, 2, 3, 4].map((i) => chest.getItem(i)));
    const is = (stack, like) => {
        chest.clearAll();
        chest.setItem(0, stack);
        return chest.contains(like);
    };
    t.ok(is(trimmed, trimmed) && is(trimmedUsed, trimmedUsed) && !is(trimmedUsed, trimmed) && !is(plainUsed, plain) && !is(trimmed, plain), "the chest can't tell them apart");
    bag.setItem(5, trimmed);
    bag.setItem(6, plain);
    t.wear(player, "Chest", trimmed);
    player.setItem(new ItemStack("minecraft:stick"), 0, true);
    player.lookAtBlock(t.at(2, 0, 0));
    const anvil = async () => {
        await t.wait(3);
        let used = false;
        for (let i = 0; i < 20 && !used; i++) {
            used = player.useItemInSlotOnBlock(0, t.at(2, 0, 0), Direction.Up);
            await t.wait(1);
        }
        t.ok(used, "the anvil can't be used");
        await t.wait(3);
    };
    // The add-on writes on them which trim they have. What it has written belongs to them, so without it they have to be as they were.
    const write = async (from, to) => {
        t.dimension.runCommand(`scriptevent quality_of_life:spore_chestplate_same ${JSON.stringify({ player: player.name, from, to })}`);
        await t.wait(2);
    };
    await anvil();
    t.ok(is(player.getComponent("minecraft:equippable").getEquipment(EquipmentSlot.Chest), bag.getItem(5)), "the one he wears is another one");
    t.ok(!is(bag.getItem(5), trimmed) && !is(bag.getItem(6), plain), "nothing is written on them");
    await write(undefined, 5);
    await write(undefined, 6);
    t.ok(is(bag.getItem(5), trimmed), "the one with a trim has changed");
    t.ok(is(bag.getItem(6), plain), "the one without a trim has changed");
    await anvil();
    for (const [from, to, used] of /** @type {[number, number, ItemStack][]} */ ([[5, 7, trimmedUsed], [6, 8, plainUsed]])) {
        used.nameTag = "Old friend";
        bag.setItem(to, used);
        await t.wait(2);
        t.ok(is(bag.getItem(to), used), "one that nobody knows is changed");
        await write(from, to);
        const like = bag.getItem(from);
        like.nameTag = "Old friend";
        t.ok(!is(bag.getItem(to), like), "it is as good as new before it comes out of the anvil");
        for (let round = 0; round < 2; round++) {
            const out = bag.getItem(to);
            bag.setItem(to, undefined);
            await t.wait(2);
            bag.setItem(to, out);
            await t.wait(3);
            t.ok(is(bag.getItem(to), like), `it isn't as good as new, slot ${to} round ${round}`);
        }
    }
}, { ticks: 500 });

test("the chestplate breaks when its wearer dies", async (t) => {
    const player = t.player(0, 0, 0);
    const stack = new ItemStack(CHESTPLATE);
    stack.getComponent("minecraft:durability").damage = 591;
    t.wear(player, "Chest", stack);
    await t.wait(5);
    player.applyDamage(1000, { cause: EntityDamageCause.entityAttack });
    await t.wait(10);
    const stacks = t.entities("minecraft:item").map((e) => e.getComponent("minecraft:item").itemStack);
    t.log("items", stacks.map((s) => [s.typeId, s.getComponent("minecraft:durability")?.damage]));
    t.equal(t.dropped(BROKEN), 1, "broken ones");
    t.equal(t.dropped(CHESTPLATE), 0, "whole ones");
});

test("the chestplate protects", async (t) => {
    const player = t.player(0, 0, 0);
    const hurt = watchHurt(t, player);
    t.wear(player, "Chest", CHESTPLATE);
    await t.wait(5);
    player.applyDamage(4, { cause: EntityDamageCause.entityAttack });
    await t.wait(3);
    t.log("of 4 damage", hurt, t.health(player));
    t.near(t.health(player), 20 - 4 * (1 - 7 / 25), 0.45, "health");
    const mob = t.spawn("minecraft:zombie", 4, 0, 0);
    let error = "none";
    try {
        t.log("on a zombie", mob.getComponent("minecraft:equippable")?.setEquipment(EquipmentSlot.Chest, new ItemStack(CHESTPLATE)));
    } catch (e) {
        error = `${e}`;
    }
    t.log("zombie", error);
});
