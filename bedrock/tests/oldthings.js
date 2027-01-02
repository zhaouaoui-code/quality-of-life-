// What the tests of an old world write down about blocks, items and mobs, so that nothing is only counted.
import { BlockPermutation, EnchantmentTypes, ItemStack, ItemTypes, world } from "@minecraft/server";

export const Q = "quality_of_life:";

/** As long as a dynamic property may be. */
const PART = 30000;
/** Writes something down in the world that may be longer than that. */
export function write(name, value) {
    const text = JSON.stringify(value), parts = Math.ceil(text.length / PART);
    for (let i = 0; i < parts; i++) world.setDynamicProperty(`${name} ${i}`, text.slice(i * PART, (i + 1) * PART));
    world.setDynamicProperty(`${name} ${parts}`, undefined);
}
export function read(name) {
    let text = "";
    for (let i = 0, part; (part = world.getDynamicProperty(`${name} ${i}`)) !== undefined; i++) text += part;
    return JSON.parse(text);
}

/** What is different in two lists of texts with names, in a few words. */
export function differences(before, after) {
    const found = [];
    for (const key of new Set([...Object.keys(before), ...Object.keys(after)])) if (before[key] !== after[key]) found.push(`${key}: ${before[key]} -> ${after[key]}`);
    return found;
}

/** All that a state of a block could be. Those that this block doesn't know are refused by the game. */
const VALUES = [true, false, ...Array(16).keys(), "none", "side", "up", "far", "north", "south", "east", "west", "x", "y", "z"];
/** A block in each of its states. */
export function permutations(type) {
    let all = [BlockPermutation.resolve(type)];
    for (const name of Object.keys(all[0].getAllStates())) {
        all = all.flatMap((permutation) => VALUES.flatMap((value) => {
            try {
                const made = permutation.withState(name, value);
                return made.getState(name) === value ? [made] : [];
            } catch {
                return [];
            }
        }));
    }
    return all;
}
export const blockText = (permutation) => `${permutation.type.id}[${Object.entries(permutation.getAllStates()).sort(([a], [b]) => (a < b ? -1 : 1)).map(([name, value]) => `${name.replace(Q, "")}=${value}`)}]`;

/** Everything that the game tells about a stack of items, and about those that are in it. */
export function stackText(stack) {
    if (!stack) return "nothing";
    const durability = stack.getComponent("minecraft:durability"), inside = stack.getComponent("minecraft:inventory")?.container;
    return JSON.stringify({
        type: stack.typeId, amount: stack.amount, name: stack.nameTag, lore: stack.getRawLore(), keeps: stack.keepOnDeath, lock: stack.lockMode, damage: durability?.damage, most: durability?.maxDurability, stacks: stack.maxAmount,
        enchantments: stack.getComponent("minecraft:enchantable")?.getEnchantments().map(({ type, level }) => `${type.id} ${level}`).sort(),
        known: stack.getDynamicPropertyIds().map((id) => [id, stack.getDynamicProperty(id)]), places: stack.getCanPlaceOn(), breaks: stack.getCanDestroy(),
        inside: inside && contents(inside),
    });
}
/** What is in the slots that are not empty. */
export function contents(container) {
    const all = {};
    for (let i = 0; i < container.size; i++) if (container.getItem(i)) all[i] = stackText(container.getItem(i));
    return all;
}

/** An item like it is made, as many as fit, and one that somebody did a lot with. */
export function stacksOf(type) {
    const plain = new ItemStack(type);
    plain.amount = plain.maxAmount;
    const used = new ItemStack(type), durability = used.getComponent("minecraft:durability"), enchantable = used.getComponent("minecraft:enchantable");
    used.nameTag = `Old ${type.replace(Q, "")}`;
    used.setLore(["Found in an old world"]);
    used.keepOnDeath = true;
    if (durability) durability.damage = Math.floor(durability.maxDurability * 0.4);
    for (const kind of enchantable ? EnchantmentTypes.getAll() : []) {
        const enchantment = { type: kind, level: kind.maxLevel };
        try { if (enchantable.canAddEnchantment(enchantment)) enchantable.addEnchantment(enchantment); } catch { /* it doesn't fit */ }
    }
    if (!used.isStackable) used.setDynamicProperty("old", type.length);
    if (!durability) return [plain, used];
    const worn = new ItemStack(type);
    worn.getComponent("minecraft:durability").damage = durability.maxDurability - 1;
    return [plain, used, worn];
}
export const ownItems = () => ItemTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q)).sort();

/** The properties of mobs, which the game doesn't list. */
const PROPERTIES = ["deepslate", "grown", "withering", "pale", "stance", "act", "kind", "angry", "charged", "stuck", "gleams", "fuse"];
const round = (value) => (typeof value === "number" ? Math.round(value * 1000) / 1000 : value);
/** Everything that the game tells about a mob, each part with a name. */
export function mobParts(mob) {
    const parts = { type: mob.typeId, name: mob.nameTag, tags: mob.getTags().sort().join() };
    for (const component of mob.getComponents()) {
        const { value, currentValue, defaultValue, effectiveMax } = component;
        parts[component.typeId.replace("minecraft:", "")] = JSON.stringify([value, currentValue, defaultValue, effectiveMax].map(round));
    }
    for (const name of PROPERTIES) {
        let value;
        try { value = mob.getProperty(Q + name); } catch { /* it has none */ }
        if (value !== undefined) parts[`property ${name}`] = JSON.stringify(round(value));
    }
    return parts;
}
