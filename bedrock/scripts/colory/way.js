// The command /quality_of_life:colory brings a player into the cave in front of the nearest Colory, and lets him see in the dark for a while.
import { system, world } from "@minecraft/server";
import { stayAt } from "../ferrite/growing.js";
import { showMessage } from "../lib/bar.js";
import { addWay } from "../lib/buildings.js";
import { sees } from "../lib/places.js";
import { canStandAt, findGround, standing } from "../lib/room.js";
import { add } from "../lib/vectors.js";
import { visited } from "./growing.js";
import { isStanding } from "./guests.js";
import { placesAround } from "./places.js";
import { turned } from "./search.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./places.js").Dome} Dome */

const NAME = "colory";
/** How far it looks, and in how wide rings. */
const RADIUS = 8192, RING = 512;
const EYES = 1.62;
/** How long he can see in the dark, in ticks. */
const NIGHT_VISION = 600;

/** A place in front of it from where one sees it. The best one may be blocked by now. @param {Dome} dome */
function findPlace({ at, turn, feet }) {
    const dimension = world.getDimension("overworld"), target = add(standing(at), { x: 0, y: 2, z: 0 }), toWorld = turned(turn, [at.x, at.y, at.z]), places = [feet];
    for (let z = 11; z <= 14; z++) for (const x of [0, -1, 1, -2, 2, -3, 3, -4, 4]) {
        const [a, y, c] = toWorld([x, 0, z]), ground = findGround(dimension, { x: a, y, z: c }, 3);
        if (ground) places.push(ground);
    }
    // The middle is behind its wall, so what counts is that one sees up to there
    const [wallX, wallY, wallZ] = toWorld([0, 2, 7]), front = standing({ x: wallX, y: wallY, z: wallZ });
    const found = places.find((place) => canStandAt(dimension, place, 1, 2) && sees(dimension, add(standing(place), { x: 0, y: EYES, z: 0 }), front));
    return found && { feet: standing(found), target };
}

/** @param {Player} player @param {Promise<void>} others those who asked earlier */
async function bring(player, others) {
    const texts = `commands.quality_of_life.${NAME}`;
    /** @param {string} text @param {string | number} more */
    const say = (text, more) => {
        if (player.isValid) player.sendMessage({ translate: `${texts}.${text}`, with: [String(more)] });
    };
    // It takes a while to look into the land of several places
    const looking = system.runInterval(() => {
        if (player.isValid) showMessage(player, { translate: `${texts}.looking` });
    }, 30);
    /** @type {Dome | undefined} the nearest one that is left */
    let found;
    /** @param {Dome} dome */
    const bringTo = (dome) => stayAt(dome.at, async () => {
        const dimension = world.getDimension("overworld");
        if (!isStanding(dimension, dome)) return;
        found = dome;
        const place = findPlace(dome), name = `${dome.at.x}, ${dome.at.y}, ${dome.at.z}`;
        if (!place) return say("blocked", name);
        if (!player.isValid) return;
        player.teleport(place.feet, { dimension, facingLocation: place.target });
        player.clearVelocity();
        if ((player.getEffect("night_vision")?.duration ?? 0) < NIGHT_VISION) player.addEffect("night_vision", NIGHT_VISION, { showParticles: false });
        say("found", name);
        await system.waitTicks(20);
    });
    try {
        await others;
        if (!player.isValid) return;
        // From the Nether it counts from where a portal would lead to
        const scale = player.dimension.id === "minecraft:nether" ? 8 : 1, from = { x: player.location.x * scale, z: player.location.z * scale };
        for (let far = RING; far <= RADIUS; far += RING) {
            for (const place of placesAround(from, far, far - RING)) {
                const dome = await visited(place);
                if (dome) await bringTo(dome);
                if (found || !player.isValid) return;
            }
        }
        say("not_found", RADIUS);
    } finally {
        system.clearRun(looking);
    }
}

addWay(NAME, bring);
