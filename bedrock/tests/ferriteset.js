// The blocks for building that are made of ferrite. Most tests put them beside blocks of the game with the same shape, in the same surroundings.
import { BlockTypes, BlockVolume, Direction, GameMode, ItemStack, LiquidType, system } from "@minecraft/server";
import { BACK, bothSolid, container, craft, LEFT, mine, put, scan, STAIRS, state, sweep, WAYS } from "./buildingtools.js";
import { CLOSING, restartTest, test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
// The names of the shapes, and what each of them is made of
const SOURCES = { ferrite: "ferrite", polished_ferrite: "polished_ferrite", ferrite_brick: "ferrite_bricks", ferrite_tile: "ferrite_tiles" };
const CUBES = ["polished_ferrite", "ferrite_bricks", "cracked_ferrite_bricks", "ferrite_tiles", "chiseled_ferrite", "ferrite_pillar", "ironbound_ferrite"];
const SHAPES = Object.keys(SOURCES).flatMap((name) => ["stairs", "slab", "wall"].map((shape) => `${name}_${shape}`));
const BUTTON = `${Q}polished_ferrite_button`, PLATE = `${Q}polished_ferrite_pressure_plate`;
const WALL = `${M}tuff_wall`, OURS = `${Q}ferrite_brick_wall`;
/** The block of the game that is like one of ours. @param {string} name */
const twinOf = (name) => `${M}${/button|pressure_plate/.test(name) ? name.replace("ferrite", "blackstone") : /stairs|slab|wall/.test(name) ? `tuff_${name.split("_").pop()}` : "polished_tuff"}`;

test("recipes", async (t) => {
    const nugget = `${Q}purest_iron_nugget`, _ = null, wanted = {};
    const two = (type) => [type, _, _, type], square = (type) => [type, type, _, type, type];
    for (const [from, to] of [["ferrite", "polished_ferrite"], ["polished_ferrite", "ferrite_bricks"], ["ferrite_bricks", "ferrite_tiles"]]) wanted[to] = [square(Q + from), `4 ${Q}${to}`];
    wanted.chiseled = [two(`${Q}ferrite_brick_slab`), `1 ${Q}chiseled_ferrite`];
    const p = `${Q}polished_ferrite`;
    wanted.pillar = [two(p), `2 ${Q}ferrite_pillar`];
    wanted.ironbound = [[nugget, p, nugget, p, p, p, nugget, p, nugget], `5 ${Q}ironbound_ferrite`];
    wanted.button = [[p], `1 ${BUTTON}`];
    wanted.plate = [[p, p], `1 ${PLATE}`];
    for (const [name, source] of Object.entries(SOURCES)) {
        const s = Q + source;
        wanted[`${name}_stairs`] = [[s, _, _, s, s, _, s, s, s], `4 ${Q}${name}_stairs`];
        wanted[`${name}_slab`] = [[s, s, s], `6 ${Q}${name}_slab`];
        wanted[`${name}_wall`] = [[s, s, s, s, s, s], `6 ${Q}${name}_wall`];
        // What only the stonecutter does, and what needs stone of the game
        if (name !== "polished_ferrite") wanted[`one ${name}`] = [[s], "nothing"];
        wanted[`furnace of ${name}`] = [[s, s, s, s, _, s, s, s, s], "nothing"];
        wanted[`pickaxe of ${name}`] = [[s, s, s, _, `${M}stick`, _, _, `${M}stick`], "nothing"];
    }
    const wrong = [], names = Object.keys(wanted);
    for (let i = 0; i < names.length; i += 12) {
        await Promise.all(names.slice(i, i + 12).map(async (name, k) => {
            const made = await craft(t, k % 6 * 5 - 12, k < 6 ? 0 : 8, wanted[name][0]);
            if (made !== wanted[name][1]) wrong.push(`${name}: ${made} instead of ${wanted[name][1]}`);
        }));
        // What nothing was made of
        await t.wait(2);
        sweep(t);
    }
    t.log(names.length, "recipes");
    t.equal(wrong.join("; "), "", "recipes");
}, { ticks: 1500 });

test("only bricks can be smelted, and nothing gives iron again", async (t) => {
    const ovens = ["furnace", "blast_furnace", "smoker"], names = [...CUBES, ...SHAPES], made = {};
    const slots = (i, k) => t.block(i * 2 - 20, 0, k * 3).getComponent("minecraft:inventory").container;
    names.forEach((name, i) => ovens.forEach((oven, k) => {
        t.set(i * 2 - 20, 0, k * 3, M + oven);
        slots(i, k).setItem(0, new ItemStack(Q + name));
        slots(i, k).setItem(1, new ItemStack("minecraft:coal"));
    }));
    await t.wait(260);
    names.forEach((name, i) => ovens.forEach((oven, k) => {
        const found = slots(i, k).getItem(2);
        if (found) made[`${name} in a ${oven}`] = `${found.amount} ${found.typeId}`;
    }));
    t.equal(JSON.stringify(made), JSON.stringify({ "ferrite_bricks in a furnace": `1 ${Q}cracked_ferrite_bricks` }), "what furnaces make");
}, { ticks: 400 });

test("everything is mined like its twin, and drops itself", async (t) => {
    const names = [...CUBES, ...SHAPES, ...SHAPES.filter((name) => name.endsWith("slab")).map((name) => `double ${name}`), "polished_ferrite_button", "polished_ferrite_pressure_plate"], wrong = [], result = {};
    await Promise.all([-32, -16, 0, 16, 32].map(async (x) => {
        const player = t.player(x, 0, 0);
        await t.wait(10);
        const near = () => t.dimension.getEntities({ type: "minecraft:item", location: t.at(x, 0, 2), maxDistance: 7 });
        /** How long it takes, and how many there are afterwards. */
        const take = async (type, states, item, tool) => {
            t.set(x, 0, 2, type, states);
            container(player).clearAll();
            if (tool) container(player).setItem(0, new ItemStack(M + tool));
            await t.wait(2);
            const ticks = await mine(t, player, x, 0, 2, 300);
            await t.wait(16);
            const count = near().map((entity) => entity.getComponent("minecraft:item").itemStack).filter((stack) => stack.typeId === item).reduce((sum, stack) => sum + stack.amount, 0) + t.carried(player, item);
            for (const entity of near()) entity.remove();
            return { ticks, count };
        };
        for (let next = names.shift(); next; next = names.shift()) {
            const name = next.replace("double ", ""), isDouble = next !== name, twin = isDouble ? `${M}tuff_double_slab` : twinOf(name), dropped = isDouble ? `${M}tuff_slab` : twin;
            const states = isDouble ? { [`${Q}double`]: true } : name.endsWith("button") ? { "minecraft:block_face": "up" } : {}, theirs = name.endsWith("button") ? { facing_direction: 1 } : {};
            const line = [];
            for (const tool of [undefined, "wooden_pickaxe", "iron_pickaxe"]) {
                const ours = await take(Q + name, states, Q + name, tool), other = await take(twin, theirs, dropped, tool);
                line.push(`${tool ?? "hand"} ${ours.ticks}/${other.ticks} ticks ${ours.count}/${other.count}`);
                if (ours.count !== other.count) wrong.push(`${next} with ${tool ?? "a hand"}: ${ours.count} instead of ${other.count}`);
                // With the wrong tool it goes faster than in the normal game, which add-ons can't change
                if (ours.count && Math.abs(ours.ticks - other.ticks) > Math.max(3, other.ticks * 0.1)) wrong.push(`${next} with ${tool ?? "a hand"}: ${ours.ticks} ticks instead of ${other.ticks}`);
            }
            result[next] = line.join(", ");
        }
    }));
    for (const [name, line] of Object.entries(result)) t.log(name, line);
    t.equal(Object.keys(result).length, 25, "blocks that were mined");
    t.ok(/iron_pickaxe \d+\/\d+ ticks 2\/2/.test(result["double ferrite_tile_slab"]), "two slabs from a double one");
    t.equal(wrong.join("; "), "", "what is different");
}, { ticks: 6000 });

test("explosions break them like their twins, and mining TNT takes them for a house", async (t) => {
    const pairs = [["polished_ferrite", "polished_tuff"], ["ferrite_brick_wall", "tuff_wall"], ["ferrite_tile_stairs", "tuff_stairs"], ["ironbound_ferrite", "polished_tuff"]], broken = {};
    for (const names of pairs) {
        const sums = [0, 0];
        for (let round = 0; round < 6; round++) {
            [Q, M].forEach((space, i) => t.fill(i * 14 - 10, 0, -3, i * 14 - 4, 6, 3, space + names[i]));
            [0, 1].forEach((i) => t.set(i * 14 - 7, 3, 0, "minecraft:air"));
            await t.wait(6);
            [0, 1].forEach((i) => t.dimension.createExplosion(t.at(i * 14 - 6.5, 3.5, 0.5), 4, { breaksBlocks: true }));
            await t.wait(3);
            [Q, M].forEach((space, i) => { sums[i] += 342 - t.count(i * 14 - 10, 0, -3, i * 14 - 4, 6, 3, space + names[i]); });
            sweep(t);
        }
        broken[names.join()] = sums;
    }
    t.log("broken", broken);
    for (const [names, [ours, theirs]] of Object.entries(broken)) {
        t.ok(theirs > 30, `this explosion doesn't tell anything about ${names}`);
        t.near(ours / theirs, 1, 0.2, names);
    }
    t.fill(-12, 0, -4, 12, 8, 4, "minecraft:air");
    const left = [];
    for (const type of [`${Q}polished_ferrite`, `${M}polished_tuff`]) for (const kind of ["primed_mining_tnt", "mining_dynamite"]) {
        t.fill(-4, 0, -4, 4, 8, 4, type);
        t.set(0, 4, 0, "minecraft:air");
        t.dimension.spawnEntity(/** @type {any} */ (Q + kind), t.at(0.5, 4.1, 0.5));
        await t.until(() => !t.entities(Q + kind).length, 200, `${kind} goes off`);
        await t.wait(10);
        left.push(t.count(-4, 0, -4, 4, 8, 4, type));
        sweep(t);
    }
    t.log("left of 728 after TNT and dynamite for mining: ferrite", left.slice(0, 2), "tuff", left.slice(2));
    for (const i of [0, 1]) t.near(left[i], left[i + 2], 20, "what mining explosives leave");
}, { ticks: 1500 });

test("nothing of the land takes them for rock", async (t) => {
    const player = t.player(0, 0, 10, { mode: GameMode.Creative });
    await t.wait(5);
    for (const [name, grows] of [["ferrite", true], ["polished_ferrite", false], ["ferrite_bricks", false]]) {
        t.fill(-7, -1, -7, 7, -1, 7, Q + name);
        t.dimension.spawnEntity(/** @type {any} */ (`${Q}red_spore_ball`), t.at(0.5, 3, 0.5)).getComponent("minecraft:projectile")?.shoot({ x: 0, y: -0.8, z: 0 });
        await t.wait(100);
        const plants = t.dimension.getBlocks(new BlockVolume(t.at(-7, 0, -7), t.at(7, 20, 7)), { excludeTypes: ["minecraft:air"] }, true).getCapacity();
        t.log("blocks of plants on", name, plants);
        t.equal(plants > 5, grows, `plants on ${name}`);
        t.fill(-7, 0, -7, 7, 20, 7, "minecraft:air");
    }
    // Roots lie on all kinds of ground, but not in the air above stairs
    t.fill(-7, -1, -7, 7, -1, 7, "minecraft:polished_tuff");
    t.fill(-3, -1, -3, 3, -1, 3, `${Q}ferrite_tile_stairs`);
    t.fill(-3, -1, 1, 3, -1, 3, `${Q}ferrite_tile_stairs`, { "minecraft:vertical_half": "top" });
    t.dimension.spawnEntity(/** @type {any} */ (`${Q}brown_spore_ball`), t.at(0.5, 3, 4.5)).getComponent("minecraft:projectile")?.shoot({ x: 0, y: -0.8, z: 0 });
    await t.until(() => t.count(-7, 0, -7, 7, 1, 7, `${Q}slowing_roots`) > 8, 100, "roots");
    await t.wait(20);
    const on = (z1, z2) => t.count(-3, 0, z1, 3, 0, z2, `${Q}slowing_roots`);
    t.log("roots on stairs", on(-3, 0), "on stairs that are upside down", on(1, 3), "on the rest", t.count(-7, 0, -7, 7, 1, 7, `${Q}slowing_roots`) - on(-3, 3));
    t.equal(`${on(-3, 0)} ${on(1, 3) > 0}`, "0 true", "roots on stairs");
    player.disconnect();
}, { ticks: 800 });

// ---- shapes that the coffee wood has as well, so these tests are short

test("a player puts them like their twins", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Creative }), wrong = [];
    await t.wait(10);
    const look = (block) => {
        const way = Object.keys(STAIRS).find((way) => STAIRS[way] === block.permutation.getState("weirdo_direction"));
        return block.typeId.startsWith(M) ? `${way ?? ""} ${block.permutation.getState("upside_down_bit") ? "top" : state(block, "minecraft:vertical_half") ?? "bottom"}` : `${state(block, "minecraft:cardinal_direction") ?? ""} ${state(block, "minecraft:vertical_half")}`;
    };
    for (const name of SHAPES.filter((name) => !name.endsWith("wall"))) {
        for (const [i, way] of Object.keys(WAYS).entries()) {
            const [dx, dz] = WAYS[way], height = [0.2, 0.8][i % 2], made = [];
            for (const type of [twinOf(name), Q + name]) {
                t.fill(-3, 0, -3, 3, 2, 3, "minecraft:air");
                t.set(dx * 3, 1, dz * 3, "minecraft:stone");
                await put(t, player, type, [dx * 3, 1, dz * 3], { north: Direction.South, south: Direction.North, east: Direction.West, west: Direction.East }[way], way, height);
                made.push(t.block(dx * 2, 1, dz * 2).typeId === type ? look(t.block(dx * 2, 1, dz * 2)).trim() : t.block(dx * 2, 1, dz * 2).typeId);
            }
            if (made[0] !== made[1]) wrong.push(`${name} ${way} ${height}: ${made[1]} instead of ${made[0]}`);
        }
    }
    // pillars lie as they are put, and plates and buttons need something behind them
    t.fill(-3, 0, -3, 3, 2, 3, "minecraft:air");
    const faces = { Up: [0, 1, 0], Down: [0, -1, 0], North: [0, 0, -1], South: [0, 0, 1], West: [-1, 0, 0], East: [1, 0, 0] }, lies = {};
    for (const [face, [dx, dy, dz]] of Object.entries(faces)) {
        for (const type of [`${Q}ferrite_pillar`, BUTTON]) {
            t.fill(1, 0, 1, 3, 2, 3, "minecraft:air");
            t.set(2, 1, 2, "minecraft:stone");
            await put(t, player, type, [2, 1, 2], Direction[face], "south");
            const block = t.block(2 + dx, 1 + dy, 2 + dz);
            (lies[type.split("_").pop()] ??= []).push(block.typeId === type && state(block, "minecraft:block_face") === face.toLowerCase());
        }
    }
    t.equal(JSON.stringify(lies), JSON.stringify({ pillar: Array(6).fill(true), button: Array(6).fill(true) }), "pillars and buttons on all sides");
    t.equal(wrong.join("; "), "", "what is different");
}, { ticks: 4000 });

