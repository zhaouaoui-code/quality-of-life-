// What the tests of the corn mazes share: a way to ask the add-on, and to look at a maze block by block. Nothing here knows how the add-on makes one.
import { BlockTypes, BlockVolume, system, world } from "@minecraft/server";

export const overworld = () => world.getDimension("overworld");
const Q = "quality_of_life:", M = "minecraft:";
export const STALKS = `${Q}corn_stalks`;
/** How wide a maze is, and how high its walls. */
const SIZE = 25, HIGH = 3;

let asked = 0;
/** @type {Map<number, any>} */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== `${Q}corn_answer`) return;
    const answer = JSON.parse(message);
    answers.set(answer.asked, answer);
}, { namespaces: ["quality_of_life"] });
/** Asks the add-on something, see scripts/corn/hooks.js. @param {any} t @param {string} what @param {object} question */
export async function ask(t, what, question) {
    const number = ++asked;
    system.sendScriptEvent(`${Q}corn_ask`, JSON.stringify({ asked: number, what, ...question }));
    await t.until(() => answers.has(number), 6000, `an answer to ${what}`);
    const answer = answers.get(number);
    answers.delete(number);
    if (answer.error) throw new Error(`${what}: ${answer.error}`);
    return answer;
}

const names = (text) => new Set(text.trim().split(/\s+/));
/** What one walks through. */
const OPEN = names("air short_grass tall_grass fern large_fern bush firefly_bush short_dry_grass tall_dry_grass leaf_litter pink_petals wildflowers snow_layer dandelion poppy azure_bluet cornflower oxeye_daisy sunflower lilac rose_bush peony allium red_tulip orange_tulip white_tulip pink_tulip lily_of_the_valley brown_mushroom red_mushroom vine sweet_berry_bush");
const SOIL = names("grass_block dirt coarse_dirt dirt_with_roots podzol"), ON_WAYS = names("coarse_dirt dirt");
const WET = names("water flowing_water lava flowing_lava");
const isLeaves = (type) => type.endsWith("_leaves");
const WAYS = [[1, 0], [-1, 0], [0, 1], [0, -1]];

/** What belongs to a village, and can be told from the land around it. Logs can't. */
export const VILLAGE = ["oak_planks", "spruce_planks", "birch_planks", "oak_stairs", "spruce_stairs", "stone_stairs", "cobblestone_stairs", "oak_slab", "spruce_slab", "oak_double_slab", "spruce_double_slab", "cobblestone", "mossy_cobblestone", "cobblestone_wall", "stripped_oak_log", "stripped_spruce_log", "stripped_oak_wood", "stripped_spruce_wood",
    "white_terracotta", "glass", "glass_pane", "wooden_door", "spruce_door", "bed", "bell", "grass_path", "farmland", "oak_fence", "spruce_fence", "oak_fence_gate", "spruce_fence_gate", "hay_block", "composter", "barrel", "chest", "furnace", "smoker", "blast_furnace", "stonecutter_block", "grindstone", "smithing_table", "fletching_table", "cartography_table", "loom", "lectern", "brewing_stand",
    "cauldron", "bookshelf", "trapdoor", "spruce_trapdoor", "ladder", "white_wool", "yellow_wool", "wheat", "potatoes", "carrots", "beetroot", "pumpkin_stem", "melon_stem", "campfire", "oak_pressure_plate", "crafting_table", "flower_pot", "white_carpet", "yellow_carpet", "green_carpet", "standing_banner"].map((name) => M + name);
/** The game doesn't accept any others, and doesn't say which ones it has before the world is there. */
const real = (types) => types.filter((type) => BlockTypes.get(type));
/** Of these are houses, and nothing else. Boulders are of mossy cobblestone. */
export const HOUSES = VILLAGE.filter((type) => /planks|terracotta|:cobblestone$|stripped/.test(type));

/** All such blocks in a box, by their places. @param {import("@minecraft/server").Vector3} from @param {import("@minecraft/server").Vector3} to @param {string[]} types */
export async function find(from, to, types) {
    const found = new Map(), dimension = overworld(), includeTypes = real(types);
    for (let x = from.x; x <= to.x; x += 16) {
        for (let z = from.z; z <= to.z; z += 16) {
            const box = new BlockVolume({ x, y: from.y, z }, { x: Math.min(to.x, x + 15), y: to.y, z: Math.min(to.z, z + 15) });
            if (dimension.containsBlock(box, { includeTypes }, true)) for (const at of dimension.getBlocks(box, { includeTypes }, true).getBlockLocationIterator()) found.set(`${at.x} ${at.y} ${at.z}`, dimension.getBlock(at)?.typeId ?? "nothing");
        }
        await system.waitTicks(1);
    }
    return found;
}

