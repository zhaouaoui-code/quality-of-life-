// The blocks for building that are made of ferrite.
import { BlockTypes, GameMode } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", WALL = `${M}cobblestone_wall`, OURS = "quality_of_life:ferrite_brick_wall";
const WAYS = { north: [0, -1], east: [1, 0], south: [0, 1], west: [-1, 0] };

/** How a wall of the game looks, such as "low - tall - post". */
function looks(t, x, y, z) {
    const states = t.block(x, y, z).permutation.getAllStates();
    return [...Object.keys(WAYS).map((way) => (states[`wall_connection_type_${way}`] ?? states[`quality_of_life:${way}`] ?? "?").replace("short", "low")), states.wall_post_bit || states["quality_of_life:post"] ? "post" : ""].join(" ");
}
/** Writes long lists into the log in several lines. */
function tell(t, game, ours) {
    const groups = {};
    for (const [name, made] of Object.entries(game)) (groups[made === ours[name] ? made : `OURS IS ${ours[name]} INSTEAD OF ${made}`] ??= []).push(name.slice(10));
    for (const [what, names] of Object.entries(groups)) for (let i = 0; i < names.length; i += 60) t.log(`${what} (${names.length}):`, names.slice(i, i + 60).join(" "));
}
const LEFT_OUT = /air$|water$|lava$|portal|fire$|command_block|structure|jigsaw|light_block|^minecraft:(sand|red_sand|gravel|.*concrete_powder|anvil|chipped_anvil|damaged_anvil|dragon_egg|moving_block|element.*|client_request.*|reserved.*|info_update.*|unknown|invisible.*|allow|deny|border_block|camera|underwater_torch)$/;
const all = () => BlockTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(M) && !LEFT_OUT.test(id));

test("study: what walls hold on to", async (t) => {
    const groups = {}, others = {}, names = all().flatMap((id) => [[id, WALL], [id, OURS]]);
    t.log(names.length / 2, "blocks");
    t.fill(-39, -1, -39, 0, -1, 39, "minecraft:stone");
    t.fill(1, -1, -39, 39, -1, 39, "minecraft:stone");
    while (names.length) {
        const now = [];
        for (let x = -36; x <= 36; x += 4) for (let z = -36; z <= 36; z += 4) {
            const [name, wall] = names.shift() ?? [];
            if (!name) break;
            now.push([name, x, z, wall]);
            t.set(x, 0, z, wall);
        }
        await t.wait(2);
        for (const [name, x, z] of now) try { t.set(x + 1, 0, z, name); t.set(x, 0, z + 1, name); } catch { /* it can't stand there */ }
        await t.wait(5);
        for (const [name, x, z, wall] of now) ((wall === WALL ? groups : others)[name] = t.block(x + 1, 0, z).typeId === name ? looks(t, x, 0, z) : "gone");
        t.fill(-39, 0, -39, 0, 1, 39, "minecraft:air");
        t.fill(1, 0, -39, 39, 1, 39, "minecraft:air");
        for (const item of t.entities("minecraft:item")) item.remove();
        await t.wait(1);
    }
    tell(t, groups, others);
}, { ticks: 1200 });

test("study: what is above walls", async (t) => {
    const groups = {}, others = {}, names = all().flatMap((id) => [[id, WALL], [id, OURS]]);
    while (names.length) {
        const now = [];
        for (let x = -36; x <= 36; x += 4) for (let z = -35; z <= 35; z += 5) {
            const [name, wall] = names.shift() ?? [];
            if (!name) break;
            now.push([name, x, z, wall]);
            for (const dz of [-1, 0, 1]) t.set(x, 0, z + dz, wall);
        }
        await t.wait(2);
        for (const [name, x, z] of now) try { t.set(x, 1, z, name); } catch { /* it can't stand there */ }
        await t.wait(5);
        for (const [name, x, z, wall] of now) ((wall === WALL ? groups : others)[name] = t.block(x, 1, z).typeId === name ? looks(t, x, 0, z) : "gone");
        t.fill(-39, 0, -39, 0, 2, 39, "minecraft:air");
        t.fill(1, 0, -39, 39, 2, 39, "minecraft:air");
        for (const item of t.entities("minecraft:item")) item.remove();
        await t.wait(1);
    }
    tell(t, groups, others);
}, { ticks: 1200 });

