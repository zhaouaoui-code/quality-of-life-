import { BlockTypes, Direction, EnchantmentType, GameMode, ItemStack, LiquidType, system } from "@minecraft/server";
import { BACK, bothSolid, container, craft, LEFT, mine, put, scan, STAIRS, state, sweep, touch, WAYS } from "./buildingtools.js";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const COFFEE = `${Q}coffee_`, POPLAR = `${M}poplar_`;
const LOG = `${COFFEE}log`, PLANKS = `${COFFEE}planks`, LEAVES = `${COFFEE}leaves`, SAPLING = `${COFFEE}sapling`, BERRIES = `${COFFEE}berries`;
// What vanilla trapdoors call these ways
const TRAPDOOR = { east: 0, west: 1, south: 2, north: 3 };

// ---- recipes

test("recipes of coffee wood", async (t) => {
    const stick = "minecraft:stick", slab = `${COFFEE}slab`, string = "minecraft:string", p = PLANKS, s = stick, _ = null;
    const wanted = {
        planks: [[LOG], `4 ${PLANKS}`], "planks of wood": [[`${COFFEE}wood`], `4 ${PLANKS}`], "planks of stripped logs": [[`${Q}stripped_coffee_log`], `4 ${PLANKS}`], "planks of stripped wood": [[`${Q}stripped_coffee_wood`], `4 ${PLANKS}`],
        wood: [[LOG, LOG, _, LOG, LOG], `3 ${COFFEE}wood`], "stripped wood": [Array(5).fill(`${Q}stripped_coffee_log`).map((one, i) => (i === 2 ? _ : one)), `3 ${Q}stripped_coffee_wood`],
        stairs: [[p, _, _, p, p, _, p, p, p], `4 ${COFFEE}stairs`], slab: [[p, p, p], `6 ${slab}`], fence: [[p, s, p, p, s, p], `3 ${COFFEE}fence`], gate: [[s, p, s, s, p, s], `1 ${COFFEE}fence_gate`],
        door: [[p, p, _, p, p, _, p, p], `3 ${COFFEE}door`], trapdoor: [[p, p, p, p, p, p], `2 ${COFFEE}trapdoor`], plate: [[p, p], `1 ${COFFEE}pressure_plate`], button: [[p], `1 ${COFFEE}button`],
        // those of the game
        "crafting table": [[p, p, _, p, p], "1 minecraft:crafting_table"], sticks: [[p, _, _, p], "4 minecraft:stick"], chest: [[p, p, p, p, _, p, p, p, p], "1 minecraft:chest"],
        barrel: [[p, slab, p, p, _, p, p, slab, p], "1 minecraft:barrel"], pickaxe: [[p, p, p, _, s, _, _, s], "1 minecraft:wooden_pickaxe"], bookshelf: [[p, p, p, "book", "book", "book", p, p, p], "1 minecraft:bookshelf"],
        shield: [[p, "iron_ingot", p, p, p, p, _, p], "1 minecraft:shield"], bowl: [[p, _, p, _, p], "4 minecraft:bowl"], campfire: [[_, s, _, s, "coal", s, LOG, LOG, LOG], "1 minecraft:campfire"],
        smoker: [[_, LOG, _, LOG, "furnace", LOG, _, LOG], "1 minecraft:smoker"], loom: [[string, string, _, p, p], "1 minecraft:loom"], composter: [[slab, _, slab, slab, _, slab, slab, slab, slab], "1 minecraft:composter"],
        lectern: [[slab, slab, slab, _, "bookshelf", _, _, slab], "1 minecraft:lectern"], piston: [[p, p, p, "cobblestone", "iron_ingot", "cobblestone", "cobblestone", "redstone", "cobblestone"], "1 minecraft:piston"],
        bed: [["white_wool", "white_wool", "white_wool", p, p, p], "1 minecraft:bed"],
    };
    const wrong = [];
    const names = Object.keys(wanted);
    for (let i = 0; i < names.length; i += 6) {
        await Promise.all(names.slice(i, i + 6).map(async (name, k) => {
            const made = await craft(t, k * 5 - 12, 0, wanted[name][0]);
            if (made !== wanted[name][1]) wrong.push(`${name}: ${made}`);
        }));
    }
    t.equal(wrong.join("; "), "", "recipes");
}, { ticks: 1200 });

test("charcoal and fuel", async (t) => {
    const burns = { [LOG]: 300, [PLANKS]: 300, [`${COFFEE}slab`]: 150, [`${COFFEE}door`]: 200, [`${COFFEE}button`]: 100, [SAPLING]: 100, [`${COFFEE}stairs`]: 300 };
    for (const [i, type] of [LOG, `${Q}stripped_coffee_log`, `${COFFEE}wood`, `${Q}stripped_coffee_wood`, LEAVES].entries()) {
        t.set(i * 2, 0, 0, "minecraft:furnace");
        const furnace = t.block(i * 2, 0, 0).getComponent("minecraft:inventory").container;
        furnace.setItem(0, new ItemStack(type));
        furnace.setItem(1, new ItemStack("minecraft:coal"));
    }
    for (const [i, type] of Object.keys(burns).entries()) {
        t.set(i * 2, 0, 4, "minecraft:furnace");
        const furnace = t.block(i * 2, 0, 4).getComponent("minecraft:inventory").container;
        furnace.setItem(0, new ItemStack("minecraft:sand", 8));
        furnace.setItem(1, new ItemStack(type));
    }
    const went = {}, start = system.currentTick;
    for (let i = 0; i < 330; i++) {
        await t.wait(1);
        for (const [n, type] of Object.keys(burns).entries()) if (!went[type] && i > 5 && t.block(n * 2, 0, 4).typeId === "minecraft:furnace") went[type] = system.currentTick - start;
    }
    const made = [0, 2, 4, 6, 8].map((x) => t.block(x, 0, 0).getComponent("minecraft:inventory").container.getItem(2)?.typeId);
    t.log("fuel", went);
    t.equal(made.join(), [...Array(4).fill("minecraft:charcoal"), "minecraft:leaf_litter"].join(), "what logs and leaves become in a furnace");
    for (const [type, ticks] of Object.entries(burns)) t.near(went[type], ticks, 15, `${type} burns`);
}, { ticks: 700 });

// ---- logs

test("logs lie as they are put, and an axe strips them", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    t.set(3, 1, 0, "minecraft:stone");
    await put(t, player, LOG, [3, 1, 0], Direction.Up, "east");
    await put(t, player, LOG, [3, 1, 0], Direction.West, "east");
    await put(t, player, LOG, [3, 1, 0], Direction.South, "east");
    t.equal([[3, 2, 0], [2, 1, 0], [3, 1, 1]].map((at) => state(t.block(...at), "minecraft:block_face")).join(), "up,west,south", "the ways of logs");
    const survivor = t.player(0, 0, 3);
    await t.wait(10);
    t.set(0, 0, 5, `${COFFEE}wood`, { "minecraft:block_face": "east" });
    for (const [x, y, z] of [[3, 1, 1], [0, 0, 5]]) {
        const type = t.block(x, y, z).typeId, face = state(t.block(x, y, z), "minecraft:block_face");
        await put(t, survivor, new ItemStack("minecraft:iron_axe"), [x, y, z], Direction.South, "south");
        t.equal(`${t.block(x, y, z).typeId} ${state(t.block(x, y, z), "minecraft:block_face")}`, `${type.replace(Q, `${Q}stripped_`)} ${face}`, "stripped");
        const axe = container(survivor).getItem(0);
        t.equal(axe?.getComponent("minecraft:durability").damage, 1, "what the axe lost");
    }
    await put(t, survivor, "minecraft:dirt", [0, 0, 5], Direction.Up, "south");
    t.equal(t.block(0, 1, 5).typeId, "minecraft:dirt", "a block that is put onto a log");
});

test("breaking takes as long as with other wood", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const pairs = { log: "log", planks: "planks", stairs: "stairs", slab: "slab", fence: "fence", fence_gate: "fence_gate", trapdoor: "trapdoor", pressure_plate: "pressure_plate", button: "button", leaves: "leaves", sapling: "sapling" };
    const tools = [undefined, "minecraft:iron_axe", "minecraft:iron_hoe", "minecraft:shears"], result = {}, wrong = [];
    for (const name of Object.keys(pairs)) {
        for (const tool of tools) {
            if (tool && !tool.endsWith("axe") !== (name === "leaves")) continue;
            const took = [];
            for (const type of [name === "leaves" ? "minecraft:red_poplar_leaves" : POPLAR + name, COFFEE + name]) {
                t.set(0, 0, 2, type, name === "button" ? (type.startsWith(M) ? { facing_direction: 1 } : { "minecraft:block_face": "up" }) : {});
                container(player).setItem(0, tool && new ItemStack(tool));
                await t.wait(3);
                took.push(await mine(t, player, 0, 0, 2, 220));
                await t.wait(4);
            }
            result[`${name} ${tool ?? "hand"}`] = took.join("/");
            if (Math.abs(took[0] - took[1]) > Math.max(2, took[0] * 0.1)) wrong.push(`${name} with ${tool ?? "a hand"}: ${took[1]} ticks instead of ${took[0]}`);
        }
    }
    t.log(result);
    t.equal(wrong.join("; "), "", "times");
}, { ticks: 4000 });

test("fire and explosions", async (t) => {
    for (const [i, type] of [`${POPLAR}planks`, PLANKS, `${POPLAR}log`, LOG, "minecraft:red_poplar_leaves", LEAVES].entries()) {
        const x = i * 7 - 18;
        t.fill(x, 1, -2, x + 2, 3, 0, type);
        t.fill(x, -1, -2, x + 2, -1, 0, "minecraft:netherrack");
        t.fill(x, 0, -2, x + 2, 0, 0, "minecraft:fire");
    }
    const left = () => Array.from({ length: 6 }, (_, i) => t.count(i * 7 - 18, 1, -2, i * 7 - 16, 3, 0, [`${POPLAR}planks`, PLANKS, `${POPLAR}log`, LOG, "minecraft:red_poplar_leaves", LEAVES][i]));
    const burnt = [];
    for (let i = 0; i < 6; i++) {
        await t.wait(200);
        burnt.push(left().join("/"));
    }
    t.log("left in a fire", burnt);
    const last = left();
    t.ok(last[1] < 27 && last[3] < 27 && last[5] < 27, `nothing burns: ${last}`);
}, { ticks: 1500 });

test("explosions break as much of a thick wall as with other wood", async (t) => {
    const types = [`${POPLAR}planks`, PLANKS, `${POPLAR}log`, LOG, `${POPLAR}fence`, `${COFFEE}fence`, "minecraft:red_poplar_leaves", LEAVES], broken = types.map(() => 0), rounds = 5;
    for (let round = 0; round < rounds; round++) {
        types.forEach((type, i) => t.fill(i * 9 - 34, 0, -2, i * 9 - 30, 4, 2, type));
        await t.wait(2);
        types.forEach((_, i) => t.dimension.createExplosion(t.at(i * 9 - 31.5, 5.2, 0.5), 2.5, { breaksBlocks: true }));
        await t.wait(4);
        types.forEach((type, i) => { broken[i] += 125 - t.count(i * 9 - 34, 0, -2, i * 9 - 30, 4, 2, type); });
        sweep(t);
    }
    t.log("broken of", 125 * rounds, Object.fromEntries(types.map((type, i) => [type, broken[i]])));
    for (let i = 0; i < types.length; i += 2) {
        t.ok(broken[i] > 20 && broken[i] < 125 * rounds - 20, `this explosion doesn't tell anything about ${types[i]}: ${broken[i]}`);
        t.near(broken[i + 1] / broken[i], 1, 0.25, `${types[i + 1]} breaks as often as the one of the game`);
    }
});

// ---- shapes

