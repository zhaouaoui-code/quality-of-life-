import { Direction, ItemStack } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const S = `${Q}obsidian_shuriken`;

test("chipping obsidian", async (t) => {
    const p = t.player(0, 0, 0);
    t.set(0, 0, 2, "minecraft:obsidian");
    p.setItem(new ItemStack(`${Q}obsidian_chipper`), 0, true);
    await t.wait(5);
    t.log("use on block", p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North), t.block(0, 0, 2).typeId);
    await t.wait(3);
    t.log("state", t.block(0, 0, 2).permutation.getAllStates(), "chips", t.dropped(`${Q}obsidian_chip`), t.block(0, 0, 2).typeId);
    for (let i = 0; i < 40 && t.block(0, 0, 2).typeId !== "minecraft:air"; i++) { p.useItemInSlotOnBlock(0, t.at(0, 0, 2), Direction.North); await t.wait(3); }
    t.log("after", t.block(0, 0, 2).typeId, "chips", t.dropped(`${Q}obsidian_chip`) + t.carried(p, `${Q}obsidian_chip`), "damage", t.held(p).getComponent("minecraft:durability").damage);
});

test("look: mining obsidian and chipped obsidian", async (t) => {
    for (const { x, type, states } of [{ x: 0, type: "minecraft:obsidian" }, { x: 6, type: `${Q}chipped_obsidian`, states: { [`${Q}chips`]: 3 } }]) {
        const p = t.player(x, 0, 0);
        t.set(x, 0, 2, type, states);
        p.setItem(new ItemStack("minecraft:diamond_pickaxe"), 0, true);
        await t.wait(5);
        p.lookAtBlock(t.at(x, 0, 2));
        t.log(type, "starts", p.breakBlock(t.at(x, 0, 2), Direction.North));
        let n = 0;
        while (n < 400 && t.block(x, 0, 2).typeId !== "minecraft:air") { await t.wait(1); n++; }
        t.log(type, "took", n, "ticks; dropped", t.entities("minecraft:item").map((e) => `${e.getComponent("minecraft:item").itemStack.typeId} x${e.getComponent("minecraft:item").itemStack.amount}`));
    }
}, { ticks: 900 });

test("look: a thrown shuriken", async (t) => {
    const p = t.player(0, 0, -10);
    t.fill(-3, 0, 6, 3, 4, 6, "minecraft:stone");
    p.setItem(new ItemStack(S, 3), 0, true);
    p.lookAtBlock(t.at(0, 1, 6));
    await t.wait(5);
    t.log("use", p.useItemInSlot(0), "left", t.held(p)?.amount);
    for (let i = 0; i < 20; i++) {
        const [one] = t.entities(S);
        if (one) t.log(i, "at", t.relative(one.location), "velocity", one.getVelocity(), "stuck", one.getProperty(`${Q}stuck`));
        await t.wait(1);
    }
    t.log("again", p.useItemInSlot(0), "left", t.held(p)?.amount);
    await t.wait(40);
    t.log("after the cooldown", p.useItemInSlot(0), "left", t.held(p)?.amount, "cooldown", p.getItemCooldown("quality_of_life_shuriken"));
    await t.wait(40);
    t.log("there", t.entities(S).map((e) => [t.relative(e.location), e.getProperty(`${Q}stuck`)]));
    t.fill(-3, 0, 6, 3, 4, 6, "minecraft:air");
    await t.wait(20);
    t.log("wall gone", t.entities(S).map((e) => [t.relative(e.location), e.getProperty(`${Q}stuck`)]));
});

