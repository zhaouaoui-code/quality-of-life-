// Dispensers throw sticks and bombs by themselves, but would only drop our TNT. Normal TNT comes out lit, so this does too.
import { world } from "@minecraft/server";
import { blockAt, tntExplodes } from "../lib/places.js";
import { add, dot, length, middle, minus, times } from "../lib/vectors.js";
import { TNT } from "./kinds.js";
import { FACING } from "./lighters.js";
import { light } from "./tnt.js";

world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid || entity.typeId !== "minecraft:item") return;
    const type = entity.getComponent("minecraft:item")?.itemStack.typeId;
    if (!type || !TNT.has(type) || !tntExplodes()) return;
    const { dimension } = entity;
    const front = findFront(entity);
    if (!front) return;
    entity.remove();
    light(dimension, front, type);
});

/** The place in front of the dispenser that this item just came out of, if it did. @param {import("@minecraft/server").Entity} item */
function findFront(item) {
    for (const [facing, way] of FACING.entries()) {
        const block = blockAt(item.dimension, minus(item.location, way));
        if (block?.typeId !== "minecraft:dispenser") continue;
        const { permutation } = block;
        if (permutation.getState("facing_direction") !== facing || !permutation.getState("triggered_bit")) continue;
        // Right in front of its mouth, and not just somewhere beside it
        const off = minus(item.location, middle(block.location));
        const along = dot(off, way);
        if (along < 0.5 || length(minus(off, times(way, along))) > 0.4) continue;
        const front = add(block.location, way);
        return { x: front.x + 0.5, y: front.y, z: front.z + 0.5 };
    }
    return undefined;
}
