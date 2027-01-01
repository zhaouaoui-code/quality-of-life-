import { BlockTypes, Direction, EnchantmentType, GameMode, ItemStack, ItemTypes, LiquidType, system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const COFFEE = `${Q}coffee_`, POPLAR = `${M}poplar_`;
const LOG = `${COFFEE}log`, PLANKS = `${COFFEE}planks`, LEAVES = `${COFFEE}leaves`, SAPLING = `${COFFEE}sapling`, BERRIES = `${COFFEE}berries`;
const WAYS = { north: [0, -1, 180], east: [1, 0, -90], south: [0, 1, 0], west: [-1, 0, 90] };
const LEFT = { north: "west", west: "south", south: "east", east: "north" }, BACK = { north: "south", south: "north", east: "west", west: "east" };
// What vanilla stairs and doors call these ways
const STAIRS = { east: 0, west: 1, south: 2, north: 3 };
const TRAPDOOR = { east: 0, west: 1, south: 2, north: 3 };

const container = (player) => player.getComponent("minecraft:inventory").container;
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);

/** Lets a player look a way and use what is in a hand on the side of a block. */
async function put(t, player, item, place, face, way, height = 0.5) {
    const [x, y, z] = place;
    player.setItem(typeof item === "string" ? new ItemStack(item, 16) : item, 0, true);
    const eyes = player.getHeadLocation(), [dx, dz] = WAYS[way];
    player.lookAtLocation({ x: eyes.x + dx * 8, y: eyes.y, z: eyes.z + dz * 8 });
    await t.wait(4);
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(0, t.at(x, y, z), face, { x: 0.5, y: height, z: 0.5 });
        await t.wait(1);
    }
    player.stopInteracting();
    await t.wait(5);
    return used;
}
/** Uses a block with an empty hand. */
async function touch(t, player, x, y, z, face = Direction.Up) {
    container(player).setItem(player.selectedSlotIndex, undefined);
    await t.wait(6);
    const used = player.interactWithBlock(t.at(x, y, z), face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(6);
    return used;
}
/** Breaks a block and says how many ticks that took. */
async function mine(t, player, x, y, z, limit = 200) {
    const type = t.block(x, y, z).typeId;
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    const start = system.currentTick;
    player.breakBlock(t.at(x, y, z), Direction.Up);
    await t.until(() => t.block(x, y, z).typeId !== type, limit, `${type} breaks`);
    player.stopBreakingBlock();
    return system.currentTick - start;
}
const sweep = (t) => t.entities("minecraft:item").forEach((item) => item.remove());

/** Puts things into a crafter and lets it work. */
async function craft(t, x, z, things) {
    t.set(x, 0, z, "minecraft:crafter", { orientation: "north_up" });
    await t.wait(2);
    const at = t.at(x, 0, z);
    things.forEach((type, i) => type && t.dimension.runCommand(`replaceitem block ${at.x} ${at.y} ${at.z} slot.container ${i} ${type} 1 0`));
    await t.wait(2);
    t.set(x, 1, z, "minecraft:redstone_block");
    let found = [];
    for (let i = 0; i < 60 && !found.length; i++) {
        await t.wait(1);
        found = t.dimension.getEntities({ type: "minecraft:item", location: t.at(x + 0.5, 0, z - 1), maxDistance: 1.9 });
    }
    const made = found.map((entity) => entity.getComponent("minecraft:item").itemStack).map((stack) => `${stack.amount} ${stack.typeId}`).join();
    for (const entity of found) entity.remove();
    t.set(x, 1, z, "minecraft:air");
    t.set(x, 0, z, "minecraft:air");
    return made || "nothing";
}

const GRID = [0.1, 0.35, 0.65, 0.9];
/** What rays from all six sides meet in a block: how deep they get, as one text. */
function scan(t, x, y, z, includePassableBlocks = false) {
    const corner = t.at(x, y, z), made = [];
    for (const axis of ["x", "y", "z"]) {
        const [across, along] = ["x", "y", "z"].filter((one) => one !== axis);
        for (const sign of [1, -1]) {
            let line = "";
            for (const a of GRID) for (const b of GRID) {
                const from = { [axis]: corner[axis] + (sign > 0 ? -0.05 : 1.05), [across]: corner[across] + a, [along]: corner[along] + b };
                const hit = t.dimension.getBlockFromRay(from, { [axis]: sign, [across]: 0, [along]: 0 }, { maxDistance: 1, includePassableBlocks, includeLiquidBlocks: false });
                const inside = hit && hit.block.x === corner.x && hit.block.y === corner.y && hit.block.z === corner.z;
                // The end of a block is given as 16 for some blocks and as 0 for others
                line += inside ? (Math.round(hit.faceLocation[axis] * 16) % 16).toString(16) : ".";
            }
            made.push(line);
        }
    }
    return made.join("/");
}

/** What is solid in a block: how high endermites stand that fall on its four quarters, or how far they get when they are thrown into its lower half from all sides. */
async function solid(t, x, y, z, below = false) {
    const corner = t.at(x, y, z), made = [];
    /** @param {number[][]} places @param {number[]} [push] */
    const look = async (places, push) => {
        const mites = places.map(([dx, dy, dz]) => t.dimension.spawnEntity("minecraft:endermite", { x: corner.x + dx, y: corner.y + dy, z: corner.z + dz }));
        // They would walk away
        for (const mite of mites) mite.addEffect("minecraft:slowness", 100, { amplifier: 20, showParticles: false });
        if (push) for (const mite of mites) mite.applyImpulse({ x: push[0], y: 0, z: push[1] });
        await t.wait(push ? 6 : 12);
        for (const mite of mites) {
            const at = mite.location;
            made.push(push ? (push[0] ? at.x - corner.x : at.z - corner.z).toFixed(1) : Math.round((at.y - corner.y) * 16));
            mite.remove();
        }
    };
    if (below) {
        for (const push of [[1, 0], [-1, 0], [0, 1], [0, -1]]) await look([0.25, 0.75].map((lane) => (push[0] ? [0.5 - push[0] * 0.8, 0.01, lane] : [lane, 0.01, 0.5 - push[1] * 0.8])), push);
    } else await look([0.25, 0.75].flatMap((a) => [0.25, 0.75].map((b) => [a, 1.7, b])));
    return made.join(" ");
}
/** What is solid in two blocks that should be alike. Now and then an endermite goes its own way, so a difference has to show three times. */
async function bothSolid(t, a, b, below = false) {
    let found = [];
    for (let i = 0; i < 3 && (!i || found[0] !== found[1]); i++) found = await Promise.all([a, b].map((x) => solid(t, x, 0, 0, below)));
    return found;
}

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
test("doors, trapdoors and gates hear redstone while land with redstone on it is unloaded", async (t) => {
    // If that happens just when a block changes, the game never tells this block about redstone again
    const all = [], kinds = ["trapdoor", "fence_gate", "door"];
    for (let x = -30; x <= 30; x += 4) for (let z = -30; z <= 30; z += 5) all.push([x, z]);
    all.forEach(([x, z], i) => {
        setTwin(t, x, 0, z, kinds[i % 3] === "trapdoor" ? "bottom trapdoor" : `closed ${kinds[i % 3]}`, true);
        // For every second one the signal comes through a block
        if (i % 2) t.set(x, 0, z + 1, "minecraft:stone");
    });
    // Whether what gives power is heard
    const lamps = [-32, -24, -16, -8, 0, 8, 16, 24].map((x) => [x, 33]);
    for (const [x, z] of lamps) t.set(x, 0, z + 1, "minecraft:redstone_lamp");
    await t.wait(5);
    let over = false, unloaded = 0;
    const unload = async (lane) => {
        for (let n = 0; !over; n++) {
            const x = 60000 + lane * 20000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 wood${lane}_${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            for (let dx = -16; dx <= 16; dx += 4) {
                for (let dz = -16; dz <= 16 && t.dimension.isChunkLoaded(at(dx, dz)); dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                }
            }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove wood${lane}_${n}`);
            unloaded++;
            await t.wait(1 + n % 7);
        }
    };
    let traced = false;
    const at0 = [all[0][0], 0, all[0][1]];
    const lanes = [unload(0), unload(1), unload(2)], wrong = {};
    try {
        for (let round = 0; round < 30; round++) {
            for (const on of [true, false]) {
                all.forEach(([x, z], i) => {
                    if (i % 2) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
                    else t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
                });
                for (const [x, z] of lamps) t.set(x, 0, z, `${COFFEE}button`, { "minecraft:block_face": "up", [`${Q}pressed`]: on });
                await t.wait(40 + round % 3);
                if (on && !traced && state(t.block(...at0), "open") !== on) {
                    traced = true;
                    const line = [], look = () => { const b = t.block(...at0), c = t.block(at0[0], 0, at0[2] + 1); line.push(`${b.getRedstonePower()}/${c.getRedstonePower()}${state(b, "powered") ? "P" : ""}${state(b, "open") ? "O" : ""}`); };
                    for (let i = 0; i < 50; i++) { look(); await t.wait(1); }
                    t.log("round", round, "deaf:", line.join(" "));
                    line.length = 0;
                    setTwin(t, 40, 0, 0, "bottom trapdoor", true);
                    t.set(40, 0, 1, "minecraft:redstone_block");
                    for (let i = 0; i < 12; i++) { const b = t.block(40, 0, 0); line.push(`${b.getRedstonePower()}${state(b, "powered") ? "P" : ""}${state(b, "open") ? "O" : ""}`); await t.wait(1); }
                    t.log("a new one:", line.join(" "));
                    line.length = 0;
                    t.set(44, 0, 0, `${Q}resistor`, { [`${Q}axis`]: "x" }); t.set(44, 0, 1, "minecraft:stone"); t.set(44, 0, 2, "minecraft:lever", { lever_direction: "south", open_bit: true });
                    for (let i = 0; i < 12; i++) { const b = t.block(44, 0, 0); line.push(`${b.getRedstonePower()}${state(b, "powered") ? "P" : ""}${state(b, "open") ? "O" : ""}`); await t.wait(1); }
                    t.log("a new resistor:", line.join(" "));
                }
                const miss = (what) => { wrong[what] = (wrong[what] ?? 0) + 1; };
                all.forEach(([x, z], i) => { if (state(t.block(x, 0, z), "open") !== on) miss(`${kinds[i % 3]}${i % 2 ? " behind a stone" : ""}`); });
                for (const [x, z] of lamps) if ((t.block(x, 0, z + 1).typeId === "minecraft:lit_redstone_lamp") !== on) miss("button");
            }
        }
    } finally {
        over = true;
        await Promise.all(lanes);
    }
    for (const rest of [60, 200]) {
        await t.wait(rest);
        for (const on of [false, true]) {
            all.forEach(([x, z], i) => {
                if (i % 2) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
                else t.set(x, 0, z + 1, on ? "minecraft:redstone_block" : "minecraft:air");
            });
            await t.wait(45);
            t.log("after", rest, "without unloading:", all.filter(([x, z]) => state(t.block(x, 0, z), "open") !== on).length, "of", all.length, "wrong when", on);
        }
    }
    t.log("of", (all.length + lamps.length) * 60, "signals, while land was unloaded", unloaded, "times, these were missed:", wrong);
    t.equal(JSON.stringify(wrong), "{}", "signals missed");
}, { ticks: 4000 });

