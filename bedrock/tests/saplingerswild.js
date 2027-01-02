// world: normal
// Whether saplingers appear in the forests they live in, and whether their plants grow there. Needs a world with land, all other tests use a flat one.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { test } from "./harness.js";
import { isLitter, looseRoots } from "./saplingertools.js";

const FORESTS = ["forest", "flower_forest", "birch_forest", "taiga", "mega_taiga", "jungle", "bamboo_jungle", "roofed_forest", "cherry_grove", "pale_garden", "dappled_forest", "extreme_hills_plus_trees", "mangrove_swamp", "savanna", "savanna_plateau"];
/** The land that each of them may appear on. */
const LIVES = {
    oak: /:(forest|flower_forest|extreme_hills_plus_trees)/, birch: /:(forest|flower_forest|birch_forest)/, spruce: /taiga|:extreme_hills_plus_trees/, jungle: /jungle/, dark_oak: /:roofed_forest/, cherry: /:cherry_grove/, pale_oak: /:pale_garden/,
    poplar: /:dappled_forest/, mangrove: /:mangrove_swamp/, acacia: /:savanna/, coffee: /:savanna|jungle/, crimson: /:crimson_forest/, warped: /:warped_forest/, chorus: /:the_end/,
};
const GROUND = { mangrove: /grass_block|dirt|mud|clay|moss_block/, crimson: /crimson_nylium/, warped: /warped_nylium/, chorus: /end_stone/ };

/** Who has to come there, if it is not enough that somebody comes. The first of them is fed. */
const EXPECTED = { mangrove_swamp: ["mangrove"], savanna: ["acacia", "coffee"], savanna_plateau: ["coffee", "acacia"], bamboo_jungle: ["coffee", "jungle"] };

/** Looks around the middle of a part of the world that is loaded meanwhile. */
async function visit(dimension, middle, look) {
    const from = { x: middle.x - 72, y: middle.y, z: middle.z - 72 };
    await world.tickingAreaManager.createTickingArea("visit", { dimension, from, to: { x: middle.x + 72, y: middle.y, z: middle.z + 72 } });
    await system.waitTicks(20);
    try {
        await look();
    } finally {
        for (const saplinger of saplingersIn(dimension, middle)) saplinger.remove();
        world.tickingAreaManager.removeTickingArea("visit");
        await system.waitTicks(5);
    }
}

const kindOf = ({ typeId }) => typeId.replace("quality_of_life:", "").replace("_saplinger", "");
const saplingersIn = (dimension, middle) => dimension.getEntities({ families: ["saplinger"] }).filter(({ location }) => Math.max(Math.abs(location.x - middle.x), Math.abs(location.z - middle.z)) < 80);

/** Lets some of them appear, and more until all that are expected were there. Checks each at once: later it may be in the middle of a jump. */
async function appear(t, dimension, middle, name, expected = []) {
    const found = {}, seen = new Set();
    for (let i = 0; i < 8 || i < 60 && expected.some((kind) => !found[kind]); i++) {
        system.sendScriptEvent("quality_of_life:saplingers_spawn", JSON.stringify({ dimension: dimension.id, at: middle }));
        await system.waitTicks(2);
        const near = saplingersIn(dimension, middle);
        t.ok(near.length <= 2, `${name}: ${near.length} at once`);
        for (const saplinger of near.filter(({ id }) => !seen.has(id))) {
            seen.add(saplinger.id);
            count(saplinger);
            // Keeps one, for its plant
            if (near.length > 1) (kindOf(saplinger) === expected[0] ? near.find((one) => one !== saplinger) : saplinger)?.remove();
        }
    }
    function count(saplinger) {
        const kind = kindOf(saplinger);
        const { x, y, z } = saplinger.location;
        const ground = dimension.getBlock({ x, y: y - 0.5, z }).typeId;
        found[kind] = (found[kind] ?? 0) + 1;
        const biome = dimension.getBiome(saplinger.location).id;
        t.ok(LIVES[kind].test(biome), `${name}: a ${kind} saplinger in ${biome}`);
        t.ok((GROUND[kind] ?? /grass_block|dirt|podzol|moss_block|mud|mycelium/).test(ground), `${name}: it stands on ${ground}`);
        t.ok(Math.hypot(x - middle.x, z - middle.z) < 55, `${name}: too far away`);
    }
    return { found, last: saplingersIn(dimension, middle)[0] };
}

