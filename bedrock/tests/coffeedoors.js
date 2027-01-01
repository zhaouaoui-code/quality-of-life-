import { spawnSimulatedPlayer } from "@minecraft/server-gametest";
import { BlockTypes, Direction, EnchantmentType, GameMode, ItemStack, LiquidType, system } from "@minecraft/server";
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

// ---- recipes

test("X hold", async (t) => {
    let n = 0;
    for (const mode of [GameMode.Creative, GameMode.Survival]) for (const [what, item] of [["slab", undefined], ["log", "minecraft:iron_axe"]]) {
        for (const wood of [POPLAR, COFFEE]) {
            t.fill(-4, 0, 1, 6, 1, 2, "minecraft:air");
            t.fill(-4, 0, 2, 6, 0, 2, wood + what);
            const player = spawnSimulatedPlayer({ dimension: t.dimension, ...t.at(-3.5, 0, 0.5) }, `hold${n++}`, mode);
            await t.wait(10);
            player.setItem(new ItemStack(item ?? wood + what, item ? 1 : 32), 0, true);
            const look = (x) => player.lookAtLocation(t.at(x + 0.5, item ? 0.99 : 0.5, 2.4));
            look(-4);
            await t.wait(6);
            t.log("row", mode, wood + what, "at", t.at(0, 0, 2), "holds", player.getComponent("minecraft:inventory").container.getItem(0)?.typeId, "sees", player.getBlockFromViewDirection()?.block.location, "built", player.startBuild(0));
            const seen = [];
            for (let x = -4; x <= 6; x++) {
                player.teleport(t.at(x + 0.5, 0, 0.5));
                look(x);
                await t.wait(5);
                let changed = 0;
                for (let k = -4; k <= 6; k++) if (t.block(k, 0, 2).typeId !== wood + what || state(t.block(k, 0, 2), "double")) changed++;
                seen.push(changed);
            }
            player.stopBuild();
            t.log(mode, wood + what, seen.join(), "in front", t.count(-4, 0, 1, 6, 0, 1, wood + what));
            player.disconnect();
            await t.wait(10);
        }
    }
}, { ticks: 3000 });
