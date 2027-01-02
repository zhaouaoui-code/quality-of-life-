// Corn on farmland. It grows like wheat, and from its fourth step on it is two blocks high.
import { ItemStack, world } from "@minecraft/server";
import { stateOf } from "../coffeewood/blocks.js";
import { drop, isCreative, useUp } from "../lib/items.js";
import { blockAt, mobsMayChangeBlocks, playSound, showParticle } from "../lib/places.js";
import { add } from "../lib/vectors.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").BlockPermutation} BlockPermutation */
/** @typedef {import("@minecraft/server").Dimension} Dimension */

export const CROP = "quality_of_life:corn_crop", KERNELS = "quality_of_life:corn_kernels", CORN = "quality_of_life:corn";
/** As in gen/corn.py. */
const RIPE = 5, TALL = 3;
const LIGHT = 9;
/** How many steps bone meal helps, at least and at most. */
const BONE_MEAL = [1, 3];
const GROUND = [-1, 0, 1].flatMap((x) => [-1, 0, 1].map((z) => ({ x, z })));

/** @param {Block | BlockPermutation} plant */
const stepOf = (plant) => Number(stateOf(plant, "growth"));
/** @param {Block | undefined} block @returns {block is Block} */
const isCrop = (block) => block?.typeId === CROP;
/** @param {Block | BlockPermutation} plant */
const isUpper = (plant) => stateOf(plant, "upper") === true;
/** @param {Block | undefined} block @param {boolean} upper @returns {block is Block} */
const isHalf = (block, upper) => isCrop(block) && isUpper(block) === upper;

/** As fast as wheat: wet farmland around it helps, and other corn beside it doesn't, unless it stands in rows. @param {Block} plant */
function isQuick({ dimension, location }) {
    let speed = 1;
    for (const { x, z } of GROUND) {
        const ground = blockAt(dimension, add(location, { x, y: -1, z }));
        if (ground?.typeId === "minecraft:farmland") speed += (Number(ground.permutation.getState("moisturized_amount")) > 0 ? 3 : 1) / (x || z ? 4 : 1);
    }
    /** @param {number} x @param {number} z */
    const grows = (x, z) => isCrop(blockAt(dimension, add(location, { x, y: 0, z })));
    const isCrowded = ((grows(-1, 0) || grows(1, 0)) && (grows(0, -1) || grows(0, 1))) || grows(-1, -1) || grows(1, -1) || grows(-1, 1) || grows(1, 1);
    return Math.random() * (Math.floor(25 / (isCrowded ? speed / 2 : speed)) + 1) < 1;
}

/** @param {Block} plant its lower half @param {number} steps @returns {boolean} whether it has become bigger */
function grow(plant, steps) {
    const before = stepOf(plant), above = plant.above();
    const hasRoom = above !== undefined && (above.isAir || isHalf(above, true));
    const after = Math.min(before + steps, hasRoom ? RIPE : TALL - 1);
    if (after <= before) return false;
    const grown = plant.permutation.withState(/** @type {any} */ ("quality_of_life:growth"), after);
    if (after >= TALL) above?.setPermutation(grown.withState(/** @type {any} */ ("quality_of_life:upper"), true));
    plant.setPermutation(grown);
    return true;
}

/** Breaks the lower half, which leaves behind what the whole plant gives. @param {Block} plant */
const fall = ({ dimension, location: { x, y, z } }) => void dimension.runCommand(`setblock ${x} ${y} ${z} air destroy`);

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const crop = {
    onRandomTick: ({ block }) => {
        if (!isUpper(block) && stepOf(block) < RIPE && block.getLightLevel() >= LIGHT && isQuick(block)) grow(block, 1);
    },
    // Without its ground the lower half breaks by itself, and the upper one with it
    onBreak: ({ block, brokenBlockPermutation, entitySource }) => {
        const lower = block.below();
        if (!isUpper(brokenBlockPermutation) || !isHalf(lower, false)) return;
        const player = world.getAllPlayers().find((one) => one.id === entitySource?.id);
        if (player && isCreative(player)) lower.setType("minecraft:air");
        else fall(lower);
    },
    // Something else can take the place of the upper half without breaking it
    onNeighborChanged: ({ block }) => {
        if (isHalf(block, false) && stepOf(block) >= TALL && !isHalf(block.above(), true)) fall(block);
    },
};