/** Feeds one in its forest, and counts what grew. */
async function plantOf(t, dimension, saplinger, name) {
    const kind = kindOf(saplinger);
    const { x, y, z } = saplinger.location;
    const player = spawnSimulatedPlayer({ dimension, x: x + 2, y: y + 1, z }, `${name}_guest`, GameMode.Survival);
    t.cleanup.push(() => player.disconnect());
    await system.waitTicks(10);
    // Beside it, but not in a hill
    const beside = [[2, 0], [-2, 0], [0, 2], [0, -2], [0, 0]].map(([dx, dz]) => ({ x: Math.floor(saplinger.location.x) + 0.5 + dx, y: saplinger.location.y + 0.2, z: Math.floor(saplinger.location.z) + 0.5 + dz }));
    player.teleport(beside.find((feet) => [0, 1].every((up) => dimension.getBlock({ ...feet, y: feet.y + up }).isAir)) ?? beside[4]);
    // Wild animals hurt too, but the plant must not
    const pains = [];
    const pain = world.afterEvents.entityHurt.subscribe(({ damage, damageSource: { cause, damagingEntity } }) => pains.push(`${damage} ${cause} ${damagingEntity?.typeId ?? ""}`), { entities: [player] });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(pain));
    t.hold(player, { crimson: "minecraft:warped_fungus", warped: "minecraft:warped_fungus", chorus: "minecraft:chorus_fruit" }[kind] ?? "minecraft:carrot", 3);
    await system.waitTicks(1);
    const at = saplinger.location;
    const area = new BlockVolume({ x: at.x - 14, y: at.y, z: at.z - 14 }, { x: at.x + 14, y: at.y + 44, z: at.z + 14 });
    const count = () => dimension.getBlocks(area, { excludeTypes: ["minecraft:air"] }).getCapacity();
    const before = count();
    player.interactWithEntity(saplinger);
    await system.waitTicks(1);
    for (let i = 0; i < 60 && saplinger.isValid; i++) await system.waitTicks(1);
    const grows = !saplinger.isValid;
    await system.waitTicks(100);
    t.log(name, kind, grows ? `grew ${count() - before} blocks` : "had no room", "health of the player", player.getComponent("minecraft:health").currentValue, pains);
    if (kind === "mangrove") {
        const loose = looseRoots(dimension, { x: at.x - 14, y: at.y - 5, z: at.z - 14 }, { x: at.x + 14, y: at.y + 14, z: at.z + 14 }).filter(({ on }) => isLitter(on));
        t.equal(loose.length, 0, `${name}: roots on ${loose.map(({ on }) => on)}`);
    }
    t.ok(!pains.some((one) => one.includes("suffocation")), `${name}: the player suffocates in a ${kind}`);
    if (!grows) saplinger.remove();
    player.disconnect();
}

test("forests", async (t) => {
    const overworld = world.getDimension("overworld");
    for (const biome of FORESTS) {
        const place = overworld.calculateClosestBiomeFromSeed({ x: 0, y: 80, z: 0 }, `minecraft:${biome}`);
        t.ok(place, `there is no ${biome}`);
        const middle = { x: Math.floor(place.x), y: 80, z: Math.floor(place.z) };
        await visit(overworld, middle, async () => {
            const expected = EXPECTED[biome] ?? [];
            const { found, last } = await appear(t, overworld, middle, biome, expected);
            t.log(biome, middle, found, last ? overworld.getBiome(last.location).id : "nothing came");
            t.ok(last && expected.every((kind) => found[kind]), `${biome}: only ${JSON.stringify(found)} came`);
            await plantOf(t, overworld, last, biome);
        });
    }
}, { ticks: 20000, alone: true });

