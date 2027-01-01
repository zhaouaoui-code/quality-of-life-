import { EAST, PART, SIDES, SOUTH, UP, cell } from "../shape.js";

/** How long the arms of each ring are, from the lowest ring up. */
const RINGS = [[9, 5], [9, 6, 3], [4, 9], [6, 9]];
/** Arms up to this long have no twigs, so there is air between the rings. */
const SHORT_ARM = 6;
/** Any longer, twigs would touch those of the next arm. */
const TWIG_LENGTH = 3;
const WAYS = [EAST, SOUTH, -EAST, -SOUTH];

/** @typedef {import("../shape.js").Plant} Plant */

/**
 * An alien candelabra. Its stem carries rings of four arms, one above the other, that go out and up like stairs. Every arm splits into candles with a
 * flower on top.
 *
 * Chorus breaks apart unless every block stands on another or hangs beside the top of a column. So arms go one block sideways, then up, then sideways
 * again, and nothing grows on top of a block that others hang beside. Blocks connect to all their neighbours, so arms also keep away from each other.
 * @type {import("../shape.js").Artist}
 */
export function* chorus(plant) {
    const height = plant.whole(5, 6);
    for (let y = 0; y <= height; y++) plant.need(cell(0, y, 0), PART.CHORUS);
    let top = cell(0, height, 0);
    const lengths = RINGS[plant.below(RINGS.length)];
    for (let i = 0; i < lengths.length; i++) {
        // Longer arms above need the room, so the candles below them stay short.
        const covered = i + 1 < lengths.length && lengths[i + 1] > lengths[i];
        const next = ring(plant, top, lengths[i], covered ? 1 : plant.whole(1, 2));
        yield;
        if (next === undefined) {
            for (const above of lengths.slice(i + 1)) plant.lose(WAYS.length * 2 * above);
            break;
        }
        top = up(plant, next, lengths.length === 2 ? 5 : 4);
    }
    bloom(plant, top);
}

/** Four arms around the top of the stem. Returns where the stem goes on above them, or nothing if it can't. @param {Plant} plant @param {number} top @param {number} length @param {number} candle */
function ring(plant, top, length, candle) {
    const fork = length > SHORT_ARM ? plant.whole(5, 6) : 0;
    const turned = plant.whole(0, WAYS.length - 1);
    for (let way = turned + 1; way < turned + WAYS.length; way++) {
        const side = sideways(plant, top, way);
        if (side === undefined) plant.lose(2 * length);
        else arm(plant, up(plant, side, 1), way, length, fork, candle);
    }
    const side = sideways(plant, top, turned);
    if (side === undefined) {
        plant.lose(2 * length);
        return undefined;
    }
    // Nothing may grow on top of the block that the arms hang beside, so the stem goes around it.
    const bend = up(plant, side, 2);
    const back = sideways(plant, bend, turned + 2);
    arm(plant, bend, turned, length, fork, candle);
    return back;
}

/**
 * Goes on from the first block beside the stem and ends in three candles. After some steps, the fork, a twig leaves to both sides.
 * @param {Plant} plant @param {number} start @param {number} way @param {number} length @param {number} fork @param {number} candle
 */
function arm(plant, start, way, length, fork, candle) {
    let top = start;
    for (let out = 2; out <= length; out++) {
        const side = sideways(plant, top, way);
        if (side === undefined) {
            plant.lose(2 * (length - out + 1));
            break;
        }
        top = up(plant, side, 1);
        if (out === fork) {
            twig(plant, top, way + 1, TWIG_LENGTH, way, Math.floor((length - out) / 2), candle + plant.whole(0, 1));
            twig(plant, top, way + 3, TWIG_LENGTH, way, Math.floor((length - out) / 2), candle + plant.whole(0, 1));
        }
    }
    twig(plant, top, way + 1, 1, way, 0, candle + plant.whole(0, 1));
    twig(plant, top, way + 3, 1, way, 0, candle + plant.whole(0, 1));
    twig(plant, top, way, 1, way, 0, candle + 1);
    bloom(plant, top);
}

/**
 * A few steps aside, a few more along the arm it belongs to, and then a candle.
 * @param {Plant} plant @param {number} start @param {number} way @param {number} aside @param {number} along @param {number} ahead @param {number} candle
 */
function twig(plant, start, way, aside, along, ahead, candle) {
    let top = start;
    for (let out = 1; out <= aside + ahead; out++) {
        const side = sideways(plant, top, out <= aside ? way : along);
        if (side === undefined) {
            plant.lose(2 * (aside + ahead - out) + 1 + candle);
            break;
        }
        top = up(plant, side, out === aside + ahead ? candle : 1);
    }
    if (top !== start) bloom(plant, top);
}

/** One block beside the top of a column. Returns nothing if it can't grow there. @param {Plant} plant @param {number} top @param {number} way */
function sideways(plant, top, way) {
    const side = top + WAYS[way % WAYS.length];
    const isColumn = plant.get(top - UP) === PART.CHORUS;
    // Two blocks beside each other break when one of them has something below it as well as above it.
    if (!isColumn || !isEmpty(plant, top + UP) || !isEmpty(plant, side - UP) || !hasRoom(plant, side, top)) return undefined;
    return plant.branch(side, PART.CHORUS) ? side : undefined;
}

/** Goes straight up, as far as it can. Returns the highest block. @param {Plant} plant @param {number} from @param {number} blocks */
function up(plant, from, blocks) {
    let top = from;
    for (let i = 0; i < blocks; i++) {
        const next = top + UP;
        if (!hasRoom(plant, next, top) || !plant.branch(next, PART.CHORUS)) {
            plant.lose(blocks - i);
            break;
        }
        top = next;
    }
    return top;
}

/** Whether a block would touch nothing but the one it grows from, with room for a flower on top. @param {Plant} plant @param {number} c @param {number} from */
const hasRoom = (plant, c, from) => isEmpty(plant, c) && touchesOnly(plant, c, from) && isEmpty(plant, c + UP) && touchesOnly(plant, c + UP, c);

/** @param {Plant} plant @param {number} c */
const isEmpty = (plant, c) => plant.get(c) === PART.NONE && plant.isFree(c);

/** @param {Plant} plant @param {number} c @param {number} from */
const touchesOnly = (plant, c, from) => SIDES.every((side) => c + side === from || plant.get(c + side) === PART.NONE);

/** A flower on top of the last block of an arm, but not on one that others hang beside. @param {Plant} plant @param {number} top */
function bloom(plant, top) {
    if (plant.get(top - UP) === PART.NONE || touchesOnly(plant, top, top - UP)) plant.branch(top + UP, PART.FLOWER);
}