test("stairs are like those of the game", async (t) => {
    // Without anybody there, the endermites would be gone at once
    t.player(0, 0, 14, { mode: GameMode.Creative });
    const wrong = [], corners = {};
    /** One pair of stairs beside another one, of both kinds of wood. */
    const both = (x, z, way, half, other) => {
        t.set(x, 0, z, `${POPLAR}stairs`, { weirdo_direction: STAIRS[way], upside_down_bit: half === "top" });
        t.set(x + 8, 0, z, `${COFFEE}stairs`, { "minecraft:cardinal_direction": way, "minecraft:vertical_half": half });
        if (!other) return;
        const [dx, dz] = WAYS[other.at];
        t.set(x + dx, 0, z + dz, `${POPLAR}stairs`, { weirdo_direction: STAIRS[other.way], upside_down_bit: half === "top" });
        t.set(x + 8 + dx, 0, z + dz, other.mixed ? `${POPLAR}stairs` : `${COFFEE}stairs`, other.mixed ? { weirdo_direction: STAIRS[other.way], upside_down_bit: half === "top" } : { "minecraft:cardinal_direction": other.way, "minecraft:vertical_half": half });
    };
    for (const half of ["bottom", "top"]) {
        for (const way of Object.keys(WAYS)) {
            // Below the upper half it takes longer to look
            const cases = [undefined, ...[way, BACK[way]].flatMap((at) => [LEFT[way], BACK[LEFT[way]]].flatMap((other) => (half === "top" ? [false] : [false, true]).map((mixed) => ({ at, way: other, mixed }))))];
            for (const other of cases) {
                both(0, 0, way, half, other);
                await t.wait(3);
                const names = [0, 8].map((x) => state(t.block(x, 0, 0), "minecraft:corner")), shapes = await bothSolid(t, 0, 8, half === "top");
                corners[names[1]] = (corners[names[1]] ?? 0) + 1;
                if (names[0] !== names[1] || shapes[0] !== shapes[1]) wrong.push(`${half} ${way} ${JSON.stringify(other)}: ${names} ${shapes.join(" ")}`);
                t.fill(-1, 0, -1, 9, 0, 1, "minecraft:air");
                await t.wait(1);
            }
        }
    }
    // stairs of the game beside ours
    for (const way of Object.keys(WAYS)) {
        const [dx, dz] = WAYS[way], made = [];
        for (const [x, wood] of [[0, POPLAR], [8, COFFEE]]) {
            t.set(Number(x), 0, 0, `${POPLAR}stairs`, { weirdo_direction: STAIRS[way] });
            t.set(Number(x) + dx, 0, dz, `${wood}stairs`, wood === COFFEE ? { "minecraft:cardinal_direction": LEFT[way] } : { weirdo_direction: STAIRS[LEFT[way]] });
            await t.wait(3);
            made.push(state(t.block(Number(x), 0, 0), "minecraft:corner"));
            t.fill(-1, 0, -1, 9, 0, 1, "minecraft:air");
        }
        if (made[0] !== made[1]) wrong.push(`stairs of the game that look ${way} are ${made[1]} beside ours, and ${made[0]} beside theirs`);
    }
    for (const half of ["bottom", "top"]) {
        both(0, 0, "north", half);
        t.log(half, "stairs of the game and ours:", await bothSolid(t, 0, 8, half === "top"));
    }
    t.log(corners, wrong.length, "differ", wrong.slice(0, 6));
    t.equal(wrong.length, 0, "stairs that differ");
    t.equal(Object.keys(corners).sort().join(), "inner_left,inner_right,none,outer_left,outer_right", "corners that were made");
}, { ticks: 5000 });

test("a player puts stairs, trapdoors and gates like those of the game", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), wrong = [];
    await t.wait(10);
    const kinds = {
        stairs: (block) => (block.typeId.startsWith(M) ? `${Object.keys(STAIRS).find((way) => STAIRS[way] === state(block, "minecraft:weirdo_direction") || STAIRS[way] === block.permutation.getState("weirdo_direction"))} ${block.permutation.getState("upside_down_bit") ? "top" : "bottom"}` : `${state(block, "minecraft:cardinal_direction")} ${state(block, "minecraft:vertical_half")}`),
        trapdoor: () => "", fence_gate: () => "", slab: (block) => state(block, "minecraft:vertical_half"),
    };
    for (const name of Object.keys(kinds)) {
        for (const way of Object.keys(WAYS)) {
            for (const { against, face, height } of [{ against: "ground", face: Direction.Up, height: 1 }, { against: "ceiling", face: Direction.Down, height: 0 }, { against: "wall", height: 0.2 }, { against: "wall", height: 0.8 }]) {
                const made = [];
                for (const wood of [POPLAR, COFFEE]) {
                    // The wall is right in front of the player, or beside what the player looks at
                    const [dx, dz] = WAYS[way], spot = [dx * 2, 1, dz * 2];
                    t.fill(-4, 0, -4, 4, 4, 4, "minecraft:air");
                    const support = against === "ground" ? [spot[0], 0, spot[2]] : against === "ceiling" ? [spot[0], 2, spot[2]] : [spot[0] + dx, 1, spot[2] + dz];
                    t.set(...support, "minecraft:stone");
                    const side = face ?? { north: Direction.South, south: Direction.North, east: Direction.West, west: Direction.East }[way];
                    await put(t, player, wood + name, support, side, way, height);
                    const block = t.block(...spot);
                    made.push(block.typeId === wood + name ? `${kinds[name](block)} ${name === "stairs" ? "" : scan(t, spot[0], spot[1], spot[2], true)}` : block.typeId);
                }
                if (made[0] !== made[1]) wrong.push(`${name} ${way} ${against} ${height}: ${made.join("   ")}`);
            }
        }
    }
    t.log(wrong.length, "differ", wrong.slice(0, 5));
    t.equal(wrong.length, 0, "blocks that were put differently");
}, { ticks: 4500 });

test("somebody who holds the button goes on with the next block", async (t) => {
    const result = {};
    for (const [what, item] of [["slab", undefined], ["log", "minecraft:iron_axe"]]) {
        for (const wood of [POPLAR, COFFEE]) {
            t.fill(-6, 0, 1, 8, 1, 3, "minecraft:air");
            t.fill(-4, 0, 2, 6, 0, 2, wood + what);
            const player = t.player(-4, 0, 0);
            await t.wait(10);
            player.setItem(new ItemStack(item ?? wood + what, item ? 1 : 32), 0, true);
            const look = (x) => player.lookAtLocation(t.at(x + 0.5, item ? 0.99 : 0.5, 2.4));
            look(-4);
            await t.wait(4);
            player.startBuild(0);
            for (let x = -4; x <= 6; x++) {
                player.teleport(t.at(x + 0.5, 0, 0.5));
                look(x);
                await t.wait(5);
            }
            // and then stays where he is
            await t.wait(15);
            player.stopBuild();
            let changed = 0;
            for (let x = -4; x <= 6; x++) if (t.block(x, 0, 2).typeId !== wood + what || state(t.block(x, 0, 2), "double")) changed++;
            const all = [wood + what, `${POPLAR}double_slab`, `${M}stripped_poplar_log`, `${Q}stripped_coffee_log`].reduce((sum, type) => sum + t.count(-6, 0, 1, 8, 1, 3, type), 0);
            result[wood + what] = `${changed}, ${all - 11} new ones`;
            player.disconnect();
            await t.wait(3);
        }
        t.equal(result[COFFEE + what], result[POPLAR + what], `a row of 11 of ${what}`);
    }
    t.log("blocks that changed:", result);
    t.equal(result[`${POPLAR}log`], "11, 0 new ones", "a row of logs of the game");
    // What opens does so as often as in the game
    const swings = {};
    for (const kind of ["bottom trapdoor", "closed fence_gate", "closed door"]) for (const item of [undefined, "minecraft:stick"]) {
        const both = [];
        for (const ours of [false, true]) {
            t.fill(-6, 0, 1, 8, 1, 3, "minecraft:air");
            setTwin(t, 0, 0, 2, kind, ours);
            const player = t.player(0, 0, 0), isOpen = () => (ours ? state(t.block(0, 0, 2), "open") : t.block(0, 0, 2).permutation.getState("open_bit"));
            await t.wait(10);
            if (item) player.setItem(new ItemStack(item), 0, true);
            player.lookAtBlock(t.at(0, 0, 2));
            await t.wait(4);
            let before = isOpen(), times = 0;
            player.startBuild(0);
            for (let i = 0; i < 30; i++) {
                await t.wait(1);
                if (isOpen() !== before) times++;
                before = isOpen();
            }
            player.stopBuild();
            both.push(times);
            player.disconnect();
            await t.wait(3);
        }
        swings[`${kind} with ${item}`] = both.join("/");
        t.ok(Math.abs(both[0] - both[1]) < 2, `a ${kind} with ${item} in the hand opened or closed ${both.join(" and ")} times`);
    }
    t.log("how often it opened or closed in 30 ticks:", swings);
    // Bone meal helps a sapling again and again
    t.set(0, -1, 5, "minecraft:grass_block");
    t.set(0, 0, 5, SAPLING);
    const player = t.player(0, 0, 3);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:bone_meal", 64), 0, true);
    player.lookAtLocation(t.at(0.5, 0.4, 5.5));
    await t.wait(4);
    player.startBuild(0);
    await t.wait(40);
    player.stopBuild();
    const used = 64 - t.carried(player, "minecraft:bone_meal");
    t.log("bone meal used in 40 ticks:", used, t.block(0, 0, 5).typeId);
    t.ok(used >= 2 && used <= 9, `${used} bone meal used in 40 ticks`);
}, { ticks: 1400 });

test("everything that opens has the shape of its twin", async (t) => {
    // Without anybody there, the endermites would be gone at once
    t.player(0, 0, 14, { mode: GameMode.Creative });
    const wrong = [];
    const compare = async (what, collides = true) => {
        const shapes = { tap: [0, 4].map((x) => scan(t, x, 0, 0, true)), collision: collides ? await bothSolid(t, 0, 4) : [] };
        for (const [kind, [vanilla, mine]] of Object.entries(shapes)) if (vanilla !== mine) wrong.push(`${what} ${kind}: ${vanilla}   ${mine}`);
    };
    for (const way of Object.keys(WAYS)) {
        for (const open of [false, true]) {
            for (const half of ["bottom", "top"]) {
                t.set(0, 0, 0, `${POPLAR}trapdoor`, { direction: TRAPDOOR[way], open_bit: open, upside_down_bit: half === "top" });
                t.set(4, 0, 0, `${COFFEE}trapdoor`, { "minecraft:cardinal_direction": way, [`${Q}open`]: open, "minecraft:vertical_half": half });
                await t.wait(1);
                await compare(`trapdoor ${way} ${half} ${open}`);
            }
            for (const wall of [false, true]) {
                t.set(0, 0, 0, `${POPLAR}fence_gate`, { "minecraft:cardinal_direction": way, open_bit: open, in_wall_bit: wall });
                t.set(4, 0, 0, `${COFFEE}fence_gate`, { "minecraft:cardinal_direction": way, [`${Q}open`]: open, [`${Q}in_wall`]: wall });
                await t.wait(1);
                await compare(`gate ${way} ${open} ${wall}`);
            }
        }
    }
    for (const way of Object.keys(WAYS)) {
        for (const open of [false, true]) {
            for (const hinge of ["left", "right"]) {
                for (const y of [0, 1]) {
                    t.set(0, y, 0, `${POPLAR}door`, { "minecraft:cardinal_direction": LEFT[BACK[way]], open_bit: open, door_hinge_bit: hinge === "right", upper_block_bit: y === 1 });
                    t.set(4, y, 0, `${COFFEE}door`, { "minecraft:cardinal_direction": way, [`${Q}open`]: open, [`${Q}hinge`]: hinge, "minecraft:multi_block_part": y });
                }
                await t.wait(1);
                await compare(`door ${way} ${hinge} ${open}`, false);
                t.fill(0, 0, 0, 4, 1, 0, "minecraft:air");
            }
        }
    }
    for (const x of [0, 4]) t.set(x, 0, 0, `${x ? COFFEE : POPLAR}pressure_plate`);
    await compare("plate", false);
    for (const [i, face] of ["down", "up", "north", "south", "west", "east"].entries()) {
        t.set(0, 1, 0, `${POPLAR}button`, { facing_direction: i });
        t.set(4, 1, 0, `${COFFEE}button`, { "minecraft:block_face": face });
        const [vanilla, mine] = [0, 4].map((x) => scan(t, x, 1, 0, true));
        if (vanilla !== mine) wrong.push(`button ${face}: ${vanilla}   ${mine}`);
    }
    for (const line of wrong.slice(0, 14)) t.log(line);
    t.equal(wrong.length, 0, "shapes that differ");
}, { ticks: 2500 });

test("light below coffee wood", async (t) => {
    t.fill(-20, 0, -2, 20, 2, 2, "minecraft:stone");
    const kinds = ["planks", "log", "slab", "slab top", "stairs", "fence", "fence_gate", "trapdoor", "leaves", "door"], result = {}, wrong = [];
    for (const [i, kind] of kinds.entries()) {
        const [name, half] = kind.split(" ");
        for (const [k, wood] of [POPLAR, COFFEE].entries()) {
            const x = i * 4 - 19 + k * 2;
            t.set(x, 0, 0, "minecraft:air");
            t.set(x, 1, 0, name === "leaves" && !k ? "minecraft:red_poplar_leaves" : wood + name, half ? { "minecraft:vertical_half": half } : {});
            t.set(x, 2, 0, "minecraft:air");
        }
    }
    await t.wait(40);
    for (const [i, kind] of kinds.entries()) {
        const levels = [0, 2].map((dx) => t.block(i * 4 - 19 + dx, 0, 0).getSkyLightLevel());
        result[kind] = levels.join("/");
        if (levels[0] !== levels[1]) wrong.push(`${kind}: ${levels[1]} instead of ${levels[0]}`);
    }
    t.log(result);
    t.equal(wrong.join("; "), "", "light");
});

// ---- slabs

