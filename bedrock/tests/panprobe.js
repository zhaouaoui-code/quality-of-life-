// Only tries out what the game tells when somebody uses a pan on water
import { Direction, ItemStack, system, world } from "@minecraft/server";
import { PAN } from "./coffeetools.js";
import { test } from "./harness.js";

const short = (type) => type?.replace(/^(minecraft|quality_of_life):/, "");
const hitOf = (hit) => hit && `${short(hit.block.typeId)} ${hit.block.x},${hit.block.y},${hit.block.z} ${hit.face} ${[hit.faceLocation.x, hit.faceLocation.y, hit.faceLocation.z].map((n) => n.toFixed(2))}`;

test("X a pan at water", async (t) => {
    const TOP = 12;
    t.fill(-12, 0, -4, 12, TOP - 1, 12, "minecraft:stone");
    // shallow on one side, deep on the other
    t.fill(-10, TOP - 2, 1, -2, TOP - 1, 10, "minecraft:water");
    t.fill(0, 1, 1, 10, TOP - 1, 10, "minecraft:water");
    t.fill(-10, TOP - 3, 1, -2, TOP - 3, 10, "minecraft:dirt");
    const player = t.player(-6, TOP, 0);
    let events = [];
    const from = system.currentTick, note = (text) => events.push(`${system.currentTick - from} ${text}`);
    for (const name of ["itemStartUse", "itemStopUse", "itemReleaseUse", "itemUse"]) {
        const listener = world.afterEvents[name].subscribe(({ source }) => source.id === player.id && note(name));
        t.cleanup.push(() => world.afterEvents[name].unsubscribe(listener));
    }
    const clicks = world.beforeEvents.playerInteractWithBlock.subscribe(({ player: who, block, blockFace, faceLocation, isFirstEvent }) => who.id === player.id && note(`click ${isFirstEvent ? "first" : "again"} ${short(block.typeId)} ${t.relative(block.location).y} ${blockFace} ${[faceLocation.x, faceLocation.y, faceLocation.z].map((n) => n.toFixed(2))}`));
    const placed = world.afterEvents.playerPlaceBlock.subscribe(({ block, player: who }) => who.id === player.id && note(`placed ${short(block.typeId)} ${JSON.stringify(t.relative(block.location))} ${block.isWaterlogged}`));
    t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(clicks), () => world.afterEvents.playerPlaceBlock.unsubscribe(placed));
    const again = () => {
        t.fill(-10, TOP - 2, 1, -2, TOP - 1, 10, "minecraft:water");
        t.fill(0, TOP - 2, 1, 10, TOP - 1, 10, "minecraft:water");
        t.fill(-10, TOP, 1, 10, TOP + 2, 10, "minecraft:air");
    };
    async function look(where, feet, aim, hold = PAN) {
        player.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(hold, 5));
        player.selectedSlotIndex = 0;
        if (feet) player.teleport(t.at(...feet), { rotation: { x: 0, y: 0 } });
        await t.wait(4);
        player.lookAtLocation(t.at(...aim));
        await t.wait(5);
        const eye = player.getHeadLocation();
        t.log(`== ${where}: eye`, t.relative(eye), "view", player.getViewDirection(), "inWater", player.isInWater, "sneaks", player.isSneaking,
            "| all", hitOf(player.getBlockFromViewDirection({ maxDistance: 12, includeLiquidBlocks: true, includePassableBlocks: true })),
            "| liquid", hitOf(player.getBlockFromViewDirection({ maxDistance: 12, includeLiquidBlocks: true, includePassableBlocks: false })),
            "| passable", hitOf(player.getBlockFromViewDirection({ maxDistance: 12, includeLiquidBlocks: false, includePassableBlocks: true })),
            "| solid", hitOf(player.getBlockFromViewDirection({ maxDistance: 12, includeLiquidBlocks: false, includePassableBlocks: false })));
        for (const [how, start, stop] of [
            ["build", () => player.startBuild(0), () => player.stopBuild()],
            ["use", () => note(`useItemInSlot ${player.useItemInSlot(0)}`), () => player.stopUsingItem()],
        ]) {
            events = [];
            start();
            await t.wait(9);
            note("lets go");
            stop();
            await t.wait(4);
            t.log(`   ${how}:`, events.join("; "));
            again();
            await t.wait(3);
        }
    }
    // the shore
    await look("shore, bed in reach", [-5.5, TOP, 0.6], [-5.5, TOP - 0.1, 2.2]);
    await look("shore, bed out of reach", [5.5, TOP, 0.6], [5.5, TOP - 0.1, 2.2]);
    await look("shore, water far away", [5.5, TOP, 0.6], [5.5, TOP - 0.1, 6.5]);
    await look("in the shallow water", [-5.5, TOP - 2, 4.5], [-5.5, TOP - 0.1, 5.8]);
    await look("swimming", [5.5, TOP - 1.2, 4.5], [5.5, TOP - 0.1, 6]);
    await look("below the surface", [-5.5, TOP - 2, 4.5], [-5.5, TOP - 2, 5.5]);
    // what grows in it and lies on it
    const stand = [-5.5, TOP, 0.6], aim = [-5.5, TOP - 0.1, 1.7];
    for (const [name, put] of Object.entries({
        seagrass: () => t.fill(-7, TOP - 2, 1, -4, TOP - 2, 3, "minecraft:seagrass"),
        "seagrass at the top": () => t.fill(-7, TOP - 1, 1, -4, TOP - 1, 3, "minecraft:seagrass"),
        kelp: () => t.fill(-7, TOP - 2, 1, -4, TOP - 1, 3, "minecraft:kelp"),
        "lily pad": () => t.fill(-7, TOP, 1, -4, TOP, 3, "minecraft:waterlily"),
        ice: () => t.fill(-7, TOP - 1, 1, -4, TOP - 1, 3, "minecraft:ice"),
        "flowing water": () => t.fill(-7, TOP - 1, 1, -4, TOP - 1, 3, "minecraft:flowing_water", { liquid_depth: 4 }),
        "a slab under water": () => { t.fill(-7, TOP - 1, 1, -4, TOP - 1, 3, "minecraft:stone_block_slab"); for (let x = -7; x <= -4; x++) for (let z = 1; z <= 3; z++) t.block(x, TOP - 1, z).setWaterlogged(true); },
        cauldron: () => t.fill(-7, TOP - 1, 1, -4, TOP - 1, 3, "minecraft:cauldron", { fill_level: 6, cauldron_liquid: "water" }),
    })) {
        again();
        put();
        await t.wait(2);
        const block = t.block(-6, name === "seagrass" ? TOP - 2 : name === "lily pad" ? TOP : TOP - 1, 1);
        t.log(name, block.typeId, block.isLiquid, block.isWaterlogged, block.isAir, block.getTags(), block.permutation.getAllStates());
        await look(name, stand, aim);
    }
    // a click on a place that the server is told
    for (const [what, aimed] of Object.entries({ "the bed": [-6, TOP - 3, 1], "the water": [-6, TOP - 1, 1] })) {
        again();
        player.teleport(t.at(-5.5, TOP, 0.6));
        player.lookAtLocation(t.at(-5.5, TOP - 0.1, 1.7));
        await t.wait(6);
        events = [];
        note(`useItemInSlotOnBlock ${player.useItemInSlotOnBlock(0, t.at(...aimed), Direction.Up)}`);
        await t.wait(5);
        player.stopUsingItem();
        t.log("a click on", what, events.join("; "));
    }
    // how fast the clock of the world goes
    t.log("clock", world.getAbsoluteTime(), world.getTimeOfDay(), system.currentTick);
}, { ticks: 1200 });
