// Ferrite, iron ferrite, thermite and everything built of ferrite but buttons and pressure plates give nothing to somebody without the right pickaxe. Loot tables could ask for the tool as well, but then explosions wouldn't drop anything either.
import { system, world } from "@minecraft/server";

const NEEDS_PICKAXE = /^quality_of_life:(thermite|\w*ferrite\w*(?<!_button|_plate))$/;
/** Too soft for iron. */
const SOFT = ["minecraft:wooden_tier", "minecraft:golden_tier"];

/** What was just broken for nothing. @type {{type: string, x: number, y: number, z: number, tick: number}[]} */
let wasted = [];

/** @param {string} type @param {import("@minecraft/server").ItemStack | undefined} tool */
const isRight = (type, tool) => tool !== undefined && tool.hasTag("minecraft:is_pickaxe") && (type !== "quality_of_life:iron_ferrite" || !SOFT.some((tier) => tool.hasTag(tier)));

world.beforeEvents.playerBreakBlock.subscribe(({ block, itemStack }) => {
    const { typeId: type } = block;
    if (!NEEDS_PICKAXE.test(type) || isRight(type, itemStack)) return;
    wasted = wasted.filter(({ tick }) => tick >= system.currentTick - 1);
    wasted.push({ type, ...block.location, tick: system.currentTick });
});

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!wasted.length || !entity.isValid || entity.typeId !== "minecraft:item") return;
    const type = entity.getComponent("minecraft:item")?.itemStack.typeId, { x, y, z } = entity.location;
    const isWasted = wasted.some((broken) => broken.type === type && broken.tick >= system.currentTick - 1 && Math.abs(x - broken.x - 0.5) < 1 && Math.abs(y - broken.y - 0.5) < 1 && Math.abs(z - broken.z - 0.5) < 1);
    if (isWasted) entity.remove();
});