/** Everything that can be said about a maze, and everything that is wrong with it. The land around has to be loaded. */
export function inspect({ feet, middle }) {
    const dimension = overworld(), wrong = [], way = { x: middle.x + 0.5 - feet.x, z: middle.z + 0.5 - feet.z };
    const ahead = Math.abs(way.x) > Math.abs(way.z) ? [Math.sign(way.x), 0] : [0, Math.sign(way.z)], half = (SIZE - 1) / 2;
    const typeAt = (x, y, z) => (dimension.getBlock({ x, y, z })?.typeId ?? "nothing").replace(M, ""), isOpen = (x, y, z) => OPEN.has(typeAt(x, y, z));
    /** Where somebody who comes from a height stands on the ground in this column. */
    const standsAt = (x, z, from) => [0, 1, -1, -2, -3].map((up) => from + up).find((y) => isOpen(x, y, z) && isOpen(x, y + 1, z) && SOIL.has(typeAt(x, y - 1, z)));
    const isInside = (x, z) => Math.abs(x - middle.x) <= half && Math.abs(z - middle.z) <= half, key = (x, z) => `${x} ${z}`;

    // The walls
    const walls = new Set(), things = {}, grounds = new Map();
    let ears = 0;
    for (let x = middle.x - half; x <= middle.x + half; x++) for (let z = middle.z - half; z <= middle.z + half; z++) {
        const pieces = [];
        for (let y = middle.y - 9; y <= middle.y + 12; y++) {
            const block = dimension.getBlock({ x, y, z }), type = block.typeId.replace(M, "");
            if (block.typeId === STALKS) pieces.push(block);
            else if (["hay_block", "lit_pumpkin", "carved_pumpkin", "barrel", "oak_fence"].includes(type)) things[type] = (things[type] ?? 0) + 1;
            else if (/_log$|_wood$/.test(type)) wrong.push(`${type} at ${x} ${y} ${z}`);
        }
        if (!pieces.length) continue;
        walls.add(key(x, z));
        const low = pieces[0].location.y, looks = pieces.map((block) => `${block.location.y - low}${block.permutation.getState(`${Q}height`)}${block.permutation.getState(`${Q}covered`) ? "c" : ""}`).join();
        if (looks !== "01c,12c,23") wrong.push(`corn of ${looks} at ${x} ${low} ${z}`);
        if (!SOIL.has(typeAt(x, low - 1, z))) wrong.push(`corn on ${typeAt(x, low - 1, z)} at ${x} ${low} ${z}`);
        grounds.set(key(x, z), low - 1);
        ears += pieces.filter((block) => block.permutation.getState(`${Q}ears`)).length;
    }

    // Everywhere one can walk from the entrance, and how far it is
    const start = { x: Math.floor(feet.x), y: Math.round(feet.y), z: Math.floor(feet.z) }, far = new Map([[key(start.x, start.z), { ...start, steps: 0, from: undefined }]]);
    const todo = [far.get(key(start.x, start.z))];
    if (!isOpen(start.x, start.y, start.z) || !isOpen(start.x, start.y + 1, start.z) || isOpen(start.x, start.y - 1, start.z)) wrong.push(`one can't stand at ${start.x} ${start.y} ${start.z}`);
    let steepest = 0, slopes = 0;
    for (const at of todo) for (const [a, c] of WAYS) {
        const x = at.x + a, z = at.z + c, isFront = (x - start.x) * ahead[0] + (z - start.z) * ahead[1] >= 0;
        if (far.has(key(x, z)) || !isFront || !isInside(x, z) && Math.hypot(x - start.x, z - start.z) > 7) continue;
        const y = standsAt(x, z, at.y);
        if (y === undefined) continue;
        if (isInside(x, z)) {
            steepest = Math.max(steepest, Math.abs(y - at.y));
            if (y !== at.y) slopes++;
        }
        if (y > at.y && !isOpen(at.x, at.y + 2, at.z)) continue;
        const next = { x, y, z, steps: at.steps + 1, from: at };
        far.set(key(x, z), next);
        todo.push(next);
    }
    // What one can't reach are the places where the lanterns, the hay, the barrel and the scarecrow are
    let ways = 0, taken = 0;
    for (let x = middle.x - half; x <= middle.x + half; x++) for (let z = middle.z - half; z <= middle.z + half; z++) {
        if (walls.has(key(x, z))) {
            if (far.has(key(x, z))) wrong.push(`one gets onto the corn at ${x} ${z}`);
            continue;
        }
        ways++;
        const at = far.get(key(x, z));
        if (!at) {
            taken++;
            continue;
        }
        grounds.set(key(x, z), at.y - 1);
        const floor = typeAt(x, at.y - 1, z);
        if (!ON_WAYS.has(floor)) wrong.push(`a way of ${floor} at ${x} ${at.y - 1} ${z}`);
        for (let up = 0; up < HIGH; up++) if (typeAt(x, at.y + up, z) !== "air" && !(up === 2 && typeAt(x, at.y + up, z) === "oak_fence")) wrong.push(`${typeAt(x, at.y + up, z)} on a way at ${x} ${at.y + up} ${z}`);
    }
    if (taken < 6 || taken > 9) wrong.push(`${taken} places on the ways can't be reached`);
    if (things.hay_block !== 5 || things.carved_pumpkin !== 1 || things.barrel !== 1 || things.oak_fence !== 3 || ![3, 4].includes(things.lit_pumpkin)) wrong.push(`it has ${JSON.stringify(things)}`);
    const goal = [...WAYS, [0, 0], [1, 1], [-1, -1], [1, -1], [-1, 1]].map(([a, c]) => far.get(key(middle.x + a, middle.z + c))).filter(Boolean).sort((a, b) => a.steps - b.steps)[0];
    if (!goal) wrong.push("no way leads to the middle");
    const route = [];
    for (let at = goal; at; at = at.from) route.unshift({ x: at.x, y: at.y, z: at.z });

    // The ground is solid, and the land beside it goes on at about the same height
    const edges = {};
    for (const [name, y] of grounds) {
        const [x, z] = name.split(" ").map(Number);
        for (let down = 1; down <= 3; down++) if (isOpen(x, y - down, z) || WET.has(typeAt(x, y - down, z))) wrong.push(`${typeAt(x, y - down, z)} below the ground at ${x} ${y - down} ${z}`);
        for (const [a, c] of WAYS) {
            if (isInside(x + a, z + c)) {
                const beside = grounds.get(key(x + a, z + c));
                if (beside !== undefined && Math.abs(beside - y) > 1) wrong.push(`a step of ${beside - y} at ${x} ${y} ${z}`);
                continue;
            }
            let top = y + 8;
            while (top > y - 12 && (isOpen(x + a, top, z + c) || isLeaves(typeAt(x + a, top, z + c)) || /log$|block$/.test(typeAt(x + a, top, z + c)) && typeAt(x + a, top, z + c) !== "grass_block")) top--;
            if (WET.has(typeAt(x + a, top, z + c))) wrong.push(`water beside it at ${x + a} ${top} ${z + c}`);
            edges[top - y] = (edges[top - y] ?? 0) + 1;
        }
    }
    const heights = [...grounds.values()];
    return { wrong, corn: walls.size, ears, ways, length: goal?.steps, steepest, slopes, rise: Math.max(...heights) - Math.min(...heights), edges, things, route, turn: ahead.join() };
}