test("stairs of all kinds make corners together", async (t) => {
    const names = Object.keys(SOURCES), wrong = [], corners = {};
    for (const half of ["bottom", "top"]) for (const way of Object.keys(WAYS)) {
        for (const [i, at] of [way, BACK[way]].entries()) for (const [k, other] of [LEFT[way], BACK[LEFT[way]]].entries()) {
            const [dx, dz] = WAYS[at], x = (i * 2 + k) * 10 - 20;
            for (const [more, first, second] of /** @type {[number, string, string][]} */ ([[0, `${M}tuff_stairs`, `${M}tuff_stairs`], [4, `${Q}${names[i + k]}_stairs`, `${Q}${names[3 - i * 2]}_stairs`]])) {
                const states = (type, way) => (type.startsWith(M) ? { weirdo_direction: STAIRS[way], upside_down_bit: half === "top" } : { "minecraft:cardinal_direction": way, "minecraft:vertical_half": half });
                t.set(x + more, 0, 0, first, states(first, way));
                t.set(x + more + dx, 0, dz, second, states(second, other));
            }
            await t.wait(2);
            const [theirs, ours] = [0, 4].map((more) => state(t.block(x + more, 0, 0), "minecraft:corner"));
            corners[ours] = (corners[ours] ?? 0) + 1;
            if (theirs !== ours) wrong.push(`${half} ${way} ${at} ${other}: ${ours} instead of ${theirs}`);
            t.fill(x - 1, 0, -1, x + 5, 0, 1, "minecraft:air");
        }
    }
    t.log(corners);
    t.equal(wrong.join("; "), "", "corners");
    t.equal(Object.keys(corners).sort().join(), "inner_left,inner_right,outer_left,outer_right", "corners that were made");
}, { ticks: 600 });