test("two slabs become one block", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const slab = `${COFFEE}slab`, look = (x, y, z) => { const block = t.block(x, y, z); return block.typeId === slab ? `${state(block, "double") ? "double" : state(block, "minecraft:vertical_half")}` : block.typeId.slice(10); };
    await put(t, player, slab, [0, -1, 2], Direction.Up, "south");
    t.equal(look(0, 0, 2), "bottom", "the first slab");
    await put(t, player, slab, [0, 0, 2], Direction.Up, "south");
    t.equal(`${look(0, 0, 2)} ${look(0, 1, 2)}`, "double air", "a second one on top");
    t.equal(container(player).getItem(0).amount, 15, "slabs that are left");
    await put(t, player, slab, [0, 0, 2], Direction.Up, "south");
    t.equal(`${look(0, 0, 2)} ${look(0, 1, 2)}`, "double bottom", "a third one");
    // against the block behind, so that the place of a slab is clicked at
    t.set(2, 0, 3, "minecraft:stone");
    t.set(2, 0, 2, slab, { "minecraft:vertical_half": "top" });
    await put(t, player, slab, [2, 0, 3], Direction.North, "south", 0.2);
    t.equal(look(2, 0, 2), "double", "a slab where a top slab is");
    // from below
    t.set(-2, 2, 2, slab, { "minecraft:vertical_half": "top" });
    await put(t, player, slab, [-2, 2, 2], Direction.Down, "south", 0.5);
    t.equal(look(-2, 2, 2), "double", "a slab below a top slab");
    // beside it, not in it
    t.set(-3, 0, 1, slab);
    await put(t, player, slab, [-3, 0, 1], Direction.South, "south", 0.2);
    t.equal(`${look(-3, 0, 1)} ${look(-3, 0, 2)}`, "bottom bottom", "a slab beside a slab");
    await put(t, player, slab, [-3, 0, 1], Direction.North, "north", 0.5);
    // somebody stands there
    t.set(0, 0, 0, slab);
    player.teleport(t.at(0.5, 0.5, 0.5));
    await t.wait(10);
    await put(t, player, slab, [0, 0, 0], Direction.Up, "south");
    t.log("somebody on a slab", t.relative(player.location), t.dimension.getEntitiesAtBlockLocation(t.at(0, 0, 0)).length, player.getAABB());
    t.equal(look(0, 0, 0), "bottom", "a slab under the feet");
    sweep(t);
    container(player).clearAll();
    for (const [tool, enchantment] of [["minecraft:iron_axe"], ["minecraft:iron_axe", "silk_touch"], []]) {
        t.set(0, 0, 2, slab, { [`${Q}double`]: true });
        const stack = tool && new ItemStack(tool);
        if (enchantment) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(enchantment), level: 1 });
        container(player).setItem(0, stack);
        await t.wait(2);
        await mine(t, player, 0, 0, 2, 150);
        await t.wait(3);
        t.equal(t.dropped(slab) + t.carried(player, slab), 2, `slabs of a double one with ${tool} ${enchantment}`);
        sweep(t);
        container(player).clearAll();
    }
    for (const [x, half, holds] of [[4, "top", true], [5, "bottom", false]]) {
        t.set(x, 0, 2, slab, { "minecraft:vertical_half": half });
        await put(t, player, "minecraft:torch", [x, 0, 2], Direction.Up, "south");
        t.log(`a torch on a ${half} slab:`, t.block(x, 1, 2).typeId, "expected", holds);
    }
}, { ticks: 1800 });

// ---- together with the other things of this add-on

// Every kind with the states that the one of the game and ours have. All of them look north.
const TOP = { "minecraft:vertical_half": "top" }, NORTH = { "minecraft:cardinal_direction": "north" };
const TWINS = {
    planks: [{}, {}], log: [{}, {}], leaves: [{}, {}], fence: [{}, {}], pressure_plate: [{}, {}],
    "bottom slab": [{}, {}], "top slab": [TOP, TOP], "double slab": [{}, { [`${Q}double`]: true }],
    "bottom stairs": [{ weirdo_direction: STAIRS.north }, NORTH], "top stairs": [{ weirdo_direction: STAIRS.north, upside_down_bit: true }, { ...NORTH, ...TOP }],
    "closed fence_gate": [NORTH, NORTH], "open fence_gate": [{ ...NORTH, open_bit: true }, { ...NORTH, [`${Q}open`]: true }],
    "bottom trapdoor": [{ direction: TRAPDOOR.north }, NORTH], "top trapdoor": [{ direction: TRAPDOOR.north, upside_down_bit: true }, { ...NORTH, ...TOP }],
    "open trapdoor": [{ direction: TRAPDOOR.north, open_bit: true, upside_down_bit: true }, { ...NORTH, ...TOP, [`${Q}open`]: true }],
};
// These stand on something
const STANDING = {
    button: [{ facing_direction: 1 }, { "minecraft:block_face": "up" }], sapling: [{}, {}],
    "closed door": [{ "minecraft:cardinal_direction": "east" }, NORTH], "open door": [{ "minecraft:cardinal_direction": "east", open_bit: true }, { ...NORTH, [`${Q}open`]: true }],
};
/** Puts the block of the game or ours somewhere. */
function setTwin(t, x, y, z, kind, ours) {
    const name = kind.split(" ").pop(), states = { ...TWINS, ...STANDING }[kind][ours ? 1 : 0];
    const theirs = name === "leaves" ? "minecraft:red_poplar_leaves" : kind === "double slab" ? `${POPLAR}double_slab` : POPLAR + name;
    t.set(x, y, z, ours ? COFFEE + name : theirs, states);
    if (name === "door") t.set(x, y + 1, z, ours ? COFFEE + name : theirs, { ...states, ...(ours ? { "minecraft:multi_block_part": 1 } : { upper_block_bit: true }) });
}

test("gunpowder and copper wire lie on coffee wood as on other wood", async (t) => {
    const wrong = [], lies = {};
    for (const thing of ["gunpowder_fuse", "copper_wire"]) {
        for (const kind of Object.keys(TWINS)) {
            for (const x of [0, 4]) {
                t.set(x, 0, 0, "minecraft:stone");
                t.set(x, 1, 0, Q + thing);
            }
            await t.wait(3);
            for (const x of [0, 4]) setTwin(t, x, 0, 0, kind, x > 0);
            await t.wait(8);
            const [theirs, ours] = [0, 4].map((x) => t.block(x, 1, 0).typeId === Q + thing);
            lies[`${thing} ${kind}`] = `${theirs}/${ours}`;
            if (theirs !== ours) wrong.push(`${thing} on ${kind}: ${ours} instead of ${theirs}`);
            t.fill(0, 0, 0, 4, 1, 0, "minecraft:air");
            sweep(t);
        }
    }
    t.log(lies);
    for (const thing of ["gunpowder_fuse", "copper_wire"]) t.equal(`${lies[`${thing} planks`]} ${lies[`${thing} bottom slab`]}`, "true/true false/false", thing);
    t.equal(wrong.join("; "), "", "what lies there");
}, { ticks: 900 });

test("chests open below coffee wood as below other wood", async (t) => {
    const kinds = [...Object.keys(TWINS), "button"], opens = {}, wrong = [];
    for (let i = 0; i < kinds.length; i += 4) {
        const tries = kinds.slice(i, i + 4).flatMap((kind, k) => [false, true].map((ours) => ({ kind, ours, x: k * 10 - 20 + (ours ? 5 : 0) })));
        const powers = await Promise.all(tries.map(async ({ kind, ours, x }) => {
            // This kind gives power while somebody looks into it
            t.set(x, 0, 1, "minecraft:trapped_chest", NORTH);
            t.set(x, 1, 2, "minecraft:stone");
            if (kind === "button") t.set(x, 1, 1, `${ours ? COFFEE : POPLAR}button`, ours ? { "minecraft:block_face": "north" } : { facing_direction: 2 });
            else setTwin(t, x, 1, 1, kind, ours);
            const player = t.player(x, 0, -1);
            await t.wait(10);
            player.lookAtBlock(t.at(x, 0, 1));
            await t.wait(6);
            player.interactWithBlock(t.at(x, 0, 1), Direction.North);
            let most = 0;
            for (let k = 0; k < 8; k++) {
                await t.wait(1);
                most = Math.max(most, t.block(x, 0, 1).getRedstonePower() ?? 0);
            }
            player.stopInteracting();
            player.disconnect();
            return most;
        }));
        tries.forEach(({ kind, ours }, k) => {
            if (!ours) return;
            opens[kind] = `${powers[k - 1] > 0}/${powers[k] > 0}`;
            if (powers[k - 1] > 0 !== powers[k] > 0) wrong.push(`${kind}: ${powers[k] > 0} instead of ${powers[k - 1] > 0}`);
        });
        await t.wait(5);
        t.fill(-20, 0, 1, 15, 1, 2, "minecraft:air");
    }
    t.log("a chest below it opens:", opens);
    t.equal(`${opens.planks} ${opens["top slab"]}`, "false/false true/true", "chests below planks and below a slab");
    t.equal(wrong.join("; "), "", "chests");
}, { ticks: 900 });

test("fences, panes, bars and walls hold on to coffee wood as to other wood", async (t) => {
    const types = ["oak_fence", "nether_brick_fence", "glass_pane", "iron_bars", "cobblestone_wall"], wrong = [], result = {};
    for (const kind of Object.keys({ ...TWINS, ...STANDING })) {
        types.forEach((type, i) => {
            for (const ours of [false, true]) {
                const x = i * 8 - 18 + (ours ? 4 : 0);
                setTwin(t, x, 0, 0, kind, ours);
                for (const [dx, dz] of Object.values(WAYS)) t.set(x + dx, 0, dz, M + type);
            }
        });
        await t.wait(4);
        types.forEach((type, i) => {
            const [theirs, ours] = [0, 4].map((more) => Object.entries(WAYS).filter(([way, [dx, dz]]) => {
                const states = t.block(i * 8 - 18 + more + dx, 0, dz).permutation.getAllStates();
                return ![undefined, false, "none"].includes(states[`minecraft:connection_${BACK[way]}`] ?? states[`wall_connection_type_${BACK[way]}`]);
            }).map(([way]) => way).join() || "nothing");
            (result[kind] ??= []).push(theirs);
            // An add-on can't keep panes and bars away from a gate without fences and walls
            if (theirs !== ours && !(kind.endsWith("gate") && /pane|bars/.test(type))) wrong.push(`${type} at ${kind}: ${ours} instead of ${theirs}`);
        });
        t.fill(-20, 0, -1, 20, 1, 1, "minecraft:air");
        await t.wait(1);
    }
    t.log("what", types, "hold on to:", result);
    for (const line of wrong) t.log(line);
    t.equal(`${result.planks[2]} ${result["bottom slab"][2]}`, "north,east,south,west nothing", "panes beside planks and beside a slab");
    t.equal(wrong.length, 0, "connections that differ");
});

test("gas gets past coffee wood as past other wood", async (t) => {
    const wrong = [], result = {}, rooms = [-9, 9];
    for (const x of rooms) t.fill(x - 3, 0, -3, x + 3, 4, 3, "minecraft:stone_bricks");
    for (const kind of Object.keys(TWINS)) {
        for (const x of rooms) {
            t.fill(x - 2, 0, -2, x + 2, 3, 2, "minecraft:air");
            setTwin(t, x, 1, 3, kind, x > 0);
            t.dimension.spawnEntity(/** @type {any} */ (`${Q}nausea_bomb`), t.at(x + 0.5, 2, 0.5)).getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
        }
        await t.wait(40);
        const clouds = t.entities(`${Q}gas_cloud`), cells = rooms.map((x) => clouds.filter((cloud) => Math.sign(t.relative(cloud.location).x) === Math.sign(x)).map((cloud) => JSON.parse(cloud.nameTag).cells > 100).join());
        result[kind] = cells.join("/");
        if (cells[0] !== cells[1]) wrong.push(`${kind}: ${cells[1]} instead of ${cells[0]}`);
        for (const cloud of clouds) cloud.remove();
        await t.wait(2);
    }
    t.log(result);
    t.equal(`${result.planks} ${result.fence}`, "false/false true/true", "gas through planks and past a fence");
    t.equal(wrong.join("; "), "", "gas");
}, { ticks: 1200 });

test("dynamite breaks as much coffee wood as other wood", async (t) => {
    const broken = {}, wrong = [];
    for (const kind of ["planks", "log", "bottom slab", "fence"]) {
        const sums = [0, 0];
        for (let round = 0; round < 8; round++) {
            for (const [i, x] of [-10, 10].entries()) {
                t.fill(x - 4, 0, -4, x + 4, 3, 4, "minecraft:air");
                t.fill(x - 4, -2, -4, x + 4, -1, 4, "minecraft:obsidian");
                for (let dx = -3; dx <= 3; dx++) for (let dz = -3; dz <= 3; dz++) setTwin(t, x + dx, 0, dz, kind, i > 0);
            }
            await t.wait(3);
            const types = [-10, 10].map((x) => t.block(x, 0, 0).typeId);
            for (const x of [-10, 10]) t.dimension.spawnEntity(/** @type {any} */ (`${Q}dynamite`), t.at(x + 0.5, 3, 0.5)).getComponent("minecraft:projectile").shoot({ x: 0, y: -1, z: 0 });
            await t.until(() => t.entities(`${Q}dynamite`).length === 0, 40, "landing");
            await t.wait(3);
            [-10, 10].forEach((x, i) => { sums[i] += 49 - t.count(x - 3, 0, -3, x + 3, 0, 3, types[i]); });
            sweep(t);
        }
        broken[kind] = sums.join("/");
        if (!sums[0] || Math.abs(sums[1] / sums[0] - 1) > 0.4) wrong.push(`${kind}: ${sums[1]} instead of ${sums[0]}`);
    }
    t.log(broken);
    t.equal(wrong.join("; "), "", "broken blocks");
}, { ticks: 1500 });

// ---- fences

test("fences have the shape of their twins", async (t) => {
    // Without anybody there, the endermites would be gone at once
    t.player(0, 0, 14, { mode: GameMode.Creative });
    const wrong = [];
    for (let shape = 0; shape < 16; shape++) {
        t.fill(-1, 0, -1, 7, 0, 1, "minecraft:air");
        for (const [x, wood] of [[0, POPLAR], [6, COFFEE]]) {
            t.set(Number(x), 0, 0, `${wood}fence`);
            Object.values(WAYS).forEach(([dx, dz], i) => shape >> i & 1 && t.set(Number(x) + dx, 0, dz, `${wood}fence`));
        }
        await t.wait(3);
        const shapes = { tap: [0, 6].map((x) => scan(t, x, 0, 0, true)), collision: await bothSolid(t, 0, 6) };
        for (const [kind, [vanilla, mine]] of Object.entries(shapes)) if (vanilla !== mine) wrong.push(`${Object.keys(WAYS).filter((_, i) => shape >> i & 1)} ${kind}: ${vanilla}   ${mine}`);
    }
    t.log(wrong);
    t.equal(wrong.length, 0, "shapes that differ");
}, { ticks: 900 });