test("study: what parts of blocks above walls do", async (t) => {
    const made = {}, above = {
        air: [["air"]], post: [[WALL]], "wall to the north": [[WALL], [WALL, 0, -1]], "straight wall": [[WALL], [WALL, 0, -1], [WALL, 0, 1]], "straight wall across": [[WALL], [WALL, 1, 0], [WALL, -1, 0]],
        "fence to the north": [["oak_fence"], ["oak_fence", 0, -1]], "fence across": [["oak_fence"], ["oak_fence", 1, 0], ["oak_fence", -1, 0]], "pane to the north": [["glass_pane"], ["glass_pane", 0, -1]], "bars across": [["iron_bars"], ["iron_bars", 1, 0], ["iron_bars", -1, 0]],
        "gate north": [["oak_fence_gate", 0, 0, { "minecraft:cardinal_direction": "north" }]], "gate east": [["oak_fence_gate", 0, 0, { "minecraft:cardinal_direction": "east" }]],
        "slab bottom": [["oak_slab"]], "slab top": [["oak_slab", 0, 0, { "minecraft:vertical_half": "top" }]],
        ...Object.fromEntries([0, 1, 2, 3].flatMap((way) => [false, true].map((down) => [`stairs ${way} ${down ? "top" : "bottom"}`, [["oak_stairs", 0, 0, { weirdo_direction: way, upside_down_bit: down }]]]))),
        ...Object.fromEntries([0, 1, 2, 3].flatMap((way) => [false, true].map((open) => [`trapdoor ${way} ${open}`, [["trapdoor", 0, 0, { direction: way, open_bit: open }]]]))),
        "trapdoor top": [["trapdoor", 0, 0, { upside_down_bit: true }]],
        "coffee planks": [["quality_of_life:coffee_planks"]], "coffee slab": [["quality_of_life:coffee_slab"]], "coffee slab top": [["quality_of_life:coffee_slab", 0, 0, { "minecraft:vertical_half": "top" }]], "coffee fence": [["quality_of_life:coffee_fence"]],
        "coffee stairs top": [["quality_of_life:coffee_stairs", 0, 0, { "minecraft:vertical_half": "top" }]], "coffee stairs": [["quality_of_life:coffee_stairs"]],
        torch: [["torch"]], lantern: [["lantern"]], carpet: [["white_carpet"]], button: [["stone_button", 0, 0, { facing_direction: 1 }]], plate: [["stone_pressure_plate"]], snow: [["snow_layer"]], "two walls high": [[WALL], [WALL, 0, -1], [WALL, 0, 1], [WALL, 0, 0, undefined, 2]],
    };
    const shapes = { alone: [], north: [[0, -1]], straight: [[0, -1], [0, 1]], corner: [[0, -1], [1, 0]], three: [[0, -1], [0, 1], [1, 0]], all: Object.values(WAYS) };
    for (const [what, blocks] of Object.entries(above)) {
        const line = [];
        for (const [i, [shape, around]] of Object.entries(shapes).entries()) {
            const x = i * 6 - 18;
            for (const [z, wall] of [[-8, WALL], [8, OURS]]) for (const [dx, dz] of [[0, 0], ...around]) t.set(x + dx, 0, z + dz, wall);
            for (const [type, dx = 0, dz = 0, states = undefined, up = 1] of /** @type {any[]} */ (blocks)) for (const z of [-8, 8]) t.set(x + dx, up, z + dz, type.includes(":") ? type : M + type, states);
            line.push([shape, x]);
        }
        await t.wait(5);
        made[what] = line.map(([shape, x]) => [shape, looks(t, Number(x), 0, -8), looks(t, Number(x), 0, 8)]).map(([shape, game, ours]) => `${shape}: ${game}${game === ours ? "" : ` OURS ${ours}`}`).join(" | ");
        t.log(what, "->", made[what]);
        t.fill(-20, 0, -12, 20, 3, 12, "minecraft:air");
        await t.wait(1);
    }
}, { ticks: 900 });

const GRID = [0.1, 0.3, 0.33, 0.5, 0.66, 0.7, 0.9];
function scan(t, x, y, z, includePassableBlocks = false) {
    const corner = t.at(x, y, z), made = [];
    for (const axis of ["x", "y", "z"]) {
        const [across, along] = ["x", "y", "z"].filter((one) => one !== axis);
        let line = "";
        for (const a of GRID) for (const b of GRID) {
            const from = { [axis]: corner[axis] + 1.05, [across]: corner[across] + a, [along]: corner[along] + b };
            const hit = t.dimension.getBlockFromRay(from, { [axis]: -1, [across]: 0, [along]: 0 }, { maxDistance: 1, includePassableBlocks, includeLiquidBlocks: false });
            const inside = hit && hit.block.x === corner.x && hit.block.y === corner.y && hit.block.z === corner.z;
            line += inside ? (Math.round(hit.faceLocation[axis] * 16) % 16).toString(16) : ".";
        }
        made.push(`${axis} ${line}`);
    }
    return made.join("/");
}

test("study: how big walls are", async (t) => {
    t.player(0, 0, 14, { mode: GameMode.Creative });
    await t.wait(10);
    for (const [what, around, cover] of [["post", [], false], ["north", [[0, -1]], false], ["straight", [[0, -1], [0, 1]], false], ["straight tall", [[0, -1], [0, 1]], true], ["corner", [[0, -1], [1, 0]], false], ["all", Object.values(WAYS), false], ["all tall", Object.values(WAYS), true]]) {
        t.set(0, 0, 0, WALL);
        for (const [dx, dz] of /** @type {number[][]} */ (around)) t.set(dx, 0, dz, WALL);
        if (cover) t.set(0, 1, 0, "minecraft:stone");
        await t.wait(3);
        t.log(what, looks(t, 0, 0, 0), "tapped", scan(t, 0, 0, 0, true), "solid", scan(t, 0, 0, 0));
        // How high somebody stands on it who falls on it
        const places = [0.05, 0.2, 0.28, 0.34, 0.5, 0.66, 0.72, 0.8, 0.95], heights = [];
        if (!cover) for (const a of places) {
            const mites = places.map((b) => t.dimension.spawnEntity("minecraft:endermite", t.at(a, 1.8, b)));
            for (const mite of mites) mite.addEffect("minecraft:slowness", 100, { amplifier: 20, showParticles: false });
            await t.wait(14);
            heights.push(mites.map((mite) => { const y = Math.round(t.relative(mite.location).y * 16).toString(36); mite.remove(); return y; }).join(""));
        }
        t.log(what, "feet at, from west to east, each from north to south", heights.join(" "));
        t.fill(-2, 0, -2, 2, 2, 2, "minecraft:air");
        await t.wait(2);
    }
}, { ticks: 1500 });
