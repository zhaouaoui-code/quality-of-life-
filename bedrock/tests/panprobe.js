// world: normal
// Where gold and iron can be panned for. Needs a world with land.
import { BlockPermutation, BlockVolume, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { METAL, METAL_PAN, PAN, ask, carriedMetal, click, inHand, isPan, metalAt, press, touch } from "./coffeetools.js";
import { test } from "./harness.js";

const Q = "quality_of_life:";
/** How far each way is looked at from the middle, if nothing else is said. */
const FAR = 88;

/** Looks at a part of the world that is loaded meanwhile. */
async function visit(middle, look, far = FAR) {
    const overworld = world.getDimension("overworld");
    await world.tickingAreaManager.createTickingArea("visit", { dimension: overworld, from: { x: middle.x - far, y: 80, z: middle.z - far }, to: { x: middle.x + far, y: 80, z: middle.z + far } });
    await system.waitTicks(20);
    try {
        return await look(overworld);
    } finally {
        world.tickingAreaManager.removeTickingArea("visit");
        await system.waitTicks(5);
    }
}
/** A place well inside of a biome: the nearest one from somewhere is always at its edge. */
async function findBiome(biome) {
    const closest = (x, z) => world.getDimension("overworld").calculateClosestBiomeFromSeed({ x, y: 80, z }, `minecraft:${biome}`);
    // The game looks only every 32 blocks, and not right where it starts
    const isIn = (x, z) => { const found = closest(x, z); return found && Math.hypot(found.x - x, found.z - z) < 50; };
    let best, most = -1;
    for (const [x, z] of [[0, 0], [2500, 0], [0, 2500], [-2500, 0], [0, -2500]]) {
        const edge = closest(x, z), way = edge ? Math.hypot(edge.x - x, edge.z - z) : 0;
        for (const further of edge ? [0, 50, 100] : []) {
            const there = { x: Math.floor(edge.x + ((edge.x - x) / (way || 1)) * further), y: 80, z: Math.floor(edge.z + ((edge.z - z) / (way || 1)) * further) };
            const inside = [-45, 0, 45].flatMap((dx) => [-45, 0, 45].map((dz) => [dx, dz])).filter(([dx, dz]) => isIn(there.x + dx, there.z + dz)).length;
            if (inside > most) [best, most] = [there, inside];
            await system.waitTicks(1);
        }
        if (most === 9) break;
    }
    return best;
}

/** A stone floor high above the land, so that only the biome matters. */
async function platform(t, biome, look) {
    const place = await findBiome(biome);
    await visit(place, async (overworld) => {
        const far = [-64, -48, -32, -16, 0, 16, 32, 48, 64], isIn = (x, z) => overworld.getBiome({ x, y: 160, z }).id === `minecraft:${biome}`;
        const middle = far.flatMap((dx) => far.map((dz) => ({ x: Math.floor(place.x) + dx, z: Math.floor(place.z) + dz }))).sort((a, b) => Math.hypot(a.x - place.x, a.z - place.z) - Math.hypot(b.x - place.x, b.z - place.z))
            .find(({ x, z }) => [-12, -4, 4, 12].every((dx) => [-12, -4, 4, 12].every((dz) => isIn(x + dx, z + dz))));
        const at = (x, y, z) => ({ x: middle.x + x, y: 160 + y, z: middle.z + z });
        overworld.fillBlocks(new BlockVolume(at(-12, -1, -12), at(12, -1, 12)), "minecraft:stone");
        overworld.fillBlocks(new BlockVolume(at(-12, 0, -12), at(12, 6, 12)), "minecraft:air");
        t.log(biome, middle, overworld.getBiome(at(0, 0, 0)).id);
        try {
            await look({ overworld, at, block: (x, y, z) => overworld.getBlock(at(x, y, z)), set: (x, y, z, type) => overworld.getBlock(at(x, y, z)).setType(type) });
        } finally {
            for (const entity of overworld.getEntities({ type: "minecraft:item", location: at(0, 0, 0), maxDistance: 40 })) entity.remove();
            overworld.fillBlocks(new BlockVolume(at(-12, -1, -12), at(12, 6, 12)), "minecraft:air");
        }
    });
}
function somebody(t, overworld, at, name, mode = GameMode.Survival) {
    const player = spawnSimulatedPlayer({ dimension: overworld, ...at, x: at.x + 0.5, z: at.z + 0.5 }, name, mode);
    t.cleanup.push(() => player.disconnect());
    return player;
}

// Only tries out how the game behaves while a button is held
test("X holding a pan", async (t) => {
    await platform(t, "mesa", async ({ overworld, at, block, set }) => {
        const events = [], player = somebody(t, overworld, at(0, 0, 0), "holder");
        const note = (text) => events.push(`${system.currentTick} ${text}`);
        for (const name of ["itemStartUse", "itemStopUse", "itemReleaseUse", "itemUse"]) {
            const listener = world.afterEvents[name].subscribe(({ itemStack }) => note(`${name} ${itemStack?.typeId.slice(Q.length)}`));
            t.cleanup.push(() => world.afterEvents[name].unsubscribe(listener));
        }
        const clicks = world.beforeEvents.playerInteractWithBlock.subscribe(({ block: on, isFirstEvent, itemStack }) => note(`click first ${isFirstEvent} on ${on.typeId.split(":")[1]} with ${itemStack?.typeId.slice(Q.length)}`));
        const placed = world.afterEvents.playerPlaceBlock.subscribe(({ block: on }) => note(`placed ${on.typeId}`));
        t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(clicks), () => world.afterEvents.playerPlaceBlock.unsubscribe(placed));
        const find = async (found) => { note(`finds ${found}`); system.sendScriptEvent(`${Q}coffee_find`, JSON.stringify({ player: player.name, found })); };
        const fresh = async (x, type) => {
            player.stopBuild(); player.stopUsingItem(); player.stopInteracting();
            await t.wait(20);
            for (let y = 0; y < 3; y++) { set(0, y, 2, "minecraft:air"); set(0, y, 3, "minecraft:air"); }
            set(0, 0, 3, "minecraft:stone");
            if (type) set(0, 0, 2, type);
            player.setItem(new ItemStack(PAN), 0, true);
            player.lookAtBlock(at(0, 0, 2));
            await t.wait(5);
            events.length = 0;
        };
        const show = (what) => t.log(what, events.splice(0), "blocks", [[0, 2], [1, 2], [0, 3], [1, 3]].map(([y, z]) => block(0, y, z).typeId.split(":")[1]), inHand(player)?.typeId);
        await t.wait(20);

        await fresh(0, "minecraft:sand");
        player.startBuild(0);
        await t.wait(70);
        show("A startBuild on sand for 70 ticks");

        await fresh(0, "minecraft:sand");
        player.startBuild(0);
        await t.wait(12);
        find([0, 0, 1, 0, 0]);
        await t.wait(20);
        show("B startBuild on sand, a find after 12");

        await fresh(0, "minecraft:sand");
        player.useItemInSlot(0);
        await t.wait(10);
        player.startBuild(0);
        await t.wait(10);
        show("C useItemInSlot, then startBuild");
        find([0, 0, 1, 0, 0]);
        await t.wait(10);
        show("C after the find");
        player.useItemInSlot(0);
        await t.wait(50);
        show("C used again");

        await fresh(0, "minecraft:sand");
        player.startBuild(0);
        await t.wait(8);
        player.useItemInSlot(0);
        await t.wait(8);
        find([0, 0, 1, 0, 0]);
        await t.wait(2);
        set(0, 0, 2, "minecraft:air");
        await t.wait(20);
        show("D startBuild, useItemInSlot, a find, and then there is stone");

        await fresh(0, "minecraft:lever");
        player.startBuild(0);
        await t.wait(20);
        show("E startBuild on a lever");
        find([0, 0, 1, 0, 0]);
        await t.wait(20);
        show("E after the find");

        await fresh(0, "minecraft:sand");
        player.lookAtLocation(at(0.5, 20, 3));
        await t.wait(5);
        player.startBuild(0);
        await t.wait(10);
        player.lookAtBlock(at(0, 0, 2));
        await t.wait(20);
        show("F startBuild into the air, then at sand");

        await fresh(0, "minecraft:sand");
        player.useItemInSlot(0);
        await t.wait(10);
        player.stopUsingItem();
        await t.wait(2);
        show("G let go");
        player.useItemInSlot(0);
        await t.wait(10);
        find([0, 0, 1, 0, 0]);
        await t.wait(3);
        player.stopUsingItem();
        await t.wait(3);
        show("G let go after a find");
    });
}, { ticks: 3000, alone: true });
