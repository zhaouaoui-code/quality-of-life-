// Every block of the add-on at once: what holds on to it, and what is left of it when it goes.
import { BlockTypes, EntityDamageCause, EntityTypes, ItemStack, ItemTypes, system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const WAYS = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] }, BACK = { north: "south", south: "north", west: "east", east: "west" };
/** Everybody can build with these, or finds them. The others only exist for a moment while the land is made. */
const ours = () => BlockTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q) && !/_seed$/.test(id));

test("what fences, panes, bars and walls hold on to", async (t) => {
    const holders = ["oak_fence", "nether_brick_fence", "glass_pane", "iron_bars", "cobblestone_wall"].map((name) => M + name);
    // What they are like in the normal game
    const game = ["stone", "redstone_wire", "unpowered_repeater", "lectern", "lightning_rod", "hanging_roots", "fire", "tnt", "shroomlight", "anvil", "enchanting_table", "brewing_stand", "bell"].map((name) => M + name);
    const names = [...game, ...ours()], found = {};
    for (let at = 0; at < names.length; at += 120) {
        const now = names.slice(at, at + 120).map((name, i) => ({ name, x: (i % 12) * 6 - 33, z: Math.floor(i / 12) * 6 - 27 }));
        for (const { name, x, z } of now) holders.forEach((_, i) => t.set(x, i * 3, z, "minecraft:dirt"));
        for (const { name, x, z } of now) holders.forEach((holder, i) => {
            t.set(x, i * 3 + 1, z, name);
            for (const [dx, dz] of Object.values(WAYS)) t.set(x + dx, i * 3 + 1, z + dz, holder);
        });
        await t.wait(5);
        for (const { name, x, z } of now) found[name] = holders.map((holder, i) => {
            if (t.block(x, i * 3 + 1, z).typeId !== name) return "gone";
            return Object.entries(WAYS).filter(([way, [dx, dz]]) => {
                const states = t.block(x + dx, i * 3 + 1, z + dz).permutation.getAllStates();
                return ![undefined, false, "none"].includes(states[`minecraft:connection_${BACK[way]}`] ?? states[`wall_connection_type_${BACK[way]}`]);
            }).length;
        }).join(" ");
        clear(t, 0, 14);
        await t.wait(2);
    }
    const kinds = {}, wrong = [];
    for (const [name, held] of Object.entries(found)) {
        (kinds[held] ??= []).push(name.replace(Q, "").replace(M, "m:"));
        if (name.startsWith(Q) && held !== "gone gone gone gone gone" && held !== sidesOf(name)) wrong.push(`${name}: ${held}`);
    }
    for (const [held, those] of Object.entries(kinds)) t.log(held, "|", those.join(" "));
    t.equal(wrong.join("; "), "", "what they hold on to");
});
/** How many sides of a block hold a fence, one of nether bricks, a pane, bars and a wall. @param {string} name */
function sidesOf(name) {
    if (name.endsWith("_stairs")) return "1 1 1 1 1";
    if (name.endsWith("_gate")) return "2 2 2 2 2";
    if (name.endsWith("_fence")) return "4 0 0 0 0";
    if (name.endsWith("_wall")) return "0 0 4 4 4";
    // The first chip is missing at two of them
    if (name.endsWith("obsidian")) return "2 2 2 2 2";
    return /tnt$|log$|(coffee|ferrite)_(wood|planks|bricks|tiles|pillar)$|ferrite$|thermite$|heart$|battery$/.test(name) ? "4 4 4 4 4" : "0 0 0 0 0";
}

/** One fill can't take more than 32768 blocks. */
const clear = (t, from, to, type = "minecraft:air") => { for (let y = from; y <= to; y += 5) t.fill(-39, y, -37, 39, Math.min(y + 4, to), 39, type); };

