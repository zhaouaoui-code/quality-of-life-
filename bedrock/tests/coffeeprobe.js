// Only tries out how the game behaves
import { BlockPermutation, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);

test("X sneaking", async (t) => {
    const events = [];
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (Math.abs(e.block.location.x - t.origin.x) < 60) events.push(`${system.currentTick} ${e.player.name} sneaks ${e.player.isSneaking} first ${e.isFirstEvent} ${e.block.typeId} ${e.blockFace} ${e.itemStack?.typeId}`); });
    const placed = world.afterEvents.playerPlaceBlock.subscribe((e) => events.push(`${system.currentTick} placed ${e.block.typeId}`));
    const ways = {
        slot: (p, at) => p.useItemInSlotOnBlock(0, at, Direction.Up, { x: 0.5, y: 1, z: 0.5 }), interactWithBlock: (p, at) => p.interactWithBlock(at, Direction.Up), interact: (p) => p.interact(), startBuild: (p) => p.startBuild(0), useItemInSlot: (p) => p.useItemInSlot(0),
    };
    for (const [i, [name, way]] of Object.entries(ways).entries()) for (const [k, type] of [`${M}poplar_trapdoor`, `${Q}coffee_trapdoor`, `${M}poplar_planks`].entries()) {
        const x = i * 12 - 30 + k * 4;
        t.set(x, 0, 2, type, k === 0 ? { upside_down_bit: true } : k === 1 ? { "minecraft:vertical_half": "top" } : {});
        const player = t.player(x, 0, 0, { mode: GameMode.Creative });
        await t.wait(10);
        player.setItem(new ItemStack("minecraft:dirt", 16), 0, true);
        player.isSneaking = true;
        await t.wait(10);
        player.lookAtBlock(t.at(x, 0, 2));
        await t.wait(4);
        let result;
        try { result = way(player, t.at(x, 0, 2)); } catch (error) { result = String(error); }
        await t.wait(3);
        try { player.stopBuild(); player.stopInteracting(); player.stopUsingItem(); } catch (error) { events.push(String(error)); }
        await t.wait(3);
        const near = []; for (let dx = -1; dx <= 1; dx++) for (let y = 0; y < 3; y++) for (let z = 0; z < 4; z++) if (t.block(x + dx, y, z).typeId === "minecraft:dirt") near.push([dx, y, z].join());
        t.log(name, type, "said", String(result), "sneaks", player.isSneaking, "dirt at", near, "state", t.block(x, 0, 2).permutation.getAllStates(), events.splice(0));
    }
    world.beforeEvents.playerInteractWithBlock.unsubscribe(listener);
    world.afterEvents.playerPlaceBlock.unsubscribe(placed);
}, { ticks: 1200 });

