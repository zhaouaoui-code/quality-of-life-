// The command /quality_of_life:cornmaze brings a player to the nearest corn maze, in front of its entrance.
import { system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { addWay, findGround } from "../lib/buildings.js";
import { AT_ONCE, slowly } from "../lib/slowly.js";
import { stayAt } from "../lib/staying.js";
import { visited } from "./growing.js";
import { isFree } from "./lost.js";
import { isMaze, recall, villagesAround } from "./villages.js";

/** @typedef {import("@minecraft/server").Player} Player */

const NAME = "cornmaze";
/** How far it looks, and in how wide rings. */
const RADIUS = 16384, RING = 1024;

/** The nearest maze. It grows first if nobody was there yet. @param {{x: number, z: number}} from @param {string} asker the id of the player who asked */
async function find(from, asker) {
    for (let far = RING; far <= RADIUS; far += RING) {
        for (const village of await slowly(villagesAround(from, far, far - RING), AT_ONCE)) {
            const known = recall(village), maze = isMaze(known) ? known : known === null ? null : await visited(village, undefined, undefined, asker);
            if (maze) return maze;
        }
    }
    return undefined;
}

/** @param {Player} player @param {Promise<void>} others those who asked earlier */
async function bring(player, others) {
    const texts = `commands.quality_of_life.${NAME}`, overworld = world.getDimension("overworld");
    /** @param {string} text @param {string | number} more */
    const say = (text, more) => {
        if (player.isValid) player.sendMessage({ translate: `${texts}.${text}`, with: [String(more)] });
    };
    // A maze that has to grow first takes a while
    const looking = system.runInterval(() => {
        if (player.isValid) showMessage(player, { translate: `${texts}.looking` });
    }, 30);
    try {
        await others;
        if (!player.isValid) return;
        // From the Nether it counts from where a portal would lead to
        const scale = player.dimension.id === "minecraft:nether" ? 8 : 1;
        const maze = await find({ x: player.location.x * scale, z: player.location.z * scale }, player.id);
        if (!maze) return say("not_found", RADIUS);
        await stayAt(maze.feet, async () => {
            if (!player.isValid) return;
            const block = { x: Math.floor(maze.feet.x), y: maze.feet.y, z: Math.floor(maze.feet.z) }, place = `${block.x}, ${block.y}, ${block.z}`;
            // Somebody may have built something there
            const feet = isFree(overworld, maze.feet) ? maze.feet : findGround(overworld, block);
            if (!feet) return say("blocked", place);
            player.teleport(feet, { dimension: overworld, facingLocation: maze.sight });
            player.clearVelocity();
            say("found", place);
            await system.waitTicks(20);
        });
    } finally {
        system.clearRun(looking);
    }
}

addWay(NAME, bring);