test("fences hold together and keep animals in", async (t) => {
    const fence = `${COFFEE}fence`;
    const around = { north: [fence], east: ["minecraft:oak_fence"], south: ["minecraft:stone"], west: [`${COFFEE}fence_gate`, { "minecraft:cardinal_direction": "north" }] };
    t.set(0, 0, 0, fence);
    for (const [way, [type, states]] of Object.entries(around)) t.set(WAYS[way][0], 0, WAYS[way][1], type, states);
    await t.wait(4);
    const arms = (x, z) => Object.keys(WAYS).filter((way) => state(t.block(x, 0, z), `minecraft:connection_${way}`)).join();
    t.equal(arms(0, 0), "north,east,south,west", "what a fence holds on to");
    t.equal(`${arms(0, -1)} ${arms(1, 0)}`, "south west", "what holds on to the fence");
    t.set(-1, 0, 0, `${COFFEE}fence_gate`, { "minecraft:cardinal_direction": "west" });
    t.set(0, 0, 1, "minecraft:glass_pane");
    t.set(1, 0, 0, "minecraft:cobblestone_wall");
    t.set(0, 0, -1, "minecraft:poplar_fence_gate", { "minecraft:cardinal_direction": "east" });
    await t.wait(4);
    t.log("beside a gate from its side, a pane, a wall and a gate of the game:", arms(0, 0), "wall", t.block(1, 0, 0).permutation.getAllStates());
    t.equal(arms(0, 0), "north", "what a fence holds on to now");
    // a pen with a gate to the north
    t.fill(8, 0, -2, 12, 0, 2, fence);
    t.fill(9, 0, -1, 11, 0, 1, "minecraft:air");
    t.set(10, 0, -2, `${COFFEE}fence_gate`, { "minecraft:cardinal_direction": "north" });
    const cows = [0, 1, 2].map(() => t.spawn("minecraft:cow", 10, 0, 0));
    const player = t.player(10, 0, -6);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:wheat", 3), 0, true);
    const inside = () => cows.filter((cow) => { const { x, z } = t.relative(cow.location); return x > 8 && x < 13 && z > -2 && z < 3; }).length;
    await t.wait(250);
    t.equal(inside(), 3, "cows in the pen");
    // somebody who wants to jump over it
    const jumper = t.player(10, 0, 5);
    await t.wait(10);
    for (let i = 0; i < 12; i++) {
        jumper.move(0, 1, 1);
        jumper.jump();
        await t.wait(6);
    }
    for (let i = 0; i < 12; i++) {
        jumper.move(0, -1, 1);
        jumper.jump();
        await t.wait(6);
    }
    jumper.stopMoving();
    t.log("the jumper is at", t.relative(jumper.location));
    t.ok(t.relative(jumper.location).z > 2.5, `somebody jumped over the fence: ${JSON.stringify(t.relative(jumper.location))}`);
    await touch(t, player, 10, 0, -2, Direction.North);
    t.equal(state(t.block(10, 0, -2), "open"), true, "the gate is open");
    await t.until(() => inside() < 3, 900, "a cow walks out through the open gate");
}, { ticks: 2100 });

test("gates open away from whoever opens them, and by redstone", async (t) => {
    const gate = `${COFFEE}fence_gate`, player = t.player(0, 0, 0);
    await t.wait(10);
    for (const way of Object.keys(WAYS)) {
        const [dx, dz] = WAYS[way];
        t.set(dx * 2, 0, dz * 2, gate, { "minecraft:cardinal_direction": BACK[way] });
        await put(t, player, "minecraft:stick", [dx * 2, 0, dz * 2], Direction.Up, way);
        t.equal(`${state(t.block(dx * 2, 0, dz * 2), "open")} ${state(t.block(dx * 2, 0, dz * 2), "minecraft:cardinal_direction")}`, `true ${way}`, `opened by somebody who looks ${way}`);
        await put(t, player, "minecraft:stick", [dx * 2, 0, dz * 2], Direction.Up, way);
        t.equal(state(t.block(dx * 2, 0, dz * 2), "open"), false, "closed again");
    }
    t.set(8, 0, 0, gate, { "minecraft:cardinal_direction": "north" });
    t.set(8, 0, 1, "minecraft:redstone_block");
    await t.wait(6);
    t.equal(state(t.block(8, 0, 0), "open"), true, "open beside a block of redstone");
    t.set(8, 0, 1, "minecraft:air");
    await t.wait(6);
    t.equal(state(t.block(8, 0, 0), "open"), false, "closed without it");
    t.set(7, 0, 0, "minecraft:cobblestone_wall");
    await t.wait(4);
    t.equal(state(t.block(8, 0, 0), "in_wall"), true, "lower beside a wall");
    t.set(7, 0, 0, "minecraft:air");
    await t.wait(4);
    t.equal(state(t.block(8, 0, 0), "in_wall"), false, "as high as before");
}, { ticks: 900 });

// ---- doors

test("doors open and never leave half of them behind", async (t) => {
    const door = `${COFFEE}door`, player = t.player(0, 0, 0);
    await t.wait(10);
    const look = (x, z, y = 0) => [0, 1].map((dy) => { const block = t.block(x, y + dy, z); return block.typeId === door ? `${state(block, "minecraft:multi_block_part")} ${state(block, "minecraft:cardinal_direction")} ${state(block, "hinge")} ${state(block, "open")}` : block.typeId.slice(10); }).join(", ");
    for (const way of Object.keys(WAYS)) {
        const [dx, dz] = WAYS[way];
        await put(t, player, door, [dx * 2, -1, dz * 2], Direction.Up, way, 1);
        t.equal(look(dx * 2, dz * 2), `0 ${way} left false, 1 ${way} left false`, `a door for somebody who looks ${way}`);
        await touch(t, player, dx * 2, 1, dz * 2, Direction.Up);
        t.equal(look(dx * 2, dz * 2), `0 ${way} left true, 1 ${way} left true`, "open");
        await touch(t, player, dx * 2, 0, dz * 2, Direction.Up);
        t.equal(look(dx * 2, dz * 2), `0 ${way} left false, 1 ${way} left false`, "closed");
        t.block(dx * 2, dz > 0 ? 0 : 1, dz * 2).setType("minecraft:air");
        await t.wait(3);
        t.equal(look(dx * 2, dz * 2), "air, air", "one half is gone");
    }
    // two of them make a double door
    await put(t, player, door, [0, -1, 2], Direction.Up, "south", 1);
    await put(t, player, door, [-1, -1, 2], Direction.Up, "south", 1);
    t.log("double door", look(0, 2), "|", look(-1, 2));
    t.equal(`${state(t.block(0, 0, 2), "hinge")} ${state(t.block(-1, 0, 2), "hinge")}`, "left right", "the hinges of a double door");
    sweep(t);
    // however it goes, one door is left
    const ways = {
        "the lower half mined": async (x) => mine(t, player, x, 0, 2), "the upper half mined": async (x) => mine(t, player, x, 1, 2),
        "the ground gone": async (x) => { t.set(x, -1, 2, "minecraft:air"); }, explosion: async (x) => { t.dimension.createExplosion(t.at(x + 0.5, 1.5, 3.5), 2, { breaksBlocks: true }); },
    };
    const found = {};
    for (const [name, way] of Object.entries(ways)) {
        container(player).clearAll();
        t.fill(-2, -1, 2, 2, -1, 2, "minecraft:stone");
        t.fill(-2, 0, 2, 2, 1, 2, "minecraft:air");
        t.set(0, 0, 2, "minecraft:air");
        sweep(t);
        await put(t, player, door, [0, -1, 2], Direction.Up, "south", 1);
        container(player).clearAll();
        t.equal(look(0, 2), "0 south left false, 1 south left false", "a new door");
        await way(0);
        await t.wait(5);
        found[name] = `${look(0, 2)}, ${t.dropped(door) + t.carried(player, door)} doors`;
    }
    t.log(found);
    for (const [name, what] of Object.entries(found)) t.ok(what === "air, air, 1 doors" || (name === "explosion" && /^air, air, [01] doors$/.test(what)), `${name}: ${what}`);
    // no ground, no room
    t.fill(-2, -1, 2, 2, -1, 2, "minecraft:stone");
    t.fill(-2, 0, 2, 2, 1, 2, "minecraft:air");
    t.set(0, 0, 2, `${COFFEE}slab`);
    await put(t, player, door, [0, 0, 2], Direction.Up, "south", 1);
    t.equal(look(0, 2, 1), "air, air", "a door on a slab");
    t.set(0, 0, 2, "minecraft:air");
    t.set(0, 1, 2, "minecraft:stone");
    await put(t, player, door, [0, -1, 2], Direction.Up, "south", 1);
    t.equal(look(0, 2), "air, stone", "a door without room");
}, { ticks: 2500 });

test("doors and trapdoors follow redstone and hands", async (t) => {
    const door = `${COFFEE}door`, trapdoor = `${COFFEE}trapdoor`, player = t.player(0, 0, 0);
    await t.wait(10);
    await put(t, player, door, [0, -1, 2], Direction.Up, "south", 1);
    await put(t, player, trapdoor, [3, -1, 2], Direction.Up, "south", 1);
    const open = () => [[0, 0, 2], [0, 1, 2], [3, 0, 2]].map((at) => state(t.block(...at), "open")).join();
    for (const [what, spots] of Object.entries({ below: [[1, 0, 2], [4, 0, 2]], above: [[1, 1, 2], [3, 1, 2]] })) {
        for (const spot of spots) t.set(...spot, "minecraft:redstone_block");
        await t.wait(6);
        t.equal(open(), "true,true,true", `redstone ${what}`);
        for (const spot of spots) t.set(...spot, "minecraft:air");
        await t.wait(6);
        t.equal(open(), "false,false,false", `no more redstone ${what}`);
    }
    t.set(1, 0, 2, "minecraft:redstone_wire");
    t.set(2, 0, 2, "minecraft:lever", { lever_direction: "up_north_south" });
    await t.wait(4);
    // Every now and then a simulated player does nothing
    const pull = async (on) => {
        for (let i = 0; i < 4 && t.block(2, 0, 2).permutation.getState("open_bit") !== on; i++) await touch(t, player, 2, 0, 2);
        t.equal(t.block(2, 0, 2).permutation.getState("open_bit"), on, "the lever");
        await t.wait(6);
    };
    await pull(true);
    t.equal(open(), "true,true,true", "with a lever and dust");
    await touch(t, player, 0, 1, 2);
    t.equal(state(t.block(0, 0, 2), "open"), false, "closed by hand while there is a signal");
    await pull(false);
    t.equal(open(), "false,false,false", "the lever is off");
    await touch(t, player, 3, 0, 2);
    t.equal(state(t.block(3, 0, 2), "open"), true, "a trapdoor by hand");
    // Something that is used goes first, but not for somebody who sneaks. Simulated players use it even then, also the one of the game, so only real ones can show that
    t.fill(0, 0, 2, 1, 1, 2, "minecraft:air");
    t.set(3, 0, 2, trapdoor, { "minecraft:vertical_half": "top" });
    t.set(-3, 0, 2, `${POPLAR}trapdoor`, { upside_down_bit: true });
    for (const sneaks of [false, true]) {
        const became = [];
        for (const x of [-3, 3]) {
            player.teleport(t.at(x + 0.5, 0, 0.5));
            player.isSneaking = sneaks;
            await t.wait(4);
            await put(t, player, "minecraft:dirt", [x, 0, 2], Direction.Up, "south", 1);
            player.isSneaking = false;
            became.push(`${t.block(x, 1, 2).typeId} ${x < 0 ? t.block(x, 0, 2).permutation.getState("open_bit") : state(t.block(x, 0, 2), "open")}`);
            t.set(x, 1, 2, "minecraft:air");
        }
        t.log(sneaks ? "sneaking" : "standing", "with dirt at a trapdoor:", became.join(" / "));
        t.equal(became[1], became[0], "dirt at a trapdoor");
    }
}, { ticks: 900 });