test("the Nether and the End", async (t) => {
    const nether = world.getDimension("nether");
    for (const kind of ["crimson", "warped"]) {
        const place = nether.calculateClosestBiomeFromSeed({ x: 0, y: 64, z: 0 }, `minecraft:${kind}_forest`);
        if (!place) {
            t.log("there is no", kind, "forest");
            continue;
        }
        for (const y of [40, 72]) {
            const middle = { x: Math.floor(place.x), y, z: Math.floor(place.z) };
            await visit(nether, middle, async () => {
                const { found, last } = await appear(t, nether, middle, kind);
                t.log(kind, middle, found, last ? nether.getBiome(last.location).id : "nothing came");
                if (last) await plantOf(t, nether, last, `${kind}${y}`);
            });
        }
    }
    // Where none of them lives, every search goes on to its end. How long that takes is in the log
    for (const biome of ["hell", "soulsand_valley", "basalt_deltas"]) {
        const place = nether.calculateClosestBiomeFromSeed({ x: 0, y: 64, z: 0 }, `minecraft:${biome}`);
        if (!place) continue;
        const middle = { x: Math.floor(place.x), y: 64, z: Math.floor(place.z) };
        await visit(nether, middle, async () => {
            system.sendScriptEvent("quality_of_life:saplingers_search", JSON.stringify({ dimension: nether.id, at: middle, name: biome }));
            await system.waitTicks(2);
            for (const saplinger of saplingersIn(nether, middle)) {
                t.ok(/:(crimson|warped)_forest/.test(nether.getBiome(saplinger.location).id), `a saplinger in ${biome}`);
                saplinger.remove();
            }
        });
    }
    const end = world.getDimension("the_end");
    let outside = 0;
    for (const x of [0, 1200, 1500]) {
        const middle = { x, y: 60, z: 0 };
        await visit(end, middle, async () => {
            const { found, last } = await appear(t, end, middle, `end at ${x}`);
            if (x === 0) t.ok(!last, "somebody lives on the island of the dragon");
            else if (last) outside++;
            t.log("end", middle, end.getBiome(middle).id, found);
            if (last) await plantOf(t, end, last, `end${x}`);
        });
    }
    // Some places out there are almost empty
    t.ok(outside > 0, "nobody lives on the outer islands");
}, { ticks: 20000, alone: true });

test("they come by themselves, but only if mobs may spawn", async (t) => {
    const overworld = world.getDimension("overworld");
    const place = overworld.calculateClosestBiomeFromSeed({ x: 0, y: 80, z: 0 }, "minecraft:birch_forest") ?? overworld.calculateClosestBiomeFromSeed({ x: 0, y: 80, z: 0 }, "minecraft:forest");
    const middle = { x: Math.floor(place.x), y: 80, z: Math.floor(place.z) };
    await visit(overworld, middle, async () => {
        const top = overworld.getTopmostBlock(middle);
        const player = spawnSimulatedPlayer({ dimension: overworld, x: middle.x, y: top.y + 1, z: middle.z }, "walker", GameMode.Survival);
        t.cleanup.push(() => player.disconnect());
        await system.waitTicks(1300);
        t.equal(saplingersIn(overworld, middle).length, 0, "saplingers without the rule");
        overworld.runCommand("gamerule domobspawning true");
        await t.until(() => saplingersIn(overworld, middle).length > 0, 1300, "one comes within a minute");
        overworld.runCommand("gamerule domobspawning false");
        const near = saplingersIn(overworld, middle);
        t.log("came", near.map((saplinger) => saplinger.typeId), "animals", overworld.getEntities({ location: middle, maxDistance: 80, excludeTypes: ["minecraft:player"] }).length);
        t.equal(near.length, 1, "saplingers at once");
    });
}, { ticks: 6000, alone: true });