test("slabs only join their own kind", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const look = (x, y, z) => { const block = t.block(x, y, z); return block.isAir ? "air" : `${block.typeId.split(":")[1]} ${state(block, "double") ? "double" : state(block, "minecraft:vertical_half")}`; };
    for (const name of Object.keys(SOURCES)) {
        t.fill(0, 0, 2, 0, 2, 2, "minecraft:air");
        await put(t, player, `${Q}${name}_slab`, [0, -1, 2], Direction.Up, "south");
        await put(t, player, `${Q}${name}_slab`, [0, 0, 2], Direction.Up, "south");
        t.equal(`${look(0, 0, 2)}, ${look(0, 1, 2)}, ${container(player).getItem(0)?.amount} left`, `${name}_slab double, air, 15 left`, "two slabs of a kind");
    }
    for (const other of [`${Q}ferrite_tile_slab`, `${Q}coffee_slab`, `${M}tuff_slab`]) {
        t.fill(0, 0, 2, 0, 2, 2, "minecraft:air");
        t.set(0, 0, 2, `${Q}ferrite_brick_slab`);
        await put(t, player, other, [0, 0, 2], Direction.Up, "south");
        t.equal(`${look(0, 0, 2)}, ${look(0, 1, 2)}`, `ferrite_brick_slab bottom, ${other.split(":")[1]} bottom`, "a slab on one of another kind");
    }
}, { ticks: 900 });

test("water, pistons and light", async (t) => {
    const result = {}, wrong = [], all = [...CUBES, ...SHAPES, "polished_ferrite_button", "polished_ferrite_pressure_plate"];
    for (const [i, name] of all.entries()) {
        const x = i * 3 - 32, types = [twinOf(name), Q + name];
        types.forEach((type, k) => t.set(x, 0, k * 4, type));
        result[name] = types.map((_, k) => `${t.block(x, 0, k * 4).canContainLiquid(LiquidType.Water)} ${t.block(x, 0, k * 4).canBeDestroyedByLiquidSpread(LiquidType.Water)}`);
        if (result[name][0] !== result[name][1]) wrong.push(`water and ${name}: ${result[name]}`);
        // A wall that changes keeps its water
        if (name.endsWith("wall") || name.endsWith("slab") || name.endsWith("stairs")) {
            t.block(x, 0, 4).setWaterlogged(true);
            t.set(x + 1, 0, 4, "minecraft:stone");
        }
    }
    await t.wait(4);
    for (const [i, name] of all.entries()) if (/wall|slab|stairs/.test(name) && !t.block(i * 3 - 32, 0, 4).isWaterlogged) wrong.push(`the water in ${name} is gone`);
    t.fill(-34, 0, 0, 34, 0, 5, "minecraft:air");
    await t.wait(2);
    // pistons
    for (const [i, name] of all.entries()) for (const [k, type] of [twinOf(name), Q + name].entries()) {
        const x = i * 3 - 32, z = k * 8 - 12;
        t.set(x, 0, z, "minecraft:piston", { facing_direction: 3 });
        t.set(x, 0, z - 1, type);
        t.set(x, 1, z, "minecraft:redstone_block");
    }
    await t.wait(12);
    const moved = {};
    for (const [i, name] of all.entries()) {
        const [theirs, ours] = [0, 1].map((k) => [1, 2].map((far) => t.block(i * 3 - 32, 0, k * 8 - 12 - far).typeId.replace(k ? Q + name : twinOf(name), "it").replace(M, "")).join(" "));
        moved[name] = ours;
        if (theirs !== ours) wrong.push(`pushed ${name}: ${ours} instead of ${theirs}`);
    }
    t.log("pushed", moved);
    t.fill(-34, 0, -16, 34, 1, 0, "minecraft:air");
    sweep(t);
    // light in a hole below them
    const lit = ["ferrite_bricks", "ferrite_tile_slab", "ferrite_tile_stairs", "ferrite_tile_wall", "ferrite_pillar"];
    t.fill(-20, 0, 8, 20, 2, 12, "minecraft:stone");
    for (const [i, name] of lit.entries()) for (const [k, type] of [twinOf(name), Q + name].entries()) {
        const x = i * 4 - 19 + k * 2;
        t.set(x, 0, 10, "minecraft:air");
        t.set(x, 1, 10, type);
        t.set(x, 2, 10, "minecraft:air");
    }
    await t.wait(40);
    const levels = Object.fromEntries(lit.map((name, i) => [name, [0, 2].map((dx) => t.block(i * 4 - 19 + dx, 0, 10).getSkyLightLevel()).join("/")]));
    t.log("light below", levels);
    for (const [name, level] of Object.entries(levels)) if (level.split("/")[0] !== level.split("/")[1]) wrong.push(`light below ${name}: ${level}`);
    t.equal(wrong.join("; "), "", "what is different");
}, { ticks: 600 });