/** Gives a signal to doors, trapdoors and gates of the game and to ours in the same ways, and takes it away again. Each of them stands on a stone. @param {any} t @param {Record<string, any[][]>} cases what is around it, and last what gives the power and comes later */
async function compareSignals(t, cases) {
    const kinds = ["bottom trapdoor", "closed fence_gate", "closed door"], tries = kinds.flatMap((kind) => Object.entries(cases).map(([what, blocks]) => ({ kind, what, blocks }))), result = {}, wrong = [];
    const places = tries.map((_, i) => [(i % 9) * 8 - 36, Math.floor(i / 9) * 5 - 38]), nameOf = (type) => (type.includes(":") ? type : M + type);
    t.fill(-38, 0, -39, 33, 1, 39, "minecraft:stone");
    tries.forEach(({ kind, blocks }, i) => [0, 4].forEach((more) => {
        const [x, z] = places[i];
        setTwin(t, x + more, 2, z, kind, more > 0);
        for (const [dx, dy, dz, type, states] of blocks.slice(0, -1)) t.set(x + more + dx, 2 + dy, z + dz, nameOf(type), states);
    }));
    await t.wait(20);
    tries.forEach(({ blocks }, i) => [0, 4].forEach((more) => {
        const [dx, dy, dz, type, states] = blocks[blocks.length - 1];
        t.set(places[i][0] + more + dx, 2 + dy, places[i][1] + dz, nameOf(type), states);
    }));
    const isOpen = ([x, z], ours) => (ours ? state(t.block(x + 4, 2, z), "open") : t.block(x, 2, z).permutation.getState("open_bit"));
    // Long enough for something that is asked again and again in vain
    await t.wait(160);
    tries.forEach(({ kind, what }, i) => {
        const [theirs, ours] = [false, true].map((ours) => isOpen(places[i], ours));
        (result[what] ??= []).push(theirs);
        if (theirs !== ours) wrong.push(`${kind} beside ${what}: ${ours} instead of ${theirs}`);
    });
    tries.forEach(({ blocks }, i) => [0, 4].forEach((more) => {
        const [dx, dy, dz] = blocks[blocks.length - 1];
        t.set(places[i][0] + more + dx, 2 + dy, places[i][1] + dz, "minecraft:air");
    }));
    await t.wait(40);
    tries.forEach(({ kind, what }, i) => { if (isOpen(places[i], false) || isOpen(places[i], true)) wrong.push(`${kind} without ${what}: ${isOpen(places[i], true)}, and that of the game ${isOpen(places[i], false)}`); });
    t.log("open:", result);
    for (const line of wrong) t.log(line);
    t.equal(wrong.length, 0, "what opens without a signal or stays closed");
}

test("the same things open doors, trapdoors and gates as those of the game", async (t) => {
    const source = "redstone_block", lever = ["lever", { lever_direction: "south", open_bit: true }], top = { torch_facing_direction: "top" };
    const cases = {
        "a block of redstone": [[0, 0, 1, source]], "a block of redstone behind a stone": [[0, 0, 1, "stone"], [0, 0, 2, source]], "a lever": [[0, 0, 1, "lever", { lever_direction: "up_north_south", open_bit: true }]],
        "a lever behind a stone": [[0, 0, 1, "stone"], [0, 0, 2, ...lever]], "a lever behind a glass": [[0, 0, 1, "glass"], [0, 0, 2, ...lever]], "a lever behind a slab": [[0, 0, 1, "oak_slab"], [0, 0, 2, ...lever]],
        "a torch": [[0, 0, 1, "redstone_torch", top]], "a torch below the stone under it": [[0, -2, 0, "redstone_torch", top]],
        "dust that runs into it": [[0, 0, 1, "redstone_wire"], [0, 0, 2, source]], "dust that runs past it": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "redstone_wire"], [1, 0, 1, source]], "dust on a stone": [[0, 0, 1, "stone"], [0, 1, 1, "redstone_wire"], [0, 1, 2, source]],
        "a repeater": [[0, 0, 1, "unpowered_repeater", { "minecraft:cardinal_direction": "south" }], [0, 0, 2, source]], "a repeater that looks past it": [[0, 0, 1, "unpowered_repeater", { "minecraft:cardinal_direction": "east" }], [1, 0, 1, source]],
        "a repeater behind a stone": [[0, 0, 1, "stone"], [0, 0, 2, "unpowered_repeater", { "minecraft:cardinal_direction": "south" }], [0, 0, 3, source]], "a comparator": [[0, 0, 1, "unpowered_comparator", { "minecraft:cardinal_direction": "south" }], [0, 0, 2, source]],
        "a lamp": [[0, 0, 1, "redstone_lamp"], [0, 0, 2, source]], "a bulb": [[0, 0, 1, "copper_bulb"], [0, 0, 2, source]], "a trapdoor": [[0, 0, 1, "iron_trapdoor"], [0, 0, 2, source]], "a rail": [[0, 0, 1, "golden_rail"], [0, 0, 2, source]],
        "a piston": [[0, 0, 1, "piston", { facing_direction: 1 }], [0, 0, 2, source]], "a dispenser": [[0, 0, 1, "dispenser"], [0, 0, 2, source]], "a daylight detector": [[0, 0, 1, "daylight_detector"]],
        "a lever on a lamp": [[0, 0, 1, "redstone_lamp"], [0, 0, 2, ...lever]], "a lever on a bulb": [[0, 0, 1, "copper_bulb"], [0, 0, 2, ...lever]], "a lever on a dispenser": [[0, 0, 1, "dispenser"], [0, 0, 2, ...lever]], "a lever on a piston": [[0, 0, 1, "piston", { facing_direction: 1 }], [0, 0, 2, ...lever]],
        "dust that ends beside it": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "redstone_wire"], [-2, 0, 1, source]], "dust that comes around a corner": [[0, 0, 1, "redstone_wire"], [0, 0, 2, "redstone_wire"], [-1, 0, 2, "redstone_wire"], [-2, 0, 2, source]],
        "dust that turns away": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "redstone_wire"], [0, 0, 2, source]], "dust beside a lever": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "lever", { lever_direction: "up_north_south", open_bit: true }]],
        "dust behind a repeater": [[0, 0, 1, "redstone_wire"], [0, 0, 2, "unpowered_repeater", { "minecraft:cardinal_direction": "south" }], [0, 0, 3, source]], "dust beside a repeater": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "unpowered_repeater", { "minecraft:cardinal_direction": "east" }], [0, 0, 2, source]],
        "dust between stones": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "stone"], [1, 0, 1, "glass"], [0, 0, 2, source]], "dust between a piston and a lamp": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "piston", { facing_direction: 1 }], [1, 0, 1, "redstone_lamp"], [0, 0, 2, source]],
        "dust that also climbs": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "stone"], [-1, 1, 1, "redstone_wire"], [0, 0, 2, source]], "dust that also goes down": [[0, 0, 1, "redstone_wire"], [-1, -1, 1, "redstone_wire"], [0, 0, 2, source]],
        "dust that a repeater at its side leads to": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "unpowered_repeater", { "minecraft:cardinal_direction": "west" }], [-2, 0, 1, source]], "dust beside a repeater that looks past it": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "unpowered_repeater", { "minecraft:cardinal_direction": "south" }], [0, 0, 2, source]],
        "dust that can't climb": [[0, 0, 1, "redstone_wire"], [0, 1, 1, "stone"], [-1, 0, 1, "stone"], [-1, 1, 1, "redstone_wire"], [0, 0, 2, source]], "dust that can't go down": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "stone"], [-1, -1, 1, "redstone_wire"], [0, 0, 2, source]],
        "a comparator behind dust": [[0, 0, 1, "redstone_wire"], [0, 0, 2, "unpowered_comparator", { "minecraft:cardinal_direction": "south" }], [0, 0, 3, source]],
        "dust that climbs": [[0, 0, 1, "redstone_wire"], [-1, 0, 1, "stone"], [-1, 1, 1, "redstone_wire"], [-2, 1, 1, source]], "a button of coffee wood": [[0, 0, 1, `${COFFEE}button`, { "minecraft:block_face": "up", [`${Q}pressed`]: true }]],
    };
    await compareSignals(t, cases);
}, { ticks: 400 });

test("signals come through the same things as in the game", async (t) => {
    const types = ["dropper", "hopper", "noteblock", "crafter", "command_block", "structure_block", "oak_shelf", "iron_trapdoor", "sticky_piston", "waxed_copper_bulb", "lit_redstone_lamp", "target", "barrel", "slime"];
    await compareSignals(t, Object.fromEntries(types.map((type) => [`a repeater behind ${type}`, [[0, 0, 1, type], [0, 0, 2, "unpowered_repeater", { "minecraft:cardinal_direction": "south" }], [0, 0, 3, "redstone_block"]]])));
}, { ticks: 400 });

test("no quick signal is missed", async (t) => {
    // The same redstone beside something of the game and something of ours. Each way to give a signal has a row of its own
    const wrong = [], kinds = ["trapdoor", "fence_gate", "door"], ways = ["a block of redstone", "a lever behind a stone", "a repeater behind a stone"];
    const places = ways.flatMap((way, row) => kinds.flatMap((kind, i) => [[0, POPLAR], [4, COFFEE]].map(([dx, wood]) => ({ way, kind, wood, x: i * 9 - 9 + dx, z: row * 8 - 8 }))));
    const give = (on) => { for (const { way, x, z } of places) {
        if (way === ways[1]) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else t.set(x, 0, z + (way === ways[0] ? 1 : 3), on ? "minecraft:redstone_block" : "minecraft:air");
    } };
    for (const { way, kind, wood, x, z } of places) {
        t.set(x, 0, z, wood + kind);
        if (kind === "door") t.set(x, 1, z, wood + kind, wood === COFFEE ? { "minecraft:multi_block_part": 1 } : { upper_block_bit: true });
        if (way !== ways[0]) t.set(x, 0, z + 1, "minecraft:stone");
        if (way === ways[2]) t.set(x, 0, z + 2, "minecraft:unpowered_repeater", { "minecraft:cardinal_direction": "south" });
    }
    const isOpen = ({ wood, x, z }) => (wood === COFFEE ? state(t.block(x, 0, z), "open") : t.block(x, 0, z).permutation.getState("open_bit"));
    give(false);
    await t.wait(4);
    for (let round = 0; round < 60; round++) {
        const pulses = 1 + round % 3, length = 2 + round % 5, seen = places.map(() => 0), was = places.map(() => false);
        for (let i = 0; i < pulses * 2; i++) {
            give(i % 2 === 0);
            // A repeater holds a signal for a while
            for (let tick = 0; tick < length + (i % 2) * 4; tick++) {
                await t.wait(1);
                places.forEach((place, j) => {
                    const open = isOpen(place);
                    if (open && !was[j]) seen[j]++;
                    was[j] = open;
                });
            }
        }
        await t.wait(10);
        places.forEach((place, j) => { if (seen[j] !== pulses || isOpen(place)) wrong.push(`${place.wood}${place.kind} beside ${place.way}: opened ${seen[j]} times at ${pulses} signals of ${length}, and is ${isOpen(place) ? "open" : "closed"}`); });
        // And whether it stays open
        give(true);
        await t.wait(10);
        for (const place of places) if (!isOpen(place)) wrong.push(`${place.wood}${place.kind} beside ${place.way}: closed after ${pulses} signals of ${length}`);
        give(false);
        await t.wait(10);
    }
    for (const line of wrong.slice(0, 30)) t.log(line);
    t.equal(wrong.filter((line) => line.startsWith(COFFEE)).length, 0, "signals missed");
}, { ticks: 6000 });

