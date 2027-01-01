// What the tests of the Colory share: a way to ask the add-on, and to look at a dome block by block. Nothing here knows how the add-on makes one.
import { BlockVolume, system, world } from "@minecraft/server";

export const overworld = () => world.getDimension("overworld");

let asked = 0;
/** @type {Map<number, any>} */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:colory_answer") return;
    const answer = JSON.parse(message);
    answers.set(answer.number, answer);
}, { namespaces: ["quality_of_life"] });
/** Asks the add-on something, see scripts/colory/hooks.js. @param {any} t @param {string} what @param {object} question */
export async function ask(t, what, question) {
    const number = ++asked;
    system.sendScriptEvent("quality_of_life:colory_ask", JSON.stringify({ number, what, ...question }));
    await t.until(() => answers.has(number), 6000, `an answer to ${what}`);
    const answer = answers.get(number);
    answers.delete(number);
    if (answer.error) throw new Error(`${what}: ${answer.error}`);
    return answer;
}

const ORES = ["coal", "copper", "iron", "redstone", "lapis", "gold", "emerald", "diamond"];
const STONES = ["smooth_basalt", "andesite", "diorite", "cobblestone", "cobbled_deepslate"], FLOOR = ["cobblestone", "cobbled_deepslate", "andesite", "gravel", "smooth_basalt"];
const OPEN = new Set(["air", "glow_lichen", "quality_of_life:gremlin_glow", "cave_vines", "cave_vines_body_with_berries", "cave_vines_head_with_berries", "pointed_dripstone", "moss_carpet", "hanging_roots", "short_grass", "tall_grass", "azalea", "flowering_azalea", "spore_blossom", "vine", "small_dripleaf_block", "big_dripleaf"]);
const WET = new Set(["water", "flowing_water", "lava", "flowing_lava"]);
const SIDES = [[1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1], [0, 1, 0], [0, -1, 0]];
const EYES = 1.62;
/** How far a box around a dome goes that is looked at. */
const WIDE = 20, LOW = 6, HIGH = 12;
/** So far water and lava flow on level ground, and from so high above they can fall down. */
const FLOW = { water: 7, lava: 3 }, FALL = 20;
/** How much of the cave in front of it is open at least, in percent. */
const ROOM = 80;
const FRONTS = [[0, 1], [-1, 0], [0, -1], [1, 0]];

/** Everybody in a dome. */
export const guestsOf = (dome) => overworld().getEntities({ location: { x: dome.at.x + 0.5, y: dome.at.y + 2, z: dome.at.z + 0.5 }, maxDistance: 12, families: ["mob"] }).filter(({ location: { x, y, z } }) => Math.hypot(x - dome.at.x - 0.5, z - dome.at.z - 0.5) < 6 && y >= dome.at.y - 0.5 && y < dome.at.y + 5);
export const isJock = ({ typeId }) => typeId === "quality_of_life:ore_jock";

/** The blocks that glow lichen says it holds on to, by its bits. */
const HOLDS = [[0, -1, 0], [0, 1, 0], [0, 0, 1], [-1, 0, 0], [0, 0, -1], [1, 0, 0]];
/** Whether there is a block on every side on which glow lichen grows. */
function isHeld(lichen) {
    const bits = Number(lichen.permutation.getState("multi_face_direction_bits"));
    return bits > 0 && HOLDS.every(([x, y, z], i) => {
        const block = bits >> i & 1 ? lichen.offset({ x, y, z }) : undefined;
        return !block || !block.isAir && !block.isLiquid && block.typeId !== "minecraft:glow_lichen";
    });
}
/** Glow lichen that the game itself has put into the land around a dome: how much of it there is for each bit, and how much holds on to nothing. If that is none, the bits mean what the add-on takes them for. */
export function wildLichen({ at }) {
    const box = new BlockVolume({ x: at.x - WIDE, y: at.y - LOW, z: at.z - WIDE }, { x: at.x + WIDE, y: at.y + HIGH, z: at.z + WIDE }), counts = HOLDS.map(() => 0);
    let loose = 0;
    for (const place of overworld().getBlocks(box, { includeTypes: ["minecraft:glow_lichen"] }, true).getBlockLocationIterator()) {
        const lichen = overworld().getBlock(place);
        if (Math.hypot(place.x - at.x, place.z - at.z) < 7) continue;
        if (!isHeld(lichen)) loose++;
        for (const i of HOLDS.keys()) counts[i] += Number(lichen.permutation.getState("multi_face_direction_bits")) >> i & 1;
    }
    return { counts, loose };
}

