import { Direction, EquipmentSlot, ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const S = `${Q}obsidian_shuriken`;

/** The components of an item are gone as soon as nobody holds the item itself. */
const wornDown = (stack) => stack.getComponent("minecraft:durability").damage;

test("chipping obsidian", async (t) => {
    const p = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:obsidian");
    p.setItem(new ItemStack(`${Q}obsidian_chipper`), 0, true);
    await t.wait(5);
    t.log("use on block", p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North), t.block(0, 0, 2).typeId);
    await t.wait(3);
    t.log("state", t.block(0, 0, 2).permutation.getAllStates(), "chips", t.dropped(`${Q}obsidian_chip`), t.block(0, 0, 2).typeId);
    for (let i = 0; i < 40 && t.block(0, 0, 2).typeId !== "minecraft:air"; i++) { p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North); await t.wait(3); }
    t.log("after", t.block(0, 0, 2).typeId, "chips", t.dropped(`${Q}obsidian_chip`) + t.carried(p, `${Q}obsidian_chip`), "damage", wornDown(t.held(p)));
});

const count = (container) => {
    let n = 0;
    for (let i = 0; i < container.size; i++) n += container.getItem(i)?.amount ?? 0;
    return n;
};

test("look: how wide projectiles hit", async (t) => {
    let z = -18;
    for (const kind of ["try_big", "try_middle", "try_small"]) {
        const hits = [];
        for (const off of [0, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9]) {
            const cow = t.spawn("minecraft:cow", 0, 0, z);
            cow.addEffect("slowness", 400, { amplifier: 20 });
            await t.wait(3);
            const at = cow.location;
            const one = t.dimension.spawnEntity(/** @type {any} */ (Q + kind), { x: at.x - 4, y: at.y + 0.8, z: at.z + off });
            one.getComponent("minecraft:projectile").shoot({ x: 1.75, y: 0, z: 0 });
            await t.wait(8);
            hits.push([off, t.health(cow)]);
            one.remove();
            cow.remove();
        }
        t.log(kind, "cow's health for each distance from its middle", hits);
        // through a hole of one block
        t.fill(6, 0, z - 2, 6, 3, z + 2, "minecraft:stone");
        t.set(6, 1, z, "minecraft:air");
        const through = [];
        for (const y of [1.02, 1.3, 1.5, 1.7, 1.9]) {
            const one = t.dimension.spawnEntity(/** @type {any} */ (Q + kind), t.at(3, y, z + 0.5));
            one.getComponent("minecraft:projectile").shoot({ x: 1.75, y: 0, z: 0 });
            await t.wait(5);
            through.push([y, +(t.relative(one.location).x).toFixed(2), +(t.relative(one.location).y).toFixed(2)]);
            one.remove();
        }
        t.log(kind, "through a hole from 1 to 2 at x 6: height, x, y", through);
        t.fill(6, 0, z - 2, 6, 3, z + 2, "minecraft:air");
        z += 10;
    }
}, { ticks: 600 });

/** Tries one thing after the other and says what came out. */
const attempt = (t, what, action) => { try { t.log(what, "->", action()); } catch (error) { t.log(what, "!!", String(error)); } };

for (const [kind, thing] of [["minecraft:bundle", "minecraft:cobblestone"], [`${Q}shuriken_pouch`, S]]) test(`look: what is in a ${kind}`, async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const slots = p.getComponent("minecraft:inventory").container;
    /** @type {any} */
    let stack;
    /** @type {any} */
    let inside;
    const open = (slot) => { stack = slots.getItem(slot); inside = stack.getComponent("minecraft:inventory").container; return count(inside); };
    slots.setItem(5, new ItemStack(kind));
    await t.wait(1);
    attempt(t, "fresh", () => open(5));
    attempt(t, "add 3", () => inside.addItem(new ItemStack(thing, 3))?.amount);
    attempt(t, "the same", () => count(inside));
    attempt(t, "read again in the same tick", () => open(5));
    await t.wait(2);
    attempt(t, "read again later", () => open(5));
    attempt(t, "add 3 and put back", () => { inside.addItem(new ItemStack(thing, 3)); slots.setItem(5, stack); return open(5); });
    await t.wait(2);
    attempt(t, "read later", () => open(5));
    attempt(t, "slot amount = 1", () => { inside.getSlot(0).amount = 1; return [count(inside), open(5)]; });
    attempt(t, "getSlot.setItem(undefined)", () => { inside.getSlot(0).setItem(undefined); return [count(inside), open(5)]; });
    attempt(t, "add 2", () => { inside.addItem(new ItemStack(thing, 2)); return [count(inside), open(5)]; });
    attempt(t, "setItem(0)", () => { inside.setItem(0); return [count(inside), open(5)]; });
    attempt(t, "clearAll", () => { inside.clearAll(); return [count(inside), open(5)]; });
    attempt(t, "add 3 again", () => { inside.addItem(new ItemStack(thing, 3)); return [count(inside), open(5)]; });
    attempt(t, "moveItem to slot 6", () => { slots.moveItem(5, 6, slots); return open(6); });
    await t.wait(2);
    attempt(t, "later", () => open(6));
    attempt(t, "transferItem out of it", () => { inside.transferItem(0, slots); return [count(inside), open(6), t.carried(p, thing)]; });
    attempt(t, "add 2 once more", () => { inside.addItem(new ItemStack(thing, 2)); return [count(inside), open(6)]; });
    p.selectedSlotIndex = 6;
    await t.wait(1);
    const equipment = p.getComponent("minecraft:equippable");
    attempt(t, "as equipment", () => { stack = equipment.getEquipment(EquipmentSlot.Mainhand); inside = stack.getComponent("minecraft:inventory").container; return count(inside); });
    attempt(t, "setEquipment", () => { equipment.setEquipment(EquipmentSlot.Mainhand, stack); return open(6); });
    attempt(t, "another stack that is filled before it is put down", () => { const other = new ItemStack(kind); const c = other.getComponent("minecraft:inventory").container; c.addItem(new ItemStack(thing, 3)); slots.setItem(7, other); return [count(c), open(7)]; });
    attempt(t, "use", () => p.useItemInSlot(6));
    await t.wait(4);
    attempt(t, "after use", () => [open(6), "lying around", t.dropped(thing), "flying", t.entities(S).length]);
    attempt(t, "components", () => stack.getComponents().map((c) => c.typeId));
}, { ticks: 300, alone: true });