/** How a block can go, and what is there then. */
const ENDS = {
    "filled with air": (t, x, y, z) => t.fill(x, y, z, x, y, z, "minecraft:air"),
    "replaced by stone": (t, x, y, z) => t.set(x, y, z, "minecraft:stone"),
    "destroyed by a command": (t, x, y, z) => { const a = t.at(x, y, z); t.dimension.runCommand(`setblock ${a.x} ${a.y} ${a.z} air destroy`); },
    "without its ground": (t, x, y, z) => t.set(x, y - 1, z, "minecraft:air"),
    "blown up": (t, x, y, z) => { t.dimension.createExplosion(t.at(x + 0.5, y + 0.5, z + 1.5), 4, { breaksBlocks: true }); },
    "in a flood": (t, x, y, z) => { t.set(x + 1, y, z, "minecraft:flowing_water"); },
    "in lava": (t, x, y, z) => { t.set(x + 1, y, z, "minecraft:flowing_lava"); },
    "covered with snow": (t, x, y, z) => { const a = t.at(x, y, z); try { t.dimension.runCommand(`setblock ${a.x} ${a.y} ${a.z} snow_layer`); } catch { /* not there */ } },
    "pushed": (t, x, y, z) => { t.set(x - 1, y, z, "minecraft:piston", { facing_direction: 4 }); t.set(x - 2, y, z, "minecraft:redstone_block"); },
};
/** Nothing at all may be left then. */
const IS_GONE = /air|stone|command|snow/;
for (const [how, end] of Object.entries(ENDS)) test(`what is left of every block ${how}`, async (t) => {
    // What the normal game does
    const game = ["redstone_wire", "oak_sapling", "wheat", "stone_button", "stone_pressure_plate", "torch", "trapdoor", "unpowered_repeater", "oak_leaves", "fire"].map((name) => M + name), wrong = [];
    const names = [...game, ...ours().filter((name) => !/pan_with_(little|much)|barista_post|gremlin_glow|burning_thermite/.test(name) || name.endsWith("little_gold"))], found = {};
    for (let at = 0; at < names.length; at += 24) {
        const now = names.slice(at, at + 24).map((name, i) => ({ name, x: (i % 6) * 12 - 30, z: Math.floor(i / 6) * 14 - 24 }));
        // What flows only runs to the nearest edge, if there is one
        if (how.startsWith("in ")) clear(t, 0, 0, "minecraft:grass_block");
        for (const { name, x, z } of now) {
            t.fill(x - 2, 0, z - 2, x + 2, 0, z + 2, "minecraft:grass_block");
            if (/corn_crop$|wheat$/.test(name)) t.set(x, 0, z, "minecraft:farmland");
            t.set(x, 1, z, name);
            if (name.endsWith("_door")) t.set(x, 2, z, name, { "minecraft:multi_block_part": 1 });
        }
        await t.wait(4);
        const before = now.map(({ x, z }) => `${t.block(x, 1, z).typeId}+${t.block(x, 2, z).typeId}`);
        for (const { x, z } of now) end(t, x, 1, z);
        await t.wait(how === "in lava" ? 90 : how === "in a flood" ? 60 : 30);
        now.forEach(({ name, x, z }, i) => {
            const all = [];
            for (let dx = -4; dx <= 4; dx++) for (let dy = -1; dy <= 3; dy++) for (let dz = -4; dz <= 4; dz++) {
                const { typeId } = t.block(x + dx, 1 + dy, z + dz);
                if (typeId.startsWith(Q) || typeId === name) all.push(`${typeId.replace(Q, "")}@${dx},${dy},${dz}`);
            }
            const around = t.dimension.getEntities({ location: t.at(x + 0.5, 1, z + 0.5), maxDistance: 5 }).map((e) => (e.typeId === "minecraft:item" ? `${e.getComponent("minecraft:item").itemStack.amount} ${e.getComponent("minecraft:item").itemStack.typeId}` : `ENTITY ${e.typeId}`).replace(Q, "")).filter((what) => !/grass|dirt|redstone_block|piston|seeds/.test(what)), short = name.replace(Q, "");
            if (name.startsWith(Q)) {
                // Only the block itself may still be there, or where a piston has pushed it. A door is there with both halves or not at all
                const at = how === "pushed" && !all.some((what) => what.endsWith("@0,0,0")) ? "1,0,0" : "0,0,0", itself = all.length ? `${short === "pan_with_metal" ? "pan" : short}@${at}` : "";
                const whole = itself && name.endsWith("_door") ? `${itself} ${short}@${at.replace(",0,", ",1,")}` : itself;
                if (all.join(" ") !== whole || (whole && IS_GONE.test(how)) || around.some((what) => what.startsWith("ENTITY") && !(how === "blown up" && /_tnt$/.test(name)))) wrong.push(`${short}: ${all.join(" ")} ${around.join(" ")}`);
            }
            found[short] = `${before[i].startsWith(name) ? "" : `(was ${before[i]}) `}${all.join(" ") || "nothing"} | ${around.join(", ") || "no items"}`;
        });
        clear(t, -3, -2, "minecraft:dirt");
        clear(t, -1, -1, "minecraft:grass_block");
        clear(t, 0, 8);
        for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 60, excludeTypes: ["minecraft:player"] })) entity.remove();
        await t.wait(3);
    }
    const kinds = {};
    for (const [name, left] of Object.entries(found)) (kinds[left.replaceAll(name, "IT")] ??= []).push(name);
    for (const [left, those] of Object.entries(kinds)) t.log(left, "<-", those.join(" "));
    t.equal(wrong.join("; "), "", "what stays behind");
}, { ticks: 900 });