// ---- walls

/** How a wall of the game or of ours looks, such as "low none tall none post". */
function looks(t, x, y, z) {
    const states = t.block(x, y, z).permutation.getAllStates();
    return [...Object.keys(WAYS).map((way) => `${states[`wall_connection_type_${way}`] ?? states[`${Q}${way}`] ?? t.block(x, y, z).typeId}`.replace("short", "low")), states.wall_post_bit || states[`${Q}post`] ? "post" : ""].join(" ").trim();
}
/** Writes into the log what is different. */
function compare(t, game, ours) {
    const groups = {}, wrong = {};
    for (const [name, made] of Object.entries(game)) (made === ours[name] ? groups : wrong)[made === ours[name] ? made : `${ours[name]} instead of ${made}`] = [...(made === ours[name] ? groups[made] : wrong[`${ours[name]} instead of ${made}`]) ?? [], name];
    t.log("alike:", Object.fromEntries(Object.entries(groups).map(([made, names]) => [made, names.length])));
    for (const [what, names] of Object.entries(wrong)) t.log("DIFFERENT", what, names.slice(0, 40).join(" "));
    return Object.values(wrong).flat().join(" ");
}
// Left out: what falls, runs or burns, what only commands give, what turns into something else, and what can't be put down in one piece
const LEFT_OUT = /_seed$|barista_post$|burning_thermite$|gremlin_glow$|air$|water$|lava$|portal|fire$|command_block|structure|jigsaw|light_block|^minecraft:(sand|red_sand|gravel|.*concrete_powder|anvil|chipped_anvil|damaged_anvil|deprecated_anvil|dragon_egg|moving_block|.*piston_arm_collision|element.*|client_request.*|reserved.*|info_update.*|unknown|invisible.*|allow|deny|border_block|camera|underwater_torch)$/;
const everything = (of) => BlockTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(of) && !LEFT_OUT.test(id));

// The walls of the game also hold on to these, although they are small or flat
const TOO_SMALL = /^(gunpowder_fuse|copper_wire|resistor|thorny_roots|slowing_roots|thors_hammer)$/;

for (const [whose, of, ground, atLeast] of [["the game", M, "stone", 1100], ["this add-on", Q, "dirt", 80]]) for (const [where, side] of [["beside", [[1, 0, 0], [0, 0, 1]]], ["above", [[0, 1, 0]]]]) {
    test(`walls with every block of ${whose} ${where} them`, async (t) => {
        const game = {}, ours = {}, names = everything(of).flatMap((id) => [[id, WALL], [id, OURS]]);
        for (const x of [-39, 1]) t.fill(x, -1, -39, x + 38, -1, 39, M + ground);
        t.log(names.length / 2, "blocks");
        while (names.length) {
            const now = [];
            for (let x = -36; x <= 36; x += 4) for (let z = -35; z <= 35; z += 5) {
                const [name, wall] = names.shift() ?? [];
                if (!name) break;
                now.push([name, x, z, wall]);
                for (const dz of where === "above" ? [-1, 0, 1] : [0]) t.set(x, 0, z + dz, wall);
            }
            await t.wait(2);
            for (const [name, x, z] of now) for (const [dx, dy, dz] of /** @type {number[][]} */ (side)) try { t.set(x + dx, dy, z + dz, name); } catch { /* it can't stand there */ }
            await t.wait(5);
            const [dx, dy, dz] = /** @type {number[][]} */ (side)[0];
            for (const [name, x, z, wall] of now) if (t.block(x + dx, dy, z + dz).typeId === name) (wall === WALL ? game : ours)[name.split(":")[1]] = looks(t, x, 0, z);
            for (const x of [-39, 1]) t.fill(x, 0, -39, x + 38, 2, 39, "minecraft:air");
            sweep(t);
            await t.wait(1);
        }
        // Some only stay beside one of the two, as flowers that are in the air
        // Corals are a little to the side, farther in some places than in others
        for (const name of Object.keys(game)) if (!(name in ours) || name.endsWith("_coral") || TOO_SMALL.test(name)) delete game[name];
        if (of === Q) t.log("not compared:", everything(of).map((id) => id.split(":")[1]).filter((name) => !(name in game)).join(" "));
        t.ok(Object.keys(game).length > atLeast, "too few blocks stay there");
        t.equal(compare(t, game, ours), "", "blocks that our wall sees in another way");
    }, { ticks: 1200 });
}

// Blocks that are different from each side
const STATES = {
    ...Object.fromEntries([0, 1, 2, 3].flatMap((way) => [false, true].flatMap((top) => [
        [`stairs ${way} ${top}`, ["tuff_stairs", { weirdo_direction: way, upside_down_bit: top }]], [`trapdoor ${way} ${top}`, ["trapdoor", { direction: way, upside_down_bit: top }]], [`open trapdoor ${way} ${top}`, ["trapdoor", { direction: way, upside_down_bit: top, open_bit: true }]],
    ]))),
    ...Object.fromEntries(Object.keys(WAYS).flatMap((way) => [
        ...[false, true].map((open) => [`gate ${way} ${open}`, ["fence_gate", { "minecraft:cardinal_direction": way, open_bit: open }]]),
        ...["bottom", "top"].map((half) => [`our stairs ${way} ${half}`, [`${Q}ferrite_tile_stairs`, { "minecraft:cardinal_direction": way, "minecraft:vertical_half": half }]]),
        [`our gate ${way}`, [`${Q}coffee_fence_gate`, { "minecraft:cardinal_direction": way }]], [`furnace ${way}`, ["furnace", { "minecraft:cardinal_direction": way }]],
    ])),
    "slab top": ["tuff_slab", { "minecraft:vertical_half": "top" }], "our slab": [`${Q}ferrite_tile_slab`], "our slab top": [`${Q}ferrite_tile_slab`, { "minecraft:vertical_half": "top" }], "our double slab": [`${Q}ferrite_tile_slab`, { [`${Q}double`]: true }],
    "our bricks": [`${Q}ferrite_bricks`], "coffee fence": [`${Q}coffee_fence`], "coffee leaves": [`${Q}coffee_leaves`], "our plate": [PLATE], "our wall": [`${Q}ferrite_tile_wall`], "six layers of snow": ["snow_layer", { height: 5 }], "eight layers of snow": ["snow_layer", { height: 7 }],
    ...Object.fromEntries([0, 1, 2, 3, 4, 5].map((way) => [`piston ${way}`, ["piston", { facing_direction: way }]])),
};
// The block of the game that one of ours has to be like
const LIKE = { "our slab": "tuff_slab", "our bricks": "stone", "coffee fence": "oak_fence", "coffee leaves": "oak_leaves", "our plate": "stone_pressure_plate", "our wall": "tuff_wall", "our double slab": "stone" };
const likeOf = (name) => {
    const [type, states] = STATES[name], [, kind, way, half] = name.split(" ");
    if (!type.startsWith(Q)) return [type, states];
    if (kind === "stairs") return ["tuff_stairs", { weirdo_direction: STAIRS[way], upside_down_bit: half === "top" }];
    return kind === "gate" ? ["fence_gate", states] : name === "our slab top" ? ["tuff_slab", states] : [LIKE[name], {}];
};
const typeOf = (type) => (type.includes(":") ? type : M + type);