test("look: a shuriken hits somebody", async (t) => {
    const p = t.player(0, 0, -6);
    const cow = t.spawn("minecraft:cow", 0, 0, 0);
    await t.wait(5);
    for (let n = 0; n < 4; n++) {
        cow.teleport(t.at(0.5, 0, 0.5));
        cow.clearVelocity();
        cow.getComponent("minecraft:health").resetToMaxValue();
        p.setItem(new ItemStack(S, 3), 0, true);
        p.lookAtEntity(cow);
        await t.wait(4);
        p.useItemInSlot(0);
        for (let i = 0; i < 12; i++) {
            await t.wait(1);
            const [one] = t.entities(S);
            if (i % 2 === 1) t.log(n, i, "cow", t.health(cow), one && [t.relative(one.location), one.getVelocity(), one.getProperty(`${Q}stuck`)]);
        }
        await t.wait(30);
        for (const e of t.entities(S)) { t.log("lies at", t.relative(e.location), e.getProperty(`${Q}stuck`)); e.remove(); }
    }
}, { ticks: 500 });

test("look: glass and vines", async (t) => {
    const p = t.player(0, 0, -6);
    for (const z of [0, 2, 4, 6, 8, 10]) t.fill(-1, 0, z, 1, 3, z, "minecraft:glass");
    t.set(0, 1, -2, "minecraft:oak_log");
    t.set(0, 1, -2, "minecraft:air");
    p.setItem(new ItemStack(S, 3), 0, true);
    p.lookAtLocation(t.at(0.5, 1.9, 10));
    await t.wait(5);
    p.useItemInSlot(0);
    for (let i = 0; i < 20; i++) { const [one] = t.entities(S); if (one) t.log(i, t.relative(one.location), one.getVelocity()); await t.wait(1); }
    t.log("panes left", [0, 2, 4, 6, 8, 10].map((z) => t.count(-1, 0, z, 1, 3, z, "minecraft:glass")));
});

const count = (container) => {
    let n = 0;
    for (let i = 0; i < container.size; i++) n += container.getItem(i)?.amount ?? 0;
    return n;
};

// One thing after the other: the server broke down somewhere in here.
test("look: the pouch", async (t) => {
    const p = t.player(0, 0, 0);
    await t.wait(5);
    const slots = p.getComponent("minecraft:inventory").container;
    const pouch = new ItemStack(`${Q}shuriken_pouch`);
    const inside = pouch.getComponent("minecraft:inventory").container;
    for (let i = 0; i < 7; i++) inside.addItem(new ItemStack(S, 3));
    t.log("full", count(inside), inside.weight);
    slots.setItem(5, pouch);
    t.log("put into slot 5");
    await t.wait(2);
    const again = slots.getItem(5);
    t.log("read", again.typeId);
    const its = again.getComponent("minecraft:inventory").container;
    t.log("its size", its.size, its.isValid);
    t.log("its count", count(its));
    its.setItem(0);
    t.log("one slot taken out", count(its), "in the slot without putting it back", count(slots.getItem(5).getComponent("minecraft:inventory").container));
    slots.setItem(5, again);
    await t.wait(2);
    t.log("after putting it back", count(slots.getItem(5).getComponent("minecraft:inventory").container));
    const other = new ItemStack(`${Q}shuriken_pouch_filled`);
    const into = other.getComponent("minecraft:inventory").container;
    for (let i = 0; i < its.size; i++) into.setItem(i, its.getItem(i));
    t.log("copied", count(into));
    slots.setItem(6, other);
    await t.wait(2);
    t.log("slot 6", count(slots.getItem(6).getComponent("minecraft:inventory").container));
    p.selectedSlotIndex = 5;
    await t.wait(25);
    const held = slots.getItem(5);
    t.log("held for a second", held.typeId, count(held.getComponent("minecraft:inventory").container));
    for (let n = 0; n < 3; n++) {
        t.log("use", p.useItemInSlot(5));
        await t.wait(3);
        const now = slots.getItem(5);
        t.log("now", now.typeId, count(now.getComponent("minecraft:inventory").container), "flying", t.entities(S).length, "items", t.entities("minecraft:item").length);
        await t.wait(35);
    }
}, { ticks: 400, alone: true });
