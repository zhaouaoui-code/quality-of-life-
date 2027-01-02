// The command /quality_of_life:ferritecave brings a player to the nearest ferrite cave: in front of its opening or its spike, or right above it.
import { BlockVolume, system, world } from "@minecraft/server";
import { showMessage } from "../lib/bar.js";
import { addWay, findGround } from "../lib/buildings.js";
import { blockAt, sees } from "../lib/places.js";
import { AT_ONCE, slowly } from "../lib/slowly.js";
import { stayAt } from "../lib/staying.js";
import { add, floor as blockOf, middle, minus, normalize, times } from "../lib/vectors.js";
import { visited } from "./growing.js";
import { isCave, placesAround, recall } from "./places.js";
import { THERMITE } from "./thermite.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./places.js").Cave} Cave */

const NAME = "ferritecave";
/** How far it looks, and in how wide rings. */
const RADIUS = 16384, RING = 1024;
const EYES = 1.62;
/** How far from an opening or a spike one stands. */
const NEAREST = 5, BEST = 7, FARTHEST = 12;
/** How high a spike can be. */
const HIGHEST = 4;

/** The nearest cave. It grows first if nobody was there yet. @param {{x: number, z: number}} from @param {string} asker the id of the player who asked */
async function find(from, asker) {
    for (let far = RING; far <= RADIUS; far += RING) {
        for (const place of await slowly(placesAround(from, far, far - RING), AT_ONCE)) {
            const known = recall(place), cave = isCave(known) ? known : known === null ? null : await visited(place, undefined, undefined, asker);
            if (cave) return cave;
        }
    }
    return undefined;
}

/** What there is of a spike above the ground, from its foot to its tip. @param {Dimension} dimension @param {Vector3} foot */
function spikeAt(dimension, { x, y, z }) {
    const around = new BlockVolume({ x: x - 1, y, z: z - 1 }, { x: x + 1, y: y + HIGHEST - 1, z: z + 1 });
    return [...dimension.getBlocks(around, { includeTypes: [THERMITE] }, true).getBlockLocationIterator()].sort((a, b) => a.y - b.y);
}

/** Whether thermite is the first thing that one's eyes come upon on the way to this block. @param {Dimension} dimension @param {Vector3} eyes @param {Vector3} block @param {boolean} [isClear] not even grass may be in the way then */
function seesThermite(dimension, eyes, block, isClear = false) {
    const from = blockOf(eyes), maxDistance = Math.abs(from.x - block.x) + Math.abs(from.y - block.y) + Math.abs(from.z - block.z);
    return dimension.getBlockFromRay(eyes, normalize(minus(middle(block), eyes)), { maxDistance, includePassableBlocks: isClear })?.block.typeId === THERMITE;
}

/** A good place to stand, from where one sees what there is to see. @param {Cave} cave */
function findSpot({ sign, at, ahead }) {
    const dimension = world.getDimension("overworld"), spike = sign === "spike" ? spikeAt(dimension, at) : [], foot = spike[0], tip = spike[spike.length - 1];
    const target = foot ? times(add(middle(foot), middle(tip)), 0.5) : { x: at.x + 0.5, y: at.y + 0.6, z: at.z + 0.5 }, spots = [];
    /** How well one sees it from there. 3 is best. @param {Vector3} feet */
    const view = (feet) => {
        const eyes = add(feet, { x: 0, y: EYES, z: 0 }), isInGrass = !blockAt(dimension, eyes)?.isAir;
        if (!foot) return !sign || sees(dimension, eyes, target) ? 3 - Number(isInGrass) : 0;
        const seen = Number(seesThermite(dimension, eyes, tip)) + Number(seesThermite(dimension, eyes, foot));
        return seen + Number(seen === 2 && !isInGrass && seesThermite(dimension, eyes, tip, true));
    };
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
    let best, most = -1;
    for (const { x, z } of spots) {
        const feet = findGround(dimension, add(at, { x, y: 0, z })), good = feet ? view(feet) : -1;
        if (feet && good > most) [best, most] = [{ feet, target }, good];
        if (most === 3) break;
    }
    return best;
}

/** How many blocks of earth and rock there are between somebody's feet and the cave: the first open place below ferrite. In plain rock above it there can be other caves. @param {Cave} cave @param {Vector3} feet */
export function depthOf({ room }, feet) {
    const dimension = world.getDimension("overworld");
    /** How deep the roof over an open place is. @param {Vector3} place */
    const roofOver = (place) => feet.y - (dimension.getBlockFromRay(middle(place), { x: 0, y: 1, z: 0 }, { maxDistance: feet.y - place.y, includePassableBlocks: false })?.block ?? place).y;
    for (const { x, z } of [feet, room]) {
        let isBelowFerrite = false;
        for (let y = feet.y - 1; y > room.y; y--) {
            const block = blockAt(dimension, { x, y, z });
            if (block?.typeId === "quality_of_life:ferrite") isBelowFerrite = true;
            // Vines may hang down from the roof
            if (isBelowFerrite && block?.isAir) return roofOver(block);
        }
    }
    // Some rooms have no roof of their own, because they are open to a big cave above them
    return roofOver(room);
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
        const cave = await find({ x: player.location.x * scale, z: player.location.z * scale }, player.id);
        if (!cave) return say("not_found", RADIUS);
        await stayAt(cave.at, async () => {
            const spot = findSpot(cave), name = `${cave.at.x}, ${cave.at.y}, ${cave.at.z}`;
            if (!spot) return say("blocked", name);
            if (!player.isValid) return;
            player.teleport(spot.feet, { dimension: world.getDimension("overworld"), ...(cave.sign && { facingLocation: spot.target }) });
            player.clearVelocity();
            if (cave.sign) say(cave.sign, name);
            else say("hidden", depthOf(cave, spot.feet));
            await system.waitTicks(20);
        });
    } finally {
        system.clearRun(looking);
    }
}

addWay(NAME, bring);