test("walls hold on to sides that are whole", async (t) => {
    const game = {}, ours = {};
    for (const [i, name] of Object.keys(STATES).entries()) {
        const x = i % 12 * 6 - 34, z = Math.floor(i / 12) * 12 - 30;
        for (const [more, wall, [type, states]] of [[0, WALL, likeOf(name)], [6, OURS, STATES[name]]]) {
            t.set(x, 0, z + more, typeOf(type), states);
            // The block is in the middle, and a wall on each side of it
            for (const [dx, dz] of Object.values(WAYS)) t.set(x + dx, 0, z + more + dz, wall);
        }
    }
    await t.wait(6);
    for (const [i, name] of Object.keys(STATES).entries()) {
        const x = i % 12 * 6 - 34, z = Math.floor(i / 12) * 12 - 30;
        [game, ours].forEach((found, k) => { found[name] = Object.values(WAYS).map(([dx, dz]) => looks(t, x + dx, 0, z + k * 6 + dz)).join(", "); });
    }
    t.equal(compare(t, game, ours), "", "what our wall holds on to in another way");
}, { ticks: 400 });

const AROUND = { alone: [], north: [[0, -1]], "north and south": [[0, -1], [0, 1]], "west and east": [[-1, 0], [1, 0]], corner: [[0, -1], [1, 0]], three: [[0, -1], [0, 1], [1, 0]], all: Object.values(WAYS) };
// What stands above a wall: blocks with their place and states
const ABOVE = {
    ...Object.fromEntries(Object.entries(STATES).map(([name, [type, states]]) => [name, [[type, 0, 0, states]]])),
    air: [], ...Object.fromEntries(Object.entries({ wall: WALL, "our wall": `${Q}ferrite_wall`, fence: "oak_fence", "coffee fence": `${Q}coffee_fence`, pane: "glass_pane", bars: "iron_bars" }).flatMap(([name, type]) => Object.entries(AROUND).map(([around, places]) => [`${name}: ${around}`, [[type], ...places.map(([dx, dz]) => [type, dx, dz])]]))),
    torch: [["torch"]], lantern: [["lantern"]], carpet: [["white_carpet"]], plate: [["stone_pressure_plate"]], stone: [["stone"]], head: [["skeleton_skull", 0, 0, { facing_direction: 1 }]], "two walls": [[WALL], [WALL, 0, 0, undefined, 2]], "a wall with a stone on it": [[WALL], [WALL, 0, -1], [WALL, 0, 1], ["stone", 0, 0, undefined, 2]],
};

test("walls look at what is above them", async (t) => {
    const game = {}, ours = {}, names = Object.keys(ABOVE), rows = Object.entries(AROUND);
    while (names.length) {
        const now = names.splice(0, 5);
        now.forEach((name, n) => rows.forEach(([, around], i) => [WALL, OURS].forEach((wall, k) => {
            const x = i * 5 - 16, z = n * 14 - 32 + k * 7;
            for (const [dx, dz] of [[0, 0], ...around]) t.set(x + dx, 0, z + dz, wall);
            for (const [type, dx = 0, dz = 0, states = undefined, up = 1] of /** @type {any[]} */ (ABOVE[name])) {
                const [like, other] = k || !type.startsWith(Q) ? [type, states] : name in STATES ? likeOf(name) : [LIKE[name.split(":")[0]], undefined];
                t.set(x + dx, up, z + dz, typeOf(like), other);
            }
        })));
        await t.wait(8);
        now.forEach((name, n) => rows.forEach(([around], i) => [game, ours].forEach((found, k) => { found[`[${name} above ${around}]`] = looks(t, i * 5 - 16, 0, n * 14 - 32 + k * 7); })));
        for (const x of [-20, 0]) t.fill(x, 0, -35, x + 20, 3, 35, "minecraft:air");
        sweep(t);
        await t.wait(1);
    }
    t.log(Object.keys(game).length, "walls");
    t.equal(compare(t, game, ours), "", "walls that differ");
}, { ticks: 900 });

test("walls are as big as those of the game", async (t) => {
    // Without anybody there, the endermites would be gone at once
    t.player(0, 0, 14, { mode: GameMode.Creative });
    const wrong = [];
    for (let shape = 0; shape < 16; shape++) for (const covered of [false, true]) {
        t.fill(-1, 0, -1, 9, 1, 1, "minecraft:air");
        for (const [x, wall] of [[0, WALL], [8, OURS]]) {
            t.set(Number(x), 0, 0, wall);
            Object.values(WAYS).forEach(([dx, dz], i) => shape >> i & 1 && t.set(Number(x) + dx, 0, dz, wall));
            if (covered) t.set(Number(x), 1, 0, "minecraft:stone");
        }
        await t.wait(4);
        const shapes = { look: [0, 8].map((x) => looks(t, x, 0, 0)), tap: [0, 8].map((x) => scan(t, x, 0, 0, true)), ray: [0, 8].map((x) => scan(t, x, 0, 0)), ...(covered ? {} : { feet: await bothSolid(t, 0, 8) }) };
        for (const [kind, [theirs, ours]] of Object.entries(shapes)) if (theirs !== ours) wrong.push(`${shapes.look[0]} ${covered ? "covered" : ""} ${kind}: ${ours} instead of ${theirs}`);
    }
    for (const line of wrong) t.log(line);
    t.equal(wrong.length, 0, "shapes that differ");
}, { ticks: 1500 });

test("the blocks of the game hold on to our walls as to their own", async (t) => {
    const types = ["tuff_wall", "cobblestone_wall", "glass_pane", "iron_bars", "oak_fence", "nether_brick_fence", "fence_gate", "redstone_wire"], wrong = [], result = {};
    /** What the four blocks around a wall look like. */
    const see = (x, z) => Object.entries(WAYS).map(([way, [dx, dz]]) => {
        const states = t.block(x + dx, 0, z + dz).permutation.getAllStates();
        return `${way} ${states[`minecraft:connection_${BACK[way]}`] ?? states[`wall_connection_type_${BACK[way]}`] ?? states.in_wall_bit ?? ""}`;
    }).join(" ");
    for (const order of ["wall first", "wall last", "a wall that was joined"]) {
        types.forEach((type, i) => [WALL, OURS].forEach((wall, k) => {
            const x = i * 9 - 34, z = k * 8 - 4;
            const middle = () => t.set(x, 0, z, wall);
            if (order !== "wall last") middle();
            for (const [dx, dz] of Object.values(WAYS)) t.set(x + dx, 0, z + dz, M + type);
            if (order === "wall last") middle();
            if (order === "a wall that was joined") t.set(x + 1, 0, z, "minecraft:air");
        }));
        await t.wait(8);
        types.forEach((type, i) => {
            const [theirs, ours] = [-4, 4].map((z) => `${see(i * 9 - 34, z)} and the wall ${looks(t, i * 9 - 34, 0, z)}`);
            result[`${type}, ${order}`] = ours;
            if (theirs !== ours) wrong.push(`${type}, ${order}: ${ours} instead of ${theirs}`);
        });
        for (const x of [-36, 0]) t.fill(x, 0, -6, x + 36, 0, 6, "minecraft:air");
        await t.wait(1);
    }
    t.log(result);
    for (const line of wrong) t.log(line);
    t.equal(wrong.length, 0, "connections that differ");
}, { ticks: 400 });

