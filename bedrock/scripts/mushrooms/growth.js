// What grows where red and crimson spore balls land. Only on natural ground, built floors are left alone.
import { BlockPermutation } from "@minecraft/server";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { AT_ONCE, begin } from "../lib/slowly.js";
import { middle } from "../lib/vectors.js";
import { planFungus } from "./fungus.js";
import { Ground, blocks, isNatural, isReplaceable, replace } from "./ground.js";
import { Plan, givesWay, isIn, livingNear, roomOf } from "./plants.js";
import { between, moved, planTree, under } from "./trees.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const RADIUS = 4;
const PLANT_ATTEMPTS = 100;
const TREE_ATTEMPTS = 12;
/** How many blocks above its foot even the lowest tree needs. */
const LOWEST_TREE = 4;

/** @param {string} name @param {Record<string, string | number>} [states] */
const plant = (name, states) => BlockPermutation.resolve(`minecraft:${name}`, states);
/** @template T @param {T[]} list */
const oneOf = (list) => list[under(list.length)];

const WILD_PLANTS = ["short_grass", "fern", "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower", "allium", "sweet_berry_bush"];
/** The ground that wild plants can live on. */
const SOIL = blocks("grass_block dirt coarse_dirt podzol mycelium dirt_with_roots moss_block pale_moss_block mud muddy_mangrove_roots farmland");
const CROPS = ["wheat", "carrots", "potatoes", "beetroot", "melon_stem", "pumpkin_stem"];
/** Stems also grow in the dark. */
const LIGHT_FOR_CROPS = 8;

/** What crimson spore balls grow, with the ground that it gets where it can't live otherwise. Those that are in here more than once are more common. */
const NETHER_PLANTS = [
    { name: "crimson_roots", often: 3, ground: "crimson_nylium" }, { name: "crimson_fungus", often: 2, ground: "crimson_nylium" },
    { name: "nether_sprouts", often: 2, ground: "crimson_nylium" }, { name: "warped_roots", often: 1, ground: "warped_nylium" },
    { name: "warped_fungus", often: 1, ground: "warped_nylium" }, { name: "nether_wart", often: 1, ground: "soul_sand" },
].flatMap((one) => Array.from({ length: one.often }, () => one));
const IS_NETHER_PLANT = new Set(NETHER_PLANTS.map(({ name }) => `minecraft:${name}`));
/** The ground that plants of the Nether can live on, except for nether wart. */
const NETHER_SOIL = new Set([...SOIL, ...blocks("crimson_nylium warped_nylium soul_soil")]);

/** What a plant at this place would stand on. @param {Block} block */
const groundOf = ({ dimension, location }) => blockAt(dimension, moved(location, 0, -1))?.typeId ?? "";
/** Suspicious sand holds an item, so it is left alone. @param {string} type */
const holdsItem = (type) => type === "minecraft:suspicious_sand";

/** Random free places on the ground around a ball. */
class Garden {
    /** @param {Dimension} dimension @param {Vector3} center */
    constructor(dimension, center) {
        this.dimension = dimension;
        this.center = center;
    }

    /** @returns {Block | undefined} */
    anywhere() {
        // Everything that grows changes the ground, so it is looked at anew.
        return new Ground(this.dimension).find(moved(this.center, between(-RADIUS, RADIUS), 0, between(-RADIUS, RADIUS)));
    }

    /** The same, but not on built floors. */
    natural() {
        const block = this.anywhere();
        return block && isNatural(groundOf(block)) ? block : undefined;
    }
}

/** Trees, crops and wild plants. Crops turn the ground into farmland, so they grow on sand and stone too. @param {Dimension} dimension @param {Vector3} center */
export function growGarden(dimension, center) {
    playSound(dimension, "item.bone_meal.use", middle(center));
    showParticle(dimension, "quality_of_life:spore_growth", { ...middle(center), y: center.y });
    // Trees are a lot of work for a phone, so each has a moment of its own.
    begin(garden(new Garden(dimension, center)), AT_ONCE);
}

/** @param {Garden} garden @returns {Generator<void, void, void>} */
function* garden(garden) {
    for (let i = 0, trees = 0; i < TREE_ATTEMPTS && trees < 2; i++) {
        const block = garden.natural();
        if (block && (yield* growTree(block))) trees++;
        yield;
    }
    // Low branches of the trees can cover much of the ground, so look for other spots.
    for (let i = 0, plants = 0; i < PLANT_ATTEMPTS && plants < 24; i++) {
        const block = garden.natural();
        if (block) {
            plants++;
            if (under(2) || !growWildPlant(block)) growCrop(block);
        }
        yield;
    }
}

/** @param {Block} block @returns {Generator<void, boolean, void>} */
function* growTree(block) {
    if (!isFreeForTrunk(block)) return false;
    const plan = new Plan(block.dimension, block.location);
    if (!planTree(plan, () => wideFoot(block))) return false;
    yield;
    plan.grow();
    return true;
}

