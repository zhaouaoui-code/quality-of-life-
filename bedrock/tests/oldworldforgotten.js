// Somebody opens an old world once without the add-on, because neither the old one nor the new one is active. This is what docs/oldworlds.md warns of.
// release: 1d1f991ebd6dceefe5e5cd3cae311875aaf730c5
// opened: forgotten
import { ItemStack } from "@minecraft/server";
import { CLOSING, restartTest } from "./harness.js";
import { Q, ownItems } from "./oldthings.js";

const M = "minecraft:", BLOCKS = ["battery", "tesla_coil", "copper_wire", "chipped_obsidian", "smoke_tnt"];
restartTest("a world that was opened without the add-on", async (t) => {
    const stacks = [...ownItems().slice(0, 53), `${M}diamond`].map((type) => new ItemStack(type));
    for (let i = 0; i < 2; i++) {
        t.set(i * 2, 0, 0, `${M}barrel`);
        const { container } = t.block(i * 2, 0, 0).getComponent("minecraft:inventory");
        stacks.slice(i * 27, i * 27 + 27).forEach((stack, slot) => container.setItem(slot, stack));
    }
    BLOCKS.forEach((type, i) => t.set(i * 2, 0, 5, Q + type));
    t.spawn(`${Q}red_mushling`, 0, 0, 10).nameTag = "Old friend";
    await t.together();
    await t.wait(CLOSING);
}, async (t) => {
    await t.wait(40);
    const left = [0, 2].flatMap((x) => { const { container } = t.block(x, 0, 0).getComponent("minecraft:inventory"); return Array.from({ length: 27 }, (_, slot) => container.getItem(slot)?.typeId).filter(Boolean); });
    t.equal(left.join(), `${M}diamond`, "what is left in the chests");
    t.equal(BLOCKS.filter((type, i) => t.block(i * 2, 0, 5).typeId !== Q + type).join(), "", "blocks that are gone");
    t.ok(t.entities(`${Q}red_mushling`).some((one) => one.nameTag === "Old friend"), "the mushling is gone");
}, { times: 2 });