test("gates of the game hang lower beside our walls too", async (t) => {
    const low = (when, wanted) => {
        const see = (x) => [-1, 1].map((side) => t.block(x + side, 0, 0).permutation.getState("in_wall_bit")).join();
        t.equal(`${see(-4)} ${see(4)}`, `${wanted} ${wanted}`, `gates are low ${when}`);
    };
    const around = (y, step, type, states = undefined) => { for (const x of [-4, 4]) for (const side of [-step, step]) t.set(x + side, y, 0, type, states); };
    const gates = (way) => around(0, 1, "minecraft:fence_gate", { "minecraft:cardinal_direction": way });
    const walls = () => { t.set(-4, 0, 0, WALL); t.set(4, 0, 0, OURS); };
    walls();
    gates("north");
    await t.wait(4);
    low("beside a wall", "true,true");
    around(1, 1, "minecraft:stone");
    await t.wait(4);
    low("with a stone on them", "true,true");
    around(0, 1, "minecraft:air");
    gates("east");
    await t.wait(4);
    low("when they only touch the wall", "false,false");
    around(0, 1, "minecraft:air");
    gates("south");
    await t.wait(4);
    for (const x of [-4, 4]) t.set(x, 0, 0, "minecraft:air");
    await t.wait(4);
    low("without the wall", "false,false");
    walls();
    await t.wait(4);
    low("when the wall is back", "true,true");
});

test("somebody builds a wall, and takes some of it away again", async (t) => {
    const builder = t.player(0, 0, 0), wall = `${Q}polished_ferrite_wall`, flickers = [];
    await t.wait(10);
    /** Puts one and looks at it as soon as it is there. */
    const build = async (x, z, type = wall) => {
        builder.setItem(new ItemStack(type, 16), 0, true);
        await t.wait(4);
        for (let i = 0; i < 20 && !builder.useItemInSlotOnBlock(0, t.at(x, -1, z), Direction.Up, { x: 0.5, y: 1, z: 0.5 }); i++) await t.wait(1);
        const first = looks(t, x, 0, z);
        await t.wait(5);
        builder.stopInteracting();
        // Walls of the game join a tick later
        if (type === wall && looks(t, x, 0, z) !== first) flickers.push(`${first} became ${looks(t, x, 0, z)}`);
    };
    for (const [x, z] of [[-1, 3], [0, 3], [1, 3], [2, 3], [2, 2]]) await build(x, z);
    const row = () => [-1, 0, 1, 2].map((x) => looks(t, x, 0, 3)).join(", ");
    t.equal(row(), "none low none none post, none low none low, none low none low, low none none low post", "a wall with a corner");
    await build(0, 2, WALL);
    t.equal(`${looks(t, 0, 0, 3)}, ${looks(t, 0, 0, 2)}`, "low low none low post, none none low none post", "a wall of the game that joins");
    t.equal(flickers.join("; "), "", "walls that changed after they were put");
    await mine(t, builder, 1, 0, 3, 300);
    await t.wait(4);
    t.equal(`${looks(t, 0, 0, 3)}, ${looks(t, 2, 0, 3)}`, "low none none low post, low none none none post", "with a hole in it");
    // a second row
    t.fill(-1, 0, 3, 2, 0, 3, wall);
    t.fill(-1, 1, 3, 2, 1, 3, wall);
    await t.wait(6);
    t.equal(`${row()}; ${[-1, 0, 1, 2].map((x) => looks(t, x, 1, 3)).join(", ")}`, "none tall none none post, low tall none tall post, none tall none tall, low none none tall post; none low none none post, none low none low, none low none low, none none none low post", "two rows");
    t.set(1, 1, 3, "minecraft:air");
    await t.wait(6);
    t.equal(looks(t, 1, 0, 3), "none low none low", "without the one above it");
    t.set(1, 1, 3, "minecraft:torch");
    await t.wait(6);
    t.equal(looks(t, 1, 0, 3), "none low none low post", "with a torch on it");
    // A wall that a piston moves joins what is there
    t.fill(-6, 0, 8, 6, 1, 12, "minecraft:air");
    for (const [middle, type] of /** @type {[number, string][]} */ ([[-4, WALL], [4, wall]])) {
        t.set(middle, 0, 12, "minecraft:piston", { facing_direction: 3 });
        t.set(middle, 0, 11, type);
        for (const x of [-1, 1]) t.set(middle + x, 0, 10, type);
        t.set(middle, 1, 12, "minecraft:redstone_block");
    }
    await t.wait(14);
    const gap = (middle) => [-1, 0, 1].map((x) => looks(t, middle + x, 0, 10)).join(", ");
    t.equal(gap(4), gap(-4), "a wall that was pushed into a gap");
    t.ok(gap(4).startsWith("none low none none post, none low"), `nothing was pushed: ${gap(4)}`);
}, { ticks: 900 });

test("a lot of walls at once", async (t) => {
    /** How many don't look as they have to: whether there is one above, and where the others are. */
    const wrong = (x1, z1, x2, z2) => {
        let count = 0;
        for (let x = x1; x <= x2; x++) for (let z = z1; z <= z2; z++) for (let y = 0; y < 8; y++) {
            const sides = [z > z1, x < x2, z < z2, x > x1].map((joined) => (!joined ? "none" : y < 7 ? "tall" : "low")).join(" ");
            if (!looks(t, x, y, z).startsWith(sides)) count++;
        }
        return count;
    };
    const took = {};
    for (const [name, [x1, z1, x2, z2]] of /** @type {[string, number[]][]} */ (Object.entries({ row: [-16, 0, 15, 0], heap: [-8, -8, 7, 7] }))) {
        for (const wall of [WALL, OURS]) {
            const start = Date.now(), found = [];
            t.fill(x1, 0, z1, x2, 7, z2, wall);
            const filled = Date.now();
            await t.wait(1);
            const next = Date.now();
            for (let i = 0; i < 6; i++) {
                found.push(wrong(x1, z1, x2, z2));
                await t.wait(i < 3 ? 3 : 20);
            }
            took[`${name} of ${wall}`] = { fill: filled - start, "first tick": next - filled, wrong: found };
            if (wall === OURS) t.equal(found[5], 0, `walls of a ${name} that never became right`);
            t.fill(x1, 0, z1, x2, 7, z2, "minecraft:air");
            await t.wait(5);
        }
    }
    t.log("milliseconds", took);
}, { alone: true, ticks: 600 });

test("walls at the end of the loaded land stay joined", async (t) => {
    // The land of a test ends some chunks away from its middle
    let x = 40;
    while (t.dimension.isChunkLoaded(t.at(x, 0, 0))) x++;
    const edge = x - 1;
    t.log("the land ends at", edge);
    t.set(edge, 0, 0, OURS, { [`${Q}east`]: "low", [`${Q}west`]: "none" });
    t.set(edge - 1, 0, 0, OURS);
    await t.wait(5);
    t.equal(looks(t, edge, 0, 0), "none low none low", "a wall beside land that isn't there");
}, { ticks: 400 });

