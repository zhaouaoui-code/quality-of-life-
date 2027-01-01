// Only tries out how the game behaves
import { BlockPermutation, Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);

test("X sneaking", async (t) => {
    const events = [];
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (Math.abs(e.block.location.x - t.origin.x) < 60) events.push(`${system.currentTick} sneaks ${e.player.isSneaking} first ${e.isFirstEvent} ${e.block.typeId} ${Object.values(t.relative(e.block.location))} ${e.blockFace}`); });
    const kinds = { trapdoor: [{ upside_down_bit: true }, { "minecraft:vertical_half": "top" }], fence_gate: [{}, {}], door: [{}, {}], button: [{ facing_direction: 1 }, { "minecraft:block_face": "up" }] };
    let n = 0;
    for (const [kind, states] of Object.entries(kinds)) for (const item of ["dirt", "torch"]) for (const sneaks of [false, true]) for (const k of [0, 1]) {
        const x = (n++ % 8) * 5 - 18, type = (k ? `${Q}coffee_` : `${M}poplar_`) + kind;
        t.fill(x - 1, 0, 1, x + 1, 3, 4, "minecraft:air");
        t.set(x, 0, 2, type, states[k]);
        if (kind === "door") t.set(x, 1, 2, type, k ? { "minecraft:multi_block_part": 1 } : { upper_block_bit: true });
        const player = t.player(x, 0, 0, { mode: GameMode.Creative });
        await t.wait(8);
        player.setItem(new ItemStack(M + item, 16), 0, true);
        player.isSneaking = sneaks;
        await t.wait(6);
        player.lookAtLocation(kind === "door" ? t.at(x + 0.5, 1.5, 2) : t.at(x + 0.5, kind === "button" ? 0.1 : 1, 2.5));
        await t.wait(4);
        player.startBuild(0);
        await t.wait(2);
        player.stopBuild();
        await t.wait(4);
        const near = []; for (let dx = -1; dx <= 1; dx++) for (let y = 0; y < 3; y++) for (let z = 0; z < 4; z++) if (t.block(x + dx, y, z).typeId === M + item) near.push([dx, y, z].join());
        const states_ = t.block(x, 0, 2).permutation.getAllStates();
        t.log(type, item, "sneaks", sneaks, "placed at", near, "open", states_.open_bit ?? states_[`${Q}open`] ?? states_[`${Q}pressed`] ?? states_.button_pressed_bit, events.splice(0));
        player.disconnect();
        await t.wait(2);
    }
    world.beforeEvents.playerInteractWithBlock.unsubscribe(listener);
}, { ticks: 2400 });

test("X holding bone meal", async (t) => {
    const events = [];
    const listener = world.beforeEvents.playerInteractWithBlock.subscribe((e) => { if (Math.abs(e.block.location.x - t.origin.x) < 60) events.push(`${system.currentTick} first ${e.isFirstEvent} ${e.block.typeId.split(":")[1]}`); });
    for (const [i, type] of ["wheat", "poplar_sapling", "bamboo_sapling", "grass_block"].entries()) {
        const x = i * 6 - 9;
        t.set(x, -1, 2, type === "wheat" ? "minecraft:farmland" : "minecraft:grass_block");
        if (type !== "grass_block") t.set(x, 0, 2, M + type);
        const player = t.player(x, 0, 0);
        await t.wait(8);
        player.setItem(new ItemStack("minecraft:bone_meal", 64), 0, true);
        player.lookAtLocation(t.at(x + 0.5, type === "grass_block" ? 0 : 0.2, 2.5));
        await t.wait(5);
        player.startBuild(0);
        await t.wait(40);
        player.stopBuild();
        t.log(type, "bone meal left", t.carried(player, "minecraft:bone_meal"), "of 64", events.splice(0));
    }
    world.beforeEvents.playerInteractWithBlock.unsubscribe(listener);
}, { ticks: 600 });

test("X doors at the edge of the land", async (t) => {
    const wrong = [];
    let same = 0, unloaded = 0;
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
        if (gone) unloaded++;
        await load();
        const first = open();
        await t.wait(30);
        const after = open();
        after.forEach((is, i) => { if (is !== on) wrong.push(`${rows[i][2] ? "ours" : "theirs"} ${rows[i][3]} on ${on} delay ${delay} gone ${gone} before ${before[i]} first ${first[i]}`); else same++; });
        D.runCommand(`tickingarea remove edge${n}`);
        await t.wait(2);
    }
    t.log(same, "right,", wrong.length, "wrong", wrong, "unloaded", unloaded);
}, { ticks: 9000 });