test("doors, trapdoors and gates hear redstone while land with redstone on it is unloaded", async (t) => {
    // If that happens just when a block changes, the game never tells this block about redstone again. So they have to look for themselves, which takes them a moment
    const all = [], kinds = ["trapdoor", "fence_gate", "door"], way = (i) => Math.floor(i / 3) % 3;
    for (let x = -30; x <= 30; x += 4) for (let z = -30; z <= 30; z += 5) all.push([x, z]);
    all.forEach(([x, z], i) => {
        setTwin(t, x, 0, z, kinds[i % 3] === "trapdoor" ? "bottom trapdoor" : `closed ${kinds[i % 3]}`, true);
        // The signal comes right from a block of redstone, through a stone or through dust
        if (way(i) === 1) t.set(x, 0, z + 1, "minecraft:stone");
        if (way(i) === 2) t.set(x, 0, z + 1, "minecraft:redstone_wire");
    });
    // Whether what gives power is heard
    const lamps = [-32, -24, -16, -8, 0, 8, 16, 24].map((x) => [x, 33]);
    for (const [x, z] of lamps) t.set(x, 0, z + 1, "minecraft:redstone_lamp");
    await t.wait(5);
    let over = false, unloaded = 0;
    const unload = async () => {
        for (let n = 0; !over; n++) {
            const x = 60000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 wood${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            for (let dx = -16; dx <= 16; dx += 4) {
                for (let dz = -16; dz <= 16 && t.dimension.isChunkLoaded(at(dx, dz)); dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                }
            }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove wood${n}`);
            unloaded++;
            // If land were unloaded all the time, now and then none of their tries would get through
            await t.wait(15 + n % 20);
        }
    };
    const unloading = unload();
    const hasPower = (x, z) => (t.block(x, 0, z).getRedstonePower() ?? 0) > 0;
    let missed = 0, longest = 0, lost = 0;
    try {
        for (let round = 0; round < 60; round++) {
            for (const on of [true, false]) {
                all.forEach(([x, z], i) => {
                    if (way(i) === 1) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
                    else t.set(x, 0, way(i) === 2 ? z + 2 : z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
                });
                for (const [x, z] of lamps) t.set(x, 0, z, `${COFFEE}button`, { "minecraft:block_face": "up", [`${Q}pressed`]: on });
                // Sometimes the game also forgets its own dust, and then there is nothing to hear
                const late = () => all.filter(([x, z]) => state(t.block(x, 0, z), "open") !== on && hasPower(x, z + 1) === on).length + lamps.filter(([x, z]) => (t.block(x, 0, z + 1).typeId === "minecraft:lit_redstone_lamp") !== on).length;
                const start = system.currentTick;
                await t.wait(8 + round % 5);
                while (late() && system.currentTick - start < 130) await t.wait(1);
                longest = Math.max(longest, system.currentTick - start);
                missed += late();
                lost += all.filter(([x, z]) => hasPower(x, z + 1) !== on).length;
            }
        }
    } finally {
        over = true;
        await unloading;
    }
    t.log("of", (all.length + lamps.length) * 120, "signals, while land was unloaded", unloaded, "times,", missed, "were missed. The longest took", longest, "ticks. Times that the game lost its own signal:", lost);
    t.equal(missed, 0, "signals missed");
    // Nothing else can be tested beside it, because the game forgets about everything that listens
}, { ticks: 6000, alone: true });

test("monsters find their way over and through coffee wood", async (t) => {
    /** What is in the way, and whether somebody gets past it. @type {Record<string, [boolean, (wood: string, x: number) => void]>} */
    const ways = {
        "a closed door": [false, (wood, x) => door(wood, x, false)], "an open door": [true, (wood, x) => door(wood, x, true)], "an open gate": [true, (wood, x) => t.set(x, 0, 5, `${wood}fence_gate`, { [wood === COFFEE ? `${Q}open` : "open_bit"]: true })],
        "a closed gate": [false, (wood, x) => t.set(x, 0, 5, `${wood}fence_gate`)], "a slab": [true, (wood, x) => t.set(x, 0, 5, `${wood}slab`)], stairs: [true, (wood, x) => t.set(x, 0, 5, `${wood}stairs`)], "a plate": [true, (wood, x) => t.set(x, 0, 5, `${wood}pressure_plate`)],
        "a closed trapdoor": [true, (wood, x) => t.set(x, -1, 5, `${wood}trapdoor`, wood === COFFEE ? { "minecraft:vertical_half": "top" } : { upside_down_bit: true })], "a sapling": [true, (wood, x) => t.set(x, 0, 5, `${wood}sapling`)],
    };
    const door = (wood, x, open) => [0, 1].forEach((y) => t.set(x, y, 5, `${wood}door`, wood === COFFEE ? { [`${Q}open`]: open, "minecraft:cardinal_direction": "south", "minecraft:multi_block_part": y } : { open_bit: open, "minecraft:cardinal_direction": "west", upper_block_bit: y === 1 }));
    const places = [-12, 12], players = places.map((x) => t.player(x, 0, 0)), result = {}, wrong = [];
    for (const [name, [passes, build]] of Object.entries(ways)) {
        for (const x of places) {
            t.fill(x - 1, 0, 2, x + 1, 2, 9, "minecraft:stone");
            t.fill(x, 0, 2, x, 2, 8, "minecraft:air");
            t.fill(x, -1, 5, x, -1, 5, "minecraft:stone");
        }
        build(POPLAR, places[0]);
        build(COFFEE, places[1]);
        // Now and then one of them stands around for long
        const took = [0, 0];
        for (let round = 0; round < (passes ? 3 : 1) && took.includes(0); round++) {
            const husks = places.map((x) => t.spawn("minecraft:husk", x, 0, 7)), start = system.currentTick;
            for (let i = 0; i < (passes ? 70 : 30) && took.includes(0); i++) {
                await t.wait(5);
                husks.forEach((husk, k) => { if (!took[k] && husk.isValid && t.relative(husk.location).z < 4) took[k] = system.currentTick - start; });
            }
            for (const husk of husks) if (husk.isValid) husk.remove();
            for (const player of players) player.addEffect("minecraft:instant_health", 1, { amplifier: 10 });
        }
        result[name] = took.join("/");
        if (!!took[1] !== passes) wrong.push(name);
    }
    t.log("ticks that a husk needs to get past:", result);
    t.equal(wrong.join(), "", "what husks do");
}, { ticks: 5000 });

// ---- buttons and plates

test("buttons", async (t) => {
    const button = `${COFFEE}button`, player = t.player(0, 0, 0);
    await t.wait(10);
    t.set(0, 1, 3, PLANKS);
    t.set(0, 1, 4, "minecraft:redstone_lamp");
    await put(t, player, button, [0, 1, 3], Direction.North, "south");
    t.equal(`${t.block(0, 1, 2).typeId} ${state(t.block(0, 1, 2), "minecraft:block_face")}`, `${button} north`, "a button on a wall");
    await touch(t, player, 0, 1, 2, Direction.North);
    const start = system.currentTick;
    t.equal(state(t.block(0, 1, 2), "pressed"), true, "pressed");
    await t.wait(4);
    t.equal(t.block(0, 1, 4).typeId, "minecraft:lit_redstone_lamp", "a lamp behind the planks");
    await t.until(() => !state(t.block(0, 1, 2), "pressed"), 60, "it comes out again");
    t.log("pressed for about", system.currentTick - start + 7);
    await t.wait(6);
    t.equal(t.block(0, 1, 4).typeId, "minecraft:redstone_lamp", "the lamp is off");
    // arrows
    const arrow = t.dimension.spawnEntity("minecraft:arrow", t.at(0.5, 1.5, -2));
    arrow.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: 2 });
    await t.until(() => state(t.block(0, 1, 2), "pressed"), 30, "an arrow presses it");
    await t.wait(70);
    t.equal(state(t.block(0, 1, 2), "pressed"), true, "still pressed by the arrow");
    for (const entity of t.entities("minecraft:arrow")) entity.remove();
    await t.until(() => !state(t.block(0, 1, 2), "pressed"), 60, "it comes out without the arrow");
    // on all sides, and it goes with what it is on
    t.set(4, 1, 0, "minecraft:stone");
    t.fill(5, 0, 0, 5, 2, 0, "minecraft:air");
    for (const [face, x, y, z] of [[Direction.Up, 4, 2, 0], [Direction.Down, 4, 0, 0], [Direction.South, 4, 1, 1], [Direction.East, 5, 1, 0], [Direction.West, 3, 1, 0], [Direction.North, 4, 1, -1]]) {
        await put(t, player, button, [4, 1, 0], face, "east");
        t.equal(`${t.block(x, y, z).typeId} ${state(t.block(x, y, z), "minecraft:block_face")}`, `${button} ${`${face}`.toLowerCase()}`, "a button on a stone");
    }
    sweep(t);
    t.set(4, 1, 0, "minecraft:air");
    await t.wait(5);
    t.equal(`${t.count(3, 0, -1, 5, 2, 1, button)} ${t.dropped(button)}`, "0 6", "buttons without the stone");
    t.set(-4, 0, 0, `${COFFEE}slab`);
    await put(t, player, button, [-4, 0, 0], Direction.Up, "west");
    t.equal(t.block(-4, 1, 0).typeId, "minecraft:air", "a button on a slab");
}, { ticks: 1200 });

test("pressure plates", async (t) => {
    const plate = `${COFFEE}pressure_plate`, player = t.player(0, 0, 0);
    await t.wait(10);
    await put(t, player, plate, [0, -1, 3], Direction.Up, "south", 1);
    t.equal(t.block(0, 0, 3).typeId, plate, "a plate on the ground");
    t.set(0, 0, 4, "minecraft:redstone_lamp");
    const lit = () => t.block(0, 0, 4).typeId === "minecraft:lit_redstone_lamp";
    await t.wait(10);
    t.ok(!lit() && !state(t.block(0, 0, 3), "pressed"), "nobody is on it");
    /** @type {[string, () => void, () => void][]} */
    const visitors = [
        ["a player", () => player.teleport(t.at(0.5, 0, 3.5)), () => player.teleport(t.at(0.5, 0, 0.5))],
        ["a player at the edge", () => player.teleport(t.at(0.5, 0, 2.9)), () => player.teleport(t.at(0.5, 0, 0.5))],
        ["an item", () => t.dimension.spawnItem(new ItemStack("minecraft:dirt"), t.at(0.5, 0.5, 3.5)).clearVelocity(), () => sweep(t)],
        ["a pig", () => t.spawn("minecraft:pig", 0, 0, 3), () => t.entities("minecraft:pig").forEach((pig) => pig.remove())],
    ];
    for (const [what, arrive, leave] of visitors) {
        arrive();
        let start = system.currentTick;
        await t.until(() => state(t.block(0, 0, 3), "pressed"), 40, `${what} presses it`);
        const down = system.currentTick - start;
        await t.wait(4);
        t.ok(lit(), `the lamp shines because of ${what}`);
        leave();
        start = system.currentTick;
        await t.until(() => !state(t.block(0, 0, 3), "pressed"), 40, `${what} is gone`);
        t.log(what, "down after", down, "up after", system.currentTick - start);
        await t.wait(6);
        t.ok(!lit(), "the lamp is off");
    }
    sweep(t);
    t.set(0, -1, 3, "minecraft:air");
    await t.wait(4);
    t.equal(`${t.block(0, 0, 3).typeId} ${t.dropped(plate)}`, "minecraft:air 1", "without ground");
    t.set(3, 0, 0, `${COFFEE}fence`);
    await put(t, player, plate, [3, 0, 0], Direction.Up, "east", 1);
    t.equal(t.block(3, 1, 0).typeId, plate, "a plate on a fence, as a table");
}, { ticks: 1200 });

test("the same things press a plate as one of the game", async (t) => {
    const places = [0, 8], result = {}, wrong = [];
    t.set(0, 0, 0, `${POPLAR}pressure_plate`);
    t.set(8, 0, 0, `${COFFEE}pressure_plate`);
    t.player(4, 0, 8, { mode: GameMode.Creative });
    const pressed = () => [t.block(0, 0, 0).permutation.getState("redstone_signal") > 0, state(t.block(8, 0, 0), "pressed")];
    /** Holds something at a place above both plates. @param {string} what @param {number[]} at @param {(x: number) => any} [make] */
    const hold = async (what, [dx, dy, dz], make = () => t.spawn("minecraft:pig", 0, 3, 5)) => {
        let down = [];
        // Now and then something lands beside it, so a difference has to show three times
        for (let round = 0; round < 3 && (!round || down[0] !== down[1]); round++) {
            const visitors = places.map(make);
            down = [false, false];
            for (let i = 0; i < 24; i++) {
                visitors.forEach((visitor, k) => visitor.isValid && visitor.teleport(t.at(places[k] + 0.5 + dx, dy, 0.5 + dz)));
                await t.wait(1);
                pressed().forEach((is, k) => { down[k] ||= is; });
            }
            for (const visitor of visitors) if (visitor.typeId === "minecraft:player") visitor.disconnect(); else if (visitor.isValid) visitor.remove();
            await t.until(() => !pressed().includes(true), 60, `nothing is on the plates after ${what}`);
        }
        result[what] = down.join("/");
        if (down[0] !== down[1]) wrong.push(`${what}: ${down[1]} instead of ${down[0]}`);
    };
    for (const height of [0, 0.1, 0.2, 0.24, 0.26, 0.3, 0.5, 0.9]) await hold(`a pig ${height} above the ground`, [0, height, 0]);
    // It is 0.9 wide
    for (const way of [0.8, 0.87, 0.91, 1]) await hold(`a pig ${way} beside the middle`, [way, 0, 0]);
    const entity = (type) => () => t.dimension.spawnEntity(type, t.at(0.5, 3, 5));
    for (const type of ["xp_orb", "arrow", "snowball", "bat", "armor_stand", "minecart"]) await hold(type, [0, 0.05, 0], entity(M + type));
    await hold("an item", [0, 0.05, 0], () => t.dimension.spawnItem(new ItemStack("minecraft:dirt"), t.at(0.5, 3, 5)));
    for (const mode of [GameMode.Creative, GameMode.Spectator]) await hold(`a player in ${mode} mode`, [0, 0.05, 0], () => t.player(4, 0, 12, { mode }));
    t.log("pressed:", result);
    t.equal(`${result["a pig 0 above the ground"]} ${result["a pig 0.5 above the ground"]}`, "true/true false/false", "a pig on a plate and above it");
    t.equal(wrong.join("; "), "", "what presses the plate");
}, { ticks: 2400 });

test("what loses its ground drops nothing when the world says so", async (t) => {
    const player = t.player(0, 0, 0), rule = (on) => t.dimension.runCommand(`gamerule dotiledrops ${on}`);
    await t.wait(10);
    t.cleanup.push(() => rule(true));
    const silk = new ItemStack("minecraft:iron_axe");
    silk.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("silk_touch"), level: 1 });
    for (const on of [true, false]) {
        rule(on);
        t.set(0, 0, 2, `${COFFEE}slab`, { [`${Q}double`]: true });
        container(player).setItem(0, silk);
        await mine(t, player, 0, 0, 2);
        for (const [x, kind] of [[-4, "pressure_plate"], [-7, "button"], [-10, "closed door"]]) setTwin(t, x, 0, 4, kind, true);
        await t.wait(4);
        for (const x of [-4, -7, -10]) t.set(x, -1, 4, "minecraft:air");
        await t.wait(8);
        const left = ["pressure_plate", "button", "door", "slab"].map((name) => t.dropped(COFFEE + name) + t.carried(player, COFFEE + name));
        t.equal(left.join(), on ? "1,1,1,2" : "0,0,0,0", `plates, buttons, doors and slabs, with the rule ${on}`);
        t.equal([-4, -7, -10].map((x) => t.block(x, 0, 4).typeId.slice(10)).join(), "air,air,air", "what stood there");
        for (const x of [-4, -7, -10]) t.set(x, -1, 4, "minecraft:stone");
        sweep(t);
        container(player).clearAll();
    }
}, { alone: true });

test("what can stand on what", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), differ = {};
    await t.wait(10);
    const grounds = {
        stone: {}, glass: {}, oak_slab: {}, "oak_slab top": { "minecraft:vertical_half": "top" }, oak_stairs: {}, "oak_stairs top": { upside_down_bit: true }, oak_fence: {}, cobblestone_wall: {}, glass_pane: {}, farmland: { moisturized_amount: 7 }, grass_path: {}, soul_sand: {},
        oak_leaves: {}, hopper: {}, chest: {}, cauldron: {}, enchanting_table: {}, ice: {}, snow_layer: { height: 3 }, scaffolding: {}, composter: {}, anvil: {}, lectern: {}, piston: { facing_direction: 1 }, trapdoor: {}, "trapdoor top": { upside_down_bit: true },
        mud: {}, honey_block: {}, slime: {}, observer: {}, tnt: {}, jukebox: {}, beacon: {}, cactus: {}, bamboo: {}, sea_lantern: {}, barrel: {}, white_shulker_box: {}, stonecutter_block: {}, grindstone: {}, campfire: {}, bell: {}, daylight_detector: {}, end_portal_frame: {},
        brewing_stand: {}, cake: {}, sculk_sensor: {}, iron_bars: {}, "snow_layer full": { height: 7 }, redstone_block: {}, moss_carpet: {}, dried_ghast: {}, conduit: {}, mob_spawner: {}, oak_double_slab: {}, waxed_copper_grate: {},
    };
    const unknown = Object.keys(grounds).filter((ground) => !BlockTypes.get(`minecraft:${ground.split(" ")[0]}`));
    if (unknown.length) t.log("there is no", unknown);
    for (const [ground, states] of Object.entries(grounds)) {
        if (unknown.includes(ground)) continue;
        for (const name of ["door", "button", "pressure_plate"]) {
            const stands = [];
            for (const wood of [POPLAR, COFFEE]) {
                t.fill(0, 0, 2, 0, 2, 2, "minecraft:air");
                t.set(0, 0, 2, `minecraft:${ground.split(" ")[0]}`, states);
                player.isSneaking = true;
                await put(t, player, wood + name, [0, 0, 2], Direction.Up, "south", 1);
                stands.push(t.block(0, 1, 2).typeId === wood + name);
            }
            if (stands[0] !== stands[1]) (differ[`${name} ${stands[1] ? "only ours" : "only theirs"}`] ??= []).push(ground);
        }
    }
    t.log("stand there differently:", differ);
    t.equal(JSON.stringify(differ), "{}", "what stands on something else than the one of the game");
}, { ticks: 9000 });

const SIDES = { Up: [0, 1, 0], Down: [0, -1, 0], "Down above a hole": [0, -1, 0], North: [0, 0, -1], South: [0, 0, 1], West: [-1, 0, 0], East: [1, 0, 0] };
// What is attached to something, and things that only need a block
const THINGS = ["torch", "ladder", "stone_button", "lever", "rail", "redstone", "lantern", "white_carpet", "candle", "tripwire_hook", "bell", "oak_sign", "banner", "glow_lichen", "vine", "frame", "flower_pot", "snow_layer", "cake", "iron_door",
    "stone_pressure_plate", "amethyst_cluster", "pointed_dripstone", "oak_hanging_sign", "spore_blossom", "hanging_roots", "leaf_litter", "turtle_egg", "sea_pickle", "tube_coral_fan", "glow_berries", "weeping_vines", "twisting_vines"];
// These stand on the ground if somebody puts them against the underside of something that doesn't hold them. Ours are not put there at all
const FALLS = /^Down (glow_lichen|lantern|pointed_dripstone)$/;

test("what hangs on coffee wood", async (t) => {
    const differ = {}, cases = [];
    for (const kind of ["planks", "leaves", "fence", "pressure_plate", "sapling", "bottom slab", "top slab", "bottom stairs", "top stairs"]) {
        // Simulated players use doors, trapdoors, gates and buttons although they sneak, so these can't be tried
        const sides = Object.keys(SIDES).filter((side) => (kind.endsWith("stairs") || ["Up", "North"].includes(side) || (side.startsWith("Down") && kind !== "sapling" && kind !== "pressure_plate")));
        for (const side of sides) for (const thing of THINGS) cases.push([kind, side, thing]);
    }
    const all = cases.length;
    let hanging = 0;
    await Promise.all([-36, -24, -12, 0, 12, 24].map(async (x) => {
        const players = [0, 6].map((more) => t.player(x + more, 0, 0, { mode: GameMode.Creative }));
        await t.wait(10);
        for (let next = cases.shift(); next; next = cases.shift()) {
            const [kind, side, thing] = next, [dx, dy, dz] = SIDES[side], stands = kind === "sapling" || kind === "pressure_plate";
            const hangs = await Promise.all(players.map(async (player, i) => {
                const at = x + i * 6;
                t.fill(at - 1, 0, 1, at + 1, 3, 3, "minecraft:air");
                t.set(at, -1, 2, side.endsWith("hole") ? "minecraft:air" : "minecraft:stone");
                if (stands) t.set(at, 0, 2, "minecraft:grass_block");
                setTwin(t, at, 1, 2, kind, i > 0);
                player.isSneaking = true;
                await put(t, player, new ItemStack(M + thing), [at, 1, 2], Direction[side.split(" ")[0]], "south", side === "Up" ? 1 : 0.5);
                const { isAir, typeId, permutation } = t.block(at + dx, 1 + dy, 2 + dz);
                return isAir ? "" : `${typeId} ${JSON.stringify(permutation.getAllStates()).replace(/_age":\d+/, "")}`;
            }));
            if (hangs[0]) hanging++;
            if (hangs[0] !== hangs[1] && !(!hangs[1] && FALLS.test(`${side} ${thing}`))) (differ[`${kind} ${side}`] ??= []).push(!hangs[0] ? `only ours: ${thing}` : !hangs[1] ? `only theirs: ${thing}` : hangs.join(" and ours "));
        }
    }));
    t.log(all, "cases,", hanging, "things hang on the wood of the game, unlike theirs:");
    for (const [where, things] of Object.entries(differ)) t.log(where, things);
    t.equal(Object.keys(differ).join(), "", "where something hangs on one of them only");
}, { ticks: 20000 });