test("what hangs on walls, and chests below them", async (t) => {
    const things = ["torch", "ladder", "stone_button", "lever", "rail", "redstone", "lantern", "white_carpet", "candle", "tripwire_hook", "bell", "oak_sign", "banner", "glow_lichen", "vine", "frame", "flower_pot", "snow_layer", "cake", "iron_door",
        "stone_pressure_plate", "amethyst_cluster", "pointed_dripstone", "oak_hanging_sign", "spore_blossom", "hanging_roots", "leaf_litter", "turtle_egg", "sea_pickle", "glow_berries", "weeping_vines", "twisting_vines"];
    const places = { Up: [0, 1, 0], North: [0, 0, -1], Down: [0, -1, 0] }, cases = Object.keys(places).flatMap((side) => things.map((thing) => [side, thing])), differ = [];
    await Promise.all([-30, -15, 0, 15, 30].map(async (x) => {
        const players = [0, 6].map((more) => t.player(x + more, 0, 0, { mode: GameMode.Creative }));
        await t.wait(10);
        for (let next = cases.shift(); next; next = cases.shift()) {
            const [side, thing] = next, [dx, dy, dz] = places[side];
            const hangs = await Promise.all(players.map(async (player, i) => {
                const at = x + i * 6;
                t.fill(at - 1, 0, 1, at + 1, 3, 3, "minecraft:air");
                t.set(at, 1, 2, i ? OURS : WALL);
                player.isSneaking = true;
                await put(t, player, new ItemStack(M + thing), [at, 1, 2], Direction[side], "south", side === "Up" ? 1 : 0.5);
                const { isAir, typeId, permutation } = t.block(at + dx, 1 + dy, 2 + dz);
                return isAir ? "" : `${typeId} ${JSON.stringify(permutation.getAllStates()).replace(/_age":\d+/, "")}`;
            }));
            // Put against a block from below, these stand on the ground below the wall of the game, and aren't put there at all below ours
            if (hangs[0] !== hangs[1] && !(!hangs[1] && side === "Down" && /glow_lichen|lantern|pointed_dripstone/.test(thing))) differ.push(`${thing} ${side}: ${hangs[1] || "nothing"} instead of ${hangs[0] || "nothing"}`);
        }
        for (const player of players) player.disconnect();
    }));
    for (const line of differ) t.log(line);
    t.fill(-31, 0, 1, 37, 3, 3, "minecraft:air");
    // This kind gives power while somebody looks into it
    const opens = {};
    for (const name of ["ferrite_brick_wall", "ferrite_tile_stairs", "ferrite_tile_slab", "ferrite_bricks"]) {
        opens[name] = (await Promise.all([twinOf(name), Q + name].map(async (type, i) => {
            const x = i * 8 - 4;
            t.set(x, 0, 2, "minecraft:trapped_chest", { "minecraft:cardinal_direction": "north" });
            t.set(x, 1, 2, type);
            const player = t.player(x, 0, 0);
            await t.wait(10);
            player.lookAtBlock(t.at(x, 0, 2));
            await t.wait(6);
            player.interactWithBlock(t.at(x, 0, 2), Direction.North);
            let most = 0;
            for (let k = 0; k < 8; k++) {
                await t.wait(1);
                most = Math.max(most, t.block(x, 0, 2).getRedstonePower() ?? 0);
            }
            player.stopInteracting();
            player.disconnect();
            await t.wait(5);
            return most > 0;
        }))).join("/");
    }
    t.log("chests below it open:", opens);
    for (const [name, both] of Object.entries(opens)) if (both.split("/")[0] !== both.split("/")[1]) differ.push(`a chest below ${name}: ${both}`);
    t.equal(differ.join("; "), "", "what is different");
}, { ticks: 2400 });

// ---- signals

test("the button is one of stone", async (t) => {
    const player = t.player(0, 0, 0), stone = `${M}polished_blackstone_button`, lasts = {};
    await t.wait(10);
    const isIn = (x) => (x ? state(t.block(x, 1, 2), "pressed") : t.block(x, 1, 2).permutation.getState("button_pressed_bit"));
    for (const [x, type] of /** @type {[number, string][]} */ ([[0, stone], [3, BUTTON]])) {
        t.set(x, 1, 3, `${Q}polished_ferrite`);
        t.set(x, 1, 4, "minecraft:redstone_lamp");
        t.set(x, 1, 2, type, type === BUTTON ? { "minecraft:block_face": "north" } : { facing_direction: 2 });
        player.teleport(t.at(x + 0.5, 0, 0.5));
        await t.wait(4);
        container(player).clearAll();
        player.interactWithBlock(t.at(x, 1, 2), Direction.North);
        await t.until(() => isIn(x), 10, `${type} goes in`);
        const start = system.currentTick;
        player.stopInteracting();
        await t.wait(4);
        t.equal(t.block(x, 1, 4).typeId, "minecraft:lit_redstone_lamp", `a lamp behind the block that ${type} is on`);
        await t.until(() => !isIn(x), 60, `${type} comes out again`);
        lasts[type] = system.currentTick - start;
        await t.wait(6);
        t.equal(t.block(x, 1, 4).typeId, "minecraft:redstone_lamp", "the lamp is off");
    }
    t.log("pressed for", lasts);
    t.near(lasts[BUTTON], lasts[stone], 2, "how long it stays in");
    // Arrows press buttons of wood only
    const pressed = {};
    for (const [x, type] of /** @type {[number, string][]} */ ([[0, stone], [3, BUTTON]])) {
        t.dimension.spawnEntity("minecraft:arrow", t.at(x + 0.5, 1.5, -2)).getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: 2 });
        for (let i = 0; i < 20; i++) { await t.wait(1); pressed[type] ||= isIn(x); }
    }
    t.equal(JSON.stringify(pressed), JSON.stringify({ [stone]: false, [BUTTON]: false }), "pressed by an arrow");
}, { ticks: 600 });

test("whoever holds a pan presses the button, and doesn't put the pan down", async (t) => {
    const PAN = `${Q}pan`, found = {};
    for (const [i, type] of [`${M}polished_blackstone_button`, `${M}stone_button`, `${Q}coffee_button`, BUTTON].entries()) {
        const x = i * 5 - 8, player = t.player(x, 0, 0);
        t.set(x, 1, 3, `${Q}polished_ferrite`);
        t.set(x, 1, 2, type, type.startsWith(Q) ? { "minecraft:block_face": "north" } : { facing_direction: 2 });
        const isIn = () => t.block(x, 1, 2).permutation.getState(type.startsWith(Q) ? `${Q}pressed` : "button_pressed_bit");
        for (const isSneaking of [false, true]) {
            player.isSneaking = isSneaking;
            await t.wait(6);
            await put(t, player, new ItemStack(PAN, 3), [x, 1, 2], Direction.North, "south");
            found[type] = [...found[type] ?? [], `${isIn() ? "pressed" : "not pressed"}, ${t.block(x, 1, 1).typeId === PAN ? "a pan in front of it" : "no pan"}, ${t.carried(player, PAN)} left`];
            t.set(x, 1, 1, "minecraft:air");
            await t.until(() => !isIn(), 60, `${type} comes out again`);
        }
    }
    t.log("a click, and one while sneaking", found);
    const [theirs, ...others] = Object.values(found).map((line) => line.join("; "));
    t.equal(theirs.split(";")[0], "pressed, no pan, 3 left", "the button of the game");
    others.forEach((line, i) => t.equal(line, theirs, Object.keys(found)[i + 1]));
}, { ticks: 900 });