/** @param {Block} block */
export const canUseBoneMeal = (block) => {
    const lower = isCrop(block) && isUpper(block) ? block.below() : block;
    return isHalf(lower, false) && stepOf(lower) < RIPE;
};

/** @param {import("@minecraft/server").Player} player @param {Block} block */
export function giveBoneMeal(player, block) {
    const lower = isCrop(block) && isUpper(block) ? block.below() : block;
    const [least, most] = BONE_MEAL;
    if (!isHalf(lower, false) || !grow(lower, isCreative(player) ? RIPE : least + Math.floor(Math.random() * (most - least + 1)))) return;
    useUp(player);
    showParticle(block.dimension, "minecraft:crop_growth_emitter", lower.center());
    playSound(block.dimension, "item.bone_meal.use", lower.center());
}

/** What the loot table can't do: Fortune, as with carrots, and Silk Touch, with which the game drops the plant itself. @param {import("@minecraft/server").PlayerBreakBlockAfterEvent} event */
export function harvest({ block, brokenBlockPermutation, dimension, itemStackBeforeBreak: tool, player }) {
    const enchantments = tool?.getComponent("minecraft:enchantable"), middle = block.center();
    if (isCreative(player) || !world.gameRules.doTileDrops || !enchantments) return;
    if (enchantments.hasEnchantment("silk_touch")) {
        for (const item of dimension.getEntities({ type: "minecraft:item", location: middle, maxDistance: 2 })) if (item.getComponent("minecraft:item")?.itemStack.typeId === CROP) item.remove();
        if (!isUpper(brokenBlockPermutation)) for (const stack of world.getLootTableManager().generateLootFromBlockPermutation(brokenBlockPermutation) ?? []) dimension.spawnItem(stack, middle);
    }
    const level = enchantments.getEnchantment("fortune")?.level ?? 0;
    if (stepOf(brokenBlockPermutation) === RIPE) drop(dimension, middle, CORN, Array.from({ length: level }).filter(() => Math.random() < 1 / 3).length);
}

/** Ravagers trample corn as they trample wheat. */
export function trample() {
    if (!mobsMayChangeBlocks()) return;
    for (const ravager of world.getDimension("overworld").getEntities({ type: "minecraft:ravager" })) {
        const { center, extent } = ravager.getAABB();
        for (const x of [-extent.x, 0, extent.x]) for (const z of [-extent.z, 0, extent.z]) {
            const block = blockAt(ravager.dimension, { x: center.x + x, y: ravager.location.y + 0.2, z: center.z + z });
            if (isHalf(block, false)) fall(block);
        }
    }
}

/** How often it is looked where the bees are, in ticks. */
export const LOOK_AT_BEES = 20;
/** As in the game: the chance in every tick that a bee with nectar helps the plant below it, how often it can do that, and how high above it may be. */
const HELP = 0.03, CHARGES = 10, HIGH = 2;
/** How often bees have helped that still have nectar. @type {Map<string, number>} */
const helped = new Map();

/** Bees with nectar help corn to grow, as they do with wheat. */
export function pollinate() {
    const before = new Map(helped);
    helped.clear();
    for (const bee of world.getDimension("overworld").getEntities({ type: "minecraft:bee" })) {
        if (!bee.getProperty("minecraft:has_nectar")) continue;
        const count = before.get(bee.id) ?? 0, { dimension, location } = bee;
        helped.set(bee.id, count);
        if (count >= CHARGES || Math.random() < (1 - HELP) ** LOOK_AT_BEES) continue;
        const below = Array.from({ length: HIGH + 2 }, (_, down) => blockAt(dimension, { ...location, y: location.y - down })).find((block) => isHalf(block, false));
        if (below && grow(below, 1)) helped.set(bee.id, count + 1);
    }
}

/** Whoever picks the plant in creative mode gets kernels. @param {import("@minecraft/server").PlayerInventoryItemChangeAfterEvent} event */
export function swapPicked({ player, slot }) {
    if (!player.isValid) return;
    const inSlot = player.getComponent("minecraft:inventory")?.container?.getSlot(slot), stack = inSlot?.getItem();
    if (stack?.typeId === CROP) inSlot?.setItem(new ItemStack(KERNELS, stack.amount));
}
