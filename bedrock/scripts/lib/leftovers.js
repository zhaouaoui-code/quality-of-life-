import { system, world } from "@minecraft/server";
import { TESTING } from "./testing.js";

/** @typedef {import("@minecraft/server").Entity} Entity */

/**
 * Removes things that were still flying when the world was closed or their land was unloaded, because nobody knows any more whose they are.
 * @param {string} type @param {Map<string, unknown>} known those that fly right now, by their id
 */
export function removeLeftovers(type, known) {
    /** @param {Entity} entity */
    const check = (entity) => {
        if (entity.isValid && entity.typeId === type && !known.has(entity.id)) entity.remove();
    };
    world.afterEvents.entityLoad.subscribe(({ entity }) => check(entity));
    world.afterEvents.worldLoad.subscribe(() => {
        for (const id of ["overworld", "nether", "the_end"]) world.getDimension(id).getEntities({ type }).forEach(check);
    });
    // To see whether those that got lost in another way are gone in the end.
    if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id }) => {
        if (id === "quality_of_life:forget_flying") known.clear();
    }, { namespaces: ["quality_of_life"] });
}