test("one sees an earthquake on all of them", async (t) => {
    const floor = ["tuff", "tuff_slab", ...CUBES, ...SHAPES.filter((name) => !name.endsWith("wall")), "coffee_planks", "coffee_slab", "coffee_stairs", "coffee_log"].map((name) => (name.startsWith("tuff") ? M : Q) + name);
    const typeAt = (x, z) => floor[(x + 20 + (z + 20) * 5) % floor.length];
    for (let x = -12; x <= 12; x++) for (let z = -12; z <= 12; z++) t.set(x, 0, z, typeAt(x, z));
    t.player(0, 1, 7);
    await t.wait(20);
    t.spawn(`${Q}graze`, 0, 1, 0);
    await t.until(() => t.entities(`${Q}earthquake`).length, 200, "the ground moves");
    await t.wait(1);
    const seen = new Set(), quakes = t.entities(`${Q}earthquake`), { x: left, z: front } = t.relative(quakes[0].location);
    const places = [];
    for (let x = -5; x <= 5; x++) for (let z = -5; z <= 5; z++) if (Math.hypot(Math.max(Math.abs(x) - 0.5, 0), Math.max(Math.abs(z) - 0.5, 0)) <= 5.5) places.push([x, z]);
    for (const quake of quakes) places.forEach(([x, z], i) => Math.floor(quake.getProperty(`${Q}ground${Math.floor(i / 5)}`) / 22 ** (i % 5)) % 22 && seen.add(`${x},${z}`));
    // Farther away from where it landed nothing moves
    const still = places.filter(([x, z]) => Math.hypot(x - quakes[0].getProperty(`${Q}x`), z - quakes[0].getProperty(`${Q}z`)) < 5 && !seen.has(`${x},${z}`)).map(([x, z]) => typeAt(Math.floor(left) + x, Math.floor(front) + z));
    t.log(seen.size, "blocks move in", quakes.length, "looks");
    t.equal([...new Set(still)].sort().join(" "), "", "blocks that don't move");
});

test("the same things press the plate as one of the game", async (t) => {
    const places = [0, 8], result = {}, wrong = [];
    t.set(0, 0, 0, `${M}polished_blackstone_pressure_plate`);
    t.set(8, 0, 0, PLATE);
    for (const x of places) t.set(x, 0, 1, "minecraft:redstone_lamp");
    t.player(4, 0, 8, { mode: GameMode.Creative });
    const pressed = () => [t.block(0, 0, 0).permutation.getState("redstone_signal") > 0, state(t.block(8, 0, 0), "pressed")];
    /** Holds something on both plates. @param {string} what @param {(x: number) => any} make */
    const hold = async (what, make) => {
        let down = [], lamps = [];
        // Now and then something lands beside it, so a difference has to show three times
        for (let round = 0; round < 3 && (!round || down[0] !== down[1]); round++) {
            const visitors = places.map(make);
            down = [false, false];
            for (let i = 0; i < 24; i++) {
                visitors.forEach((visitor, k) => visitor.isValid && visitor.teleport(t.at(places[k] + 0.5, 0.05, 0.5)));
                await t.wait(1);
                pressed().forEach((is, k) => { down[k] ||= is; });
            }
            lamps = places.map((x) => t.block(x, 0, 1).typeId.includes("lit"));
            for (const visitor of visitors) if (visitor.typeId === "minecraft:player") visitor.disconnect(); else if (visitor.isValid) visitor.remove();
            await t.until(() => !pressed().includes(true), 60, `nothing is on the plates after ${what}`);
        }
        result[what] = `${down.join("/")} ${lamps.join("/")}`;
        if (down[0] !== down[1] || lamps[0] !== lamps[1]) wrong.push(`${what}: ${result[what]}`);
    };
    const entity = (type) => () => t.dimension.spawnEntity(type, t.at(0.5, 3, 5));
    for (const type of ["pig", "zombie", "xp_orb", "arrow", "snowball", "bat", "armor_stand", "minecart", "oak_boat", "boat", "tnt", "chicken", "iron_golem", "allay", "slime", "villager_v2", "ender_crystal"]) {
        try { await hold(type, entity(M + type)); } catch (error) { t.log(type, `${error}`); }
    }
    for (const type of ["iron_gremlin", "barista"]) await hold(type, entity(Q + type));
    await hold("an item", () => t.dimension.spawnItem(new ItemStack("minecraft:dirt"), t.at(0.5, 3, 5)));
    for (const mode of [GameMode.Creative, GameMode.Survival, GameMode.Spectator]) await hold(`a player in ${mode} mode`, () => t.player(4, 0, 12, { mode }));
    t.log("pressed, and a lamp beside it:", result);
    t.equal(`${result.pig}, ${result["an item"]}`, "true/true true/true, false/false false/false", "a pig and an item");
    t.equal(wrong.join("; "), "", "what presses the plate");
    // without ground
    for (const x of places) t.set(x, -1, 0, "minecraft:air");
    await t.wait(6);
    t.equal(`${t.block(8, 0, 0).typeId} ${t.dropped(PLATE)}`, "minecraft:air 1", "a plate without ground");
}, { ticks: 3000 });

/** All blocks of the house below and what they look like. */
const houseOf = (t) => [...new BlockVolume(t.at(-4, 0, -4), t.at(4, 3, 4)).getBlockLocationIterator()].map((at) => t.dimension.getBlock(at)).filter((block) => block.typeId.startsWith(Q))
    .map((block) => [block.typeId, JSON.stringify(block.permutation.getAllStates()), block.isWaterlogged].join(" "));

restartTest("a house and a button that is pressed are still there", async (t) => {
    const player = t.player(0, 0, 0);
    t.fill(-4, 0, -4, 4, 0, -4, OURS);
    t.fill(-4, 1, -4, 0, 1, -4, `${Q}ferrite_wall`);
    t.fill(-4, 0, -3, -4, 0, 4, `${Q}ferrite_tile_wall`);
    CUBES.forEach((name, i) => t.set(i - 3, 2, -2, Q + name, name === "ferrite_pillar" ? { "minecraft:block_face": "north" } : undefined));
    t.set(-2, 0, 0, `${Q}ferrite_tile_stairs`, { "minecraft:cardinal_direction": "north" });
    t.set(-2, 0, 1, `${Q}ferrite_tile_stairs`, { "minecraft:cardinal_direction": "west" });
    t.set(-2, 0, 3, `${Q}ferrite_tile_slab`, { [`${Q}double`]: true });
    t.block(4, 0, -4).setWaterlogged(true);
    t.set(0, 1, 3, `${Q}polished_ferrite`);
    t.set(0, 1, 4, "minecraft:redstone_lamp");
    t.set(3, 0, 3, PLATE);
    await t.wait(6);
    const house = houseOf(t);
    t.set(0, 1, 2, BUTTON, { "minecraft:block_face": "north" });
    await t.together();
    await t.wait(CLOSING - 12);
    await t.until(() => player.interactWithBlock(t.at(0, 1, 2), Direction.North) && state(t.block(0, 1, 2), "pressed"), 8, "the button goes in");
    return { house, button: state(t.block(0, 1, 2), "pressed") };
}, async (t, before) => {
    await t.wait(40);
    t.ok(before.house.length > 30, "there was no house");
    t.equal(state(t.block(0, 1, 2), "pressed"), false, "the button is still in");
    t.equal(t.block(0, 1, 4).typeId, "minecraft:redstone_lamp", "the lamp beside it");
    t.set(0, 1, 2, "minecraft:air");
    t.equal(houseOf(t).join("\n"), before.house.join("\n"), "the house");
});
