// Whoever a dash cuts bleeds for 2 seconds. Armor doesn't help against that, it pushes nobody, and the next real hit does all of its damage.
import { EntityDamageCause, EquipmentSlot, MolangVariableMap, system, world } from "@minecraft/server";
import { harm } from "../lib/harm.js";
import { worn } from "../lib/items.js";
import { showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isAlive, isPlayer } from "../lib/who.js";
import { canBeHurt } from "./reach.js";
import { isUnhurt } from "./unhurt.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {{target: Entity, isPlayer: boolean, by: Player, start: number, left: number, hasTotem: boolean}} Wound by: who did that. left: how many more times it hurts. hasTotem: whether they held one when it last hurt. */

/** How often it hurts, how much, and how many ticks lie between. */
const TIMES = 4, DAMAGE = 1, APART = 10;
/** So often a drop falls, in ticks. */
const DRIPS = 3;
/** So little that it protects nobody from the next hit. But they turn red. */
const SCRATCH = 0.001;
/** As good as dead, and enough to kill somebody then. */
const LEAST = 0.5, ENOUGH = 10000;
/** They only take the damage of the dash itself. */
const BLOODLESS = new Set([...["wither", "ender_dragon", "warden", "elder_guardian"].map((name) => `minecraft:${name}`), "quality_of_life:shroomlord"]);

/** @type {Map<string, Wound>} */
const wounds = new Map();

/** @param {Entity} target */
export const hasTotem = (target) => [EquipmentSlot.Mainhand, EquipmentSlot.Offhand].some((slot) => worn(target, slot)?.typeId === "minecraft:totem_of_undying");

/** Somebody starts to bleed, or does so from the beginning again. @param {Player} player who did that @param {Entity} target */
export function bleed(player, target) {
    if (BLOODLESS.has(target.typeId) || !isAlive(target)) return;
    wounds.set(target.id, { target, isPlayer: isPlayer(target), by: player, start: system.currentTick, left: TIMES, hasTotem: hasTotem(target) });
}

/** A totem heals everything. The game doesn't tell about it, but it is gone then, and leaves these behind. @param {Wound} wound */
function wasSaved(wound) {
    const had = wound.hasTotem;
    wound.hasTotem = hasTotem(wound.target);
    return had && !wound.hasTotem && wound.target.getEffect("fire_resistance") !== undefined && wound.target.getEffect("absorption") !== undefined;
}

/** @param {Wound} wound */
function hurt({ by, target }) {
    const health = target.getComponent("minecraft:health");
    if (!health) return;
    // The game pushes them away from whoever hurts them, so it only hears who that is when they die
    const left = health.currentValue - DAMAGE, source = { cause: EntityDamageCause.override, damagingEntity: left <= 0 && by.isValid ? by : undefined };
    // Only the game knows how many yellow hearts somebody has, and how they die
    if (target.getEffect("absorption")) harm(target, DAMAGE, source);
    else if (left > 0) {
        harm(target, SCRATCH, source);
        health.setCurrentValue(left);
    } else {
        health.setCurrentValue(LEAST);
        // Looting only helps with a blow, but a player could stop that with a shield
        harm(target, ENOUGH, isPlayer(target) ? source : { ...source, cause: EntityDamageCause.entityAttack });
    }
}

/** @param {Entity} target */
function drip(target) {
    const { center, extent } = target.getAABB(), variables = new MolangVariableMap();
    variables.setVector3("variable.body", extent);
    showParticle(target.dimension, "quality_of_life:katana_blood", center, variables);
}

every(1, () => {
    for (const [id, wound] of wounds) {
        const { target } = wound, age = system.currentTick - wound.start;
        if (!target.isValid) {
            // Players who leave go on as soon as they are back
            if (!wound.isPlayer) wounds.delete(id);
            continue;
        }
        if (!isAlive(target) || wasSaved(wound)) {
            wounds.delete(id);
            continue;
        }
        if (age % DRIPS === 0) drip(target);
        if (age === 0 || age % APART) continue;
        if (canBeHurt(target) && !isUnhurt(target)) hurt(wound);
        if (--wound.left <= 0) wounds.delete(id);
    }
});
world.afterEvents.playerSpawn.subscribe(({ initialSpawn, player }) => {
    const wound = wounds.get(player.id);
    if (!wound) return;
    if (!initialSpawn) wounds.delete(player.id);
    else {
        wound.target = player;
        wound.start = system.currentTick;
    }
});
// With some game rules one dies and is back before that is noticed
world.afterEvents.entityDie.subscribe(({ deadEntity }) => void wounds.delete(deadEntity.id));
world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (itemStack.typeId === "minecraft:milk_bucket") wounds.delete(source.id);
});
