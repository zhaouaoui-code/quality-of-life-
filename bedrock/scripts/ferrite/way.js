// The command /quality_of_life:ferritecave brings a player to the nearest ferrite cave: in front of its opening or its spike, or right above it.
import { system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { addWay, findGround } from "../lib/buildings.js";
import { blockAt, sees } from "../lib/places.js";
import { add } from "../lib/vectors.js";
import { slowly, stayAt, visited } from "./growing.js";
import { isCave, placesAround, recall } from "./places.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./places.js").Cave} Cave */

const NAME = "ferritecave";
/** How far it looks, and in how wide rings. */
const RADIUS = 16384, RING = 1024;
const EYES = 1.62;
/** How far from an opening or a spike one stands. */
const NEAREST = 5, BEST = 7, FARTHEST = 12;

/** The nearest cave. It grows first if nobody was there yet. @param {{x: number, z: number}} from */
async function find(from) {
    for (let far = RING; far <= RADIUS; far += RING) {
        for (const place of await slowly(placesAround(from, far, far - RING))) {
            const known = recall(place), cave = isCave(known) ? known : known === null ? null : await visited(place);
            if (cave) return cave;
        }
    }
    return undefined;
}

/** A good place to stand, from where one sees what there is to see. @param {Cave} cave */
function findSpot({ sign, at, ahead }) {
    const dimension = world.getDimension("overworld"), target = { x: at.x + 0.5, y: at.y + 0.6, z: at.z + 0.5 }, spots = [];
    const reach = sign ? FARTHEST : FARTHEST / 2;
    for (let x = -reach; x <= reach; x++) {
        for (let z = -reach; z <= reach; z++) {
            const far = Math.hypot(x, z);
            if (far > reach || sign && far < NEAREST) continue;
            // Straight in front of an opening one looks into it
            const aside = ahead && far ? 1 - (x * ahead.x + z * ahead.z) / far : 0;
            spots.push({ x, z, worse: sign ? Math.abs(far - BEST) + 5 * aside : far });
        }
    }
    spots.sort((a, b) => a.worse - b.worse);
    let behind, other;
    for (const { x, z } of spots) {
        const feet = findGround(dimension, add(at, { x, y: 0, z }));
        if (feet && (!sign || sees(dimension, add(feet, { x: 0, y: EYES, z: 0 }), target))) {
            if (blockAt(dimension, { ...feet, y: feet.y + 1 })?.isAir) return { feet, target };
            // Tall grass is in the way, but there may be nothing better
            behind ??= { feet, target };
        }
        other ??= feet && { feet, target };
    }
    return behind ?? other;
}

/** How many blocks of earth and rock there are between the grass and the cave. @param {Cave} cave */
function depthOf({ at, room }) {
    const dimension = world.getDimension("overworld");
    for (let y = at.y - 2; y > room.y; y--) if (blockAt(dimension, { ...at, y })?.isAir) return at.y - 1 - y;
    return at.y - room.y;
}

/** @param {Player} player @param {Promise<void>} others those who asked earlier */
async function bring(player, others) {
    const texts = `commands.quality_of_life.${NAME}`;
    /** @param {string} text @param {string | number} more */
    const say = (text, more) => {
        if (player.isValid) player.sendMessage({ translate: `${texts}.${text}`, with: [String(more)] });
    };
    // A cave that has to grow first takes a while
    const looking = system.runInterval(() => {
        if (player.isValid) showMessage(player, { translate: `${texts}.looking` });
    }, 30);
    try {
        await others;
        if (!player.isValid) return;
        // From the Nether it counts from where a portal would lead to
        const scale = player.dimension.id === "minecraft:nether" ? 8 : 1;
        const cave = await find({ x: player.location.x * scale, z: player.location.z * scale });
        if (!cave) return say("not_found", RADIUS);
        await stayAt(cave.at, async () => {
            const spot = findSpot(cave), name = `${cave.at.x}, ${cave.at.y}, ${cave.at.z}`;
            if (!spot) return say("blocked", name);
            if (!player.isValid) return;
            player.teleport(spot.feet, { dimension: world.getDimension("overworld"), ...(cave.sign && { facingLocation: spot.target }) });
            player.clearVelocity();
            if (cave.sign) say(cave.sign, name);
            else say("hidden", depthOf(cave));
            await system.waitTicks(20);
        });
    } finally {
        system.clearRun(looking);
    }
}

addWay(NAME, bring);