/** Leaves room around anything alive, so nobody ends up inside a trunk. The ground can turn to dirt, so nothing may be hidden in it, and trunks can't replace roots. @param {Block} block */
function isFreeForTrunk(block) {
    const { dimension, location } = block;
    if (!isReplaceable(block) || holdsItem(groundOf(block))) return false;
    for (let up = 1; up <= LOWEST_TREE; up++) {
        const above = blockAt(dimension, moved(location, 0, up));
        if (!above || !(givesWay(above) || above.typeId.endsWith("_log"))) return false;
    }
    return !livingNear(dimension, location, 6).some((entity) => isIn(roomOf(entity), location, 1));
}

/** The corner of four equal places for a giant spruce, if there is natural ground on all sides too. @param {Block} block */
function wideFoot({ dimension, location, typeId }) {
    const typeAt = (/** @type {number} */ x, /** @type {number} */ y, /** @type {number} */ z) => blockAt(dimension, moved(location, x, y, z))?.typeId ?? "";
    for (let x = -1; x <= 1; x++) for (let z = -1; z <= 1; z++) if (!isNatural(typeAt(x, -1, z)) || holdsItem(typeAt(x, -1, z))) return undefined;
    for (const x of [0, -1]) {
        for (const z of [0, -1]) {
            if ([[0, 0], [1, 0], [0, 1], [1, 1]].every(([a, b]) => typeAt(x + a, 0, z + b) === typeId)) return moved(location, x, 0, z);
        }
    }
    return undefined;
}

/** @param {Block} block @returns {boolean} */
function growWildPlant(block) {
    if (!SOIL.has(groundOf(block))) return false;
    const name = oneOf(WILD_PLANTS);
    // the bushes have ripe berries
    replace(block, plant(name, name === "sweet_berry_bush" ? { growth: 3 } : undefined));
    return true;
}

/** @param {Block} block */
function growCrop(block) {
    if (holdsItem(groundOf(block))) return;
    const crop = oneOf(CROPS);
    replace(block, plant("air"));
    changeGround(block, "minecraft:farmland");
    const light = Math.max(block.dimension.getLightLevel(block.location), block.dimension.getSkyLightLevel(block.location));
    if (light >= LIGHT_FOR_CROPS || crop.endsWith("_stem")) block.setPermutation(plant(crop, { growth: under(8) }));
    else growWildPlant(block);
}

/** Changes what is below a block. Paths, farmland and soul sand are lower than other ground, and nobody should sink into what takes their place. @param {Block} block @param {string} type */
function changeGround({ dimension, location }, type) {
    blockAt(dimension, moved(location, 0, -1))?.setType(type);
    if (type === "minecraft:farmland") return;
    for (const entity of livingNear(dimension, location, 6)) {
        const { x, y, z } = entity.location;
        if (y < location.y && y > location.y - 0.2 && isIn(roomOf(entity), moved(location, 0, -1))) entity.teleport({ x, y: location.y, z });
    }
}

/** A giant fungus and small plants of the Nether, with a few flames between them. @param {Dimension} dimension @param {Vector3} center @param {Entity} [thrower] */
export function growNether(dimension, center, thrower) {
    playSound(dimension, "item.firecharge.use", middle(center));
    playSound(dimension, "item.bone_meal.use", middle(center), { pitch: 0.7 });
    showParticle(dimension, "quality_of_life:crimson_growth", { ...middle(center), y: center.y });
    begin(netherGarden(new Garden(dimension, center), thrower), AT_ONCE);
}

/** @param {Garden} garden @param {Entity} [thrower] @returns {Generator<void, void, void>} */
function* netherGarden(garden, thrower) {
    for (let i = 0, isGrown = false; i < TREE_ATTEMPTS && !isGrown; i++) {
        const block = garden.natural();
        if (block && isFreeForTrunk(block)) {
            const plan = new Plan(garden.dimension, block.location);
            isGrown = planFungus(plan);
            yield;
            if (isGrown) plan.grow();
        }
        yield;
    }
    for (let i = 0, plants = 0; i < PLANT_ATTEMPTS && plants < 20; i++) {
        const block = garden.natural();
        if (block && !IS_NETHER_PLANT.has(block.typeId) && growNetherPlant(block)) plants++;
        yield;
    }
    for (let i = 0, flames = 0; i < 40 && flames < 5; i++) {
        const block = garden.anywhere();
        const ground = block ? groundOf(block) : "";
        // there is no fire on farmland and paths
        if (block && !IS_NETHER_PLANT.has(block.typeId) && !block.typeId.endsWith("fire") && ground !== "minecraft:farmland" && ground !== "minecraft:grass_path"
            && !(thrower?.isValid && isIn(roomOf(thrower), block.location))) {
            replace(block, plant(ground === "minecraft:soul_sand" || ground === "minecraft:soul_soil" ? "soul_fire" : "fire"));
            flames++;
        }
        yield;
    }
}

/** Most of them need ground from the Nether, so it changes where they could not grow otherwise. @param {Block} block @returns {boolean} */
function growNetherPlant(block) {
    const { name, ground: needed } = oneOf(NETHER_PLANTS);
    const ground = groundOf(block);
    const isWart = name === "nether_wart";
    if (isWart ? ground !== "minecraft:soul_sand" : !NETHER_SOIL.has(ground)) {
        if (holdsItem(ground)) return false;
        replace(block, plant("air"));
        changeGround(block, `minecraft:${needed}`);
    }
    replace(block, plant(name, isWart ? { age: under(4) } : undefined));
    return true;
}