// ---- leaves and trees

/** A tree like in the wild. */
function plant(t, x, z) {
    for (let y = 0; y < 3; y++) t.set(x, y, z, LOG);
    for (const [dx, y, dz] of [[1, 1, 0], [-1, 1, 0], [0, 1, 1], [0, 1, -1], [1, 1, 1], [1, 2, 0], [-1, 2, 0], [0, 2, 1], [0, 2, -1], [0, 3, 0]]) t.set(x + dx, y, z + dz, LEAVES, { [`${Q}natural`]: true });
}
const leavesAt = (t, x, z) => t.count(x - 2, 0, z - 2, x + 2, 5, z + 2, LEAVES);

test("leaves fall when the trunk is gone, and not before", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    plant(t, 0, 3);
    plant(t, 10, 3);
    plant(t, -10, 3);
    // leaves that somebody put down, and some that hold on to another tree
    t.set(-10, 4, 3, LEAVES);
    await put(t, player, LEAVES, [0, -1, -3], Direction.Up, "north", 1);
    t.equal(`${t.block(0, 0, -3).typeId} ${state(t.block(0, 0, -3), "natural")}`, `${LEAVES} false`, "leaves that a player puts down");
    container(player).clearAll();
    await t.wait(40);
    t.equal([0, 10, -10].map((x) => leavesAt(t, x, 3)).join(), "10,10,11", "leaves of trees that nobody touches");
    // only some of the trunk: the rest still holds them
    await mine(t, player, 0, 0, 3);
    const loose = () => { let n = 0; for (let dx = -1; dx <= 1; dx++) for (let y = 1; y <= 3; y++) for (let dz = -1; dz <= 1; dz++) { const block = t.block(dx, y, 3 + dz); if (block.typeId === LEAVES && state(block, "loose")) n++; } return n; };
    t.log("leaves that look for a log after the lowest one is gone", loose());
    for (let y = 0; y < 3; y++) t.set(-10, y, 3, "minecraft:air");
    await t.wait(950);
    t.equal(`${leavesAt(t, 0, 3)} ${loose()}`, "10 0", "leaves while there is still a log");
    t.equal(`${leavesAt(t, -10, 3)} ${t.block(-10, 4, 3).typeId}`, `1 ${LEAVES}`, "leaves without a trunk");
    const near = (type) => t.dimension.getEntities({ type: "minecraft:item", location: t.at(-10, 0, 3), maxDistance: 6 }).map((entity) => entity.getComponent("minecraft:item").itemStack).filter((stack) => stack.typeId === type).reduce((sum, stack) => sum + stack.amount, 0);
    t.log("10 leaves left", near(BERRIES), "berries,", near(SAPLING), "saplings,", near("minecraft:stick"), "sticks");
    t.ok(near(BERRIES) >= 10 && near(BERRIES) <= 20, `${near(BERRIES)} berries of 10 leaves`);
    t.equal(leavesAt(t, 10, 3), 10, "the tree beside it");
    t.equal(t.block(0, 0, -3).typeId, LEAVES, "leaves that a player put down");
}, { ticks: 1600 });

test("the crown of a huge tree falls without slowing anything down", async (t) => {
    const cost = (note = "") => system.sendScriptEvent("quality_of_life:coffeewood_cost", note);
    const crown = (x) => t.count(x - 7, 0, -7, x + 7, 15, 7, LEAVES);
    // All leaves that the log in the middle can hold
    for (const x of [-20, 20]) {
        for (let dx = -6; dx <= 6; dx++) for (let dy = -6; dy <= 6; dy++) for (let dz = -6; dz <= 6; dz++) if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) <= 6) t.set(x + dx, 7 + dy, dz, LEAVES, { [`${Q}natural`]: true });
        t.set(x, 7, 0, LOG);
    }
    const all = crown(-20);
    await t.wait(2);
    cost();
    // Somebody takes some leaves from the edge, so that the others look whether they still have a log
    for (const x of [-20, 20]) for (let y = 11; y <= 13; y++) t.set(x, y, 0, "minecraft:air");
    await t.wait(950);
    cost("leaves at a log, 950 ticks");
    t.equal([-20, 20].map(crown).join(), [all - 3, all - 3].join(), "leaves that a log holds");
    t.set(-20, 7, 0, "minecraft:air");
    let longest = 0;
    for (let i = 0; i < 950; i++) {
        const before = Date.now();
        await t.wait(1);
        longest = Math.max(longest, Date.now() - before);
    }
    cost(`${all - 3} leaves without a log, 950 ticks`);
    t.log("longest tick", longest, "ms,", t.dropped(BERRIES), "berries,", t.entities("minecraft:item").length, "heaps");
    t.equal(crown(-20), 0, "leaves without a log");
    sweep(t);
    // And everything at once
    t.dimension.createExplosion(t.at(20.5, 7.5, 0.5), 6, { breaksBlocks: true });
    await t.wait(3);
    cost(`an explosion that left ${crown(20)} leaves`);
    await t.wait(950);
    cost("what was left of them, 950 ticks");
    t.equal(crown(20), 0, "leaves after the explosion");
    sweep(t);
}, { ticks: 4000, alone: true });

test("leaves that hold on to another tree fall when that is gone too", async (t) => {
    plant(t, 0, 0);
    t.fill(2, 0, 0, 2, 3, 0, "minecraft:oak_log");
    // a hedge that touches it, which somebody has planted
    t.fill(-2, 0, -2, -2, 2, 2, LEAVES);
    t.set(-1, 1, 1, LEAVES);
    await t.wait(4);
    t.fill(0, 0, 0, 0, 2, 0, "minecraft:air");
    await t.wait(950);
    const grown = () => { let n = 0; for (let x = -1; x <= 1; x++) for (let y = 0; y < 4; y++) for (let z = -1; z <= 1; z++) { const block = t.block(x, y, z); if (block.typeId === LEAVES && state(block, "natural")) n++; } return n; };
    t.log("leaves at the other tree", grown());
    t.ok(grown() > 0, "nothing holds on to the other tree");
    t.fill(2, 0, 0, 2, 3, 0, "minecraft:air");
    await t.wait(950);
    t.equal(`${grown()} ${t.count(-2, 0, -2, -1, 2, 2, LEAVES)}`, "0 16", "leaves of the tree, and of the hedge");
}, { ticks: 2200 });

test("what leaves give", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const tools = { hand: [undefined], shears: ["minecraft:shears"], silk: ["minecraft:iron_hoe", "silk_touch", 1], fortune: ["minecraft:iron_hoe", "fortune", 3] }, result = {};
    for (const [name, [tool, enchantment, level]] of Object.entries(tools)) {
        const sum = { berries: 0, leaves: 0, saplings: 0, sticks: 0 };
        for (let i = 0; i < 24; i++) {
            t.set(0, 0, 2, LEAVES);
            const stack = tool && new ItemStack(tool);
            if (enchantment) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(enchantment), level });
            container(player).setItem(0, stack);
            await t.wait(2);
            await mine(t, player, 0, 0, 2, 60);
            await t.wait(3);
            for (const [what, type] of Object.entries({ berries: BERRIES, leaves: LEAVES, saplings: SAPLING, sticks: "minecraft:stick" })) sum[what] += t.dropped(type) + t.carried(player, type);
            sweep(t);
            container(player).clearAll();
        }
        result[name] = sum;
    }
    t.log("of 24 blocks", result);
    t.ok(result.hand.berries >= 24 && result.hand.berries <= 48 && result.hand.leaves === 0, `a hand gets ${JSON.stringify(result.hand)}`);
    for (const name of ["shears", "silk"]) t.equal(JSON.stringify(result[name]), JSON.stringify({ berries: 0, leaves: 24, saplings: 0, sticks: 0 }), name);
    t.ok(result.fortune.berries > 36 && result.fortune.leaves === 0, `Fortune gets ${JSON.stringify(result.fortune)}`);
}, { ticks: 3600 });