/** Everything that can be said about a dome, and everything that is wrong with it. The land around has to be loaded. */
export function inspect({ at, turn, feet }) {
    const dimension = overworld(), wrong = [], types = new Map();
    /** @type {(...place: any[]) => string} */
    const name = (x, y, z) => `${x} ${y} ${z}`;
    for (const place of new BlockVolume({ x: at.x - WIDE, y: at.y - LOW, z: at.z - WIDE }, { x: at.x + WIDE, y: at.y + HIGH, z: at.z + WIDE }).getBlockLocationIterator()) types.set(name(place.x, place.y, place.z), dimension.getBlock(place)?.typeId.replace("minecraft:", "") ?? "nothing");
    /** @type {(place: any[]) => string} */
    const typeAt = ([x, y, z]) => types.get(name(x, y, z)) ?? "nothing", isOpen = (place) => OPEN.has(typeAt(place));
    /** @type {(a: any[], b: any[]) => any[]} */
    const plus = ([x, y, z], [a, b, c]) => [x + a, y + b, z + c];

    // All air that one can reach from the middle without breaking anything
    const hollow = [[at.x, at.y, at.z]], shell = [], seen = new Set([name(at.x, at.y, at.z)]);
    for (const place of hollow) {
        if (hollow.length > 400) break;
        for (const side of SIDES) {
            const next = plus(place, side), key = name(...next);
            if (seen.has(key)) continue;
            seen.add(key);
            (isOpen(next) ? hollow : shell).push(next);
        }
    }
    if (hollow.length > 400) wrong.push("it is not closed");
    const wall = shell.filter(([, y]) => y >= at.y), floor = shell.filter(([, y]) => y < at.y), counts = {};
    if (floor.some(([, y]) => y !== at.y - 1)) wrong.push("a hole in the floor");
    for (const place of wall) {
        const type = typeAt(place).replace("deepslate_", "").replace("lit_", "");
        counts[type] = (counts[type] ?? 0) + 1;
        if (/_ore$/.test(type) ? typeAt(place).includes("deepslate") !== place[1] < 0 : !STONES.includes(type) || type === "cobbled_deepslate" && place[1] >= 0 || type === "cobblestone" && place[1] < 0) wrong.push(`${typeAt(place)} in the wall at ${place}`);
    }
    for (const place of floor) if (!FLOOR.includes(typeAt(place))) wrong.push(`${typeAt(place)} in the floor at ${place}`);
    const ores = ORES.reduce((sum, ore) => sum + (counts[`${ore}_ore`] ?? 0), 0), stones = wall.length - ores, { diamond_ore: diamonds = 0, emerald_ore: emeralds = 0, smooth_basalt: basalt = 0 } = counts;
    if (diamonds < 1 || diamonds > 2) wrong.push(`${diamonds} diamonds`);
    if (emeralds > 2) wrong.push(`${emeralds} emeralds`);
    if (ores < 36 || ores > 44) wrong.push(`${ores} ores`);
    if (basalt <= stones / 2) wrong.push(`${basalt} of ${stones} stones are smooth basalt`);
    const xs = hollow.map(([x]) => x), ys = hollow.map(([, y]) => y), zs = hollow.map(([, , z]) => z), size = [xs, ys, zs].map((all) => Math.max(...all) - Math.min(...all) + 1);
    if (Math.min(size[0], size[2]) < 8 || Math.max(size[0], size[2]) > 10 || size[1] !== 5) wrong.push(`${size} inside`);

    // One layer: no more of the dark stone near to it than in the shell. A geode is never that near.
    const allBasalt = [...types].filter(([key, type]) => type === "smooth_basalt" && key.split(" ").every((n, axis) => Math.abs(Number(n) - [at.x, at.y, at.z][axis]) <= 8)).length, inShell = shell.filter((place) => typeAt(place) === "smooth_basalt").length;
    if (allBasalt !== inShell) wrong.push(`${allBasalt} smooth basalt around, but ${inShell} in its one layer`);
    for (const [x, y, z] of hollow) if (typeAt([x, y, z]) === "glow_lichen" && !isHeld(dimension.getBlock({ x, y, z }))) wrong.push(`glow lichen at ${[x, y, z]} holds on to nothing`);
    // Nothing hangs in the air
    for (const [x, y, z] of shell) if (!shell.some(([a, b, c]) => a === x && c === z && b === y - 1) && !hollow.some(([a, b, c]) => a === x && c === z && b === y - 1) && isOpen([x, y - 1, z])) wrong.push(`nothing below ${[x, y, z]}`);
    for (const place of shell) for (const [key, type] of types) if (WET.has(type)) {
        const [x, y, z] = key.split(" ").map(Number);
        if (Math.max(Math.abs(x - place[0]), Math.abs(y - place[1]), Math.abs(z - place[2])) <= 3) wrong.push(`${type} at ${key}`);
    }

    const reach = 6 + FLOW.water, around = new BlockVolume({ x: at.x - reach, y: at.y, z: at.z - reach }, { x: at.x + reach, y: at.y + FALL, z: at.z + reach });
    for (const { x, y, z } of dimension.getBlocks(around, { includeTypes: [...WET].map((type) => `minecraft:${type}`) }, true).getBlockLocationIterator()) {
        const type = dimension.getBlock({ x, y, z }).typeId;
        if (wall.some(([a, , c]) => Math.abs(a - x) + Math.abs(c - z) <= (type.includes("lava") ? FLOW.lava : FLOW.water))) wrong.push(`${type} at ${[x, y, z]} could flow there`);
    }

    // What one sees who stands in front of it
    const eyes = { x: feet.x + 0.5, y: feet.y + EYES, z: feet.z + 0.5 };
    const isSeen = ([x, y, z]) => {
        const way = { x: x + 0.5 - eyes.x, y: y + 0.5 - eyes.y, z: z + 0.5 - eyes.z }, hit = dimension.getBlockFromRay(eyes, way, { maxDistance: 40, includePassableBlocks: false });
        return hit?.block.x === x && hit.block.y === y && hit.block.z === z;
    };
    const visible = wall.filter(isSeen), seenDiamonds = visible.filter((place) => typeAt(place).endsWith("diamond_ore")).length;
    if (!seenDiamonds) wrong.push("no diamond in sight");
    if (isOpen([feet.x, feet.y - 1, feet.z]) || !isOpen([feet.x, feet.y, feet.z]) || !isOpen([feet.x, feet.y + 1, feet.z])) wrong.push("no place to stand in front of it");

    // The room in front of its wall: 14 wide, 14 deep, 8 high, and a way from there to the wall
    const [aheadX, aheadZ] = FRONTS[turn], toWorld = (x, y, z) => [at.x + x * aheadZ + z * aheadX, at.y + y, at.z - x * aheadX + z * aheadZ];
    let open = 0, back = 0;
    for (let x = -7; x < 7; x++) for (let z = 6; z < 20; z++) for (let y = 0; y < 8; y++) if (isOpen(toWorld(x, y, z))) open++;
    const room = Math.round(open / (14 * 14 * 8) * 100);
    if (room < ROOM) wrong.push(`only ${room} % of the cave in front is open`);
    for (const [x, , z] of hollow) if ((x - at.x) * aheadX + (z - at.z) * aheadZ < 0) back++;
    const walked = [[feet.x, feet.y, feet.z]], known = new Set([name(feet.x, feet.y, feet.z)]), walls = new Set(wall.map((place) => name(...place)));
    let isNear = false;
    for (const [x, y, z] of walked) for (const [a, , c] of SIDES.slice(0, 4)) {
        if (walls.has(name(x + a, y, z + c))) isNear = true;
        for (const up of [0, 1, -1]) {
            const next = [x + a, y + up, z + c];
            if (isOpen([next[0], next[1] - 1, next[2]]) || !isOpen(next) || !isOpen([next[0], next[1] + 1, next[2]])) continue;
            if (!known.has(name(...next)) && types.has(name(...next))) {
                known.add(name(...next));
                walked.push(next);
            }
        }
    }
    if (!isNear) wrong.push("no way to walk there");

    const guests = guestsOf({ at }), gremlins = guests.filter((guest) => !isJock(guest)).map(({ typeId }) => typeId.replace("quality_of_life:", "").replace("_gremlin", ""));
    for (const guest of guests) {
        const { x, y, z } = guest.location, feet = [Math.floor(x), Math.floor(y + 0.1), Math.floor(z)];
        if (!hollow.some((place) => place.join() === feet.join())) wrong.push(`${guest.typeId} stands in ${typeAt(feet)}`);
        if (guest.getProperty("quality_of_life:deepslate") !== at.y < 0) wrong.push(`${guest.typeId} is made of the wrong stone`);
    }
    if (guests.length - gremlins.length !== 1 || gremlins.length !== 3 || new Set(gremlins).size !== 3) wrong.push(`the guests are ${guests.map(({ typeId }) => typeId)}`);
    if (gremlins.filter((kind) => kind === "diamond" || kind === "emerald").length > 1) wrong.push("more than one rare gremlin");
    return { wrong, size, hollow: hollow.length, wall: wall.length, ores, diamonds, emeralds, counts, seenDiamonds, visible: visible.length, room, walk: walked.length, gremlins, lichen: hollow.filter((place) => typeAt(place) === "glow_lichen").length, cells: { hollow, wall, floor } };
}