/** What lies in the barrel of a maze. */
export function barrelOf({ middle }) {
    const [at] = [...overworld().getBlocks(new BlockVolume({ x: middle.x - 3, y: middle.y - 3, z: middle.z - 3 }, { x: middle.x + 3, y: middle.y + 4, z: middle.z + 3 }), { includeTypes: [`${M}barrel`] }, true).getBlockLocationIterator()];
    const slots = at && overworld().getBlock(at)?.getComponent("minecraft:inventory")?.container, found = {};
    for (let i = 0; i < (slots?.size ?? 0); i++) {
        const stack = slots.getItem(i);
        if (stack) found[stack.typeId.split(":")[1]] = (found[stack.typeId.split(":")[1]] ?? 0) + stack.amount;
    }
    return found;
}

/** What is wrong with the loot. */
export const wrongLoot = (loot) => Object.entries({ corn: [3, 6], popcorn_bag: [1, 3], butter: [1, 3], buttered_popcorn_bag: [0, 1], wheat_seeds: [2, 5], emerald: [0, 2] }).filter(([name, [least, most]]) => !((loot[name] ?? 0) >= least && (loot[name] ?? 0) <= most)).map(([name]) => `${loot[name] ?? 0} ${name}`);

const WORDS = 900;
/** Writes all blocks from one corner to the other into the log, so that they can be drawn: a list of what there is, and then column by column how many of which one follow. */
export async function dump(t, name, from, to) {
    const kinds = [], numbers = new Map(), dimension = overworld();
    let words = "";
    console.info(`[CORN] ${name} begin ${from.x} ${from.y} ${from.z} ${to.x} ${to.y} ${to.z}`);
    for (let x = from.x; x <= to.x; x++) {
        for (let z = from.z; z <= to.z; z++) {
            let last = "", count = 0;
            for (let y = from.y; y <= to.y + 1; y++) {
                const block = y <= to.y ? dimension.getBlock({ x, y, z }) : undefined;
                let kind = block ? block.typeId : "";
                if (block && /corn_stalks|pumpkin|fence|stairs|door/.test(kind)) kind += JSON.stringify(block.permutation.getAllStates());
                if (kind === last) {
                    count++;
                    continue;
                }
                if (count) {
                    if (!numbers.has(last)) {
                        numbers.set(last, kinds.length);
                        kinds.push(last);
                    }
                    words += `${numbers.get(last)}x${count} `;
                }
                [last, count] = [kind, 1];
            }
            words += ",";
        }
        while (words.length > WORDS) {
            console.info(`[CORN] ${name} ${words.slice(0, WORDS)}|`);
            words = words.slice(WORDS);
        }
        await t.wait(1);
    }
    console.info(`[CORN] ${name} ${words}|`);
    for (const [i, kind] of kinds.entries()) console.info(`[CORN] ${name} kind ${i} ${kind}`);
    console.info(`[CORN] ${name} end`);
}