// Whatever the add-on does wrong is written into the log, and then the run fails
test("who leaves in the middle of something, and everything that is gone at once", async (t) => {
    const items = ItemTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q)), mobs = EntityTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q));
    const WAYS_TO_GO = [
        // in the same tick in which they get it
        () => undefined,
        (player) => player.useItemInSlot(0),
        async (player) => { await t.wait(2); player.useItemInSlot(0); },
        async (player) => { await t.wait(2); player.useItemInSlot(0); await t.wait(1); player.stopUsingItem(); },
        async (player, cow) => { await t.wait(1); player.attackEntity(cow); },
        async (player, cow) => { await t.wait(2); player.attackEntity(cow); cow.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: player }); player.applyDamage(3, { cause: EntityDamageCause.entityAttack, damagingEntity: cow }); },
        async (player, cow, x, z) => { await t.wait(2); player.useItemInSlotOnBlock(0, t.at(x, -1, z)); },
        async (player, cow, x, z) => { player.isSneaking = true; await t.wait(2); player.jump(); player.useItemInSlotOnBlock(0, t.at(x, -1, z)); await t.wait(1); },
        async (player) => { await t.wait(1); player.selectedSlotIndex = 1; player.dropSelectedItem(); },
        async (player) => { await t.wait(2); player.kill(); },
    ];
    let count = 0, done = 0;
    const wrong = [];
    for (let at = 0; at < items.length * 2; at += 12) {
        await Promise.all(Array.from({ length: 12 }, async (_, i) => {
            const number = at + i, item = items[number % items.length], x = (i % 4) * 8 - 12, z = Math.floor(i / 4) * 8 - 8, go = WAYS_TO_GO[(number + Math.floor(number / items.length) * 3) % WAYS_TO_GO.length];
            const cow = t.spawn("minecraft:cow", x, 0, z + 1), player = t.player(x, 0, z, { name: `gone${count++}` });
            for (let slot = 0; slot < 9; slot++) player.getComponent("minecraft:inventory").container.setItem(slot, new ItemStack(slot % 2 ? items[(number + slot) % items.length] : item));
            try {
                t.wear(player, "Offhand", item);
            } catch {
                // Not everything goes there
            }
            try {
                await go(player, cow, x, z);
                done++;
            } catch (error) {
                wrong.push(`${item} ${error}`);
            }
            player.disconnect();
            cow.remove();
        }));
        await t.wait(1);
        for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 60, excludeTypes: ["minecraft:player"] })) entity.remove();
    }
    t.log(count, "players left,", done, "of them in the middle of something", wrong.slice(0, 5));
    for (const hurt of [false, true]) for (const [i, type] of mobs.entries()) {
        const mob = t.spawn(type, (i % 8) * 4 - 14, 0, Math.floor(i / 8) * 4 - 16);
        if (hurt) {
            await t.wait(1);
            if (!mob.isValid) continue;
            mob.applyDamage(1);
            mob.applyDamage(1000);
        }
        if (mob.isValid) mob.remove();
    }
    await t.wait(20);
    t.log(mobs.length, "kinds of entities were gone at once");
}, { ticks: 2400 });