test("X holding", async (t) => {
    const events = [];
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (Math.abs(e.block.location.x - t.origin.x) < 60) events.push(`${system.currentTick} first ${e.isFirstEvent} ${e.block.typeId.split(":")[1]} ${Object.values(t.relative(e.block.location))} ${e.blockFace}`); });
    // Walks along a row of slabs or logs and holds the button
    for (const [what, type, item, ours] of [["slabs", `${M}poplar_slab`, `${M}poplar_slab`, 0], ["slabs", `${Q}coffee_slab`, `${Q}coffee_slab`, 1], ["logs", `${M}poplar_log`, "minecraft:iron_axe", 0], ["logs", `${Q}coffee_log`, "minecraft:iron_axe", 1]]) {
        for (const hold of ["startBuild", "interact", "slot"]) {
            const z = -24 + (what === "logs" ? 24 : 0) + ours * 12 + ["startBuild", "interact", "slot"].indexOf(hold) * 4;
            for (let x = -4; x <= 6; x++) t.set(x, 0, z + 1, type);
            const player = t.player(-4, 0, z - 1);
            await t.wait(10);
            player.setItem(new ItemStack(item, item.endsWith("axe") ? 1 : 32), 0, true);
            await t.wait(4);
            const look = (x) => player.lookAtLocation({ ...t.at(x + 0.5, 0, z + 1.4), y: t.at(0, 0, 0).y + (what === "logs" ? 0.99 : 0.5) });
            look(-4);
            await t.wait(3);
            for (let x = -4; x <= 6; x++) {
                player.teleport(t.at(x + 0.5, 0, z - 0.5));
                look(x);
                if (hold === "startBuild") { if (x === -4) player.startBuild(0); } else if (hold === "interact") { if (x === -4) player.interact(); } else player.useItemInSlotOnBlock(0, t.at(x, 0, z + 1), Direction.Up, { x: 0.5, y: 0.5, z: 0.5 });
                await t.wait(5);
            }
            try { player.stopBuild(); player.stopInteracting(); } catch (error) { events.push(String(error)); }
            const row = []; for (let x = -4; x <= 6; x++) row.push(`${t.block(x, 0, z + 1).typeId.split(":")[1]}${state(t.block(x, 0, z + 1), "double") ? "2" : ""}${t.block(x, 1, z + 1).isAir ? "" : `+${t.block(x, 1, z + 1).typeId.split(":")[1]}`}`);
            t.log(what, hold, type, row, "EVENTS", events.splice(0));
            player.disconnect();
            await t.wait(5);
        }
    }
    world.beforeEvents.playerInteractWithBlock.unsubscribe(listener);
}, { ticks: 2400, alone: true });

test("X doors at the edge of the land", async (t) => {
    const wrong = [];
    let same = 0;
    for (let n = 0; n < 24; n++) {
        const x = 40000 + n * 300, at = (dx, dy, dz) => ({ x: x + dx, y: -60 + dy, z: dz }), D = t.dimension, on = n % 2 === 0, delay = (n >> 1) % 7;
        const set = (dx, dy, dz, type, states) => D.getBlock(at(dx, dy, dz)).setPermutation(BlockPermutation.resolve(type, states));
        const load = async () => {
            D.runCommand(`tickingarea add circle ${x} -60 0 1 edge${n} true`);
            for (let i = 0; i < 200 && !D.isChunkLoaded(at(0, 0, 0)); i++) await t.wait(1);
            await t.wait(5);
        };
        await load();
        const rows = [];
        for (let i = 0; i < 8; i++) for (const [k, wood] of [`${M}poplar_`, `${Q}coffee_`].entries()) {
            const dx = i * 2, dz = k * 6, ours = k === 1, kind = ["door", "trapdoor", "fence_gate"][i % 3];
            set(dx, 0, dz, wood + kind);
            if (kind === "door") set(dx, 1, dz, wood + kind, ours ? { "minecraft:multi_block_part": 1 } : { upper_block_bit: true });
            if (!on) set(dx, 0, dz + 1, "minecraft:redstone_block");
            rows.push([dx, dz, ours, kind]);
        }
        await t.wait(20);
        const open = () => rows.map(([dx, dz, ours]) => (ours ? state(D.getBlock(at(dx, 0, dz)), "open") : D.getBlock(at(dx, 0, dz)).permutation.getState("open_bit")));
        const before = open();
        for (const [dx, dz] of rows) set(dx, 0, dz + 1, on ? "minecraft:redstone_block" : "minecraft:air");
        if (delay) await t.wait(delay);
        D.runCommand(`tickingarea remove edge${n}`);
        await t.wait(60);
        const gone = !D.isChunkLoaded(at(0, 0, 0));
        await load();
        const first = open();
        await t.wait(30);
        const after = open();
        after.forEach((is, i) => { if (is !== on) wrong.push(`${rows[i][2] ? "ours" : "theirs"} ${rows[i][3]} on ${on} delay ${delay} gone ${gone} before ${before[i]} first ${first[i]}`); else same++; });
        D.runCommand(`tickingarea remove edge${n}`);
        await t.wait(2);
    }
    t.log(same, "right,", wrong.length, "wrong", wrong);
}, { ticks: 9000 });
