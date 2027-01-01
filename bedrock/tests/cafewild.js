// world: normal
// Whether cafes really generate in savannas, and how they stand there. Needs a world with land.
import { BlockVolume, GameMode, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", BARISTA = `${Q}barista`, PRESS = `${Q}french_press`, DOOR = `${Q}coffee_door`;
const SAVANNAS = ["savanna", "savanna_plateau", "savanna_mutated", "savanna_plateau_mutated"].map((name) => `minecraft:${name}`);
const SPACING = 20, SEPARATION = 8, SALT = 51873320n;
const r = (n) => Math.round(n * 100) / 100;

/** The random numbers of Java, as in scripts/lib/buildings.js. */
function chance(start) {
    let seed = BigInt.asUintN(48, start ^ 0x5DEECE66Dn);
    const next = (bits) => {
        seed = BigInt.asUintN(48, seed * 0x5DEECE66Dn + 0xBn);
        return BigInt.asIntN(32, seed >> BigInt(48 - bits));
    };
    return (bound) => {
        const number = Number(BigInt.asUintN(31, next(31)));
        return (bound & bound - 1) === 0 ? Math.floor(bound * number / 2 ** 31) : number % bound;
    };
}
/** The chunk where a cafe starts in a square of chunks. */
function startIn(x, z) {
    const below = chance(BigInt(x) * 341873128712n + BigInt(z) * 132897987541n + BigInt(world.seed) + SALT), range = SPACING - SEPARATION;
    return { x: (x * SPACING + below(range)) * 16, z: (z * SPACING + below(range)) * 16 };
}
const overworld = () => world.getDimension("overworld");
const isSavanna = (x, z) => SAVANNAS.some((biome) => overworld().calculateClosestBiomeFromSeed({ x, y: 64, z }, biome, { boundingSize: { x: 128, y: 128, z: 128 } }));

/** All places within so many squares where the land could be a savanna. */
async function planned(around) {
    const places = [];
    for (let x = -around; x <= around; x++) {
        for (let z = -around; z <= around; z++) {
            const place = startIn(x, z);
            if (isSavanna(place.x, place.z)) places.push(place);
            if (z % 4 === 0) await system.waitTicks(1);
        }
    }
    return places.sort((a, b) => Math.hypot(a.x, a.z) - Math.hypot(b.x, b.z));
}
async function visit(t, { x, z }, look) {
    const far = 40, areas = world.tickingAreaManager, dimension = overworld();
    await areas.createTickingArea("cafe", { dimension, from: { x: x - far, y: 80, z: z - far }, to: { x: x + far, y: 80, z: z + far } });
    try {
        await t.until(() => [-far, 0, far].every((dx) => [-far, 0, far].every((dz) => dimension.isChunkLoaded({ x: x + dx, y: 64, z: z + dz }))), 600, "no land");
        await t.wait(20);
        return await look(dimension);
    } finally {
        areas.removeTickingArea("cafe");
        await t.wait(5);
    }
}
const inBox = (dimension, a, b, types) => [...dimension.getBlocks(new BlockVolume(a, b), { includeTypes: types }, true).getBlockLocationIterator()];
/** The highest block that is ground at a place, and what it is. */
function groundAt(dimension, x, z) {
    let block = dimension.getTopmostBlock({ x, z });
    while (block && (/_log$|_leaves|grass$|fern|bush|dandelion|poppy|tulip|bluet|allium|daisy|orchid|cornflower|lily|melon|pumpkin/.test(block.typeId) && block.typeId !== "minecraft:grass_block" || block.isAir)) block = block.below();
    return block;
}

const everybody = (place) => overworld().getEntities().filter((e) => Math.hypot(e.location.x - place.x, e.location.z - place.z) < 24).map((e) => e.typeId.split(":")[1]).join();
/** All blocks around a place, packed. */
function snapshot(t, name, { x, y, z }) {
    const names = [], cells = [];
    for (let dx = -13; dx <= 13; dx++) for (let dy = -4; dy <= 12; dy++) for (let dz = -13; dz <= 13; dz++) {
        const block = overworld().getBlock({ x: x + dx, y: y + dy, z: z + dz });
        if (!block || block.isAir) { cells.push(0); continue; }
        const text = `${block.typeId.replace("minecraft:", "")}|${JSON.stringify(block.permutation.getAllStates()).replaceAll("minecraft:", "")}`;
        if (!names.includes(text)) names.push(text);
        cells.push(names.indexOf(text) + 1);
    }
    let packed = "", i = 0;
    while (i < cells.length) { let n = i; while (cells[n] === cells[i]) n++; packed += `${cells[i]}x${n - i},`; i = n; }
    for (const [k, text] of names.entries()) console.info(`[SNAP] ${name} N ${k + 1} ${text}`);
    for (let k = 0; k * 1500 < packed.length; k++) console.info(`[SNAP] ${name} C ${packed.slice(k * 1500, k * 1500 + 1500)}`);
}

test("X survey", async (t) => {
    const places = await planned(12);
    t.log("places", places.length, places.slice(0, 40));
    let shots = 0;
    for (const place of places.slice(0, 26)) {
        await visit(t, place, async (dimension) => {
            const presses = inBox(dimension, { x: place.x - 24, y: 40, z: place.z - 24 }, { x: place.x + 24, y: 220, z: place.z + 24 }, [PRESS]);
            const biome = dimension.getBiome({ x: place.x, y: 80, z: place.z }).id.slice(10);
            if (!presses.length) {
                const under = groundAt(dimension, place.x, place.z);
                t.log("NONE", place, biome, under?.typeId, under?.location.y);
                return;
            }
            const [press] = presses, floor = press.y - 2;
            const [door] = inBox(dimension, { x: press.x - 8, y: floor, z: press.z - 8 }, { x: press.x + 8, y: floor + 1, z: press.z + 8 }, [DOOR]);
            const facing = door && dimension.getBlock(door).permutation.getState("minecraft:cardinal_direction");
            const [ox, oz] = { north: [0, 1], south: [0, -1], west: [1, 0], east: [-1, 0] }[facing] ?? [0, 0];
            const front = [3, 4, 5, 6, 8].map((far) => { const g = groundAt(dimension, door.x + ox * far, door.z + oz * far); return `${g?.location.y - floor}${g?.isLiquid ? "w" : ""}`; });
            const sides = [];
            for (let dx = -9; dx <= 9; dx += 3) for (let dz = -9; dz <= 9; dz += 3) { const g = groundAt(dimension, door.x + dx, door.z + dz); sides.push(`${g?.location.y - floor}${g?.isLiquid ? "w" : ""}`); }
            const near = { x: press.x - 10, y: floor - 2, z: press.z - 10 }, far = { x: press.x + 10, y: floor + 9, z: press.z + 10 };
            const count = (types) => inBox(dimension, near, far, types).length;
            const pans = inBox(dimension, near, far, [`${Q}pan`]);
            t.log("CAFE", place, biome, "press", press, "door", door, facing, "front", front.join(" "), "around", sides.join(" "),
                "planks", count([`${Q}coffee_planks`]), "slabs", count([`${Q}coffee_slab`]), "stone", count(["minecraft:stone_bricks"]), "panes", count(["minecraft:glass_pane"]),
                "logs", inBox(dimension, { x: press.x - 6, y: floor + 1, z: press.z - 6 }, { x: press.x + 6, y: floor + 8, z: press.z + 6 }, ["minecraft:acacia_log", "minecraft:oak_log", "minecraft:acacia_leaves"]).length,
                "pans", pans.map((p) => { const b = dimension.getBlock(p); return [b.permutation.getAllStates(), b.hasScheduledNamedTick?.(`${Q}dry`)]; }),
                "post", count([`${Q}barista_post`]), "everybody", everybody(press), "baristas", dimension.getEntities({ type: BARISTA, location: press, maxDistance: 12 }).map((e) => [r(e.location.x - press.x), r(e.location.y - floor), r(e.location.z - press.z), e.id]),
                "village", count(["minecraft:bell", "minecraft:hay_block", "minecraft:composter"]), presses.length);
            if (shots++ < 8) snapshot(t, `${place.x}_${place.z}`, { x: press.x, y: floor, z: press.z });
            await t.wait(200);
            t.log("later", "post", count([`${Q}barista_post`]), "everybody", everybody(press));
        });
    }
}, { ticks: 30000, alone: true });

test("X the command", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(20);
    const start = system.currentTick, before = { ...player.location };
    t.log("command", player.runCommand("cafe").successCount);
    await t.until(() => Math.hypot(player.location.x - before.x, player.location.z - before.z) > 30, 4000, "nobody is brought anywhere");
    await t.wait(30);
    t.log("after", system.currentTick - start, "at", player.location, player.getRotation());
    await t.wait(200);
    t.log("everybody", everybody(player.location));
    const [press] = inBox(overworld(), { x: player.location.x - 24, y: 40, z: player.location.z - 24 }, { x: player.location.x + 24, y: 220, z: player.location.z + 24 }, [PRESS]);
    snapshot(t, "command", { x: press.x, y: press.y - 2, z: press.z });
    await t.wait(200);
    t.log("everybody", everybody(player.location));
}, { ticks: 5000, alone: true });