/** Whether what stands there is a whole coffee tree, and what is wrong with it if not. */
function judge(t, x, z) {
    let high = 0;
    while (t.block(x, high, z).typeId === LOG) high++;
    const leaves = [];
    for (let y = 0; y < 6; y++) for (let dx = -2; dx <= 2; dx++) for (let dz = -2; dz <= 2; dz++) if (t.block(x + dx, y, z + dz).typeId === LEAVES) leaves.push([dx, y, dz].join());
    const has = (...at) => leaves.includes(at.join());
    const sides = [[1, 0], [-1, 0], [0, 1], [0, -1]];
    const wrong = (high !== 2 && high !== 3) || !has(0, high, 0) || !sides.every(([dx, dz]) => has(dx, 1, dz)) || (high === 3 && !sides.every(([dx, dz]) => has(dx, 2, dz))) || leaves.length < 6 || leaves.length > 14
        || leaves.some((at) => !state(t.block(...at.split(",").map(Number).map((n, i) => n + [x, 0, z][i])), "natural"));
    return { high, count: leaves.length, shape: leaves.sort().join(" "), wrong };
}

test("saplings grow with bone meal", async (t) => {
    const player = t.player(0, 0, 0), shapes = new Set(), sizes = {};
    await t.wait(10);
    for (let i = 0; i < 14; i++) {
        t.fill(-1, 0, 2, 3, 5, 6, "minecraft:air");
        t.set(1, -1, 4, "minecraft:grass_block");
        await put(t, player, SAPLING, [1, -1, 4], Direction.Up, "south", 1);
        t.equal(t.block(1, 0, 4).typeId, SAPLING, "a sapling on grass");
        let used = 0;
        for (; used < 40 && t.block(1, 0, 4).typeId === SAPLING; used++) await put(t, player, new ItemStack("minecraft:bone_meal", 2), [1, 0, 4], Direction.Up, "south");
        const tree = judge(t, 1, 4);
        t.ok(!tree.wrong, `a tree looks wrong: ${JSON.stringify(tree)}`);
        shapes.add(tree.shape);
        sizes[`${tree.high} logs`] = (sizes[`${tree.high} logs`] ?? 0) + 1;
        if (i === 0) t.equal(container(player).getItem(0).amount, 1, "bone meal that is left");
    }
    t.log(shapes.size, "different trees of 14", sizes);
    t.ok(shapes.size > 7 && Object.keys(sizes).length === 2, "the trees are all the same");
    // no room
    t.fill(-1, 0, 2, 3, 5, 6, "minecraft:air");
    t.set(1, 0, 4, SAPLING);
    t.set(1, 2, 4, "minecraft:stone");
    for (let i = 0; i < 12; i++) await put(t, player, "minecraft:bone_meal", [1, 0, 4], Direction.Up, "south");
    t.equal(`${t.block(1, 0, 4).typeId} ${t.block(1, 2, 4).typeId}`, `${SAPLING} minecraft:stone`, "a sapling without room");
    // just enough for the small one
    t.set(1, 2, 4, "minecraft:air");
    t.fill(0, 3, 3, 2, 3, 5, "minecraft:stone");
    for (let i = 0; i < 30 && t.block(1, 0, 4).typeId === SAPLING; i++) await put(t, player, "minecraft:bone_meal", [1, 0, 4], Direction.Up, "south");
    t.equal(`${judge(t, 1, 4).high} ${judge(t, 1, 4).wrong}`, "2 false", "a tree below a ceiling");
    // where it stays, and where it doesn't
    await put(t, player, SAPLING, [-4, -1, 0], Direction.Up, "west", 1);
    t.set(-5, -1, 1, "minecraft:stone");
    await put(t, player, SAPLING, [-5, -1, 1], Direction.Up, "west", 1);
    t.equal(t.block(-5, 0, 1).typeId, "minecraft:air", "a sapling on stone");
}, { ticks: 6000 });

test("plants make way for a tree, but leaves and hedges stay", async (t) => {
    // In creative mode bone meal helps every time
    const player = t.player(0, 0, 0, { mode: GameMode.Creative });
    await t.wait(10);
    const tall = (x, y, z, type) => [false, true].forEach((upper, i) => t.set(x, y + i, z, M + type, { upper_block_bit: upper }));
    const grow = async (tries = 10) => {
        for (let i = 0; i < tries && t.block(0, 0, 4).typeId === SAPLING; i++) await put(t, player, "minecraft:bone_meal", [0, 0, 4], Direction.Up, "south");
        return t.block(0, 0, 4).typeId === LOG;
    };
    const clear = () => {
        t.fill(-3, 0, 1, 3, 6, 7, "minecraft:air");
        t.fill(-3, -1, 1, 3, -1, 7, "minecraft:grass_block");
        t.set(0, 0, 4, SAPLING);
    };
    const stays = [];
    const beside = ["tall_grass", "large_fern", "sunflower", "lilac", "rose_bush", "peony", "pitcher_plant"];
    const above = ["short_grass", "fern", "deadbush", "bush", "firefly_bush", "short_dry_grass", "tall_dry_grass", "leaf_litter", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower",
        "lily_of_the_valley", "wither_rose", "torchflower", "closed_eyeblossom", "open_eyeblossom", "golden_dandelion"];
    for (const type of beside) {
        clear();
        tall(1, 0, 4, type);
        if (!await grow()) stays.push(type);
        else {
            const tree = judge(t, 0, 4);
            t.ok(!tree.wrong, `a tree looks wrong: ${JSON.stringify(tree)}`);
            t.equal(t.count(-3, 0, 1, 3, 6, 7, M + type), 0, `half of ${type} is left`);
        }
    }
    for (const type of above) {
        clear();
        t.set(0, 0, 5, "minecraft:grass_block");
        t.set(0, 1, 5, M + type);
        t.equal(t.block(0, 1, 5).typeId, M + type, "a plant");
        if (!await grow()) stays.push(type);
    }
    t.log("no tree beside", stays);
    t.equal(stays.join(), "", "plants that are in the way of a tree");
    // What somebody built stays, and a tree grows into the leaves of others, but leaves them as they are
    for (const [type, grows] of [["torch", false], ["glass_pane", false], ["oak_leaves", true], ["oak_log", true]]) {
        clear();
        t.set(0, 0, 5, "minecraft:grass_block");
        t.set(0, 1, 5, M + type);
        t.equal(`${await grow(grows ? 10 : 4)} ${t.block(0, 1, 5).typeId}`, `${grows} ${M}${type}`, `a tree beside ${type}`);
    }
    clear();
    const hedge = [[-1, 3], [0, 3], [1, 3], [-1, 5]];
    for (const [x, z] of hedge) t.fill(x, 0, z, x, 4, z, LEAVES);
    t.ok(await grow(), "a tree beside a hedge");
    await t.wait(4);
    const own = () => { let n = 0; for (const [x, z] of hedge) for (let y = 0; y <= 4; y++) { const block = t.block(x, y, z); if (block.typeId === LEAVES && !state(block, "natural")) n++; } return n; };
    t.equal(own(), 20, "leaves of the hedge beside the tree");
    t.fill(0, 0, 4, 0, 2, 4, "minecraft:air");
    await t.wait(950);
    t.equal(`${own()} ${t.count(-3, 0, 1, 3, 6, 7, LEAVES)}`, "20 20", "leaves of the hedge, and all leaves, after the tree is felled");
    // Two trees with one block between them
    clear();
    t.set(2, 0, 4, SAPLING);
    t.ok(await grow(), "the first of two trees");
    for (let i = 0; i < 10 && t.block(2, 0, 4).typeId === SAPLING; i++) await put(t, player, "minecraft:bone_meal", [2, 0, 4], Direction.Up, "south");
    t.equal(`${t.block(0, 0, 4).typeId} ${t.block(2, 0, 4).typeId}`, `${LOG} ${LOG}`, "two trees side by side");
}, { ticks: 3000 });

test("saplings grow by themselves where it is light", async (t) => {
    t.fill(-20, 0, -20, 20, 0, 20, "minecraft:air");
    // Nine of them in a large dark room with enough space for the biggest trees
    t.fill(-20, 0, -2, -6, 6, 14, "minecraft:stone");
    t.fill(-19, 0, -1, -7, 5, 13, "minecraft:air");
    const spots = Array.from({ length: 9 }, (_, i) => [(i % 3) * 4, Math.floor(i / 3) * 4]), types = (x0, z0) => spots.map(([x, z]) => t.block(x0 + x, 0, z0 + z).typeId);
    for (const [x, z] of spots) {
        t.set(x * 1.5, 0, z * 1.5, SAPLING);
        t.set(x - 17, 0, z + 2, SAPLING);
    }
    await t.wait(20);
    const level = () => t.block(-17, 1, 2).getLightLevel();
    t.equal(level(), 0, "light in the dark room");
    t.dimension.runCommand("gamerule randomtickspeed 200");
    t.cleanup.push(() => t.dimension.runCommand("gamerule randomtickspeed 1"));
    const outside = () => spots.filter(([x, z]) => t.block(x * 1.5, 0, z * 1.5).typeId === LOG).length, inside = () => types(-17, 2).filter((type) => type === LOG).length;
    await t.until(() => outside() === 9, 900, `9 saplings grow, ${outside()} did`).catch((error) => t.log(String(error), outside()));
    t.ok(outside() >= 7, `${outside()} of 9 saplings grew`);
    await t.wait(300);
    t.equal(types(-17, 2).filter((type) => type === SAPLING).length, 9, "saplings that are left in the dark");
    // The same saplings with a light above them
    for (const [x, z] of spots) t.set(x - 17, 6, z + 2, "minecraft:glowstone");
    await t.wait(20);
    t.log("light with a lamp", level());
    await t.until(() => inside() === 9, 900, `9 saplings grow with a lamp, ${inside()} did`).catch((error) => t.log(String(error), inside()));
    t.dimension.runCommand("gamerule randomtickspeed 1");
    t.ok(inside() >= 7, `${inside()} of 9 saplings grew with a lamp`);
    for (const [x, z] of [...spots.map(([x, z]) => [x * 1.5, z * 1.5]), ...spots.map(([x, z]) => [x - 17, z + 2])]) {
        const tree = judge(t, x, z);
        t.ok(!tree.high || !tree.wrong, `a tree looks wrong: ${JSON.stringify(tree)}`);
    }
}, { ticks: 2600, alone: true });

test("coffee wood in water, in pots and on pistons", async (t) => {
    const result = {};
    for (const [i, name] of ["slab", "stairs", "fence", "fence_gate", "trapdoor", "door", "pressure_plate", "button", "leaves", "sapling"].entries()) {
        const x = i * 3 - 14;
        t.set(x, 0, 0, name === "leaves" ? "minecraft:red_poplar_leaves" : POPLAR + name);
        t.set(x, 0, 4, COFFEE + name);
        result[name] = [0, 4].map((z) => `${t.block(x, 0, z).canContainLiquid(LiquidType.Water)} ${t.block(x, 0, z).canBeDestroyedByLiquidSpread(LiquidType.Water)}`).join(" / ");
    }
    t.log("holds water, washed away", result);
    for (const [name, holds] of Object.entries(result)) t.equal(holds.split(" / ")[1], holds.split(" / ")[0], `water and ${name}`);
    // what falls down under water leaves the water there
    t.set(-20, 0, 0, `${COFFEE}pressure_plate`);
    t.set(-24, 0, 0, `${COFFEE}slab`);
    for (const x of [-20, -24]) t.block(x, 0, 0).setWaterlogged(true);
    await t.wait(2);
    t.set(-20, -1, 0, "minecraft:air");
    await t.wait(3);
    t.equal(`${t.block(-20, 0, 0).typeId} ${t.block(-24, 0, 0).isWaterlogged}`, "minecraft:water true", "water where a plate was, and in a slab");
    const player = t.player(0, 0, 10);
    await t.wait(10);
    t.set(0, 0, 12, "minecraft:flower_pot");
    await put(t, player, SAPLING, [0, 0, 12], Direction.Up, "south");
    t.log("the sapling in a pot:", container(player).getItem(0)?.amount, t.block(0, 0, 12).getItemStack(1, true)?.typeId);
    t.equal(container(player).getItem(0)?.amount, 15, "saplings that are left after one is in a pot");
    for (const [i, name] of ["planks", "log", "leaves", "door", "pressure_plate", "sapling"].entries()) {
        const x = i * 4 - 12;
        t.set(x, 0, 20, "minecraft:piston", { facing_direction: 3 });
        t.set(x, 0, 19, name === "door" ? "minecraft:air" : COFFEE + name);
        if (name === "door") await put(t, player, `${COFFEE}door`, [x, -1, 19], Direction.Up, "south", 1);
        t.set(x, 1, 20, "minecraft:redstone_block");
    }
    await t.wait(10);
    t.log("pushed", ["planks", "log", "leaves", "door", "pressure_plate", "sapling"].map((name, i) => `${name}: ${t.block(i * 4 - 12, 0, 19).typeId.split(":")[1]} ${t.block(i * 4 - 12, 0, 18).typeId.split(":")[1]} ${t.dropped(COFFEE + name)}`));
    t.equal(t.block(-12, 0, 18).typeId, PLANKS, "planks that were pushed");
}, { ticks: 900 });
